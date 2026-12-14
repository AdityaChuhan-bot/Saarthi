package com.example.integrations.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.text.TextUtils
import com.example.data.local.SaarthiDatabase
import com.example.data.local.NotificationItemEntity
import com.example.data.preferences.SettingsPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.absoluteValue

/**
 * Captures user-visible notification text only after the user explicitly grants
 * Android's Notification Access special permission and enables Saarthi's digest.
 */
class SaarthiNotificationListener : NotificationListenerService() {
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var settingsRepository: SettingsPreferencesRepository

    override fun onCreate() {
        super.onCreate()
        settingsRepository = SettingsPreferencesRepository(applicationContext)
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName == packageName) return
        val notification = sbn.notification ?: return
        val flags = notification.flags
        if (flags and Notification.FLAG_GROUP_SUMMARY != 0) return
        if (flags and Notification.FLAG_ONGOING_EVENT != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        serviceScope.launch {
            try {
                if (!settingsRepository.settingsFlow.first().notificationsDigest) return@launch
                val appLabel = try {
                    packageManager.getApplicationLabel(
                        packageManager.getApplicationInfo(sbn.packageName, 0)
                    ).toString()
                } catch (_: Exception) {
                    sbn.packageName
                }
                val stableId = sbn.key.hashCode().toLong().absoluteValue + 1L
                val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(sbn.postTime))
                SaarthiDatabase.getInstance(applicationContext).notificationDao().insert(
                    NotificationItemEntity(
                        id = stableId,
                        sender = appLabel,
                        title = title.ifBlank { appLabel },
                        summary = text.take(1000),
                        timeLabel = time,
                        isUnread = true,
                        createdAt = sbn.postTime
                    )
                )
            } catch (_: Exception) {
                // Notification capture must never crash the Android system callback.
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
