package com.example.data.ai.hybrid

import com.example.actions.ActionId
import com.example.actions.ActionPlan
import com.example.actions.ActionRequest
import org.json.JSONObject
import java.util.Calendar

/**
 * Deterministic assistant intent & structured action-plan extractor.
 * Translates natural user requests (and optional JSON action proposals from the model)
 * into validated ActionPlan objects routed through ActionRegistry + ActionValidator + ApprovalManager.
 */
object ActionIntentPlanner {

    fun planFromUserPrompt(rawPrompt: String): ActionPlan? {
        val prompt = rawPrompt.trim()
        if (prompt.isEmpty()) return null
        val lower = prompt.lowercase()

        // 1. Notifications summary / search
        if ((lower.contains("notification") || lower.contains("alerts")) &&
            (lower.contains("summar") || lower.contains("catch me up") || lower.contains("unread") || lower.contains("show"))
        ) {
            return singlePlan(
                summary = "Summarize your local notifications",
                actionId = ActionId.SUMMARIZE_NOTIFICATIONS,
                params = mapOf("unread_only" to lower.contains("unread").toString()),
                rationale = "Reads locally captured notifications from Saarthi's Room database."
            )
        }

        // 2. Daily briefing
        if (lower.contains("daily briefing") || lower.contains("morning briefing") || lower.contains("evening summary")) {
            return singlePlan(
                summary = "Generate your daily briefing",
                actionId = ActionId.DAILY_BRIEFING,
                params = emptyMap(),
                rationale = "Combines local reminders, unread notifications, and permitted calendar events."
            )
        }

        // 3. Calendar read / free slots / create
        if ((lower.contains("calendar") || lower.contains("schedule") || lower.contains("meetings") || lower.contains("events")) &&
            (lower.contains("today") || lower.contains("my day") || lower.contains("what's on") || lower.contains("whats on"))
        ) {
            return singlePlan(
                summary = "Check today's Android Calendar events",
                actionId = ActionId.READ_TODAY_CALENDAR,
                params = emptyMap(),
                rationale = "Reads today's events from the Android Calendar Provider."
            )
        }
        if (lower.contains("free slot") || lower.contains("available time") || lower.contains("am i free") || lower.contains("scheduling conflict")) {
            return singlePlan(
                summary = "Find open time slots and conflicts today",
                actionId = ActionId.FIND_FREE_SLOTS,
                params = mapOf("duration_minutes" to "30"),
                rationale = "Checks today's calendar for overlaps and free slots."
            )
        }
        if ((lower.startsWith("schedule ") || lower.startsWith("create event ") || lower.startsWith("add event ")) &&
            prompt.length > 12
        ) {
            val title = prompt.substringAfter(' ').removePrefix("event ").trim().ifEmpty { "Meeting" }
            val cal = Calendar.getInstance().apply {
                add(Calendar.HOUR_OF_DAY, 1)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
            }
            val startMs = cal.timeInMillis
            val endMs = startMs + 3_600_000L
            return singlePlan(
                summary = "Create calendar event '$title'",
                actionId = ActionId.CREATE_CALENDAR_EVENT,
                params = mapOf(
                    "title" to title.take(120),
                    "start_millis" to startMs.toString(),
                    "end_millis" to endMs.toString()
                ),
                rationale = "Creates a 1-hour calendar event via Android Calendar Provider or Calendar app handoff."
            )
        }

        // 4. Local reminder creation
        val remindRegex = Regex("^(?:please\\s+)?remind me(?: to)?\\s+(.+)$", RegexOption.IGNORE_CASE)
        remindRegex.find(prompt)?.let { match ->
            val rest = match.groupValues[1].trim()
            val minutesMatch = Regex("in\\s+(\\d{1,4})\\s*(?:min|mins|minute|minutes)", RegexOption.IGNORE_CASE).find(rest)
            val delayMinutes = minutesMatch?.groupValues?.get(1)?.toLongOrNull()
            val cleanTitle = rest.replace(Regex("\\s+in\\s+\\d{1,4}\\s*(?:min|mins|minute|minutes)", RegexOption.IGNORE_CASE), "").trim()
            val params = mutableMapOf("title" to cleanTitle.ifEmpty { rest }.take(150))
            if (delayMinutes != null && delayMinutes > 0) {
                params["delay_minutes"] = delayMinutes.toString()
                params["time_label"] = "In $delayMinutes min"
            } else {
                params["time_label"] = "Today"
            }
            return singlePlan(
                summary = "Create reminder '${params["title"]}'",
                actionId = ActionId.CREATE_REMINDER,
                params = params,
                rationale = "Saves a local reminder and schedules a WorkManager alert if timed."
            )
        }

        // 5. Remember / Personal memory
        val rememberRegex = Regex("^(?:please\\s+)?remember(?: that)?\\s+(.+)$", RegexOption.IGNORE_CASE)
        rememberRegex.find(prompt)?.let { match ->
            val fact = match.groupValues[1].trim()
            return singlePlan(
                summary = "Save personal memory",
                actionId = ActionId.SAVE_MEMORY,
                params = mapOf(
                    "category" to "USER_FACT",
                    "title" to fact.take(60),
                    "content" to fact.take(500)
                ),
                rationale = "Stores this fact locally in Room (sensitive credentials are automatically blocked)."
            )
        }

        // 6. SMS draft / handoff
        val smsRegex = Regex("^(?:text|sms|message)\\s+([^:]+?)\\s*(?:saying|that|:)\\s*(.+)$", RegexOption.IGNORE_CASE)
        smsRegex.find(prompt)?.let { match ->
            val recipient = match.groupValues[1].trim()
            val body = match.groupValues[2].trim()
            return singlePlan(
                summary = "Prepare SMS to $recipient",
                actionId = ActionId.PREPARE_SMS_DRAFT,
                params = mapOf("recipient" to recipient, "body" to body),
                rationale = "Resolves recipient locally and opens your native SMS app for review."
            )
        }

        // 7. Call handoff (HIGH RISK — always requires explicit confirmation)
        val callRegex = Regex("^call\\s+([+0-9\\s\\-().]{5,24})$", RegexOption.IGNORE_CASE)
        callRegex.find(prompt)?.let { match ->
            val number = match.groupValues[1].trim()
            return singlePlan(
                summary = "Open dialer for $number",
                actionId = ActionId.PLACE_CALL_HANDOFF,
                params = mapOf("phone_number" to number),
                rationale = "High-risk communication action: opens phone dialer only after your confirmation."
            )
        }
        val callContactRegex = Regex("^call\\s+([A-Za-z][A-Za-z\\s.'-]{1,40})$", RegexOption.IGNORE_CASE)
        callContactRegex.find(prompt)?.let { match ->
            val name = match.groupValues[1].trim()
            return singlePlan(
                summary = "Look up contact '$name' to prepare call",
                actionId = ActionId.SEARCH_CONTACTS,
                params = mapOf("query" to name),
                rationale = "Searches local contacts first so you can confirm the exact number."
            )
        }

        // 8. Contacts search
        val contactRegex = Regex("^(?:find contact|search contacts?|look up contact)\\s+(.+)$", RegexOption.IGNORE_CASE)
        contactRegex.find(prompt)?.let { match ->
            return singlePlan(
                summary = "Search local contacts for '${match.groupValues[1].trim()}'",
                actionId = ActionId.SEARCH_CONTACTS,
                params = mapOf("query" to match.groupValues[1].trim()),
                rationale = "Queries local Android contacts with READ_CONTACTS permission."
            )
        }

        // 9. Location & Navigation
        if (lower.contains("share my location") || lower.contains("send my location")) {
            return singlePlan(
                summary = "Share current location",
                actionId = ActionId.SHARE_LOCATION,
                params = emptyMap(),
                rationale = "High-risk action: requires explicit confirmation before sharing GPS coordinates."
            )
        }
        if (lower.contains("where am i") || lower.contains("current location") || lower.contains("my location")) {
            return singlePlan(
                summary = "Read current foreground location",
                actionId = ActionId.GET_CURRENT_LOCATION,
                params = emptyMap(),
                rationale = "Checks foreground Android location once on request."
            )
        }
        val navRegex = Regex("^(?:navigate to|directions to|route to)\\s+(.+)$", RegexOption.IGNORE_CASE)
        navRegex.find(prompt)?.let { match ->
            return singlePlan(
                summary = "Open Maps navigation to ${match.groupValues[1].trim()}",
                actionId = ActionId.OPEN_NAVIGATION,
                params = mapOf("destination" to match.groupValues[1].trim()),
                rationale = "Hands off destination to your installed Maps app."
            )
        }

        // 10. System intents: Alarm, Timer, Settings panels, Open App
        val timerRegex = Regex("^(?:set|start)\\s+(?:a\\s+)?timer\\s+(?:for\\s+)?(\\d{1,3})\\s*(sec|secs|second|seconds|min|mins|minute|minutes|hr|hour|hours)", RegexOption.IGNORE_CASE)
        timerRegex.find(prompt)?.let { match ->
            val amount = match.groupValues[1].toLongOrNull() ?: 1L
            val unit = match.groupValues[2].lowercase()
            val seconds = when {
                unit.startsWith("hr") || unit.startsWith("hour") -> amount * 3600L
                unit.startsWith("min") -> amount * 60L
                else -> amount
            }
            return singlePlan(
                summary = "Start timer for $amount $unit",
                actionId = ActionId.SET_TIMER,
                params = mapOf("seconds" to seconds.toString(), "label" to "Saarthi timer"),
                rationale = "Opens Android Clock with a countdown timer."
            )
        }

        val alarmRegex = Regex("^(?:set|create)\\s+(?:an?\\s+)?alarm\\s+(?:for|at)\\s+(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?", RegexOption.IGNORE_CASE)
        alarmRegex.find(prompt)?.let { match ->
            var hour = match.groupValues[1].toIntOrNull() ?: 7
            val minute = match.groupValues[2].toIntOrNull() ?: 0
            val ampm = match.groupValues[3].lowercase()
            if (ampm == "pm" && hour in 1..11) hour += 12
            if (ampm == "am" && hour == 12) hour = 0
            return singlePlan(
                summary = "Set alarm for ${String.format("%02d:%02d", hour, minute)}",
                actionId = ActionId.SET_ALARM,
                params = mapOf("hour" to hour.toString(), "minute" to minute.toString(), "label" to "Saarthi alarm"),
                rationale = "Opens Android Clock to create the alarm."
            )
        }

        val settingsRegex = Regex("^open\\s+(wi-?fi|bluetooth|display|brightness|sound|volume|location|gps|notifications?|assistant|app)\\s*settings?$", RegexOption.IGNORE_CASE)
        settingsRegex.find(prompt)?.let { match ->
            val panel = match.groupValues[1].lowercase()
            return singlePlan(
                summary = "Open Android $panel settings",
                actionId = ActionId.OPEN_SYSTEM_SETTINGS,
                params = mapOf("panel" to panel),
                rationale = "Launches Android's official settings panel."
            )
        }

        val openAppRegex = Regex("^(?:open|launch)\\s+([A-Za-z0-9\\s._-]{2,40})$", RegexOption.IGNORE_CASE)
        openAppRegex.find(prompt)?.let { match ->
            val appName = match.groupValues[1].trim()
            if (!appName.equals("settings", ignoreCase = true) && !appName.equals("chat", ignoreCase = true)) {
                return singlePlan(
                    summary = "Open app '$appName'",
                    actionId = ActionId.OPEN_APP,
                    params = mapOf("app_query" to appName),
                    rationale = "Launches the matching installed Android application."
                )
            }
        }

        return null
    }

    /**
     * Parses an optional structured JSON proposal if emitted by a model:
     * `{"action":"create_reminder","params":{"title":"..."},"rationale":"..."}`
     */
    fun parseStructuredModelProposal(jsonText: String): ActionRequest? {
        return try {
            val obj = JSONObject(jsonText.trim())
            val actionId = ActionId.fromKey(obj.optString("action")) ?: return null
            val paramsObj = obj.optJSONObject("params")
            val params = linkedMapOf<String, String>()
            if (paramsObj != null) {
                val keys = paramsObj.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    params[key] = paramsObj.optString(key, "")
                }
            }
            ActionRequest(
                actionId = actionId,
                parameters = params,
                rationale = obj.optString("rationale", "Proposed by assistant model"),
                source = "MODEL_PROPOSAL"
            )
        } catch (_: Throwable) {
            null
        }
    }

    private fun singlePlan(
        summary: String,
        actionId: ActionId,
        params: Map<String, String>,
        rationale: String
    ): ActionPlan = ActionPlan(
        summary = summary,
        requests = listOf(
            ActionRequest(
                actionId = actionId,
                parameters = params,
                rationale = rationale
            )
        )
    )
}
