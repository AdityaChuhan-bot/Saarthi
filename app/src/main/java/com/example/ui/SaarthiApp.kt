package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.R
import com.example.actions.ActionId
import com.example.actions.ActionRequest
import com.example.actions.PermissionManager
import com.example.integrations.assistant.AssistantRoleManager
import com.example.integrations.contacts.ContactsIntegration
import com.example.integrations.telephony.TelephonyIntegration
import com.example.ui.components.AtmosphericBackdrop
import com.example.ui.components.FloatingGlassNavBar
import com.example.ui.components.GlassNavRail
import com.example.ui.components.SaarthiTab
import com.example.ui.screens.AssistantChatScreen
import com.example.ui.screens.AutomationHubScreen
import com.example.ui.screens.CalendarHubScreen
import com.example.ui.screens.CommunicationAndRoleHubScreen
import com.example.ui.screens.ContactsHubScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.HubOverviewScreen
import com.example.ui.screens.HubSection
import com.example.ui.screens.LocationAndSystemHubScreen
import com.example.ui.screens.MemoryAndAuditHubScreen
import com.example.ui.screens.SettingsScreen
import com.example.voice.SaarthiVoiceManager

@Composable
fun SaarthiApp(
    viewModel: SaarthiViewModel,
    permissionManager: PermissionManager? = null,
    contactsIntegration: ContactsIntegration? = null,
    telephonyIntegration: TelephonyIntegration? = null,
    assistantRoleManager: AssistantRoleManager? = null,
    voiceManager: SaarthiVoiceManager? = null,
    startInAssistant: Boolean = false,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val resolvedPermissionManager = remember(context, permissionManager) {
        permissionManager ?: PermissionManager(context.applicationContext)
    }
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: SaarthiTab.HOME.route

    val currentTab = when (currentRoute) {
        SaarthiTab.ASSISTANT.route -> SaarthiTab.ASSISTANT
        SaarthiTab.HUB.route -> SaarthiTab.HUB
        SaarthiTab.SETTINGS.route -> SaarthiTab.SETTINGS
        else -> SaarthiTab.HOME
    }

    var voiceNotice by remember { mutableStateOf<String?>(null) }
    var activeHubSection by rememberSaveable { mutableStateOf(HubSection.OVERVIEW) }

    // Isolated observer so permission prompt state changes never recompose the app shell
    PermissionPromptHandler(viewModel = viewModel)

    val speechLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
            if (!spoken.isNullOrBlank()) {
                voiceNotice = null
                viewModel.submitPrompt(spoken)
            }
        }
    }

    fun launchSpeechRecognizer() {
        val langTag = viewModel.settingsState.value.settings.voiceLanguageTag
        // Prefer native on-device SpeechRecognizer when available
        val startedInline = voiceManager?.startListening(
            languageTag = langTag,
            onFinalResult = { transcript ->
                voiceNotice = null
                viewModel.submitPrompt(transcript)
            },
            onErrorMessage = { msg ->
                voiceNotice = msg
            }
        ) ?: false

        if (startedInline) {
            voiceNotice = null
            return
        }

        // Fallback to Android RecognizerIntent
        val assistantName = viewModel.chatHeaderOrbState.value.assistantDisplayName
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PROMPT, context.getString(R.string.hero_ask_title, assistantName))
            if (langTag.isNotBlank()) putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
        }
        val canHandle = intent.resolveActivity(context.packageManager) != null
        if (canHandle) {
            voiceNotice = null
            speechLauncher.launch(intent)
        } else {
            viewModel.setOrbListening()
            voiceNotice = context.getString(R.string.chat_voice_listening_hint)
        }
    }

    val micPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            viewModel.setMicrophoneAccess(true)
            launchSpeechRecognizer()
        } else {
            viewModel.setMicrophoneAccess(false)
            voiceNotice = context.getString(R.string.chat_voice_permission_notice)
        }
    }

    val settingsMicPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        viewModel.setMicrophoneAccess(granted)
    }

    fun triggerVoiceCapture() {
        if (!viewModel.chatHeaderOrbState.value.microphoneAccess) {
            voiceNotice = context.getString(R.string.chat_voice_permission_notice)
            return
        }
        val hasPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO
        ) == PackageManager.PERMISSION_GRANTED
        if (hasPerm) {
            launchSpeechRecognizer()
        } else {
            micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    val navigateToTab = remember(navController, viewModel) {
        { tab: SaarthiTab ->
            val activeRoute = navController.currentDestination?.route ?: SaarthiTab.HOME.route
            if (tab.route != activeRoute) {
                voiceNotice = null
                if (tab == SaarthiTab.HUB) {
                    viewModel.refreshCapabilities()
                }
                navController.navigate(tab.route) {
                    popUpTo(navController.graph.findStartDestination().id) {
                        saveState = true
                    }
                    launchSingleTop = true
                    restoreState = true
                }
            }
        }
    }

    val openSettingsTab = remember(navigateToTab) { { navigateToTab(SaarthiTab.SETTINGS) } }
    val openHomeTab = remember(navigateToTab) { { navigateToTab(SaarthiTab.HOME) } }
    val openHubSection = remember { { section: HubSection -> activeHubSection = section } }
    val backToHubOverview = remember { { activeHubSection = HubSection.OVERVIEW } }

    LaunchedEffect(startInAssistant) {
        if (startInAssistant) {
            navigateToTab(SaarthiTab.ASSISTANT)
        }
    }

    AtmosphericBackdrop(
        modifier = modifier,
        glowTopOffsetRatio = if (currentTab == SaarthiTab.ASSISTANT) 0.14f else 0.04f
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val isExpanded = maxWidth >= 600.dp

            Row(modifier = Modifier.fillMaxSize()) {
                if (isExpanded) {
                    GlassNavRail(
                        currentTab = currentTab,
                        onSelectTab = navigateToTab
                    )
                }

                Box(
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = if (startInAssistant) SaarthiTab.ASSISTANT.route else SaarthiTab.HOME.route,
                        enterTransition = { EnterTransition.None },
                        exitTransition = { ExitTransition.None },
                        popEnterTransition = { EnterTransition.None },
                        popExitTransition = { ExitTransition.None },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(SaarthiTab.HOME.route) {
                            val homeState by viewModel.homeState.collectAsStateWithLifecycle()
                            val onOpenAssistantFromHome = remember(navigateToTab, viewModel) {
                                { startVoice: Boolean, prompt: String? ->
                                    navigateToTab(SaarthiTab.ASSISTANT)
                                    if (!prompt.isNullOrBlank()) {
                                        viewModel.submitPrompt(prompt)
                                    } else if (startVoice) {
                                        triggerVoiceCapture()
                                    }
                                }
                            }
                            val onAddReminderSimple = remember(viewModel) {
                                { title: String, time: String -> viewModel.addReminder(title, time) }
                            }
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                HomeDashboardScreen(
                                    uiState = homeState,
                                    onOpenSettings = openSettingsTab,
                                    onOpenAssistant = onOpenAssistantFromHome,
                                    onAddReminder = onAddReminderSimple,
                                    onToggleReminder = viewModel::toggleReminder,
                                    onDeleteReminder = viewModel::deleteReminder,
                                    onMarkNotificationRead = viewModel::markNotificationRead,
                                    onToggleNotificationUnread = viewModel::toggleNotificationUnread,
                                    onMarkAllNotificationsRead = viewModel::markAllNotificationsRead,
                                    onClearAllNotifications = viewModel::clearAllNotifications
                                )
                            }
                        }

                        composable(SaarthiTab.ASSISTANT.route) {
                            val pendingApproval by viewModel.pendingApproval.collectAsStateWithLifecycle()
                            val voiceUiState by viewModel.voiceState.collectAsStateWithLifecycle()
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                AssistantChatScreen(
                                    headerOrbStateFlow = viewModel.chatHeaderOrbState,
                                    threadStateFlow = viewModel.chatThreadState,
                                    editingMessageFlow = viewModel.editingMessage,
                                    pendingApproval = pendingApproval,
                                    onApproveAction = viewModel::approvePendingAction,
                                    onDenyAction = viewModel::denyPendingAction,
                                    onNavigateBack = openHomeTab,
                                    onOpenSettings = openSettingsTab,
                                    onToggleOrb = viewModel::toggleOrbMode,
                                    onSubmitPrompt = { prompt ->
                                        voiceNotice = null
                                        viewModel.submitPrompt(prompt)
                                    },
                                    onStopGeneration = viewModel::stopGeneration,
                                    onSpeakMessage = viewModel::speakMessage,
                                    onStopSpeaking = viewModel::stopSpeaking,
                                    onStartEditMessage = viewModel::startEditingMessage,
                                    onCancelEditMessage = viewModel::cancelEditingMessage,
                                    onRegenerateResponse = viewModel::regenerateResponse,
                                    onClearConversation = viewModel::clearConversation,
                                    onVoiceMicRequested = ::triggerVoiceCapture,
                                    voiceNotice = voiceUiState.partialTranscript.takeIf { it.isNotBlank() }
                                        ?: voiceUiState.statusNote
                                        ?: voiceNotice
                                )
                            }
                        }

                        composable(SaarthiTab.HUB.route) {
                            val capabilities by viewModel.capabilities.collectAsStateWithLifecycle()
                            val pendingApproval by viewModel.pendingApproval.collectAsStateWithLifecycle()
                            val feedback by viewModel.hubFeedback.collectAsStateWithLifecycle()

                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                when (activeHubSection) {
                                    HubSection.OVERVIEW -> {
                                        val assistantName by viewModel.assistantDisplayName.collectAsStateWithLifecycle()
                                        HubOverviewScreen(
                                            assistantName = assistantName,
                                            capabilities = capabilities,
                                            pendingApproval = pendingApproval,
                                            feedbackMessage = feedback,
                                            onDismissFeedback = viewModel::clearHubFeedback,
                                            onRefreshCapabilities = viewModel::refreshCapabilities,
                                            onOpenSection = openHubSection,
                                            onApproveAction = viewModel::approvePendingAction,
                                            onDenyAction = viewModel::denyPendingAction,
                                            onOpenSettings = openSettingsTab,
                                            permissionManager = resolvedPermissionManager
                                        )
                                    }

                                    HubSection.CONTACTS -> {
                                        val contacts by viewModel.contactsResults.collectAsStateWithLifecycle()
                                        val hasContactsPerm = remember(capabilities) {
                                            resolvedPermissionManager.hasContactsPermission()
                                        }
                                        ContactsHubScreen(
                                            contacts = contacts,
                                            hasContactsPermission = hasContactsPerm,
                                            contactsIntegration = contactsIntegration,
                                            feedbackMessage = feedback,
                                            pendingApproval = pendingApproval,
                                            onBack = backToHubOverview,
                                            onSearch = viewModel::searchContactsInHub,
                                            onContactPicked = viewModel::addPickedContactToResults,
                                            onDispatchAction = viewModel::dispatchDirectAction,
                                            onApproveAction = viewModel::approvePendingAction,
                                            onDenyAction = viewModel::denyPendingAction,
                                            onPermissionResult = viewModel::refreshCapabilities
                                        )
                                    }

                                    HubSection.CALENDAR -> {
                                        val events by viewModel.calendarEvents.collectAsStateWithLifecycle()
                                        val freeSlots by viewModel.calendarFreeSlots.collectAsStateWithLifecycle()
                                        val conflicts by viewModel.calendarConflictsCount.collectAsStateWithLifecycle()
                                        val hasCalendarReadPerm = remember(capabilities) {
                                            resolvedPermissionManager.hasCalendarReadPermission()
                                        }
                                        val onRefreshCalendar = remember(viewModel) { { viewModel.refreshCalendar() } }
                                        CalendarHubScreen(
                                            events = events,
                                            freeSlots = freeSlots,
                                            conflictsCount = conflicts,
                                            hasCalendarRead = hasCalendarReadPerm,
                                            feedbackMessage = feedback,
                                            pendingApproval = pendingApproval,
                                            onBack = backToHubOverview,
                                            onRefreshCalendar = onRefreshCalendar,
                                            onDispatchAction = viewModel::dispatchDirectAction,
                                            onApproveAction = viewModel::approvePendingAction,
                                            onDenyAction = viewModel::denyPendingAction,
                                            onPermissionResult = viewModel::refreshCapabilities
                                        )
                                    }

                                    HubSection.LOCATION -> {
                                        val currentLoc by viewModel.currentLocation.collectAsStateWithLifecycle()
                                        val savedLocs by viewModel.savedLocations.collectAsStateWithLifecycle()
                                        val hasLocationPerm = remember(capabilities) {
                                            resolvedPermissionManager.hasAnyLocationPermission()
                                        }
                                        LocationAndSystemHubScreen(
                                            currentLocation = currentLoc,
                                            savedLocations = savedLocs,
                                            hasLocationPermission = hasLocationPerm,
                                            feedbackMessage = feedback,
                                            pendingApproval = pendingApproval,
                                            onBack = backToHubOverview,
                                            onRefreshLocation = viewModel::refreshCurrentLocation,
                                            onDeleteSavedLocation = viewModel::deleteSavedLocation,
                                            onDispatchAction = viewModel::dispatchDirectAction,
                                            onApproveAction = viewModel::approvePendingAction,
                                            onDenyAction = viewModel::denyPendingAction,
                                            onPermissionResult = viewModel::refreshCapabilities
                                        )
                                    }

                                    HubSection.COMMUNICATION -> {
                                        val settingsUi by viewModel.settingsState.collectAsStateWithLifecycle()
                                        val callRules by viewModel.callRules.collectAsStateWithLifecycle()
                                        val callLogs by viewModel.callScreeningLogs.collectAsStateWithLifecycle()
                                        val callRoleHeld = remember(capabilities) {
                                            resolvedPermissionManager.isCallScreeningRoleHeld()
                                        }
                                        val assistantRoleHeld = remember(capabilities) {
                                            resolvedPermissionManager.isAssistantRoleHeld()
                                        }
                                        CommunicationAndRoleHubScreen(
                                            settings = settingsUi.settings,
                                            callRules = callRules,
                                            callLogs = callLogs,
                                            telephonyIntegration = telephonyIntegration,
                                            assistantRoleManager = assistantRoleManager,
                                            isCallScreeningRoleHeld = callRoleHeld,
                                            isAssistantRoleHeld = assistantRoleHeld,
                                            feedbackMessage = feedback,
                                            pendingApproval = pendingApproval,
                                            onBack = backToHubOverview,
                                            onDispatchAction = viewModel::dispatchDirectAction,
                                            onDeleteCallRule = viewModel::deleteCallRule,
                                            onClearCallLogs = viewModel::clearCallScreeningLogs,
                                            onUpdateCallScreeningPolicy = viewModel::updateCallScreeningPolicy,
                                            onApproveAction = viewModel::approvePendingAction,
                                            onDenyAction = viewModel::denyPendingAction,
                                            onRolesChanged = viewModel::refreshCapabilities,
                                            contactsIntegration = contactsIntegration
                                        )
                                    }

                                    HubSection.AUTOMATION -> {
                                        val settingsUi by viewModel.settingsState.collectAsStateWithLifecycle()
                                        val routines by viewModel.routines.collectAsStateWithLifecycle()
                                        val executions by viewModel.routineExecutions.collectAsStateWithLifecycle()
                                        val hasPostNotifPerm = remember(capabilities) {
                                            resolvedPermissionManager.hasPostNotificationsPermission()
                                        }
                                        AutomationHubScreen(
                                            settings = settingsUi.settings,
                                            routines = routines,
                                            executions = executions,
                                            hasPostNotificationsPermission = hasPostNotifPerm,
                                            feedbackMessage = feedback,
                                            pendingApproval = pendingApproval,
                                            onBack = backToHubOverview,
                                            onConfigureDailyBriefing = { enabled ->
                                                viewModel.configureDailyBriefing(
                                                    enabled = enabled,
                                                    morningHour = settingsUi.settings.morningBriefingHour,
                                                    eveningHour = settingsUi.settings.eveningSummaryHour
                                                )
                                            },
                                            onAddScheduledReminder = { title, label, delayMin, rec ->
                                                viewModel.addReminder(title, label, delayMin, rec)
                                            },
                                            onCreateRoutine = viewModel::dispatchDirectAction,
                                            onToggleRoutine = viewModel::toggleRoutine,
                                            onDeleteRoutine = viewModel::deleteRoutine,
                                            onRunRoutine = viewModel::runRoutineNow,
                                            onApproveAction = viewModel::approvePendingAction,
                                            onDenyAction = viewModel::denyPendingAction,
                                            onPermissionResult = viewModel::refreshCapabilities
                                        )
                                    }

                                    HubSection.MEMORY_AUDIT -> {
                                        val settingsUi by viewModel.settingsState.collectAsStateWithLifecycle()
                                        val memories by viewModel.memories.collectAsStateWithLifecycle()
                                        val history by viewModel.actionHistory.collectAsStateWithLifecycle()
                                        MemoryAndAuditHubScreen(
                                            settings = settingsUi.settings,
                                            memories = memories,
                                            actionHistory = history,
                                            feedbackMessage = feedback,
                                            pendingApproval = pendingApproval,
                                            onBack = backToHubOverview,
                                            onToggleMemoryEnabled = viewModel::setMemoryEnabled,
                                            onSaveMemory = viewModel::saveMemoryManual,
                                            onDeleteMemory = viewModel::deleteMemory,
                                            onBuildExportJson = viewModel::buildPersonalDataExportJson,
                                            onRequestClearAllData = {
                                                viewModel.dispatchDirectAction(
                                                    ActionRequest(
                                                        actionId = ActionId.CLEAR_ALL_DATA,
                                                        rationale = "Permanently delete local chat history, notifications, memories, and action audit logs."
                                                    )
                                                )
                                            },
                                            onApproveAction = viewModel::approvePendingAction,
                                            onDenyAction = viewModel::denyPendingAction
                                        )
                                    }
                                }
                            }
                        }

                        composable(SaarthiTab.SETTINGS.route) {
                            val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
                            val appFilters by viewModel.notificationAppFilters.collectAsStateWithLifecycle()
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                SettingsScreen(
                                    settings = settingsState.settings,
                                    modelState = settingsState.modelState,
                                    hasCloudApiKey = settingsState.hasCloudApiKey,
                                    notificationAppFilters = appFilters,
                                    onReloadModel = { viewModel.reloadModel() },
                                    onOpenCapabilitiesHub = {
                                        activeHubSection = HubSection.OVERVIEW
                                        navigateToTab(SaarthiTab.HUB)
                                    },
                                    onSaveProfile = viewModel::updateProfile,
                                    onProfilePhotoSelected = viewModel::setProfileImagePath,
                                    onRemoveProfilePhoto = viewModel::removeProfileImage,
                                    onUpdateAssistantName = viewModel::setAssistantDisplayName,
                                    onSelectResponseStyle = viewModel::setResponseStyle,
                                    onToggleGreetingPersonalization = viewModel::setGreetingPersonalizationEnabled,
                                    onToggleIdentitySuggestion = viewModel::setIdentitySuggestionEnabled,
                                    onResetPersonalization = viewModel::resetPersonalization,
                                    onToggleLocalMemory = viewModel::setLocalMemoryOnly,
                                    onToggleAutoClearVoice = viewModel::setAutoClearVoiceAudio,
                                    onToggleLocalOnlyMode = viewModel::setLocalOnlyMode,
                                    onToggleCloudFallback = viewModel::setCloudFallback,
                                    onToggleCloudSharePrivateContext = viewModel::setCloudSharePrivateContext,
                                    onSaveCloudProviderConfig = viewModel::updateCloudProviderConfig,
                                    onSaveCloudApiKey = viewModel::saveCloudApiKey,
                                    onClearCloudApiKey = viewModel::clearCloudApiKey,
                                    onToggleVoiceSpokenResponses = viewModel::setVoiceSpokenResponses,
                                    onSelectVoiceLanguage = viewModel::setVoiceLanguageTag,
                                    onToggleVoiceHistory = viewModel::setVoiceHistoryEnabled,
                                    onUpdateNotificationAppFilter = viewModel::updateNotificationAppFilter,
                                    onToggleMicrophone = { enabled ->
                                        if (enabled) {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (granted) {
                                                viewModel.setMicrophoneAccess(true)
                                            } else {
                                                settingsMicPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                            }
                                        } else {
                                            viewModel.setMicrophoneAccess(false)
                                        }
                                    },
                                    onToggleNotificationsDigest = viewModel::setNotificationsDigest,
                                    onToggleCalendarReminders = viewModel::setCalendarAndReminders
                                )
                            }
                        }
                    }

                    if (!isExpanded && currentTab != SaarthiTab.ASSISTANT) {
                        FloatingGlassNavBar(
                            currentTab = currentTab,
                            onSelectTab = navigateToTab,
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionPromptHandler(viewModel: SaarthiViewModel) {
    val permissionPrompt by viewModel.permissionPrompt.collectAsStateWithLifecycle()
    val multiPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.clearPermissionPrompt()
        viewModel.refreshCapabilities()
    }

    LaunchedEffect(permissionPrompt) {
        val prompt = permissionPrompt
        if (prompt != null && prompt.permissions.isNotEmpty()) {
            multiPermLauncher.launch(prompt.permissions.toTypedArray())
        }
    }
}
