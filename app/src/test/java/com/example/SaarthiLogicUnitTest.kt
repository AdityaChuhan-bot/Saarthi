package com.example

import com.example.data.SaarthiRepository
import com.example.data.ai.PromptFormatter
import com.example.data.local.ChatMessageDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.NotificationDao
import com.example.data.local.NotificationItemEntity
import com.example.data.local.ReminderDao
import com.example.data.local.ReminderEntity
import com.example.data.preferences.PersonalizationSettings
import com.example.data.preferences.ResponseStyle
import com.example.data.preferences.UserProfile
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM unit tests verifying profile greeting logic, personalization prompt formatting,
 * safe legacy demo cleanup, edit-in-place without duplicates, regenerate, and empty clear.
 */
class SaarthiLogicUnitTest {

    @Test
    fun `user profile greeting display name handles empty, preferred name, and form of address`() {
        assertEquals("", UserProfile().greetingDisplayName)
        assertEquals("", UserProfile(preferredName = "   ", preferredFormOfAddress = "Dr.").greetingDisplayName)
        assertEquals("Aditya", UserProfile(preferredName = " Aditya ").greetingDisplayName)
        assertEquals(
            "Dr. Aditya",
            UserProfile(preferredName = "Aditya", preferredFormOfAddress = "Dr.").greetingDisplayName
        )
    }

    @Test
    fun `personalization settings fallback assistant name and response style parsing`() {
        assertEquals("Saarthi", PersonalizationSettings(assistantDisplayName = "  ").effectiveAssistantName)
        assertEquals("Nova", PersonalizationSettings(assistantDisplayName = " Nova ").effectiveAssistantName)
        assertEquals(ResponseStyle.CONCISE, ResponseStyle.fromKey("concise"))
        assertEquals(ResponseStyle.DETAILED, ResponseStyle.fromKey("detailed"))
        assertEquals(ResponseStyle.BALANCED, ResponseStyle.fromKey("unknown"))
        assertEquals(ResponseStyle.BALANCED, ResponseStyle.fromKey(null))
    }

    @Test
    fun `prompt formatter adapts style and user identity without touching model runtime`() {
        val profile = UserProfile(preferredName = "Aditya")
        val concisePrompt = PromptFormatter.buildPrompt(
            userMessage = "Summarize Kotlin Flow",
            personalization = PersonalizationSettings(
                assistantDisplayName = "Saarthi",
                responseStyle = ResponseStyle.CONCISE
            ),
            profile = profile
        )
        val detailedPrompt = PromptFormatter.buildPrompt(
            userMessage = "Summarize Kotlin Flow",
            personalization = PersonalizationSettings(
                assistantDisplayName = "Saarthi",
                responseStyle = ResponseStyle.DETAILED
            ),
            profile = profile
        )

        assertTrue(concisePrompt.contains("concise", ignoreCase = true))
        assertTrue(concisePrompt.contains("Aditya"))
        assertTrue(concisePrompt.contains("Summarize Kotlin Flow"))
        assertTrue(detailedPrompt.contains("detailed", ignoreCase = true))
        assertFalse(concisePrompt.contains("Aarav", ignoreCase = true))
    }

    @Test
    fun `repository demo cleanup removes only legacy demo rows and preserves real user data`() = runBlocking {
        val chatDao = InMemoryChatMessageDao()
        val reminderDao = InMemoryReminderDao()
        val notificationDao = InMemoryNotificationDao()
        val repo = SaarthiRepository(chatDao, reminderDao, notificationDao)

        // Seed legacy fictional rows alongside real user rows
        reminderDao.insert(ReminderEntity(title = "Compose blur sync", timeLabel = "2:30 PM"))
        reminderDao.insert(ReminderEntity(title = "Doctor appointment", timeLabel = "4:30 PM"))

        notificationDao.insertAll(
            listOf(
                NotificationItemEntity(
                    sender = "Priya",
                    title = "Compose blur benchmarks",
                    summary = "Demo",
                    timeLabel = "9:18 AM"
                ),
                NotificationItemEntity(
                    sender = "Calendar",
                    title = "Flight check-in",
                    summary = "Real user alert",
                    timeLabel = "11:00 AM"
                )
            )
        )

        chatDao.insert(
            ChatMessageEntity(
                isFromUser = true,
                body = "Catch me up on my morning notifications and check if I have time for a sync with Priya.",
                timestampLabel = "9:39 AM"
            )
        )
        chatDao.insert(
            ChatMessageEntity(
                isFromUser = true,
                body = "Help me prepare for tomorrow's review.",
                timestampLabel = "10:05 AM"
            )
        )

        repo.removeLegacyDemoDataOnce()

        val remainingReminders = repo.reminders.first()
        assertEquals(1, remainingReminders.size)
        assertEquals("Doctor appointment", remainingReminders.first().title)

        val remainingNotifications = repo.notifications.first()
        assertEquals(1, remainingNotifications.size)
        assertEquals("Flight check-in", remainingNotifications.first().title)

        val remainingMessages = repo.messages.first()
        assertEquals(1, remainingMessages.size)
        assertEquals("Help me prepare for tomorrow's review.", remainingMessages.first().body)
    }

    @Test
    fun `edit user message updates in place without duplicates and truncates subsequent turns`() = runBlocking {
        val chatDao = InMemoryChatMessageDao()
        val repo = SaarthiRepository(chatDao, InMemoryReminderDao(), InMemoryNotificationDao())

        val userId = repo.insertUserMessage("First prompt")
        repo.insertAssistantMessage("First answer")
        val original = repo.getMessageById(userId)!!

        val updated = repo.updateUserMessageAndTruncateAfter(userId, "Edited prompt")
        assertTrue(updated)

        val afterEdit = repo.getAllMessagesSnapshot()
        assertEquals(1, afterEdit.size)
        assertEquals(userId, afterEdit[0].id)
        assertEquals("Edited prompt", afterEdit[0].body)
        assertEquals(original.timestampLabel, afterEdit[0].timestampLabel)
    }

    @Test
    fun `prepare regenerate returns preceding user prompt and removes only assistant reply`() = runBlocking {
        val chatDao = InMemoryChatMessageDao()
        val repo = SaarthiRepository(chatDao, InMemoryReminderDao(), InMemoryNotificationDao())

        val userId = repo.insertUserMessage("Explain Compose stability")
        val assistantId = repo.insertAssistantMessage("Initial explanation")

        val prompt = repo.prepareRegenerateAssistantMessage(assistantId)
        assertEquals("Explain Compose stability", prompt)

        val remaining = repo.getAllMessagesSnapshot()
        assertEquals(1, remaining.size)
        assertEquals(userId, remaining[0].id)
    }

    @Test
    fun `clear conversation produces genuinely empty chat history`() = runBlocking {
        val chatDao = InMemoryChatMessageDao()
        val repo = SaarthiRepository(chatDao, InMemoryReminderDao(), InMemoryNotificationDao())

        repo.insertUserMessage("Hello")
        repo.insertAssistantMessage("Hi there")
        assertEquals(2, repo.getAllMessagesSnapshot().size)

        repo.clearConversation()
        assertTrue(repo.getAllMessagesSnapshot().isEmpty())
    }

    private class InMemoryChatMessageDao : ChatMessageDao {
        private var nextId = 1L
        private val items = MutableStateFlow<List<ChatMessageEntity>>(emptyList())

        override fun getAllMessages(): Flow<List<ChatMessageEntity>> = items

        override suspend fun getAllMessagesSnapshot(): List<ChatMessageEntity> =
            items.value.sortedWith(compareBy<ChatMessageEntity> { it.createdAt }.thenBy { it.id })

        override suspend fun getById(id: Long): ChatMessageEntity? = items.value.firstOrNull { it.id == id }

        override suspend fun getCount(): Int = items.value.size

        override suspend fun insert(message: ChatMessageEntity): Long {
            val id = if (message.id == 0L) nextId++ else message.id
            val stored = message.copy(id = id)
            items.value = items.value.filterNot { it.id == id } + stored
            return id
        }

        override suspend fun insertAll(messages: List<ChatMessageEntity>) {
            messages.forEach { insert(it) }
        }

        override suspend fun updateBody(id: Long, body: String) {
            items.value = items.value.map { if (it.id == id) it.copy(body = body) else it }
        }

        override suspend fun updateEventStatus(id: Long, status: String) {
            items.value = items.value.map { if (it.id == id) it.copy(eventStatus = status) else it }
        }

        override suspend fun deleteById(id: Long) {
            items.value = items.value.filterNot { it.id == id }
        }

        override suspend fun deleteMessagesAfter(createdAt: Long, id: Long) {
            items.value = items.value.filterNot {
                it.createdAt > createdAt || (it.createdAt == createdAt && it.id > id)
            }
        }

        override suspend fun deleteDemoMessagesByBody(bodies: List<String>) {
            items.value = items.value.filterNot { it.body in bodies }
        }

        override suspend fun clearAll() {
            items.value = emptyList()
        }
    }

    private class InMemoryReminderDao : ReminderDao {
        private var nextId = 1L
        private val items = MutableStateFlow<List<ReminderEntity>>(emptyList())

        override fun getAllReminders(): Flow<List<ReminderEntity>> = items
        override suspend fun getAllRemindersSnapshot(): List<ReminderEntity> = items.value
        override suspend fun getCount(): Int = items.value.size

        override suspend fun insert(reminder: ReminderEntity): Long {
            val id = if (reminder.id == 0L) nextId++ else reminder.id
            items.value = items.value.filterNot { it.id == id } + reminder.copy(id = id)
            return id
        }

        override suspend fun insertAll(reminders: List<ReminderEntity>) {
            reminders.forEach { insert(it) }
        }

        override suspend fun setCompleted(id: Long, completed: Boolean) {
            items.value = items.value.map { if (it.id == id) it.copy(isCompleted = completed) else it }
        }

        override suspend fun deleteById(id: Long) {
            items.value = items.value.filterNot { it.id == id }
        }

        override suspend fun deleteDemoReminder(title: String, timeLabel: String) {
            items.value = items.value.filterNot { it.title == title && it.timeLabel == timeLabel }
        }

        override suspend fun clearAll() {
            items.value = emptyList()
        }
    }

    private class InMemoryNotificationDao : NotificationDao {
        private var nextId = 1L
        private val items = MutableStateFlow<List<NotificationItemEntity>>(emptyList())

        override fun getAllNotifications(): Flow<List<NotificationItemEntity>> = items
        override suspend fun getRecentSnapshot(limit: Int): List<NotificationItemEntity> =
            items.value.sortedByDescending { it.createdAt }.take(limit)

        override suspend fun searchNotifications(query: String): List<NotificationItemEntity> {
            val q = query.lowercase()
            return items.value.filter {
                it.title.lowercase().contains(q) ||
                    it.summary.lowercase().contains(q) ||
                    it.sender.lowercase().contains(q)
            }
        }

        override suspend fun countRecentByHash(hash: String, sinceMillis: Long): Int =
            items.value.count { it.contentHash == hash && it.createdAt >= sinceMillis }

        override suspend fun getCount(): Int = items.value.size

        override suspend fun insert(item: NotificationItemEntity): Long {
            val id = if (item.id == 0L) nextId++ else item.id
            items.value = items.value.filterNot { it.id == id } + item.copy(id = id)
            return id
        }

        override suspend fun insertAll(items: List<NotificationItemEntity>) {
            items.forEach { insert(it) }
        }

        override suspend fun setUnread(id: Long, unread: Boolean) {
            items.value = items.value.map { if (it.id == id) it.copy(isUnread = unread) else it }
        }

        override suspend fun markRead(id: Long) {
            items.value = items.value.map { if (it.id == id) it.copy(isUnread = false) else it }
        }

        override suspend fun markAllRead() {
            items.value = items.value.map { it.copy(isUnread = false) }
        }

        override suspend fun deleteOlderThan(cutoffMillis: Long) {
            items.value = items.value.filterNot { it.createdAt < cutoffMillis }
        }

        override suspend fun deleteById(id: Long) {
            items.value = items.value.filterNot { it.id == id }
        }

        override suspend fun clearAll() {
            items.value = emptyList()
        }

        override suspend fun deleteDemoNotification(sender: String, title: String, timeLabel: String) {
            items.value = items.value.filterNot {
                it.sender == sender && it.title == title && it.timeLabel == timeLabel
            }
        }
    }
}
