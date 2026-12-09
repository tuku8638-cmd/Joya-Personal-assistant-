package com.example.commands

enum class InputSource {
    USER_TYPED,
    USER_VOICE,
    EXTERNAL_UNTRUSTED
}

enum class MediaCommandType {
    PLAY,
    PAUSE,
    VOLUME_DOWN,
    VOLUME_UP
}

sealed class LocalCommandIntent {
    data object OpenYouTube : LocalCommandIntent()
    data class SearchYouTube(val query: String) : LocalCommandIntent()
    data class MediaControl(val type: MediaCommandType) : LocalCommandIntent()
    data class PrepareWhatsAppDraft(val recipientQuery: String, val messageBody: String) : LocalCommandIntent()
    data class PrepareDialContact(val recipientQuery: String) : LocalCommandIntent()
    data object ReadScreen : LocalCommandIntent()
    data class RememberFact(val factText: String) : LocalCommandIntent()
    data object RecallMemory : LocalCommandIntent()
    data object ForgetLastMemory : LocalCommandIntent()
    data object ConfirmPendingAction : LocalCommandIntent()
    data object CancelPendingAction : LocalCommandIntent()
    data class SendToAi(val promptText: String) : LocalCommandIntent()
}

/**
 * Fast, deterministic Hindi/English/Hinglish local command router.
 * Runs locally in microseconds before touching any AI provider.
 */
object LocalCommandRouter {

    private val affirmativeWords = setOf(
        "yes", "haan", "han", "ha", "हां", "हाँ", "ji", "ji haan", "confirm", "ok", "okay", "kar do", "bhej do", "call kar do"
    )
    private val negativeWords = setOf(
        "no", "nahi", "nahin", "na", "नहीं", "मत करो", "cancel", "stop", "ruko", "mat karo", "mat bhejo", "chhodo"
    )

    fun parse(
        rawText: String,
        hasPendingConfirmation: Boolean,
        inputSource: InputSource
    ): LocalCommandIntent {
        val text = rawText.trim()
        if (text.isEmpty()) return LocalCommandIntent.SendToAi(text)
        val lower = text.lowercase()

        // Never treat untrusted screen/webpage/notification/AI text as confirmation.
        if (hasPendingConfirmation && inputSource != InputSource.EXTERNAL_UNTRUSTED) {
            val cleaned = lower.trim('.', '!', '?', ',', ' ')
            if (cleaned in affirmativeWords) {
                return LocalCommandIntent.ConfirmPendingAction
            }
            if (cleaned in negativeWords) {
                return LocalCommandIntent.CancelPendingAction
            }
        }

        // 1. Read Screen (English / Hindi / Hinglish)
        if (
            lower == "read screen" ||
            lower == "read my screen" ||
            lower == "screen padho" ||
            lower == "screen read karo" ||
            text.contains("स्क्रीन पढ़ो") ||
            text.contains("स्क्रीन पढो") ||
            lower.contains("what is on my screen")
        ) {
            return LocalCommandIntent.ReadScreen
        }

        // 2. Memory Commands: Recall / Forget / Remember
        if (
            lower.contains("what do you remember") ||
            lower.contains("mere baare mein kya yaad") ||
            lower.contains("mere bare me kya yaad") ||
            text.contains("मेरे बारे में क्या याद")
        ) {
            return LocalCommandIntent.RecallMemory
        }

        if (
            lower == "forget that" ||
            lower == "forget last" ||
            lower == "wo bhool jao" ||
            lower == "woh bhool jao" ||
            lower == "bhool jao" ||
            text.contains("भूल जाओ")
        ) {
            return LocalCommandIntent.ForgetLastMemory
        }

        extractRememberFact(text)?.let { fact ->
            return LocalCommandIntent.RememberFact(fact)
        }

        // 3. YouTube search vs open
        extractYouTubeSearch(text)?.let { query ->
            return LocalCommandIntent.SearchYouTube(query)
        }
        if (
            lower == "youtube kholo" ||
            lower == "open youtube" ||
            lower == "youtube open karo" ||
            lower == "launch youtube" ||
            text == "यूट्यूब खोलो" ||
            lower == "youtube"
        ) {
            return LocalCommandIntent.OpenYouTube
        }

        // 4. Media session & volume controls
        if (
            lower.contains("pause karo") ||
            lower.contains("video pause") ||
            lower.contains("pause video") ||
            lower.contains("pause music") ||
            lower.contains("video roko") ||
            text.contains("वीडियो रोको") ||
            text.contains("पॉज़")
        ) {
            return LocalCommandIntent.MediaControl(MediaCommandType.PAUSE)
        }
        if (
            lower == "play karo" ||
            lower.contains("video play karo") ||
            lower.contains("play video") ||
            lower.contains("resume video") ||
            lower.contains("music play karo") ||
            lower.contains("gaana chalao") ||
            text.contains("चलाओ")
        ) {
            return LocalCommandIntent.MediaControl(MediaCommandType.PLAY)
        }
        if (
            lower.contains("volume thoda kam") ||
            lower.contains("volume kam") ||
            lower.contains("volume down") ||
            lower.contains("lower volume") ||
            lower.contains("awaz kam") ||
            lower.contains("aawaz kam") ||
            text.contains("आवाज़ कम") ||
            text.contains("वॉल्यूम कम")
        ) {
            return LocalCommandIntent.MediaControl(MediaCommandType.VOLUME_DOWN)
        }
        if (
            lower.contains("volume badhao") ||
            lower.contains("volume thoda badhao") ||
            lower.contains("volume up") ||
            lower.contains("increase volume") ||
            lower.contains("awaz badhao") ||
            text.contains("आवाज़ बढ़ाओ") ||
            text.contains("वॉल्यूम बढ़ाओ")
        ) {
            return LocalCommandIntent.MediaControl(MediaCommandType.VOLUME_UP)
        }

        // 5. WhatsApp draft: "WhatsApp par Mom ko likho ki main 6 baje aaungi"
        extractWhatsAppDraft(text)?.let { (recipient, body) ->
            return LocalCommandIntent.PrepareWhatsAppDraft(recipient, body)
        }

        // 6. Dial contact: "Mom ko call karo" / "Call Mom"
        extractDialRecipient(text)?.let { recipient ->
            return LocalCommandIntent.PrepareDialContact(recipient)
        }

        return LocalCommandIntent.SendToAi(text)
    }

    private fun extractRememberFact(text: String): String? {
        val patterns = listOf(
            Regex("""^(?:remember this|remember that|please remember)\s*[:,-]?\s*(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^(?:yaad rakho|yeh yaad rakho|ye yaad rakho)\s*(?:ki|:|-)?\s*(.+)$""", RegexOption.IGNORE_CASE),
            Regex("""^याद रखो\s*(?:कि|:|-)?\s*(.+)$""")
        )
        for (regex in patterns) {
            val match = regex.find(text)
            val captured = match?.groupValues?.getOrNull(1)?.trim()
            if (!captured.isNullOrBlank()) return captured
        }
        return null
    }

    private fun extractYouTubeSearch(text: String): String? {
        val hinglish = Regex(
            """^(?:youtube|यूट्यूब)\s+(?:par|pe|per|mein|me|पर|में)\s+(.+?)\s+(?:search karo|search kar|dhundo|khojo|सर्च करो|खोजो)$""",
            RegexOption.IGNORE_CASE
        )
        hinglish.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }

        val english = Regex(
            """^(?:search|find)\s+(.+?)\s+on\s+youtube$""",
            RegexOption.IGNORE_CASE
        )
        english.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }

        val prefix = Regex(
            """^youtube\s+search\s+(.+)$""",
            RegexOption.IGNORE_CASE
        )
        prefix.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }

        return null
    }

    private fun extractWhatsAppDraft(text: String): Pair<String, String>? {
        val hinglish = Regex(
            """^(?:on\s+)?whatsapp\s+(?:par|pe|per|to|par\s+)?(.+?)\s+ko\s+(?:likho|message bhejo|message karo|bhejo)\s+(?:ki\s+)?(.+)$""",
            RegexOption.IGNORE_CASE
        )
        hinglish.find(text)?.let { m ->
            val recipient = m.groupValues[1].trim()
            val body = m.groupValues[2].trim()
            if (recipient.isNotEmpty() && body.isNotEmpty()) return recipient to body
        }

        val english = Regex(
            """^(?:send\s+)?whatsapp\s+(?:message\s+)?to\s+(.+?)\s+(?:saying|that|:)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        )
        english.find(text)?.let { m ->
            val recipient = m.groupValues[1].trim()
            val body = m.groupValues[2].trim()
            if (recipient.isNotEmpty() && body.isNotEmpty()) return recipient to body
        }

        return null
    }

    private fun extractDialRecipient(text: String): String? {
        val hinglish = Regex(
            """^(.+?)\s+ko\s+(?:call karo|phone karo|phone lagao|call lagao|कॉल करो)$""",
            RegexOption.IGNORE_CASE
        )
        hinglish.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }

        val english = Regex(
            """^(?:call|dial|phone)\s+(.+)$""",
            RegexOption.IGNORE_CASE
        )
        english.find(text)?.groupValues?.getOrNull(1)?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }

        return null
    }
}
