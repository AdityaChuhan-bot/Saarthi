package com.example

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import com.example.actions.ActionExecutor
import com.example.actions.ActionHistoryRepository
import com.example.actions.ApprovalManager
import com.example.actions.CapabilityRegistry
import com.example.actions.PermissionManager
import com.example.automation.AutomationScheduler
import com.example.automation.SaarthiNotificationChannels
import com.example.data.SaarthiRepository
import com.example.data.ai.LlmManager
import com.example.data.local.SaarthiDatabase
import com.example.data.preferences.SettingsPreferencesRepository
import com.example.integrations.assistant.AssistantRoleManager
import com.example.integrations.assistant.SaarthiVoiceInteractionSession
import com.example.integrations.calendar.CalendarIntegration
import com.example.integrations.contacts.ContactsIntegration
import com.example.integrations.location.LocationIntegration
import com.example.integrations.sms.SmsIntegration
import com.example.integrations.system.SystemIntentsIntegration
import com.example.integrations.telephony.TelephonyIntegration
import com.example.memory.ConversationMemoryManager
import com.example.security.SecureCredentialStore
import com.example.ui.SaarthiApp
import com.example.ui.SaarthiViewModel
import com.example.ui.theme.SaarthiTheme
import com.example.voice.SaarthiVoiceManager

class MainActivity : ComponentActivity() {

    private lateinit var viewModel: SaarthiViewModel
    private lateinit var permissionManager: PermissionManager
    private lateinit var contactsIntegration: ContactsIntegration
    private lateinit var telephonyIntegration: TelephonyIntegration
    private lateinit var assistantRoleManager: AssistantRoleManager
    private lateinit var voiceManager: SaarthiVoiceManager

    private var openAssistantOnLaunch by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        lifecycleScope.launch(Dispatchers.IO) {
            SaarthiNotificationChannels.ensureChannels(applicationContext)
        }
        openAssistantOnLaunch = isAssistIntent(intent)

        val database = SaarthiDatabase.getInstance(applicationContext)
        val repository = SaarthiRepository(
            chatMessageDao = database.chatMessageDao(),
            reminderDao = database.reminderDao(),
            notificationDao = database.notificationDao(),
            notificationAppFilterDao = database.notificationAppFilterDao()
        )
        val settingsRepository = SettingsPreferencesRepository(applicationContext)
        val llmManager = LlmManager(applicationContext)
        val credentialStore = SecureCredentialStore(applicationContext)
        permissionManager = PermissionManager(applicationContext)
        val capabilityRegistry = CapabilityRegistry(applicationContext, permissionManager)
        val approvalManager = ApprovalManager()
        val actionHistoryRepository = ActionHistoryRepository(database.actionHistoryDao())
        contactsIntegration = ContactsIntegration(applicationContext, permissionManager)
        val calendarIntegration = CalendarIntegration(
            context = applicationContext,
            permissionManager = permissionManager,
            eventRefDao = database.calendarEventRefDao()
        )
        val locationIntegration = LocationIntegration(
            context = applicationContext,
            permissionManager = permissionManager,
            savedLocationDao = database.savedLocationDao()
        )
        val smsIntegration = SmsIntegration(applicationContext, contactsIntegration)
        telephonyIntegration = TelephonyIntegration(
            context = applicationContext,
            permissionManager = permissionManager,
            contactsIntegration = contactsIntegration,
            callScreeningDao = database.callScreeningDao()
        )
        val systemIntents = SystemIntentsIntegration(applicationContext)
        val memoryManager = ConversationMemoryManager(database.memoryEntryDao())
        val automationScheduler = AutomationScheduler(applicationContext, database.automationDao())
        assistantRoleManager = AssistantRoleManager(applicationContext, permissionManager)
        voiceManager = SaarthiVoiceManager(applicationContext)

        val actionExecutor = ActionExecutor(
            permissionManager = permissionManager,
            approvalManager = approvalManager,
            historyRepository = actionHistoryRepository,
            repository = repository,
            settingsRepository = settingsRepository,
            contactsIntegration = contactsIntegration,
            calendarIntegration = calendarIntegration,
            locationIntegration = locationIntegration,
            smsIntegration = smsIntegration,
            telephonyIntegration = telephonyIntegration,
            systemIntents = systemIntents,
            memoryManager = memoryManager,
            automationScheduler = automationScheduler
        )

        viewModel = ViewModelProvider(
            this,
            SaarthiViewModel.Factory(
                repository = repository,
                settingsRepository = settingsRepository,
                llmEngine = llmManager,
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
            )
        )[SaarthiViewModel::class.java]

        setContent {
            SaarthiTheme {
                SaarthiApp(
                    viewModel = viewModel,
                    permissionManager = permissionManager,
                    contactsIntegration = contactsIntegration,
                    telephonyIntegration = telephonyIntegration,
                    assistantRoleManager = assistantRoleManager,
                    voiceManager = voiceManager,
                    startInAssistant = openAssistantOnLaunch
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (isAssistIntent(intent)) {
            openAssistantOnLaunch = true
        }
    }

    private fun isAssistIntent(intent: Intent?): Boolean {
        if (intent == null) return false
        return intent.action == Intent.ACTION_ASSIST ||
            intent.getBooleanExtra(SaarthiVoiceInteractionSession.EXTRA_FROM_ASSISTANT_INVOCATION, false)
    }
}
