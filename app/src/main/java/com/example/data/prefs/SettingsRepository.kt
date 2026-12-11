package com.example.data.prefs

import android.content.Context
import android.content.SharedPreferences
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first

private val Context.tapLogDataStore: DataStore<Preferences> by preferencesDataStore(name = "taplog_settings")

enum class TranscriptionEngine(val label: String) {
    GEMINI_MULTIMODAL("Gemini Multimodal Audio"),
    ON_DEVICE_SPEECH("On-Device SpeechRecognizer")
}

data class AppSettings(
    val geminiApiKey: String = "",
    val engine: TranscriptionEngine = TranscriptionEngine.GEMINI_MULTIMODAL,
    val geminiModel: String = DEFAULT_GEMINI_MODEL,
    val isKeyEncryptedStorage: Boolean = true,
    val dailyReminderEnabled: Boolean = true
) {
    val hasApiKey: Boolean get() = geminiApiKey.isNotBlank()

    companion object {
        const val DEFAULT_GEMINI_MODEL = "gemini-3.1-flash-lite"
        val SUPPORTED_MODELS = listOf(
            "gemini-3.1-flash-lite",
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-3.6-flash",
            "gemini-4-neon",
            "gemini-4-carbon"
        )
        val FALLBACK_MODELS = listOf(
            "gemini-3.5-flash-lite",
            "gemini-3.8-flash",
            "gemini-3.6-flash",
            "gemini-3.1-flash-lite"
        )

        fun isLegacyDeprecatedModel(model: String): Boolean {
            val lower = model.lowercase().removePrefix("models/")
            return lower.startsWith("gemini-2.5") ||
                lower.startsWith("gemini-2.0") ||
                lower.startsWith("gemini-1.") ||
                lower.startsWith("gemini2.5")
        }
    }
}

class SettingsRepository(private val context: Context) {

    private object Keys {
        val ENGINE = stringPreferencesKey("transcription_engine")
        val MODEL = stringPreferencesKey("gemini_model")
        val DAILY_REMINDER_ENABLED = booleanPreferencesKey("daily_reminder_enabled")
        val LAST_DIGEST_NOTIFIED_DAY = stringPreferencesKey("last_digest_notified_day")
    }

    private val encryptedPrefsResult: Pair<SharedPreferences, Boolean> by lazy {
        try {
            val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
            val prefs = EncryptedSharedPreferences.create(
                "taplog_secure_prefs",
                masterKeyAlias,
                context.applicationContext,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
            prefs to true
        } catch (_: Exception) {
            val fallback = context.applicationContext.getSharedPreferences(
                "taplog_fallback_prefs",
                Context.MODE_PRIVATE
            )
            fallback to false
        }
    }

    private val securePrefs: SharedPreferences get() = encryptedPrefsResult.first
    private val isEncrypted: Boolean get() = encryptedPrefsResult.second

    private val apiKeyFlow = MutableStateFlow(
        securePrefs.getString(KEY_GEMINI_API_KEY, "").orEmpty()
    )

    val settingsFlow: Flow<AppSettings> = combine(
        apiKeyFlow,
        context.tapLogDataStore.data
    ) { apiKey, prefs ->
        val engineName = prefs[Keys.ENGINE] ?: TranscriptionEngine.GEMINI_MULTIMODAL.name
        val engine = runCatching { TranscriptionEngine.valueOf(engineName) }
            .getOrDefault(TranscriptionEngine.GEMINI_MULTIMODAL)
        val storedModel = prefs[Keys.MODEL]
        val model = when {
            storedModel.isNullOrBlank() -> AppSettings.DEFAULT_GEMINI_MODEL
            AppSettings.isLegacyDeprecatedModel(storedModel) -> AppSettings.DEFAULT_GEMINI_MODEL
            else -> storedModel
        }
        val dailyReminderEnabled = prefs[Keys.DAILY_REMINDER_ENABLED] ?: true
        AppSettings(
            geminiApiKey = apiKey,
            engine = engine,
            geminiModel = model,
            isKeyEncryptedStorage = isEncrypted,
            dailyReminderEnabled = dailyReminderEnabled
        )
    }

    suspend fun getCurrentSettings(): AppSettings = settingsFlow.first()

    fun saveApiKey(apiKey: String) {
        val cleaned = apiKey.trim()
        securePrefs.edit().putString(KEY_GEMINI_API_KEY, cleaned).apply()
        apiKeyFlow.value = cleaned
    }

    fun clearApiKey() {
        securePrefs.edit().remove(KEY_GEMINI_API_KEY).apply()
        apiKeyFlow.value = ""
    }

    suspend fun setTranscriptionEngine(engine: TranscriptionEngine) {
        context.tapLogDataStore.edit { prefs ->
            prefs[Keys.ENGINE] = engine.name
        }
    }

    suspend fun setGeminiModel(model: String) {
        context.tapLogDataStore.edit { prefs ->
            prefs[Keys.MODEL] = model
        }
    }

    suspend fun setDailyReminderEnabled(enabled: Boolean) {
        context.tapLogDataStore.edit { prefs ->
            prefs[Keys.DAILY_REMINDER_ENABLED] = enabled
        }
    }

    suspend fun getLastDigestNotifiedDay(): String? {
        return context.tapLogDataStore.data.first()[Keys.LAST_DIGEST_NOTIFIED_DAY]
    }

    suspend fun setLastDigestNotifiedDay(dayKey: String) {
        context.tapLogDataStore.edit { prefs ->
            prefs[Keys.LAST_DIGEST_NOTIFIED_DAY] = dayKey
        }
    }

    companion object {
        private const val KEY_GEMINI_API_KEY = "gemini_api_key"
    }
}
