package com.example.integrations.telephony

import com.example.data.local.CallRuleEntity

enum class ScreeningDecision {
    ALLOW,
    SILENCE,
    BLOCK
}

data class ScreeningEvaluation(
    val decision: ScreeningDecision,
    val reason: String
)

/**
 * Pure, deterministic, sub-millisecond call screening engine.
 * NEVER executes LLM inference inside CallScreeningService.onScreenCall().
 */
object CallScreeningRulesEngine {

    fun normalizeNumber(raw: String): String {
        val digits = raw.filter { it.isDigit() || it == '+' }
        return if (digits.length > 10 && digits.startsWith("+")) {
            digits
        } else {
            digits.takeLast(10)
        }
    }

    fun evaluate(
        incomingNumber: String?,
        rules: List<CallRuleEntity>,
        verificationFailed: Boolean,
        silenceFailedVerification: Boolean,
        blockUnknownCallers: Boolean
    ): ScreeningEvaluation {
        val raw = incomingNumber?.trim().orEmpty()
        if (raw.isEmpty()) {
            return if (blockUnknownCallers) {
                ScreeningEvaluation(ScreeningDecision.SILENCE, "Hidden/unknown caller silenced by user rule.")
            } else {
                ScreeningEvaluation(ScreeningDecision.ALLOW, "No number presented; allowed by default.")
            }
        }

        val normalized = normalizeNumber(raw)
        val matchedRule = rules.firstOrNull { rule ->
            val ruleNorm = normalizeNumber(rule.normalizedNumber)
            ruleNorm.isNotEmpty() && (
                ruleNorm == normalized ||
                    (ruleNorm.length >= 7 && normalized.endsWith(ruleNorm)) ||
                    (normalized.length >= 7 && ruleNorm.endsWith(normalized))
                )
        }

        if (matchedRule != null) {
            return if (matchedRule.ruleType.equals("ALLOW", ignoreCase = true)) {
                ScreeningEvaluation(
                    ScreeningDecision.ALLOW,
                    "Matched allowlist rule (${matchedRule.displayLabel.ifBlank { matchedRule.normalizedNumber }})."
                )
            } else {
                ScreeningEvaluation(
                    ScreeningDecision.BLOCK,
                    "Matched blocklist rule (${matchedRule.displayLabel.ifBlank { matchedRule.normalizedNumber }})."
                )
            }
        }

        if (verificationFailed && silenceFailedVerification) {
            return ScreeningEvaluation(
                ScreeningDecision.SILENCE,
                "Carrier STIR/SHAKEN verification failed; silenced as potential spam."
            )
        }

        if (blockUnknownCallers) {
            return ScreeningEvaluation(
                ScreeningDecision.SILENCE,
                "Unknown caller not in allowlist; silenced per user configuration."
            )
        }

        return ScreeningEvaluation(
            ScreeningDecision.ALLOW,
            "Allowed by default deterministic screening policy."
        )
    }
}
