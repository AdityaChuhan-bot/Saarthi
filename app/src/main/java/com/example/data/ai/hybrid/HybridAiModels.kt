package com.example.data.ai.hybrid

import androidx.compose.runtime.Immutable
import com.example.data.preferences.SaarthiSettingsState

enum class InferenceSource(val storageKey: String, val badgeLabel: String) {
    LOCAL("LOCAL", "Local · Gemma 3n"),
    CLOUD("CLOUD", "Cloud AI");

    companion object {
        fun fromKey(key: String?): InferenceSource =
            entries.firstOrNull { it.storageKey.equals(key, ignoreCase = true) } ?: LOCAL
    }
}

@Immutable
data class ModelCapability(
    val engineId: String,
    val displayName: String,
    val isLocal: Boolean,
    val maxContextChars: Int,
    val supportsOffline: Boolean,
    val supportsPrivateContextByDefault: Boolean
)

object ModelCapabilityRegistry {
    val localGemma3n = ModelCapability(
        engineId = "gemma-3n-e2b-it-int4",
        displayName = "Gemma 3n E2B (int4)",
        isLocal = true,
        maxContextChars = 4_000,
        supportsOffline = true,
        supportsPrivateContextByDefault = true
    )

    fun cloudCapability(providerName: String, modelName: String): ModelCapability = ModelCapability(
        engineId = modelName.ifBlank { "cloud-model" },
        displayName = "$providerName ($modelName)",
        isLocal = false,
        maxContextChars = 32_000,
        supportsOffline = false,
        supportsPrivateContextByDefault = false
    )
}

@Immutable
data class AiRouteDecision(
    val target: InferenceSource,
    val reason: String,
    val allowCloudFallback: Boolean,
    val includePrivateContext: Boolean
)

/**
 * Local-first hybrid AI routing policy.
 * - Defaults to LOCAL Gemma 3n for normal chat, personal info, notifications, offline & sensitive context.
 * - Routes to CLOUD only when:
 *   1. Local-only mode is OFF,
 *   2. Cloud AI is explicitly enabled AND configured with a Keystore API key,
 *   3. The prompt requests cloud/deep reasoning or exceeds local context limits, AND
 *   4. Sensitive/private context is never sent unless the user explicitly granted cloud context consent.
 */
object AiRoutingPolicy {

    private val CLOUD_ESCALATION_MARKERS = listOf(
        "use cloud", "ask cloud", "deep analysis", "detailed research",
        "analyze this document", "long document"
    )
    private val PRIVATE_CONTEXT_MARKERS = listOf(
        "my notification", "my contact", "my calendar", "my location",
        "my reminder", "my message", "my call", "my schedule", "sms"
    )

    fun decide(
        prompt: String,
        settings: SaarthiSettingsState,
        isLocalModelLoaded: Boolean,
        isCloudConfigured: Boolean,
        forceCloud: Boolean = false
    ): AiRouteDecision {
        val lowered = prompt.lowercase()
        val involvesPrivateData = PRIVATE_CONTEXT_MARKERS.any { lowered.contains(it) }

        if (settings.localOnlyMode || !settings.cloudFallback || !isCloudConfigured) {
            return AiRouteDecision(
                target = InferenceSource.LOCAL,
                reason = if (settings.localOnlyMode) "Local-only mode is active." else "Local Gemma 3n is the primary engine.",
                allowCloudFallback = false,
                includePrivateContext = true
            )
        }

        // Never route sensitive personal device data to cloud without explicit user consent
        if (involvesPrivateData && !settings.cloudSharePrivateContext) {
            return AiRouteDecision(
                target = InferenceSource.LOCAL,
                reason = "Kept on-device to protect personal context (cloud context sharing is off).",
                allowCloudFallback = false,
                includePrivateContext = true
            )
        }

        val exceedsLocalBudget = prompt.length > ModelCapabilityRegistry.localGemma3n.maxContextChars
        val explicitlyRequestsCloud = forceCloud || CLOUD_ESCALATION_MARKERS.any { lowered.contains(it) }

        if (explicitlyRequestsCloud || exceedsLocalBudget || !isLocalModelLoaded) {
            return AiRouteDecision(
                target = InferenceSource.CLOUD,
                reason = when {
                    !isLocalModelLoaded -> "Local Gemma model unavailable; using configured cloud provider."
                    exceedsLocalBudget -> "Input exceeds local context budget; routed to cloud provider."
                    else -> "Explicitly routed to configured cloud provider."
                },
                allowCloudFallback = false,
                includePrivateContext = settings.cloudSharePrivateContext
            )
        }

        return AiRouteDecision(
            target = InferenceSource.LOCAL,
            reason = "Primary local Gemma 3n selected.",
            allowCloudFallback = true,
            includePrivateContext = true
        )
    }
}
