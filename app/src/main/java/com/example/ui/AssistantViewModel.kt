package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.JoyaAppContainer
import com.example.JoyaApplication
import com.example.commands.ContactLookupResult
import com.example.commands.InputSource
import com.example.commands.LocalCommandIntent
import com.example.commands.LocalCommandRouter
import com.example.data.local.JoyaAppSettings
import com.example.model.AiProviderConfig
import com.example.model.AvatarState
import com.example.model.ChatMessage
import com.example.model.ConfirmationActionType
import com.example.model.ContactMatch
import com.example.model.DeviceCapabilitiesStatus
import com.example.model.JoyaMode
import com.example.model.KeyStorageMode
import com.example.model.MemoryFact
import com.example.model.MessageRole
import com.example.model.OrbListeningState
import com.example.model.OutgoingContextPreview
import com.example.model.PendingConfirmation
import com.example.model.PendingDisambiguation
import com.example.model.ScreenCapturePreview
import com.example.model.VoiceEngineType
import com.example.model.VoiceSettings
import com.example.network.AiCompletionOutcome
import com.example.network.ChatPromptMessage
import com.example.network.ModelFetchResult
import com.example.network.ProviderTestResult
import com.example.service.JoyaCallScreeningService
import com.example.service.JoyaOverlayService
import com.example.service.JoyaScreenReaderService
import com.example.voice.AvailablePhoneLanguage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import okhttp3.Call
import java.util.UUID

data class StreamingReplyState(
    val text: String,
    val providerName: String,
    val modelId: String,
    val ttftMs: Long?,
    val intensity: Float = 0.55f,
    val isFreemodel: Boolean = false
)

data class AssistantUiState(
    val settings: JoyaAppSettings = JoyaAppSettings(),
    val providers: List<AiProviderConfig> = emptyList(),
    val voiceSettings: VoiceSettings = VoiceSettings(),
    val messages: List<ChatMessage> = emptyList(),
    val memoryFacts: List<MemoryFact> = emptyList(),
    val streamingReply: StreamingReplyState? = null,
    val avatarState: AvatarState = AvatarState.IDLE,
    val speakingIntensity: Float = 0f,
    val isFreemodelStreaming: Boolean = false,
    val isProcessing: Boolean = false,
    val partialVoiceText: String = "",
    val pendingConfirmation: PendingConfirmation? = null,
    val pendingDisambiguation: PendingDisambiguation? = null,
    val screenPreview: ScreenCapturePreview? = null,
    val capabilities: DeviceCapabilitiesStatus = DeviceCapabilitiesStatus(),
    val availableLanguages: List<AvailablePhoneLanguage> = emptyList(),
    val voiceEngineStatus: String = "Android TTS Ready",
    val isOverlayRunning: Boolean = false,
    val orbListeningState: OrbListeningState = OrbListeningState.STOPPED,
    val mediaActiveDuringListen: Boolean = false,
    val lastScreenedCall: String? = null,
    val statusBanner: String? = null,
    val providerBusyIds: Set<String> = emptySet(),
    val providerMessages: Map<String, String> = emptyMap(),
    val exportedMemoryJson: String? = null
) {
    val activeProvider: AiProviderConfig?
        get() = providers.filter { it.isEnabled }.minByOrNull { it.sortOrder }

    fun buildOutgoingContextPreview(recentLimit: Int = 8): OutgoingContextPreview {
        val provider = activeProvider
        val recentCount = messages.takeLast(recentLimit).size
        return OutgoingContextPreview(
            mode = settings.activeMode,
            languageLabel = settings.defaultLanguageTag,
            memoryFacts = memoryFacts,
            recentMessagesCount = recentCount,
            includedScreenSnippet = screenPreview?.text?.take(180),
            providerName = provider?.name ?: "None enabled",
            modelId = provider?.modelId ?: "—",
            fallbackApproved = settings.allowCrossProviderFallback
        )
    }
}

class AssistantViewModel(application: Application) : AndroidViewModel(application) {
    private val container: JoyaAppContainer = (application as JoyaApplication).container
    private val repository = container.repository
    private val executor = container.deviceActionExecutor
    private val voiceManager = container.voiceManager
    private val speechManager = container.speechCaptureManager

    private val sessionOnlyMessages = MutableStateFlow<List<ChatMessage>>(emptyList())
    private val streamingReply = MutableStateFlow<StreamingReplyState?>(null)
    private val isThinking = MutableStateFlow(false)
    private val isListeningSingle = MutableStateFlow(false)
    private val partialVoiceText = MutableStateFlow("")
    private val pendingConfirmation = MutableStateFlow<PendingConfirmation?>(null)
    private val pendingDisambiguation = MutableStateFlow<PendingDisambiguation?>(null)
    private val localScreenPreview = MutableStateFlow<ScreenCapturePreview?>(null)
    private val capabilities = MutableStateFlow(executor.inspectCapabilities())
    private val statusBanner = MutableStateFlow<String?>(null)
    private val providerBusyIds = MutableStateFlow<Set<String>>(emptySet())
    private val providerMessages = MutableStateFlow<Map<String, String>>(emptyMap())
    private val exportedMemoryJson = MutableStateFlow<String?>(null)

    private var activeCall: Call? = null
    private var activeAiJob: Job? = null
    private val executedConfirmationIds = HashSet<String>()
    private var lastSubmissionSignature: Pair<String, Long>? = null
    private var deferredPendingContactAction: Pair<ConfirmationActionType, String>? = null
    private var deferredWhatsAppBody: String? = null

    val uiState: StateFlow<AssistantUiState> = combine(
        repository.settingsFlow,
        repository.providersFlow,
        repository.voiceSettingsFlow,
        repository.messagesFlow,
        sessionOnlyMessages,
        repository.memoryFactsFlow,
        streamingReply,
        isThinking,
        isListeningSingle,
        voiceManager.isSpeaking,
        partialVoiceText,
        pendingConfirmation,
        pendingDisambiguation,
        localScreenPreview,
        JoyaScreenReaderService.latestPreview,
        capabilities,
        voiceManager.availableLanguages,
        voiceManager.lastEngineStatus,
        JoyaOverlayService.isOverlayRunning,
        speechManager.listeningState,
        speechManager.mediaActiveDuringListen,
        JoyaCallScreeningService.lastScreenedCall,
        statusBanner,
        providerBusyIds,
        providerMessages,
        exportedMemoryJson
    ) { values ->
        val settings = values[0] as JoyaAppSettings
        @Suppress("UNCHECKED_CAST")
        val providers = values[1] as List<AiProviderConfig>
        val voiceSettings = values[2] as VoiceSettings
        @Suppress("UNCHECKED_CAST")
        val persistedMsgs = values[3] as List<ChatMessage>
        @Suppress("UNCHECKED_CAST")
        val sessionMsgs = values[4] as List<ChatMessage>
        @Suppress("UNCHECKED_CAST")
        val memoryFacts = values[5] as List<MemoryFact>
        val streaming = values[6] as StreamingReplyState?
        val thinking = values[7] as Boolean
        val listening = values[8] as Boolean
        val speaking = values[9] as Boolean
        val partialVoice = values[10] as String
        val confirm = values[11] as PendingConfirmation?
        val disambig = values[12] as PendingDisambiguation?
        val localPreview = values[13] as ScreenCapturePreview?
        val servicePreview = values[14] as ScreenCapturePreview?
        val caps = values[15] as DeviceCapabilitiesStatus
        @Suppress("UNCHECKED_CAST")
        val langs = values[16] as List<AvailablePhoneLanguage>
        val engineStatus = values[17] as String
        val overlayOn = values[18] as Boolean
        val orbState = values[19] as OrbListeningState
        val mediaActive = values[20] as Boolean
        val screenedCall = values[21] as String?
        val banner = values[22] as String?
        @Suppress("UNCHECKED_CAST")
        val busyIds = values[23] as Set<String>
        @Suppress("UNCHECKED_CAST")
        val pMsgs = values[24] as Map<String, String>
        val exported = values[25] as String?

        val avatar = when {
            listening || orbState == OrbListeningState.CAPTURING_COMMAND -> AvatarState.LISTENING
            thinking -> AvatarState.THINKING
            speaking || streaming != null -> AvatarState.SPEAKING
            else -> AvatarState.IDLE
        }

        val effectiveSpeakingIntensity = when {
            streaming != null -> streaming.intensity
            speaking -> 0.62f
            else -> 0f
        }

        val combinedMessages = if (settings.saveChatHistory) persistedMsgs else sessionMsgs

        AssistantUiState(
            settings = settings,
            providers = providers,
            voiceSettings = voiceSettings,
            messages = combinedMessages,
            memoryFacts = memoryFacts,
            streamingReply = streaming,
            avatarState = avatar,
            speakingIntensity = effectiveSpeakingIntensity,
            isFreemodelStreaming = streaming?.isFreemodel == true,
            isProcessing = thinking,
            partialVoiceText = partialVoice,
            pendingConfirmation = confirm,
            pendingDisambiguation = disambig,
            screenPreview = localPreview ?: servicePreview,
            capabilities = caps,
            availableLanguages = langs,
            voiceEngineStatus = engineStatus,
            isOverlayRunning = overlayOn,
            orbListeningState = orbState,
            mediaActiveDuringListen = mediaActive,
            lastScreenedCall = screenedCall,
            statusBanner = banner,
            providerBusyIds = busyIds,
            providerMessages = pMsgs,
            exportedMemoryJson = exported
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000),
        initialValue = AssistantUiState()
    )

    init {
        refreshCapabilities()
        viewModelScope.launch {
            container.externalCommands.collect { event ->
                submitInput(event.text, event.source)
            }
        }
    }

    fun refreshCapabilities() {
        capabilities.value = executor.inspectCapabilities()
        voiceManager.refreshAvailableLanguages()
    }

    fun clearStatusBanner() {
        statusBanner.value = null
    }

    fun selectMode(mode: JoyaMode) {
        viewModelScope.launch {
            repository.setActiveMode(mode)
            if (mode == JoyaMode.EMOTIONAL_SUPPORT) {
                val promptMsg = when (uiState.value.settings.defaultLanguageTag) {
                    "hi-IN" -> "Main yahan hoon aur sun rahi hoon. Kya aap chahte hain ki main bas dhyaan se sunu, ya hum milkar samasya ka hal sochein? Main ek AI hoon, isliye zaroorat ho toh kisi bharosemand dost, parivar ya expert se bhi zaroor baat karein."
                    "en-IN", "en-US" -> "I am here with you. Would you prefer someone to simply listen right now, or would you like help working through what is on your mind? I am an AI assistant, so for deeper support please also consider reaching out to a trusted person or professional."
                    else -> "Main yahan hoon. Kya aap chahte hain ki main bas aapki baat sunu, ya hum milkar problem solve karein? Main ek AI hoon — jab bhi zaroori lage, kisi trusted dost ya family member se bhi support lena achha rehta hai."
                }
                emitAssistantMessage(
                    text = promptMsg,
                    localLatencyMs = 1L,
                    speakReply = false
                )
            }
        }
    }

    fun submitInput(rawText: String, source: InputSource = InputSource.USER_TYPED) {
        val text = rawText.trim()
        if (text.isEmpty()) return

        // Anti-duplication guard for rapid double-tap / retry bursts within 900ms
        val now = System.currentTimeMillis()
        val prev = lastSubmissionSignature
        if (prev != null && prev.first.equals(text, ignoreCase = true) && (now - prev.second) < 900L) {
            return
        }
        lastSubmissionSignature = text to now

        // Never allow untrusted screen/webpage/notification content to masquerade as confirmation
        if (source == InputSource.EXTERNAL_UNTRUSTED) {
            handleIncomingSharedText(text, "Shared Text")
            return
        }

        val localStartNs = System.nanoTime()
        val hasConfirm = pendingConfirmation.value != null
        val intent = LocalCommandRouter.parse(
            rawText = text,
            hasPendingConfirmation = hasConfirm,
            inputSource = source
        )
        val parseLatencyMs = ((System.nanoTime() - localStartNs) / 1_000_000L).coerceAtLeast(1L)

        // Show immediate user feedback in chat
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = MessageRole.USER,
            content = text,
            mode = uiState.value.settings.activeMode
        )
        viewModelScope.launch { appendChatMessage(userMsg) }

        when (intent) {
            is LocalCommandIntent.ConfirmPendingAction -> confirmPendingAction()
            is LocalCommandIntent.CancelPendingAction -> cancelPendingAction("Cancelled as requested.")
            is LocalCommandIntent.OpenYouTube -> {
                val report = executor.openYouTube()
                val totalLocal = ((System.nanoTime() - localStartNs) / 1_000_000L).coerceAtLeast(1L)
                emitAssistantMessage(report.exactOutcome, localLatencyMs = totalLocal)
            }
            is LocalCommandIntent.SearchYouTube -> {
                val report = executor.searchYouTube(intent.query)
                val totalLocal = ((System.nanoTime() - localStartNs) / 1_000_000L).coerceAtLeast(1L)
                emitAssistantMessage(report.exactOutcome, localLatencyMs = totalLocal)
            }
            is LocalCommandIntent.MediaControl -> {
                val report = executor.executeMediaControl(intent.type)
                val totalLocal = ((System.nanoTime() - localStartNs) / 1_000_000L).coerceAtLeast(1L)
                emitAssistantMessage(report.exactOutcome, localLatencyMs = totalLocal)
            }
            is LocalCommandIntent.PrepareWhatsAppDraft -> {
                stageContactAction(
                    actionType = ConfirmationActionType.WHATSAPP_DRAFT,
                    recipientQuery = intent.recipientQuery,
                    draftBody = intent.messageBody,
                    localStartNs = localStartNs
                )
            }
            is LocalCommandIntent.PrepareDialContact -> {
                stageContactAction(
                    actionType = ConfirmationActionType.DIAL_CONTACT,
                    recipientQuery = intent.recipientQuery,
                    draftBody = null,
                    localStartNs = localStartNs
                )
            }
            is LocalCommandIntent.ReadScreen -> handleReadScreenRequest(localStartNs)
            is LocalCommandIntent.RememberFact -> {
                viewModelScope.launch {
                    repository.addMemoryFact(intent.factText)
                    val totalLocal = ((System.nanoTime() - localStartNs) / 1_000_000L).coerceAtLeast(1L)
                    emitAssistantMessage(
                        "Saved to local Memory: \"${intent.factText}\"",
                        localLatencyMs = totalLocal
                    )
                }
            }
            is LocalCommandIntent.RecallMemory -> {
                viewModelScope.launch {
                    val facts = repository.getAllMemoryFactsOnce()
                    val totalLocal = ((System.nanoTime() - localStartNs) / 1_000_000L).coerceAtLeast(1L)
                    val msg = if (facts.isEmpty()) {
                        "I don't have any saved personal memory facts yet. Say \"Remember this: ...\" anytime."
                    } else {
                        "Here is what I remember locally:\n" + facts.joinToString("\n") { "• ${it.content}" }
                    }
                    emitAssistantMessage(msg, localLatencyMs = totalLocal)
                }
            }
            is LocalCommandIntent.ForgetLastMemory -> {
                viewModelScope.launch {
                    val removed = repository.forgetLastMemoryFact()
                    val totalLocal = ((System.nanoTime() - localStartNs) / 1_000_000L).coerceAtLeast(1L)
                    val msg = if (removed) {
                        "Forgot the most recent saved memory fact."
                    } else {
                        "There are no saved memory facts to forget."
                    }
                    emitAssistantMessage(msg, localLatencyMs = totalLocal)
                }
            }
            is LocalCommandIntent.SendToAi -> {
                sendPromptToAi(
                    userText = intent.promptText,
                    localRoutingMs = parseLatencyMs,
                    optionalScreenContext = null
                )
            }
        }
    }

    private fun stageContactAction(
        actionType: ConfirmationActionType,
        recipientQuery: String,
        draftBody: String?,
        localStartNs: Long
    ) {
        when (val lookup = executor.lookupContacts(recipientQuery)) {
            is ContactLookupResult.PermissionDenied -> {
                deferredPendingContactAction = actionType to recipientQuery
                deferredWhatsAppBody = draftBody
                refreshCapabilities()
                val totalLocal = ((System.nanoTime() - localStartNs) / 1_000_000L).coerceAtLeast(1L)
                emitAssistantMessage(
                    "Contacts permission is needed to resolve \"$recipientQuery\". Tap Grant Contacts Permission above, or for WhatsApp you can still review a generic draft.",
                    localLatencyMs = totalLocal
                )
                if (actionType == ConfirmationActionType.WHATSAPP_DRAFT && !draftBody.isNullOrBlank()) {
                    pendingConfirmation.value = PendingConfirmation(
                        requestId = UUID.randomUUID().toString(),
                        actionType = ConfirmationActionType.WHATSAPP_DRAFT,
                        recipientName = recipientQuery,
                        recipientNumber = null,
                        draftBody = draftBody,
                        summaryText = "Open WhatsApp draft for \"$recipientQuery\" (without contact number lookup): \"$draftBody\""
                    )
                }
            }
            is ContactLookupResult.Empty -> {
                val totalLocal = ((System.nanoTime() - localStartNs) / 1_000_000L).coerceAtLeast(1L)
                if (actionType == ConfirmationActionType.WHATSAPP_DRAFT && !draftBody.isNullOrBlank()) {
                    pendingConfirmation.value = PendingConfirmation(
                        requestId = UUID.randomUUID().toString(),
                        actionType = ConfirmationActionType.WHATSAPP_DRAFT,
                        recipientName = recipientQuery,
                        recipientNumber = null,
                        draftBody = draftBody,
                        summaryText = "No exact contact named \"$recipientQuery\" found. Open WhatsApp text draft anyway?"
                    )
                    emitAssistantMessage(
                        "No contact matched \"$recipientQuery\". Review the draft card and tap Yes / Haan to open WhatsApp chooser, or No / Nahi to cancel.",
                        localLatencyMs = totalLocal
                    )
                } else {
                    emitAssistantMessage(
                        "No contact matching \"$recipientQuery\" was found in your phone contacts.",
                        localLatencyMs = totalLocal
                    )
                }
            }
            is ContactLookupResult.Found -> {
                val totalLocal = ((System.nanoTime() - localStartNs) / 1_000_000L).coerceAtLeast(1L)
                if (lookup.matches.size == 1) {
                    val match = lookup.matches.first()
                    stageSingleConfirmation(actionType, match, draftBody)
                    val prompt = if (actionType == ConfirmationActionType.WHATSAPP_DRAFT) {
                        "Draft ready for ${match.displayName} (${match.phoneNumber}): \"$draftBody\". Confirm Yes / Haan to open WhatsApp."
                    } else {
                        "Matched ${match.displayName} (${match.phoneNumber}). Confirm Yes / Haan to open the dialer."
                    }
                    emitAssistantMessage(prompt, localLatencyMs = totalLocal)
                } else {
                    pendingConfirmation.value = null
                    pendingDisambiguation.value = PendingDisambiguation(
                        requestId = UUID.randomUUID().toString(),
                        actionType = actionType,
                        queryName = recipientQuery,
                        draftBody = draftBody,
                        matches = lookup.matches
                    )
                    emitAssistantMessage(
                        "Found ${lookup.matches.size} contacts matching \"$recipientQuery\". Choose the right contact below before confirming.",
                        localLatencyMs = totalLocal
                    )
                }
            }
        }
    }

    fun selectDisambiguatedContact(contact: ContactMatch) {
        val disambig = pendingDisambiguation.value ?: return
        pendingDisambiguation.value = null
        stageSingleConfirmation(disambig.actionType, contact, disambig.draftBody)
    }

    fun cancelDisambiguation() {
        pendingDisambiguation.value = null
        emitAssistantMessage("Contact selection cancelled.")
    }

    private fun stageSingleConfirmation(
        actionType: ConfirmationActionType,
        contact: ContactMatch,
        draftBody: String?
    ) {
        pendingConfirmation.value = PendingConfirmation(
            requestId = UUID.randomUUID().toString(),
            actionType = actionType,
            recipientName = contact.displayName,
            recipientNumber = contact.phoneNumber,
            draftBody = draftBody,
            summaryText = when (actionType) {
                ConfirmationActionType.WHATSAPP_DRAFT ->
                    "WhatsApp to ${contact.displayName} (${contact.phoneNumber}): \"${draftBody.orEmpty()}\""
                ConfirmationActionType.DIAL_CONTACT ->
                    "Open dialer for ${contact.displayName} (${contact.phoneNumber})"
            }
        )
    }

    /**
     * Cancels pending confirmation if the recipient or draft message changes after staging,
     * preventing stale spoken confirmation from executing altered content.
     */
    fun onPendingDraftEdited(newRecipient: String, newBody: String) {
        val current = pendingConfirmation.value ?: return
        if (newRecipient != current.recipientName || newBody != (current.draftBody ?: "")) {
            pendingConfirmation.value = null
            emitAssistantMessage("Recipient or draft text changed — pending confirmation was automatically cancelled for safety.")
        }
    }

    fun confirmPendingAction() {
        val pending = pendingConfirmation.value ?: return
        if (!executedConfirmationIds.add(pending.requestId)) {
            return
        }
        pendingConfirmation.value = null

        val report = when (pending.actionType) {
            ConfirmationActionType.WHATSAPP_DRAFT -> executor.openWhatsAppDraft(
                recipientName = pending.recipientName,
                phoneNumber = pending.recipientNumber,
                messageBody = pending.draftBody.orEmpty()
            )
            ConfirmationActionType.DIAL_CONTACT -> executor.openDialer(
                recipientName = pending.recipientName,
                phoneNumber = pending.recipientNumber.orEmpty()
            )
        }
        emitAssistantMessage(report.exactOutcome, localLatencyMs = 2L)
    }

    fun cancelPendingAction(reason: String = "Action cancelled.") {
        if (pendingConfirmation.value != null || pendingDisambiguation.value != null) {
            pendingConfirmation.value = null
            pendingDisambiguation.value = null
            emitAssistantMessage(reason, localLatencyMs = 1L)
        }
    }

    fun onContactsPermissionResult(granted: Boolean) {
        refreshCapabilities()
        val deferred = deferredPendingContactAction
        val body = deferredWhatsAppBody
        deferredPendingContactAction = null
        deferredWhatsAppBody = null
        if (granted && deferred != null) {
            stageContactAction(deferred.first, deferred.second, body, System.nanoTime())
        } else if (!granted && deferred != null) {
            emitAssistantMessage("Contacts permission denied. Cannot resolve saved contact numbers.")
        }
    }

    fun handleIncomingSharedText(sharedText: String, sourceLabel: String) {
        val clean = sharedText.trim()
        if (clean.isEmpty()) return
        localScreenPreview.value = ScreenCapturePreview(
            text = clean.take(3500),
            sourceLabel = sourceLabel,
            skippedSensitiveCount = 0,
            isProtectedBlocked = false
        )
        statusBanner.value = "Text received from $sourceLabel. Review the preview before sending to an AI provider."
    }

    fun handleReadScreenRequest(localStartNs: Long = System.nanoTime()) {
        refreshCapabilities()
        if (!JoyaScreenReaderService.isServiceRunning()) {
            val totalLocal = ((System.nanoTime() - localStartNs) / 1_000_000L).coerceAtLeast(1L)
            emitAssistantMessage(
                "Screen Reader Accessibility permission is currently off. You can either select text in any app and tap \"Ask JOYA\" (zero extra permission), or enable JOYA Screen Reader in Settings → Permissions & Orb.",
                localLatencyMs = totalLocal
            )
            return
        }
        val capture = JoyaScreenReaderService.requestCapture()
        val totalLocal = ((System.nanoTime() - localStartNs) / 1_000_000L).coerceAtLeast(1L)
        if (capture == null || capture.isProtectedBlocked) {
            emitAssistantMessage(
                "Could not read visible text (screen may be protected or blocked by the active app).",
                localLatencyMs = totalLocal
            )
        } else {
            localScreenPreview.value = capture
            emitAssistantMessage(
                "Captured visible text preview (${capture.skippedSensitiveCount} sensitive/password fields skipped). Review it before sharing with AI.",
                localLatencyMs = totalLocal
            )
        }
    }

    fun updateScreenPreviewText(newText: String) {
        val current = uiState.value.screenPreview ?: return
        localScreenPreview.value = current.copy(text = newText)
    }

    fun discardScreenPreview() {
        localScreenPreview.value = null
        JoyaScreenReaderService.clearCapturedPreview()
    }

    fun stopScreenAccessCompletely() {
        discardScreenPreview()
        JoyaScreenReaderService.stopScreenAccess()
        refreshCapabilities()
        emitAssistantMessage("Screen reader access stopped and captured preview cleared.")
    }

    fun discussScreenPreviewWithAi(question: String) {
        val preview = uiState.value.screenPreview ?: return
        val prompt = question.trim().ifEmpty { "Summarize and explain this screen content simply." }
        val userMsg = ChatMessage(
            id = UUID.randomUUID().toString(),
            role = MessageRole.USER,
            content = "$prompt\n[Approved screen snippet: ${preview.text.take(120)}…]",
            mode = uiState.value.settings.activeMode
        )
        viewModelScope.launch { appendChatMessage(userMsg) }
        // Keep captured screen content out of long-term memory by default: only pass in this ephemeral request
        val snapshotText = preview.text
        discardScreenPreview()
        sendPromptToAi(
            userText = prompt,
            localRoutingMs = 1L,
            optionalScreenContext = snapshotText
        )
    }

    private fun sendPromptToAi(
        userText: String,
        localRoutingMs: Long,
        optionalScreenContext: String?
    ) {
        activeAiJob?.cancel()
        activeCall?.cancel()
        isThinking.value = true
        streamingReply.value = null

        activeAiJob = viewModelScope.launch {
            val state = uiState.value
            val mode = state.settings.activeMode
            val languageInstruction = when (state.settings.defaultLanguageTag) {
                "hi-IN" -> "Respond primarily in clear, natural Hindi (Devanagari or friendly conversational Hindi)."
                "en-IN", "en-US" -> "Respond in clear, natural English."
                else -> "Respond naturally in Hinglish (or match Hindi/English if the user writes in one)."
            }

            val memoryBlock = if (state.memoryFacts.isNotEmpty()) {
                "\nUser Memory Facts (local):\n" + state.memoryFacts.joinToString("\n") { "- ${it.content}" }
            } else ""

            val systemPrompt = buildString {
                append(mode.systemPrompt)
                append("\n")
                append(languageInstruction)
                append(memoryBlock)
            }

            val promptMessages = mutableListOf(ChatPromptMessage("system", systemPrompt))
            state.messages
                .filter { it.role == MessageRole.USER || it.role == MessageRole.ASSISTANT }
                .takeLast(8)
                .forEach { msg ->
                    val role = if (msg.role == MessageRole.USER) "user" else "assistant"
                    promptMessages.add(ChatPromptMessage(role, msg.content))
                }

            val finalUserPrompt = if (!optionalScreenContext.isNullOrBlank()) {
                "$userText\n\n[User-approved screen text for this request only — do not store]:\n$optionalScreenContext"
            } else {
                userText
            }
            promptMessages.add(ChatPromptMessage("user", finalUserPrompt))

            var lastChunkAtMs = System.currentTimeMillis()
            var lastTextLength = 0
            val decayJob = viewModelScope.launch {
                while (true) {
                    kotlinx.coroutines.delay(110L)
                    val current = streamingReply.value ?: continue
                    val silenceMs = System.currentTimeMillis() - lastChunkAtMs
                    val decayed = com.example.network.StreamIntensityCalculator.decayAfterPause(
                        current.intensity,
                        silenceMs
                    )
                    if (decayed != current.intensity) {
                        streamingReply.value = current.copy(intensity = decayed)
                    }
                }
            }

            val outcome = try {
                repository.completeConversation(
                    promptMessages = promptMessages,
                    onActiveCall = { call -> activeCall = call },
                    onStreamChunk = { progress ->
                        isThinking.value = false
                        val nowMs = System.currentTimeMillis()
                        val deltaChars = (progress.partialText.length - lastTextLength).coerceAtLeast(1)
                        val elapsedMs = (nowMs - lastChunkAtMs).coerceAtLeast(16L)
                        lastTextLength = progress.partialText.length
                        lastChunkAtMs = nowMs

                        val prevIntensity = streamingReply.value?.intensity ?: 0.45f
                        val nextIntensity = com.example.network.StreamIntensityCalculator.updateFromDelta(
                            deltaChars = deltaChars,
                            elapsedMs = elapsedMs,
                            previousIntensity = prevIntensity,
                            isFreemodel = progress.isFreemodel
                        )
                        streamingReply.value = StreamingReplyState(
                            text = progress.partialText,
                            providerName = progress.providerName,
                            modelId = progress.modelId,
                            ttftMs = progress.ttftMs,
                            intensity = nextIntensity,
                            isFreemodel = progress.isFreemodel
                        )
                    }
                )
            } finally {
                decayJob.cancel()
            }

            isThinking.value = false
            streamingReply.value = null
            activeCall = null

            when (outcome) {
                is AiCompletionOutcome.Success -> {
                    val providerTag = if (outcome.usedFallback) {
                        "${outcome.providerName} (Fallback)"
                    } else {
                        outcome.providerName
                    }
                    emitAssistantMessage(
                        text = outcome.text,
                        providerName = providerTag,
                        modelUsed = outcome.resolvedModel,
                        localLatencyMs = localRoutingMs,
                        aiTtftMs = outcome.ttftMs,
                        totalLatencyMs = outcome.totalMs
                    )
                }
                is AiCompletionOutcome.Failure -> {
                    val errText = outcome.errors.joinToString("\n")
                    emitAssistantMessage(
                        text = errText,
                        providerName = "Provider Error",
                        localLatencyMs = localRoutingMs,
                        speakReply = false
                    )
                }
                is AiCompletionOutcome.Cancelled -> {
                    emitAssistantMessage(
                        text = "Response interrupted.",
                        localLatencyMs = localRoutingMs,
                        speakReply = false
                    )
                }
            }
        }
    }

    private fun emitAssistantMessage(
        text: String,
        providerName: String = "Local JOYA",
        modelUsed: String? = null,
        localLatencyMs: Long? = null,
        aiTtftMs: Long? = null,
        totalLatencyMs: Long? = null,
        speakReply: Boolean = true
    ) {
        container.updateLastAssistantReply(text)
        viewModelScope.launch {
            val currentSettings = uiState.value.settings
            var voiceEngineLabel: String? = null

            if (speakReply && currentSettings.autoSpeakReplies) {
                val elKey = repository.getElevenLabsKey()
                val voiceOutcome = voiceManager.speak(
                    text = text,
                    settings = uiState.value.voiceSettings,
                    elevenLabsApiKey = elKey
                )
                voiceEngineLabel = voiceOutcome.engineUsed
            }

            val assistantMsg = ChatMessage(
                id = UUID.randomUUID().toString(),
                role = MessageRole.ASSISTANT,
                content = text,
                mode = currentSettings.activeMode,
                providerName = providerName,
                modelUsed = modelUsed,
                voiceEngineUsed = voiceEngineLabel,
                localLatencyMs = localLatencyMs,
                aiTtftMs = aiTtftMs,
                totalLatencyMs = totalLatencyMs
            )
            appendChatMessage(assistantMsg)
        }
    }

    private suspend fun appendChatMessage(message: ChatMessage) {
        if (uiState.value.settings.saveChatHistory) {
            repository.appendMessage(message, persist = true)
        } else {
            sessionOnlyMessages.value = sessionOnlyMessages.value + message
        }
    }

    fun startSingleVoiceCapture() {
        isListeningSingle.value = true
        partialVoiceText.value = ""
        speechManager.startSingleCapture(
            languageTag = uiState.value.settings.defaultLanguageTag,
            onPartial = { partial -> partialVoiceText.value = partial },
            onFinal = { finalTranscript ->
                isListeningSingle.value = false
                partialVoiceText.value = ""
                submitInput(finalTranscript, InputSource.USER_VOICE)
            },
            onError = { err ->
                isListeningSingle.value = false
                partialVoiceText.value = ""
                statusBanner.value = err
            }
        )
    }

    fun interruptAll() {
        activeAiJob?.cancel()
        activeCall?.cancel()
        activeCall = null
        isThinking.value = false
        streamingReply.value = null
        isListeningSingle.value = false
        partialVoiceText.value = ""
        voiceManager.stopSpeaking()
        if (!uiState.value.isOverlayRunning) {
            speechManager.stopAndRelease()
        }
    }

    // --- Settings → AI Providers ---

    fun saveProvider(
        id: String?,
        name: String,
        baseUrl: String,
        modelId: String,
        isEnabled: Boolean,
        newApiKey: String?,
        storageMode: KeyStorageMode
    ) {
        viewModelScope.launch {
            val res = repository.saveProvider(id, name, baseUrl, modelId, isEnabled, newApiKey, storageMode)
            res.onFailure {
                statusBanner.value = it.message ?: "Failed to save provider"
            }.onSuccess {
                statusBanner.value = "Saved ${it.name} (${it.storageMode.label})."
            }
        }
    }

    fun clearProviderKey(providerId: String) {
        viewModelScope.launch {
            repository.clearProviderKey(providerId)
            providerMessages.value = providerMessages.value + (providerId to "API key cleared.")
        }
    }

    fun toggleProviderEnabled(providerId: String, enabled: Boolean) {
        viewModelScope.launch { repository.toggleProviderEnabled(providerId, enabled) }
    }

    fun moveProvider(providerId: String, moveUp: Boolean) {
        viewModelScope.launch { repository.moveProvider(providerId, moveUp) }
    }

    fun deleteProvider(providerId: String) {
        viewModelScope.launch { repository.deleteProvider(providerId) }
    }

    fun selectProviderModel(providerId: String, modelId: String) {
        viewModelScope.launch { repository.selectProviderModel(providerId, modelId) }
    }

    fun fetchModels(providerId: String) {
        viewModelScope.launch {
            providerBusyIds.value = providerBusyIds.value + providerId
            when (val res = repository.fetchModelsForProvider(providerId)) {
                is ModelFetchResult.Success -> {
                    val freeCount = res.models.count { it.isFree }
                    providerMessages.value = providerMessages.value +
                        (providerId to "Fetched ${res.models.size} models ($freeCount free).")
                }
                is ModelFetchResult.Failure -> {
                    providerMessages.value = providerMessages.value + (providerId to res.errorMessage)
                }
            }
            providerBusyIds.value = providerBusyIds.value - providerId
        }
    }

    fun testProvider(providerId: String) {
        viewModelScope.launch {
            providerBusyIds.value = providerBusyIds.value + providerId
            when (val res = repository.testProviderLatency(providerId)) {
                is ProviderTestResult.Success -> {
                    providerMessages.value = providerMessages.value +
                        (providerId to "OK in ${res.latencyMs} ms • Model: ${res.resolvedModel}")
                }
                is ProviderTestResult.Failure -> {
                    providerMessages.value = providerMessages.value + (providerId to res.errorMessage)
                }
            }
            providerBusyIds.value = providerBusyIds.value - providerId
        }
    }

    fun setAllowCrossProviderFallback(allow: Boolean) {
        viewModelScope.launch { repository.setAllowCrossProviderFallback(allow) }
    }

    // --- Settings → Voice ---

    fun setPreferredVoiceEngine(engine: VoiceEngineType) {
        viewModelScope.launch { repository.setPreferredVoiceEngine(engine) }
    }

    fun setLanguageTag(tag: String) {
        viewModelScope.launch { repository.setDefaultLanguageTag(tag) }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { repository.setSpeechRate(rate) }
    }

    fun setAutoSpeakReplies(enabled: Boolean) {
        viewModelScope.launch { repository.setAutoSpeakReplies(enabled) }
    }

    fun saveElevenLabsConfig(
        voiceId: String,
        modelId: String,
        newApiKey: String?,
        storageMode: KeyStorageMode
    ) {
        viewModelScope.launch {
            repository.saveElevenLabsSettings(voiceId, modelId, newApiKey, storageMode)
            statusBanner.value = "ElevenLabs voice settings saved."
        }
    }

    fun clearElevenLabsKey() {
        viewModelScope.launch {
            repository.clearElevenLabsKey()
            statusBanner.value = "ElevenLabs API key cleared."
        }
    }

    fun testVoiceNow() {
        viewModelScope.launch {
            val sample = when (uiState.value.settings.defaultLanguageTag) {
                "hi-IN" -> "नमस्ते, मैं जोया हूँ। आपकी आवाज़ सेटिंग्स काम कर रही हैं।"
                "en-IN", "en-US" -> "Hello, I am JOYA. Your selected voice engine is working."
                else -> "Namaste! Main JOYA hoon. Aapki Hinglish voice test ready hai."
            }
            val outcome = voiceManager.speak(
                text = sample,
                settings = uiState.value.voiceSettings,
                elevenLabsApiKey = repository.getElevenLabsKey()
            )
            statusBanner.value = if (outcome.fallbackTriggered) {
                "Played with ${outcome.engineUsed} (${outcome.errorDetail})"
            } else {
                "Played with ${outcome.engineUsed}"
            }
        }
    }

    // --- Floating Orb, Wake-Word & Call Role ---

    fun startFloatingOrbSession() {
        refreshCapabilities()
        val report = executor.startFloatingOrbService(uiState.value.settings.wakeWordOptIn)
        statusBanner.value = report.exactOutcome
    }

    fun stopFloatingOrbSession() {
        executor.stopFloatingOrbService()
        statusBanner.value = "Stopped floating JOYA orb and released microphone."
    }

    fun setWakeWordOptIn(enabled: Boolean) {
        viewModelScope.launch {
            repository.setWakeWordOptIn(enabled)
            if (uiState.value.isOverlayRunning) {
                executor.startFloatingOrbService(enabled)
            }
        }
    }

    fun testAnswerCallRoleAction() {
        val report = executor.answerIncomingCallIfSupported()
        statusBanner.value = report.exactOutcome
    }

    fun testDeclineCallRoleAction() {
        val report = executor.declineIncomingCallIfSupported()
        statusBanner.value = report.exactOutcome
    }

    fun openOverlaySettings() = executor.openOverlaySettings()
    fun openAccessibilitySettings() = executor.openAccessibilitySettings()
    fun openBatterySettings() = executor.openBatteryOptimizationSettings()
    fun createCallScreeningRoleIntent() = executor.createCallScreeningRoleIntent()

    // --- Memory Management ---

    fun setSaveChatHistory(save: Boolean) {
        viewModelScope.launch { repository.setSaveChatHistory(save) }
    }

    fun addMemoryFact(content: String, category: String = "Personal") {
        if (content.isBlank()) return
        viewModelScope.launch { repository.addMemoryFact(content, category) }
    }

    fun updateMemoryFact(id: String, content: String, category: String) {
        if (content.isBlank()) return
        viewModelScope.launch { repository.updateMemoryFact(id, content, category) }
    }

    fun deleteMemoryFact(id: String) {
        viewModelScope.launch { repository.deleteMemoryFact(id) }
    }

    fun clearAllMemory() {
        viewModelScope.launch { repository.clearAllMemoryFacts() }
    }

    fun clearChatHistory() {
        viewModelScope.launch {
            repository.clearChatHistory()
            sessionOnlyMessages.value = emptyList()
        }
    }

    fun prepareExportMemoryJson() {
        viewModelScope.launch {
            exportedMemoryJson.value = repository.exportCleanMemoryJson()
        }
    }

    fun dismissExportedJson() {
        exportedMemoryJson.value = null
    }
}
