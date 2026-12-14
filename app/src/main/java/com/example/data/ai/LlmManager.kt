package com.example.data.ai

import android.content.Context
import android.os.Process
import android.util.Log
import com.google.mediapipe.tasks.genai.llminference.LlmInference
import com.google.mediapipe.tasks.genai.llminference.ProgressListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private const val TAG = "LlmManager"

sealed interface ModelLoadState {
    data class NotLoaded(val expectedPath: String) : ModelLoadState
    data class Loading(val path: String) : ModelLoadState
    data class Loaded(val path: String, val formattedSize: String) : ModelLoadState
    data class Error(val message: String, val path: String) : ModelLoadState
}

interface LlmEngine {
    val modelState: StateFlow<ModelLoadState>
    val currentModelPath: String
    suspend fun loadModel(modelPath: String = currentModelPath): ModelLoadState
    fun generateResponseStream(prompt: String): Flow<String>
    fun close()
}

/**
 * Manages the lifecycle and streaming token inference for a local Gemma 3n E2B int4 .task
 * model file stored in Android internal storage via MediaPipe GenAI [LlmInference].
 */
class LlmManager(
    context: Context,
    initialModelPath: String = defaultModelPath(context)
) : LlmEngine {
    private val appContext = context.applicationContext
    private val loadMutex = Mutex()

    @Volatile
    private var llmInference: LlmInference? = null

    private var configuredModelPath: String = initialModelPath

    private val _modelState = MutableStateFlow<ModelLoadState>(
        ModelLoadState.NotLoaded(expectedPath = initialModelPath)
    )
    override val modelState: StateFlow<ModelLoadState> = _modelState.asStateFlow()

    override val currentModelPath: String
        get() = configuredModelPath

    /**
     * Resolves the model file from the configured internal storage path (or app-specific
     * external files fallback if present) and initializes [LlmInference].
     */
    override suspend fun loadModel(modelPath: String): ModelLoadState =
        withContext(Dispatchers.IO) {
            loadMutex.withLock {
                configuredModelPath = modelPath

                // Return early if already loaded for the exact same path
                val current = _modelState.value
                if (current is ModelLoadState.Loaded && current.path == modelPath && llmInference != null) {
                    return@withLock current
                }

                val resolvedFile = resolveModelFile(modelPath)
                if (resolvedFile == null) {
                    closeInternal()
                    val missingState = ModelLoadState.NotLoaded(expectedPath = modelPath)
                    _modelState.value = missingState
                    Log.w(TAG, "Gemma 3n .task model file not found at $modelPath")
                    return@withLock missingState
                }

                _modelState.value = ModelLoadState.Loading(path = resolvedFile.absolutePath)

                try {
                    closeInternal()
                    val options = LlmInference.LlmInferenceOptions.builder()
                        .setModelPath(resolvedFile.absolutePath)
                        .setMaxTokens(DEFAULT_MAX_TOKENS)
                        .setMaxTopK(DEFAULT_TOP_K)
                        .build()

                    val previousPriority = runCatching { Process.getThreadPriority(Process.myTid()) }
                        .getOrDefault(Process.THREAD_PRIORITY_DEFAULT)
                    try {
                        runCatching { Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND) }
                        llmInference = LlmInference.createFromOptions(appContext, options)
                    } finally {
                        runCatching { Process.setThreadPriority(previousPriority) }
                    }

                    val loadedState = ModelLoadState.Loaded(
                        path = resolvedFile.absolutePath,
                        formattedSize = formatFileSize(resolvedFile.length())
                    )
                    _modelState.value = loadedState
                    Log.i(TAG, "Loaded MediaPipe LlmInference model from ${resolvedFile.absolutePath}")
                    loadedState
                } catch (t: Throwable) {
                    closeInternal()
                    val message = t.localizedMessage ?: "Failed to initialize local Gemma 3n model."
                    val errorState = ModelLoadState.Error(
                        message = message,
                        path = resolvedFile.absolutePath
                    )
                    _modelState.value = errorState
                    Log.e(TAG, "Error loading MediaPipe LlmInference model", t)
                    errorState
                }
            }
        }

    /**
     * Streams incremental tokens from MediaPipe [LlmInference.generateResponseAsync].
     * Emits each partial text chunk as it arrives from the native runtime.
     */
    override fun generateResponseStream(prompt: String): Flow<String> = callbackFlow {
        val inference = llmInference
        if (inference == null) {
            close(IllegalStateException("Local model is not loaded."))
            return@callbackFlow
        }

        val listener = ProgressListener<String> { partialResult, done ->
            if (!partialResult.isNullOrEmpty()) {
                trySend(partialResult)
            }
            if (done) {
                close()
            }
        }

        val future = try {
            inference.generateResponseAsync(prompt, listener)
        } catch (t: Throwable) {
            close(t)
            return@callbackFlow
        }

        awaitClose {
            if (!future.isDone) {
                future.cancel(true)
            }
        }
    }

    override fun close() {
        closeInternal()
        _modelState.value = ModelLoadState.NotLoaded(expectedPath = configuredModelPath)
    }

    private fun closeInternal() {
        try {
            llmInference?.close()
        } catch (t: Throwable) {
            Log.w(TAG, "Error closing LlmInference", t)
        } finally {
            llmInference = null
        }
    }

    private fun resolveModelFile(path: String): File? {
        val primary = File(path)
        if (primary.exists() && primary.isFile && primary.canRead()) {
            return primary
        }
        // Optional fallback inside app-specific external files directory for adb push convenience
        val externalFallback = appContext.getExternalFilesDir(null)?.let { dir ->
            File(dir, "$DEFAULT_MODELS_DIR/$DEFAULT_MODEL_FILENAME")
        }
        if (externalFallback != null && externalFallback.exists() && externalFallback.isFile && externalFallback.canRead()) {
            return externalFallback
        }
        return null
    }

    private fun formatFileSize(bytes: Long): String {
        val gb = bytes.toDouble() / (1024.0 * 1024.0 * 1024.0)
        return if (gb >= 1.0) {
            String.format(Locale.US, "%.1f GB", gb)
        } else {
            val mb = bytes.toDouble() / (1024.0 * 1024.0)
            String.format(Locale.US, "%.0f MB", mb)
        }
    }

    companion object {
        const val DEFAULT_MODELS_DIR = "models"
        const val DEFAULT_MODEL_FILENAME = "gemma-3n-E2B-it-int4.task"
        private const val DEFAULT_MAX_TOKENS = 1024
        private const val DEFAULT_TOP_K = 40

        fun defaultModelPath(context: Context): String {
            return File(
                File(context.applicationContext.filesDir, DEFAULT_MODELS_DIR),
                DEFAULT_MODEL_FILENAME
            ).absolutePath
        }
    }
}
