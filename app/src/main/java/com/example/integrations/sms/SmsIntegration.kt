package com.example.integrations.sms

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.integrations.contacts.ContactLookupResult
import com.example.integrations.contacts.ContactsIntegration
import com.example.integrations.contacts.SaarthiContact

sealed interface SmsDraftResolution {
    data class Ready(val phoneNumber: String, val recipientLabel: String, val body: String) : SmsDraftResolution
    data class MultipleMatches(val matches: List<SaarthiContact>) : SmsDraftResolution
    data class MissingPhoneNumber(val contactName: String) : SmsDraftResolution
    data object ContactsPermissionRequired : SmsDraftResolution
    data class NotFound(val query: String) : SmsDraftResolution
}

/**
 * Play-policy-compliant SMS assistant integration.
 * Resolves contacts safely, prepares message drafts, and opens the native SMS app
 * (`ACTION_SENDTO` + `smsto:`) for explicit user review and manual sending.
 * Never requests the default SMS role automatically and never sends messages silently.
 */
class SmsIntegration(
    private val context: Context,
    private val contactsIntegration: ContactsIntegration
) {
    suspend fun resolveRecipient(recipientInput: String, body: String): SmsDraftResolution {
        val trimmed = recipientInput.trim()
        if (trimmed.isEmpty()) return SmsDraftResolution.NotFound("")

        // Direct phone number entered
        if (PHONE_DIRECT_REGEX.matches(trimmed)) {
            return SmsDraftResolution.Ready(
                phoneNumber = trimmed,
                recipientLabel = trimmed,
                body = body.trim()
            )
        }

        // Otherwise resolve against on-device contacts
        return when (val lookup = contactsIntegration.searchContacts(trimmed, limit = 10)) {
            ContactLookupResult.PermissionRequired -> SmsDraftResolution.ContactsPermissionRequired
            is ContactLookupResult.Error -> SmsDraftResolution.NotFound(trimmed)
            is ContactLookupResult.Found -> {
                if (lookup.contacts.isEmpty()) {
                    SmsDraftResolution.NotFound(trimmed)
                } else if (lookup.contacts.size > 1) {
                    val exact = lookup.contacts.filter { it.displayName.equals(trimmed, ignoreCase = true) }
                    if (exact.size == 1 && exact.first().primaryPhone != null) {
                        SmsDraftResolution.Ready(
                            phoneNumber = exact.first().primaryPhone!!,
                            recipientLabel = exact.first().displayName,
                            body = body.trim()
                        )
                    } else {
                        SmsDraftResolution.MultipleMatches(lookup.contacts)
                    }
                } else {
                    val match = lookup.contacts.first()
                    val phone = match.primaryPhone
                    if (phone.isNullOrBlank()) {
                        SmsDraftResolution.MissingPhoneNumber(match.displayName)
                    } else {
                        SmsDraftResolution.Ready(
                            phoneNumber = phone,
                            recipientLabel = match.displayName,
                            body = body.trim()
                        )
                    }
                }
            }
        }
    }

    /**
     * Opens the user's native SMS application populated with recipient and message body.
     * Requires zero SMS permissions; user always reviews and taps Send manually.
     */
    fun openNativeSmsComposer(phoneNumber: String, body: String): Pair<Boolean, String> {
        val dialable = sanitizeSmsRecipientNumber(phoneNumber)
        if (dialable.isEmpty()) return false to "Recipient phone number is empty or invalid."
        val uri = Uri.parse("smsto:$dialable")
        val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
            putExtra("sms_body", body.trim())
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        if (intent.resolveActivity(context.packageManager) == null) {
            return false to "No native SMS app was found on this device."
        }
        return try {
            context.startActivity(intent)
            true to "Opened native SMS app pre-filled for $dialable. Review and tap Send manually."
        } catch (e: Throwable) {
            false to (e.localizedMessage ?: "Failed to open SMS app.")
        }
    }

    companion object {
        private val PHONE_DIRECT_REGEX = Regex("^[+]?[0-9\\s\\-().]{5,24}$")

        /**
         * Strips formatting spaces, dashes, and parentheses while keeping digits and an optional
         * leading '+' so native SMS apps (e.g., Google Messages) never show URL-encoded `%2B`.
         */
        fun sanitizeSmsRecipientNumber(raw: String): String {
            val trimmed = raw.trim()
            val hasLeadingPlus = trimmed.startsWith("+")
            val digitsOnly = trimmed.filter { it.isDigit() }
            if (digitsOnly.isEmpty()) return ""
            return if (hasLeadingPlus) "+$digitsOnly" else digitsOnly
        }
    }
}
