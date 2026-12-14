package com.example.actions

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.speech.SpeechRecognizer
import com.example.data.ai.ModelLoadState
import com.example.data.preferences.SaarthiSettingsState

/**
 * Computes real, honest availability and permission states for every Saarthi capability.
 * Never reports fake "Connected" or "Granted" statuses.
 *
 * The 6 primary interactive capabilities appear first in explicit verification order:
 * Contacts -> Calendar -> Location -> Notifications -> SMS composer -> Call screening.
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
        val contactsDescriptor = if (permissionManager.hasContactsPermission()) {
            CapabilityDescriptor(
                id = CapabilityId.CONTACTS,
                title = CapabilityId.CONTACTS.label,
                status = CapabilityStatus.CONNECTED,
                detail = "READ_CONTACTS granted. On-device contact lookup and picker ready.",
                actionHint = "Open contacts",
                permissionBadge = CapabilityPermissionBadge.GRANTED
            )
        } else {
            CapabilityDescriptor(
                id = CapabilityId.CONTACTS,
                title = CapabilityId.CONTACTS.label,
                status = CapabilityStatus.PERMISSION_REQUIRED,
                detail = "Tap to request READ_CONTACTS for on-device contact lookup. Contact picker also works anytime.",
                actionHint = "Request permission",
                permissionBadge = CapabilityPermissionBadge.NOT_GRANTED
            )
        }

        val calendarDescriptor = when {
            permissionManager.hasCalendarWritePermission() -> CapabilityDescriptor(
                id = CapabilityId.CALENDAR,
                title = CapabilityId.CALENDAR.label,
                status = CapabilityStatus.CONNECTED,
                detail = "READ_CALENDAR & WRITE_CALENDAR granted. Schedule reading and event creation active.",
                actionHint = "Open calendar",
                permissionBadge = CapabilityPermissionBadge.GRANTED
            )
            permissionManager.hasCalendarReadPermission() -> CapabilityDescriptor(
                id = CapabilityId.CALENDAR,
                title = CapabilityId.CALENDAR.label,
                status = CapabilityStatus.AVAILABLE,
                detail = "Read granted, write not granted. Tap to request WRITE_CALENDAR or open Calendar.",
                actionHint = "Grant write",
                permissionBadge = CapabilityPermissionBadge.NOT_GRANTED
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.CALENDAR,
                title = CapabilityId.CALENDAR.label,
                status = CapabilityStatus.PERMISSION_REQUIRED,
                detail = "Tap to request Calendar permission for schedule reading and event creation.",
                actionHint = "Request permission",
                permissionBadge = CapabilityPermissionBadge.NOT_GRANTED
            )
        }

        val locationDescriptor = when {
            !permissionManager.hasAnyLocationPermission() -> CapabilityDescriptor(
                id = CapabilityId.LOCATION,
                title = CapabilityId.LOCATION.label,
                status = CapabilityStatus.PERMISSION_REQUIRED,
                detail = "Tap to request foreground location permission for current position & distance.",
                actionHint = "Request permission",
                permissionBadge = CapabilityPermissionBadge.NOT_GRANTED
            )
            !permissionManager.isLocationServiceEnabled() -> CapabilityDescriptor(
                id = CapabilityId.LOCATION,
                title = CapabilityId.LOCATION.label,
                status = CapabilityStatus.DISABLED,
                detail = "Location permission is granted, but device Location Services (GPS) is turned off.",
                actionHint = "Enable GPS",
                permissionBadge = CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.LOCATION,
                title = CapabilityId.LOCATION.label,
                status = CapabilityStatus.CONNECTED,
                detail = "Foreground location granted & active. Saved places, distance, and Maps handoff ready.",
                actionHint = "Open location",
                permissionBadge = CapabilityPermissionBadge.GRANTED
            )
        }

        val notifListenerGranted = permissionManager.isNotificationListenerEnabled()
        val notifDescriptor = when {
            !notifListenerGranted -> CapabilityDescriptor(
                id = CapabilityId.NOTIFICATIONS,
                title = CapabilityId.NOTIFICATIONS.label,
                status = CapabilityStatus.PERMISSION_REQUIRED,
                detail = "Tap to open Settings > Notifications > Special app access > Notification access > Saarthi.",
                actionHint = "Open access",
                permissionBadge = CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            )
            !settings.notificationsDigest -> CapabilityDescriptor(
                id = CapabilityId.NOTIFICATIONS,
                title = CapabilityId.NOTIFICATIONS.label,
                status = CapabilityStatus.DISABLED,
                detail = "Android Notification Access is granted, but Saarthi digest capture is toggled off in Settings.",
                actionHint = "Enable digest",
                permissionBadge = CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.NOTIFICATIONS,
                title = CapabilityId.NOTIFICATIONS.label,
                status = CapabilityStatus.CONNECTED,
                detail = "NotificationListenerService enabled and local Room digest active.",
                actionHint = "Manage",
                permissionBadge = CapabilityPermissionBadge.GRANTED
            )
        }

        val hasSmsApp = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:"))
            .resolveActivity(context.packageManager) != null
        val smsDescriptor = CapabilityDescriptor(
            id = CapabilityId.SMS,
            title = "SMS Composer",
            status = if (hasSmsApp) CapabilityStatus.AVAILABLE else CapabilityStatus.UNSUPPORTED,
            detail = if (hasSmsApp) {
                "Opens a native SMS draft for manual send only — no SMS permission needed, no silent sending."
            } else {
                "No native SMS app detected on this device."
            },
            actionHint = "Open SMS draft",
            permissionBadge = if (hasSmsApp) {
                CapabilityPermissionBadge.GRANTED
            } else {
                CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            }
        )

        val callScreeningDescriptor = when {
            !permissionManager.isCallScreeningRoleAvailable() -> CapabilityDescriptor(
                id = CapabilityId.CALL_SCREENING,
                title = CapabilityId.CALL_SCREENING.label,
                status = CapabilityStatus.UNSUPPORTED,
                detail = "Android Call Screening role is not available on this device.",
                actionHint = "Unavailable",
                permissionBadge = CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            )
            permissionManager.isCallScreeningRoleHeld() -> CapabilityDescriptor(
                id = CapabilityId.CALL_SCREENING,
                title = CapabilityId.CALL_SCREENING.label,
                status = CapabilityStatus.CONNECTED,
                detail = "Active Caller ID & spam app. Unmatched calls default to ALLOW; tap to manage rules.",
                actionHint = "Manage rules",
                permissionBadge = CapabilityPermissionBadge.GRANTED
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.CALL_SCREENING,
                title = CapabilityId.CALL_SCREENING.label,
                status = CapabilityStatus.ROLE_REQUIRED,
                detail = "Tap to set Saarthi as your Caller ID & spam app via Android role prompt. Default for unmatched calls is ALLOW.",
                actionHint = "Request role",
                permissionBadge = CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            )
        }

        val localAiDescriptor = when (modelState) {
            is ModelLoadState.Loaded -> CapabilityDescriptor(
                id = CapabilityId.LOCAL_AI,
                title = CapabilityId.LOCAL_AI.label,
                status = CapabilityStatus.CONNECTED,
                detail = "Gemma 3n loaded (${modelState.formattedSize})",
                actionHint = "Primary local engine",
                permissionBadge = CapabilityPermissionBadge.GRANTED
            )
            is ModelLoadState.Loading -> CapabilityDescriptor(
                id = CapabilityId.LOCAL_AI,
                title = CapabilityId.LOCAL_AI.label,
                status = CapabilityStatus.AVAILABLE,
                detail = "Loading local Gemma 3n model…",
                actionHint = "Initializing",
                permissionBadge = CapabilityPermissionBadge.GRANTED
            )
            is ModelLoadState.NotLoaded -> CapabilityDescriptor(
                id = CapabilityId.LOCAL_AI,
                title = CapabilityId.LOCAL_AI.label,
                status = CapabilityStatus.DISABLED,
                detail = "Model file missing at internal models/gemma-3n-E2B-it-int4.task",
                actionHint = "Reload model",
                permissionBadge = CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            )
            is ModelLoadState.Error -> CapabilityDescriptor(
                id = CapabilityId.LOCAL_AI,
                title = CapabilityId.LOCAL_AI.label,
                status = CapabilityStatus.ERROR,
                detail = modelState.message,
                actionHint = "Retry load",
                permissionBadge = CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            )
        }

        val cloudDescriptor = when {
            settings.localOnlyMode -> CapabilityDescriptor(
                id = CapabilityId.CLOUD_AI,
                title = CapabilityId.CLOUD_AI.label,
                status = CapabilityStatus.DISABLED,
                detail = "Local-only mode is active; cloud inference is blocked.",
                actionHint = "Local-only",
                permissionBadge = CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            )
            !settings.cloudFallback -> CapabilityDescriptor(
                id = CapabilityId.CLOUD_AI,
                title = CapabilityId.CLOUD_AI.label,
                status = CapabilityStatus.DISABLED,
                detail = "Optional secondary cloud inference is disabled by default.",
                actionHint = "Configure",
                permissionBadge = CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            )
            !hasCloudApiKey || settings.cloudProviderEndpoint.isBlank() -> CapabilityDescriptor(
                id = CapabilityId.CLOUD_AI,
                title = CapabilityId.CLOUD_AI.label,
                status = CapabilityStatus.AVAILABLE,
                detail = "Enabled, but provider endpoint or Keystore API key is not configured.",
                actionHint = "Add API key",
                permissionBadge = CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.CLOUD_AI,
                title = CapabilityId.CLOUD_AI.label,
                status = CapabilityStatus.CONNECTED,
                detail = "${settings.cloudProviderName} configured (Keystore-backed, consent-gated).",
                actionHint = "Manage",
                permissionBadge = CapabilityPermissionBadge.GRANTED
            )
        }

        val assistantRoleDescriptor = when {
            permissionManager.isAssistantRoleHeld() -> CapabilityDescriptor(
                id = CapabilityId.ASSISTANT_ROLE,
                title = CapabilityId.ASSISTANT_ROLE.label,
                status = CapabilityStatus.CONNECTED,
                detail = "Saarthi is set as the default digital assistant (explicit invocation).",
                actionHint = "Configured",
                permissionBadge = CapabilityPermissionBadge.GRANTED
            )
            permissionManager.isAssistantRoleAvailable() -> CapabilityDescriptor(
                id = CapabilityId.ASSISTANT_ROLE,
                title = CapabilityId.ASSISTANT_ROLE.label,
                status = CapabilityStatus.ROLE_REQUIRED,
                detail = "Eligible via ACTION_ASSIST & VoiceInteractionService. No always-on mic.",
                actionHint = "Set assistant",
                permissionBadge = CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.ASSISTANT_ROLE,
                title = CapabilityId.ASSISTANT_ROLE.label,
                status = CapabilityStatus.AVAILABLE,
                detail = "ROLE_ASSISTANT unavailable on this ROM; ACTION_ASSIST shortcut supported.",
                actionHint = "System settings",
                permissionBadge = CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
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
                actionHint = "Grant mic",
                permissionBadge = CapabilityPermissionBadge.NOT_GRANTED
            )
            !speechAvailable -> CapabilityDescriptor(
                id = CapabilityId.VOICE,
                title = CapabilityId.VOICE.label,
                status = CapabilityStatus.AVAILABLE,
                detail = "Local Text-to-Speech ready; no system SpeechRecognizer service found.",
                actionHint = "Voice settings",
                permissionBadge = CapabilityPermissionBadge.GRANTED
            )
            else -> CapabilityDescriptor(
                id = CapabilityId.VOICE,
                title = CapabilityId.VOICE.label,
                status = CapabilityStatus.CONNECTED,
                detail = "Explicit mic speech-to-text & local Text-to-Speech ready.",
                actionHint = "Voice settings",
                permissionBadge = CapabilityPermissionBadge.GRANTED
            )
        }

        val automationDescriptor = if (permissionManager.hasPostNotificationsPermission()) {
            CapabilityDescriptor(
                id = CapabilityId.AUTOMATION,
                title = CapabilityId.AUTOMATION.label,
                status = CapabilityStatus.CONNECTED,
                detail = "WorkManager reminders, routines, and daily briefings active.",
                actionHint = "Manage",
                permissionBadge = CapabilityPermissionBadge.GRANTED
            )
        } else {
            CapabilityDescriptor(
                id = CapabilityId.AUTOMATION,
                title = CapabilityId.AUTOMATION.label,
                status = CapabilityStatus.PERMISSION_REQUIRED,
                detail = "Grant POST_NOTIFICATIONS so scheduled reminders can alert you.",
                actionHint = "Grant alerts",
                permissionBadge = CapabilityPermissionBadge.NOT_GRANTED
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
            actionHint = "Manage",
            permissionBadge = if (settings.memoryEnabled) {
                CapabilityPermissionBadge.GRANTED
            } else {
                CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
            }
        )

        return listOf(
            // 6 primary capabilities in exact verification order:
            contactsDescriptor,
            calendarDescriptor,
            locationDescriptor,
            notifDescriptor,
            smsDescriptor,
            callScreeningDescriptor,
            // Remaining system & AI capabilities:
            localAiDescriptor,
            cloudDescriptor,
            assistantRoleDescriptor,
            voiceDescriptor,
            automationDescriptor,
            memoryDescriptor
        )
    }
}
