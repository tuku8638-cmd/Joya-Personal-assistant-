package com.example.data.local

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.model.JoyaMode
import com.example.model.KeyStorageMode
import com.example.model.VoiceEngineType
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.joyaDataStore by preferencesDataStore(name = "joya_settings")

data class JoyaAppSettings(
    val activeMode: JoyaMode = JoyaMode.EVERYDAY,
    val allowCrossProviderFallback: Boolean = false,
    val saveChatHistory: Boolean = true,
    val defaultLanguageTag: String = "hinglish",
    val preferredVoiceEngine: VoiceEngineType = VoiceEngineType.ANDROID_TTS,
    val elevenLabsVoiceId: String = "21m00Tcm4TlvDq8ikWAM",
    val elevenLabsModelId: String = "eleven_multilingual_v2",
    val elevenLabsStorageMode: KeyStorageMode = KeyStorageMode.SESSION_ONLY,
    val speechRate: Float = 1.0f,
    val wakeWordOptIn: Boolean = false,
    val autoSpeakReplies: Boolean = true,
    val keystoreStorageApproved: Boolean = false
)

class JoyaPreferences(context: Context) {
    private val dataStore = context.applicationContext.joyaDataStore

    val settingsFlow: Flow<JoyaAppSettings> = dataStore.data.map { prefs ->
        JoyaAppSettings(
            activeMode = prefs[KEY_ACTIVE_MODE]?.let { runCatching { JoyaMode.valueOf(it) }.getOrNull() }
                ?: JoyaMode.EVERYDAY,
            allowCrossProviderFallback = prefs[KEY_ALLOW_FALLBACK] ?: false,
            saveChatHistory = prefs[KEY_SAVE_HISTORY] ?: true,
            defaultLanguageTag = prefs[KEY_LANGUAGE] ?: "hinglish",
            preferredVoiceEngine = prefs[KEY_VOICE_ENGINE]?.let {
                runCatching { VoiceEngineType.valueOf(it) }.getOrNull()
            } ?: VoiceEngineType.ANDROID_TTS,
            elevenLabsVoiceId = prefs[KEY_EL_VOICE_ID] ?: "21m00Tcm4TlvDq8ikWAM",
            elevenLabsModelId = prefs[KEY_EL_MODEL_ID] ?: "eleven_multilingual_v2",
            elevenLabsStorageMode = prefs[KEY_EL_STORAGE_MODE]?.let {
                runCatching { KeyStorageMode.valueOf(it) }.getOrNull()
            } ?: KeyStorageMode.SESSION_ONLY,
            speechRate = prefs[KEY_SPEECH_RATE] ?: 1.0f,
            wakeWordOptIn = prefs[KEY_WAKE_WORD] ?: false,
            autoSpeakReplies = prefs[KEY_AUTO_SPEAK] ?: true,
            keystoreStorageApproved = prefs[KEY_KEYSTORE_APPROVED] ?: false
        )
    }

    suspend fun setActiveMode(mode: JoyaMode) {
        dataStore.edit { it[KEY_ACTIVE_MODE] = mode.name }
    }

    suspend fun setAllowCrossProviderFallback(allow: Boolean) {
        dataStore.edit { it[KEY_ALLOW_FALLBACK] = allow }
    }

    suspend fun setSaveChatHistory(save: Boolean) {
        dataStore.edit { it[KEY_SAVE_HISTORY] = save }
    }

    suspend fun setDefaultLanguageTag(tag: String) {
        dataStore.edit { it[KEY_LANGUAGE] = tag }
    }

    suspend fun setPreferredVoiceEngine(engine: VoiceEngineType) {
        dataStore.edit { it[KEY_VOICE_ENGINE] = engine.name }
    }

    suspend fun setElevenLabsConfig(voiceId: String, modelId: String, storageMode: KeyStorageMode) {
        dataStore.edit {
            it[KEY_EL_VOICE_ID] = voiceId.trim().ifEmpty { "21m00Tcm4TlvDq8ikWAM" }
            it[KEY_EL_MODEL_ID] = modelId.trim().ifEmpty { "eleven_multilingual_v2" }
            it[KEY_EL_STORAGE_MODE] = storageMode.name
        }
    }

    suspend fun setSpeechRate(rate: Float) {
        dataStore.edit { it[KEY_SPEECH_RATE] = rate.coerceIn(0.6f, 1.5f) }
    }

    suspend fun setWakeWordOptIn(enabled: Boolean) {
        dataStore.edit { it[KEY_WAKE_WORD] = enabled }
    }

    suspend fun setAutoSpeakReplies(enabled: Boolean) {
        dataStore.edit { it[KEY_AUTO_SPEAK] = enabled }
    }

    suspend fun setKeystoreStorageApproved(approved: Boolean) {
        dataStore.edit { it[KEY_KEYSTORE_APPROVED] = approved }
    }

    companion object {
        private val KEY_ACTIVE_MODE = stringPreferencesKey("active_mode")
        private val KEY_ALLOW_FALLBACK = booleanPreferencesKey("allow_fallback")
        private val KEY_SAVE_HISTORY = booleanPreferencesKey("save_history")
        private val KEY_LANGUAGE = stringPreferencesKey("language_tag")
        private val KEY_VOICE_ENGINE = stringPreferencesKey("voice_engine")
        private val KEY_EL_VOICE_ID = stringPreferencesKey("el_voice_id")
        private val KEY_EL_MODEL_ID = stringPreferencesKey("el_model_id")
        private val KEY_EL_STORAGE_MODE = stringPreferencesKey("el_storage_mode")
        private val KEY_SPEECH_RATE = floatPreferencesKey("speech_rate")
        private val KEY_WAKE_WORD = booleanPreferencesKey("wake_word_opt_in")
        private val KEY_AUTO_SPEAK = booleanPreferencesKey("auto_speak")
        private val KEY_KEYSTORE_APPROVED = booleanPreferencesKey("keystore_approved")
    }
}
