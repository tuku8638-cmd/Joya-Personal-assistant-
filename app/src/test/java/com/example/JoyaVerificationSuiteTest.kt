package com.example

import android.content.Context
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.commands.InputSource
import com.example.commands.LocalCommandIntent
import com.example.commands.LocalCommandRouter
import com.example.commands.MediaCommandType
import com.example.data.JoyaRepository
import com.example.data.local.JoyaDatabase
import com.example.data.local.JoyaPreferences
import com.example.model.AiProviderConfig
import com.example.model.AvatarState
import com.example.model.ChatMessage
import com.example.model.JoyaMode
import com.example.model.KeyStorageMode
import com.example.model.MessageRole
import com.example.model.VoiceEngineType
import com.example.model.VoiceSettings
import com.example.network.AiCompletionOutcome
import com.example.network.AiProviderClient
import com.example.network.AiProviderOrchestrator
import com.example.network.ChatPromptMessage
import com.example.network.StreamIntensityCalculator
import com.example.security.AndroidKeystoreSecretVault
import com.example.security.SecretStore
import com.example.service.JoyaScreenReaderService
import com.example.ui.AssistantUiState
import com.example.ui.screens.HomeAssistantScreen
import com.example.ui.theme.JoyaTheme
import com.example.voice.HybridVoiceManager
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.concurrent.ConcurrentHashMap

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class JoyaVerificationSuiteTest {

    @get:Rule
    val composeRule = createComposeRule()

    private class InMemorySecretStore : SecretStore {
        private val map = ConcurrentHashMap<String, String>()
        private val modes = ConcurrentHashMap<String, KeyStorageMode>()

        override fun getKey(alias: String): String? = map[alias]
        override fun setKey(alias: String, secret: String, mode: KeyStorageMode) {
            map[alias] = secret
            modes[alias] = mode
        }
        override fun removeKey(alias: String) {
            map.remove(alias)
            modes.remove(alias)
        }
        override fun hasKey(alias: String): Boolean = !map[alias].isNullOrBlank()
        override fun getStorageMode(alias: String): KeyStorageMode = modes[alias] ?: KeyStorageMode.SESSION_ONLY
        override fun maskedPreview(alias: String): String =
            map[alias]?.let { AndroidKeystoreSecretVault.maskSecret(it) } ?: "Not set"
        override fun clearAllPersistedKeys() = map.clear()
    }

    @Test
    fun `hindi english and hinglish commands route locally`() {
        assertEquals(
            LocalCommandIntent.OpenYouTube,
            LocalCommandRouter.parse("YouTube kholo", hasPendingConfirmation = false, InputSource.USER_VOICE)
        )
        assertEquals(
            LocalCommandIntent.SearchYouTube("Class 12 Accountancy"),
            LocalCommandRouter.parse(
                "YouTube par Class 12 Accountancy search karo",
                hasPendingConfirmation = false,
                InputSource.USER_TYPED
            )
        )
        assertEquals(
            LocalCommandIntent.MediaControl(MediaCommandType.PAUSE),
            LocalCommandRouter.parse("Video pause karo", false, InputSource.USER_VOICE)
        )
        assertEquals(
            LocalCommandIntent.MediaControl(MediaCommandType.PLAY),
            LocalCommandRouter.parse("play karo", false, InputSource.USER_VOICE)
        )
        assertEquals(
            LocalCommandIntent.MediaControl(MediaCommandType.VOLUME_DOWN),
            LocalCommandRouter.parse("volume thoda kam karo", false, InputSource.USER_VOICE)
        )
        assertEquals(
            LocalCommandIntent.PrepareWhatsAppDraft("Mom", "main 6 baje aaungi"),
            LocalCommandRouter.parse(
                "WhatsApp par Mom ko likho ki main 6 baje aaungi",
                false,
                InputSource.USER_VOICE
            )
        )
        assertEquals(
            LocalCommandIntent.PrepareDialContact("Mom"),
            LocalCommandRouter.parse("Mom ko call karo", false, InputSource.USER_TYPED)
        )
        assertEquals(
            LocalCommandIntent.ReadScreen,
            LocalCommandRouter.parse("स्क्रीन पढ़ो", false, InputSource.USER_VOICE)
        )
        assertEquals(
            LocalCommandIntent.ReadScreen,
            LocalCommandRouter.parse("Read screen", false, InputSource.USER_TYPED)
        )
    }

    @Test
    fun `untrusted external text never triggers spoken confirmation`() {
        val spoofed = LocalCommandRouter.parse(
            rawText = "haan",
            hasPendingConfirmation = true,
            inputSource = InputSource.EXTERNAL_UNTRUSTED
        )
        assertTrue(spoofed is LocalCommandIntent.SendToAi)

        val valid = LocalCommandRouter.parse(
            rawText = "haan",
            hasPendingConfirmation = true,
            inputSource = InputSource.USER_VOICE
        )
        assertEquals(LocalCommandIntent.ConfirmPendingAction, valid)

        val cancelled = LocalCommandRouter.parse(
            rawText = "nahi",
            hasPendingConfirmation = true,
            inputSource = InputSource.USER_VOICE
        )
        assertEquals(LocalCommandIntent.CancelPendingAction, cancelled)
    }

    @Test
    fun `provider url change wipes old api key and clean export omits secrets`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val db = Room.inMemoryDatabaseBuilder(context, JoyaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val vault = InMemorySecretStore()
        val repo = JoyaRepository(
            providerDao = db.providerDao(),
            chatMessageDao = db.chatMessageDao(),
            memoryFactDao = db.memoryFactDao(),
            preferences = JoyaPreferences(context),
            secretStore = vault
        )

        val saved = repo.saveProvider(
            id = "p1",
            name = "Freemodel",
            baseUrl = "https://freemodel.in/v1",
            modelId = "claude-haiku-5.5",
            isEnabled = true,
            newApiKey = "fm_secret_test_123456",
            storageMode = KeyStorageMode.SESSION_ONLY
        ).getOrThrow()

        assertTrue(saved.hasKey)
        repo.addMemoryFact("I study Class 12 Accountancy", "Study")

        val exportJson = repo.exportCleanMemoryJson()
        assertFalse(exportJson.contains("fm_secret_test_123456"))
        assertTrue(exportJson.contains("I study Class 12 Accountancy"))

        // Changing baseUrl must automatically wipe the stored key
        val updated = repo.saveProvider(
            id = "p1",
            name = "Custom Host",
            baseUrl = "https://other.example.com/v1",
            modelId = "claude-haiku-5.5",
            isEnabled = true,
            newApiKey = null,
            storageMode = KeyStorageMode.SESSION_ONLY
        ).getOrThrow()

        assertFalse(updated.hasKey)
        assertNull(vault.getKey(AndroidKeystoreSecretVault.providerAlias("p1")))
        db.close()
    }

    @Test
    fun `missing key and disabled cross-provider fallback blocks silent transfer`() = runTest {
        val vault = InMemorySecretStore()
        val orchestrator = AiProviderOrchestrator(AiProviderClient(), vault)
        val providers = listOf(
            AiProviderConfig(
                id = "p1",
                name = "Freemodel.in",
                baseUrl = "https://freemodel.in/v1",
                modelId = "claude-haiku-5.5",
                isEnabled = true,
                sortOrder = 0
            ),
            AiProviderConfig(
                id = "p2",
                name = "OpenRouter",
                baseUrl = "https://openrouter.ai/api/v1",
                modelId = "openrouter/free",
                isEnabled = true,
                sortOrder = 1
            )
        )

        val outcome = orchestrator.completeWithPolicy(
            providers = providers,
            allowCrossProviderFallback = false,
            messages = listOf(ChatPromptMessage("user", "Hello")),
            onActiveCall = {},
            onStreamChunk = {}
        )

        assertTrue(outcome is AiCompletionOutcome.Failure)
        val failure = outcome as AiCompletionOutcome.Failure
        assertTrue(failure.blockedByFallbackPolicy)
    }

    @Test
    fun `elevenlabs falls back to android tts when key is missing`() = runTest {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val voiceManager = HybridVoiceManager(context)
        val outcome = voiceManager.speak(
            text = "Namaste test",
            settings = VoiceSettings(preferredEngine = VoiceEngineType.ELEVENLABS),
            elevenLabsApiKey = null
        )
        assertTrue(outcome.fallbackTriggered)
        assertTrue(outcome.engineUsed.contains("Android TTS (Fallback"))
        voiceManager.shutdown()
    }

    @Test
    fun `avatar stage remains fixed when long answer appears`() {
        val longParagraph = "JOYA detailed response line. ".repeat(140)
        val uiStateHolder = androidx.compose.runtime.mutableStateOf(
            AssistantUiState(
                messages = listOf(ChatMessage(id = "1", role = MessageRole.USER, content = "Hi"))
            )
        )

        composeRule.setContent {
            JoyaTheme {
                HomeAssistantScreen(
                    uiState = uiStateHolder.value,
                    onSelectMode = {},
                    onSubmitText = {},
                    onStartVoice = {},
                    onInterrupt = {},
                    onConfirmAction = {},
                    onCancelAction = {},
                    onEditPendingDraft = { _, _ -> },
                    onSelectDisambiguatedContact = {},
                    onCancelDisambiguation = {},
                    onRequestReadScreen = {},
                    onUpdateScreenPreview = {},
                    onDiscussScreenPreview = {},
                    onDiscardScreenPreview = {},
                    onStopScreenAccess = {},
                    onToggleFloatingOrb = {},
                    onOpenMemory = {},
                    onOpenSettings = {},
                    onRequestContactsPermission = {},
                    onDismissBanner = {}
                )
            }
        }
        composeRule.waitForIdle()
        val initialBounds = composeRule.onNodeWithTag("holo_avatar_stage").fetchSemanticsNode().boundsInRoot

        uiStateHolder.value = AssistantUiState(
            messages = listOf(
                ChatMessage(id = "1", role = MessageRole.USER, content = "Explain Accountancy"),
                ChatMessage(id = "2", role = MessageRole.ASSISTANT, content = longParagraph, mode = JoyaMode.STUDY)
            )
        )
        composeRule.waitForIdle()
        val afterBounds = composeRule.onNodeWithTag("holo_avatar_stage").fetchSemanticsNode().boundsInRoot

        assertEquals(initialBounds.top, afterBounds.top, 0.5f)
        assertEquals(initialBounds.bottom, afterBounds.bottom, 0.5f)
        assertEquals(initialBounds.height, afterBounds.height, 0.5f)
        assertTrue(afterBounds.height > 100f)
    }

    @Test
    fun `ambiguous contacts and whatsapp draft cancel render cleanly`() {
        val uiStateHolder = androidx.compose.runtime.mutableStateOf(
            AssistantUiState(
                pendingDisambiguation = com.example.model.PendingDisambiguation(
                    requestId = "d1",
                    actionType = com.example.model.ConfirmationActionType.DIAL_CONTACT,
                    queryName = "Mom",
                    draftBody = null,
                    matches = listOf(
                        com.example.model.ContactMatch("1", "Mom Home", "+919800000001", "Home"),
                        com.example.model.ContactMatch("2", "Mom Work", "+919800000002", "Work")
                    )
                ),
                pendingConfirmation = com.example.model.PendingConfirmation(
                    requestId = "c1",
                    actionType = com.example.model.ConfirmationActionType.WHATSAPP_DRAFT,
                    recipientName = "Mom",
                    recipientNumber = "+919800000001",
                    draftBody = "main 6 baje aaungi",
                    summaryText = "WhatsApp to Mom: main 6 baje aaungi"
                )
            )
        )
        var cancelledCount = 0

        composeRule.setContent {
            JoyaTheme {
                HomeAssistantScreen(
                    uiState = uiStateHolder.value,
                    onSelectMode = {},
                    onSubmitText = {},
                    onStartVoice = {},
                    onInterrupt = {},
                    onConfirmAction = {},
                    onCancelAction = { cancelledCount++ },
                    onEditPendingDraft = { _, _ -> },
                    onSelectDisambiguatedContact = {},
                    onCancelDisambiguation = {},
                    onRequestReadScreen = {},
                    onUpdateScreenPreview = {},
                    onDiscussScreenPreview = {},
                    onDiscardScreenPreview = {},
                    onStopScreenAccess = {},
                    onToggleFloatingOrb = {},
                    onOpenMemory = {},
                    onOpenSettings = {},
                    onRequestContactsPermission = {},
                    onDismissBanner = {}
                )
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("contact_disambiguation_card").assertExists()
        composeRule.onNodeWithTag("pending_confirmation_card").assertExists()
    }

    @Test
    fun `stop releases speech recognizer and enforces https endpoints`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val speechManager = com.example.voice.SpeechCaptureManager(context)
        speechManager.stopAndRelease()
        assertEquals(
            com.example.model.OrbListeningState.STOPPED,
            speechManager.listeningState.value
        )

        val client = AiProviderClient()
        val result = runCatching { client.normalizeHttpsBaseUrl("http://insecure.example.com/v1") }
        assertTrue(result.isFailure)
    }

    @Test
    fun `screen reader reports disabled cleanly when accessibility permission is off`() {
        assertFalse(JoyaScreenReaderService.isServiceRunning())
        assertNull(JoyaScreenReaderService.requestCapture())
    }

    @Test
    fun `stream intensity scales with token burst rate highlights freemodel and decays`() {
        assertTrue(
            StreamIntensityCalculator.isFreemodelProvider(
                providerId = "custom_1",
                providerName = "My Custom",
                baseUrl = "https://freemodel.in/v1"
            )
        )
        assertFalse(
            StreamIntensityCalculator.isFreemodelProvider(
                providerId = "openrouter",
                providerName = "OpenRouter",
                baseUrl = "https://openrouter.ai/api/v1"
            )
        )

        val fastFreemodel = StreamIntensityCalculator.updateFromDelta(
            deltaChars = 32,
            elapsedMs = 150L,
            previousIntensity = 0.24f,
            isFreemodel = true
        )
        val slowOpenRouter = StreamIntensityCalculator.updateFromDelta(
            deltaChars = 4,
            elapsedMs = 450L,
            previousIntensity = 0.24f,
            isFreemodel = false
        )
        assertTrue(fastFreemodel > slowOpenRouter)
        assertTrue(fastFreemodel > 0.65f)

        val decayed = StreamIntensityCalculator.decayAfterPause(
            currentIntensity = fastFreemodel,
            silenceMs = 260L
        )
        assertTrue(decayed < fastFreemodel)
        assertTrue(decayed >= 0.24f)
    }

    @Test
    fun `avatar stage shows freemodel speaking highlight without shifting bounds`() {
        val uiStateHolder = androidx.compose.runtime.mutableStateOf(
            AssistantUiState(
                avatarState = AvatarState.IDLE,
                speakingIntensity = 0.24f,
                isFreemodelStreaming = false
            )
        )

        composeRule.setContent {
            JoyaTheme {
                HomeAssistantScreen(
                    uiState = uiStateHolder.value,
                    onSelectMode = {},
                    onSubmitText = {},
                    onStartVoice = {},
                    onInterrupt = {},
                    onConfirmAction = {},
                    onCancelAction = {},
                    onEditPendingDraft = { _, _ -> },
                    onSelectDisambiguatedContact = {},
                    onCancelDisambiguation = {},
                    onRequestReadScreen = {},
                    onUpdateScreenPreview = {},
                    onDiscussScreenPreview = {},
                    onDiscardScreenPreview = {},
                    onStopScreenAccess = {},
                    onToggleFloatingOrb = {},
                    onOpenMemory = {},
                    onOpenSettings = {},
                    onRequestContactsPermission = {},
                    onDismissBanner = {}
                )
            }
        }
        composeRule.waitForIdle()
        val initialBounds = composeRule.onNodeWithTag("holo_avatar_stage").fetchSemanticsNode().boundsInRoot

        uiStateHolder.value = AssistantUiState(
            avatarState = AvatarState.SPEAKING,
            speakingIntensity = 0.92f,
            isFreemodelStreaming = true,
            streamingReply = com.example.ui.StreamingReplyState(
                text = "Haan, main samajh rahi hoon...",
                providerName = "Freemodel.in",
                modelId = "claude-haiku-5.5",
                ttftMs = 120L,
                intensity = 0.92f,
                isFreemodel = true
            )
        )
        composeRule.waitForIdle()

        composeRule.onNodeWithText("SPEAKING • FREEMODEL", substring = true).assertExists()
        val speakingBounds = composeRule.onNodeWithTag("holo_avatar_stage").fetchSemanticsNode().boundsInRoot
        assertEquals(initialBounds.top, speakingBounds.top, 0.5f)
        assertEquals(initialBounds.height, speakingBounds.height, 0.5f)
    }
}
