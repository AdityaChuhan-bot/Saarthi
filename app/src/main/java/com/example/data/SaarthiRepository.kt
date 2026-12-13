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

    suspend fun ensureSeeded() {
        val baseTime = System.currentTimeMillis() - 600_000L

        if (reminderDao.getCount() == 0) {
            reminderDao.insertAll(
                listOf(
                    ReminderEntity(
                        title = "Compose blur sync",
                        timeLabel = "2:30 PM",
                        isCompleted = false,
                        createdAt = baseTime + 1_000L
                    ),
                    ReminderEntity(
                        title = "Review Priya's benchmark notes",
                        timeLabel = "2:15 PM",
                        isCompleted = false,
                        createdAt = baseTime + 2_000L
                    )
                )
            )
        }

        if (notificationDao.getCount() == 0) {
            notificationDao.insertAll(
                listOf(
                    NotificationItemEntity(
                        sender = "Priya",
                        title = "Compose blur benchmarks",
                        summary = "Shared updated RenderEffect frame timing results for dark glass surfaces.",
                        timeLabel = "9:18 AM",
                        isUnread = true,
                        createdAt = baseTime + 3_000L
                    ),
                    NotificationItemEntity(
                        sender = "Calendar",
                        title = "Standup rescheduled",
                        summary = "Your 10:00 AM daily standup moved to 10:30 AM.",
                        timeLabel = "9:25 AM",
                        isUnread = true,
                        createdAt = baseTime + 2_000L
                    ),
                    NotificationItemEntity(
                        sender = "Build CI",
                        title = "Main branch green",
                        summary = "All Compose UI and Robolectric checks passed on main.",
                        timeLabel = "9:31 AM",
                        isUnread = true,
                        createdAt = baseTime + 1_000L
                    )
                )
            )
        }

        if (chatMessageDao.getCount() == 0) {
            seedDefaultConversation(baseTime)
        }
    }

    private suspend fun seedDefaultConversation(baseTime: Long) {
        chatMessageDao.insertAll(
            listOf(
                ChatMessageEntity(
                    isFromUser = true,
                    body = "Catch me up on my morning notifications and check if I have time for a sync with Priya.",
                    timestampLabel = "9:39 AM",
                    createdAt = baseTime + 10_000L
                ),
                ChatMessageEntity(
                    isFromUser = false,
                    body = "You have 3 priority updates: Priya sent the Compose blur benchmarks, your 10:00 AM standup moved to 10:30 AM, and Build CI passed on main.",
                    timestampLabel = "9:40 AM",
                    createdAt = baseTime + 20_000L,
                    eventTitle = "Compose blur sync",
                    eventSubtitle = "Today · 2:30 PM – 3:00 PM",
                    eventStatus = "Open",
                    hasActionPills = true
                ),
                ChatMessageEntity(
                    isFromUser = true,
                    body = "Set a reminder for 2:15 PM to review her notes beforehand.",
                    timestampLabel = "9:41 AM",
                    createdAt = baseTime + 30_000L
                )
            )
        )
    }

    suspend fun insertUserMessage(prompt: String) {
        chatMessageDao.insert(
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
    ) {
        chatMessageDao.insert(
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

    suspend fun invitePriyaForEvent(messageId: Long) {
        chatMessageDao.updateEventStatus(messageId, "Invited")
    }

    suspend fun resetConversation() {
        chatMessageDao.clearAll()
        seedDefaultConversation(System.currentTimeMillis() - 600_000L)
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
}
