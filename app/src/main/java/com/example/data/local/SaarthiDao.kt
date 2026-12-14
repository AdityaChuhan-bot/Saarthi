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

    @Query("SELECT * FROM reminders ORDER BY isCompleted ASC, createdAt ASC, id ASC")
    suspend fun getAllRemindersSnapshot(): List<ReminderEntity>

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

    @Query("DELETE FROM reminders")
    suspend fun clearAll()
}

@Dao
interface NotificationDao {
    @Query("SELECT * FROM notifications ORDER BY isUnread DESC, isImportant DESC, createdAt DESC, id ASC")
    fun getAllNotifications(): Flow<List<NotificationItemEntity>>

    @Query("SELECT * FROM notifications ORDER BY createdAt DESC LIMIT :limit")
    suspend fun getRecentSnapshot(limit: Int = 50): List<NotificationItemEntity>

    @Query("SELECT * FROM notifications WHERE title LIKE '%' || :query || '%' OR summary LIKE '%' || :query || '%' OR sender LIKE '%' || :query || '%' ORDER BY createdAt DESC")
    suspend fun searchNotifications(query: String): List<NotificationItemEntity>

    @Query("SELECT COUNT(*) FROM notifications WHERE contentHash = :hash AND createdAt >= :sinceMillis")
    suspend fun countRecentByHash(hash: String, sinceMillis: Long): Int

    @Query("SELECT COUNT(*) FROM notifications")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: NotificationItemEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<NotificationItemEntity>)

    @Query("UPDATE notifications SET isUnread = :unread WHERE id = :id")
    suspend fun setUnread(id: Long, unread: Boolean)

    @Query("UPDATE notifications SET isUnread = 0 WHERE id = :id")
    suspend fun markRead(id: Long)

    @Query("UPDATE notifications SET isUnread = 0")
    suspend fun markAllRead()

    @Query("DELETE FROM notifications WHERE createdAt < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long)

    @Query("DELETE FROM notifications WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM notifications")
    suspend fun clearAll()

    @Query("DELETE FROM notifications WHERE sender = :sender AND title = :title AND timeLabel = :timeLabel")
    suspend fun deleteDemoNotification(sender: String, title: String, timeLabel: String)
}

@Dao
interface ActionHistoryDao {
    @Query("SELECT * FROM action_history ORDER BY createdAt DESC LIMIT :limit")
    fun observeHistory(limit: Int = 100): Flow<List<ActionHistoryEntity>>

    @Query("SELECT * FROM action_history ORDER BY createdAt DESC")
    suspend fun getAllSnapshot(): List<ActionHistoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: ActionHistoryEntity): Long

    @Query("DELETE FROM action_history")
    suspend fun clearAll()
}

@Dao
interface MemoryEntryDao {
    @Query("SELECT * FROM memory_entries ORDER BY updatedAt DESC, id DESC")
    fun observeAllMemories(): Flow<List<MemoryEntryEntity>>

    @Query("SELECT * FROM memory_entries ORDER BY updatedAt DESC, id DESC")
    suspend fun getAllSnapshot(): List<MemoryEntryEntity>

    @Query("SELECT * FROM memory_entries WHERE category = :category ORDER BY updatedAt DESC")
    suspend fun getByCategory(category: String): List<MemoryEntryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: MemoryEntryEntity): Long

    @Query("UPDATE memory_entries SET title = :title, content = :content, category = :category, allowCloudContext = :allowCloud, updatedAt = :updatedAt WHERE id = :id")
    suspend fun update(id: Long, title: String, content: String, category: String, allowCloud: Boolean, updatedAt: Long)

    @Query("DELETE FROM memory_entries WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM memory_entries WHERE updatedAt < :cutoffMillis")
    suspend fun deleteOlderThan(cutoffMillis: Long)

    @Query("DELETE FROM memory_entries")
    suspend fun clearAll()
}

@Dao
interface SavedLocationDao {
    @Query("SELECT * FROM saved_locations ORDER BY createdAt DESC")
    fun observeAll(): Flow<List<SavedLocationEntity>>

    @Query("SELECT * FROM saved_locations ORDER BY createdAt DESC")
    suspend fun getAllSnapshot(): List<SavedLocationEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(location: SavedLocationEntity): Long

    @Query("DELETE FROM saved_locations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM saved_locations")
    suspend fun clearAll()
}

@Dao
interface CallScreeningDao {
    @Query("SELECT * FROM call_rules ORDER BY createdAt DESC")
    fun observeRules(): Flow<List<CallRuleEntity>>

    @Query("SELECT * FROM call_rules")
    suspend fun getAllRulesSnapshot(): List<CallRuleEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRule(rule: CallRuleEntity): Long

    @Query("DELETE FROM call_rules WHERE id = :id")
    suspend fun deleteRule(id: Long)

    @Query("SELECT * FROM call_screening_logs ORDER BY createdAt DESC LIMIT 50")
    fun observeLogs(): Flow<List<CallScreeningLogEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: CallScreeningLogEntity): Long

    @Query("DELETE FROM call_screening_logs")
    suspend fun clearLogs()
}

@Dao
interface AutomationDao {
    @Query("SELECT * FROM automation_routines ORDER BY createdAt DESC")
    fun observeRoutines(): Flow<List<AutomationRoutineEntity>>

    @Query("SELECT * FROM automation_routines")
    suspend fun getRoutinesSnapshot(): List<AutomationRoutineEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRoutine(routine: AutomationRoutineEntity): Long

    @Query("UPDATE automation_routines SET enabled = :enabled WHERE id = :id")
    suspend fun setRoutineEnabled(id: Long, enabled: Boolean)

    @Query("DELETE FROM automation_routines WHERE id = :id")
    suspend fun deleteRoutine(id: Long)

    @Query("SELECT * FROM routine_executions ORDER BY executedAt DESC LIMIT 50")
    fun observeExecutions(): Flow<List<RoutineExecutionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertExecution(execution: RoutineExecutionEntity): Long

    @Query("DELETE FROM routine_executions")
    suspend fun clearExecutions()
}

@Dao
interface CalendarEventRefDao {
    @Query("SELECT * FROM calendar_event_refs WHERE idempotencyKey = :key LIMIT 1")
    suspend fun findByKey(key: String): CalendarEventRefEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(ref: CalendarEventRefEntity)

    @Query("DELETE FROM calendar_event_refs WHERE androidEventId = :eventId")
    suspend fun deleteByAndroidEventId(eventId: Long)
}

@Dao
interface NotificationAppFilterDao {
    @Query("SELECT * FROM notification_app_filters ORDER BY appLabel ASC")
    fun observeFilters(): Flow<List<NotificationAppFilterEntity>>

    @Query("SELECT * FROM notification_app_filters WHERE packageName = :pkg LIMIT 1")
    suspend fun getByPackage(pkg: String): NotificationAppFilterEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(filter: NotificationAppFilterEntity)

    @Query("DELETE FROM notification_app_filters WHERE packageName = :pkg")
    suspend fun deleteByPackage(pkg: String)
}
