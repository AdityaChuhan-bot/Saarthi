package com.example.data.profile

import android.content.Context
import android.net.Uri
import android.provider.ContactsContract
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

private const val TAG = "ProfileLocalHelper"

data class IdentitySuggestion(
    val preferredName: String,
    val fullName: String
)

/**
 * Local-only helpers for storing a user-picked profile photo inside internal app storage
 * and reading a single user-selected contact card from the Android Contact Picker.
 */
object ProfileLocalHelper {

    private const val PROFILE_DIR = "profile"
    private const val AVATAR_FILENAME = "avatar_photo.jpg"

    suspend fun saveProfilePhoto(context: Context, sourceUri: Uri): String? =
        withContext(Dispatchers.IO) {
            try {
                val dir = File(context.applicationContext.filesDir, PROFILE_DIR)
                if (!dir.exists()) {
                    dir.mkdirs()
                }
                val destFile = File(dir, AVATAR_FILENAME)
                context.applicationContext.contentResolver.openInputStream(sourceUri)?.use { input ->
                    destFile.outputStream().use { output ->
                        input.copyTo(output)
                    }
                } ?: return@withContext null
                destFile.absolutePath
            } catch (e: Exception) {
                Log.e(TAG, "Failed to save profile photo locally", e)
                null
            }
        }

    suspend fun deleteProfilePhoto(path: String) = withContext(Dispatchers.IO) {
        if (path.isBlank()) return@withContext
        try {
            val file = File(path)
            if (file.exists()) {
                file.delete()
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to delete local profile photo", e)
        }
    }

    /**
     * Reads the display name of the single contact explicitly chosen by the user via
     * ActivityResultContracts.PickContact(). Never scans or enumerates contacts.
     */
    suspend fun readSelectedContactSuggestion(
        context: Context,
        contactUri: Uri
    ): IdentitySuggestion? = withContext(Dispatchers.IO) {
        try {
            val projection = arrayOf(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
            context.applicationContext.contentResolver.query(
                contactUri,
                projection,
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(ContactsContract.Contacts.DISPLAY_NAME_PRIMARY)
                    val full = if (idx >= 0) cursor.getString(idx)?.trim().orEmpty() else ""
                    if (full.isNotEmpty()) {
                        val firstToken = full.split(Regex("\\s+")).firstOrNull().orEmpty()
                        return@withContext IdentitySuggestion(
                            preferredName = firstToken,
                            fullName = full
                        )
                    }
                }
            }
            null
        } catch (e: Exception) {
            Log.w(TAG, "Could not read selected contact display name", e)
            null
        }
    }
}
