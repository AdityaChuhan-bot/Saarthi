package com.example.integrations.telephony

import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import com.example.actions.PermissionManager
import com.example.data.local.CallRuleEntity
import com.example.data.local.CallScreeningDao
import com.example.data.local.CallScreeningLogEntity
import com.example.integrations.contacts.ContactsIntegration
import kotlinx.coroutines.flow.Flow

/**
 * Supported Android Telephony integration:
 * - Safe ACTION_DIAL call handoff (requires user confirmation, never places silent calls).
 * - Contact-based caller identification.
 * - Deterministic allow/block list management for SaarthiCallScreeningService.
 * - RoleManager.ROLE_CALL_SCREENING request intent.
 */
class TelephonyIntegration(
    private val context: Context,
    private val permissionManager: PermissionManager,
    private val contactsIntegration: ContactsIntegration,
    private val callScreeningDao: CallScreeningDao
) {
    val rules: Flow<List<CallRuleEntity>> = callScreeningDao.observeRules()
    val screeningLogs: Flow<List<CallScreeningLogEntity>> = callScreeningDao.observeLogs()

    fun openDialerHandoff(phoneNumber: String): Pair<Boolean, String> {
        val clean = phoneNumber.trim()
        if (clean.isEmpty()) return false to "Phone number is empty."
        val intent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(clean)}")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) {
            return false to "No phone dialer app is available on this device."
        }
        return try {
            context.startActivity(intent)
            true to "Opened dialer with $clean. Tap Call to place the call."
        } catch (e: Throwable) {
            false to (e.localizedMessage ?: "Failed to open phone dialer.")
        }
    }

    suspend fun identifyCaller(phoneNumber: String): String {
        val contactName = contactsIntegration.lookupCallerNameByNumber(phoneNumber)
        if (!contactName.isNullOrBlank()) return contactName
        return if (permissionManager.hasContactsPermission()) {
            "Unknown caller (not in contacts)"
        } else {
            "Unknown caller (grant READ_CONTACTS for caller ID)"
        }
    }

    suspend fun addRule(phoneNumber: String, ruleType: String, label: String): Long {
        val normalized = CallScreeningRulesEngine.normalizeNumber(phoneNumber)
        val cleanType = if (ruleType.equals("ALLOW", ignoreCase = true)) "ALLOW" else "BLOCK"
        return callScreeningDao.insertRule(
            CallRuleEntity(
                normalizedNumber = normalized.ifEmpty { phoneNumber.trim() },
                displayLabel = label.trim().ifEmpty { phoneNumber.trim() },
                ruleType = cleanType
            )
        )
    }

    suspend fun deleteRule(id: Long) = callScreeningDao.deleteRule(id)

    suspend fun clearLogs() = callScreeningDao.clearLogs()

    fun createCallScreeningRoleIntent(): Intent? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            permissionManager.createRoleRequestIntent(RoleManager.ROLE_CALL_SCREENING)
        } else {
            null
        }
    }
}
