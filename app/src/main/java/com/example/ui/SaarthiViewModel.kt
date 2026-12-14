package com.example.ui

import android.util.Log
import androidx.compose.runtime.Immutable
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.example.actions.ActionExecutor
import com.example.actions.ActionHistoryRepository
import com.example.actions.ActionId
import com.example.actions.ActionRequest
import com.example.actions.ActionResult
import com.example.actions.ApprovalManager
import com.example.actions.CapabilityDescriptor
import com.example.actions.CapabilityRegistry
import com.example.actions.PendingApproval
import com.example.automation.AutomationScheduler
import com.example.data.SaarthiRepository
import com.example.data.ai.LlmEngine
import com.example.data.ai.ModelLoadState
import com.example.data.ai.PromptFormatter
import com.example.data.ai.hybrid.ActionIntentPlanner
import com.example.data.ai.hybrid.AiOrchestrator
import com.example.data.ai.hybrid.CloudAiProvider
import com.example.data.ai.hybrid.InferenceSource
import com.example.data.ai.hybrid.LocalGemmaProvider
import com.example.data.ai.hybrid.ModelUnavailableException
import com.example.data.local.ActionHistoryEntity
import com.example.data.local.AutomationRoutineEntity
import com.example.data.local.CallRuleEntity
import com.example.data.local.CallScreeningLogEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MemoryEntryEntity
import com.example.data.local.NotificationAppFilterEntity
import com.example.data.local.NotificationItemEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.RoutineExecutionEntity
import com.example.data.local.SavedLocationEntity
import com.example.data.preferences.CloudProviderType
import com.example.data.preferences.PersonalizationSettings
import com.example.data.preferences.ResponseStyle
import com.example.data.preferences.SaarthiSettingsState
import com.example.data.preferences.SettingsPreferencesRepository
import com.example.data.preferences.UserProfile
import com.example.data.profile.ProfileLocalHelper
import com.example.integrations.calendar.CalendarIntegration
import com.example.integrations.calendar.CalendarQueryResult
import com.example.integrations.calendar.FreeTimeSlot
import com.example.integrations.calendar.SaarthiCalendarEvent
import com.example.integrations.contacts.ContactLookupResult
import com.example.integrations.contacts.ContactsIntegration
import com.example.integrations.contacts.SaarthiContact
import com.example.integrations.location.LocationIntegration
import com.example.integrations.location.LocationResult
import com.example.integrations.location.LocationSnapshot
import com.example.integrations.telephony.TelephonyIntegration
import com.example.memory.ConversationMemoryManager
import com.example.memory.MemoryCategory
import com.example.memory.MemorySaveResult
import com.example.security.CredentialStore
import com.example.security.SecureCredentialStore
import com.example.voice.SaarthiVoiceManager
import com.example.voice.VoiceUiState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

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
    val personalization: PersonalizationSettings = PersonalizationSettings(),
    val dueRemindersCount: Int = reminders.count { !it.isCompleted },
    val nextDueReminder: ReminderEntity? = reminders.firstOrNull { !it.isCompleted },
    val unreadNotificationsCount: Int = notifications.count { it.isUnread },
    val notificationSendersSummary: String = buildSendersSummary(notifications)
) {
    companion object {
        fun buildSendersSummary(notifications: List<NotificationItemEntity>): String {
            if (notifications.isEmpty()) return ""
            val activeList = notifications.filter { it.isUnread }.ifEmpty { notifications }
            val names = activeList.map { it.sender }.distinct().take(3)
            return when (names.size) {
                0 -> ""
                1 -> names[0]
                2 -> "${names[0]} & ${names[1]}"
                else -> "${names[0]}, ${names[1]} & ${names[2]}"
            }
        }
    }
}

@Immutable
data class SettingsUiState(
    val settings: SaarthiSettingsState = SaarthiSettingsState(),
    val modelState: ModelLoadState = ModelLoadState.NotLoaded(""),
    val hasCloudApiKey: Boolean = false
)

@Immutable
data class ChatHeaderOrbState(
    val assistantDisplayName: String = PersonalizationSettings.DEFAULT_ASSISTANT_NAME,
    val orbMode: OrbMode = OrbMode.LISTENING,
    val isModelLoading: Boolean = false,
    val isGenerating: Boolean = false,
    val microphoneAccess: Boolean = true,
    val isSpeaking: Boolean = false,
    val activeEngineLabel: String = "Gemma 3n · Local"
)

@Immutable
data class ChatThreadState(
    val messages: List<ChatMessageEntity> = emptyList(),
    val streamingMessage: ChatMessageEntity? = null,
    val assistantDisplayName: String = PersonalizationSettings.DEFAULT_ASSISTANT_NAME
) {
    val isEmpty: Boolean get() = messages.isEmpty() && streamingMessage == null
}

@Immutable
data class EditingMessageState(
    val messageId: Long,
    val originalBody: String
)

@Immutable
data class PermissionPromptRequest(
    val permissions: List<String>,
    val rationale: String
)

class SaarthiViewModel(
    private val repository: SaarthiRepository,
    private val settingsRepository: SettingsPreferencesRepository,
    private val llmEngine: LlmEngine,
    private val credentialStore: CredentialStore? = null,
    private val capabilityRegistry: CapabilityRegistry? = null,
    private val approvalManager: ApprovalManager = ApprovalManager(),
    private val actionHistoryRepository: ActionHistoryRepository? = null,
    private val actionExecutor: ActionExecutor? = null,
    private val contactsIntegration: ContactsIntegration? = null,
    private val calendarIntegration: CalendarIntegration? = null,
    private val locationIntegration: LocationIntegration? = null,
    private val telephonyIntegration: TelephonyIntegration? = null,
    private val memoryManager: ConversationMemoryManager? = null,
    private val automationScheduler: AutomationScheduler? = null,
    private val voiceManager: SaarthiVoiceManager? = null
) : ViewModel() {

    private val localProvider = LocalGemmaProvider(llmEngine)
    private val cloudProvider = credentialStore?.let { CloudAiProvider(it) }
    private val orchestrator = if (cloudProvider != null && memoryManager != null) {
        AiOrchestrator(localProvider, cloudProvider, memoryManager)
    } else {
        null
    }

    private val orbModeFlow = MutableStateFlow(OrbMode.LISTENING)
    private val isGeneratingFlow = MutableStateFlow(false)
    private val streamingMessageFlow = MutableStateFlow<ChatMessageEntity?>(null)
    private val _editingMessage = MutableStateFlow<EditingMessageState?>(null)
    val editingMessage: StateFlow<EditingMessageState?> = _editingMessage.asStateFlow()

    val pendingApproval: StateFlow<PendingApproval?> = approvalManager.pendingApproval

    private val _permissionPrompt = MutableStateFlow<PermissionPromptRequest?>(null)
    val permissionPrompt: StateFlow<PermissionPromptRequest?> = _permissionPrompt.asStateFlow()

    private val _hasCloudApiKey = MutableStateFlow(false)
    val hasCloudApiKey: StateFlow<Boolean> = _hasCloudApiKey.asStateFlow()

    private val _capabilities = MutableStateFlow<List<CapabilityDescriptor>>(emptyList())
    val capabilities: StateFlow<List<CapabilityDescriptor>> = _capabilities.asStateFlow()

    private val _contactsResults = MutableStateFlow<List<SaarthiContact>>(emptyList())
    val contactsResults: StateFlow<List<SaarthiContact>> = _contactsResults.asStateFlow()

    private val _calendarEvents = MutableStateFlow<List<SaarthiCalendarEvent>>(emptyList())
    val calendarEvents: StateFlow<List<SaarthiCalendarEvent>> = _calendarEvents.asStateFlow()

    private val _calendarFreeSlots = MutableStateFlow<List<FreeTimeSlot>>(emptyList())
    val calendarFreeSlots: StateFlow<List<FreeTimeSlot>> = _calendarFreeSlots.asStateFlow()

    private val _calendarConflictsCount = MutableStateFlow(0)
    val calendarConflictsCount: StateFlow<Int> = _calendarConflictsCount.asStateFlow()

    private val _currentLocation = MutableStateFlow<LocationSnapshot?>(null)
    val currentLocation: StateFlow<LocationSnapshot?> = _currentLocation.asStateFlow()

    private val _hubFeedback = MutableStateFlow<String?>(null)
    val hubFeedback: StateFlow<String?> = _hubFeedback.asStateFlow()

    val voiceState: StateFlow<VoiceUiState> = voiceManager?.state
        ?: MutableStateFlow(VoiceUiState()).asStateFlow()

    val actionHistory: StateFlow<List<ActionHistoryEntity>> =
        (actionHistoryRepository?.history ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val memories: StateFlow<List<MemoryEntryEntity>> =
        (memoryManager?.memories ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val savedLocations: StateFlow<List<SavedLocationEntity>> =
        (locationIntegration?.savedLocations ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val callRules: StateFlow<List<CallRuleEntity>> =
        (telephonyIntegration?.rules ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val callScreeningLogs: StateFlow<List<CallScreeningLogEntity>> =
        (telephonyIntegration?.screeningLogs ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val routines: StateFlow<List<AutomationRoutineEntity>> =
        (automationScheduler?.routines ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val routineExecutions: StateFlow<List<RoutineExecutionEntity>> =
        (automationScheduler?.executions ?: flowOf(emptyList()))
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    val notificationAppFilters: StateFlow<List<NotificationAppFilterEntity>> =
        repository.notificationAppFilters
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), emptyList())

    private var activeGenerationJob: Job? = null
    private var refreshCapabilitiesJob: Job? = null

    init {
        viewModelScope.launch(Dispatchers.IO) {
            _hasCloudApiKey.value = credentialStore?.hasSecret(SecureCredentialStore.ALIAS_CLOUD_API_KEY) ?: false
            if (!settingsRepository.isDemoDataCleaned()) {
                repository.removeLegacyDemoDataOnce()
                settingsRepository.markDemoDataCleaned()
            }
            val currentSettings = settingsRepository.settingsFlow.first()
            memoryManager?.applyRetention(currentSettings.memoryRetentionDays)
            if (currentSettings.voiceLanguageTag.isNotBlank()) {
                voiceManager?.setLanguage(currentSettings.voiceLanguageTag)
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            // Let initial UI frames settle smoothly at 120Hz before loading the multi-GB Gemma model
            kotlinx.coroutines.delay(900L)
            llmEngine.loadModel()
        }
        viewModelScope.launch {
            combine(
                settingsRepository.settingsFlow,
                llmEngine.modelState,
                _hasCloudApiKey
            ) { settings, modelState, hasKey ->
                capabilityRegistry?.snapshot(modelState, settings, hasKey).orEmpty()
            }
                .conflate()
                .flowOn(Dispatchers.IO)
                .collect { descriptors ->
                    _capabilities.value = descriptors
                }
        }
    }

    private val latestPersistedAssistantFlow = repository.messages
        .map { list -> list.lastOrNull { !it.isFromUser } }
        .distinctUntilChanged()

    private val assistantNameFlow = settingsRepository.settingsFlow
        .map { it.personalization.effectiveAssistantName }
        .distinctUntilChanged()

    val assistantDisplayName: StateFlow<String> = assistantNameFlow
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000L),
            PersonalizationSettings.DEFAULT_ASSISTANT_NAME
        )

    private val homeIdentityFlow = settingsRepository.settingsFlow
        .map { it.profile to it.personalization }
        .distinctUntilChanged()

    val homeState: StateFlow<HomeUiState> = combine(
        repository.reminders,
        repository.notifications,
        latestPersistedAssistantFlow,
        homeIdentityFlow
    ) { reminders, notifications, latestAssistant, (profile, personalization) ->
        HomeUiState(
            reminders = reminders,
            notifications = notifications,
            latestAssistantMessage = latestAssistant,
            profile = profile,
            personalization = personalization,
            dueRemindersCount = reminders.count { !it.isCompleted },
            nextDueReminder = reminders.firstOrNull { !it.isCompleted },
            unreadNotificationsCount = notifications.count { it.isUnread },
            notificationSendersSummary = HomeUiState.buildSendersSummary(notifications)
        )
    }
        .flowOn(Dispatchers.Default)
        .distinctUntilChanged()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), HomeUiState())

    val settingsState: StateFlow<SettingsUiState> = combine(
        settingsRepository.settingsFlow,
        llmEngine.modelState,
        _hasCloudApiKey
    ) { settings, modelState, hasKey ->
        SettingsUiState(
            settings = settings,
            modelState = modelState,
            hasCloudApiKey = hasKey
        )
    }.stateIn(
        viewModelScope,
        SharingStarted.WhileSubscribed(5_000L),
        SettingsUiState(modelState = llmEngine.modelState.value, hasCloudApiKey = _hasCloudApiKey.value)
    )

    val chatHeaderOrbState: StateFlow<ChatHeaderOrbState> = combine(
        assistantNameFlow,
        orbModeFlow,
        llmEngine.modelState.map { it is ModelLoadState.Loading }.distinctUntilChanged(),
        isGeneratingFlow,
        settingsRepository.settingsFlow.map {
            Triple(it.microphoneAccess, it.localOnlyMode, it.cloudFallback)
        }.distinctUntilChanged(),
        voiceState.map { it.isSpeaking }.distinctUntilChanged()
    ) { values ->
        val assistantName = values[0] as String
        val orbMode = values[1] as OrbMode
        val isLoading = values[2] as Boolean
        val isGenerating = values[3] as Boolean
        @Suppress("UNCHECKED_CAST")
        val flags = values[4] as Triple<Boolean, Boolean, Boolean>
        val isSpeaking = values[5] as Boolean
        val engineLabel = if (!flags.second && flags.third && _hasCloudApiKey.value) {
            "Hybrid · Local Gemma 3n + Cloud"
        } else {
            "Gemma 3n · On-device"
        }
        ChatHeaderOrbState(
            assistantDisplayName = assistantName,
            orbMode = orbMode,
            isModelLoading = isLoading,
            isGenerating = isGenerating,
            microphoneAccess = flags.first,
            isSpeaking = isSpeaking,
            activeEngineLabel = engineLabel
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), ChatHeaderOrbState())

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
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), ChatThreadState())

    fun refreshCapabilities() {
        val registry = capabilityRegistry ?: return
        refreshCapabilitiesJob?.cancel()
        refreshCapabilitiesJob = viewModelScope.launch(Dispatchers.IO) {
            val settings = settingsRepository.settingsFlow.first()
            val hasKey = credentialStore?.hasSecret(SecureCredentialStore.ALIAS_CLOUD_API_KEY) ?: false
            _hasCloudApiKey.value = hasKey
            _capabilities.value = registry.snapshot(llmEngine.modelState.value, settings, hasKey)
        }
    }

    fun clearHubFeedback() {
        _hubFeedback.value = null
    }

    fun clearPermissionPrompt() {
        _permissionPrompt.value = null
    }

    fun reloadModel(customPath: String = llmEngine.currentModelPath) {
        viewModelScope.launch {
            llmEngine.loadModel(customPath)
            refreshCapabilities()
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
        _editingMessage.value = EditingMessageState(messageId = message.id, originalBody = message.body)
    }

    fun cancelEditingMessage() {
        _editingMessage.value = null
    }

    fun stopGeneration() {
        activeGenerationJob?.cancel()
        voiceManager?.stopSpeaking()
    }

    fun speakMessage(text: String) {
        voiceManager?.speak(text)
    }

    fun stopSpeaking() {
        voiceManager?.stopSpeaking()
    }

    fun submitPrompt(prompt: String, forceCloud: Boolean = false) {
        val cleaned = prompt.trim()
        if (cleaned.isEmpty() || isGeneratingFlow.value) return

        val editing = _editingMessage.value
        _editingMessage.value = null
        voiceManager?.stopSpeaking()

        activeGenerationJob?.cancel()
        activeGenerationJob = viewModelScope.launch(Dispatchers.Default) {
            isGeneratingFlow.value = true
            orbModeFlow.value = OrbMode.THINKING

            try {
                if (editing != null) {
                    val updated = repository.updateUserMessageAndTruncateAfter(editing.messageId, cleaned)
                    if (!updated) repository.insertUserMessage(cleaned)
                } else {
                    repository.insertUserMessage(cleaned)
                }

                // 1. Check if prompt maps to a deterministic Android assistant ActionPlan
                val planned = if (actionExecutor != null) ActionIntentPlanner.planFromUserPrompt(cleaned) else null
                if (planned != null && planned.requests.isNotEmpty() && actionExecutor != null) {
                    val firstRequest = planned.requests.first()
                    handleActionOutcomeInChat(
                        actionExecutor.execute(firstRequest, explicitlyApproved = false),
                        planned.summary
                    )
                } else {
                    runInferenceForPrompt(cleaned, forceCloud)
                }
            } catch (e: CancellationException) {
                throw e
            } finally {
                streamingMessageFlow.value = null
                isGeneratingFlow.value = false
                orbModeFlow.value = OrbMode.LISTENING
                refreshCapabilities()
            }
        }
    }

    fun approvePendingAction(approvalId: String) {
        val executor = actionExecutor ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = executor.approveAndExecute(approvalId)
            handleActionOutcomeInChat(outcome, "Approved action")
            refreshCapabilities()
        }
    }

    fun denyPendingAction(approvalId: String) {
        val executor = actionExecutor ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = executor.denyPending(approvalId)
            if (outcome is ActionResult.Denied) {
                repository.insertAssistantMessage(body = outcome.reason, inferenceSource = InferenceSource.LOCAL.storageKey)
                _hubFeedback.value = outcome.reason
            }
        }
    }

    fun dispatchDirectAction(request: ActionRequest) {
        val executor = actionExecutor ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val outcome = executor.execute(request, explicitlyApproved = false)
            when (outcome) {
                is ActionResult.Success -> _hubFeedback.value = outcome.message
                is ActionResult.ApprovalRequired -> _hubFeedback.value =
                    "Confirmation required for '${outcome.approval.definition.title}' (${outcome.approval.definition.riskLevel.name} risk)."
                is ActionResult.PermissionRequired -> {
                    _permissionPrompt.value = PermissionPromptRequest(outcome.permissions, outcome.rationale)
                    _hubFeedback.value = outcome.rationale
                }
                is ActionResult.RoleOrSpecialAccessRequired -> _hubFeedback.value = outcome.rationale
                is ActionResult.Denied -> _hubFeedback.value = outcome.reason
                is ActionResult.Failure -> _hubFeedback.value = outcome.error
            }
            refreshCapabilities()
        }
    }

    private suspend fun handleActionOutcomeInChat(outcome: ActionResult, planSummary: String) {
        val settings = settingsRepository.settingsFlow.first()
        val messageText = when (outcome) {
            is ActionResult.Success -> outcome.message
            is ActionResult.ApprovalRequired ->
                "Prepared action: $planSummary (${outcome.approval.definition.riskLevel.name} risk). Review and approve or decline in the confirmation card below."
            is ActionResult.PermissionRequired -> {
                _permissionPrompt.value = PermissionPromptRequest(outcome.permissions, outcome.rationale)
                outcome.rationale
            }
            is ActionResult.RoleOrSpecialAccessRequired -> outcome.rationale
            is ActionResult.Denied -> outcome.reason
            is ActionResult.Failure -> outcome.error
        }
        repository.insertAssistantMessage(
            body = messageText,
            inferenceSource = InferenceSource.LOCAL.storageKey
        )
        _hubFeedback.value = messageText.take(140)
        if (settings.voiceSpokenResponses && outcome is ActionResult.Success) {
            voiceManager?.speak(messageText)
        }
    }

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
                    runInferenceForPrompt(userPrompt, forceCloud = false)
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

    private suspend fun runInferenceForPrompt(rawUserPrompt: String, forceCloud: Boolean) {
        val currentSettings = settingsRepository.settingsFlow.first()

        if (orchestrator != null) {
            val streamPlan = orchestrator.prepareStream(rawUserPrompt, currentSettings, forceCloud)
            var activeSource = streamPlan.initialSource
            val buffer = StringBuilder()
            val startTimeLabel = repository.currentTimeLabel()
            val startCreatedAt = System.currentTimeMillis()
            var lastEmitMs = 0L

            streamingMessageFlow.value = ChatMessageEntity(
                id = STREAMING_MESSAGE_ID,
                isFromUser = false,
                body = "…",
                timestampLabel = startTimeLabel,
                createdAt = startCreatedAt,
                inferenceSource = activeSource.storageKey
            )

            try {
                streamPlan.chunks.collect { chunk ->
                    activeSource = chunk.source
                    if (chunk.fallbackNote != null) {
                        _hubFeedback.value = chunk.fallbackNote
                    }
                    if (chunk.text.isNotEmpty()) {
                        buffer.append(chunk.text)
                        val now = System.currentTimeMillis()
                        if (lastEmitMs == 0L || now - lastEmitMs >= STREAM_UI_THROTTLE_MS) {
                            lastEmitMs = now
                            streamingMessageFlow.value = ChatMessageEntity(
                                id = STREAMING_MESSAGE_ID,
                                isFromUser = false,
                                body = buffer.toString(),
                                timestampLabel = startTimeLabel,
                                createdAt = startCreatedAt,
                                inferenceSource = activeSource.storageKey
                            )
                        }
                    }
                }

                val finalResponse = buffer.toString().trim()
                streamingMessageFlow.value = null
                val bodyToSave = finalResponse.ifEmpty { "The model returned an empty response." }
                repository.insertAssistantMessage(
                    body = bodyToSave,
                    inferenceSource = activeSource.storageKey
                )
                if (currentSettings.voiceSpokenResponses && finalResponse.isNotEmpty()) {
                    voiceManager?.speak(finalResponse)
                }
            } catch (e: CancellationException) {
                val partial = buffer.toString().trim()
                streamingMessageFlow.value = null
                if (partial.isNotEmpty()) {
                    withContext(NonCancellable) {
                        repository.insertAssistantMessage(
                            body = partial,
                            inferenceSource = activeSource.storageKey
                        )
                    }
                }
                throw e
            } catch (e: ModelUnavailableException) {
                streamingMessageFlow.value = null
                repository.insertAssistantMessage(
                    body = e.message ?: "Local Gemma 3n model is not available.",
                    inferenceSource = InferenceSource.LOCAL.storageKey
                )
            } catch (e: Exception) {
                Log.e(TAG, "Hybrid AI inference failed", e)
                streamingMessageFlow.value = null
                repository.insertAssistantMessage(
                    body = "Inference error: ${e.localizedMessage ?: "Failed to generate response."}",
                    inferenceSource = activeSource.storageKey
                )
            }
            return
        }

        // Direct fallback path when constructed in unit tests without orchestrator
        val loadedState = when (val current = llmEngine.modelState.value) {
            is ModelLoadState.Loaded -> current
            else -> llmEngine.loadModel()
        }
        when (loadedState) {
            is ModelLoadState.NotLoaded -> repository.insertAssistantMessage(
                body = "Local Gemma 3n model file not found at:\n${loadedState.expectedPath}\n\nPlace gemma-3n-E2B-it-int4.task in internal storage, then tap Model in Settings to load."
            )
            is ModelLoadState.Error -> repository.insertAssistantMessage(
                body = "Unable to load local Gemma 3n model: ${loadedState.message}"
            )
            is ModelLoadState.Loading -> repository.insertAssistantMessage(
                body = "Model is still initializing. Please retry in a moment."
            )
            is ModelLoadState.Loaded -> {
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
                    repository.insertAssistantMessage(body = finalResponse.ifEmpty { "The local model returned an empty response." })
                } catch (e: CancellationException) {
                    val partial = buffer.toString().trim()
                    streamingMessageFlow.value = null
                    if (partial.isNotEmpty()) {
                        withContext(NonCancellable) {
                            repository.insertAssistantMessage(body = partial)
                        }
                    }
                    throw e
                } catch (e: Exception) {
                    streamingMessageFlow.value = null
                    repository.insertAssistantMessage(body = "Inference error: ${e.localizedMessage ?: "Failed to generate response."}")
                }
            }
        }
    }

    fun clearConversation() {
        activeGenerationJob?.cancel()
        streamingMessageFlow.value = null
        isGeneratingFlow.value = false
        _editingMessage.value = null
        viewModelScope.launch(Dispatchers.IO) { repository.clearConversation() }
    }

    // Contacts, Calendar, Location Hub helpers
    fun searchContactsInHub(query: String) {
        val integration = contactsIntegration ?: return
        viewModelScope.launch(Dispatchers.IO) {
            when (val res = integration.searchContacts(query)) {
                is ContactLookupResult.Found -> {
                    _contactsResults.value = res.contacts
                    if (res.contacts.isEmpty() && query.isNotBlank()) {
                        _hubFeedback.value = "No local contacts matched '$query'."
                    }
                }
                ContactLookupResult.PermissionRequired -> _hubFeedback.value = "Grant READ_CONTACTS permission to search contacts."
                is ContactLookupResult.Error -> _hubFeedback.value = res.message
            }
        }
    }

    fun addPickedContactToResults(contact: SaarthiContact) {
        _contactsResults.value = (listOf(contact) + _contactsResults.value).distinctBy { it.id }
    }

    fun refreshCalendar(upcomingDays: Int = 7) {
        val integration = calendarIntegration ?: return
        viewModelScope.launch(Dispatchers.IO) {
            when (val res = integration.readUpcomingEvents(upcomingDays)) {
                is CalendarQueryResult.Success -> {
                    _calendarEvents.value = res.events
                    _calendarConflictsCount.value = CalendarIntegration.detectConflicts(res.events).size
                    val startWindow = System.currentTimeMillis()
                    val endWindow = Calendar.getInstance().apply {
                        set(Calendar.HOUR_OF_DAY, 21); set(Calendar.MINUTE, 0)
                    }.timeInMillis
                    _calendarFreeSlots.value = CalendarIntegration.findFreeSlots(res.events, startWindow, endWindow, 30L)
                }
                CalendarQueryResult.PermissionRequired -> _hubFeedback.value = "Grant Calendar permission to load your events."
                is CalendarQueryResult.Error -> _hubFeedback.value = res.message
            }
        }
    }

    fun refreshCurrentLocation() {
        val integration = locationIntegration ?: return
        viewModelScope.launch(Dispatchers.IO) {
            when (val res = integration.getCurrentLocation()) {
                is LocationResult.Success -> {
                    _currentLocation.value = res.snapshot
                    _hubFeedback.value = "Updated location (${res.snapshot.formattedCoordinates()})."
                }
                LocationResult.PermissionRequired -> _hubFeedback.value = "Grant foreground location permission first."
                LocationResult.LocationServicesDisabled -> _hubFeedback.value = "GPS / Location services are turned off."
                is LocationResult.Unavailable -> _hubFeedback.value = res.reason
            }
        }
    }

    fun deleteSavedLocation(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { locationIntegration?.deleteSavedLocation(id) }
    }

    // Call Screening & Telephony
    fun deleteCallRule(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { telephonyIntegration?.deleteRule(id) }
    }

    fun clearCallScreeningLogs() {
        viewModelScope.launch(Dispatchers.IO) { telephonyIntegration?.clearLogs() }
    }

    fun updateCallScreeningPolicy(silenceFailedVerification: Boolean, blockUnknown: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setCallScreeningOptions(silenceFailedVerification, blockUnknown)
        }
    }

    // Memory & Export
    fun saveMemoryManual(category: MemoryCategory, title: String, content: String, allowCloud: Boolean) {
        val manager = memoryManager ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val enabled = settingsRepository.settingsFlow.first().memoryEnabled
            when (val res = manager.saveMemory(category, title, content, enabled, allowCloud)) {
                is MemorySaveResult.Saved -> _hubFeedback.value = "Memory saved locally."
                MemorySaveResult.Disabled -> _hubFeedback.value = "Personal memory is currently disabled."
                is MemorySaveResult.RejectedSensitive -> _hubFeedback.value = res.reason
                is MemorySaveResult.Invalid -> _hubFeedback.value = res.reason
            }
        }
    }

    fun deleteMemory(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { memoryManager?.deleteMemory(id) }
    }

    suspend fun buildPersonalDataExportJson(): String {
        val manager = memoryManager ?: return "{}"
        val settings = settingsRepository.settingsFlow.first()
        return manager.exportPersonalDataJson(
            profile = settings.profile,
            messages = repository.getAllMessagesSnapshot(),
            reminders = repository.getAllRemindersSnapshot(),
            savedLocations = locationIntegration?.getSavedLocationsSnapshot().orEmpty(),
            actionHistory = actionHistoryRepository?.getAllSnapshot().orEmpty()
        )
    }

    // Automation & Routines
    fun configureDailyBriefing(enabled: Boolean, morningHour: Int = 8, eveningHour: Int = 20) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setDailyBriefingConfig(enabled, morningHour, eveningHour)
            automationScheduler?.configureDailyBriefings(enabled, morningHour, eveningHour)
            _hubFeedback.value = if (enabled) {
                "Daily briefings scheduled (${morningHour}:00 & ${eveningHour}:00) via WorkManager."
            } else {
                "Daily briefings disabled."
            }
        }
    }

    fun toggleRoutine(id: Long, enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { automationScheduler?.setRoutineEnabled(id, enabled) }
    }

    fun deleteRoutine(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { automationScheduler?.deleteRoutine(id) }
    }

    fun runRoutineNow(routine: AutomationRoutineEntity) {
        val actionId = ActionId.fromKey(routine.actionId)
        if (actionId == null) {
            _hubFeedback.value = "Routine action '${routine.actionId}' is unrecognized."
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val req = ActionRequest(
                actionId = actionId,
                parameters = emptyMap(),
                rationale = "Triggered from routine '${routine.name}'",
                source = "ROUTINE"
            )
            val outcome = actionExecutor?.execute(req, explicitlyApproved = false)
            val status = when (outcome) {
                is ActionResult.Success -> "COMPLETED"
                is ActionResult.ApprovalRequired -> "AWAITING_APPROVAL"
                else -> "FAILED"
            }
            val details = when (outcome) {
                is ActionResult.Success -> outcome.message
                is ActionResult.ApprovalRequired -> "Requires explicit approval before running."
                is ActionResult.PermissionRequired -> outcome.rationale
                is ActionResult.RoleOrSpecialAccessRequired -> outcome.rationale
                is ActionResult.Denied -> outcome.reason
                is ActionResult.Failure -> outcome.error
                null -> "Action executor unavailable."
            }
            automationScheduler?.recordRoutineExecution(routine.id, routine.name, status, details)
            _hubFeedback.value = details.take(140)
        }
    }

    // Reminders & Notifications
    fun addReminder(
        title: String,
        timeLabel: String,
        delayMinutes: Long = 0L,
        recurrenceRule: String = "NONE",
        locationLabel: String = ""
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val triggerAt = if (delayMinutes > 0L) System.currentTimeMillis() + delayMinutes * 60_000L else 0L
            val id = repository.addReminder(title, timeLabel, triggerAt, recurrenceRule, locationLabel)
            if (delayMinutes > 0L && id > 0L) {
                automationScheduler?.scheduleReminder(id, title, timeLabel, delayMinutes, recurrenceRule)
            }
        }
    }

    fun toggleReminder(id: Long, completed: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            repository.toggleReminder(id, completed)
            if (completed) automationScheduler?.cancelReminderWork(id)
        }
    }

    fun deleteReminder(id: Long) {
        viewModelScope.launch(Dispatchers.IO) {
            automationScheduler?.cancelReminderWork(id)
            repository.deleteReminder(id)
        }
    }

    fun markNotificationRead(id: Long) {
        viewModelScope.launch(Dispatchers.IO) { repository.markNotificationRead(id) }
    }

    fun toggleNotificationUnread(id: Long, unread: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { repository.toggleNotificationUnread(id, unread) }
    }

    fun markAllNotificationsRead() {
        viewModelScope.launch(Dispatchers.IO) { repository.markAllNotificationsRead() }
    }

    fun clearAllNotifications() {
        viewModelScope.launch(Dispatchers.IO) { repository.clearAllNotifications() }
    }

    fun updateNotificationAppFilter(filter: NotificationAppFilterEntity) {
        viewModelScope.launch(Dispatchers.IO) { repository.setNotificationAppFilter(filter) }
    }

    // Hybrid AI & Security Credential Settings
    fun saveCloudApiKey(apiKey: String) {
        val store = credentialStore ?: return
        viewModelScope.launch(Dispatchers.IO) {
            val saved = store.saveSecret(SecureCredentialStore.ALIAS_CLOUD_API_KEY, apiKey)
            _hasCloudApiKey.value = store.hasSecret(SecureCredentialStore.ALIAS_CLOUD_API_KEY)
            _hubFeedback.value = if (saved) {
                if (_hasCloudApiKey.value) "Cloud API key encrypted in Android Keystore." else "Cloud API key removed."
            } else {
                "Failed to encrypt API key in Android Keystore."
            }
            refreshCapabilities()
        }
    }

    fun clearCloudApiKey() {
        val store = credentialStore ?: return
        viewModelScope.launch(Dispatchers.IO) {
            store.deleteSecret(SecureCredentialStore.ALIAS_CLOUD_API_KEY)
            _hasCloudApiKey.value = false
            settingsRepository.setCloudFallback(false)
            _hubFeedback.value = "Cloud API key cleared from Android Keystore."
            refreshCapabilities()
        }
    }

    fun updateCloudProviderConfig(type: CloudProviderType, endpoint: String, model: String) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.updateCloudProviderConfig(type, endpoint, model)
            refreshCapabilities()
        }
    }

    fun setLocalOnlyMode(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setLocalOnlyMode(enabled)
            refreshCapabilities()
        }
    }

    fun setCloudSharePrivateContext(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setCloudSharePrivateContext(enabled) }
    }

    fun setMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setMemoryEnabled(enabled)
            refreshCapabilities()
        }
    }

    fun setMemoryRetentionDays(days: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setMemoryRetentionDays(days)
            memoryManager?.applyRetention(days)
        }
    }

    fun setNotificationRetentionDays(days: Int) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setNotificationRetentionDays(days) }
    }

    fun setVoiceSpokenResponses(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setVoiceSpokenResponses(enabled) }
    }

    fun setVoiceLanguageTag(tag: String) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setVoiceLanguageTag(tag)
            voiceManager?.setLanguage(tag)
        }
    }

    fun setVoiceHistoryEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setVoiceHistoryEnabled(enabled) }
    }

    // Profile & Personalization Settings
    fun updateProfile(preferredName: String, fullName: String, preferredFormOfAddress: String) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.updateProfile(preferredName, fullName, preferredFormOfAddress)
        }
    }

    fun setProfileImagePath(path: String) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setProfileImagePath(path) }
    }

    fun removeProfileImage() {
        viewModelScope.launch(Dispatchers.IO) {
            val currentPath = settingsRepository.settingsFlow.first().profile.profileImagePath
            ProfileLocalHelper.deleteProfilePhoto(currentPath)
            settingsRepository.setProfileImagePath("")
        }
    }

    fun setAssistantDisplayName(name: String) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setAssistantDisplayName(name) }
    }

    fun setResponseStyle(style: ResponseStyle) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setResponseStyle(style) }
    }

    fun setGreetingPersonalizationEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setGreetingPersonalizationEnabled(enabled) }
    }

    fun setIdentitySuggestionEnabled(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setIdentitySuggestionEnabled(enabled) }
    }

    fun resetPersonalization() {
        viewModelScope.launch(Dispatchers.IO) {
            val currentPath = settingsRepository.settingsFlow.first().profile.profileImagePath
            ProfileLocalHelper.deleteProfilePhoto(currentPath)
            settingsRepository.resetPersonalization()
        }
    }

    fun setLocalMemoryOnly(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setLocalMemoryOnly(enabled) }
    }

    fun setAutoClearVoiceAudio(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) { settingsRepository.setAutoClearVoiceAudio(enabled) }
    }

    fun setMicrophoneAccess(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setMicrophoneAccess(enabled)
            refreshCapabilities()
        }
    }

    fun setNotificationsDigest(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setNotificationsDigest(enabled)
            refreshCapabilities()
        }
    }

    fun setCalendarAndReminders(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setCalendarAndReminders(enabled)
            refreshCapabilities()
        }
    }

    fun setCloudFallback(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            settingsRepository.setCloudFallback(enabled)
            refreshCapabilities()
        }
    }

    override fun onCleared() {
        activeGenerationJob?.cancel()
        voiceManager?.release()
        llmEngine.close()
        super.onCleared()
    }

    class Factory(
        private val repository: SaarthiRepository,
        private val settingsRepository: SettingsPreferencesRepository,
        private val llmEngine: LlmEngine,
        private val credentialStore: CredentialStore? = null,
        private val capabilityRegistry: CapabilityRegistry? = null,
        private val approvalManager: ApprovalManager = ApprovalManager(),
        private val actionHistoryRepository: ActionHistoryRepository? = null,
        private val actionExecutor: ActionExecutor? = null,
        private val contactsIntegration: ContactsIntegration? = null,
        private val calendarIntegration: CalendarIntegration? = null,
        private val locationIntegration: LocationIntegration? = null,
        private val telephonyIntegration: TelephonyIntegration? = null,
        private val memoryManager: ConversationMemoryManager? = null,
        private val automationScheduler: AutomationScheduler? = null,
        private val voiceManager: SaarthiVoiceManager? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return SaarthiViewModel(
                repository = repository,
                settingsRepository = settingsRepository,
                llmEngine = llmEngine,
                credentialStore = credentialStore,
                capabilityRegistry = capabilityRegistry,
                approvalManager = approvalManager,
                actionHistoryRepository = actionHistoryRepository,
                actionExecutor = actionExecutor,
                contactsIntegration = contactsIntegration,
                calendarIntegration = calendarIntegration,
                locationIntegration = locationIntegration,
                telephonyIntegration = telephonyIntegration,
                memoryManager = memoryManager,
                automationScheduler = automationScheduler,
                voiceManager = voiceManager
            ) as T
        }
    }
}
