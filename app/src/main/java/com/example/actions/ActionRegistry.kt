package com.example.actions

import android.Manifest

/**
 * Central deterministic catalog of every permitted Android assistant action.
 * The AI model can only propose actions declared here — never arbitrary code,
 * shell commands, or unrestricted Android intents.
 */
object ActionRegistry {

    private val definitions: Map<ActionId, ActionDefinition> = listOf(
        ActionDefinition(
            id = ActionId.SUMMARIZE_NOTIFICATIONS,
            title = "Summarize notifications",
            description = "Summarize locally captured notifications.",
            riskLevel = ActionRiskLevel.LOW,
            params = listOf(
                ActionParamSpec("unread_only", ParamType.BOOLEAN, required = false, description = "Only unread alerts")
            ),
            requiredSpecialAccess = PermissionManager.ACCESS_NOTIFICATION_LISTENER
        ),
        ActionDefinition(
            id = ActionId.SEARCH_NOTIFICATIONS,
            title = "Search notifications",
            description = "Search captured local notifications by keyword.",
            riskLevel = ActionRiskLevel.LOW,
            params = listOf(
                ActionParamSpec("query", ParamType.STRING, required = true, maxLength = 120)
            )
        ),
        ActionDefinition(
            id = ActionId.READ_TODAY_CALENDAR,
            title = "Read today's schedule",
            description = "Read today's events from the Android Calendar Provider.",
            riskLevel = ActionRiskLevel.LOW,
            requiredPermissions = listOf(Manifest.permission.READ_CALENDAR)
        ),
        ActionDefinition(
            id = ActionId.READ_UPCOMING_CALENDAR,
            title = "Read upcoming events",
            description = "Read upcoming events for the next few days.",
            riskLevel = ActionRiskLevel.LOW,
            params = listOf(
                ActionParamSpec("days", ParamType.LONG, required = false, description = "Number of days ahead (1-30)")
            ),
            requiredPermissions = listOf(Manifest.permission.READ_CALENDAR)
        ),
        ActionDefinition(
            id = ActionId.SEARCH_CALENDAR,
            title = "Search calendar events",
            description = "Find calendar events matching a keyword.",
            riskLevel = ActionRiskLevel.LOW,
            params = listOf(
                ActionParamSpec("query", ParamType.STRING, required = true, maxLength = 120)
            ),
            requiredPermissions = listOf(Manifest.permission.READ_CALENDAR)
        ),
        ActionDefinition(
            id = ActionId.FIND_FREE_SLOTS,
            title = "Suggest free time slots",
            description = "Analyze today's calendar for scheduling conflicts and open slots.",
            riskLevel = ActionRiskLevel.LOW,
            params = listOf(
                ActionParamSpec("duration_minutes", ParamType.LONG, required = false)
            ),
            requiredPermissions = listOf(Manifest.permission.READ_CALENDAR)
        ),
        ActionDefinition(
            id = ActionId.SEARCH_CONTACTS,
            title = "Search contacts",
            description = "Look up matching phone numbers or emails from local contacts.",
            riskLevel = ActionRiskLevel.LOW,
            params = listOf(
                ActionParamSpec("query", ParamType.STRING, required = true, maxLength = 100)
            ),
            requiredPermissions = listOf(Manifest.permission.READ_CONTACTS)
        ),
        ActionDefinition(
            id = ActionId.GET_CURRENT_LOCATION,
            title = "Check current location",
            description = "Read foreground location coordinates on device.",
            riskLevel = ActionRiskLevel.LOW,
            requiredPermissions = listOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        ),
        ActionDefinition(
            id = ActionId.CALCULATE_DISTANCE,
            title = "Calculate distance",
            description = "Compute distance between current location and a saved place or coordinates.",
            riskLevel = ActionRiskLevel.LOW,
            params = listOf(
                ActionParamSpec("target_label", ParamType.STRING, required = false, maxLength = 120),
                ActionParamSpec("latitude", ParamType.DOUBLE, required = false),
                ActionParamSpec("longitude", ParamType.DOUBLE, required = false)
            ),
            requiredPermissions = listOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        ),
        ActionDefinition(
            id = ActionId.CREATE_REMINDER,
            title = "Create local reminder",
            description = "Create a local reminder and schedule a WorkManager notification when timed.",
            riskLevel = ActionRiskLevel.LOW,
            params = listOf(
                ActionParamSpec("title", ParamType.STRING, required = true, maxLength = 160),
                ActionParamSpec("time_label", ParamType.STRING, required = false, maxLength = 60),
                ActionParamSpec("delay_minutes", ParamType.LONG, required = false),
                ActionParamSpec("recurrence", ParamType.STRING, required = false, maxLength = 30),
                ActionParamSpec("location_label", ParamType.STRING, required = false, maxLength = 120)
            )
        ),
        ActionDefinition(
            id = ActionId.SAVE_MEMORY,
            title = "Save personal memory",
            description = "Store an explicit fact or preference in local memory (never passwords or OTPs).",
            riskLevel = ActionRiskLevel.LOW,
            params = listOf(
                ActionParamSpec("category", ParamType.STRING, required = false, maxLength = 40),
                ActionParamSpec("title", ParamType.STRING, required = true, maxLength = 120),
                ActionParamSpec("content", ParamType.STRING, required = true, maxLength = 600)
            )
        ),
        ActionDefinition(
            id = ActionId.DAILY_BRIEFING,
            title = "Generate daily briefing",
            description = "Combine due reminders, unread notifications, and permitted calendar events.",
            riskLevel = ActionRiskLevel.LOW
        ),
        ActionDefinition(
            id = ActionId.CREATE_CALENDAR_EVENT,
            title = "Create calendar event",
            description = "Create a calendar event via Android Calendar Provider or Calendar app handoff.",
            riskLevel = ActionRiskLevel.MEDIUM,
            params = listOf(
                ActionParamSpec("title", ParamType.STRING, required = true, maxLength = 160),
                ActionParamSpec("start_millis", ParamType.LONG, required = true),
                ActionParamSpec("end_millis", ParamType.LONG, required = true),
                ActionParamSpec("description", ParamType.STRING, required = false, maxLength = 600),
                ActionParamSpec("location", ParamType.STRING, required = false, maxLength = 200)
            ),
            requiredPermissions = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR),
            supportsIntentFallback = true
        ),
        ActionDefinition(
            id = ActionId.UPDATE_CALENDAR_EVENT,
            title = "Edit calendar event",
            description = "Update an existing calendar event title, time, or details.",
            riskLevel = ActionRiskLevel.MEDIUM,
            params = listOf(
                ActionParamSpec("event_id", ParamType.LONG, required = true),
                ActionParamSpec("title", ParamType.STRING, required = true, maxLength = 160),
                ActionParamSpec("start_millis", ParamType.LONG, required = false),
                ActionParamSpec("end_millis", ParamType.LONG, required = false)
            ),
            requiredPermissions = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        ),
        ActionDefinition(
            id = ActionId.PREPARE_SMS_DRAFT,
            title = "Prepare SMS draft",
            description = "Draft a text message and open the native SMS app for your review.",
            riskLevel = ActionRiskLevel.MEDIUM,
            params = listOf(
                ActionParamSpec("recipient", ParamType.STRING, required = true, maxLength = 100),
                ActionParamSpec("body", ParamType.STRING, required = true, maxLength = 600)
            )
        ),
        ActionDefinition(
            id = ActionId.PREPARE_EMAIL_DRAFT,
            title = "Prepare email draft",
            description = "Open your email app with a prefilled recipient, subject, and body.",
            riskLevel = ActionRiskLevel.MEDIUM,
            params = listOf(
                ActionParamSpec("email", ParamType.EMAIL, required = true, maxLength = 160),
                ActionParamSpec("subject", ParamType.STRING, required = false, maxLength = 160),
                ActionParamSpec("body", ParamType.STRING, required = false, maxLength = 1000)
            )
        ),
        ActionDefinition(
            id = ActionId.OPEN_APP,
            title = "Open application",
            description = "Launch an installed Android app by name or package.",
            riskLevel = ActionRiskLevel.MEDIUM,
            params = listOf(
                ActionParamSpec("app_query", ParamType.STRING, required = true, maxLength = 120)
            )
        ),
        ActionDefinition(
            id = ActionId.OPEN_SYSTEM_SETTINGS,
            title = "Open system settings",
            description = "Open Wi-Fi, Bluetooth, Display, Sound, or App settings panel.",
            riskLevel = ActionRiskLevel.MEDIUM,
            params = listOf(
                ActionParamSpec("panel", ParamType.STRING, required = true, maxLength = 40)
            )
        ),
        ActionDefinition(
            id = ActionId.SET_ALARM,
            title = "Set alarm",
            description = "Create an alarm using Android's Clock app intent.",
            riskLevel = ActionRiskLevel.MEDIUM,
            params = listOf(
                ActionParamSpec("hour", ParamType.LONG, required = true),
                ActionParamSpec("minute", ParamType.LONG, required = true),
                ActionParamSpec("label", ParamType.STRING, required = false, maxLength = 100)
            )
        ),
        ActionDefinition(
            id = ActionId.SET_TIMER,
            title = "Create timer",
            description = "Start a countdown timer using Android's Clock app intent.",
            riskLevel = ActionRiskLevel.MEDIUM,
            params = listOf(
                ActionParamSpec("seconds", ParamType.LONG, required = true),
                ActionParamSpec("label", ParamType.STRING, required = false, maxLength = 100)
            )
        ),
        ActionDefinition(
            id = ActionId.OPEN_NAVIGATION,
            title = "Open navigation",
            description = "Hand off a destination to your installed Maps app.",
            riskLevel = ActionRiskLevel.MEDIUM,
            params = listOf(
                ActionParamSpec("destination", ParamType.STRING, required = true, maxLength = 200)
            )
        ),
        ActionDefinition(
            id = ActionId.SHARE_TEXT,
            title = "Share content",
            description = "Open Android's system share sheet with prepared text.",
            riskLevel = ActionRiskLevel.MEDIUM,
            params = listOf(
                ActionParamSpec("text", ParamType.STRING, required = true, maxLength = 2000),
                ActionParamSpec("subject", ParamType.STRING, required = false, maxLength = 160)
            )
        ),
        ActionDefinition(
            id = ActionId.SAVE_LOCATION,
            title = "Save place",
            description = "Save a named location locally in Saarthi.",
            riskLevel = ActionRiskLevel.MEDIUM,
            params = listOf(
                ActionParamSpec("label", ParamType.STRING, required = true, maxLength = 80),
                ActionParamSpec("address", ParamType.STRING, required = false, maxLength = 200),
                ActionParamSpec("latitude", ParamType.DOUBLE, required = true),
                ActionParamSpec("longitude", ParamType.DOUBLE, required = true)
            )
        ),
        ActionDefinition(
            id = ActionId.CREATE_ROUTINE,
            title = "Create automation routine",
            description = "Save a local routine with explicit trigger and approval policy.",
            riskLevel = ActionRiskLevel.MEDIUM,
            params = listOf(
                ActionParamSpec("name", ParamType.STRING, required = true, maxLength = 100),
                ActionParamSpec("trigger_type", ParamType.STRING, required = true, maxLength = 40),
                ActionParamSpec("schedule", ParamType.STRING, required = false, maxLength = 60),
                ActionParamSpec("target_action", ParamType.STRING, required = true, maxLength = 60)
            )
        ),
        ActionDefinition(
            id = ActionId.SEND_SMS_HANDOFF,
            title = "Send SMS (native review)",
            description = "Open native SMS app populated with recipient and message after explicit confirmation.",
            riskLevel = ActionRiskLevel.HIGH,
            params = listOf(
                ActionParamSpec("phone_number", ParamType.PHONE, required = true, maxLength = 32),
                ActionParamSpec("body", ParamType.STRING, required = true, maxLength = 600)
            )
        ),
        ActionDefinition(
            id = ActionId.PLACE_CALL_HANDOFF,
            title = "Place call (dialer handoff)",
            description = "Open the phone dialer populated with the confirmed number.",
            riskLevel = ActionRiskLevel.HIGH,
            params = listOf(
                ActionParamSpec("phone_number", ParamType.PHONE, required = true, maxLength = 32),
                ActionParamSpec("contact_name", ParamType.STRING, required = false, maxLength = 100)
            )
        ),
        ActionDefinition(
            id = ActionId.SHARE_LOCATION,
            title = "Share current location",
            description = "Transmit your current coordinates via Android's share sheet after confirmation.",
            riskLevel = ActionRiskLevel.HIGH,
            params = listOf(
                ActionParamSpec("note", ParamType.STRING, required = false, maxLength = 200)
            ),
            requiredPermissions = listOf(Manifest.permission.ACCESS_COARSE_LOCATION)
        ),
        ActionDefinition(
            id = ActionId.DELETE_CALENDAR_EVENT,
            title = "Delete calendar event",
            description = "Permanently delete a calendar event from your calendar.",
            riskLevel = ActionRiskLevel.HIGH,
            params = listOf(
                ActionParamSpec("event_id", ParamType.LONG, required = true),
                ActionParamSpec("title", ParamType.STRING, required = false, maxLength = 160)
            ),
            requiredPermissions = listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR)
        ),
        ActionDefinition(
            id = ActionId.ADD_CALL_BLOCK_RULE,
            title = "Add call screening rule",
            description = "Add a phone number to your call screening block or allow list.",
            riskLevel = ActionRiskLevel.HIGH,
            params = listOf(
                ActionParamSpec("phone_number", ParamType.PHONE, required = true, maxLength = 32),
                ActionParamSpec("rule_type", ParamType.STRING, required = true, maxLength = 16),
                ActionParamSpec("label", ParamType.STRING, required = false, maxLength = 100)
            )
        ),
        ActionDefinition(
            id = ActionId.CLEAR_ALL_DATA,
            title = "Delete local assistant data",
            description = "Clear stored chat, memories, action audit logs, and local caches.",
            riskLevel = ActionRiskLevel.HIGH
        )
    ).associateBy { it.id }

    fun get(id: ActionId): ActionDefinition = requireNotNull(definitions[id]) {
        "Unregistered action id: $id"
    }

    fun getOrNull(id: ActionId): ActionDefinition? = definitions[id]

    fun allDefinitions(): List<ActionDefinition> = definitions.values.toList()
}
