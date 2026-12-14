package com.example.integrations.system

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings

/**
 * Supported Android system handoffs using standard user-facing Intents and Settings panels.
 * Never claims an operation succeeded unless Android confirms a handler activity exists and launches cleanly.
 */
class SystemIntentsIntegration(private val context: Context) {

    fun openApp(appQuery: String): Pair<Boolean, String> {
        val query = appQuery.trim()
        if (query.isEmpty()) return false to "App name cannot be empty."

        // Direct package match first
        val directIntent = context.packageManager.getLaunchIntentForPackage(query)
        if (directIntent != null) {
            directIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return launchIfResolvable(directIntent, "Opened $query.")
        }

        // Resolve among visible launcher apps declared via <queries>
        val mainIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val candidates = runCatching {
            context.packageManager.queryIntentActivities(mainIntent, 0)
        }.getOrDefault(emptyList())

        val matched = candidates.firstOrNull { info ->
            val label = info.loadLabel(context.packageManager)?.toString().orEmpty()
            label.equals(query, ignoreCase = true) ||
                label.contains(query, ignoreCase = true) ||
                info.activityInfo.packageName.contains(query, ignoreCase = true)
        }

        if (matched != null) {
            val pkg = matched.activityInfo.packageName
            val label = matched.loadLabel(context.packageManager)?.toString() ?: pkg
            val launch = context.packageManager.getLaunchIntentForPackage(pkg)
            if (launch != null) {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                return launchIfResolvable(launch, "Opened $label.")
            }
        }
        return false to "Could not find an installed launchable app matching '$query'."
    }

    fun openSystemSettingsPanel(panel: String): Pair<Boolean, String> {
        val normalized = panel.trim().lowercase()
        val intent = when (normalized) {
            "wifi", "wi-fi", "internet" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
                } else {
                    Intent(Settings.ACTION_WIFI_SETTINGS)
                }
            }
            "bluetooth" -> Intent(Settings.ACTION_BLUETOOTH_SETTINGS)
            "display", "brightness" -> Intent(Settings.ACTION_DISPLAY_SETTINGS)
            "sound", "volume" -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    Intent(Settings.Panel.ACTION_VOLUME)
                } else {
                    Intent(Settings.ACTION_SOUND_SETTINGS)
                }
            }
            "notifications", "notification_access" -> Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)
            "location", "gps" -> Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)
            "assistant", "voice_input" -> Intent(Settings.ACTION_VOICE_INPUT_SETTINGS)
            "app", "app_details", "permissions" -> Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            )
            else -> Intent(Settings.ACTION_SETTINGS)
        }.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }

        val launched = launchIfResolvable(intent, "Opened Android $normalized settings.")
        if (!launched.first && normalized in setOf("wifi", "wi-fi", "internet")) {
            val fallback = Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return launchIfResolvable(fallback, "Opened Wi-Fi settings.")
        }
        return launched
    }

    fun setAlarm(hour: Int, minute: Int, label: String = ""): Pair<Boolean, String> {
        val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
            putExtra(AlarmClock.EXTRA_HOUR, hour)
            putExtra(AlarmClock.EXTRA_MINUTES, minute)
            if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        val formattedTime = String.format("%02d:%02d", hour, minute)
        return launchIfResolvable(intent, "Opened Clock to set alarm for $formattedTime.")
    }

    fun setTimer(seconds: Int, label: String = ""): Pair<Boolean, String> {
        val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            if (label.isNotBlank()) putExtra(AlarmClock.EXTRA_MESSAGE, label.trim())
            putExtra(AlarmClock.EXTRA_SKIP_UI, false)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIfResolvable(intent, "Opened Clock to start a ${seconds}s timer.")
    }

    fun shareText(text: String, subject: String = ""): Pair<Boolean, String> {
        val sendIntent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
        }
        val chooser = Intent.createChooser(sendIntent, "Share via").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIfResolvable(chooser, "Opened Android share sheet.")
    }

    fun openEmailDraft(email: String, subject: String = "", body: String = ""): Pair<Boolean, String> {
        val uri = Uri.parse("mailto:${Uri.encode(email.trim())}")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            if (subject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, subject)
            if (body.isNotBlank()) putExtra(Intent.EXTRA_TEXT, body)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return launchIfResolvable(intent, "Opened email draft to $email.")
    }

    private fun launchIfResolvable(intent: Intent, successMessage: String): Pair<Boolean, String> {
        if (intent.resolveActivity(context.packageManager) == null) {
            return false to "No compatible Android app or settings panel was found to handle this request."
        }
        return try {
            context.startActivity(intent)
            true to successMessage
        } catch (e: Throwable) {
            false to (e.localizedMessage ?: "Failed to launch Android handoff intent.")
        }
    }
}
