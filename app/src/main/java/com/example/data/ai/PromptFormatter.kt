package com.example.data.ai

import com.example.data.preferences.PersonalizationSettings
import com.example.data.preferences.ResponseStyle
import com.example.data.preferences.UserProfile

/**
 * Formats the prompt sent to the existing local Gemma 3n MediaPipe runtime using
 * the user's saved personalization settings without altering the model or runtime config.
 */
object PromptFormatter {

    fun buildPrompt(
        userMessage: String,
        personalization: PersonalizationSettings,
        profile: UserProfile
    ): String {
        val assistantName = personalization.effectiveAssistantName
        val styleGuidance = when (personalization.responseStyle) {
            ResponseStyle.CONCISE ->
                "Keep your response brief, direct, and concise (2-4 sentences or short bullet points)."
            ResponseStyle.BALANCED ->
                "Provide a clear, balanced, and helpful response."
            ResponseStyle.DETAILED ->
                "Provide a thorough, well-structured, and detailed explanation with clear steps or context."
        }

        val userContext = if (profile.greetingDisplayName.isNotEmpty()) {
            " The user prefers to be addressed as ${profile.greetingDisplayName}."
        } else {
            ""
        }

        return buildString {
            append("You are ")
            append(assistantName)
            append(", a helpful private on-device personal assistant. ")
            append(styleGuidance)
            append(userContext)
            append("\n\nUser: ")
            append(userMessage.trim())
            append("\n")
            append(assistantName)
            append(":")
        }
    }
}
