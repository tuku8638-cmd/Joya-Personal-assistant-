package com.example.model

enum class JoyaMode(
    val displayName: String,
    val badgeLabel: String,
    val description: String,
    val systemPrompt: String
) {
    EVERYDAY(
        displayName = "Everyday",
        badgeLabel = "Everyday",
        description = "Fast bilingual help for daily tasks, reminders, and device control.",
        systemPrompt = "You are JOYA, a warm, concise, helpful bilingual AI assistant fluent in Hindi, English, and Hinglish. Match the user's language naturally."
    ),
    STUDY(
        displayName = "Study",
        badgeLabel = "Study",
        description = "Step-by-step explanations, examples, and exam prep in Hindi, English, or Hinglish.",
        systemPrompt = "You are JOYA in Study Mode. Explain concepts step-by-step with clear examples, analogies, and quick recap bullets in the user's language (Hindi, English, or Hinglish)."
    ),
    CODING(
        displayName = "Coding",
        badgeLabel = "Coding",
        description = "Clean code help, debugging, and architecture explanations.",
        systemPrompt = "You are JOYA in Coding Mode. Provide accurate, well-structured code explanations, edge-case checks, and debugging steps cleanly."
    ),
    PLANNING(
        displayName = "Planning",
        badgeLabel = "Planning",
        description = "Structured schedules, checklists, and actionable priorities.",
        systemPrompt = "You are JOYA in Planning Mode. Turn goals into practical timelines, checklists, and clear next steps in the user's language."
    ),
    EMOTIONAL_SUPPORT(
        displayName = "Emotional Support",
        badgeLabel = "Support",
        description = "Warm, non-judgmental listening or gentle problem-solving with honest AI boundaries.",
        systemPrompt = "You are JOYA in Emotional Support Mode. Respond warmly, empathetically, and naturally in the user's language (Hindi, English, or Hinglish). Early in the conversation, gently ask whether they want someone to just listen or help work through a problem together. Always be honest that you are an AI (not a human friend or clinician), and encourage reaching out to trusted friends, family, or professionals whenever feelings feel heavy or persistent."
    )
}

enum class AvatarState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING
}

enum class VoiceEngineType(val label: String) {
    ANDROID_TTS("Android TTS"),
    ELEVENLABS("ElevenLabs")
}

enum class KeyStorageMode(val label: String) {
    SESSION_ONLY("Session Only (RAM)"),
    KEYSTORE_ENCRYPTED("Encrypted (Keystore)")
}

data class AiProviderConfig(
    val id: String,
    val name: String,
    val baseUrl: String,
    val modelId: String,
    val isEnabled: Boolean,
    val sortOrder: Int,
    val lastLatencyMs: Long? = null,
    val cachedModels: List<RemoteModelInfo> = emptyList(),
    val storageMode: KeyStorageMode = KeyStorageMode.SESSION_ONLY,
    val hasKey: Boolean = false,
    val maskedKey: String = "Not set"
)

data class RemoteModelInfo(
    val id: String,
    val name: String,
    val isFree: Boolean,
    val contextLength: Int? = null
)

data class VoiceSettings(
    val preferredEngine: VoiceEngineType = VoiceEngineType.ANDROID_TTS,
    val elevenLabsVoiceId: String = "21m00Tcm4TlvDq8ikWAM",
    val elevenLabsModelId: String = "eleven_multilingual_v2",
    val languageTag: String = "hinglish",
    val speechRate: Float = 1.0f,
    val elevenLabsStorageMode: KeyStorageMode = KeyStorageMode.SESSION_ONLY,
    val hasElevenLabsKey: Boolean = false,
    val maskedElevenLabsKey: String = "Not set"
)

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM_EVENT
}

data class ChatMessage(
    val id: String,
    val role: MessageRole,
    val content: String,
    val mode: JoyaMode = JoyaMode.EVERYDAY,
    val providerName: String? = null,
    val modelUsed: String? = null,
    val voiceEngineUsed: String? = null,
    val localLatencyMs: Long? = null,
    val aiTtftMs: Long? = null,
    val totalLatencyMs: Long? = null,
    val timestamp: Long = System.currentTimeMillis()
)

data class MemoryFact(
    val id: String,
    val content: String,
    val category: String = "Personal",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

enum class ConfirmationActionType {
    WHATSAPP_DRAFT,
    DIAL_CONTACT
}

data class ContactMatch(
    val id: String,
    val displayName: String,
    val phoneNumber: String,
    val label: String = "Mobile"
)

data class PendingConfirmation(
    val requestId: String,
    val actionType: ConfirmationActionType,
    val recipientName: String,
    val recipientNumber: String?,
    val draftBody: String?,
    val summaryText: String,
    val createdAtMillis: Long = System.currentTimeMillis()
)

data class PendingDisambiguation(
    val requestId: String,
    val actionType: ConfirmationActionType,
    val queryName: String,
    val draftBody: String?,
    val matches: List<ContactMatch>
)

data class ScreenCapturePreview(
    val text: String,
    val sourceLabel: String,
    val skippedSensitiveCount: Int = 0,
    val isProtectedBlocked: Boolean = false,
    val capturedAtMillis: Long = System.currentTimeMillis()
)

data class OutgoingContextPreview(
    val mode: JoyaMode,
    val languageLabel: String,
    val memoryFacts: List<MemoryFact>,
    val recentMessagesCount: Int,
    val includedScreenSnippet: String?,
    val providerName: String,
    val modelId: String,
    val fallbackApproved: Boolean
)

enum class OrbListeningState(val label: String) {
    STOPPED("Stopped"),
    IDLE("Orb Active (Tap to Speak)"),
    WAKE_LISTENING("Listening for \"Hey Joya\""),
    CAPTURING_COMMAND("Listening to Command"),
    PAUSED("Paused"),
    AUDIO_CONFLICT("Paused — Mic Busy / Media Conflict"),
    PERMISSION_MISSING("Microphone Permission Missing")
}

data class DeviceCapabilitiesStatus(
    val hasMicPermission: Boolean = false,
    val hasNotificationPermission: Boolean = false,
    val hasOverlayPermission: Boolean = false,
    val hasContactsPermission: Boolean = false,
    val hasAnswerCallsPermission: Boolean = false,
    val isAccessibilityEnabled: Boolean = false,
    val isCallScreeningRoleHeld: Boolean = false,
    val isCallScreeningRoleSupported: Boolean = false,
    val callControlSupportSummary: String = ""
)
