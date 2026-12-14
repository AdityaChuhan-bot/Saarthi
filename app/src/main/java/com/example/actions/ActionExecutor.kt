package com.example.actions

import com.example.automation.AutomationScheduler
import com.example.data.SaarthiRepository
import com.example.data.preferences.SettingsPreferencesRepository
import com.example.integrations.calendar.CalendarIntegration
import com.example.integrations.calendar.CalendarMutationResult
import com.example.integrations.calendar.CalendarQueryResult
import com.example.integrations.contacts.ContactLookupResult
import com.example.integrations.contacts.ContactsIntegration
import com.example.integrations.location.LocationIntegration
import com.example.integrations.location.LocationResult
import com.example.integrations.sms.SmsDraftResolution
import com.example.integrations.sms.SmsIntegration
import com.example.integrations.system.SystemIntentsIntegration
import com.example.integrations.telephony.TelephonyIntegration
import com.example.memory.ConversationMemoryManager
import com.example.memory.MemoryCategory
import com.example.memory.MemorySaveResult
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * Deterministic central ActionExecutor.
 * Every assistant action flows through:
 * 1. ActionRegistry lookup
 * 2. ActionValidator strict parameter check
 * 3. ApprovalManager explicit confirmation gate (mandatory for HIGH/MEDIUM risk)
 * 4. PermissionManager / role check (with Intent fallback where supported)
 * 5. Deterministic Android API execution
 * 6. ActionHistoryRepository audit logging
 */
class ActionExecutor(
    private val permissionManager: PermissionManager,
    private val approvalManager: ApprovalManager,
    private val historyRepository: ActionHistoryRepository,
    private val repository: SaarthiRepository,
    private val settingsRepository: SettingsPreferencesRepository,
    private val contactsIntegration: ContactsIntegration,
    private val calendarIntegration: CalendarIntegration,
    private val locationIntegration: LocationIntegration,
    private val smsIntegration: SmsIntegration,
    private val telephonyIntegration: TelephonyIntegration,
    private val systemIntents: SystemIntentsIntegration,
    private val memoryManager: ConversationMemoryManager,
    private val automationScheduler: AutomationScheduler
) {
    suspend fun execute(
        request: ActionRequest,
        explicitlyApproved: Boolean = false
    ): ActionResult {
        val definition = ActionRegistry.getOrNull(request.actionId)
            ?: return ActionResult.Failure("Unknown action '${request.actionId}'.")

        val validation = ActionValidator.validate(request)
        if (validation is ActionValidationResult.Invalid) {
            val msg = validation.errors.joinToString(" ")
            historyRepository.record(request, definition, "VALIDATION_FAILED", msg, explicitlyApproved)
            return ActionResult.Failure(msg)
        }
        val params = (validation as ActionValidationResult.Valid).normalizedParams

        // Enforce explicit approval for MEDIUM & HIGH risk actions
        if (!explicitlyApproved && approvalManager.requiresApproval(definition)) {
            val pending = approvalManager.requestApproval(request, definition, params)
            historyRepository.record(
                request,
                definition,
                "AWAITING_APPROVAL",
                "Requires explicit user confirmation (${definition.riskLevel.name} risk).",
                approvedByUser = false
            )
            return ActionResult.ApprovalRequired(pending)
        }

        // Check special access requirements
        val specialAccess = definition.requiredSpecialAccess
        if (specialAccess != null && !permissionManager.hasSpecialAccess(specialAccess)) {
            val msg = "Android special access ($specialAccess) is not granted yet."
            historyRepository.record(request, definition, "ACCESS_REQUIRED", msg, explicitlyApproved)
            return ActionResult.RoleOrSpecialAccessRequired(specialAccess, msg)
        }

        // Check runtime permissions (respecting Intent fallbacks where declared)
        val missingPerms = permissionManager.missingPermissions(definition.requiredPermissions)
        if (missingPerms.isNotEmpty() && !definition.supportsIntentFallback) {
            val msg = "Missing Android permission(s): ${missingPerms.joinToString { it.substringAfterLast('.') }}."
            historyRepository.record(request, definition, "PERMISSION_REQUIRED", msg, explicitlyApproved)
            return ActionResult.PermissionRequired(missingPerms, msg)
        }

        val outcome = try {
            dispatchDeterministic(definition, params)
        } catch (t: Throwable) {
            ActionResult.Failure(t.localizedMessage ?: "Action execution failed.")
        }

        val statusLabel = when (outcome) {
            is ActionResult.Success -> "EXECUTED"
            is ActionResult.PermissionRequired -> "PERMISSION_REQUIRED"
            is ActionResult.RoleOrSpecialAccessRequired -> "ACCESS_REQUIRED"
            is ActionResult.ApprovalRequired -> "AWAITING_APPROVAL"
            is ActionResult.Denied -> "DENIED"
            is ActionResult.Failure -> "FAILED"
        }
        val detail = when (outcome) {
            is ActionResult.Success -> outcome.message
            is ActionResult.PermissionRequired -> outcome.rationale
            is ActionResult.RoleOrSpecialAccessRequired -> outcome.rationale
            is ActionResult.ApprovalRequired -> "Awaiting confirmation."
            is ActionResult.Denied -> outcome.reason
            is ActionResult.Failure -> outcome.error
        }
        historyRepository.record(request, definition, statusLabel, detail, explicitlyApproved)
        return outcome
    }

    suspend fun approveAndExecute(approvalId: String): ActionResult {
        val pending = approvalManager.consumePending(approvalId)
            ?: return ActionResult.Failure("No matching pending approval found.")
        return execute(
            request = pending.request.copy(parameters = pending.normalizedParameters),
            explicitlyApproved = true
        )
    }

    suspend fun denyPending(approvalId: String): ActionResult {
        val pending = approvalManager.consumePending(approvalId)
            ?: return ActionResult.Denied("No pending approval to dismiss.")
        historyRepository.record(
            request = pending.request,
            definition = pending.definition,
            status = "DENIED",
            resultMessage = "User declined this ${pending.definition.riskLevel.name}-risk action.",
            approvedByUser = false
        )
        return ActionResult.Denied("Cancelled '${pending.definition.title}'.")
    }

    private suspend fun dispatchDeterministic(
        definition: ActionDefinition,
        params: Map<String, String>
    ): ActionResult {
        return when (definition.id) {
            ActionId.SUMMARIZE_NOTIFICATIONS -> {
                val unreadOnly = params["unread_only"] == "true"
                val all = repository.getRecentNotificationsSnapshot(40)
                val filtered = if (unreadOnly) all.filter { it.isUnread } else all
                if (filtered.isEmpty()) {
                    ActionResult.Success("You have no ${if (unreadOnly) "unread " else ""}captured notifications right now.")
                } else {
                    val grouped = filtered.groupBy { it.sender }
                    val lines = grouped.entries.take(6).joinToString("\n") { (sender, items) ->
                        val latest = items.first()
                        "• $sender (${items.size}): ${latest.title} — ${latest.summary.take(90)}"
                    }
                    ActionResult.Success("Local Notifications Summary (${filtered.size} total):\n$lines")
                }
            }

            ActionId.SEARCH_NOTIFICATIONS -> {
                val query = params["query"].orEmpty()
                val matches = repository.searchNotifications(query)
                if (matches.isEmpty()) {
                    ActionResult.Success("No captured notifications matched '$query'.")
                } else {
                    val lines = matches.take(8).joinToString("\n") {
                        "• [${it.category}] ${it.sender}: ${it.title} (${it.timeLabel})"
                    }
                    ActionResult.Success("Found ${matches.size} notification(s) matching '$query':\n$lines")
                }
            }

            ActionId.READ_TODAY_CALENDAR -> formatCalendarQuery(
                header = "Today's Calendar",
                result = calendarIntegration.readTodayEvents()
            )

            ActionId.READ_UPCOMING_CALENDAR -> {
                val days = params["days"]?.toIntOrNull()?.coerceIn(1, 30) ?: 7
                formatCalendarQuery(
                    header = "Upcoming Calendar (next $days days)",
                    result = calendarIntegration.readUpcomingEvents(days)
                )
            }

            ActionId.SEARCH_CALENDAR -> {
                val query = params["query"].orEmpty()
                formatCalendarQuery(
                    header = "Calendar matches for '$query'",
                    result = calendarIntegration.searchEvents(query)
                )
            }

            ActionId.FIND_FREE_SLOTS -> {
                val minMinutes = params["duration_minutes"]?.toLongOrNull()?.coerceIn(15L, 240L) ?: 30L
                when (val today = calendarIntegration.readTodayEvents()) {
                    CalendarQueryResult.PermissionRequired -> ActionResult.PermissionRequired(
                        listOf(android.Manifest.permission.READ_CALENDAR),
                        "Calendar permission is needed to inspect today's schedule."
                    )
                    is CalendarQueryResult.Error -> ActionResult.Failure(today.message)
                    is CalendarQueryResult.Success -> {
                        val cal = Calendar.getInstance()
                        val startWindow = maxOf(
                            System.currentTimeMillis(),
                            cal.apply { set(Calendar.HOUR_OF_DAY, 8); set(Calendar.MINUTE, 0) }.timeInMillis
                        )
                        val endWindow = Calendar.getInstance().apply {
                            set(Calendar.HOUR_OF_DAY, 21); set(Calendar.MINUTE, 0)
                        }.timeInMillis
                        val conflicts = CalendarIntegration.detectConflicts(today.events)
                        val freeSlots = CalendarIntegration.findFreeSlots(
                            events = today.events,
                            windowStartMillis = startWindow,
                            windowEndMillis = endWindow,
                            minDurationMinutes = minMinutes
                        )
                        val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
                        val report = buildString {
                            if (conflicts.isNotEmpty()) {
                                append("Scheduling conflicts detected (${conflicts.size}):\n")
                                conflicts.take(3).forEach { (a, b) ->
                                    append("• '${a.title}' overlaps with '${b.title}'\n")
                                }
                            } else {
                                append("No scheduling conflicts today.\n")
                            }
                            if (freeSlots.isEmpty()) {
                                append("No open slots of at least $minMinutes min remaining before 9:00 PM.")
                            } else {
                                append("Open slots (≥ $minMinutes min):\n")
                                freeSlots.take(5).forEach { slot ->
                                    append("• ${fmt.format(Date(slot.startMillis))} – ${fmt.format(Date(slot.endMillis))}\n")
                                }
                            }
                        }
                        ActionResult.Success(report.trim())
                    }
                }
            }

            ActionId.CREATE_CALENDAR_EVENT -> {
                val title = params["title"].orEmpty()
                val start = params["start_millis"]!!.toLong()
                val end = params["end_millis"]!!.toLong()
                val desc = params["description"].orEmpty()
                val loc = params["location"].orEmpty()
                when (val res = calendarIntegration.createEvent(title, start, end, desc, loc)) {
                    is CalendarMutationResult.Created -> ActionResult.Success(
                        if (res.deduplicated) "Calendar event '$title' already exists (ID #${res.eventId}); avoided creating a duplicate."
                        else "Created calendar event '$title' (ID #${res.eventId}).",
                        mapOf("event_id" to res.eventId.toString())
                    )
                    CalendarMutationResult.LaunchedIntentFallback -> ActionResult.Success(
                        "Opened your Calendar app with '$title' prefilled so you can review and save it without granting broad write permission."
                    )
                    CalendarMutationResult.PermissionRequired -> ActionResult.PermissionRequired(
                        listOf(android.Manifest.permission.READ_CALENDAR, android.Manifest.permission.WRITE_CALENDAR),
                        "Calendar permission is needed or no Calendar app was found for handoff."
                    )
                    is CalendarMutationResult.Error -> ActionResult.Failure(res.message)
                    else -> ActionResult.Failure("Unexpected calendar response.")
                }
            }

            ActionId.UPDATE_CALENDAR_EVENT -> {
                val eventId = params["event_id"]!!.toLong()
                val title = params["title"].orEmpty()
                val start = params["start_millis"]?.toLongOrNull()
                val end = params["end_millis"]?.toLongOrNull()
                when (val res = calendarIntegration.updateEvent(eventId, title, start, end)) {
                    is CalendarMutationResult.Updated -> ActionResult.Success("Updated calendar event #$eventId ('$title').")
                    CalendarMutationResult.PermissionRequired -> ActionResult.PermissionRequired(
                        listOf(android.Manifest.permission.READ_CALENDAR, android.Manifest.permission.WRITE_CALENDAR),
                        "Calendar write permission is required to edit events."
                    )
                    is CalendarMutationResult.Error -> ActionResult.Failure(res.message)
                    else -> ActionResult.Failure("Failed to update event.")
                }
            }

            ActionId.DELETE_CALENDAR_EVENT -> {
                val eventId = params["event_id"]!!.toLong()
                when (val res = calendarIntegration.deleteEvent(eventId)) {
                    is CalendarMutationResult.Deleted -> ActionResult.Success("Deleted calendar event #$eventId.")
                    CalendarMutationResult.PermissionRequired -> ActionResult.PermissionRequired(
                        listOf(android.Manifest.permission.READ_CALENDAR, android.Manifest.permission.WRITE_CALENDAR),
                        "Calendar write permission is required to delete events."
                    )
                    is CalendarMutationResult.Error -> ActionResult.Failure(res.message)
                    else -> ActionResult.Failure("Failed to delete event.")
                }
            }

            ActionId.SEARCH_CONTACTS -> {
                val query = params["query"].orEmpty()
                when (val res = contactsIntegration.searchContacts(query)) {
                    ContactLookupResult.PermissionRequired -> ActionResult.PermissionRequired(
                        listOf(android.Manifest.permission.READ_CONTACTS),
                        "Grant Contacts permission so Saarthi can look up '$query' locally."
                    )
                    is ContactLookupResult.Error -> ActionResult.Failure(res.message)
                    is ContactLookupResult.Found -> {
                        if (res.contacts.isEmpty()) {
                            ActionResult.Success("No local contacts found matching '$query'.")
                        } else {
                            val lines = res.contacts.take(6).joinToString("\n") { c ->
                                val phone = c.primaryPhone ?: "No phone number"
                                val email = c.primaryEmail?.let { " · $it" } ?: ""
                                "• ${c.displayName}: $phone$email"
                            }
                            ActionResult.Success("Local Contacts (${res.contacts.size} match(es)):\n$lines")
                        }
                    }
                }
            }

            ActionId.GET_CURRENT_LOCATION -> {
                when (val res = locationIntegration.getCurrentLocation()) {
                    LocationResult.PermissionRequired -> ActionResult.PermissionRequired(
                        listOf(android.Manifest.permission.ACCESS_COARSE_LOCATION),
                        "Foreground location permission is needed to read your current coordinates."
                    )
                    LocationResult.LocationServicesDisabled -> ActionResult.Failure(
                        "Device GPS/Location services are turned off. Enable Location in Android Settings first."
                    )
                    is LocationResult.Unavailable -> ActionResult.Failure(res.reason)
                    is LocationResult.Success -> ActionResult.Success(
                        "Current location (${res.snapshot.provider}, ±${res.snapshot.accuracyMeters.toInt()}m): ${res.snapshot.formattedCoordinates()}",
                        mapOf(
                            "latitude" to res.snapshot.latitude.toString(),
                            "longitude" to res.snapshot.longitude.toString()
                        )
                    )
                }
            }

            ActionId.CALCULATE_DISTANCE -> {
                val locRes = locationIntegration.getCurrentLocation()
                if (locRes !is LocationResult.Success) {
                    return ActionResult.Failure("Unable to read current location for distance calculation.")
                }
                val savedLabel = params["target_label"].orEmpty()
                val targetLat = params["latitude"]?.toDoubleOrNull()
                val targetLon = params["longitude"]?.toDoubleOrNull()

                val resolved = if (targetLat != null && targetLon != null) {
                    Triple(savedLabel.ifEmpty { "Target" }, targetLat, targetLon)
                } else {
                    val saved = locationIntegration.getSavedLocationsSnapshot()
                        .firstOrNull { it.label.equals(savedLabel, ignoreCase = true) || it.label.contains(savedLabel, ignoreCase = true) }
                    if (saved != null) Triple(saved.label, saved.latitude, saved.longitude) else null
                } ?: return ActionResult.Failure("No matching saved location or coordinates found for '$savedLabel'.")

                val km = LocationIntegration.distanceKm(
                    locRes.snapshot.latitude,
                    locRes.snapshot.longitude,
                    resolved.second,
                    resolved.third
                )
                ActionResult.Success(
                    String.format(Locale.US, "Distance to %s: %.2f km (straight-line).", resolved.first, km)
                )
            }

            ActionId.SAVE_LOCATION -> {
                val label = params["label"].orEmpty()
                val address = params["address"].orEmpty()
                val lat = params["latitude"]!!.toDouble()
                val lon = params["longitude"]!!.toDouble()
                locationIntegration.saveLocation(label, address, lat, lon)
                ActionResult.Success("Saved '$label' locally (${String.format(Locale.US, "%.5f, %.5f", lat, lon)}).")
            }

            ActionId.SHARE_LOCATION -> {
                when (val locRes = locationIntegration.getCurrentLocation()) {
                    LocationResult.PermissionRequired -> ActionResult.PermissionRequired(
                        listOf(android.Manifest.permission.ACCESS_COARSE_LOCATION),
                        "Foreground location permission is needed before sharing coordinates."
                    )
                    LocationResult.LocationServicesDisabled -> ActionResult.Failure("GPS/Location is turned off.")
                    is LocationResult.Unavailable -> ActionResult.Failure(locRes.reason)
                    is LocationResult.Success -> {
                        val msg = locationIntegration.buildLocationShareMessage(locRes.snapshot, params["note"].orEmpty())
                        val (ok, info) = systemIntents.shareText(msg, "Current location")
                        if (ok) ActionResult.Success("Opened share sheet with your confirmed coordinates (${locRes.snapshot.formattedCoordinates()}).")
                        else ActionResult.Failure(info)
                    }
                }
            }

            ActionId.PREPARE_SMS_DRAFT -> {
                val recipient = params["recipient"].orEmpty()
                val body = params["body"].orEmpty()
                when (val resolution = smsIntegration.resolveRecipient(recipient, body)) {
                    is SmsDraftResolution.Ready -> {
                        val (ok, msg) = smsIntegration.openNativeSmsComposer(resolution.phoneNumber, resolution.body)
                        if (ok) ActionResult.Success(msg) else ActionResult.Failure(msg)
                    }
                    is SmsDraftResolution.MultipleMatches -> {
                        val options = resolution.matches.take(5).joinToString("\n") {
                            "• ${it.displayName} (${it.primaryPhone ?: "No phone"})"
                        }
                        ActionResult.Failure("Multiple contacts matched '$recipient'. Specify the exact contact or number:\n$options")
                    }
                    is SmsDraftResolution.MissingPhoneNumber -> ActionResult.Failure(
                        "Contact '${resolution.contactName}' does not have a saved phone number."
                    )
                    SmsDraftResolution.ContactsPermissionRequired -> ActionResult.PermissionRequired(
                        listOf(android.Manifest.permission.READ_CONTACTS),
                        "Grant Contacts permission to look up '$recipient', or provide a phone number directly."
                    )
                    is SmsDraftResolution.NotFound -> ActionResult.Failure("No contact found for '$recipient'.")
                }
            }

            ActionId.SEND_SMS_HANDOFF -> {
                val (ok, msg) = smsIntegration.openNativeSmsComposer(
                    phoneNumber = params["phone_number"].orEmpty(),
                    body = params["body"].orEmpty()
                )
                if (ok) ActionResult.Success(msg) else ActionResult.Failure(msg)
            }

            ActionId.PREPARE_EMAIL_DRAFT -> {
                val (ok, msg) = systemIntents.openEmailDraft(
                    email = params["email"].orEmpty(),
                    subject = params["subject"].orEmpty(),
                    body = params["body"].orEmpty()
                )
                if (ok) ActionResult.Success(msg) else ActionResult.Failure(msg)
            }

            ActionId.PLACE_CALL_HANDOFF -> {
                val (ok, msg) = telephonyIntegration.openDialerHandoff(params["phone_number"].orEmpty())
                if (ok) ActionResult.Success(msg) else ActionResult.Failure(msg)
            }

            ActionId.ADD_CALL_BLOCK_RULE -> {
                val number = params["phone_number"].orEmpty()
                val ruleType = params["rule_type"] ?: "BLOCK"
                val label = params["label"].orEmpty()
                telephonyIntegration.addRule(number, ruleType, label)
                ActionResult.Success("Added $ruleType call screening rule for $number.")
            }

            ActionId.OPEN_APP -> {
                val (ok, msg) = systemIntents.openApp(params["app_query"].orEmpty())
                if (ok) ActionResult.Success(msg) else ActionResult.Failure(msg)
            }

            ActionId.OPEN_SYSTEM_SETTINGS -> {
                val (ok, msg) = systemIntents.openSystemSettingsPanel(params["panel"].orEmpty())
                if (ok) ActionResult.Success(msg) else ActionResult.Failure(msg)
            }

            ActionId.SET_ALARM -> {
                val (ok, msg) = systemIntents.setAlarm(
                    hour = params["hour"]!!.toInt(),
                    minute = params["minute"]!!.toInt(),
                    label = params["label"].orEmpty()
                )
                if (ok) ActionResult.Success(msg) else ActionResult.Failure(msg)
            }

            ActionId.SET_TIMER -> {
                val (ok, msg) = systemIntents.setTimer(
                    seconds = params["seconds"]!!.toInt(),
                    label = params["label"].orEmpty()
                )
                if (ok) ActionResult.Success(msg) else ActionResult.Failure(msg)
            }

            ActionId.OPEN_NAVIGATION -> {
                val dest = params["destination"].orEmpty()
                val ok = locationIntegration.openNavigation(dest)
                if (ok) ActionResult.Success("Opened navigation handoff to '$dest'.")
                else ActionResult.Failure("No Maps or navigation app was found on this device.")
            }

            ActionId.SHARE_TEXT -> {
                val (ok, msg) = systemIntents.shareText(
                    text = params["text"].orEmpty(),
                    subject = params["subject"].orEmpty()
                )
                if (ok) ActionResult.Success(msg) else ActionResult.Failure(msg)
            }

            ActionId.CREATE_REMINDER -> {
                val title = params["title"].orEmpty()
                val timeLabel = params["time_label"].orEmpty().ifEmpty { "Today" }
                val delayMinutes = params["delay_minutes"]?.toLongOrNull() ?: 0L
                val recurrence = params["recurrence"].orEmpty().ifEmpty { "NONE" }
                val locationLabel = params["location_label"].orEmpty()
                val triggerAt = if (delayMinutes > 0L) System.currentTimeMillis() + delayMinutes * 60_000L else 0L

                val id = repository.addReminder(
                    title = title,
                    timeLabel = timeLabel,
                    triggerAtMillis = triggerAt,
                    recurrenceRule = recurrence,
                    locationLabel = locationLabel
                )
                if (delayMinutes > 0L && id > 0L) {
                    automationScheduler.scheduleReminder(id, title, timeLabel, delayMinutes, recurrence)
                }
                val suffix = if (delayMinutes > 0L) " Scheduled WorkManager notification in $delayMinutes min." else ""
                ActionResult.Success("Saved reminder '$title' ($timeLabel).$suffix")
            }

            ActionId.SAVE_MEMORY -> {
                val settings = settingsRepository.settingsFlow.first()
                val res = memoryManager.saveMemory(
                    category = MemoryCategory.fromKey(params["category"]),
                    title = params["title"].orEmpty(),
                    content = params["content"].orEmpty(),
                    memoryEnabled = settings.memoryEnabled
                )
                when (res) {
                    is MemorySaveResult.Saved -> ActionResult.Success("Saved to local personal memory: '${params["title"]}'.")
                    MemorySaveResult.Disabled -> ActionResult.Failure("Personal memory is currently disabled in Settings.")
                    is MemorySaveResult.RejectedSensitive -> ActionResult.Failure(res.reason)
                    is MemorySaveResult.Invalid -> ActionResult.Failure(res.reason)
                }
            }

            ActionId.CREATE_ROUTINE -> {
                val name = params["name"].orEmpty()
                val trigger = params["trigger_type"].orEmpty()
                val schedule = params["schedule"].orEmpty()
                val targetAction = params["target_action"].orEmpty()
                automationScheduler.createRoutine(
                    name = name,
                    triggerType = trigger,
                    triggerSchedule = schedule,
                    conditionSummary = "Manual / scheduled trigger",
                    actionId = targetAction,
                    actionParamsJson = "{}",
                    requiresApproval = true
                )
                ActionResult.Success("Created local automation routine '$name' (approval enforced for sensitive steps).")
            }

            ActionId.DAILY_BRIEFING -> {
                val reminders = repository.getAllRemindersSnapshot().filter { !it.isCompleted }
                val unreadNotifs = repository.getRecentNotificationsSnapshot(30).filter { it.isUnread }
                val calendarText = when (val cal = calendarIntegration.readTodayEvents()) {
                    is CalendarQueryResult.Success -> {
                        if (cal.events.isEmpty()) "Calendar: No events scheduled today."
                        else "Calendar (${cal.events.size} today): " + cal.events.take(4).joinToString("; ") { it.title }
                    }
                    CalendarQueryResult.PermissionRequired -> "Calendar: Permission not granted."
                    is CalendarQueryResult.Error -> "Calendar: Unavailable."
                }
                val briefing = buildString {
                    append("Daily Briefing\n")
                    append("• Due reminders: ${reminders.size}")
                    if (reminders.isNotEmpty()) {
                        append(" (Next: ${reminders.first().title} · ${reminders.first().timeLabel})")
                    }
                    append("\n• Unread notifications: ${unreadNotifs.size}\n")
                    append("• $calendarText")
                }
                ActionResult.Success(briefing)
            }

            ActionId.CLEAR_ALL_DATA -> {
                repository.clearConversation()
                repository.clearAllNotifications()
                memoryManager.clearAllMemories()
                historyRepository.clearAll()
                ActionResult.Success("Cleared local conversation history, captured notifications, memories, and action logs.")
            }
        }
    }

    private fun formatCalendarQuery(header: String, result: CalendarQueryResult): ActionResult {
        return when (result) {
            CalendarQueryResult.PermissionRequired -> ActionResult.PermissionRequired(
                listOf(android.Manifest.permission.READ_CALENDAR),
                "Grant Android Calendar permission to read your schedule."
            )
            is CalendarQueryResult.Error -> ActionResult.Failure(result.message)
            is CalendarQueryResult.Success -> {
                if (result.events.isEmpty()) {
                    ActionResult.Success("$header: No events found.")
                } else {
                    val fmt = SimpleDateFormat("EEE MMM d, h:mm a", Locale.getDefault())
                    val lines = result.events.take(8).joinToString("\n") { ev ->
                        val loc = if (ev.location.isNotBlank()) " @ ${ev.location}" else ""
                        "• ${ev.title} (${fmt.format(Date(ev.startMillis))})$loc"
                    }
                    ActionResult.Success("$header (${result.events.size} event(s)):\n$lines")
                }
            }
        }
    }
}
