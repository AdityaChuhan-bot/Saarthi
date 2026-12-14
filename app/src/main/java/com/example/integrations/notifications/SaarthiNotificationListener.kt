package com.example.integrations.notifications

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.example.data.local.NotificationAppFilterEntity
import com.example.data.local.NotificationItemEntity
import com.example.data.local.SaarthiDatabase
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
 * Single audited NotificationListenerService for Saarthi.
 * Captures user-visible notifications only when Android Notification Access is granted
 * and Saarthi's digest setting is enabled, applying per-app filters, duplicate suppression,
 * categorization, importance tagging, and local retention cleanup.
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
        if (flags and Notification.FLAG_FOREGROUND_SERVICE != 0) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
        if (title.isBlank() && text.isBlank()) return

        serviceScope.launch {
            try {
                val settings = settingsRepository.settingsFlow.first()
                if (!settings.notificationsDigest) return@launch

                val db = SaarthiDatabase.getInstance(applicationContext)
                val appFilterDao = db.notificationAppFilterDao()
                val notificationDao = db.notificationDao()

                val appLabel = try {
                    packageManager.getApplicationLabel(
                        packageManager.getApplicationInfo(sbn.packageName, 0)
                    ).toString()
                } catch (_: Exception) {
                    sbn.packageName
                }

                // Respect per-app notification filter controls
                val existingFilter = appFilterDao.getByPackage(sbn.packageName)
                if (existingFilter == null) {
                    appFilterDao.upsert(
                        NotificationAppFilterEntity(
                            packageName = sbn.packageName,
                            appLabel = appLabel,
                            captureEnabled = true,
                            markImportant = false
                        )
                    )
                } else if (!existingFilter.captureEnabled) {
                    return@launch
                }

                // Duplicate detection within 2-minute window
                val normalizedSummary = text.take(600)
                val contentHash = "${sbn.packageName}|${title.lowercase()}|${normalizedSummary.lowercase()}".hashCode().toString()
                val duplicateCount = notificationDao.countRecentByHash(
                    hash = contentHash,
                    sinceMillis = sbn.postTime - DUPLICATE_WINDOW_MS
                )
                if (duplicateCount > 0) return@launch

                val category = classifyCategory(notification.category, sbn.packageName, title, normalizedSummary)
                val isImportant = (existingFilter?.markImportant == true) ||
                    detectImportance(category, title, normalizedSummary)

                val stableId = (sbn.key + "|" + sbn.postTime).hashCode().toLong().absoluteValue + 1L
                val time = SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(sbn.postTime))

                notificationDao.insert(
                    NotificationItemEntity(
                        id = stableId,
                        sender = appLabel,
                        title = title.ifBlank { appLabel },
                        summary = normalizedSummary,
                        timeLabel = time,
                        isUnread = true,
                        createdAt = sbn.postTime,
                        packageName = sbn.packageName,
                        category = category,
                        isImportant = isImportant,
                        contentHash = contentHash
                    )
                )

                // Apply local retention window cleanly
                val retentionCutoff = System.currentTimeMillis() -
                    settings.notificationRetentionDays.toLong() * 24L * 60L * 60L * 1000L
                notificationDao.deleteOlderThan(retentionCutoff)
            } catch (_: Exception) {
                // Notification capture must never crash the Android system callback.
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }

    companion object {
        private const val DUPLICATE_WINDOW_MS = 120_000L

        fun classifyCategory(
            androidCategory: String?,
            packageName: String,
            title: String,
            body: String
        ): String {
            val combined = "$packageName $title $body".lowercase()
            return when {
                androidCategory == Notification.CATEGORY_MESSAGE ||
                    combined.contains("whatsapp") ||
                    combined.contains("messaging") ||
                    combined.contains("telegram") ||
                    combined.contains("sms") -> "MESSAGE"
                androidCategory == Notification.CATEGORY_EVENT ||
                    androidCategory == Notification.CATEGORY_REMINDER ||
                    combined.contains("calendar") ||
                    combined.contains("meeting") -> "CALENDAR"
                androidCategory == Notification.CATEGORY_EMAIL ||
                    combined.contains("mail") -> "EMAIL"
                combined.contains("bank") ||
                    combined.contains("payment") ||
                    combined.contains("upi") ||
                    combined.contains("debited") ||
                    combined.contains("credited") -> "FINANCE"
                androidCategory == Notification.CATEGORY_CALL ||
                    combined.contains("missed call") -> "CALL"
                else -> "GENERAL"
            }
        }

        fun detectImportance(category: String, title: String, body: String): Boolean {
            if (category == "CALL" || category == "CALENDAR") return true
            val combined = "$title $body".lowercase()
            val urgentKeywords = listOf("urgent", "asap", "emergency", "missed call", "flight", "delivery arrived", "security alert")
            return urgentKeywords.any { combined.contains(it) }
        }
    }
}
