package com.example.integrations.calendar

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import androidx.compose.runtime.Immutable
import com.example.actions.PermissionManager
import com.example.data.local.CalendarEventRefDao
import com.example.data.local.CalendarEventRefEntity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Calendar
import java.util.TimeZone

@Immutable
data class SaarthiCalendarEvent(
    val id: Long,
    val title: String,
    val description: String,
    val location: String,
    val startMillis: Long,
    val endMillis: Long,
    val allDay: Boolean = false
)

@Immutable
data class FreeTimeSlot(
    val startMillis: Long,
    val endMillis: Long
)

sealed interface CalendarQueryResult {
    data class Success(val events: List<SaarthiCalendarEvent>) : CalendarQueryResult
    data object PermissionRequired : CalendarQueryResult
    data class Error(val message: String) : CalendarQueryResult
}

sealed interface CalendarMutationResult {
    data class Created(val eventId: Long, val deduplicated: Boolean = false) : CalendarMutationResult
    data class Updated(val eventId: Long) : CalendarMutationResult
    data class Deleted(val eventId: Long) : CalendarMutationResult
    data object LaunchedIntentFallback : CalendarMutationResult
    data object PermissionRequired : CalendarMutationResult
    data class Error(val message: String) : CalendarMutationResult
}

/**
 * Real Android Calendar Provider integration with idempotent event creation,
 * conflict detection, open time-slot suggestions, and Calendar Intent fallback.
 */
class CalendarIntegration(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val eventRefDao: CalendarEventRefDao
) {
    suspend fun readTodayEvents(): CalendarQueryResult {
        val cal = Calendar.getInstance()
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val start = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, 1)
        val end = cal.timeInMillis - 1L
        return queryRange(start, end)
    }

    suspend fun readUpcomingEvents(days: Int = 7): CalendarQueryResult {
        val safeDays = days.coerceIn(1, 30)
        val start = System.currentTimeMillis()
        val end = start + safeDays * 24L * 60L * 60L * 1000L
        return queryRange(start, end)
    }

    suspend fun searchEvents(query: String, daysAhead: Int = 30): CalendarQueryResult {
        val result = readUpcomingEvents(daysAhead)
        if (result !is CalendarQueryResult.Success) return result
        val needle = query.trim().lowercase()
        val filtered = result.events.filter { event ->
            event.title.lowercase().contains(needle) ||
                event.description.lowercase().contains(needle) ||
                event.location.lowercase().contains(needle)
        }
        return CalendarQueryResult.Success(filtered)
    }

    suspend fun queryRange(startMillis: Long, endMillis: Long): CalendarQueryResult =
        withContext(Dispatchers.IO) {
            if (!permissionManager.hasCalendarReadPermission()) {
                return@withContext CalendarQueryResult.PermissionRequired
            }
            try {
                val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
                ContentUris.appendId(uriBuilder, startMillis)
                ContentUris.appendId(uriBuilder, endMillis)

                val projection = arrayOf(
                    CalendarContract.Instances.EVENT_ID,
                    CalendarContract.Instances.TITLE,
                    CalendarContract.Instances.DESCRIPTION,
                    CalendarContract.Instances.EVENT_LOCATION,
                    CalendarContract.Instances.BEGIN,
                    CalendarContract.Instances.END,
                    CalendarContract.Instances.ALL_DAY
                )

                val results = mutableListOf<SaarthiCalendarEvent>()
                context.contentResolver.query(
                    uriBuilder.build(),
                    projection,
                    null,
                    null,
                    "${CalendarContract.Instances.BEGIN} ASC"
                )?.use { cursor ->
                    val idIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_ID)
                    val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                    val descIdx = cursor.getColumnIndex(CalendarContract.Instances.DESCRIPTION)
                    val locIdx = cursor.getColumnIndex(CalendarContract.Instances.EVENT_LOCATION)
                    val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)
                    val endIdx = cursor.getColumnIndex(CalendarContract.Instances.END)
                    val allDayIdx = cursor.getColumnIndex(CalendarContract.Instances.ALL_DAY)

                    while (cursor.moveToNext()) {
                        val id = if (idIdx >= 0) cursor.getLong(idIdx) else continue
                        val title = if (titleIdx >= 0) cursor.getString(titleIdx)?.trim().orEmpty() else ""
                        if (title.isEmpty()) continue
                        results += SaarthiCalendarEvent(
                            id = id,
                            title = title,
                            description = if (descIdx >= 0) cursor.getString(descIdx).orEmpty() else "",
                            location = if (locIdx >= 0) cursor.getString(locIdx).orEmpty() else "",
                            startMillis = if (beginIdx >= 0) cursor.getLong(beginIdx) else startMillis,
                            endMillis = if (endIdx >= 0) cursor.getLong(endIdx) else startMillis + 3_600_000L,
                            allDay = allDayIdx >= 0 && cursor.getInt(allDayIdx) == 1
                        )
                    }
                }
                CalendarQueryResult.Success(results)
            } catch (_: SecurityException) {
                CalendarQueryResult.PermissionRequired
            } catch (e: Throwable) {
                CalendarQueryResult.Error(e.localizedMessage ?: "Failed to query Android Calendar.")
            }
        }

    /**
     * Creates a calendar event using CalendarContract when write permission is granted,
     * with idempotency protection so retrying does not create duplicates.
     * Falls back to Android's Calendar INSERT Intent when write permission isn't granted.
     */
    suspend fun createEvent(
        title: String,
        startMillis: Long,
        endMillis: Long,
        description: String = "",
        location: String = "",
        reminderMinutesBefore: Int? = 15,
        allowIntentFallback: Boolean = true
    ): CalendarMutationResult = withContext(Dispatchers.IO) {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) return@withContext CalendarMutationResult.Error("Event title is required.")
        if (endMillis <= startMillis) return@withContext CalendarMutationResult.Error("End time must be after start time.")

        if (!permissionManager.hasCalendarWritePermission()) {
            if (allowIntentFallback && launchCreateEventIntent(cleanTitle, startMillis, endMillis, description, location)) {
                return@withContext CalendarMutationResult.LaunchedIntentFallback
            }
            return@withContext CalendarMutationResult.PermissionRequired
        }

        // Idempotency check prevents duplicate events on retry
        val idempotencyKey = "${cleanTitle.lowercase()}|$startMillis|$endMillis"
        val existingRef = eventRefDao.findByKey(idempotencyKey)
        if (existingRef != null && eventExistsInProvider(existingRef.androidEventId)) {
            return@withContext CalendarMutationResult.Created(existingRef.androidEventId, deduplicated = true)
        }

        try {
            val calendarId = findPrimaryWritableCalendarId()
                ?: return@withContext CalendarMutationResult.Error("No writable Android calendar account found on this device.")

            val values = ContentValues().apply {
                put(CalendarContract.Events.CALENDAR_ID, calendarId)
                put(CalendarContract.Events.TITLE, cleanTitle)
                put(CalendarContract.Events.DESCRIPTION, description.trim())
                put(CalendarContract.Events.EVENT_LOCATION, location.trim())
                put(CalendarContract.Events.DTSTART, startMillis)
                put(CalendarContract.Events.DTEND, endMillis)
                put(CalendarContract.Events.EVENT_TIMEZONE, TimeZone.getDefault().id)
            }

            val insertedUri = context.contentResolver.insert(CalendarContract.Events.CONTENT_URI, values)
                ?: return@withContext CalendarMutationResult.Error("Android Calendar Provider rejected event creation.")

            val eventId = insertedUri.lastPathSegment?.toLongOrNull()
                ?: return@withContext CalendarMutationResult.Error("Could not parse created event ID.")

            if (reminderMinutesBefore != null && reminderMinutesBefore >= 0) {
                val reminderValues = ContentValues().apply {
                    put(CalendarContract.Reminders.EVENT_ID, eventId)
                    put(CalendarContract.Reminders.MINUTES, reminderMinutesBefore)
                    put(CalendarContract.Reminders.METHOD, CalendarContract.Reminders.METHOD_ALERT)
                }
                runCatching {
                    context.contentResolver.insert(CalendarContract.Reminders.CONTENT_URI, reminderValues)
                }
            }

            eventRefDao.upsert(
                CalendarEventRefEntity(
                    idempotencyKey = idempotencyKey,
                    androidEventId = eventId,
                    title = cleanTitle,
                    startMillis = startMillis,
                    endMillis = endMillis
                )
            )
            CalendarMutationResult.Created(eventId = eventId, deduplicated = false)
        } catch (_: SecurityException) {
            CalendarMutationResult.PermissionRequired
        } catch (e: Throwable) {
            CalendarMutationResult.Error(e.localizedMessage ?: "Failed to create calendar event.")
        }
    }

    suspend fun updateEvent(
        eventId: Long,
        title: String,
        startMillis: Long? = null,
        endMillis: Long? = null
    ): CalendarMutationResult = withContext(Dispatchers.IO) {
        if (!permissionManager.hasCalendarWritePermission()) {
            return@withContext CalendarMutationResult.PermissionRequired
        }
        if (!eventExistsInProvider(eventId)) {
            eventRefDao.deleteByAndroidEventId(eventId)
            return@withContext CalendarMutationResult.Error("Event #$eventId no longer exists in Android Calendar.")
        }
        try {
            val values = ContentValues().apply {
                put(CalendarContract.Events.TITLE, title.trim())
                if (startMillis != null) put(CalendarContract.Events.DTSTART, startMillis)
                if (endMillis != null) put(CalendarContract.Events.DTEND, endMillis)
            }
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            val rows = context.contentResolver.update(uri, values, null, null)
            if (rows > 0) CalendarMutationResult.Updated(eventId)
            else CalendarMutationResult.Error("Event #$eventId could not be updated.")
        } catch (_: SecurityException) {
            CalendarMutationResult.PermissionRequired
        } catch (e: Throwable) {
            CalendarMutationResult.Error(e.localizedMessage ?: "Failed to update calendar event.")
        }
    }

    suspend fun deleteEvent(eventId: Long): CalendarMutationResult = withContext(Dispatchers.IO) {
        if (!permissionManager.hasCalendarWritePermission()) {
            return@withContext CalendarMutationResult.PermissionRequired
        }
        try {
            val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
            val deleted = context.contentResolver.delete(uri, null, null)
            eventRefDao.deleteByAndroidEventId(eventId)
            if (deleted > 0) CalendarMutationResult.Deleted(eventId)
            else CalendarMutationResult.Error("Event #$eventId was not found or already deleted.")
        } catch (_: SecurityException) {
            CalendarMutationResult.PermissionRequired
        } catch (e: Throwable) {
            CalendarMutationResult.Error(e.localizedMessage ?: "Failed to delete calendar event.")
        }
    }

    fun launchCreateEventIntent(
        title: String,
        startMillis: Long,
        endMillis: Long,
        description: String = "",
        location: String = ""
    ): Boolean {
        val intent = Intent(Intent.ACTION_INSERT).apply {
            data = CalendarContract.Events.CONTENT_URI
            putExtra(CalendarContract.Events.TITLE, title)
            putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, startMillis)
            putExtra(CalendarContract.EXTRA_EVENT_END_TIME, endMillis)
            if (description.isNotBlank()) putExtra(CalendarContract.Events.DESCRIPTION, description)
            if (location.isNotBlank()) putExtra(CalendarContract.Events.EVENT_LOCATION, location)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) return false
        return runCatching {
            context.startActivity(intent)
            true
        }.getOrDefault(false)
    }

    private fun eventExistsInProvider(eventId: Long): Boolean {
        val uri = ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI, eventId)
        return try {
            context.contentResolver.query(
                uri,
                arrayOf(CalendarContract.Events._ID, CalendarContract.Events.DELETED),
                null,
                null,
                null
            )?.use { cursor ->
                if (!cursor.moveToFirst()) return false
                val delIdx = cursor.getColumnIndex(CalendarContract.Events.DELETED)
                delIdx < 0 || cursor.getInt(delIdx) == 0
            } ?: false
        } catch (_: Throwable) {
            false
        }
    }

    private fun findPrimaryWritableCalendarId(): Long? {
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.IS_PRIMARY,
            CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL
        )
        var fallbackId: Long? = null
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI,
            projection,
            "${CalendarContract.Calendars.CALENDAR_ACCESS_LEVEL} >= ?",
            arrayOf(CalendarContract.Calendars.CAL_ACCESS_CONTRIBUTOR.toString()),
            null
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(CalendarContract.Calendars._ID)
            val primaryIdx = cursor.getColumnIndex(CalendarContract.Calendars.IS_PRIMARY)
            while (cursor.moveToNext()) {
                if (idIdx < 0) continue
                val id = cursor.getLong(idIdx)
                if (fallbackId == null) fallbackId = id
                if (primaryIdx >= 0 && cursor.getInt(primaryIdx) == 1) {
                    return id
                }
            }
        }
        return fallbackId
    }

    companion object {
        /**
         * Pure deterministic scheduling conflict detection for testing and live schedule analysis.
         */
        fun detectConflicts(events: List<SaarthiCalendarEvent>): List<Pair<SaarthiCalendarEvent, SaarthiCalendarEvent>> {
            val timed = events.filterNot { it.allDay }.sortedBy { it.startMillis }
            val conflicts = mutableListOf<Pair<SaarthiCalendarEvent, SaarthiCalendarEvent>>()
            for (i in timed.indices) {
                for (j in i + 1 until timed.size) {
                    val a = timed[i]
                    val b = timed[j]
                    if (b.startMillis < a.endMillis) {
                        conflicts += a to b
                    } else {
                        break
                    }
                }
            }
            return conflicts
        }

        /**
         * Suggests open free slots of at least [minDurationMinutes] within [windowStartMillis..windowEndMillis].
         */
        fun findFreeSlots(
            events: List<SaarthiCalendarEvent>,
            windowStartMillis: Long,
            windowEndMillis: Long,
            minDurationMinutes: Long = 30L
        ): List<FreeTimeSlot> {
            val minDurationMs = minDurationMinutes.coerceAtLeast(10L) * 60_000L
            if (windowEndMillis <= windowStartMillis) return emptyList()

            val busy = events
                .filterNot { it.allDay }
                .map { it.startMillis.coerceAtLeast(windowStartMillis) to it.endMillis.coerceAtMost(windowEndMillis) }
                .filter { it.second > it.first }
                .sortedBy { it.first }

            val merged = mutableListOf<Pair<Long, Long>>()
            for (interval in busy) {
                val last = merged.lastOrNull()
                if (last == null || interval.first > last.second) {
                    merged += interval
                } else {
                    merged[merged.lastIndex] = last.first to maxOf(last.second, interval.second)
                }
            }

            val slots = mutableListOf<FreeTimeSlot>()
            var cursor = windowStartMillis
            for ((start, end) in merged) {
                if (start - cursor >= minDurationMs) {
                    slots += FreeTimeSlot(cursor, start)
                }
                cursor = maxOf(cursor, end)
            }
            if (windowEndMillis - cursor >= minDurationMs) {
                slots += FreeTimeSlot(cursor, windowEndMillis)
            }
            return slots
        }
    }
}
