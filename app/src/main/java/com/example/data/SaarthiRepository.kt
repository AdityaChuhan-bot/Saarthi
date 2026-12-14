package com.example.data

import com.example.data.local.ChatMessageDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.NotificationDao
import com.example.data.local.NotificationItemEntity
import com.example.data.local.ReminderDao
import com.example.data.local.ReminderEntity
import kotlinx.coroutines.flow.Flow
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class SaarthiRepository(
    private val chatMessageDao: ChatMessageDao,
    private val reminderDao: ReminderDao,
    private val notificationDao: NotificationDao
) {
    val messages: Flow<List<ChatMessageEntity>> = chatMessageDao.getAllMessages()
    val reminders: Flow<List<ReminderEntity>> = reminderDao.getAllReminders()
    val notifications: Flow<List<NotificationItemEntity>> = notificationDao.getAllNotifications()

    /**
     * Safely removes ONLY the exact legacy demonstration rows inserted by earlier template builds,
     * preserving all genuine user-created reminders, notifications, and chat messages.
     */
    suspend fun removeLegacyDemoDataOnce() {
        reminderDao.deleteDemoReminder(
            title = "Compose blur sync",
            timeLabel = "2:30 PM"
        )
        reminderDao.deleteDemoReminder(
            title = "Review Priya's benchmark notes",
            timeLabel = "2:15 PM"
        )

        notificationDao.deleteDemoNotification(
            sender = "Priya",
            title = "Compose blur benchmarks",
            timeLabel = "9:18 AM"
        )
        notificationDao.deleteDemoNotification(
            sender = "Calendar",
            title = "Standup rescheduled",
            timeLabel = "9:25 AM"
        )
        notificationDao.deleteDemoNotification(
            sender = "Build CI",
            title = "Main branch green",
            timeLabel = "9:31 AM"
        )

        chatMessageDao.deleteDemoMessagesByBody(LEGACY_DEMO_MESSAGE_BODIES)
    }

    suspend fun getAllMessagesSnapshot(): List<ChatMessageEntity> =
        chatMessageDao.getAllMessagesSnapshot()

    suspend fun getMessageById(id: Long): ChatMessageEntity? =
        chatMessageDao.getById(id)

    suspend fun insertUserMessage(prompt: String): Long {
        return chatMessageDao.insert(
            ChatMessageEntity(
                isFromUser = true,
                body = prompt,
                timestampLabel = currentTimeLabel(),
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun insertAssistantMessage(
        body: String,
        eventTitle: String? = null,
        eventSubtitle: String? = null,
        eventStatus: String? = null
    ): Long {
        return chatMessageDao.insert(
            ChatMessageEntity(
                isFromUser = false,
                body = body,
                timestampLabel = currentTimeLabel(),
                createdAt = System.currentTimeMillis(),
                eventTitle = eventTitle,
                eventSubtitle = eventSubtitle,
                eventStatus = eventStatus
            )
        )
    }

    /**
     * Updates an existing user message in place (preserving ordering & timestamp) and removes
     * subsequent messages so resending produces a clean, non-duplicated conversation turn.
     */
    suspend fun updateUserMessageAndTruncateAfter(messageId: Long, newBody: String): Boolean {
        val existing = chatMessageDao.getById(messageId) ?: return false
        chatMessageDao.updateBody(messageId, newBody)
        chatMessageDao.deleteMessagesAfter(existing.createdAt, existing.id)
        return true
    }

    /**
     * Removes an assistant message (and any messages after it) and returns the preceding
     * user prompt so the response can be regenerated cleanly without duplicating the prompt.
     */
    suspend fun prepareRegenerateAssistantMessage(assistantMessageId: Long): String? {
        val snapshot = chatMessageDao.getAllMessagesSnapshot()
        val targetIndex = snapshot.indexOfFirst { it.id == assistantMessageId && !it.isFromUser }
        if (targetIndex < 0) return null

        val precedingUser = snapshot
            .subList(0, targetIndex)
            .lastOrNull { it.isFromUser }
            ?: return null

        chatMessageDao.deleteMessagesAfter(precedingUser.createdAt, precedingUser.id)
        return precedingUser.body
    }

    suspend fun invitePriyaForEvent(messageId: Long) {
        chatMessageDao.updateEventStatus(messageId, "Invited")
    }

    /**
     * Clears the conversation completely, resulting in a genuinely empty chat history.
     */
    suspend fun clearConversation() {
        chatMessageDao.clearAll()
    }

    suspend fun addReminder(title: String, timeLabel: String) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return
        val cleanTime = timeLabel.trim().ifEmpty { "Today" }
        reminderDao.insert(
            ReminderEntity(
                title = cleanTitle,
                timeLabel = cleanTime,
                isCompleted = false,
                createdAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun toggleReminder(id: Long, completed: Boolean) {
        reminderDao.setCompleted(id, completed)
    }

    suspend fun deleteReminder(id: Long) {
        reminderDao.deleteById(id)
    }

    suspend fun markNotificationRead(id: Long) {
        notificationDao.markRead(id)
    }

    suspend fun markAllNotificationsRead() {
        notificationDao.markAllRead()
    }

    fun currentTimeLabel(): String {
        val formatter = SimpleDateFormat("h:mm a", Locale.getDefault())
        return formatter.format(Date())
    }

    companion object {
        private val LEGACY_DEMO_MESSAGE_BODIES = listOf(
            "Catch me up on my morning notifications and check if I have time for a sync with Priya.",
            "You have 3 priority updates: Priya sent the Compose blur benchmarks, your 10:00 AM standup moved to 10:30 AM, and Build CI passed on main.",
            "Set a reminder for 2:15 PM to review her notes beforehand."
        )
    }
}
