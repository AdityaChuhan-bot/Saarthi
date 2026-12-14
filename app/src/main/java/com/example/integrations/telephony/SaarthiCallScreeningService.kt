package com.example.integrations.telephony

import android.os.Build
import android.telecom.Call
import android.telecom.CallScreeningService
import android.telecom.Connection
import androidx.annotation.RequiresApi
import com.example.data.local.CallRuleEntity
import com.example.data.local.CallScreeningLogEntity
import com.example.data.local.SaarthiDatabase
import com.example.data.preferences.SettingsPreferencesRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Android CallScreeningService implementation (API 29+).
 * - Responds immediately using fast deterministic in-memory rules (never runs LLM inference in callback).
 * - Never blocks callers without a configured rule.
 * - Logs screening decisions asynchronously to local Room storage.
 */
@RequiresApi(Build.VERSION_CODES.Q)
class SaarthiCallScreeningService : CallScreeningService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var cachedRules: List<CallRuleEntity> = emptyList()

    // Strict safe default: ALLOW every incoming call that does not match a user-configured rule.
    @Volatile
    private var silenceFailedVerification: Boolean = false

    @Volatile
    private var blockUnknownCallers: Boolean = false

    override fun onCreate() {
        super.onCreate()
        val db = SaarthiDatabase.getInstance(applicationContext)
        serviceScope.launch {
            runCatching {
                db.callScreeningDao().observeRules().collect { rules ->
                    cachedRules = rules
                }
            }
        }
        serviceScope.launch {
            runCatching {
                SettingsPreferencesRepository(applicationContext).settingsFlow.collect { settings ->
                    silenceFailedVerification = settings.callScreenSilenceFailedVerification
                    blockUnknownCallers = settings.callScreenBlockUnknown
                }
            }
        }
    }

    override fun onScreenCall(callDetails: Call.Details) {
        val isIncoming = callDetails.callDirection == Call.Details.DIRECTION_INCOMING
        if (!isIncoming) {
            respondToCall(callDetails, CallResponse.Builder().build())
            return
        }

        val incomingNumber = callDetails.handle?.schemeSpecificPart
        val verificationCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            callDetails.callerNumberVerificationStatus
        } else {
            Connection.VERIFICATION_STATUS_NOT_VERIFIED
        }
        val verificationFailed = verificationCode == Connection.VERIFICATION_STATUS_FAILED
        val verificationLabel = when (verificationCode) {
            Connection.VERIFICATION_STATUS_PASSED -> "VERIFIED"
            Connection.VERIFICATION_STATUS_FAILED -> "FAILED"
            else -> "UNVERIFIED"
        }

        val evaluation = CallScreeningRulesEngine.evaluate(
            incomingNumber = incomingNumber,
            rules = cachedRules,
            verificationFailed = verificationFailed,
            silenceFailedVerification = silenceFailedVerification,
            blockUnknownCallers = blockUnknownCallers
        )

        val responseBuilder = CallResponse.Builder()
        when (evaluation.decision) {
            ScreeningDecision.ALLOW -> {
                responseBuilder
                    .setDisallowCall(false)
                    .setRejectCall(false)
                    .setSilenceCall(false)
                    .setSkipCallLog(false)
                    .setSkipNotification(false)
            }
            ScreeningDecision.SILENCE -> {
                responseBuilder
                    .setDisallowCall(false)
                    .setRejectCall(false)
                    .setSilenceCall(true)
                    .setSkipCallLog(false)
                    .setSkipNotification(false)
            }
            ScreeningDecision.BLOCK -> {
                responseBuilder
                    .setDisallowCall(true)
                    .setRejectCall(true)
                    .setSilenceCall(true)
                    .setSkipCallLog(false)
                    .setSkipNotification(false)
            }
        }

        // Always respond immediately within Android's screening deadline
        respondToCall(callDetails, responseBuilder.build())

        // Record screening audit log asynchronously off the binder thread
        serviceScope.launch {
            runCatching {
                SaarthiDatabase.getInstance(applicationContext).callScreeningDao().insertLog(
                    CallScreeningLogEntity(
                        phoneNumber = incomingNumber?.take(32) ?: "Unknown",
                        decision = evaluation.decision.name,
                        reason = evaluation.reason,
                        verificationStatus = verificationLabel,
                        createdAt = System.currentTimeMillis()
                    )
                )
            }
        }
    }

    override fun onDestroy() {
        serviceScope.cancel()
        super.onDestroy()
    }
}
