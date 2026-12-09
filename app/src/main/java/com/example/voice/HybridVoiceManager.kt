package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.model.VoiceEngineType
import com.example.model.VoiceSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit

data class VoicePlaybackOutcome(
    val engineUsed: String,
    val fallbackTriggered: Boolean,
    val errorDetail: String? = null
)

data class AvailablePhoneLanguage(
    val tag: String,
    val displayName: String,
    val isSupportedOnDevice: Boolean
)

class HybridVoiceManager(
    context: Context,
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .build()
) {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var mediaPlayer: MediaPlayer? = null
    private var activeTempFile: File? = null

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _availableLanguages = MutableStateFlow<List<AvailablePhoneLanguage>>(defaultLanguages())
    val availableLanguages: StateFlow<List<AvailablePhoneLanguage>> = _availableLanguages.asStateFlow()

    private val _lastEngineStatus = MutableStateFlow("Android TTS Ready")
    val lastEngineStatus: StateFlow<String> = _lastEngineStatus.asStateFlow()

    init {
        initAndroidTts()
    }

    private fun initAndroidTts() {
        runCatching {
            tts = TextToSpeech(appContext) { status ->
                ttsReady = (status == TextToSpeech.SUCCESS)
                if (ttsReady) {
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            _isSpeaking.value = true
                        }

                        override fun onDone(utteranceId: String?) {
                            _isSpeaking.value = false
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            _isSpeaking.value = false
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            _isSpeaking.value = false
                        }
                    })
                    refreshAvailableLanguages()
                } else {
                    _lastEngineStatus.value = "Android TTS initialization unavailable on this device"
                }
            }
        }.onFailure {
            ttsReady = false
            _lastEngineStatus.value = "Android TTS unavailable in current environment"
        }
    }

    fun refreshAvailableLanguages() {
        val engine = tts ?: return
        if (!ttsReady) return
        val deviceLocales = runCatching { engine.availableLanguages }.getOrNull().orEmpty()
        val curated = mutableListOf(
            AvailablePhoneLanguage("hinglish", "Hinglish (Auto Hindi + English)", isSupportedOnDevice = true),
            AvailablePhoneLanguage("hi-IN", "Hindi (भारत)", isLocaleSupported(engine, Locale("hi", "IN"))),
            AvailablePhoneLanguage("en-IN", "English (India)", isLocaleSupported(engine, Locale("en", "IN"))),
            AvailablePhoneLanguage("en-US", "English (US)", isLocaleSupported(engine, Locale.US))
        )
        deviceLocales
            .filter { loc ->
                val tag = loc.toLanguageTag()
                curated.none { it.tag.equals(tag, ignoreCase = true) }
            }
            .sortedBy { it.displayName }
            .take(24)
            .forEach { loc ->
                curated.add(
                    AvailablePhoneLanguage(
                        tag = loc.toLanguageTag(),
                        displayName = loc.displayName,
                        isSupportedOnDevice = true
                    )
                )
            }
        _availableLanguages.value = curated
    }

    private fun isLocaleSupported(engine: TextToSpeech, locale: Locale): Boolean {
        val res = runCatching { engine.isLanguageAvailable(locale) }.getOrDefault(TextToSpeech.LANG_NOT_SUPPORTED)
        return res >= TextToSpeech.LANG_AVAILABLE
    }

    suspend fun speak(
        text: String,
        settings: VoiceSettings,
        elevenLabsApiKey: String?
    ): VoicePlaybackOutcome {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return VoicePlaybackOutcome(engineUsed = "None", fallbackTriggered = false)
        }
        stopSpeaking()

        if (settings.preferredEngine == VoiceEngineType.ELEVENLABS) {
            if (elevenLabsApiKey.isNullOrBlank()) {
                val fallbackResult = speakWithAndroidTts(cleanText, settings.languageTag, settings.speechRate)
                val label = "Android TTS (Fallback — missing ElevenLabs key)"
                _lastEngineStatus.value = label
                return VoicePlaybackOutcome(
                    engineUsed = label,
                    fallbackTriggered = true,
                    errorDetail = if (fallbackResult) "ElevenLabs key missing" else "ElevenLabs key missing & Android TTS unavailable"
                )
            }

            val elevenAttempt = playElevenLabs(
                text = cleanText,
                apiKey = elevenLabsApiKey,
                voiceId = settings.elevenLabsVoiceId,
                modelId = settings.elevenLabsModelId
            )
            if (elevenAttempt.isSuccess) {
                val label = "ElevenLabs (${settings.elevenLabsModelId})"
                _lastEngineStatus.value = label
                return VoicePlaybackOutcome(engineUsed = label, fallbackTriggered = false)
            }

            val reason = elevenAttempt.exceptionOrNull()?.message ?: "ElevenLabs request failed"
            speakWithAndroidTts(cleanText, settings.languageTag, settings.speechRate)
            val label = "Android TTS (Fallback)"
            _lastEngineStatus.value = "$label — $reason"
            return VoicePlaybackOutcome(
                engineUsed = label,
                fallbackTriggered = true,
                errorDetail = reason
            )
        }

        val ok = speakWithAndroidTts(cleanText, settings.languageTag, settings.speechRate)
        val label = if (ok) "Android TTS" else "Android TTS (Unavailable)"
        _lastEngineStatus.value = label
        return VoicePlaybackOutcome(engineUsed = label, fallbackTriggered = false)
    }

    private suspend fun playElevenLabs(
        text: String,
        apiKey: String,
        voiceId: String,
        modelId: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val safeVoiceId = voiceId.trim().ifEmpty { "21m00Tcm4TlvDq8ikWAM" }
        val payload = JSONObject().apply {
            put("text", text.take(2500))
            put("model_id", modelId.trim().ifEmpty { "eleven_multilingual_v2" })
            put(
                "voice_settings",
                JSONObject().put("stability", 0.45).put("similarity_boost", 0.75)
            )
        }

        val request = Request.Builder()
            .url("https://api.elevenlabs.io/v1/text-to-speech/$safeVoiceId")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .header("xi-api-key", apiKey.trim())
            .header("Accept", "audio/mpeg")
            .header("Content-Type", "application/json")
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw IllegalStateException("ElevenLabs HTTP ${response.code}")
                }
                val bytes = response.body?.bytes() ?: throw IllegalStateException("Empty audio stream")
                if (bytes.isEmpty()) throw IllegalStateException("Empty audio bytes")
                val outFile = File(appContext.cacheDir, "joya_el_${UUID.randomUUID()}.mp3")
                outFile.writeBytes(bytes)

                withContext(Dispatchers.Main) {
                    activeTempFile?.delete()
                    activeTempFile = outFile
                    val player = MediaPlayer().apply {
                        setAudioAttributes(
                            AudioAttributes.Builder()
                                .setUsage(AudioAttributes.USAGE_ASSISTANT)
                                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                .build()
                        )
                        setDataSource(outFile.absolutePath)
                        setOnCompletionListener {
                            _isSpeaking.value = false
                            releasePlayer()
                        }
                        setOnErrorListener { _, _, _ ->
                            _isSpeaking.value = false
                            releasePlayer()
                            true
                        }
                        prepare()
                        _isSpeaking.value = true
                        start()
                    }
                    mediaPlayer = player
                }
            }
        }
    }

    private fun speakWithAndroidTts(text: String, languageTag: String, speechRate: Float): Boolean {
        val engine = tts ?: return false
        if (!ttsReady) return false
        val locale = resolveTtsLocale(text, languageTag)
        runCatching {
            engine.language = locale
            engine.setSpeechRate(speechRate)
            _isSpeaking.value = true
            val code = engine.speak(text.take(3500), TextToSpeech.QUEUE_FLUSH, null, UUID.randomUUID().toString())
            if (code != TextToSpeech.SUCCESS) {
                _isSpeaking.value = false
                return false
            }
            return true
        }.onFailure {
            _isSpeaking.value = false
        }
        return false
    }

    private fun resolveTtsLocale(text: String, languageTag: String): Locale {
        if (languageTag.equals("hinglish", ignoreCase = true)) {
            val hasDevanagari = text.any { it in '\u0900'..'\u097F' }
            return if (hasDevanagari) Locale("hi", "IN") else Locale("en", "IN")
        }
        return Locale.forLanguageTag(languageTag)
    }

    fun stopSpeaking() {
        runCatching { tts?.stop() }
        releasePlayer()
        _isSpeaking.value = false
    }

    private fun releasePlayer() {
        runCatching {
            mediaPlayer?.stop()
        }
        runCatching {
            mediaPlayer?.release()
        }
        mediaPlayer = null
        activeTempFile?.delete()
        activeTempFile = null
    }

    fun shutdown() {
        stopSpeaking()
        runCatching { tts?.shutdown() }
        tts = null
    }

    companion object {
        private fun defaultLanguages(): List<AvailablePhoneLanguage> = listOf(
            AvailablePhoneLanguage("hinglish", "Hinglish (Auto Hindi + English)", true),
            AvailablePhoneLanguage("hi-IN", "Hindi (भारत)", true),
            AvailablePhoneLanguage("en-IN", "English (India)", true),
            AvailablePhoneLanguage("en-US", "English (US)", true)
        )
    }
}
