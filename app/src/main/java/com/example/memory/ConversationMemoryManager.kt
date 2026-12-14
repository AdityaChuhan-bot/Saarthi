package com.example.memory

import com.example.data.local.ActionHistoryEntity
import com.example.data.local.ChatMessageEntity
import com.example.data.local.MemoryEntryDao
import com.example.data.local.MemoryEntryEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.SavedLocationEntity
import com.example.data.preferences.UserProfile
import kotlinx.coroutines.flow.Flow
import org.json.JSONArray
import org.json.JSONObject

enum class MemoryCategory(val key: String, val displayName: String) {
    PREFERENCE("PREFERENCE", "Preference"),
    USER_FACT("USER_FACT", "Personal fact"),
    ACTIVE_PROJECT("ACTIVE_PROJECT", "Active project"),
    FREQUENT_CONTACT("FREQUENT_CONTACT", "Contact note"),
    CONVERSATION_SUMMARY("CONVERSATION_SUMMARY", "Summary");

    companion object {
        fun fromKey(key: String?): MemoryCategory =
            entries.firstOrNull { it.key.equals(key?.trim(), ignoreCase = true) } ?: USER_FACT
    }
}

sealed interface MemorySaveResult {
    data class Saved(val id: Long) : MemorySaveResult
    data object Disabled : MemorySaveResult
    data class RejectedSensitive(val reason: String) : MemorySaveResult
    data class Invalid(val reason: String) : MemorySaveResult
}

/**
 * Local-first personal memory manager.
 * - Persists user-provided facts, preferences, and projects in local Room storage.
 * - Actively blocks accidental storage of passwords, OTPs, CVVs, PINs, API keys, and payment card numbers.
 * - Supports editing, deleting, retention cleanup, and local JSON data export.
 */
class ConversationMemoryManager(
    private val memoryDao: MemoryEntryDao
) {
    val memories: Flow<List<MemoryEntryEntity>> = memoryDao.observeAllMemories()

    suspend fun saveMemory(
        category: MemoryCategory,
        title: String,
        content: String,
        memoryEnabled: Boolean,
        allowCloudContext: Boolean = false
    ): MemorySaveResult {
        if (!memoryEnabled) return MemorySaveResult.Disabled
        val cleanTitle = title.trim()
        val cleanContent = content.trim()
        if (cleanTitle.isEmpty() || cleanContent.isEmpty()) {
            return MemorySaveResult.Invalid("Memory title and details cannot be empty.")
        }
        val sensitiveReason = detectSensitiveSecret("$cleanTitle $cleanContent")
        if (sensitiveReason != null) {
            return MemorySaveResult.RejectedSensitive(sensitiveReason)
        }
        val now = System.currentTimeMillis()
        val id = memoryDao.insert(
            MemoryEntryEntity(
                category = category.key,
                title = cleanTitle.take(120),
                content = cleanContent.take(600),
                allowCloudContext = allowCloudContext,
                createdAt = now,
                updatedAt = now
            )
        )
        return MemorySaveResult.Saved(id)
    }

    suspend fun updateMemory(
        id: Long,
        category: MemoryCategory,
        title: String,
        content: String,
        allowCloudContext: Boolean
    ): MemorySaveResult {
        val cleanTitle = title.trim()
        val cleanContent = content.trim()
        if (cleanTitle.isEmpty() || cleanContent.isEmpty()) {
            return MemorySaveResult.Invalid("Memory title and details cannot be empty.")
        }
        val sensitiveReason = detectSensitiveSecret("$cleanTitle $cleanContent")
        if (sensitiveReason != null) {
            return MemorySaveResult.RejectedSensitive(sensitiveReason)
        }
        memoryDao.update(
            id = id,
            title = cleanTitle.take(120),
            content = cleanContent.take(600),
            category = category.key,
            allowCloud = allowCloudContext,
            updatedAt = System.currentTimeMillis()
        )
        return MemorySaveResult.Saved(id)
    }

    suspend fun deleteMemory(id: Long) = memoryDao.deleteById(id)

    suspend fun clearAllMemories() = memoryDao.clearAll()

    suspend fun applyRetention(retentionDays: Int) {
        val cutoff = System.currentTimeMillis() - retentionDays.coerceAtLeast(1).toLong() * 86_400_000L
        memoryDao.deleteOlderThan(cutoff)
    }

    suspend fun retrieveRelevantMemories(
        query: String,
        forCloud: Boolean,
        limit: Int = 5
    ): List<MemoryEntryEntity> {
        val all = memoryDao.getAllSnapshot()
        val permitted = if (forCloud) all.filter { it.allowCloudContext } else all
        if (permitted.isEmpty()) return emptyList()

        val tokens = query.lowercase()
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 3 }
            .toSet()

        if (tokens.isEmpty()) return permitted.take(limit)

        return permitted
            .sortedByDescending { entry ->
                val haystack = "${entry.title} ${entry.content} ${entry.category}".lowercase()
                val matches = tokens.count { haystack.contains(it) }
                matches * 1000L + (entry.updatedAt / 1_000_000L)
            }
            .take(limit)
    }

    suspend fun exportPersonalDataJson(
        profile: UserProfile,
        messages: List<ChatMessageEntity>,
        reminders: List<ReminderEntity>,
        savedLocations: List<SavedLocationEntity>,
        actionHistory: List<ActionHistoryEntity>
    ): String {
        val memoriesSnapshot = memoryDao.getAllSnapshot()
        val root = JSONObject().apply {
            put("exportedAtMillis", System.currentTimeMillis())
            put("app", "Saarthi")
            put("storageEncryptionNote", "Exported from local unencrypted Room database.")
            put(
                "profile",
                JSONObject().apply {
                    put("preferredName", profile.preferredName)
                    put("fullName", profile.fullName)
                    put("preferredFormOfAddress", profile.preferredFormOfAddress)
                }
            )
            put(
                "memories",
                JSONArray().apply {
                    memoriesSnapshot.forEach { m ->
                        put(
                            JSONObject().apply {
                                put("category", m.category)
                                put("title", m.title)
                                put("content", m.content)
                                put("updatedAt", m.updatedAt)
                            }
                        )
                    }
                }
            )
            put(
                "reminders",
                JSONArray().apply {
                    reminders.forEach { r ->
                        put(
                            JSONObject().apply {
                                put("title", r.title)
                                put("timeLabel", r.timeLabel)
                                put("completed", r.isCompleted)
                                put("recurrence", r.recurrenceRule)
                            }
                        )
                    }
                }
            )
            put(
                "savedLocations",
                JSONArray().apply {
                    savedLocations.forEach { loc ->
                        put(
                            JSONObject().apply {
                                put("label", loc.label)
                                put("address", loc.address)
                                put("latitude", loc.latitude)
                                put("longitude", loc.longitude)
                            }
                        )
                    }
                }
            )
            put(
                "messagesCount",
                messages.size
            )
            put(
                "actionHistoryCount",
                actionHistory.size
            )
        }
        return root.toString(2)
    }

    companion object {
        private val SENSITIVE_KEYWORDS = listOf(
            "password", "passcode", "otp", "one-time code", "cvv", "cvc",
            "pin is", "atm pin", "upi pin", "secret key", "api key", "private key",
            "seed phrase", "recovery phrase", "credit card", "debit card"
        )
        private val CARD_NUMBER_REGEX = Regex("\\b(?:\\d[ -]*?){13,19}\\b")
        private val API_KEY_PREFIX_REGEX = Regex("\\b(sk-[A-Za-z0-9]{16,}|AIza[0-9A-Za-z_-]{20,}|ghp_[A-Za-z0-9]{20,})\\b")

        /**
         * Returns a rejection reason if the text appears to contain passwords, OTPs,
         * financial credentials, or API keys so they are never auto-saved into memory.
         */
        fun detectSensitiveSecret(text: String): String? {
            val lowered = text.lowercase()
            val matchedKeyword = SENSITIVE_KEYWORDS.firstOrNull { lowered.contains(it) }
            if (matchedKeyword != null) {
                return "Blocked saving sensitive credential ('$matchedKeyword') to personal memory."
            }
            if (API_KEY_PREFIX_REGEX.containsMatchIn(text)) {
                return "Blocked saving an API key or secret token to personal memory."
            }
            if (CARD_NUMBER_REGEX.containsMatchIn(text)) {
                return "Blocked saving a potential payment card or financial account number to personal memory."
            }
            return null
        }
    }
}
