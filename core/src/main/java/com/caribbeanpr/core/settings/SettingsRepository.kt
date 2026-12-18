package com.caribbeanpr.core.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

/** Preferencias no sensibles. Las claves y tokens van en SecureStore. */
data class AppSettings(
    val theme: String = "dark",
    val contentLanguage: String = "es-MX",
    val startScreen: String = "home",
    val autoStart: Boolean = false,
    val lastChannelId: Long = 0,
    val autoUpdateHours: Int = 12,
    val speed: Float = 1f,
    val audioLanguage: String = "es",
    val subtitleLanguage: String = "es",
    val subtitlesEnabled: Boolean = false,
    val maxQuality: String = "auto",
    val decoderFallback: Boolean = true,
    val resumePlayback: Boolean = true,
    val reconnectAttempts: Int = 5,
    val userAgent: String = "CaribbeanPR/1.0 (Android)",
    val rpdbEnabled: Boolean = true,
    val disabledAddons: Set<String> = emptySet(),
    val maxStreamSizeGb: Int = 0,
)

object SettingsKeys {
    val THEME = stringPreferencesKey("theme")
    val CONTENT_LANGUAGE = stringPreferencesKey("content_language")
    val START_SCREEN = stringPreferencesKey("start_screen")
    val AUTO_START = booleanPreferencesKey("auto_start")
    val LAST_CHANNEL = longPreferencesKey("last_channel")
    val AUTO_UPDATE_HOURS = intPreferencesKey("auto_update_hours")
    val SPEED = floatPreferencesKey("speed")
    val AUDIO_LANGUAGE = stringPreferencesKey("audio_language")
    val SUBTITLE_LANGUAGE = stringPreferencesKey("subtitle_language")
    val SUBTITLES_ENABLED = booleanPreferencesKey("subtitles_enabled")
    val MAX_QUALITY = stringPreferencesKey("max_quality")
    val DECODER_FALLBACK = booleanPreferencesKey("decoder_fallback")
    val RESUME_PLAYBACK = booleanPreferencesKey("resume_playback")
    val RECONNECT_ATTEMPTS = intPreferencesKey("reconnect_attempts")
    val USER_AGENT = stringPreferencesKey("user_agent")
    val RPDB_ENABLED = booleanPreferencesKey("rpdb_enabled")
    val DISABLED_ADDONS = stringSetPreferencesKey("disabled_addons")
    val MAX_STREAM_SIZE_GB = intPreferencesKey("max_stream_size_gb")
}

class SettingsRepository(private val context: Context) {
    private val defaults = AppSettings()

    val flow: Flow<AppSettings> = context.dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p ->
            AppSettings(
                theme = p[SettingsKeys.THEME] ?: defaults.theme,
                contentLanguage = p[SettingsKeys.CONTENT_LANGUAGE] ?: defaults.contentLanguage,
                startScreen = p[SettingsKeys.START_SCREEN] ?: defaults.startScreen,
                autoStart = p[SettingsKeys.AUTO_START] ?: defaults.autoStart,
                lastChannelId = p[SettingsKeys.LAST_CHANNEL] ?: defaults.lastChannelId,
                autoUpdateHours = p[SettingsKeys.AUTO_UPDATE_HOURS] ?: defaults.autoUpdateHours,
                speed = p[SettingsKeys.SPEED] ?: defaults.speed,
                audioLanguage = p[SettingsKeys.AUDIO_LANGUAGE] ?: defaults.audioLanguage,
                subtitleLanguage = p[SettingsKeys.SUBTITLE_LANGUAGE] ?: defaults.subtitleLanguage,
                subtitlesEnabled = p[SettingsKeys.SUBTITLES_ENABLED] ?: defaults.subtitlesEnabled,
                maxQuality = p[SettingsKeys.MAX_QUALITY] ?: defaults.maxQuality,
                decoderFallback = p[SettingsKeys.DECODER_FALLBACK] ?: defaults.decoderFallback,
                resumePlayback = p[SettingsKeys.RESUME_PLAYBACK] ?: defaults.resumePlayback,
                reconnectAttempts = p[SettingsKeys.RECONNECT_ATTEMPTS] ?: defaults.reconnectAttempts,
                userAgent = p[SettingsKeys.USER_AGENT] ?: defaults.userAgent,
                rpdbEnabled = p[SettingsKeys.RPDB_ENABLED] ?: defaults.rpdbEnabled,
                disabledAddons = p[SettingsKeys.DISABLED_ADDONS] ?: defaults.disabledAddons,
                maxStreamSizeGb = p[SettingsKeys.MAX_STREAM_SIZE_GB] ?: defaults.maxStreamSizeGb,
            )
        }

    suspend fun current(): AppSettings = flow.first()

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.dataStore.edit { it[key] = value }
    }
}
