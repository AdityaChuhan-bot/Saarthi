package com.example.actions

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Enforces explicit user approval for HIGH-risk and MEDIUM-risk assistant actions.
 * High-risk actions (SMS handoff, calls, location share, deletion, call block rules)
 * ALWAYS require explicit confirmation and can never be auto-approved.
 */
class ApprovalManager {

    private val _pendingApproval = MutableStateFlow<PendingApproval?>(null)
    val pendingApproval: StateFlow<PendingApproval?> = _pendingApproval.asStateFlow()

    fun requiresApproval(definition: ActionDefinition, autoApproveLowRisk: Boolean = true): Boolean {
        return when (definition.riskLevel) {
            ActionRiskLevel.HIGH -> true
            ActionRiskLevel.MEDIUM -> true
            ActionRiskLevel.LOW -> !autoApproveLowRisk
        }
    }

    fun requestApproval(
        request: ActionRequest,
        definition: ActionDefinition,
        normalizedParams: Map<String, String>
    ): PendingApproval {
        val pending = PendingApproval(
            request = request,
            definition = definition,
            normalizedParameters = normalizedParams
        )
        _pendingApproval.value = pending
        return pending
    }

    fun consumePending(approvalId: String): PendingApproval? {
        val current = _pendingApproval.value ?: return null
        if (current.approvalId != approvalId) return null
        _pendingApproval.value = null
        return current
    }

    fun clearPending() {
        _pendingApproval.value = null
    }
}
