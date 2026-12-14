package com.example.data.local

import androidx.compose.runtime.Immutable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Immutable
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
    val isSampleResponse: Boolean = false,
    @ColumnInfo(defaultValue = "LOCAL")
    val inferenceSource: String = "LOCAL"
)

@Immutable
@Entity(tableName = "reminders")
data class ReminderEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val title: String,
    val timeLabel: String,
    val isCompleted: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "0")
    val triggerAtMillis: Long = 0L,
    @ColumnInfo(defaultValue = "NONE")
    val recurrenceRule: String = "NONE",
    @ColumnInfo(defaultValue = "")
    val locationLabel: String = ""
)

@Immutable
@Entity(tableName = "notifications")
data class NotificationItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val sender: String,
    val title: String,
    val summary: String,
    val timeLabel: String,
    val isUnread: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    @ColumnInfo(defaultValue = "")
    val packageName: String = "",
    @ColumnInfo(defaultValue = "GENERAL")
    val category: String = "GENERAL",
    @ColumnInfo(defaultValue = "0")
    val isImportant: Boolean = false,
    @ColumnInfo(defaultValue = "")
    val contentHash: String = ""
)

@Immutable
@Entity(tableName = "action_history")
data class ActionHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val requestId: String,
    val actionId: String,
    val title: String,
    val riskLevel: String,
    val parametersSummary: String,
    val status: String,
    val resultMessage: String,
    val approvedByUser: Boolean,
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(tableName = "memory_entries")
data class MemoryEntryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val category: String,
    val title: String,
    val content: String,
    val allowCloudContext: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(tableName = "saved_locations")
data class SavedLocationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val label: String,
    val address: String,
    val latitude: Double,
    val longitude: Double,
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(tableName = "call_rules")
data class CallRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val normalizedNumber: String,
    val displayLabel: String,
    val ruleType: String, // "ALLOW" or "BLOCK"
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(tableName = "call_screening_logs")
data class CallScreeningLogEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val phoneNumber: String,
    val decision: String, // "ALLOWED", "SILENCED", "BLOCKED"
    val reason: String,
    val verificationStatus: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(tableName = "automation_routines")
data class AutomationRoutineEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val name: String,
    val triggerType: String, // "MANUAL", "MORNING_BRIEFING", "EVENING_SUMMARY", "SCHEDULED", "LOCATION"
    val triggerSchedule: String,
    val conditionSummary: String,
    val actionId: String,
    val actionParamsJson: String,
    val requiresApproval: Boolean = true,
    val enabled: Boolean = true,
    val createdAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(tableName = "routine_executions")
data class RoutineExecutionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0L,
    val routineId: Long,
    val routineName: String,
    val status: String,
    val details: String,
    val executedAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(tableName = "calendar_event_refs")
data class CalendarEventRefEntity(
    @PrimaryKey val idempotencyKey: String,
    val androidEventId: Long,
    val title: String,
    val startMillis: Long,
    val endMillis: Long,
    val updatedAt: Long = System.currentTimeMillis()
)

@Immutable
@Entity(tableName = "notification_app_filters")
data class NotificationAppFilterEntity(
    @PrimaryKey val packageName: String,
    val appLabel: String,
    val captureEnabled: Boolean = true,
    val markImportant: Boolean = false
)
