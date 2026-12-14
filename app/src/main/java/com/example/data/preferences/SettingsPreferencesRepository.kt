package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.saarthiDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "saarthi_settings"
)

enum class ResponseStyle(val storageKey: String) {
    CONCISE("concise"),
    BALANCED("balanced"),
    DETAILED("detailed");

    companion object {
        fun fromKey(key: String?): ResponseStyle =
            entries.firstOrNull { it.storageKey == key } ?: BALANCED
    }
}

data class UserProfile(
    val preferredName: String = "",
    val fullName: String = "",
    val preferredFormOfAddress: String = "",
    val profileImagePath: String = ""
) {
    /**
     * Returns the display name used in greetings, honoring preferred form of address if set.
     * Returns empty string when no preferred name is saved so callers fall back to a neutral greeting.
     */
    val greetingDisplayName: String
        get() {
            val cleanName = preferredName.trim()
            if (cleanName.isEmpty()) return ""
            val cleanAddress = preferredFormOfAddress.trim()
            return if (cleanAddress.isNotEmpty()) "$cleanAddress $cleanName" else cleanName
        }
}

data class PersonalizationSettings(
    val assistantDisplayName: String = DEFAULT_ASSISTANT_NAME,
    val responseStyle: ResponseStyle = ResponseStyle.BALANCED,
    val greetingPersonalizationEnabled: Boolean = true,
    val identitySuggestionEnabled: Boolean = false
) {
    val effectiveAssistantName: String
        get() = assistantDisplayName.trim().ifEmpty { DEFAULT_ASSISTANT_NAME }

    companion object {
        const val DEFAULT_ASSISTANT_NAME = "Saarthi"
    }
}

data class SaarthiSettingsState(
    val localMemoryOnly: Boolean = true,
    val autoClearVoiceAudio: Boolean = true,
    val microphoneAccess: Boolean = true,
    val notificationsDigest: Boolean = true,
    val calendarAndReminders: Boolean = true,
    val cloudFallback: Boolean = false,
    val profile: UserProfile = UserProfile(),
    val personalization: PersonalizationSettings = PersonalizationSettings()
)

class SettingsPreferencesRepository(context: Context) {
    private val dataStore = context.applicationContext.saarthiDataStore

    val settingsFlow: Flow<SaarthiSettingsState> = dataStore.data.map { prefs ->
        SaarthiSettingsState(
            localMemoryOnly = prefs[KEY_LOCAL_MEMORY] ?: true,
            autoClearVoiceAudio = prefs[KEY_AUTO_CLEAR_VOICE] ?: true,
            microphoneAccess = prefs[KEY_MICROPHONE] ?: true,
            notificationsDigest = prefs[KEY_NOTIFICATIONS_DIGEST] ?: true,
            calendarAndReminders = prefs[KEY_CALENDAR_REMINDERS] ?: true,
            cloudFallback = prefs[KEY_CLOUD_FALLBACK] ?: false,
            profile = UserProfile(
                preferredName = prefs[KEY_PREFERRED_NAME] ?: "",
                fullName = prefs[KEY_FULL_NAME] ?: "",
                preferredFormOfAddress = prefs[KEY_PREFERRED_ADDRESS] ?: "",
                profileImagePath = prefs[KEY_PROFILE_IMAGE_PATH] ?: ""
            ),
            personalization = PersonalizationSettings(
                assistantDisplayName = prefs[KEY_ASSISTANT_NAME]
                    ?: PersonalizationSettings.DEFAULT_ASSISTANT_NAME,
                responseStyle = ResponseStyle.fromKey(prefs[KEY_RESPONSE_STYLE]),
                greetingPersonalizationEnabled = prefs[KEY_GREETING_PERSONALIZATION] ?: true,
                identitySuggestionEnabled = prefs[KEY_IDENTITY_SUGGESTION] ?: false
            )
        )
    }

    suspend fun isDemoDataCleaned(): Boolean =
        dataStore.data.map { it[KEY_DEMO_DATA_CLEANED_V1] ?: false }.first()

    suspend fun markDemoDataCleaned() {
        dataStore.edit { it[KEY_DEMO_DATA_CLEANED_V1] = true }
    }

    suspend fun setLocalMemoryOnly(enabled: Boolean) {
        dataStore.edit { it[KEY_LOCAL_MEMORY] = enabled }
    }

    suspend fun setAutoClearVoiceAudio(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_CLEAR_VOICE] = enabled }
    }

    suspend fun setMicrophoneAccess(enabled: Boolean) {
        dataStore.edit { it[KEY_MICROPHONE] = enabled }
    }

    suspend fun setNotificationsDigest(enabled: Boolean) {
        dataStore.edit { it[KEY_NOTIFICATIONS_DIGEST] = enabled }
    }

    suspend fun setCalendarAndReminders(enabled: Boolean) {
        dataStore.edit { it[KEY_CALENDAR_REMINDERS] = enabled }
    }

    suspend fun setCloudFallback(enabled: Boolean) {
        dataStore.edit { it[KEY_CLOUD_FALLBACK] = enabled }
    }

    suspend fun updateProfile(
        preferredName: String,
        fullName: String,
        preferredFormOfAddress: String
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_PREFERRED_NAME] = preferredName.trim()
            prefs[KEY_FULL_NAME] = fullName.trim()
            prefs[KEY_PREFERRED_ADDRESS] = preferredFormOfAddress.trim()
        }
    }

    suspend fun setProfileImagePath(path: String) {
        dataStore.edit { it[KEY_PROFILE_IMAGE_PATH] = path }
    }

    suspend fun setAssistantDisplayName(name: String) {
        dataStore.edit {
            it[KEY_ASSISTANT_NAME] = name.trim().ifEmpty { PersonalizationSettings.DEFAULT_ASSISTANT_NAME }
        }
    }

    suspend fun setResponseStyle(style: ResponseStyle) {
        dataStore.edit { it[KEY_RESPONSE_STYLE] = style.storageKey }
    }

    suspend fun setGreetingPersonalizationEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_GREETING_PERSONALIZATION] = enabled }
    }

    suspend fun setIdentitySuggestionEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_IDENTITY_SUGGESTION] = enabled }
    }

    suspend fun resetPersonalization() {
        dataStore.edit { prefs ->
            prefs.remove(KEY_PREFERRED_NAME)
            prefs.remove(KEY_FULL_NAME)
            prefs.remove(KEY_PREFERRED_ADDRESS)
            prefs.remove(KEY_PROFILE_IMAGE_PATH)
            prefs.remove(KEY_ASSISTANT_NAME)
            prefs.remove(KEY_RESPONSE_STYLE)
            prefs[KEY_GREETING_PERSONALIZATION] = true
            prefs[KEY_IDENTITY_SUGGESTION] = false
        }
    }

    companion object {
        private val KEY_LOCAL_MEMORY = booleanPreferencesKey("local_memory_only")
        private val KEY_AUTO_CLEAR_VOICE = booleanPreferencesKey("auto_clear_voice_audio")
        private val KEY_MICROPHONE = booleanPreferencesKey("microphone_access")
        private val KEY_NOTIFICATIONS_DIGEST = booleanPreferencesKey("notifications_digest")
        private val KEY_CALENDAR_REMINDERS = booleanPreferencesKey("calendar_and_reminders")
        private val KEY_CLOUD_FALLBACK = booleanPreferencesKey("cloud_fallback")

        private val KEY_PREFERRED_NAME = stringPreferencesKey("profile_preferred_name")
        private val KEY_FULL_NAME = stringPreferencesKey("profile_full_name")
        private val KEY_PREFERRED_ADDRESS = stringPreferencesKey("profile_preferred_address")
        private val KEY_PROFILE_IMAGE_PATH = stringPreferencesKey("profile_image_path")

        private val KEY_ASSISTANT_NAME = stringPreferencesKey("personalization_assistant_name")
        private val KEY_RESPONSE_STYLE = stringPreferencesKey("personalization_response_style")
        private val KEY_GREETING_PERSONALIZATION = booleanPreferencesKey("personalization_greeting_enabled")
        private val KEY_IDENTITY_SUGGESTION = booleanPreferencesKey("personalization_identity_suggestion")

        private val KEY_DEMO_DATA_CLEANED_V1 = booleanPreferencesKey("demo_data_cleaned_v1")
    }
}
