package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "chat_messages")
data class ChatMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val isFromUser: Boolean,
    val body: String,
    val timestampLabel: String,
    val createdAt: Long = System.currentTimeMillis(),
    val eventTitle: String? = null,
    val eventSubtitle: String? = null,
    val eventStatus: String? = null,
    val hasActionPills: Boolean = false,
    val isSampleResponse: Boolean = false
)

@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val timeLabel: String,
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "notifications")
data class NotificationItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sender: String,
    val title: String,
    val summary: String,
    val timeLabel: String,
    val isUnread: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)
