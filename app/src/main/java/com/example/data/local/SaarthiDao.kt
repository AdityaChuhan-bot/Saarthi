package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface ChatMessageDao {
    @Query("SELECT * FROM chat_messages ORDER BY createdAt ASC, id ASC")
    fun getAllMessages(): Flow<List<ChatMessageEntity>>

    @Query("SELECT * FROM chat_messages ORDER BY createdAt ASC, id ASC")
    suspend fun getAllMessagesSnapshot(): List<ChatMessageEntity>

    @Query("SELECT * FROM chat_messages WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): ChatMessageEntity?

    @Query("SELECT COUNT(*) FROM chat_messages")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: ChatMessageEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(messages: List<ChatMessageEntity>)

    @Query("UPDATE chat_messages SET body = :body WHERE id = :id")
    suspend fun updateBody(id: Long, body: String)

    @Query("UPDATE chat_messages SET eventStatus = :status WHERE id = :id")
    suspend fun updateEventStatus(id: Long, status: String)

    @Query("DELETE FROM chat_messages WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM chat_messages WHERE createdAt > :createdAt OR (createdAt = :createdAt AND id > :id)")
    suspend fun deleteMessagesAfter(createdAt: Long, id: Long)

    @Query("DELETE FROM chat_messages WHERE body IN (:bodies)")
    suspend fun deleteDemoMessagesByBody(bodies: List<String>)

    @Query("DELETE FROM chat_messages")
    suspend fun clearAll()
}

@Dao
interface ReminderDao {
    @Query("SELECT * FROM reminders ORDER BY isCompleted ASC, createdAt ASC, id ASC")
    fun getAllReminders(): Flow<List<ReminderEntity>>

    @Query("SELECT COUNT(*) FROM reminders")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(reminder: ReminderEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(reminders: List<ReminderEntity>)

    @Query("UPDATE reminders SET isCompleted = :completed WHERE id = :id")
    suspend fun setCompleted(id: Long, completed: Boolean)

    @Query("DELETE FROM reminders WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM reminders WHERE title = :title AND timeLabel = :timeLabel")
    suspend fun deleteDemoReminder(title: String, timeLabel: String)
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY isUnread DESC, createdAt DESC, id ASC")
    fun getAllNotifications(): Flow<List<NotificationItemEntity>>

    @Query("SELECT COUNT(*) FROM notifications")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: NotificationItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<NotificationItemEntity>)

    @Query("UPDATE notifications SET isUnread = 0 WHERE id = :id")
    suspend fun markRead(id: Long)

    @Query("UPDATE notifications SET isUnread = 0")
    suspend fun markAllRead()

    @Query("DELETE FROM notifications WHERE sender = :sender AND title = :title AND timeLabel = :timeLabel")
    suspend fun deleteDemoNotification(sender: String, title: String, timeLabel: String)
}
