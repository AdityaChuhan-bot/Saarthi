package com.example.actions

import androidx.compose.runtime.Immutable
import java.util.UUID

enum class ActionRiskLevel {
    LOW,
    MEDIUM,
    HIGH
}

enum class ActionId(val key: String) {
    // Low-risk local reads & non-sensitive local ops
    SUMMARIZE_NOTIFICATIONS("summarize_notifications"),
    SEARCH_NOTIFICATIONS("search_notifications"),
    READ_TODAY_CALENDAR("read_today_calendar"),
    READ_UPCOMING_CALENDAR("read_upcoming_calendar"),
    SEARCH_CALENDAR("search_calendar"),
    FIND_FREE_SLOTS("find_free_slots"),
    SEARCH_CONTACTS("search_contacts"),
    GET_CURRENT_LOCATION("get_current_location"),
    CALCULATE_DISTANCE("calculate_distance"),
    CREATE_REMINDER("create_reminder"),
    SAVE_MEMORY("save_memory"),
    DAILY_BRIEFING("daily_briefing"),

    // Medium-risk creations, edits, drafts & system handoffs
    CREATE_CALENDAR_EVENT("create_calendar_event"),
    UPDATE_CALENDAR_EVENT("update_calendar_event"),
    PREPARE_SMS_DRAFT("prepare_sms_draft"),
    PREPARE_EMAIL_DRAFT("prepare_email_draft"),
    OPEN_APP("open_app"),
    OPEN_SYSTEM_SETTINGS("open_system_settings"),
    SET_ALARM("set_alarm"),
    SET_TIMER("set_timer"),
    OPEN_NAVIGATION("open_navigation"),
    SHARE_TEXT("share_text"),
    SAVE_LOCATION("save_location"),
    CREATE_ROUTINE("create_routine"),

    // High-risk external communications, location sharing & destructive mutations
    SEND_SMS_HANDOFF("send_sms_handoff"),
    PLACE_CALL_HANDOFF("place_call_handoff"),
    SHARE_LOCATION("share_location"),
    DELETE_CALENDAR_EVENT("delete_calendar_event"),
    ADD_CALL_BLOCK_RULE("add_call_block_rule"),
    CLEAR_ALL_DATA("clear_all_data");

    companion object {
        fun fromKey(key: String?): ActionId? = entries.firstOrNull {
            it.key.equals(key?.trim(), ignoreCase = true)
        }
    }
}

enum class ParamType {
    STRING,
    LONG,
    DOUBLE,
    BOOLEAN,
    PHONE,
    EMAIL
}

@Immutable
data class ActionParamSpec(
    val name: String,
    val type: ParamType = ParamType.STRING,
    val required: Boolean = true,
    val maxLength: Int = 500,
    val description: String = ""
)

@Immutable
data class ActionDefinition(
    val id: ActionId,
    val title: String,
    val description: String,
    val riskLevel: ActionRiskLevel,
    val params: List<ActionParamSpec> = emptyList(),
    val requiredPermissions: List<String> = emptyList(),
    val requiredSpecialAccess: String? = null,
    val requiredRole: String? = null,
    val supportsIntentFallback: Boolean = false
) {
    val requiresExplicitApproval: Boolean
        get() = riskLevel == ActionRiskLevel.HIGH || riskLevel == ActionRiskLevel.MEDIUM
}

@Immutable
data class ActionRequest(
    val requestId: String = UUID.randomUUID().toString(),
    val actionId: ActionId,
    val parameters: Map<String, String> = emptyMap(),
    val rationale: String = "",
    val source: String = "USER_CHAT"
)

@Immutable
data class ActionPlan(
    val planId: String = UUID.randomUUID().toString(),
    val summary: String,
    val requests: List<ActionRequest>,
    val createdAtMillis: Long = System.currentTimeMillis()
)

sealed interface ActionValidationResult {
    data class Valid(val normalizedParams: Map<String, String>) : ActionValidationResult
    data class Invalid(val errors: List<String>) : ActionValidationResult
}

sealed interface ActionResult {
    data class Success(
        val message: String,
        val data: Map<String, String> = emptyMap()
    ) : ActionResult

    data class PermissionRequired(
        val permissions: List<String>,
        val rationale: String
    ) : ActionResult

    data class RoleOrSpecialAccessRequired(
        val accessType: String,
        val rationale: String
    ) : ActionResult

    data class ApprovalRequired(
        val approval: PendingApproval
    ) : ActionResult

    data class Denied(val reason: String) : ActionResult
    data class Failure(val error: String) : ActionResult
}

@Immutable
data class PendingApproval(
    val approvalId: String = UUID.randomUUID().toString(),
    val request: ActionRequest,
    val definition: ActionDefinition,
    val normalizedParameters: Map<String, String>,
    val createdAtMillis: Long = System.currentTimeMillis()
)

enum class CapabilityId(val label: String) {
    LOCAL_AI("Local AI · Gemma 3n"),
    CLOUD_AI("Cloud AI Provider"),
    NOTIFICATIONS("Notification Access"),
    CONTACTS("Contacts"),
    CALENDAR("Calendar"),
    LOCATION("Location"),
    SMS("SMS Assistant"),
    CALL_SCREENING("Call Screening"),
    ASSISTANT_ROLE("Digital Assistant Role"),
    VOICE("Voice (STT / TTS)"),
    AUTOMATION("Reminders & Automation"),
    MEMORY("Personal Memory")
}

enum class CapabilityStatus(val label: String) {
    CONNECTED("Connected"),
    AVAILABLE("Available"),
    PERMISSION_REQUIRED("Permission required"),
    ROLE_REQUIRED("Role required"),
    DISABLED("Disabled"),
    UNSUPPORTED("Unsupported"),
    ERROR("Error")
}

enum class CapabilityPermissionBadge(val label: String) {
    GRANTED("Granted"),
    NOT_GRANTED("Not granted"),
    NEEDS_MANUAL_SETTINGS("Needs manual settings step")
}

@Immutable
data class CapabilityDescriptor(
    val id: CapabilityId,
    val title: String,
    val status: CapabilityStatus,
    val detail: String,
    val actionHint: String = "",
    val permissionBadge: CapabilityPermissionBadge = when (status) {
        CapabilityStatus.CONNECTED -> CapabilityPermissionBadge.GRANTED
        CapabilityStatus.ROLE_REQUIRED -> CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
        CapabilityStatus.PERMISSION_REQUIRED -> CapabilityPermissionBadge.NOT_GRANTED
        CapabilityStatus.AVAILABLE -> CapabilityPermissionBadge.GRANTED
        CapabilityStatus.DISABLED, CapabilityStatus.UNSUPPORTED, CapabilityStatus.ERROR ->
            CapabilityPermissionBadge.NEEDS_MANUAL_SETTINGS
    }
)
