package com.example.integrations.contacts

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import androidx.compose.runtime.Immutable
import com.example.actions.PermissionManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Immutable
data class SaarthiContact(
    val id: Long,
    val displayName: String,
    val phoneNumbers: List<String> = emptyList(),
    val emails: List<String> = emptyList()
) {
    val primaryPhone: String? get() = phoneNumbers.firstOrNull()
    val primaryEmail: String? get() = emails.firstOrNull()
}

sealed interface ContactLookupResult {
    data class Found(val contacts: List<SaarthiContact>) : ContactLookupResult
    data object PermissionRequired : ContactLookupResult
    data class Error(val message: String) : ContactLookupResult
}

/**
 * Privacy-first Android Contacts integration.
 * - Requires explicit READ_CONTACTS permission for query searches.
 * - Supports zero-permission single contact selection via Android's PickContact URI.
 * - Handles duplicate names and missing phone numbers explicitly.
 * - Never uploads contacts automatically.
 */
class ContactsIntegration(
    private val context: Context,
    private val permissionManager: PermissionManager
) {
    suspend fun searchContacts(query: String, limit: Int = 20): ContactLookupResult =
        withContext(Dispatchers.IO) {
            if (!permissionManager.hasContactsPermission()) {
                return@withContext ContactLookupResult.PermissionRequired
            }
            val cleanQuery = query.trim()
            if (cleanQuery.isEmpty()) {
                return@withContext ContactLookupResult.Found(emptyList())
            }

            try {
                val resolver = context.contentResolver
                val contactsById = linkedMapOf<Long, MutableContact>()

                val uri = Uri.withAppendedPath(
                    ContactsContract.Contacts.CONTENT_FILTER_URI,
                    Uri.encode(cleanQuery)
                )
                val projection = arrayOf(
                    ContactsContract.Contacts._ID,
                    ContactsContract.Contacts.DISPLAY_NAME_PRIMARY
                )

                resolver.query(
                    uri,
                    projection,
                    null,
                    null,
                    "${ContactsContract.Contacts.DISPLAY_NAME_PRIMARY} ASC"
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                    val nameCol = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                    while (cursor.moveToNext() && contactsById.size < limit) {
                        if (idCol < 0) continue
                        val id = cursor.getLong(idCol)
                        val name = if (nameCol >= 0) cursor.getString(nameCol)?.trim().orEmpty() else ""
                        if (name.isNotEmpty()) {
                            contactsById.getOrPut(id) { MutableContact(id, name) }
                        }
                    }
                }

                // Populate phone numbers & emails only for the matched contact IDs (never enumerating all contacts)
                for ((contactId, builder) in contactsById) {
                    loadPhoneNumbers(contactId, builder.phones)
                    loadEmails(contactId, builder.emails)
                }

                ContactLookupResult.Found(
                    contactsById.values.map {
                        SaarthiContact(
                            id = it.id,
                            displayName = it.displayName,
                            phoneNumbers = it.phones.toList(),
                            emails = it.emails.toList()
                        )
                    }
                )
            } catch (e: SecurityException) {
                ContactLookupResult.PermissionRequired
            } catch (e: Throwable) {
                ContactLookupResult.Error(e.localizedMessage ?: "Failed to read contacts.")
            }
        }

    /**
     * Reads details for a single user-picked contact URI (PickContact).
     */
    suspend fun readPickedContact(contactUri: Uri): SaarthiContact? = withContext(Dispatchers.IO) {
        try {
            val resolver = context.contentResolver
            var contactId: Long = -1L
            var displayName = ""
            resolver.query(
                contactUri,
                arrayOf(ContactsContract.Contacts._ID, ContactsContract.Contacts.DISPLAY_NAME_PRIMARY),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idIdx = cursor.getColumnIndex(ContactsContract.Contacts._ID)
                    val nameIdx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                    if (idIdx >= 0) contactId = cursor.getLong(idIdx)
                    if (nameIdx >= 0) displayName = cursor.getString(nameIdx)?.trim().orEmpty()
                }
            }
            if (displayName.isEmpty()) return@withContext null

            val phones = linkedSetOf<String>()
            val emails = linkedSetOf<String>()
            if (contactId >= 0L && permissionManager.hasContactsPermission()) {
                loadPhoneNumbers(contactId, phones)
                loadEmails(contactId, emails)
            }
            SaarthiContact(
                id = if (contactId >= 0L) contactId else System.currentTimeMillis(),
                displayName = displayName,
                phoneNumbers = phones.toList(),
                emails = emails.toList()
            )
        } catch (_: Throwable) {
            null
        }
    }

    /**
     * Looks up a contact display name for an incoming phone number if READ_CONTACTS is granted.
     */
    suspend fun lookupCallerNameByNumber(phoneNumber: String): String? = withContext(Dispatchers.IO) {
        if (!permissionManager.hasContactsPermission()) return@withContext null
        val cleaned = phoneNumber.trim()
        if (cleaned.isEmpty()) return@withContext null
        try {
            val lookupUri = Uri.withAppendedPath(
                ContactsContract.PhoneLookup.CONTENT_FILTER_URI,
                Uri.encode(cleaned)
            )
            context.contentResolver.query(
                lookupUri,
                arrayOf(ContactsContract.PhoneLookup.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val col = cursor.getColumnIndex(ContactsContract.PhoneLookup.DISPLAY_NAME)
                    if (col >= 0) return@withContext cursor.getString(col)?.trim()
                }
            }
            null
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadPhoneNumbers(contactId: Long, out: MutableSet<String>) {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Phone.NUMBER),
            "${ContactsContract.CommonDataKinds.Phone.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            null
        )?.use { cursor ->
            val col = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (cursor.moveToNext()) {
                if (col >= 0) {
                    val number = cursor.getString(col)?.trim().orEmpty()
                    if (number.isNotEmpty()) out.add(number)
                }
            }
        }
    }

    private fun loadEmails(contactId: Long, out: MutableSet<String>) {
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Email.CONTENT_URI,
            arrayOf(ContactsContract.CommonDataKinds.Email.ADDRESS),
            "${ContactsContract.CommonDataKinds.Email.CONTACT_ID} = ?",
            arrayOf(contactId.toString()),
            null
        )?.use { cursor ->
            val col = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Email.ADDRESS)
            while (cursor.moveToNext()) {
                if (col >= 0) {
                    val email = cursor.getString(col)?.trim().orEmpty()
                    if (email.isNotEmpty()) out.add(email)
                }
            }
        }
    }

    private data class MutableContact(
        val id: Long,
        val displayName: String,
        val phones: MutableSet<String> = linkedSetOf(),
        val emails: MutableSet<String> = linkedSetOf()
    )
}
