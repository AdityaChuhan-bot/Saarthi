package com.example.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import com.example.ui.components.AtmosphericBackdrop
import com.example.ui.components.FloatingGlassNavBar
import com.example.ui.components.GlassNavRail
import com.example.ui.components.SaarthiTab
import com.example.ui.screens.AssistantChatScreen
import com.example.ui.screens.HomeDashboardScreen
import com.example.ui.screens.SettingsScreen

@Composable
fun SaarthiApp(
    viewModel: SaarthiViewModel,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: SaarthiTab.HOME.route

    val currentTab = when (currentRoute) {
        SaarthiTab.ASSISTANT.route -> SaarthiTab.ASSISTANT
        SaarthiTab.SETTINGS.route -> SaarthiTab.SETTINGS
        else -> SaarthiTab.HOME
    }

    var voiceNotice by remember { mutableStateOf<String?>(null) }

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
        val assistantName = viewModel.chatHeaderOrbState.value.assistantDisplayName
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(
                RecognizerIntent.EXTRA_PROMPT,
                context.getString(R.string.hero_ask_title, assistantName)
            )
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

    fun navigateToTab(tab: SaarthiTab) {
        if (tab.route == currentRoute) return
        voiceNotice = null
        navController.navigate(tab.route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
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
                        onSelectTab = ::navigateToTab
                    )
                }

                Box(
                    modifier = Modifier.weight(1f).fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    NavHost(
                        navController = navController,
                        startDestination = SaarthiTab.HOME.route,
                        modifier = Modifier.fillMaxSize()
                    ) {
                        composable(SaarthiTab.HOME.route) {
                            val homeState by viewModel.homeState.collectAsStateWithLifecycle()
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                HomeDashboardScreen(
                                    uiState = homeState,
                                    onOpenSettings = { navigateToTab(SaarthiTab.SETTINGS) },
                                    onOpenAssistant = { startVoice, prompt ->
                                        navigateToTab(SaarthiTab.ASSISTANT)
                                        if (!prompt.isNullOrBlank()) {
                                            viewModel.submitPrompt(prompt)
                                        } else if (startVoice) {
                                            triggerVoiceCapture()
                                        }
                                    },
                                    onAddReminder = viewModel::addReminder,
                                    onToggleReminder = viewModel::toggleReminder,
                                    onDeleteReminder = viewModel::deleteReminder,
                                    onMarkNotificationRead = viewModel::markNotificationRead,
                                    onMarkAllNotificationsRead = viewModel::markAllNotificationsRead
                                )
                            }
                        }

                        composable(SaarthiTab.ASSISTANT.route) {
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                AssistantChatScreen(
                                    headerOrbStateFlow = viewModel.chatHeaderOrbState,
                                    threadStateFlow = viewModel.chatThreadState,
                                    editingMessageFlow = viewModel.editingMessage,
                                    onNavigateBack = { navigateToTab(SaarthiTab.HOME) },
                                    onOpenSettings = { navigateToTab(SaarthiTab.SETTINGS) },
                                    onToggleOrb = viewModel::toggleOrbMode,
                                    onSubmitPrompt = { prompt ->
                                        voiceNotice = null
                                        viewModel.submitPrompt(prompt)
                                    },
                                    onStopGeneration = viewModel::stopGeneration,
                                    onStartEditMessage = viewModel::startEditingMessage,
                                    onCancelEditMessage = viewModel::cancelEditingMessage,
                                    onRegenerateResponse = viewModel::regenerateResponse,
                                    onClearConversation = viewModel::clearConversation,
                                    onVoiceMicRequested = ::triggerVoiceCapture,
                                    voiceNotice = voiceNotice
                                )
                            }
                        }

                        composable(SaarthiTab.SETTINGS.route) {
                            val settingsState by viewModel.settingsState.collectAsStateWithLifecycle()
                            Box(
                                modifier = Modifier.fillMaxSize(),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                SettingsScreen(
                                    settings = settingsState.settings,
                                    modelState = settingsState.modelState,
                                    onReloadModel = { viewModel.reloadModel() },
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
                                    onToggleCalendarReminders = viewModel::setCalendarAndReminders,
                                    onToggleCloudFallback = viewModel::setCloudFallback
                                )
                            }
                        }
                    }

                    if (!isExpanded && currentTab != SaarthiTab.ASSISTANT) {
                        FloatingGlassNavBar(
                            currentTab = currentTab,
                            onSelectTab = ::navigateToTab,
                            modifier = Modifier.align(Alignment.BottomCenter)
                        )
                    }
                }
            }
        }
    }
}
