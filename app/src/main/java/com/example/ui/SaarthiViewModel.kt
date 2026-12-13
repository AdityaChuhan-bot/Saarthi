package com.example.ui

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.SaarthiRepository
import com.example.data.ai.LlmManager
import com.example.data.ai.ModelLoadState
import com.example.data.local.ChatMessageEntity
import com.example.data.local.NotificationItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.preferences.SaarthiSettingsState
import com.example.data.preferences.SettingsPreferencesRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "SaarthiViewModel"
private const val STREAMING_MESSAGE_ID = -1001L

enum class OrbMode {
    LISTENING,
    THINKING
}

data class SaarthiUiState(
    val messages: List<ChatMessageEntity> = emptyList(),
    val reminders: List<ReminderEntity> = emptyList(),
    val notifications: List<NotificationItemEntity> = emptyList(),
    val settings: SaarthiSettingsState = SaarthiSettingsState(),
    val modelState: ModelLoadState = ModelLoadState.NotLoaded(""),
    val orbMode: OrbMode = OrbMode.LISTENING,
    val isGenerating: Boolean = false
) {
    val isModelLoading: Boolean
        get() = modelState is ModelLoadState.Loading

    val isBusy: Boolean
        get() = isModelLoading || isGenerating

    val dueRemindersCount: Int
        get() = reminders.count { !it.isCompleted }

    val nextDueReminder: ReminderEntity?
        get() = reminders.firstOrNull { !it.isCompleted }

    val unreadNotificationsCount: Int
        get() = notifications.count { it.isUnread }

    val latestAssistantMessage: ChatMessageEntity?
        get() = messages.lastOrNull { !it.isFromUser }
}

private data class RuntimeState(
    val modelState: ModelLoadState,
    val orbMode: OrbMode,
    val isGenerating: Boolean,
    val streamingMessage: ChatMessageEntity?
)

class SaarthiViewModel(
    private val repository: SaarthiRepository,
    private val settingsRepository: SettingsPreferencesRepository,
    private val llmManager: LlmManager
) : ViewModel() {

    private val orbModeFlow = MutableStateFlow(OrbMode.LISTENING)
    private val isGeneratingFlow = MutableStateFlow(false)
    private val streamingMessageFlow = MutableStateFlow<ChatMessageEntity?>(null)
    private var activeGenerationJob: Job? = null

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
        }
        viewModelScope.launch {
            llmManager.loadModel()
        }
    }

    private val runtimeStateFlow = combine(
        llmManager.modelState,
        orbModeFlow,
        isGeneratingFlow,
        streamingMessageFlow
    ) { modelState, orbMode, isGenerating, streamingMsg ->
        RuntimeState(
            modelState = modelState,
            orbMode = orbMode,
            isGenerating = isGenerating,
            streamingMessage = streamingMsg
        )
    }

    val uiState: StateFlow<SaarthiUiState> = combine(
        repository.messages,
        repository.reminders,
        repository.notifications,
        settingsRepository.settingsFlow,
        runtimeStateFlow
    ) { persistedMessages, reminders, notifications, settings, runtime ->
        val displayMessages = if (runtime.streamingMessage != null) {
            persistedMessages + runtime.streamingMessage
        } else {
            persistedMessages
        }
        SaarthiUiState(
            messages = displayMessages,
            reminders = reminders,
            notifications = notifications,
            settings = settings,
            modelState = runtime.modelState,
            orbMode = runtime.orbMode,
            isGenerating = runtime.isGenerating
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SaarthiUiState(modelState = llmManager.modelState.value)
    )

    fun reloadModel(customPath: String = llmManager.currentModelPath) {
        viewModelScope.launch {
            llmManager.loadModel(customPath)
        }
    }

    fun toggleOrbMode() {
        if (isGeneratingFlow.value || llmManager.modelState.value is ModelLoadState.Loading) return
        orbModeFlow.value = when (orbModeFlow.value) {
            OrbMode.LISTENING -> OrbMode.THINKING
            OrbMode.THINKING -> OrbMode.LISTENING
        }
    }

    fun setOrbListening() {
        orbModeFlow.value = OrbMode.LISTENING
    }

    fun sendPrompt(prompt: String) {
        val cleaned = prompt.trim()
        if (cleaned.isEmpty() || isGeneratingFlow.value) return

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch {
            isGeneratingFlow.value = true
            orbModeFlow.value = OrbMode.THINKING

            try {
                repository.insertUserMessage(cleaned)

                val loadedState = when (val current = llmManager.modelState.value) {
                    is ModelLoadState.Loaded -> current
                    else -> llmManager.loadModel()
                }

                when (loadedState) {
                    is ModelLoadState.NotLoaded -> {
                        repository.insertAssistantMessage(
                            body = "Local Gemma 3n model file not found at:\n${loadedState.expectedPath}\n\nPlace gemma-3n-E2B-it-int4.task in internal storage, then tap Model in Settings to load."
                        )
                    }

                    is ModelLoadState.Error -> {
                        repository.insertAssistantMessage(
                            body = "Unable to load local Gemma 3n model: ${loadedState.message}"
                        )
                    }

                    is ModelLoadState.Loading -> {
                        repository.insertAssistantMessage(
                            body = "Model is still initializing. Please retry in a moment."
                        )
                    }

                    is ModelLoadState.Loaded -> {
                        val buffer = StringBuilder()
                        val startTimeLabel = repository.currentTimeLabel()
                        streamingMessageFlow.value = ChatMessageEntity(
                            id = STREAMING_MESSAGE_ID,
                            isFromUser = false,
                            body = "…",
                            timestampLabel = startTimeLabel,
                            createdAt = System.currentTimeMillis()
                        )

                        llmManager.generateResponseStream(cleaned).collect { tokenChunk ->
                            buffer.append(tokenChunk)
                            streamingMessageFlow.value = ChatMessageEntity(
                                id = STREAMING_MESSAGE_ID,
                                isFromUser = false,
                                body = buffer.toString(),
                                timestampLabel = startTimeLabel,
                                createdAt = System.currentTimeMillis()
                            )
                        }

                        val finalResponse = buffer.toString().trim()
                        streamingMessageFlow.value = null
                        if (finalResponse.isNotEmpty()) {
                            repository.insertAssistantMessage(body = finalResponse)
                        } else {
                            repository.insertAssistantMessage(
                                body = "The local model returned an empty response."
                            )
                        }
                    }
                }
            } catch (e: CancellationException) {
                streamingMessageFlow.value = null
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Local LLM inference failed", e)
                streamingMessageFlow.value = null
                repository.insertAssistantMessage(
                    body = "Inference error: ${e.localizedMessage ?: "Failed to generate response."}"
                )
            } finally {
                streamingMessageFlow.value = null
                isGeneratingFlow.value = false
                orbModeFlow.value = OrbMode.LISTENING
            }
        }
    }

    fun invitePriya(messageId: Long) {
        viewModelScope.launch {
            repository.invitePriyaForEvent(messageId)
        }
    }

    fun resetConversation() {
        activeGenerationJob?.cancel()
        streamingMessageFlow.value = null
        isGeneratingFlow.value = false
        viewModelScope.launch {
            repository.resetConversation()
        }
    }

    fun addReminder(title: String, timeLabel: String) {
        viewModelScope.launch {
            repository.addReminder(title, timeLabel)
        }
    }

    fun toggleReminder(id: Long, completed: Boolean) {
        viewModelScope.launch {
            repository.toggleReminder(id, completed)
        }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch {
            repository.deleteReminder(id)
        }
    }

    fun markNotificationRead(id: Long) {
        viewModelScope.launch {
            repository.markNotificationRead(id)
        }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch {
            repository.markAllNotificationsRead()
        }
    }

    fun setLocalMemoryOnly(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setLocalMemoryOnly(enabled) }
    }

    fun setAutoClearVoiceAudio(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setAutoClearVoiceAudio(enabled) }
    }

    fun setMicrophoneAccess(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setMicrophoneAccess(enabled) }
    }

    fun setNotificationsDigest(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setNotificationsDigest(enabled) }
    }

    fun setCalendarAndReminders(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setCalendarAndReminders(enabled) }
    }

    fun setCloudFallback(enabled: Boolean) {
        viewModelScope.launch { settingsRepository.setCloudFallback(enabled) }
    }

    override fun onCleared() {
        activeGenerationJob?.cancel()
        llmManager.close()
        super.onCleared()
    }

    class Factory(
        private val repository: SaarthiRepository,
        private val settingsRepository: SettingsPreferencesRepository,
        private val llmManager: LlmManager
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SaarthiViewModel(repository, settingsRepository, llmManager) as T
        }
    }
}
