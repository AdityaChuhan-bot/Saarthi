package com.example.data.ai.hybrid

import com.example.data.ai.PromptFormatter
import com.example.data.local.MemoryEntryEntity
import com.example.data.preferences.SaarthiSettingsState

/**
 * Assembles context-enriched prompts while strictly enforcing local vs cloud privacy boundaries.
 * Private memories and device data are NEVER sent to cloud unless explicitly permitted.
 */
object ContextAssembler {

    fun assemblePrompt(
        userMessage: String,
        settings: SaarthiSettingsState,
        memories: List<MemoryEntryEntity>,
        target: InferenceSource,
        includePrivateContext: Boolean
    ): String {
        val basePrompt = PromptFormatter.buildPrompt(
            userMessage = userMessage,
            personalization = settings.personalization,
            profile = if (target == InferenceSource.LOCAL || includePrivateContext) {
                settings.profile
            } else {
                settings.profile.copy(preferredName = "", fullName = "", preferredFormOfAddress = "")
            }
        )

        if (!settings.memoryEnabled || memories.isEmpty()) return basePrompt
        if (target == InferenceSource.CLOUD && !includePrivateContext) return basePrompt

        val memoryBlock = buildString {
            append("\nRelevant local user context (do not invent facts beyond this):\n")
            memories.take(4).forEach { entry ->
                append("- [")
                append(entry.category)
                append("] ")
                append(entry.title)
                append(": ")
                append(entry.content.take(180))
                append("\n")
            }
        }

        val userTurnMarker = "\n\nUser: "
        val idx = basePrompt.indexOf(userTurnMarker)
        return if (idx >= 0) {
            basePrompt.substring(0, idx) + memoryBlock + basePrompt.substring(idx)
        } else {
            memoryBlock + "\n" + basePrompt
        }
    }
}
