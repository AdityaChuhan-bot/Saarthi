package com.example.data.preferences

import android.content.Context
import androidx.compose.runtime.Immutable
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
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

enum class CloudProviderType(val storageKey: String, val displayName: String, val defaultEndpoint: String, val defaultModel: String) {
    OPENAI_COMPATIBLE(
        storageKey = "openai_compatible",
        displayName = "OpenAI-Compatible",
        defaultEndpoint = "https://api.openai.com/v1/chat/completions",
        defaultModel = "gpt-4o-mini"
    ),
    GEMINI_REST(
        storageKey = "gemini_rest",
        displayName = "Gemini REST",
        defaultEndpoint = "https://generativelanguage.googleapis.com/v1beta/models/gemini-2.5-flash:generateContent",
        defaultModel = "gemini-2.5-flash"
    );

    companion object {
        fun fromKey(key: String?): CloudProviderType =
            entries.firstOrNull { it.storageKey == key } ?: OPENAI_COMPATIBLE
    }
}

@Immutable
data class UserProfile(
    val preferredName: String = "",
    val fullName: String = "",
    val preferredFormOfAddress: String = "",
    val profileImagePath: String = ""
) {
    val greetingDisplayName: String
        get() {
            val cleanName = preferredName.trim()
            if (cleanName.isEmpty()) return ""
            val cleanAddress = preferredFormOfAddress.trim()
            return if (cleanAddress.isNotEmpty()) "$cleanAddress $cleanName" else cleanName
        }
}

@Immutable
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

@Immutable
data class SaarthiSettingsState(
    val localMemoryOnly: Boolean = true,
    val autoClearVoiceAudio: Boolean = true,
    val microphoneAccess: Boolean = true,
    val notificationsDigest: Boolean = true,
    val calendarAndReminders: Boolean = true,
    val cloudFallback: Boolean = false,
    val localOnlyMode: Boolean = true,
    val cloudProviderType: CloudProviderType = CloudProviderType.OPENAI_COMPATIBLE,
    val cloudProviderName: String = CloudProviderType.OPENAI_COMPATIBLE.displayName,
    val cloudProviderEndpoint: String = CloudProviderType.OPENAI_COMPATIBLE.defaultEndpoint,
    val cloudModelName: String = CloudProviderType.OPENAI_COMPATIBLE.defaultModel,
    val cloudSharePrivateContext: Boolean = false,
    val memoryEnabled: Boolean = true,
    val memoryRetentionDays: Int = 90,
    val notificationRetentionDays: Int = 14,
    val voiceSpokenResponses: Boolean = false,
    val voiceLanguageTag: String = "",
    val voiceHistoryEnabled: Boolean = true,
    val callScreenSilenceFailedVerification: Boolean = false,
    val callScreenBlockUnknown: Boolean = false,
    val dailyBriefingEnabled: Boolean = false,
    val morningBriefingHour: Int = 8,
    val eveningSummaryHour: Int = 20,
    val placesProviderEndpoint: String = "",
    val profile: UserProfile = UserProfile(),
    val personalization: PersonalizationSettings = PersonalizationSettings()
)

class SettingsPreferencesRepository(context: Context) {
    private val dataStore = context.applicationContext.saarthiDataStore

    val settingsFlow: Flow<SaarthiSettingsState> = dataStore.data.map { prefs ->
        val providerType = CloudProviderType.fromKey(prefs[KEY_CLOUD_PROVIDER_TYPE])
        SaarthiSettingsState(
            localMemoryOnly = prefs[KEY_LOCAL_MEMORY] ?: true,
            autoClearVoiceAudio = prefs[KEY_AUTO_CLEAR_VOICE] ?: true,
            microphoneAccess = prefs[KEY_MICROPHONE] ?: true,
            notificationsDigest = prefs[KEY_NOTIFICATIONS_DIGEST] ?: true,
            calendarAndReminders = prefs[KEY_CALENDAR_REMINDERS] ?: true,
            cloudFallback = prefs[KEY_CLOUD_FALLBACK] ?: false,
            localOnlyMode = prefs[KEY_LOCAL_ONLY_MODE] ?: true,
            cloudProviderType = providerType,
            cloudProviderName = prefs[KEY_CLOUD_PROVIDER_NAME]?.takeIf { it.isNotBlank() } ?: providerType.displayName,
            cloudProviderEndpoint = prefs[KEY_CLOUD_PROVIDER_ENDPOINT] ?: providerType.defaultEndpoint,
            cloudModelName = prefs[KEY_CLOUD_MODEL_NAME] ?: providerType.defaultModel,
            cloudSharePrivateContext = prefs[KEY_CLOUD_SHARE_PRIVATE_CONTEXT] ?: false,
            memoryEnabled = prefs[KEY_MEMORY_ENABLED] ?: true,
            memoryRetentionDays = (prefs[KEY_MEMORY_RETENTION_DAYS] ?: 90).coerceIn(7, 365),
            notificationRetentionDays = (prefs[KEY_NOTIFICATION_RETENTION_DAYS] ?: 14).coerceIn(1, 90),
            voiceSpokenResponses = prefs[KEY_VOICE_SPOKEN_RESPONSES] ?: false,
            voiceLanguageTag = prefs[KEY_VOICE_LANGUAGE_TAG] ?: "",
            voiceHistoryEnabled = prefs[KEY_VOICE_HISTORY_ENABLED] ?: true,
            callScreenSilenceFailedVerification = prefs[KEY_CALL_SILENCE_FAILED] ?: false,
            callScreenBlockUnknown = prefs[KEY_CALL_BLOCK_UNKNOWN] ?: false,
            dailyBriefingEnabled = prefs[KEY_DAILY_BRIEFING_ENABLED] ?: false,
            morningBriefingHour = (prefs[KEY_MORNING_BRIEFING_HOUR] ?: 8).coerceIn(5, 11),
            eveningSummaryHour = (prefs[KEY_EVENING_SUMMARY_HOUR] ?: 20).coerceIn(17, 23),
            placesProviderEndpoint = prefs[KEY_PLACES_ENDPOINT] ?: "",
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
        dataStore.edit { prefs ->
            prefs[KEY_CLOUD_FALLBACK] = enabled
            if (enabled) {
                prefs[KEY_LOCAL_ONLY_MODE] = false
            }
        }
    }

    suspend fun setLocalOnlyMode(enabled: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_LOCAL_ONLY_MODE] = enabled
            if (enabled) {
                prefs[KEY_CLOUD_FALLBACK] = false
                prefs[KEY_CLOUD_SHARE_PRIVATE_CONTEXT] = false
            }
        }
    }

    suspend fun updateCloudProviderConfig(
        providerType: CloudProviderType,
        endpoint: String,
        modelName: String
    ) {
        dataStore.edit { prefs ->
            prefs[KEY_CLOUD_PROVIDER_TYPE] = providerType.storageKey
            prefs[KEY_CLOUD_PROVIDER_NAME] = providerType.displayName
            prefs[KEY_CLOUD_PROVIDER_ENDPOINT] = endpoint.trim().ifEmpty { providerType.defaultEndpoint }
            prefs[KEY_CLOUD_MODEL_NAME] = modelName.trim().ifEmpty { providerType.defaultModel }
        }
    }

    suspend fun setCloudSharePrivateContext(enabled: Boolean) {
        dataStore.edit { it[KEY_CLOUD_SHARE_PRIVATE_CONTEXT] = enabled }
    }

    suspend fun setMemoryEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_MEMORY_ENABLED] = enabled }
    }

    suspend fun setMemoryRetentionDays(days: Int) {
        dataStore.edit { it[KEY_MEMORY_RETENTION_DAYS] = days.coerceIn(7, 365) }
    }

    suspend fun setNotificationRetentionDays(days: Int) {
        dataStore.edit { it[KEY_NOTIFICATION_RETENTION_DAYS] = days.coerceIn(1, 90) }
    }

    suspend fun setVoiceSpokenResponses(enabled: Boolean) {
        dataStore.edit { it[KEY_VOICE_SPOKEN_RESPONSES] = enabled }
    }

    suspend fun setVoiceLanguageTag(tag: String) {
        dataStore.edit { it[KEY_VOICE_LANGUAGE_TAG] = tag.trim() }
    }

    suspend fun setVoiceHistoryEnabled(enabled: Boolean) {
        dataStore.edit { it[KEY_VOICE_HISTORY_ENABLED] = enabled }
    }

    suspend fun setCallScreeningOptions(silenceFailedVerification: Boolean, blockUnknown: Boolean) {
        dataStore.edit { prefs ->
            prefs[KEY_CALL_SILENCE_FAILED] = silenceFailedVerification
            prefs[KEY_CALL_BLOCK_UNKNOWN] = blockUnknown
        }
    }

    suspend fun setDailyBriefingConfig(enabled: Boolean, morningHour: Int = 8, eveningHour: Int = 20) {
        dataStore.edit { prefs ->
            prefs[KEY_DAILY_BRIEFING_ENABLED] = enabled
            prefs[KEY_MORNING_BRIEFING_HOUR] = morningHour.coerceIn(5, 11)
            prefs[KEY_EVENING_SUMMARY_HOUR] = eveningHour.coerceIn(17, 23)
        }
    }

    suspend fun setPlacesProviderEndpoint(endpoint: String) {
        dataStore.edit { it[KEY_PLACES_ENDPOINT] = endpoint.trim() }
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
        private val KEY_LOCAL_ONLY_MODE = booleanPreferencesKey("local_only_mode")
        private val KEY_CLOUD_PROVIDER_TYPE = stringPreferencesKey("cloud_provider_type")
        private val KEY_CLOUD_PROVIDER_NAME = stringPreferencesKey("cloud_provider_name")
        private val KEY_CLOUD_PROVIDER_ENDPOINT = stringPreferencesKey("cloud_provider_endpoint")
        private val KEY_CLOUD_MODEL_NAME = stringPreferencesKey("cloud_model_name")
        private val KEY_CLOUD_SHARE_PRIVATE_CONTEXT = booleanPreferencesKey("cloud_share_private_context")
        private val KEY_MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        private val KEY_MEMORY_RETENTION_DAYS = intPreferencesKey("memory_retention_days")
        private val KEY_NOTIFICATION_RETENTION_DAYS = intPreferencesKey("notification_retention_days")
        private val KEY_VOICE_SPOKEN_RESPONSES = booleanPreferencesKey("voice_spoken_responses")
        private val KEY_VOICE_LANGUAGE_TAG = stringPreferencesKey("voice_language_tag")
        private val KEY_VOICE_HISTORY_ENABLED = booleanPreferencesKey("voice_history_enabled")
        private val KEY_CALL_SILENCE_FAILED = booleanPreferencesKey("call_screen_silence_failed")
        private val KEY_CALL_BLOCK_UNKNOWN = booleanPreferencesKey("call_screen_block_unknown")
        private val KEY_DAILY_BRIEFING_ENABLED = booleanPreferencesKey("daily_briefing_enabled")
        private val KEY_MORNING_BRIEFING_HOUR = intPreferencesKey("morning_briefing_hour")
        private val KEY_EVENING_SUMMARY_HOUR = intPreferencesKey("evening_summary_hour")
        private val KEY_PLACES_ENDPOINT = stringPreferencesKey("places_provider_endpoint")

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
