package com.example.automation

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.R
import com.example.data.local.AutomationDao
import com.example.data.local.AutomationRoutineEntity
import com.example.data.local.RoutineExecutionEntity
import com.example.data.local.SaarthiDatabase
import kotlinx.coroutines.flow.Flow
import java.util.Calendar
import java.util.concurrent.TimeUnit

object SaarthiNotificationChannels {
    const val CHANNEL_REMINDERS = "saarthi_reminders"
    const val CHANNEL_BRIEFINGS = "saarthi_briefings"

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val remindersChannel = NotificationChannel(
            CHANNEL_REMINDERS,
            "Saarthi Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Scheduled local reminders and recurring task alerts"
        }
        val briefingsChannel = NotificationChannel(
            CHANNEL_BRIEFINGS,
            "Saarthi Briefings",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Morning briefings, evening summaries, and routine updates"
        }

        manager.createNotificationChannel(remindersChannel)
        manager.createNotificationChannel(briefingsChannel)
    }

    fun canPostNotifications(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }
}

/**
 * WorkManager worker for deferrable Android 16-compliant reminder alerts.
 */
class ReminderNotificationWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val reminderId = inputData.getLong(KEY_REMINDER_ID, 0L)
        val title = inputData.getString(KEY_TITLE)?.takeIf { it.isNotBlank() } ?: "Reminder"
        val timeLabel = inputData.getString(KEY_TIME_LABEL).orEmpty()

        SaarthiNotificationChannels.ensureChannels(applicationContext)
        if (SaarthiNotificationChannels.canPostNotifications(applicationContext)) {
            val notification = NotificationCompat.Builder(
                applicationContext,
                SaarthiNotificationChannels.CHANNEL_REMINDERS
            )
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Saarthi Reminder")
                .setContentText(if (timeLabel.isNotBlank()) "$title · $timeLabel" else title)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setAutoCancel(true)
                .build()

            runCatching {
                NotificationManagerCompat.from(applicationContext)
                    .notify((reminderId.toInt().takeIf { it != 0 } ?: title.hashCode()), notification)
            }
        }
        return Result.success()
    }

    companion object {
        const val KEY_REMINDER_ID = "reminder_id"
        const val KEY_TITLE = "reminder_title"
        const val KEY_TIME_LABEL = "reminder_time_label"
    }
}

/**
 * WorkManager worker for morning briefings & evening summaries respecting Android 16 background rules.
 */
class DailyBriefingWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val period = inputData.getString(KEY_PERIOD) ?: "Morning Briefing"
        val db = SaarthiDatabase.getInstance(applicationContext)
        val dueReminders = db.reminderDao().getAllRemindersSnapshot().count { !it.isCompleted }
        val unreadNotifs = db.notificationDao().getRecentSnapshot(40).count { it.isUnread }

        val summary = "$dueReminders due reminder(s) · $unreadNotifs unread notification(s)."

        db.automationDao().insertExecution(
            RoutineExecutionEntity(
                routineId = 0L,
                routineName = period,
                status = "COMPLETED",
                details = summary
            )
        )

        SaarthiNotificationChannels.ensureChannels(applicationContext)
        if (SaarthiNotificationChannels.canPostNotifications(applicationContext)) {
            val notification = NotificationCompat.Builder(
                applicationContext,
                SaarthiNotificationChannels.CHANNEL_BRIEFINGS
            )
                .setSmallIcon(R.mipmap.ic_launcher)
                .setContentTitle("Saarthi · $period")
                .setContentText(summary)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setAutoCancel(true)
                .build()

            runCatching {
                NotificationManagerCompat.from(applicationContext)
                    .notify(period.hashCode(), notification)
            }
        }
        return Result.success()
    }

    companion object {
        const val KEY_PERIOD = "briefing_period"
    }
}

/**
 * Schedules WorkManager reminders, recurring alerts, daily briefings, and manages user-defined routines.
 */
class AutomationScheduler(
    private val context: Context,
    private val automationDao: AutomationDao
) {
    val routines: Flow<List<AutomationRoutineEntity>> = automationDao.observeRoutines()
    val executions: Flow<List<RoutineExecutionEntity>> = automationDao.observeExecutions()

    fun scheduleReminder(
        reminderId: Long,
        title: String,
        timeLabel: String,
        delayMinutes: Long,
        recurrenceRule: String = "NONE"
    ) {
        val safeDelay = delayMinutes.coerceAtLeast(1L)
        val input = Data.Builder()
            .putLong(ReminderNotificationWorker.KEY_REMINDER_ID, reminderId)
            .putString(ReminderNotificationWorker.KEY_TITLE, title)
            .putString(ReminderNotificationWorker.KEY_TIME_LABEL, timeLabel)
            .build()

        val workManager = WorkManager.getInstance(context)
        val uniqueName = "saarthi_reminder_$reminderId"

        when (recurrenceRule.uppercase()) {
            "DAILY" -> {
                val request = PeriodicWorkRequestBuilder<ReminderNotificationWorker>(24, TimeUnit.HOURS)
                    .setInitialDelay(safeDelay, TimeUnit.MINUTES)
                    .setInputData(input)
                    .build()
                workManager.enqueueUniquePeriodicWork(
                    uniqueName,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            }
            "WEEKLY" -> {
                val request = PeriodicWorkRequestBuilder<ReminderNotificationWorker>(7, TimeUnit.DAYS)
                    .setInitialDelay(safeDelay, TimeUnit.MINUTES)
                    .setInputData(input)
                    .build()
                workManager.enqueueUniquePeriodicWork(
                    uniqueName,
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request
                )
            }
            else -> {
                val request = OneTimeWorkRequestBuilder<ReminderNotificationWorker>()
                    .setInitialDelay(safeDelay, TimeUnit.MINUTES)
                    .setInputData(input)
                    .build()
                workManager.enqueueUniqueWork(
                    uniqueName,
                    ExistingWorkPolicy.REPLACE,
                    request
                )
            }
        }
    }

    fun cancelReminderWork(reminderId: Long) {
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork("saarthi_reminder_$reminderId")
        }
    }

    fun configureDailyBriefings(enabled: Boolean, morningHour: Int, eveningHour: Int) {
        val workManager = WorkManager.getInstance(context)
        if (!enabled) {
            workManager.cancelUniqueWork(WORK_MORNING_BRIEFING)
            workManager.cancelUniqueWork(WORK_EVENING_BRIEFING)
            return
        }

        val morningDelayMin = computeMinutesUntilHour(morningHour)
        val eveningDelayMin = computeMinutesUntilHour(eveningHour)

        val morningReq = PeriodicWorkRequestBuilder<DailyBriefingWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(morningDelayMin, TimeUnit.MINUTES)
            .setInputData(Data.Builder().putString(DailyBriefingWorker.KEY_PERIOD, "Morning Briefing").build())
            .build()
        val eveningReq = PeriodicWorkRequestBuilder<DailyBriefingWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(eveningDelayMin, TimeUnit.MINUTES)
            .setInputData(Data.Builder().putString(DailyBriefingWorker.KEY_PERIOD, "Evening Summary").build())
            .build()

        workManager.enqueueUniquePeriodicWork(WORK_MORNING_BRIEFING, ExistingPeriodicWorkPolicy.UPDATE, morningReq)
        workManager.enqueueUniquePeriodicWork(WORK_EVENING_BRIEFING, ExistingPeriodicWorkPolicy.UPDATE, eveningReq)
    }

    suspend fun createRoutine(
        name: String,
        triggerType: String,
        triggerSchedule: String,
        conditionSummary: String,
        actionId: String,
        actionParamsJson: String,
        requiresApproval: Boolean
    ): Long {
        return automationDao.insertRoutine(
            AutomationRoutineEntity(
                name = name.trim(),
                triggerType = triggerType.uppercase(),
                triggerSchedule = triggerSchedule.trim(),
                conditionSummary = conditionSummary.trim().ifEmpty { "Always when enabled" },
                actionId = actionId.trim(),
                actionParamsJson = actionParamsJson,
                requiresApproval = requiresApproval,
                enabled = true
            )
        )
    }

    suspend fun setRoutineEnabled(id: Long, enabled: Boolean) = automationDao.setRoutineEnabled(id, enabled)

    suspend fun deleteRoutine(id: Long) = automationDao.deleteRoutine(id)

    suspend fun recordRoutineExecution(routineId: Long, routineName: String, status: String, details: String) {
        automationDao.insertExecution(
            RoutineExecutionEntity(
                routineId = routineId,
                routineName = routineName,
                status = status,
                details = details.take(400)
            )
        )
    }

    private fun computeMinutesUntilHour(targetHour: Int): Long {
        val now = Calendar.getInstance()
        val next = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, targetHour.coerceIn(0, 23))
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (before(now)) add(Calendar.DAY_OF_YEAR, 1)
        }
        return ((next.timeInMillis - now.timeInMillis) / 60_000L).coerceAtLeast(1L)
    }

    companion object {
        private const val WORK_MORNING_BRIEFING = "saarthi_daily_morning_briefing"
        private const val WORK_EVENING_BRIEFING = "saarthi_daily_evening_summary"
    }
}
