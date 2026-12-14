package com.example.ui

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.data.SaarthiRepository
import com.example.data.ai.LlmEngine
import com.example.data.ai.ModelLoadState
import com.example.data.ai.PromptFormatter
import com.example.data.local.ChatMessageEntity
import com.example.data.local.NotificationItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.preferences.PersonalizationSettings
import com.example.data.preferences.ResponseStyle
import com.example.data.preferences.SaarthiSettingsState
import com.example.data.preferences.SettingsPreferencesRepository
import com.example.data.preferences.UserProfile
import com.example.data.profile.ProfileLocalHelper
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "SaarthiViewModel"
private const val STREAMING_MESSAGE_ID = -1001L
private const val STREAM_UI_THROTTLE_MS = 33L

enum class OrbMode {
    LISTENING,
    THINKING
}

@Immutable
data class HomeUiState(
    val reminders: List<ReminderEntity> = emptyList(),
    val notifications: List<NotificationItemEntity> = emptyList(),
    val latestAssistantMessage: ChatMessageEntity? = null,
    val profile: UserProfile = UserProfile(),
    val personalization: PersonalizationSettings = PersonalizationSettings()
) {
    val dueRemindersCount: Int
        get() = reminders.count { !it.isCompleted }

    val nextDueReminder: ReminderEntity?
        get() = reminders.firstOrNull { !it.isCompleted }

    val unreadNotificationsCount: Int
        get() = notifications.count { it.isUnread }
}

@Immutable
data class SettingsUiState(
    val settings: SaarthiSettingsState = SaarthiSettingsState(),
    val modelState: ModelLoadState = ModelLoadState.NotLoaded("")
)

@Immutable
data class ChatHeaderOrbState(
    val assistantDisplayName: String = PersonalizationSettings.DEFAULT_ASSISTANT_NAME,
    val orbMode: OrbMode = OrbMode.LISTENING,
    val isModelLoading: Boolean = false,
    val isGenerating: Boolean = false,
    val microphoneAccess: Boolean = true
)

@Immutable
data class ChatThreadState(
    val messages: List<ChatMessageEntity> = emptyList(),
    val streamingMessage: ChatMessageEntity? = null,
    val assistantDisplayName: String = PersonalizationSettings.DEFAULT_ASSISTANT_NAME
) {
    val isEmpty: Boolean
        get() = messages.isEmpty() && streamingMessage == null
}

@Immutable
data class EditingMessageState(
    val messageId: Long,
    val originalBody: String
)

class SaarthiViewModel(
    private val repository: SaarthiRepository,
    private val settingsRepository: SettingsPreferencesRepository,
    private val llmEngine: LlmEngine
) : ViewModel() {

    private val orbModeFlow = MutableStateFlow(OrbMode.LISTENING)
    private val isGeneratingFlow = MutableStateFlow(false)
    private val streamingMessageFlow = MutableStateFlow<ChatMessageEntity?>(null)
    private val _editingMessage = MutableStateFlow<EditingMessageState?>(null)
    val editingMessage: StateFlow<EditingMessageState?> = _editingMessage.asStateFlow()

    private var activeGenerationJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            if (!settingsRepository.isDemoDataCleaned()) {
                repository.removeLegacyDemoDataOnce()
                settingsRepository.markDemoDataCleaned()
            }
        }
        viewModelScope.launch {
            llmEngine.loadModel()
        }
    }

    private val latestPersistedAssistantFlow = repository.messages
        .map { list -> list.lastOrNull { !it.isFromUser } }
        .distinctUntilChanged()

    private val assistantNameFlow = settingsRepository.settingsFlow
        .map { it.personalization.effectiveAssistantName }
        .distinctUntilChanged()

    /**
     * Isolated Home state — unaffected by live streaming tokens or composer typing.
     */
    val homeState: StateFlow<HomeUiState> = combine(
        repository.reminders,
        repository.notifications,
        latestPersistedAssistantFlow,
        settingsRepository.settingsFlow
    ) { reminders, notifications, latestAssistant, settings ->
        HomeUiState(
            reminders = reminders,
            notifications = notifications,
            latestAssistantMessage = latestAssistant,
            profile = settings.profile,
            personalization = settings.personalization
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = HomeUiState()
    )

    /**
     * Isolated Settings state — unaffected by chat thread updates or streaming tokens.
     */
    val settingsState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsFlow,
        llmEngine.modelState
    ) { settings, modelState ->
        SettingsUiState(
            settings = settings,
            modelState = modelState
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = SettingsUiState(modelState = llmEngine.modelState.value)
    )

    /**
     * Isolated Chat Header & Orb state — updates only when busy/orb/name flags change,
     * NOT on every streamed token.
     */
    val chatHeaderOrbState: StateFlow<ChatHeaderOrbState> = combine(
        assistantNameFlow,
        orbModeFlow,
        llmEngine.modelState.map { it is ModelLoadState.Loading }.distinctUntilChanged(),
        isGeneratingFlow,
        settingsRepository.settingsFlow.map { it.microphoneAccess }.distinctUntilChanged()
    ) { assistantName, orbMode, isModelLoading, isGenerating, micAccess ->
        ChatHeaderOrbState(
            assistantDisplayName = assistantName,
            orbMode = orbMode,
            isModelLoading = isModelLoading,
            isGenerating = isGenerating,
            microphoneAccess = micAccess
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ChatHeaderOrbState()
    )

    /**
     * Isolated Chat Thread state — streams token updates into the message list only,
     * keeping the message composer isolated from token recompositions.
     */
    val chatThreadState: StateFlow<ChatThreadState> = combine(
        repository.messages,
        streamingMessageFlow,
        assistantNameFlow
    ) { persisted, streaming, assistantName ->
        ChatThreadState(
            messages = persisted,
            streamingMessage = streaming,
            assistantDisplayName = assistantName
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000L),
        initialValue = ChatThreadState()
    )

    fun reloadModel(customPath: String = llmEngine.currentModelPath) {
        viewModelScope.launch {
            llmEngine.loadModel(customPath)
        }
    }

    fun toggleOrbMode() {
        if (isGeneratingFlow.value || llmEngine.modelState.value is ModelLoadState.Loading) return
        orbModeFlow.value = when (orbModeFlow.value) {
            OrbMode.LISTENING -> OrbMode.THINKING
            OrbMode.THINKING -> OrbMode.LISTENING
        }
    }

    fun setOrbListening() {
        orbModeFlow.value = OrbMode.LISTENING
    }

    fun startEditingMessage(message: ChatMessageEntity) {
        if (!message.isFromUser) return
        _editingMessage.value = EditingMessageState(
            messageId = message.id,
            originalBody = message.body
        )
    }

    fun cancelEditingMessage() {
        _editingMessage.value = null
    }

    fun stopGeneration() {
        activeGenerationJob?.cancel()
    }

    /**
     * Submits either a new prompt or saves & resends an edited user message without creating duplicates.
     */
    fun submitPrompt(prompt: String) {
        val cleaned = prompt.trim()
        if (cleaned.isEmpty() || isGeneratingFlow.value) return

        val editing = _editingMessage.value
        _editingMessage.value = null

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch(Dispatchers.Default) {
            isGeneratingFlow.value = true
            orbModeFlow.value = OrbMode.THINKING

            try {
                if (editing != null) {
                    val updated = repository.updateUserMessageAndTruncateAfter(
                        messageId = editing.messageId,
                        newBody = cleaned
                    )
                    if (!updated) {
                        repository.insertUserMessage(cleaned)
                    }
                } else {
                    repository.insertUserMessage(cleaned)
                }

                runLocalModelForPrompt(cleaned)
            } catch (e: CancellationException) {
                throw e
            } finally {
                streamingMessageFlow.value = null
                isGeneratingFlow.value = false
                orbModeFlow.value = OrbMode.LISTENING
            }
        }
    }

    /**
     * Regenerates an assistant response using its preceding user message without duplicating the prompt.
     */
    fun regenerateResponse(assistantMessageId: Long) {
        if (isGeneratingFlow.value) return
        _editingMessage.value = null

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch(Dispatchers.Default) {
            isGeneratingFlow.value = true
            orbModeFlow.value = OrbMode.THINKING

            try {
                val userPrompt = repository.prepareRegenerateAssistantMessage(assistantMessageId)
                if (userPrompt != null) {
                    runLocalModelForPrompt(userPrompt)
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                streamingMessageFlow.value = null
                isGeneratingFlow.value = false
                orbModeFlow.value = OrbMode.LISTENING
            }
        }
    }

    private suspend fun runLocalModelForPrompt(rawUserPrompt: String) {
        val loadedState = when (val current = llmEngine.modelState.value) {
            is ModelLoadState.Loaded -> current
            else -> llmEngine.loadModel()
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
                val currentSettings = settingsRepository.settingsFlow.first()
                val formattedPrompt = PromptFormatter.buildPrompt(
                    userMessage = rawUserPrompt,
                    personalization = currentSettings.personalization,
                    profile = currentSettings.profile
                )

                val buffer = StringBuilder()
                val startTimeLabel = repository.currentTimeLabel()
                val startCreatedAt = System.currentTimeMillis()
                var lastEmitMs = 0L

                streamingMessageFlow.value = ChatMessageEntity(
                    id = STREAMING_MESSAGE_ID,
                    isFromUser = false,
                    body = "…",
                    timestampLabel = startTimeLabel,
                    createdAt = startCreatedAt
                )

                try {
                    llmEngine.generateResponseStream(formattedPrompt).collect { tokenChunk ->
                        buffer.append(tokenChunk)
                        val now = System.currentTimeMillis()
                        if (lastEmitMs == 0L || now - lastEmitMs >= STREAM_UI_THROTTLE_MS) {
                            lastEmitMs = now
                            streamingMessageFlow.value = ChatMessageEntity(
                                id = STREAMING_MESSAGE_ID,
                                isFromUser = false,
                                body = buffer.toString(),
                                timestampLabel = startTimeLabel,
                                createdAt = startCreatedAt
                            )
                        }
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
                } catch (e: CancellationException) {
                    // User tapped Stop Generation: persist partial response if any tokens arrived
                    val partial = buffer.toString().trim()
                    streamingMessageFlow.value = null
                    if (partial.isNotEmpty()) {
                        withContext(NonCancellable) {
                            repository.insertAssistantMessage(body = partial)
                        }
                    }
                    throw e
                } catch (e: Exception) {
                    Log.e(TAG, "Local LLM inference failed", e)
                    streamingMessageFlow.value = null
                    repository.insertAssistantMessage(
                        body = "Inference error: ${e.localizedMessage ?: "Failed to generate response."}"
                    )
                }
            }
        }
    }

    fun clearConversation() {
        activeGenerationJob?.cancel()
        streamingMessageFlow.value = null
        isGeneratingFlow.value = false
        _editingMessage.value = null
        viewModelScope.launch(Dispatchers.IO) {
            repository.clearConversation()
        }
    }

    // Reminders & Notifications
    fun addReminder(title: String, timeLabel: String) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.addReminder(title, timeLabel)
        }
    }

    fun toggleReminder(id: Long, completed: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.toggleReminder(id, completed)
        }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.deleteReminder(id)
        }
    }

    fun markNotificationRead(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.markNotificationRead(id)
        }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch(Dispatchers.IO) {
            repository.markAllNotificationsRead()
        }
    }

    // Profile & Personalization Settings
    fun updateProfile(
        preferredName: String,
        fullName: String,
        preferredFormOfAddress: String
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.updateProfile(
                preferredName = preferredName,
                fullName = fullName,
                preferredFormOfAddress = preferredFormOfAddress
            )
        }
    }

    fun setProfileImagePath(path: String) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setProfileImagePath(path)
        }
    }

    fun removeProfileImage() {
        viewModelScope.launch(Dispatchers.IO) {
            val currentPath = settingsRepository.settingsFlow.first().profile.profileImagePath
            ProfileLocalHelper.deleteProfilePhoto(currentPath)
            settingsRepository.setProfileImagePath("")
        }
    }

    fun setAssistantDisplayName(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setAssistantDisplayName(name)
        }
    }

    fun setResponseStyle(style: ResponseStyle) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setResponseStyle(style)
        }
    }

    fun setGreetingPersonalizationEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setGreetingPersonalizationEnabled(enabled)
        }
    }

    fun setIdentitySuggestionEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setIdentitySuggestionEnabled(enabled)
        }
    }

    fun resetPersonalization() {
        viewModelScope.launch(Dispatchers.IO) {
            val currentPath = settingsRepository.settingsFlow.first().profile.profileImagePath
            ProfileLocalHelper.deleteProfilePhoto(currentPath)
            settingsRepository.resetPersonalization()
        }
    }

    // Privacy & Permissions Settings
    fun setLocalMemoryOnly(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setLocalMemoryOnly(enabled) }
    }

    fun setAutoClearVoiceAudio(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setAutoClearVoiceAudio(enabled) }
    }

    fun setMicrophoneAccess(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setMicrophoneAccess(enabled) }
    }

    fun setNotificationsDigest(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setNotificationsDigest(enabled) }
    }

    fun setCalendarAndReminders(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setCalendarAndReminders(enabled) }
    }

    fun setCloudFallback(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setCloudFallback(enabled) }
    }

    override fun onCleared() {
        activeGenerationJob?.cancel()
        llmEngine.close()
        super.onCleared()
    }

    class Factory(
        private val repository: SaarthiRepository,
        private val settingsRepository: SettingsPreferencesRepository,
        private val llmEngine: LlmEngine
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SaarthiViewModel(repository, settingsRepository, llmEngine) as T
        }
    }
}
