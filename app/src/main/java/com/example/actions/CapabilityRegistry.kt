package com.example.actions

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.SpeechRecognizer
import com.example.data.ai.ModelLoadState
import com.example.data.preferences.SaarthiSettingsState

/**
 * Computes real, honest availability and connection states for every Saarthi capability.
 * Never reports fake "Connected" statuses.
 */
class CapabilityRegistry(
    private val context: Context,
    private val permissionManager: PermissionManager
) {

    fun snapshot(
        modelState: ModelLoadState,
        settings: SaarthiSettingsState,
        hasCloudApiKey: Boolean
    ): List<CapabilityDescriptor> {
        val localAiDescriptor = when (modelState) {
            is ModelLoadState.Loaded -> CapabilityDescriptor(
                id = CapabilityId.LOCAL_AI,
                title = CapabilityId.LOCAL_AI.label,
                status = CapabilityStatus.CONNECTED,
                detail = "Gemma 3n loaded (${modelState.formattedSize})",
                actionHint = "Primary local engine"
            )
            is ModelLoadState.Loading -> CapabilityDescriptor(
                id = CapabilityId.LOCAL_AI,
                title = CapabilityId.LOCAL_AI.label,
                status = CapabilityStatus.AVAILABLE,
                detail = "Loading local Gemma 3n model…",
                actionHint = "Initializing"
            )
            is ModelLoadState.NotLoaded -> CapabilityDescriptor(
                id = CapabilityId.LOCAL_AI,
                title = CapabilityId.LOCAL_AI.label,
                status = CapabilityStatus.DISABLED,
                detail = "Model file missing at internal models/gemma-3n-E2B-it-int4.task",
                actionHint = "Reload model"
            )
            is ModelLoadState.Error -> CapabilityDescriptor(
                id = CapabilityId.LOCAL_AI,
                title = CapabilityId.LOCAL_AI.label,
                status = CapabilityStatus.ERROR,
                detail = modelState.message,
                actionHint = "Retry load"
            )
        }

        val cloudDescriptor = when {
            settings.localOnlyMode -> CapabilityDescriptor(
                id = CapabilityId.CLOUD_AI,
                title = CapabilityId.CLOUD_AI.label,
                status = CapabilityStatus.DISABLED,
                detail = "Local-only mode is active; cloud inference is blocked.",
                actionHint = "Local-only"
            )
            !settings.cloudFallback -> CapabilityDescriptor(
                id = CapabilityId.CLOUD_AI,
                title = CapabilityId.CLOUD_AI.label,
                status = CapabilityStatus.DISABLED,
                detail = "Optional secondary cloud inference is disabled by default.",
                actionHint = "Configure"
            )
            !hasCloudApiKey || settings.cloudProviderEndpoint.isBlank() -> CapabilityDescriptor(
                id = CapabilityId.CLOUD_AI,
                title = CapabilityId.CLOUD_AI.label,
                status = CapabilityStatus.AVAILABLE,
                detail = "Enabled, but provider endpoint or Keystore API key is not configured.",
                actionHint = "Add API key"
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.CLOUD_AI,
                title = CapabilityId.CLOUD_AI.label,
                status = CapabilityStatus.CONNECTED,
                detail = "${settings.cloudProviderName} configured (Keystore-backed, consent-gated).",
                actionHint = "Manage"
            )
        }

        val notifListenerGranted = permissionManager.isNotificationListenerEnabled()
        val notifDescriptor = when {
            !notifListenerGranted -> CapabilityDescriptor(
                id = CapabilityId.NOTIFICATIONS,
                title = CapabilityId.NOTIFICATIONS.label,
                status = CapabilityStatus.PERMISSION_REQUIRED,
                detail = "Grant Android Notification Access to capture local alerts.",
                actionHint = "Open access"
            )
            !settings.notificationsDigest -> CapabilityDescriptor(
                id = CapabilityId.NOTIFICATIONS,
                title = CapabilityId.NOTIFICATIONS.label,
                status = CapabilityStatus.DISABLED,
                detail = "Android access granted, but Saarthi digest toggle is off.",
                actionHint = "Enable digest"
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.NOTIFICATIONS,
                title = CapabilityId.NOTIFICATIONS.label,
                status = CapabilityStatus.CONNECTED,
                detail = "Filtering, categorization, and local Room digest active.",
                actionHint = "Manage"
            )
        }

        val contactsDescriptor = if (permissionManager.hasContactsPermission()) {
            CapabilityDescriptor(
                id = CapabilityId.CONTACTS,
                title = CapabilityId.CONTACTS.label,
                status = CapabilityStatus.CONNECTED,
                detail = "On-device contact lookup and picker ready.",
                actionHint = "Search"
            )
        } else {
            CapabilityDescriptor(
                id = CapabilityId.CONTACTS,
                title = CapabilityId.CONTACTS.label,
                status = CapabilityStatus.PERMISSION_REQUIRED,
                detail = "Contact picker works anytime; grant READ_CONTACTS for voice/text lookup.",
                actionHint = "Grant permission"
            )
        }

        val calendarDescriptor = when {
            permissionManager.hasCalendarWritePermission() -> CapabilityDescriptor(
                id = CapabilityId.CALENDAR,
                title = CapabilityId.CALENDAR.label,
                status = CapabilityStatus.CONNECTED,
                detail = "Read, search, conflict checks, and event creation enabled.",
                actionHint = "Open calendar"
            )
            permissionManager.hasCalendarReadPermission() -> CapabilityDescriptor(
                id = CapabilityId.CALENDAR,
                title = CapabilityId.CALENDAR.label,
                status = CapabilityStatus.AVAILABLE,
                detail = "Read-only granted; event creation uses Calendar app handoff.",
                actionHint = "Grant write"
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.CALENDAR,
                title = CapabilityId.CALENDAR.label,
                status = CapabilityStatus.PERMISSION_REQUIRED,
                detail = "Grant Calendar permission for schedule reading, or use Calendar intents.",
                actionHint = "Grant permission"
            )
        }

        val locationDescriptor = when {
            !permissionManager.hasAnyLocationPermission() -> CapabilityDescriptor(
                id = CapabilityId.LOCATION,
                title = CapabilityId.LOCATION.label,
                status = CapabilityStatus.PERMISSION_REQUIRED,
                detail = "Foreground location required for current position & distance.",
                actionHint = "Grant location"
            )
            !permissionManager.isLocationServiceEnabled() -> CapabilityDescriptor(
                id = CapabilityId.LOCATION,
                title = CapabilityId.LOCATION.label,
                status = CapabilityStatus.DISABLED,
                detail = "Permission granted, but device GPS/Location service is turned off.",
                actionHint = "Enable GPS"
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.LOCATION,
                title = CapabilityId.LOCATION.label,
                status = CapabilityStatus.CONNECTED,
                detail = "Foreground location, saved places, distance, and Maps handoff ready.",
                actionHint = "Open places"
            )
        }

        val hasSmsApp = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
            .resolveActivity(context.packageManager) != null
        val smsDescriptor = CapabilityDescriptor(
            id = CapabilityId.SMS,
            title = CapabilityId.SMS.label,
            status = if (hasSmsApp) CapabilityStatus.AVAILABLE else CapabilityStatus.UNSUPPORTED,
            detail = if (hasSmsApp) {
                "Drafts & native SMS app handoff with explicit user review."
            } else {
                "No SMS messaging app detected on this device."
            },
            actionHint = "Draft SMS"
        )

        val callScreeningDescriptor = when {
            !permissionManager.isCallScreeningRoleAvailable() -> CapabilityDescriptor(
                id = CapabilityId.CALL_SCREENING,
                title = CapabilityId.CALL_SCREENING.label,
                status = CapabilityStatus.UNSUPPORTED,
                detail = "Android Call Screening role is not available on this device.",
                actionHint = "Unavailable"
            )
            permissionManager.isCallScreeningRoleHeld() -> CapabilityDescriptor(
                id = CapabilityId.CALL_SCREENING,
                title = CapabilityId.CALL_SCREENING.label,
                status = CapabilityStatus.CONNECTED,
                detail = "Deterministic CallScreeningService active (allow/block/spam rules).",
                actionHint = "Manage rules"
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.CALL_SCREENING,
                title = CapabilityId.CALL_SCREENING.label,
                status = CapabilityStatus.ROLE_REQUIRED,
                detail = "Select Saarthi as your Call Screening app to screen incoming calls.",
                actionHint = "Request role"
            )
        }

        val assistantRoleDescriptor = when {
            permissionManager.isAssistantRoleHeld() -> CapabilityDescriptor(
                id = CapabilityId.ASSISTANT_ROLE,
                title = CapabilityId.ASSISTANT_ROLE.label,
                status = CapabilityStatus.CONNECTED,
                detail = "Saarthi is set as the default digital assistant (explicit invocation).",
                actionHint = "Configured"
            )
            permissionManager.isAssistantRoleAvailable() -> CapabilityDescriptor(
                id = CapabilityId.ASSISTANT_ROLE,
                title = CapabilityId.ASSISTANT_ROLE.label,
                status = CapabilityStatus.ROLE_REQUIRED,
                detail = "Eligible via ACTION_ASSIST & VoiceInteractionService. No always-on mic.",
                actionHint = "Set assistant"
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.ASSISTANT_ROLE,
                title = CapabilityId.ASSISTANT_ROLE.label,
                status = CapabilityStatus.AVAILABLE,
                detail = "ROLE_ASSISTANT unavailable on this ROM; ACTION_ASSIST shortcut supported.",
                actionHint = "System settings"
            )
        }

        val speechAvailable = try {
            SpeechRecognizer.isRecognitionAvailable(context)
        } catch (_: Throwable) {
            false
        }
        val voiceDescriptor = when {
            !permissionManager.hasMicrophonePermission() -> CapabilityDescriptor(
                id = CapabilityId.VOICE,
                title = CapabilityId.VOICE.label,
                status = CapabilityStatus.PERMISSION_REQUIRED,
                detail = "Grant microphone permission for speech recognition. TTS works locally.",
                actionHint = "Grant mic"
            )
            !speechAvailable -> CapabilityDescriptor(
                id = CapabilityId.VOICE,
                title = CapabilityId.VOICE.label,
                status = CapabilityStatus.AVAILABLE,
                detail = "Local Text-to-Speech ready; no system SpeechRecognizer service found.",
                actionHint = "Voice settings"
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.VOICE,
                title = CapabilityId.VOICE.label,
                status = CapabilityStatus.CONNECTED,
                detail = "Explicit mic speech-to-text & local Text-to-Speech ready.",
                actionHint = "Voice settings"
            )
        }

        val automationDescriptor = if (permissionManager.hasPostNotificationsPermission()) {
            CapabilityDescriptor(
                id = CapabilityId.AUTOMATION,
                title = CapabilityId.AUTOMATION.label,
                status = CapabilityStatus.CONNECTED,
                detail = "WorkManager reminders, routines, and daily briefings active.",
                actionHint = "Manage"
            )
        } else {
            CapabilityDescriptor(
                id = CapabilityId.AUTOMATION,
                title = CapabilityId.AUTOMATION.label,
                status = CapabilityStatus.PERMISSION_REQUIRED,
                detail = "Grant POST_NOTIFICATIONS so scheduled reminders can alert you.",
                actionHint = "Grant alerts"
            )
        }

        val memoryDescriptor = CapabilityDescriptor(
            id = CapabilityId.MEMORY,
            title = CapabilityId.MEMORY.label,
            status = if (settings.memoryEnabled) CapabilityStatus.CONNECTED else CapabilityStatus.DISABLED,
            detail = if (settings.memoryEnabled) {
                "Local Room memory active (credentials filtered, ${settings.memoryRetentionDays}d retention)."
            } else {
                "Personal memory recording is disabled."
            },
            actionHint = "Manage"
        )

        return listOf(
            localAiDescriptor,
            cloudDescriptor,
            notifDescriptor,
            contactsDescriptor,
            calendarDescriptor,
            locationDescriptor,
            smsDescriptor,
            callScreeningDescriptor,
            assistantRoleDescriptor,
            voiceDescriptor,
            automationDescriptor,
            memoryDescriptor
        )
    }
}
