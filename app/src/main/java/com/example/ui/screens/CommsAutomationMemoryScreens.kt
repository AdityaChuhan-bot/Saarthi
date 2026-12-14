package com.example.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.actions.ActionId
import com.example.actions.ActionRequest
import com.example.actions.PendingApproval
import com.example.data.local.ActionHistoryEntity
import com.example.data.local.AutomationRoutineEntity
import com.example.data.local.CallRuleEntity
import com.example.data.local.CallScreeningLogEntity
import com.example.data.local.MemoryEntryEntity
import com.example.data.local.RoutineExecutionEntity
import com.example.data.preferences.SaarthiSettingsState
import com.example.integrations.assistant.AssistantRoleManager
import com.example.integrations.contacts.ContactsIntegration
import com.example.integrations.telephony.TelephonyIntegration
import com.example.memory.MemoryCategory
import com.example.ui.components.GlassCard
import com.example.ui.components.SaarthiSwitch
import com.example.ui.theme.MonoSmallStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val COMMS_CARD_SHAPE = RoundedCornerShape(20.dp)
private val COMMS_INPUT_SHAPE = RoundedCornerShape(16.dp)
private val AUDIT_ITEM_SHAPE = RoundedCornerShape(16.dp)

private val CALL_RULE_MODES = listOf("BLOCK", "ALLOW")
private val REMINDER_RECURRENCES = listOf("NONE" to "Once", "DAILY" to "Daily", "WEEKLY" to "Weekly")
private val ROUTINE_TARGET_ACTIONS = listOf(
    ActionId.DAILY_BRIEFING.key to "Daily briefing",
    ActionId.SUMMARIZE_NOTIFICATIONS.key to "Notif digest",
    ActionId.READ_TODAY_CALENDAR.key to "Today's calendar",
    ActionId.FIND_FREE_SLOTS.key to "Free slots"
)

private val EXEC_DATE_FORMAT = ThreadLocal.withInitial {
    SimpleDateFormat("MMM d h:mm a", Locale.getDefault())
}

private val AUDIT_DATE_FORMAT = ThreadLocal.withInitial {
    SimpleDateFormat("MMM d · h:mm a", Locale.getDefault())
}

private fun formatExecTimestamp(millis: Long): String =
    EXEC_DATE_FORMAT.get()?.format(Date(millis)).orEmpty()

private fun formatAuditTimestamp(millis: Long): String =
    AUDIT_DATE_FORMAT.get()?.format(Date(millis)).orEmpty()

@Composable
fun CommunicationAndRoleHubScreen(
    settings: SaarthiSettingsState,
    callRules: List<CallRuleEntity>,
    callLogs: List<CallScreeningLogEntity>,
    telephonyIntegration: TelephonyIntegration?,
    assistantRoleManager: AssistantRoleManager?,
    isCallScreeningRoleHeld: Boolean,
    isAssistantRoleHeld: Boolean,
    feedbackMessage: String?,
    pendingApproval: PendingApproval?,
    onBack: () -> Unit,
    onDispatchAction: (ActionRequest) -> Unit,
    onDeleteCallRule: (Long) -> Unit,
    onClearCallLogs: () -> Unit,
    onUpdateCallScreeningPolicy: (silenceFailed: Boolean, blockUnknown: Boolean) -> Unit,
    onApproveAction: (String) -> Unit,
    onDenyAction: (String) -> Unit,
    onRolesChanged: () -> Unit,
    contactsIntegration: ContactsIntegration? = null
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, onRolesChanged) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onRolesChanged()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val roleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { onRolesChanged() }

    val onRequestCallScreeningRole = remember(telephonyIntegration, roleLauncher) {
        {
            val intent = telephonyIntegration?.createCallScreeningRoleIntent()
                ?: telephonyIntegration?.createDefaultAppsSettingsIntent()
            if (intent != null) roleLauncher.launch(intent)
        }
    }
    val onOpenDefaultApps = remember(telephonyIntegration, roleLauncher) {
        {
            telephonyIntegration?.let {
                roleLauncher.launch(it.createDefaultAppsSettingsIntent())
            }
            Unit
        }
    }
    val onRequestAssistantRole = remember(assistantRoleManager, roleLauncher) {
        {
            val intent = assistantRoleManager?.createAssistantRoleIntent()
            if (intent != null) roleLauncher.launch(intent)
            else assistantRoleManager?.openDefaultAssistantSettings()
            Unit
        }
    }
    val onOpenVoiceSettings = remember(assistantRoleManager) {
        {
            assistantRoleManager?.openDefaultAssistantSettings()
            Unit
        }
    }

    val recentLogs = remember(callLogs) { callLogs.take(5) }

    HubSubScreenScaffold(
        title = "SMS, Calls & Assistant Role",
        subtitle = "Native SMS handoff, deterministic CallScreeningService, and Digital Assistant role.",
        onBack = onBack,
        feedbackMessage = feedbackMessage,
        pendingApproval = pendingApproval,
        onApproveAction = onApproveAction,
        onDenyAction = onDenyAction
    ) {
        item(key = "comms_sms", contentType = "sms_card") {
            SmsComposerCard(
                contactsIntegration = contactsIntegration,
                onDispatchAction = onDispatchAction
            )
        }

        item(key = "comms_call_screening", contentType = "call_screening_card") {
            CallScreeningPolicyAndFormCard(
                isCallScreeningRoleHeld = isCallScreeningRoleHeld,
                hasTelephonyIntegration = telephonyIntegration != null,
                silenceFailedVerification = settings.callScreenSilenceFailedVerification,
                blockUnknown = settings.callScreenBlockUnknown,
                onRequestRole = onRequestCallScreeningRole,
                onOpenDefaultApps = onOpenDefaultApps,
                onUpdateCallScreeningPolicy = onUpdateCallScreeningPolicy,
                onDispatchAction = onDispatchAction
            )
        }

        if (callRules.isNotEmpty()) {
            item(key = "comms_rules_header", contentType = "section_header") {
                Text(
                    text = "Saved call screening rules (${callRules.size})",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            items(
                items = callRules,
                key = { it.id },
                contentType = { "call_rule" }
            ) { rule ->
                CallRuleItemCard(
                    rule = rule,
                    onDeleteCallRule = onDeleteCallRule
                )
            }
        }

        if (recentLogs.isNotEmpty()) {
            item(key = "comms_logs_header", contentType = "section_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Recent screening logs",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    TextButton(onClick = onClearCallLogs) { Text("Clear") }
                }
            }
            items(
                items = recentLogs,
                key = { it.id },
                contentType = { "call_log" }
            ) { log ->
                CallScreeningLogItemCard(log = log)
            }
        }

        item(key = "comms_assistant_role", contentType = "assistant_role_card") {
            AssistantRoleCard(
                isAssistantRoleHeld = isAssistantRoleHeld,
                onRequestAssistantRole = onRequestAssistantRole,
                onOpenVoiceSettings = onOpenVoiceSettings
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SmsComposerCard(
    contactsIntegration: ContactsIntegration?,
    onDispatchAction: (ActionRequest) -> Unit
) {
    val scope = rememberCoroutineScope()
    var smsRecipient by remember { mutableStateOf("") }
    var smsBody by remember { mutableStateOf("") }

    val smsContactPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickContact()
    ) { uri ->
        if (uri != null && contactsIntegration != null) {
            scope.launch {
                val picked = contactsIntegration.readPickedContact(uri)
                if (picked != null) {
                    smsRecipient = picked.primaryPhone ?: picked.displayName
                }
            }
        }
    }

    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Text(
            text = "SMS Composer (Manual Draft)",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Opens your native SMS app pre-filled for manual send only — no SMS permission needed, no silent sending. Enter a contact name (uses Contacts lookup) or phone number, or pick a contact.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = smsRecipient,
            onValueChange = { smsRecipient = it },
            label = { Text("Contact name or phone number") },
            singleLine = true,
            shape = COMMS_INPUT_SHAPE,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sms_recipient_input")
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = smsBody,
            onValueChange = { smsBody = it },
            label = { Text("Message body") },
            shape = COMMS_INPUT_SHAPE,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("sms_body_input")
        )
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = {
                    if (smsRecipient.isNotBlank() && smsBody.isNotBlank()) {
                        onDispatchAction(
                            ActionRequest(
                                actionId = ActionId.PREPARE_SMS_DRAFT,
                                parameters = mapOf("recipient" to smsRecipient.trim(), "body" to smsBody.trim()),
                                rationale = "Resolve '${smsRecipient.trim()}' and open native SMS app pre-filled so you can tap Send manually."
                            )
                        )
                    }
                },
                enabled = smsRecipient.isNotBlank() && smsBody.isNotBlank(),
                shape = CircleShape,
                modifier = Modifier.testTag("sms_prepare_button")
            ) { Text("Open native SMS draft") }
            if (contactsIntegration != null) {
                Button(
                    onClick = { smsContactPicker.launch(null) },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.testTag("sms_pick_contact_button")
                ) { Text("Pick contact") }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CallScreeningPolicyAndFormCard(
    isCallScreeningRoleHeld: Boolean,
    hasTelephonyIntegration: Boolean,
    silenceFailedVerification: Boolean,
    blockUnknown: Boolean,
    onRequestRole: () -> Unit,
    onOpenDefaultApps: () -> Unit,
    onUpdateCallScreeningPolicy: (silenceFailed: Boolean, blockUnknown: Boolean) -> Unit,
    onDispatchAction: (ActionRequest) -> Unit
) {
    // Scoped locally so typing rule phone/label never recomposes SMS card, call rules, or logs
    var rulePhone by remember { mutableStateOf("") }
    var ruleLabel by remember { mutableStateOf("") }
    var ruleType by remember { mutableStateOf("BLOCK") }

    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Text(
            text = "Call Screening (${if (isCallScreeningRoleHeld) "Granted" else "Needs manual settings step"})",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Uses Android's CallScreeningService with fast deterministic rules (no LLM inside callbacks). Default behavior for any call with no matching rule is ALLOW.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onRequestRole,
                enabled = !isCallScreeningRoleHeld && hasTelephonyIntegration,
                shape = CircleShape,
                modifier = Modifier.testTag("request_call_screening_role_button")
            ) {
                Text(if (isCallScreeningRoleHeld) "Call Screening active" else "Set Caller ID & spam app")
            }
            if (hasTelephonyIntegration) {
                Button(
                    onClick = onOpenDefaultApps,
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ),
                    modifier = Modifier.testTag("open_default_apps_settings_button")
                ) {
                    Text("Default apps settings")
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Silence failed carrier verification",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            SaarthiSwitch(
                checked = silenceFailedVerification,
                onCheckedChange = { onUpdateCallScreeningPolicy(it, blockUnknown) },
                contentDescriptionText = "Silence failed carrier verification"
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Silence unknown callers not in allowlist",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            SaarthiSwitch(
                checked = blockUnknown,
                onCheckedChange = { onUpdateCallScreeningPolicy(silenceFailedVerification, it) },
                contentDescriptionText = "Silence unknown callers"
            )
        }

        Spacer(modifier = Modifier.height(10.dp))
        OutlinedTextField(
            value = rulePhone,
            onValueChange = { rulePhone = it },
            label = { Text("Phone number for rule") },
            singleLine = true,
            shape = COMMS_INPUT_SHAPE,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = ruleLabel,
            onValueChange = { ruleLabel = it },
            label = { Text("Label (e.g. Spam / Family)") },
            singleLine = true,
            shape = COMMS_INPUT_SHAPE,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            CALL_RULE_MODES.forEach { mode ->
                Surface(
                    onClick = { ruleType = mode },
                    shape = CircleShape,
                    color = if (ruleType == mode) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = mode,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (ruleType == mode) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }
            Button(
                onClick = {
                    if (rulePhone.isNotBlank()) {
                        onDispatchAction(
                            ActionRequest(
                                actionId = ActionId.ADD_CALL_BLOCK_RULE,
                                parameters = mapOf(
                                    "phone_number" to rulePhone.trim(),
                                    "rule_type" to ruleType,
                                    "label" to ruleLabel.trim()
                                ),
                                rationale = "Add $ruleType screening rule for ${rulePhone.trim()}."
                            )
                        )
                        rulePhone = ""
                        ruleLabel = ""
                    }
                },
                enabled = rulePhone.isNotBlank(),
                shape = CircleShape
            ) { Text("Add rule") }
        }
    }
}

@Composable
private fun CallRuleItemCard(
    rule: CallRuleEntity,
    onDeleteCallRule: (Long) -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = COMMS_CARD_SHAPE,
        contentPadding = 14.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${rule.ruleType}: ${rule.displayLabel}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = rule.normalizedNumber,
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            IconButton(onClick = { onDeleteCallRule(rule.id) }) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete call rule",
                    tint = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

@Composable
private fun CallScreeningLogItemCard(log: CallScreeningLogEntity) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = AUDIT_ITEM_SHAPE,
        contentPadding = 12.dp
    ) {
        Text(
            text = "${log.decision} · ${log.phoneNumber} (${log.verificationStatus}) — ${log.reason}",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AssistantRoleCard(
    isAssistantRoleHeld: Boolean,
    onRequestAssistantRole: () -> Unit,
    onOpenVoiceSettings: () -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Text(
            text = "Digital Assistant Role (${if (isAssistantRoleHeld) "Connected" else "Optional"})",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = "Saarthi registers ACTION_ASSIST and VoiceInteractionService so you can invoke it via Android's assistant shortcut. Selecting ROLE_ASSISTANT does NOT enable always-on hotword recording or background mic access.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onRequestAssistantRole,
                shape = CircleShape,
                modifier = Modifier.testTag("request_assistant_role_button")
            ) {
                Text(if (isAssistantRoleHeld) "Saarthi is default assistant" else "Set default assistant")
            }
            Button(
                onClick = onOpenVoiceSettings,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) { Text("Open Android voice settings") }
        }
    }
}

@Composable
fun AutomationHubScreen(
    settings: SaarthiSettingsState,
    routines: List<AutomationRoutineEntity>,
    executions: List<RoutineExecutionEntity>,
    hasPostNotificationsPermission: Boolean,
    feedbackMessage: String?,
    pendingApproval: PendingApproval?,
    onBack: () -> Unit,
    onConfigureDailyBriefing: (Boolean) -> Unit,
    onAddScheduledReminder: (title: String, timeLabel: String, delayMinutes: Long, recurrence: String) -> Unit,
    onCreateRoutine: (ActionRequest) -> Unit,
    onToggleRoutine: (Long, Boolean) -> Unit,
    onDeleteRoutine: (Long) -> Unit,
    onRunRoutine: (AutomationRoutineEntity) -> Unit,
    onApproveAction: (String) -> Unit,
    onDenyAction: (String) -> Unit,
    onPermissionResult: () -> Unit
) {
    val notifPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { onPermissionResult() }

    val onRequestPostNotifications = remember(notifPermLauncher) {
        { notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
    }

    val recentExecutions = remember(executions) { executions.take(6) }

    HubSubScreenScaffold(
        title = "Automation & Routines",
        subtitle = "WorkManager reminders, daily briefings, and approval-gated routines.",
        onBack = onBack,
        feedbackMessage = feedbackMessage,
        pendingApproval = pendingApproval,
        onApproveAction = onApproveAction,
        onDenyAction = onDenyAction
    ) {
        if (!hasPostNotificationsPermission && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            item(key = "auto_notif_perm", contentType = "notif_perm") {
                GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                    Text(
                        text = "Grant POST_NOTIFICATIONS so scheduled WorkManager reminders and daily briefings can alert you on Android 16.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(onClick = onRequestPostNotifications, shape = CircleShape) {
                        Text("Allow notifications")
                    }
                }
            }
        }

        item(key = "auto_briefing", contentType = "briefing_card") {
            DailyBriefingToggleCard(
                enabled = settings.dailyBriefingEnabled,
                morningHour = settings.morningBriefingHour,
                eveningHour = settings.eveningSummaryHour,
                onConfigureDailyBriefing = onConfigureDailyBriefing
            )
        }

        item(key = "auto_reminder_form", contentType = "reminder_form") {
            ScheduleReminderCard(onAddScheduledReminder = onAddScheduledReminder)
        }

        item(key = "auto_routine_form", contentType = "routine_form") {
            CreateRoutineCard(onCreateRoutine = onCreateRoutine)
        }

        if (routines.isNotEmpty()) {
            items(
                items = routines,
                key = { it.id },
                contentType = { "routine_item" }
            ) { routine ->
                RoutineItemCard(
                    routine = routine,
                    onRunRoutine = onRunRoutine,
                    onToggleRoutine = onToggleRoutine,
                    onDeleteRoutine = onDeleteRoutine
                )
            }
        }

        if (recentExecutions.isNotEmpty()) {
            item(key = "auto_exec_header", contentType = "section_header") {
                Text(
                    text = "Execution history",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }
            items(
                items = recentExecutions,
                key = { it.id },
                contentType = { "routine_exec" }
            ) { run ->
                RoutineExecutionItemCard(execution = run)
            }
        }
    }
}

@Composable
private fun DailyBriefingToggleCard(
    enabled: Boolean,
    morningHour: Int,
    eveningHour: Int,
    onConfigureDailyBriefing: (Boolean) -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Morning & Evening Briefings",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "WorkManager local summaries at $morningHour:00 & $eveningHour:00.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SaarthiSwitch(
                checked = enabled,
                onCheckedChange = onConfigureDailyBriefing,
                contentDescriptionText = "Daily briefings"
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleReminderCard(
    onAddScheduledReminder: (title: String, timeLabel: String, delayMinutes: Long, recurrence: String) -> Unit
) {
    var remTitle by remember { mutableStateOf("") }
    var remDelayMin by remember { mutableStateOf("15") }
    var remRecurrence by remember { mutableStateOf("NONE") }

    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Text(
            text = "Schedule background reminder",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = remTitle,
            onValueChange = { remTitle = it },
            label = { Text("Reminder title") },
            singleLine = true,
            shape = COMMS_INPUT_SHAPE,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = remDelayMin,
            onValueChange = { remDelayMin = it.filter { ch -> ch.isDigit() } },
            label = { Text("Delay in minutes") },
            singleLine = true,
            shape = COMMS_INPUT_SHAPE,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            REMINDER_RECURRENCES.forEach { (code, label) ->
                Surface(
                    onClick = { remRecurrence = code },
                    shape = CircleShape,
                    color = if (remRecurrence == code) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (remRecurrence == code) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                val mins = remDelayMin.toLongOrNull()?.coerceAtLeast(1L) ?: 15L
                onAddScheduledReminder(remTitle.trim(), "In ${mins}m ($remRecurrence)", mins, remRecurrence)
                remTitle = ""
            },
            enabled = remTitle.isNotBlank(),
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Schedule reminder") }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateRoutineCard(
    onCreateRoutine: (ActionRequest) -> Unit
) {
    var routineName by remember { mutableStateOf("") }
    var routineAction by remember { mutableStateOf(ActionId.DAILY_BRIEFING.key) }

    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Text(
            text = "User-defined routines",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = routineName,
            onValueChange = { routineName = it },
            label = { Text("Routine name (e.g. Morning check)") },
            singleLine = true,
            shape = COMMS_INPUT_SHAPE,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            ROUTINE_TARGET_ACTIONS.forEach { (id, label) ->
                Surface(
                    onClick = { routineAction = id },
                    shape = CircleShape,
                    color = if (routineAction == id) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (routineAction == id) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                onCreateRoutine(
                    ActionRequest(
                        actionId = ActionId.CREATE_ROUTINE,
                        parameters = mapOf(
                            "name" to routineName.trim(),
                            "trigger_type" to "MANUAL",
                            "target_action" to routineAction
                        ),
                        rationale = "Create automation routine '${routineName.trim()}'."
                    )
                )
                routineName = ""
            },
            enabled = routineName.isNotBlank(),
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Create routine") }
    }
}

@Composable
private fun RoutineItemCard(
    routine: AutomationRoutineEntity,
    onRunRoutine: (AutomationRoutineEntity) -> Unit,
    onToggleRoutine: (Long, Boolean) -> Unit,
    onDeleteRoutine: (Long) -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = COMMS_CARD_SHAPE,
        contentPadding = 14.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = routine.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${routine.triggerType} · ${routine.actionId}",
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.outline
                )
            }
            IconButton(onClick = { onRunRoutine(routine) }) {
                Icon(
                    imageVector = Icons.Outlined.PlayArrow,
                    contentDescription = "Run routine",
                    tint = MaterialTheme.colorScheme.primary
                )
            }
            SaarthiSwitch(
                checked = routine.enabled,
                onCheckedChange = { onToggleRoutine(routine.id, it) },
                contentDescriptionText = routine.name
            )
            IconButton(onClick = { onDeleteRoutine(routine.id) }) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete routine",
                    tint = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

@Composable
private fun RoutineExecutionItemCard(execution: RoutineExecutionEntity) {
    val formattedDate = remember(execution.executedAt) { formatExecTimestamp(execution.executedAt) }
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = AUDIT_ITEM_SHAPE,
        contentPadding = 12.dp
    ) {
        Text(
            text = "${execution.routineName} · ${execution.status} ($formattedDate)",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
fun MemoryAndAuditHubScreen(
    settings: SaarthiSettingsState,
    memories: List<MemoryEntryEntity>,
    actionHistory: List<ActionHistoryEntity>,
    feedbackMessage: String?,
    pendingApproval: PendingApproval?,
    onBack: () -> Unit,
    onToggleMemoryEnabled: (Boolean) -> Unit,
    onSaveMemory: (MemoryCategory, String, String, Boolean) -> Unit,
    onDeleteMemory: (Long) -> Unit,
    onBuildExportJson: suspend () -> String,
    onRequestClearAllData: () -> Unit,
    onApproveAction: (String) -> Unit,
    onDenyAction: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var exportNotice by remember { mutableStateOf<String?>(null) }
    var showClearDialog by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) {
            scope.launch {
                val json = onBuildExportJson()
                val ok = withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { out ->
                            out.write(json.toByteArray(Charsets.UTF_8))
                        }
                        true
                    }.getOrDefault(false)
                }
                exportNotice = if (ok) "Exported personal data JSON locally." else "Export failed."
            }
        }
    }

    val onExportClick = remember(exportLauncher) {
        { exportLauncher.launch("saarthi_personal_data.json") }
    }
    val onOpenClearDialog = remember { { showClearDialog = true } }
    val recentAudit = remember(actionHistory) { actionHistory.take(15) }

    HubSubScreenScaffold(
        title = "Memory & Action Audit",
        subtitle = "Local personal memory (secrets filtered), action history, and data export.",
        onBack = onBack,
        feedbackMessage = exportNotice ?: feedbackMessage,
        pendingApproval = pendingApproval,
        onApproveAction = onApproveAction,
        onDenyAction = onDenyAction
    ) {
        item(key = "mem_create_card", contentType = "memory_form") {
            CreateMemoryCard(
                memoryEnabled = settings.memoryEnabled,
                retentionDays = settings.memoryRetentionDays,
                onToggleMemoryEnabled = onToggleMemoryEnabled,
                onSaveMemory = onSaveMemory
            )
        }

        if (memories.isNotEmpty()) {
            items(
                items = memories,
                key = { it.id },
                contentType = { "memory_item" }
            ) { entry ->
                MemoryEntryItemCard(
                    entry = entry,
                    onDeleteMemory = onDeleteMemory
                )
            }
        }

        item(key = "mem_portability_card", contentType = "portability_card") {
            DataPortabilityCard(
                onExportClick = onExportClick,
                onClearAllClick = onOpenClearDialog
            )
        }

        item(key = "mem_audit_header", contentType = "section_header") {
            GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 16.dp) {
                Text(
                    text = "Action audit history (${actionHistory.size})",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (recentAudit.isEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "No actions executed yet. Every approved, denied, or executed assistant action is logged here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (recentAudit.isNotEmpty()) {
            items(
                items = recentAudit,
                key = { it.id },
                contentType = { "audit_item" }
            ) { entry ->
                ActionAuditItemCard(entry = entry)
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Delete all local assistant data?") },
            text = { Text("This clears chat history, captured notifications, personal memories, and action audit logs. This action requires explicit approval.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        onRequestClearAllData()
                    }
                ) { Text("Continue", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CreateMemoryCard(
    memoryEnabled: Boolean,
    retentionDays: Int,
    onToggleMemoryEnabled: (Boolean) -> Unit,
    onSaveMemory: (MemoryCategory, String, String, Boolean) -> Unit
) {
    // Scoped locally so typing never recomposes saved memory rows or action audit history
    var memTitle by remember { mutableStateOf("") }
    var memContent by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf(MemoryCategory.USER_FACT) }

    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Personal memory",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Stored locally in Room (${retentionDays}d retention). Passwords, OTPs & card numbers are blocked.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            SaarthiSwitch(
                checked = memoryEnabled,
                onCheckedChange = onToggleMemoryEnabled,
                contentDescriptionText = "Enable personal memory"
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MemoryCategory.entries.forEach { cat ->
                Surface(
                    onClick = { selectedCategory = cat },
                    shape = CircleShape,
                    color = if (selectedCategory == cat) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh
                ) {
                    Text(
                        text = cat.displayName,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (selectedCategory == cat) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = memTitle,
            onValueChange = { memTitle = it },
            label = { Text("Memory title") },
            singleLine = true,
            shape = COMMS_INPUT_SHAPE,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(8.dp))
        OutlinedTextField(
            value = memContent,
            onValueChange = { memContent = it },
            label = { Text("Details to remember") },
            shape = COMMS_INPUT_SHAPE,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(modifier = Modifier.height(10.dp))
        Button(
            onClick = {
                onSaveMemory(selectedCategory, memTitle, memContent, false)
                memTitle = ""
                memContent = ""
            },
            enabled = memoryEnabled && memTitle.isNotBlank() && memContent.isNotBlank(),
            shape = CircleShape,
            modifier = Modifier.fillMaxWidth()
        ) { Text("Save local memory") }
    }
}

@Composable
private fun MemoryEntryItemCard(
    entry: MemoryEntryEntity,
    onDeleteMemory: (Long) -> Unit
) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        shape = COMMS_CARD_SHAPE,
        contentPadding = 14.dp
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "[${entry.category}] ${entry.title}",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = entry.content,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = { onDeleteMemory(entry.id) }) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "Delete memory",
                    tint = MaterialTheme.colorScheme.outline
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DataPortabilityCard(
    onExportClick: () -> Unit,
    onClearAllClick: () -> Unit
) {
    GlassCard(modifier = Modifier.fillMaxWidth(), contentPadding = 18.dp) {
        Text(
            text = "Data portability & deletion",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Button(
                onClick = onExportClick,
                shape = CircleShape,
                modifier = Modifier.testTag("export_personal_data_button")
            ) { Text("Export JSON") }
            Button(
                onClick = onClearAllClick,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                    contentColor = MaterialTheme.colorScheme.onErrorContainer
                ),
                modifier = Modifier.testTag("clear_all_local_data_button")
            ) { Text("Delete all local data") }
        }
    }
}

@Composable
private fun ActionAuditItemCard(entry: ActionHistoryEntity) {
    val formattedDate = remember(entry.createdAt) { formatAuditTimestamp(entry.createdAt) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = AUDIT_ITEM_SHAPE,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = entry.title,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${entry.status} · ${entry.riskLevel}",
                    style = MonoSmallStyle,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                text = entry.resultMessage,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = formattedDate,
                style = MonoSmallStyle,
                color = MaterialTheme.colorScheme.outline
            )
        }
    }
}
