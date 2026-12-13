package com.example.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.saarthiDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "saarthi_settings"
)

data class SaarthiSettingsState(
    val localMemoryOnly: Boolean = true,
    val autoClearVoiceAudio: Boolean = true,
    val microphoneAccess: Boolean = true,
    val notificationsDigest: Boolean = true,
    val calendarAndReminders: Boolean = true,
    val cloudFallback: Boolean = false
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
            cloudFallback = prefs[KEY_CLOUD_FALLBACK] ?: false
        )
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

    companion object {
        private val KEY_LOCAL_MEMORY = booleanPreferencesKey("local_memory_only")
        private val KEY_AUTO_CLEAR_VOICE = booleanPreferencesKey("auto_clear_voice_audio")
        private val KEY_MICROPHONE = booleanPreferencesKey("microphone_access")
        private val KEY_NOTIFICATIONS_DIGEST = booleanPreferencesKey("notifications_digest")
        private val KEY_CALENDAR_REMINDERS = booleanPreferencesKey("calendar_and_reminders")
        private val KEY_CLOUD_FALLBACK = booleanPreferencesKey("cloud_fallback")
    }
}
