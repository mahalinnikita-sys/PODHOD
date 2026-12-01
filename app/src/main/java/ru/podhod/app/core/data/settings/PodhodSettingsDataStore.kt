package ru.podhod.app.core.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import ru.podhod.app.core.copy.CopyTone
import ru.podhod.app.core.copy.EmotionFrequencyPolicy
import ru.podhod.app.core.copy.MessageFrequency
import ru.podhod.app.core.design.PodhodThemeOption
import ru.podhod.app.core.timer.RestSignalSettings
import ru.podhod.app.core.timer.RestSignalMode
import ru.podhod.app.core.timer.RestVibrationIntensity

private val Context.podhodPreferences: DataStore<Preferences> by preferencesDataStore(name = "podhod_settings")

/** Stores user preferences separately from the workout database. */
class PodhodSettingsDataStore(context: Context) {
    private val store = context.applicationContext.podhodPreferences

    val theme: Flow<PodhodThemeOption> = store.data.map { preferences ->
        PodhodThemeOption.fromStorageKey(preferences[THEME_KEY])
    }

    val backgroundRestNotificationsEnabled: Flow<Boolean> = store.data.map { preferences ->
        preferences[BACKGROUND_REST_NOTIFICATIONS_KEY] ?: true
    }

    val defaultRestSeconds: Flow<Int> = store.data.map { it[DEFAULT_REST_KEY] ?: 0 }
    val restSignal: Flow<RestSignalSettings> = store.data.map {
        RestSignalSettings(
            RestSignalMode.fromStorage(it[REST_SIGNAL_MODE_KEY], it[REST_VIBRATION_KEY] ?: true),
            RestVibrationIntensity.fromStorage(it[REST_INTENSITY_KEY]),
        )
    }

    suspend fun setDefaultRestSeconds(seconds: Int) {
        require(seconds in 0..3_600)
        store.edit { it[DEFAULT_REST_KEY] = seconds }
    }

    suspend fun setRestSignalMode(mode: RestSignalMode) {
        store.edit { it[REST_SIGNAL_MODE_KEY] = mode.name }
    }

    suspend fun setRestVibrationIntensity(intensity: RestVibrationIntensity) {
        store.edit { it[REST_INTENSITY_KEY] = intensity.name }
    }

    val copyTone: Flow<CopyTone> = store.data.map { preferences -> CopyTone.fromStorageKey(preferences[COPY_TONE_KEY]) }

    val messageFrequency: Flow<MessageFrequency> = store.data.map { preferences ->
        MessageFrequency.fromStorageKey(preferences[MESSAGE_FREQUENCY_KEY])
    }

    suspend fun setTheme(theme: PodhodThemeOption) {
        store.edit { preferences -> preferences[THEME_KEY] = theme.storageKey }
    }

    suspend fun setBackgroundRestNotificationsEnabled(enabled: Boolean) {
        store.edit { preferences -> preferences[BACKGROUND_REST_NOTIFICATIONS_KEY] = enabled }
    }

    suspend fun setCopyTone(tone: CopyTone) {
        store.edit { preferences -> preferences[COPY_TONE_KEY] = tone.storageKey }
    }

    suspend fun setMessageFrequency(frequency: MessageFrequency) {
        store.edit { preferences -> preferences[MESSAGE_FREQUENCY_KEY] = frequency.storageKey }
    }

    /** Advances a per-tone, per-event phrase cycle without repeating the last variant. */
    suspend fun nextEmotionMessage(event: ru.podhod.app.core.copy.CopyEvent, tone: CopyTone): String {
        val options = ru.podhod.app.core.copy.EmotionMessageCatalog.options(event, tone)
        val variantKey = stringPreferencesKey("copy_variant_${tone.storageKey}_${event.name.lowercase()}")
        var nextIndex = 0
        store.edit { preferences ->
            val previous = preferences[variantKey]?.toIntOrNull()
            nextIndex = if (previous == null || previous !in options.indices) 0 else (previous + 1) % options.size
            preferences[variantKey] = nextIndex.toString()
        }
        return options[nextIndex]
    }

    /** Returns true once per day, or once per week at the rare frequency. */
    suspend fun claimWelcome(date: java.time.LocalDate, frequency: MessageFrequency): Boolean {
        if (frequency == MessageFrequency.OFF) return false
        var claimed = false
        store.edit { preferences ->
            val previous = preferences[LAST_WELCOME_DAY_KEY]?.toLongOrNull()
            val current = date.toEpochDay()
            if (EmotionFrequencyPolicy.shouldShowWelcome(previous, date, frequency)) {
                preferences[LAST_WELCOME_DAY_KEY] = current.toString()
                claimed = true
            }
        }
        return claimed
    }

    /** Replaces only portable preferences; device permission grants are never imported. */
    suspend fun restorePortableSettings(
        theme: PodhodThemeOption,
        backgroundRestNotificationsEnabled: Boolean,
        copyTone: CopyTone = CopyTone.FRIENDLY,
        messageFrequency: MessageFrequency = MessageFrequency.USUAL,
        defaultRestSeconds: Int = 0,
        restVibrationEnabled: Boolean = true,
        restSignalMode: RestSignalMode = RestSignalMode.fromStorage(null, restVibrationEnabled),
        restIntensity: RestVibrationIntensity = RestVibrationIntensity.NORMAL,
    ) {
        store.edit { preferences ->
            preferences[THEME_KEY] = theme.storageKey
            preferences[BACKGROUND_REST_NOTIFICATIONS_KEY] = backgroundRestNotificationsEnabled
            preferences[COPY_TONE_KEY] = copyTone.storageKey
            preferences[MESSAGE_FREQUENCY_KEY] = messageFrequency.storageKey
            preferences[DEFAULT_REST_KEY] = defaultRestSeconds
            preferences[REST_VIBRATION_KEY] = restSignalMode.vibration
            preferences[REST_SIGNAL_MODE_KEY] = restSignalMode.name
            preferences[REST_INTENSITY_KEY] = restIntensity.name
        }
    }

    private companion object {
        val DEFAULT_REST_KEY = intPreferencesKey("default_rest_seconds")
        val REST_VIBRATION_KEY = booleanPreferencesKey("rest_vibration_enabled")
        val REST_SIGNAL_MODE_KEY = stringPreferencesKey("rest_signal_mode")
        val REST_INTENSITY_KEY = stringPreferencesKey("rest_vibration_intensity")
        val THEME_KEY = stringPreferencesKey("appearance_theme")
        val BACKGROUND_REST_NOTIFICATIONS_KEY = booleanPreferencesKey("background_rest_notifications")
        val COPY_TONE_KEY = stringPreferencesKey("copy_tone")
        val MESSAGE_FREQUENCY_KEY = stringPreferencesKey("message_frequency")
        val LAST_WELCOME_DAY_KEY = stringPreferencesKey("last_welcome_day")
    }
}
