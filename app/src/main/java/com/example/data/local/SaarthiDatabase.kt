package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ChatMessageEntity::class,
        ReminderEntity::class,
        NotificationItemEntity::class,
        ActionHistoryEntity::class,
        MemoryEntryEntity::class,
        SavedLocationEntity::class,
        CallRuleEntity::class,
        CallScreeningLogEntity::class,
        AutomationRoutineEntity::class,
        RoutineExecutionEntity::class,
        CalendarEventRefEntity::class,
        NotificationAppFilterEntity::class
    ],
    version = 2,
    exportSchema = false
)
abstract class SaarthiDatabase : RoomDatabase() {
    abstract fun chatMessageDao(): ChatMessageDao
    abstract fun reminderDao(): ReminderDao
    abstract fun notificationDao(): NotificationDao
    abstract fun actionHistoryDao(): ActionHistoryDao
    abstract fun memoryEntryDao(): MemoryEntryDao
    abstract fun savedLocationDao(): SavedLocationDao
    abstract fun callScreeningDao(): CallScreeningDao
    abstract fun automationDao(): AutomationDao
    abstract fun calendarEventRefDao(): CalendarEventRefDao
    abstract fun notificationAppFilterDao(): NotificationAppFilterDao

    companion object {
        @Volatile
        private var instance: SaarthiDatabase? = null

        /**
         * Explicit non-destructive migration from schema v1 to v2.
         * Preserves all existing chat_messages, reminders, and notifications rows.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE chat_messages ADD COLUMN inferenceSource TEXT NOT NULL DEFAULT 'LOCAL'")
                db.execSQL("ALTER TABLE reminders ADD COLUMN triggerAtMillis INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE reminders ADD COLUMN recurrenceRule TEXT NOT NULL DEFAULT 'NONE'")
                db.execSQL("ALTER TABLE reminders ADD COLUMN locationLabel TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE notifications ADD COLUMN packageName TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE notifications ADD COLUMN category TEXT NOT NULL DEFAULT 'GENERAL'")
                db.execSQL("ALTER TABLE notifications ADD COLUMN isImportant INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE notifications ADD COLUMN contentHash TEXT NOT NULL DEFAULT ''")

                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `action_history` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `requestId` TEXT NOT NULL,
                        `actionId` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `riskLevel` TEXT NOT NULL,
                        `parametersSummary` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `resultMessage` TEXT NOT NULL,
                        `approvedByUser` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `memory_entries` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `category` TEXT NOT NULL,
                        `title` TEXT NOT NULL,
                        `content` TEXT NOT NULL,
                        `allowCloudContext` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `saved_locations` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `label` TEXT NOT NULL,
                        `address` TEXT NOT NULL,
                        `latitude` REAL NOT NULL,
                        `longitude` REAL NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `call_rules` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `normalizedNumber` TEXT NOT NULL,
                        `displayLabel` TEXT NOT NULL,
                        `ruleType` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `call_screening_logs` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `phoneNumber` TEXT NOT NULL,
                        `decision` TEXT NOT NULL,
                        `reason` TEXT NOT NULL,
                        `verificationStatus` TEXT NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `automation_routines` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `name` TEXT NOT NULL,
                        `triggerType` TEXT NOT NULL,
                        `triggerSchedule` TEXT NOT NULL,
                        `conditionSummary` TEXT NOT NULL,
                        `actionId` TEXT NOT NULL,
                        `actionParamsJson` TEXT NOT NULL,
                        `requiresApproval` INTEGER NOT NULL,
                        `enabled` INTEGER NOT NULL,
                        `createdAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `routine_executions` (
                        `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                        `routineId` INTEGER NOT NULL,
                        `routineName` TEXT NOT NULL,
                        `status` TEXT NOT NULL,
                        `details` TEXT NOT NULL,
                        `executedAt` INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `calendar_event_refs` (
                        `idempotencyKey` TEXT NOT NULL,
                        `androidEventId` INTEGER NOT NULL,
                        `title` TEXT NOT NULL,
                        `startMillis` INTEGER NOT NULL,
                        `endMillis` INTEGER NOT NULL,
                        `updatedAt` INTEGER NOT NULL,
                        PRIMARY KEY(`idempotencyKey`)
                    )
                    """.trimIndent()
                )
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS `notification_app_filters` (
                        `packageName` TEXT NOT NULL,
                        `appLabel` TEXT NOT NULL,
                        `captureEnabled` INTEGER NOT NULL,
                        `markImportant` INTEGER NOT NULL,
                        PRIMARY KEY(`packageName`)
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): SaarthiDatabase {
            return instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SaarthiDatabase::class.java,
                    "saarthi_local.db"
                )
                    .addMigrations(MIGRATION_1_2)
                    .build()
                    .also { instance = it }
            }
        }
    }
}
