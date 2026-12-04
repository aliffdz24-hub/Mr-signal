package com.example.data.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.BuildConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mr_signal_settings"
)

data class AppSettings(
    val apiKey: String = defaultApiKeyFromBuildConfig(),
    val baseUrl: String = DEFAULT_BASE_URL,
    val model: String = DEFAULT_MODEL,
    val telegramBotToken: String = defaultTelegramTokenFromBuildConfig(),
    val telegramSyncEnabled: Boolean = false,
    val fvgOverlayEnabled: Boolean = true,
    val useLocalEnginePrimary: Boolean = true,
    val useAiConfirmation: Boolean = false,
    val telegramLastUpdateId: Long = 0L,
    val mediaProjectionGrantedOnce: Boolean = false
) {
    companion object {
        const val DEFAULT_BASE_URL = "https://api.fortytwo.network/v1"
        const val DEFAULT_MODEL = "deepseek/deepseek-v4.1-flash-1017:free"

        fun defaultApiKeyFromBuildConfig(): String {
            val raw = runCatching { BuildConfig.FORTYTWO_API_KEY }.getOrDefault("")
            return if (raw.isBlank() || raw.startsWith("YOUR_")) "" else raw
        }

        fun defaultTelegramTokenFromBuildConfig(): String {
            val raw = runCatching { BuildConfig.TELEGRAM_BOT_TOKEN }.getOrDefault("")
            return if (raw.isBlank() || raw.startsWith("YOUR_")) "" else raw
        }
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val API_KEY = stringPreferencesKey("api_key")
        val BASE_URL = stringPreferencesKey("base_url")
        val MODEL = stringPreferencesKey("model")
        val TELEGRAM_TOKEN = stringPreferencesKey("telegram_bot_token")
        val TELEGRAM_SYNC_ENABLED = booleanPreferencesKey("telegram_sync_enabled")
        val FVG_OVERLAY_ENABLED = booleanPreferencesKey("fvg_overlay_enabled")
        val USE_LOCAL_ENGINE_PRIMARY = booleanPreferencesKey("use_local_engine_primary")
        val USE_AI_CONFIRMATION = booleanPreferencesKey("use_ai_confirmation")
        val TELEGRAM_LAST_UPDATE_ID = longPreferencesKey("telegram_last_update_id")
        val MEDIA_PROJECTION_GRANTED_ONCE = booleanPreferencesKey("media_projection_granted_once")
    }

    val settingsFlow: Flow<AppSettings> = context.settingsDataStore.data.map { prefs ->
        AppSettings(
            apiKey = prefs[Keys.API_KEY] ?: AppSettings.defaultApiKeyFromBuildConfig(),
            baseUrl = prefs[Keys.BASE_URL]?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_BASE_URL,
            model = prefs[Keys.MODEL]?.takeIf { it.isNotBlank() }
                ?: AppSettings.DEFAULT_MODEL,
            telegramBotToken = prefs[Keys.TELEGRAM_TOKEN]
                ?: AppSettings.defaultTelegramTokenFromBuildConfig(),
            telegramSyncEnabled = prefs[Keys.TELEGRAM_SYNC_ENABLED] ?: false,
            fvgOverlayEnabled = prefs[Keys.FVG_OVERLAY_ENABLED] ?: true,
            useLocalEnginePrimary = prefs[Keys.USE_LOCAL_ENGINE_PRIMARY] ?: true,
            useAiConfirmation = prefs[Keys.USE_AI_CONFIRMATION] ?: false,
            telegramLastUpdateId = prefs[Keys.TELEGRAM_LAST_UPDATE_ID] ?: 0L,
            mediaProjectionGrantedOnce = prefs[Keys.MEDIA_PROJECTION_GRANTED_ONCE] ?: false
        )
    }

    suspend fun getCurrentSettings(): AppSettings = settingsFlow.first()

    suspend fun saveConfig(
        apiKey: String,
        baseUrl: String,
        model: String,
        telegramBotToken: String
    ) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.API_KEY] = apiKey.trim()
            prefs[Keys.BASE_URL] = baseUrl.trim().ifBlank { AppSettings.DEFAULT_BASE_URL }
            prefs[Keys.MODEL] = model.trim().ifBlank { AppSettings.DEFAULT_MODEL }
            prefs[Keys.TELEGRAM_TOKEN] = telegramBotToken.trim()
        }
    }

    suspend fun setTelegramSyncEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.TELEGRAM_SYNC_ENABLED] = enabled
        }
    }

    suspend fun setFvgOverlayEnabled(enabled: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.FVG_OVERLAY_ENABLED] = enabled
        }
    }

    suspend fun setEnginePreferences(
        useLocalPrimary: Boolean,
        useAiConfirmation: Boolean
    ) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.USE_LOCAL_ENGINE_PRIMARY] = useLocalPrimary
            prefs[Keys.USE_AI_CONFIRMATION] = useAiConfirmation
        }
    }

    suspend fun updateTelegramLastUpdateId(updateId: Long) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.TELEGRAM_LAST_UPDATE_ID] = updateId
        }
    }

    suspend fun setMediaProjectionGrantedOnce(granted: Boolean) {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.MEDIA_PROJECTION_GRANTED_ONCE] = granted
        }
    }

    suspend fun resetModelDefaults() {
        context.settingsDataStore.edit { prefs ->
            prefs[Keys.BASE_URL] = AppSettings.DEFAULT_BASE_URL
            prefs[Keys.MODEL] = AppSettings.DEFAULT_MODEL
        }
    }
}
