package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale

data class VoiceUiState(
    val isListening: Boolean = false,
    val partialTranscript: String = "",
    val isSpeaking: Boolean = false,
    val ttsReady: Boolean = false,
    val onDeviceSttSupported: Boolean = false,
    val activeLanguageTag: String = Locale.getDefault().toLanguageTag(),
    val statusNote: String? = null
)

/**
 * Manages explicit on-demand Speech-to-Text (preferring on-device recognition when supported)
 * and local Android Text-to-Speech with instant interrupt/stop controls.
 * Never activates hidden or always-on background microphone listening.
 */
class SaarthiVoiceManager(context: Context) {
    private val appContext = context.applicationContext

    private val _state = MutableStateFlow(VoiceUiState())
    val state: StateFlow<VoiceUiState> = _state.asStateFlow()

    private var tts: TextToSpeech? = null
    private var ttsInitializing: Boolean = false
    private var pendingUtterance: String? = null
    private var pendingLocale: Locale? = null
    private var sttChecked: Boolean = false
    private var speechRecognizer: SpeechRecognizer? = null

    private fun ensureTextToSpeechInitialized() {
        if (tts != null || ttsInitializing) return
        ttsInitializing = true
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                ttsInitializing = false
                val ready = status == TextToSpeech.SUCCESS
                if (ready) {
                    pendingLocale?.let { locale ->
                        runCatching { tts?.language = locale }
                    }
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _state.value = _state.value.copy(isSpeaking = true)
                        }

                        override fun onDone(utteranceId: String?) {
                            _state.value = _state.value.copy(isSpeaking = false)
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _state.value = _state.value.copy(isSpeaking = false)
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _state.value = _state.value.copy(isSpeaking = false)
                        }
                    })
                }
                _state.value = _state.value.copy(ttsReady = ready)
                val queued = pendingUtterance
                pendingUtterance = null
                if (ready && !queued.isNullOrBlank()) {
                    speakNow(queued)
                }
            }
        }.onFailure {
            ttsInitializing = false
        }
    }

    fun setLanguage(languageTag: String) {
        val locale = if (languageTag.isBlank()) Locale.getDefault() else Locale.forLanguageTag(languageTag)
        pendingLocale = locale
        runCatching { tts?.language = locale }
        _state.value = _state.value.copy(activeLanguageTag = locale.toLanguageTag())
    }

    fun speak(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        if (tts == null) {
            pendingUtterance = clean
            ensureTextToSpeechInitialized()
            return
        }
        if (!_state.value.ttsReady) {
            pendingUtterance = clean
            return
        }
        speakNow(clean)
    }

    private fun speakNow(clean: String) {
        val engine = tts ?: return
        stopSpeaking()
        engine.speak(clean.take(1_800), TextToSpeech.QUEUE_FLUSH, null, "saarthi_tts_${System.currentTimeMillis()}")
    }

    fun stopSpeaking() {
        pendingUtterance = null
        runCatching { tts?.stop() }
        _state.value = _state.value.copy(isSpeaking = false)
    }

    /**
     * Starts an explicit single-utterance speech recognition session on the main thread.
     * Prefers on-device recognition on Android 12+ when available.
     * Returns false if no system recognizer is available (caller can fall back to RecognizerIntent).
     */
    fun startListening(
        languageTag: String,
        onFinalResult: (String) -> Unit,
        onErrorMessage: (String) -> Unit
    ): Boolean {
        stopSpeaking()
        stopListening()

        if (!sttChecked) {
            sttChecked = true
            _state.value = _state.value.copy(onDeviceSttSupported = isOnDeviceRecognitionSupported(appContext))
        }

        val recognizer = createBestRecognizer() ?: return false
        speechRecognizer = recognizer

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _state.value = _state.value.copy(
                    isListening = true,
                    partialTranscript = "",
                    statusNote = if (_state.value.onDeviceSttSupported) "On-device voice active…" else "Listening…"
                )
            }

            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit

            override fun onEndOfSpeech() {
                _state.value = _state.value.copy(isListening = false, statusNote = null)
            }

            override fun onError(error: Int) {
                _state.value = _state.value.copy(isListening = false, partialTranscript = "", statusNote = null)
                val label = when (error) {
                    SpeechRecognizer.ERROR_NO_MATCH -> "Didn't catch that. Tap mic to try again."
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is required."
                    SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech detected."
                    else -> "Voice input ended (code $error)."
                }
                onErrorMessage(label)
            }

            override fun onResults(results: Bundle?) {
                val transcript = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                _state.value = _state.value.copy(isListening = false, partialTranscript = "", statusNote = null)
                if (transcript.isNotEmpty()) {
                    onFinalResult(transcript)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _state.value = _state.value.copy(partialTranscript = partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (languageTag.isNotBlank()) {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            }
            if (_state.value.onDeviceSttSupported) {
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            }
        }

        return try {
            recognizer.startListening(intent)
            true
        } catch (_: Throwable) {
            stopListening()
            false
        }
    }

    fun stopListening() {
        runCatching {
            speechRecognizer?.stopListening()
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        }
        speechRecognizer = null
        _state.value = _state.value.copy(isListening = false, partialTranscript = "", statusNote = null)
    }

    fun release() {
        stopListening()
        stopSpeaking()
        runCatching { tts?.shutdown() }
        tts = null
    }

    private fun createBestRecognizer(): SpeechRecognizer? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                SpeechRecognizer.isOnDeviceRecognitionAvailable(appContext)
            ) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(appContext)
            } else if (SpeechRecognizer.isRecognitionAvailable(appContext)) {
                SpeechRecognizer.createSpeechRecognizer(appContext)
            } else {
                null
            }
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        fun isOnDeviceRecognitionSupported(context: Context): Boolean {
            return Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                runCatching { SpeechRecognizer.isOnDeviceRecognitionAvailable(context) }.getOrDefault(false)
        }
    }
}
