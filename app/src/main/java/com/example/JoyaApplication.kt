package com.example

import android.app.Application
import com.example.commands.DeviceActionExecutor
import com.example.commands.InputSource
import com.example.data.JoyaRepository
import com.example.data.local.JoyaDatabase
import com.example.data.local.JoyaPreferences
import com.example.security.AndroidKeystoreSecretVault
import com.example.security.SecretStore
import com.example.voice.HybridVoiceManager
import com.example.voice.SpeechCaptureManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ExternalCommandEvent(
    val text: String,
    val source: InputSource
)

class JoyaAppContainer(application: Application) {
    val secretStore: SecretStore = AndroidKeystoreSecretVault(application)
    val database: JoyaDatabase = JoyaDatabase.getInstance(application)
    val preferences: JoyaPreferences = JoyaPreferences(application)
    val repository: JoyaRepository = JoyaRepository(
        providerDao = database.providerDao(),
        chatMessageDao = database.chatMessageDao(),
        memoryFactDao = database.memoryFactDao(),
        preferences = preferences,
        secretStore = secretStore
    )
    val deviceActionExecutor: DeviceActionExecutor = DeviceActionExecutor(application)
    val voiceManager: HybridVoiceManager = HybridVoiceManager(application)
    val speechCaptureManager: SpeechCaptureManager = SpeechCaptureManager(application)

    private val _externalCommands = MutableSharedFlow<ExternalCommandEvent>(extraBufferCapacity = 16)
    val externalCommands: SharedFlow<ExternalCommandEvent> = _externalCommands.asSharedFlow()

    private val _lastAssistantReply = MutableStateFlow("Namaste! Main JOYA hoon. Tap mic or type in Hindi, English, or Hinglish.")
    val lastAssistantReply: StateFlow<String> = _lastAssistantReply.asStateFlow()

    fun submitExternalCommand(text: String, source: InputSource) {
        _externalCommands.tryEmit(ExternalCommandEvent(text, source))
    }

    fun updateLastAssistantReply(reply: String) {
        _lastAssistantReply.value = reply
    }
}

class JoyaApplication : Application() {
    lateinit var container: JoyaAppContainer
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        container = JoyaAppContainer(this)
        appScope.launch {
            container.repository.ensureDefaultProvidersSeeded()
        }
    }
}
