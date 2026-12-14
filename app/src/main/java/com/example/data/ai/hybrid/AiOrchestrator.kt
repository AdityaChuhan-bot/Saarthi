package com.example.data.ai.hybrid

import com.example.data.ai.ModelLoadState
import com.example.data.preferences.SaarthiSettingsState
import com.example.memory.ConversationMemoryManager
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow

data class OrchestratedResponseStream(
    val initialSource: InferenceSource,
    val routeReason: String,
    val chunks: Flow<OrchestratedChunk>
)

data class OrchestratedChunk(
    val text: String,
    val source: InferenceSource,
    val fellBackFromCloud: Boolean = false,
    val fallbackNote: String? = null
)

/**
 * Coordinates Local Gemma 3n (primary) and optional Cloud AI (secondary) using AiRoutingPolicy,
 * ContextAssembler, and ConversationMemoryManager.
 * Automatically falls back to local Gemma 3n if cloud inference fails.
 */
class AiOrchestrator(
    private val localProvider: LocalGemmaProvider,
    private val cloudProvider: CloudAiProvider,
    private val memoryManager: ConversationMemoryManager
) {
    suspend fun prepareStream(
        rawUserPrompt: String,
        settings: SaarthiSettingsState,
        forceCloud: Boolean = false
    ): OrchestratedResponseStream {
        val localLoaded = localProvider.modelState.value is ModelLoadState.Loaded
        val cloudConfigured = cloudProvider.isConfigured(settings)

        val decision = AiRoutingPolicy.decide(
            prompt = rawUserPrompt,
            settings = settings,
            isLocalModelLoaded = localLoaded,
            isCloudConfigured = cloudConfigured,
            forceCloud = forceCloud
        )

        val relevantMemories = if (settings.memoryEnabled) {
            memoryManager.retrieveRelevantMemories(
                query = rawUserPrompt,
                forCloud = decision.target == InferenceSource.CLOUD,
                limit = 4
            )
        } else {
            emptyList()
        }

        val assembledPrompt = ContextAssembler.assemblePrompt(
            userMessage = rawUserPrompt,
            settings = settings,
            memories = relevantMemories,
            target = decision.target,
            includePrivateContext = decision.includePrivateContext
        )

        val chunkFlow = flow {
            if (decision.target == InferenceSource.CLOUD) {
                var emittedAny = false
                var cloudFailedMessage: String? = null

                cloudProvider.streamResponse(assembledPrompt, settings)
                    .catch { err ->
                        cloudFailedMessage = err.localizedMessage ?: "Cloud provider unreachable."
                    }
                    .collect { chunk ->
                        emittedAny = true
                        emit(OrchestratedChunk(text = chunk, source = InferenceSource.CLOUD))
                    }

                if (!emittedAny && cloudFailedMessage != null) {
                    // Graceful fallback to local Gemma 3n
                    val fallbackPrompt = ContextAssembler.assemblePrompt(
                        userMessage = rawUserPrompt,
                        settings = settings,
                        memories = relevantMemories,
                        target = InferenceSource.LOCAL,
                        includePrivateContext = true
                    )
                    val state = localProvider.ensureLoaded()
                    if (state is ModelLoadState.Loaded) {
                        emit(
                            OrchestratedChunk(
                                text = "",
                                source = InferenceSource.LOCAL,
                                fellBackFromCloud = true,
                                fallbackNote = "Cloud unavailable ($cloudFailedMessage). Fell back to local Gemma 3n."
                            )
                        )
                        emitAll(
                            flow {
                                localProvider.streamResponse(fallbackPrompt).collect { token ->
                                    emit(
                                        OrchestratedChunk(
                                            text = token,
                                            source = InferenceSource.LOCAL,
                                            fellBackFromCloud = true
                                        )
                                    )
                                }
                            }
                        )
                    } else {
                        throw IllegalStateException(
                            "Cloud failed ($cloudFailedMessage) and local Gemma 3n is not loaded."
                        )
                    }
                }
            } else {
                val state = localProvider.ensureLoaded()
                when (state) {
                    is ModelLoadState.Loaded -> {
                        localProvider.streamResponse(assembledPrompt).collect { token ->
                            emit(OrchestratedChunk(text = token, source = InferenceSource.LOCAL))
                        }
                    }
                    is ModelLoadState.NotLoaded -> {
                        throw ModelUnavailableException(
                            "Local Gemma 3n model file not found at:\n${state.expectedPath}\n\nPlace gemma-3n-E2B-it-int4.task in internal storage, then tap Model in Settings to load."
                        )
                    }
                    is ModelLoadState.Error -> {
                        throw ModelUnavailableException(
                            "Unable to load local Gemma 3n model: ${state.message}"
                        )
                    }
                    is ModelLoadState.Loading -> {
                        throw ModelUnavailableException(
                            "Local Gemma 3n is still initializing. Please retry in a moment."
                        )
                    }
                }
            }
        }

        return OrchestratedResponseStream(
            initialSource = decision.target,
            routeReason = decision.reason,
            chunks = chunkFlow
        )
    }
}

class ModelUnavailableException(message: String) : IllegalStateException(message)
