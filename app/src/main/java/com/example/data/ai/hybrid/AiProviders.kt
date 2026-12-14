package com.example.data.ai.hybrid

import com.example.data.ai.LlmEngine
import com.example.data.ai.ModelLoadState
import com.example.data.preferences.CloudProviderType
import com.example.data.preferences.SaarthiSettingsState
import com.example.security.CredentialStore
import com.example.security.SecureCredentialStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.TimeUnit

interface AiProvider {
    val source: InferenceSource
    fun streamResponse(prompt: String): Flow<String>
}

/**
 * Wraps the existing working MediaPipe Gemma 3n [LlmEngine] untouched as Saarthi's primary local engine.
 */
class LocalGemmaProvider(
    private val llmEngine: LlmEngine
) : AiProvider {
    override val source: InferenceSource = InferenceSource.LOCAL

    val modelState: StateFlow<ModelLoadState> get() = llmEngine.modelState

    suspend fun ensureLoaded(): ModelLoadState {
        val current = llmEngine.modelState.value
        return if (current is ModelLoadState.Loaded) current else llmEngine.loadModel()
    }

    override fun streamResponse(prompt: String): Flow<String> = llmEngine.generateResponseStream(prompt)
}

/**
 * Optional secondary Cloud AI provider backed by Android Keystore credentials.
 * - Disabled by default.
 * - Supports user-configured OpenAI-compatible or Gemini REST HTTPS endpoints.
 * - Validates HTTPS URLs and blocks loopback/private network SSRF targets.
 * - Fails cleanly so AiOrchestrator can fall back to local Gemma 3n.
 */
class CloudAiProvider(
    private val credentialStore: CredentialStore,
    httpClient: OkHttpClient? = null
) {
    private val resolvedHttpClient: OkHttpClient by lazy {
        httpClient ?: OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(45, TimeUnit.SECONDS)
            .build()
    }
    fun isConfigured(settings: SaarthiSettingsState): Boolean {
        val apiKey = credentialStore.getSecret(SecureCredentialStore.ALIAS_CLOUD_API_KEY)
        return !apiKey.isNullOrBlank() &&
            isSafeHttpsEndpoint(settings.cloudProviderEndpoint) &&
            settings.cloudModelName.isNotBlank()
    }

    fun streamResponse(
        prompt: String,
        settings: SaarthiSettingsState
    ): Flow<String> = flow {
        val apiKey = credentialStore.getSecret(SecureCredentialStore.ALIAS_CLOUD_API_KEY)
            ?.takeIf { it.isNotBlank() }
            ?: throw IllegalStateException("Cloud API key is not configured in Android Keystore.")

        val endpoint = settings.cloudProviderEndpoint.trim()
        if (!isSafeHttpsEndpoint(endpoint)) {
            throw IllegalArgumentException("Cloud provider endpoint must be a valid public HTTPS URL.")
        }

        val responseText = when (settings.cloudProviderType) {
            CloudProviderType.OPENAI_COMPATIBLE -> executeOpenAiCompatible(
                endpoint = endpoint,
                apiKey = apiKey,
                model = settings.cloudModelName,
                prompt = prompt
            )
            CloudProviderType.GEMINI_REST -> executeGeminiRest(
                endpoint = endpoint,
                apiKey = apiKey,
                prompt = prompt
            )
        }

        if (responseText.isBlank()) {
            throw IllegalStateException("Cloud provider returned an empty response.")
        }
        emit(responseText)
    }.flowOn(Dispatchers.IO)

    private fun executeOpenAiCompatible(
        endpoint: String,
        apiKey: String,
        model: String,
        prompt: String
    ): String {
        val bodyJson = JSONObject().apply {
            put("model", model)
            put(
                "messages",
                JSONArray().put(
                    JSONObject().apply {
                        put("role", "user")
                        put("content", prompt)
                    }
                )
            )
            put("temperature", 0.5)
        }
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        resolvedHttpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Cloud HTTP ${response.code}: ${raw.take(180)}")
            }
            val parsed = JSONObject(raw)
            val choices = parsed.optJSONArray("choices")
            val first = choices?.optJSONObject(0)
            val message = first?.optJSONObject("message")
            return message?.optString("content").orEmpty().trim()
        }
    }

    private fun executeGeminiRest(
        endpoint: String,
        apiKey: String,
        prompt: String
    ): String {
        val bodyJson = JSONObject().apply {
            put(
                "contents",
                JSONArray().put(
                    JSONObject().apply {
                        put(
                            "parts",
                            JSONArray().put(JSONObject().put("text", prompt))
                        )
                    }
                )
            )
        }
        val request = Request.Builder()
            .url(endpoint)
            .addHeader("x-goog-api-key", apiKey)
            .addHeader("Content-Type", "application/json")
            .post(bodyJson.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        resolvedHttpClient.newCall(request).execute().use { response ->
            val raw = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Cloud HTTP ${response.code}: ${raw.take(180)}")
            }
            val parsed = JSONObject(raw)
            val candidates = parsed.optJSONArray("candidates")
            val content = candidates?.optJSONObject(0)?.optJSONObject("content")
            val parts = content?.optJSONArray("parts")
            return parts?.optJSONObject(0)?.optString("text").orEmpty().trim()
        }
    }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun isSafeHttpsEndpoint(url: String): Boolean {
            val trimmed = url.trim()
            if (trimmed.isEmpty()) return false
            return try {
                val uri = URI(trimmed)
                if (!uri.scheme.equals("https", ignoreCase = true)) return false
                val host = uri.host?.lowercase() ?: return false
                if (host == "localhost" || host == "127.0.0.1" || host == "::1" || host == "0.0.0.0") return false
                if (host.startsWith("10.") || host.startsWith("192.168.") || host.startsWith("169.254.")) return false
                if (host.startsWith("172.")) {
                    val secondOctet = host.removePrefix("172.").substringBefore('.').toIntOrNull()
                    if (secondOctet != null && secondOctet in 16..31) return false
                }
                host.contains('.')
            } catch (_: Throwable) {
                false
            }
        }
    }
}
