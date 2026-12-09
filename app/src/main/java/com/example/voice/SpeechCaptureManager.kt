package com.example.voice

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat
import com.example.model.OrbListeningState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Manages both single-tap SpeechRecognizer commands and opt-in continuous wake-word listening
 * ("Hey Joya" / "Joya"), handling audio focus conflicts, media playback, and clean microphone release.
 */
class SpeechCaptureManager(context: Context) {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager

    private var speechRecognizer: SpeechRecognizer? = null
    private var continuousModeActive = false
    private var paused = false
    private var currentLanguageTag = "hi-IN"
    private var consecutiveErrors = 0
    private var audioFocusRequest: AudioFocusRequest? = null

    private var onCommandCallback: ((String) -> Unit)? = null
    private var onPartialCallback: ((String) -> Unit)? = null
    private var onErrorCallback: ((String) -> Unit)? = null

    private val _listeningState = MutableStateFlow(OrbListeningState.STOPPED)
    val listeningState: StateFlow<OrbListeningState> = _listeningState.asStateFlow()

    private val _partialTranscript = MutableStateFlow("")
    val partialTranscript: StateFlow<String> = _partialTranscript.asStateFlow()

    private val _mediaActiveDuringListen = MutableStateFlow(false)
    val mediaActiveDuringListen: StateFlow<Boolean> = _mediaActiveDuringListen.asStateFlow()

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT,
            AudioManager.AUDIOFOCUS_LOSS -> {
                if (continuousModeActive && !paused) {
                    _listeningState.value = OrbListeningState.AUDIO_CONFLICT
                    destroyRecognizerOnly()
                }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (continuousModeActive && !paused && _listeningState.value == OrbListeningState.AUDIO_CONFLICT) {
                    scheduleRestart(400L)
                }
            }
        }
    }

    fun hasMicPermission(): Boolean = ContextCompat.checkSelfPermission(
        appContext,
        Manifest.permission.RECORD_AUDIO
    ) == PackageManager.PERMISSION_GRANTED

    fun startSingleCapture(
        languageTag: String,
        onPartial: (String) -> Unit,
        onFinal: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!hasMicPermission()) {
            _listeningState.value = OrbListeningState.PERMISSION_MISSING
            onError("Microphone permission is required for voice commands.")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            onError("Speech recognition service is unavailable on this device.")
            return
        }
        mainHandler.post {
            continuousModeActive = false
            paused = false
            currentLanguageTag = resolveRecognizerLocale(languageTag)
            onPartialCallback = onPartial
            onCommandCallback = onFinal
            onErrorCallback = onError
            _mediaActiveDuringListen.value = audioManager?.isMusicActive == true
            startRecognizerInternal(isWakeLoop = false)
        }
    }

    fun startContinuousWakeWord(
        languageTag: String,
        onWakeCommand: (String) -> Unit,
        onError: (String) -> Unit
    ) {
        if (!hasMicPermission()) {
            _listeningState.value = OrbListeningState.PERMISSION_MISSING
            onError("Microphone permission is required for wake-word listening.")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
            _listeningState.value = OrbListeningState.STOPPED
            onError("Android SpeechRecognizer is unavailable on this device.")
            return
        }
        mainHandler.post {
            continuousModeActive = true
            paused = false
            consecutiveErrors = 0
            currentLanguageTag = resolveRecognizerLocale(languageTag)
            onCommandCallback = onWakeCommand
            onErrorCallback = onError
            _mediaActiveDuringListen.value = audioManager?.isMusicActive == true
            requestAudioFocusForCommand()
            startRecognizerInternal(isWakeLoop = true)
        }
    }

    fun pauseListening() {
        mainHandler.post {
            paused = true
            mainHandler.removeCallbacksAndMessages(null)
            destroyRecognizerOnly()
            abandonAudioFocus()
            _listeningState.value = OrbListeningState.PAUSED
        }
    }

    fun resumeListening() {
        if (!continuousModeActive) return
        if (!hasMicPermission()) {
            _listeningState.value = OrbListeningState.PERMISSION_MISSING
            return
        }
        mainHandler.post {
            paused = false
            consecutiveErrors = 0
            _mediaActiveDuringListen.value = audioManager?.isMusicActive == true
            startRecognizerInternal(isWakeLoop = true)
        }
    }

    fun stopAndRelease() {
        mainHandler.post {
            continuousModeActive = false
            paused = false
            mainHandler.removeCallbacksAndMessages(null)
            destroyRecognizerOnly()
            abandonAudioFocus()
            _partialTranscript.value = ""
            _listeningState.value = OrbListeningState.STOPPED
        }
    }

    fun markIdleOverlayOnly() {
        mainHandler.post {
            continuousModeActive = false
            paused = false
            mainHandler.removeCallbacksAndMessages(null)
            destroyRecognizerOnly()
            abandonAudioFocus()
            _listeningState.value = OrbListeningState.IDLE
        }
    }

    private fun startRecognizerInternal(isWakeLoop: Boolean) {
        if (!hasMicPermission()) {
            _listeningState.value = OrbListeningState.PERMISSION_MISSING
            return
        }
        destroyRecognizerOnly()

        val recognizer = runCatching { SpeechRecognizer.createSpeechRecognizer(appContext) }.getOrNull()
        if (recognizer == null) {
            _listeningState.value = OrbListeningState.STOPPED
            onErrorCallback?.invoke("Could not initialize Android SpeechRecognizer.")
            return
        }
        speechRecognizer = recognizer
        _listeningState.value = if (isWakeLoop) {
            OrbListeningState.WAKE_LISTENING
        } else {
            OrbListeningState.CAPTURING_COMMAND
        }

        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                consecutiveErrors = 0
                _mediaActiveDuringListen.value = audioManager?.isMusicActive == true
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}

            override fun onError(error: Int) {
                if (!continuousModeActive) {
                    val msg = mapSpeechError(error)
                    _listeningState.value = if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) {
                        OrbListeningState.PERMISSION_MISSING
                    } else {
                        OrbListeningState.IDLE
                    }
                    onErrorCallback?.invoke(msg)
                    return
                }

                if (paused) return
                when (error) {
                    SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                        continuousModeActive = false
                        _listeningState.value = OrbListeningState.PERMISSION_MISSING
                        onErrorCallback?.invoke("Microphone permission was revoked.")
                    }
                    SpeechRecognizer.ERROR_AUDIO,
                    SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                        consecutiveErrors++
                        _listeningState.value = OrbListeningState.AUDIO_CONFLICT
                        val backoff = (600L * consecutiveErrors).coerceAtMost(4000L)
                        scheduleRestart(backoff)
                    }
                    else -> {
                        consecutiveErrors++
                        val backoff = (300L * consecutiveErrors).coerceAtMost(2500L)
                        scheduleRestart(backoff)
                    }
                }
            }

            override fun onResults(results: Bundle?) {
                val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                val top = matches.firstOrNull()?.trim().orEmpty()
                _partialTranscript.value = ""

                if (!continuousModeActive) {
                    _listeningState.value = OrbListeningState.IDLE
                    if (top.isNotEmpty()) {
                        onCommandCallback?.invoke(top)
                    } else {
                        onErrorCallback?.invoke("Didn't catch any speech.")
                    }
                    return
                }

                if (top.isNotEmpty()) {
                    val command = extractWakeWordCommand(top)
                    if (command != null) {
                        if (command.isNotEmpty()) {
                            _listeningState.value = OrbListeningState.CAPTURING_COMMAND
                            onCommandCallback?.invoke(command)
                        } else {
                            // User said only "Hey Joya" -> switch immediately to command capture
                            _listeningState.value = OrbListeningState.CAPTURING_COMMAND
                            onPartialCallback?.invoke("Wake word heard! Listening for command…")
                        }
                    }
                }
                if (continuousModeActive && !paused) {
                    scheduleRestart(350L)
                }
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val partial = partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()
                    .orEmpty()
                if (partial.isNotEmpty()) {
                    _partialTranscript.value = partial
                    onPartialCallback?.invoke(partial)
                }
            }

            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, currentLanguageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
        }
        runCatching {
            recognizer.startListening(intent)
        }.onFailure {
            _listeningState.value = OrbListeningState.STOPPED
            onErrorCallback?.invoke("SpeechRecognizer failed to start: ${it.message}")
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (continuousModeActive && !paused) {
                startRecognizerInternal(isWakeLoop = true)
            }
        }, delayMs)
    }

    private fun destroyRecognizerOnly() {
        runCatching { speechRecognizer?.stopListening() }
        runCatching { speechRecognizer?.cancel() }
        runCatching { speechRecognizer?.destroy() }
        speechRecognizer = null
    }

    private fun requestAudioFocusForCommand() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .setOnAudioFocusChangeListener(focusListener)
                .build()
            audioFocusRequest = req
            am.requestAudioFocus(req)
        }
    }

    private fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { am.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        }
    }

    private fun resolveRecognizerLocale(tag: String): String {
        return when {
            tag.equals("hinglish", ignoreCase = true) -> "en-IN"
            tag.isBlank() -> "en-IN"
            else -> tag
        }
    }

    private fun mapSpeechError(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error (mic may be busy)."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission is missing."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "Speech recognition network error."
        SpeechRecognizer.ERROR_NO_MATCH -> "No speech recognized. Try again."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "Speech recognizer is busy with another app."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "No speech input heard."
        else -> "Speech recognizer error ($code)."
    }

    companion object {
        fun extractWakeWordCommand(transcript: String): String? {
            val wakeRegex = Regex(
                """^(?:hey\s+joya|hi\s+joya|ok\s+joya|suno\s+joya|joya|हे\s+जोया|सुनो\s+जोया|जोया)[,:\s]*(.*)$""",
                RegexOption.IGNORE_CASE
            )
            val match = wakeRegex.find(transcript.trim()) ?: return null
            return match.groupValues[1].trim()
        }
    }
}
