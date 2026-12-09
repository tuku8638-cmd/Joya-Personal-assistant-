package com.example.data

import com.example.data.local.ChatMessageDao
import com.example.data.local.ChatMessageEntity
import com.example.data.local.JoyaAppSettings
import com.example.data.local.JoyaDatabase
import com.example.data.local.JoyaPreferences
import com.example.data.local.MemoryFactDao
import com.example.data.local.MemoryFactEntity
import com.example.data.local.ProviderDao
import com.example.data.local.ProviderEntity
import com.example.model.AiProviderConfig
import com.example.model.ChatMessage
import com.example.model.JoyaMode
import com.example.model.KeyStorageMode
import com.example.model.MemoryFact
import com.example.model.MessageRole
import com.example.model.RemoteModelInfo
import com.example.model.VoiceEngineType
import com.example.model.VoiceSettings
import com.example.network.AiCompletionOutcome
import com.example.network.AiProviderClient
import com.example.network.AiProviderOrchestrator
import com.example.network.ChatPromptMessage
import com.example.network.ModelFetchResult
import com.example.network.ProviderTestResult
import com.example.security.AndroidKeystoreSecretVault
import com.example.security.SecretStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import okhttp3.Call
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

class JoyaRepository(
    private val providerDao: ProviderDao,
    private val chatMessageDao: ChatMessageDao,
    private val memoryFactDao: MemoryFactDao,
    private val preferences: JoyaPreferences,
    private val secretStore: SecretStore,
    private val aiClient: AiProviderClient = AiProviderClient(),
    private val orchestrator: AiProviderOrchestrator = AiProviderOrchestrator(aiClient, secretStore)
) {
    val settingsFlow: Flow<JoyaAppSettings> = preferences.settingsFlow

    val providersFlow: Flow<List<AiProviderConfig>> = providerDao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    val messagesFlow: Flow<List<ChatMessage>> = chatMessageDao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    val memoryFactsFlow: Flow<List<MemoryFact>> = memoryFactDao.observeAll().map { entities ->
        entities.map { it.toDomain() }
    }

    val voiceSettingsFlow: Flow<VoiceSettings> = preferences.settingsFlow.map { app ->
        VoiceSettings(
            preferredEngine = app.preferredVoiceEngine,
            elevenLabsVoiceId = app.elevenLabsVoiceId,
            elevenLabsModelId = app.elevenLabsModelId,
            languageTag = app.defaultLanguageTag,
            speechRate = app.speechRate,
            elevenLabsStorageMode = app.elevenLabsStorageMode,
            hasElevenLabsKey = secretStore.hasKey(AndroidKeystoreSecretVault.ELEVENLABS_ALIAS),
            maskedElevenLabsKey = secretStore.maskedPreview(AndroidKeystoreSecretVault.ELEVENLABS_ALIAS)
        )
    }

    suspend fun ensureDefaultProvidersSeeded() {
        if (providerDao.getAllOnce().isEmpty()) {
            providerDao.upsertAll(JoyaDatabase.defaultProviders())
        }
    }

    suspend fun getProvidersOnce(): List<AiProviderConfig> =
        providerDao.getAllOnce().map { it.toDomain() }

    suspend fun saveProvider(
        id: String?,
        name: String,
        baseUrl: String,
        modelId: String,
        isEnabled: Boolean,
        newApiKey: String?,
        storageMode: KeyStorageMode
    ): Result<AiProviderConfig> {
        val normalizedUrl = runCatching { aiClient.normalizeHttpsBaseUrl(baseUrl) }
            .getOrElse { return Result.failure(it) }

        val existing = id?.let { providerDao.getById(it) }
        val finalId = existing?.id ?: UUID.randomUUID().toString()
        val allProviders = providerDao.getAllOnce()
        val sortOrder = existing?.sortOrder ?: (allProviders.maxOfOrNull { it.sortOrder }?.plus(1) ?: 0)

        // Security rule: Clear the associated key whenever a provider's destination URL changes.
        val urlChanged = existing != null && !existing.baseUrl.trim().equals(normalizedUrl, ignoreCase = true)
        if (urlChanged) {
            secretStore.removeKey(AndroidKeystoreSecretVault.providerAlias(finalId))
        }

        if (storageMode == KeyStorageMode.KEYSTORE_ENCRYPTED) {
            preferences.setKeystoreStorageApproved(true)
        }

        val effectiveMode = if (urlChanged && newApiKey.isNullOrBlank()) KeyStorageMode.SESSION_ONLY else storageMode
        if (!newApiKey.isNullOrBlank()) {
            secretStore.setKey(AndroidKeystoreSecretVault.providerAlias(finalId), newApiKey, effectiveMode)
        } else if (!urlChanged && existing != null) {
            // Migrate existing key storage mode if user toggled SESSION_ONLY <-> KEYSTORE_ENCRYPTED
            val currentSecret = secretStore.getKey(AndroidKeystoreSecretVault.providerAlias(finalId))
            if (!currentSecret.isNullOrBlank()) {
                secretStore.setKey(AndroidKeystoreSecretVault.providerAlias(finalId), currentSecret, effectiveMode)
            }
        }

        val entity = ProviderEntity(
            id = finalId,
            name = name.trim().ifEmpty { "Custom Provider" },
            baseUrl = normalizedUrl,
            modelId = modelId.trim().ifEmpty { "openrouter/free" },
            isEnabled = isEnabled,
            sortOrder = sortOrder,
            lastLatencyMs = if (urlChanged) null else existing?.lastLatencyMs,
            cachedModelsJson = if (urlChanged) "[]" else existing?.cachedModelsJson ?: "[]",
            storageMode = effectiveMode.name
        )
        providerDao.upsert(entity)
        return Result.success(entity.toDomain())
    }

    suspend fun clearProviderKey(providerId: String) {
        secretStore.removeKey(AndroidKeystoreSecretVault.providerAlias(providerId))
        // Trigger flow refresh by touching entity
        providerDao.getById(providerId)?.let { providerDao.upsert(it) }
    }

    suspend fun toggleProviderEnabled(providerId: String, enabled: Boolean) {
        providerDao.getById(providerId)?.let {
            providerDao.upsert(it.copy(isEnabled = enabled))
        }
    }

    suspend fun moveProvider(providerId: String, moveUp: Boolean) {
        val current = providerDao.getAllOnce().sortedBy { it.sortOrder }.toMutableList()
        val idx = current.indexOfFirst { it.id == providerId }
        if (idx == -1) return
        val targetIdx = if (moveUp) idx - 1 else idx + 1
        if (targetIdx !in current.indices) return
        val item = current.removeAt(idx)
        current.add(targetIdx, item)
        val reindexed = current.mapIndexed { index, entity -> entity.copy(sortOrder = index) }
        providerDao.updateAll(reindexed)
    }

    suspend fun deleteProvider(providerId: String) {
        secretStore.removeKey(AndroidKeystoreSecretVault.providerAlias(providerId))
        providerDao.deleteById(providerId)
    }

    suspend fun fetchModelsForProvider(providerId: String): ModelFetchResult {
        val entity = providerDao.getById(providerId)
            ?: return ModelFetchResult.Failure("Provider not found")
        val key = secretStore.getKey(AndroidKeystoreSecretVault.providerAlias(providerId))
        val res = aiClient.fetchModels(entity.baseUrl, key)
        if (res is ModelFetchResult.Success) {
            val json = serializeModels(res.models.take(250))
            providerDao.upsert(entity.copy(cachedModelsJson = json))
        }
        return res
    }

    suspend fun testProviderLatency(providerId: String): ProviderTestResult {
        val entity = providerDao.getById(providerId)
            ?: return ProviderTestResult.Failure("Provider not found")
        val key = secretStore.getKey(AndroidKeystoreSecretVault.providerAlias(providerId))
        val res = aiClient.testConnection(entity.baseUrl, key, entity.modelId)
        if (res is ProviderTestResult.Success) {
            providerDao.upsert(entity.copy(lastLatencyMs = res.latencyMs))
        }
        return res
    }

    suspend fun selectProviderModel(providerId: String, modelId: String) {
        providerDao.getById(providerId)?.let {
            providerDao.upsert(it.copy(modelId = modelId))
        }
    }

    suspend fun saveElevenLabsSettings(
        voiceId: String,
        modelId: String,
        newApiKey: String?,
        storageMode: KeyStorageMode
    ) {
        if (storageMode == KeyStorageMode.KEYSTORE_ENCRYPTED) {
            preferences.setKeystoreStorageApproved(true)
        }
        preferences.setElevenLabsConfig(voiceId, modelId, storageMode)
        if (!newApiKey.isNullOrBlank()) {
            secretStore.setKey(AndroidKeystoreSecretVault.ELEVENLABS_ALIAS, newApiKey, storageMode)
        } else {
            val existing = secretStore.getKey(AndroidKeystoreSecretVault.ELEVENLABS_ALIAS)
            if (!existing.isNullOrBlank()) {
                secretStore.setKey(AndroidKeystoreSecretVault.ELEVENLABS_ALIAS, existing, storageMode)
            }
        }
    }

    suspend fun clearElevenLabsKey() {
        secretStore.removeKey(AndroidKeystoreSecretVault.ELEVENLABS_ALIAS)
    }

    fun getElevenLabsKey(): String? = secretStore.getKey(AndroidKeystoreSecretVault.ELEVENLABS_ALIAS)

    suspend fun appendMessage(message: ChatMessage, persist: Boolean? = null) {
        val shouldPersist = persist ?: preferences.settingsFlow.first().saveChatHistory
        if (shouldPersist) {
            chatMessageDao.upsert(message.toEntity())
        }
    }

    suspend fun clearChatHistory() {
        chatMessageDao.clearAll()
    }

    suspend fun addMemoryFact(content: String, category: String = "Personal"): MemoryFact {
        val now = System.currentTimeMillis()
        val fact = MemoryFactEntity(
            id = UUID.randomUUID().toString(),
            content = content.trim(),
            category = category,
            createdAt = now,
            updatedAt = now
        )
        memoryFactDao.upsert(fact)
        return fact.toDomain()
    }

    suspend fun updateMemoryFact(id: String, newContent: String, category: String) {
        val existing = memoryFactDao.getAllOnce().firstOrNull { it.id == id } ?: return
        memoryFactDao.upsert(
            existing.copy(
                content = newContent.trim(),
                category = category.trim().ifEmpty { "Personal" },
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun deleteMemoryFact(id: String) {
        memoryFactDao.deleteById(id)
    }

    suspend fun forgetLastMemoryFact(): Boolean {
        val all = memoryFactDao.getAllOnce()
        if (all.isEmpty()) return false
        memoryFactDao.deleteById(all.first().id)
        return true
    }

    suspend fun clearAllMemoryFacts() {
        memoryFactDao.clearAll()
    }

    suspend fun getAllMemoryFactsOnce(): List<MemoryFact> =
        memoryFactDao.getAllOnce().map { it.toDomain() }

    /**
     * Exports local memory facts and chat history as sanitized JSON with zero API keys or secrets.
     */
    suspend fun exportCleanMemoryJson(): String {
        val facts = memoryFactDao.getAllOnce()
        val history = chatMessageDao.getRecent(200).reversed()
        val root = JSONObject()
        root.put("app", "JOYA AI")
        root.put("exportedAt", System.currentTimeMillis())
        root.put("credentialsIncluded", false)

        val factsArray = JSONArray()
        facts.forEach { f ->
            factsArray.put(
                JSONObject()
                    .put("category", f.category)
                    .put("content", f.content)
                    .put("updatedAt", f.updatedAt)
            )
        }
        root.put("memoryFacts", factsArray)

        val chatArray = JSONArray()
        history.forEach { m ->
            chatArray.put(
                JSONObject()
                    .put("role", m.role)
                    .put("content", m.content)
                    .put("mode", m.mode)
                    .put("provider", m.providerName ?: "")
                    .put("model", m.modelUsed ?: "")
                    .put("timestamp", m.timestamp)
            )
        }
        root.put("chatHistory", chatArray)
        return root.toString(2)
    }

    suspend fun completeConversation(
        promptMessages: List<ChatPromptMessage>,
        onActiveCall: (Call) -> Unit,
        onStreamChunk: (com.example.network.StreamProgress) -> Unit
    ): AiCompletionOutcome {
        val providers = getProvidersOnce()
        val allowFallback = preferences.settingsFlow.first().allowCrossProviderFallback
        return orchestrator.completeWithPolicy(
            providers = providers,
            allowCrossProviderFallback = allowFallback,
            messages = promptMessages,
            onActiveCall = onActiveCall,
            onStreamChunk = onStreamChunk
        )
    }

    suspend fun setActiveMode(mode: JoyaMode) = preferences.setActiveMode(mode)
    suspend fun setAllowCrossProviderFallback(allow: Boolean) = preferences.setAllowCrossProviderFallback(allow)
    suspend fun setSaveChatHistory(save: Boolean) = preferences.setSaveChatHistory(save)
    suspend fun setDefaultLanguageTag(tag: String) = preferences.setDefaultLanguageTag(tag)
    suspend fun setPreferredVoiceEngine(engine: VoiceEngineType) = preferences.setPreferredVoiceEngine(engine)
    suspend fun setSpeechRate(rate: Float) = preferences.setSpeechRate(rate)
    suspend fun setWakeWordOptIn(enabled: Boolean) = preferences.setWakeWordOptIn(enabled)
    suspend fun setAutoSpeakReplies(enabled: Boolean) = preferences.setAutoSpeakReplies(enabled)

    private fun ProviderEntity.toDomain(): AiProviderConfig {
        val alias = AndroidKeystoreSecretVault.providerAlias(id)
        return AiProviderConfig(
            id = id,
            name = name,
            baseUrl = baseUrl,
            modelId = modelId,
            isEnabled = isEnabled,
            sortOrder = sortOrder,
            lastLatencyMs = lastLatencyMs,
            cachedModels = parseCachedModels(cachedModelsJson),
            storageMode = runCatching { KeyStorageMode.valueOf(storageMode) }.getOrDefault(KeyStorageMode.SESSION_ONLY),
            hasKey = secretStore.hasKey(alias),
            maskedKey = secretStore.maskedPreview(alias)
        )
    }

    private fun ChatMessageEntity.toDomain(): ChatMessage = ChatMessage(
        id = id,
        role = runCatching { MessageRole.valueOf(role) }.getOrDefault(MessageRole.ASSISTANT),
        content = content,
        mode = runCatching { JoyaMode.valueOf(mode) }.getOrDefault(JoyaMode.EVERYDAY),
        providerName = providerName,
        modelUsed = modelUsed,
        voiceEngineUsed = voiceEngineUsed,
        localLatencyMs = localLatencyMs,
        aiTtftMs = aiTtftMs,
        totalLatencyMs = totalLatencyMs,
        timestamp = timestamp
    )

    private fun ChatMessage.toEntity(): ChatMessageEntity = ChatMessageEntity(
        id = id,
        role = role.name,
        content = content,
        mode = mode.name,
        providerName = providerName,
        modelUsed = modelUsed,
        voiceEngineUsed = voiceEngineUsed,
        localLatencyMs = localLatencyMs,
        aiTtftMs = aiTtftMs,
        totalLatencyMs = totalLatencyMs,
        timestamp = timestamp
    )

    private fun MemoryFactEntity.toDomain(): MemoryFact = MemoryFact(
        id = id,
        content = content,
        category = category,
        createdAt = createdAt,
        updatedAt = updatedAt
    )

    private fun serializeModels(models: List<RemoteModelInfo>): String {
        val arr = JSONArray()
        models.forEach { m ->
            arr.put(
                JSONObject()
                    .put("id", m.id)
                    .put("name", m.name)
                    .put("isFree", m.isFree)
                    .apply { m.contextLength?.let { put("contextLength", it) } }
            )
        }
        return arr.toString()
    }

    private fun parseCachedModels(raw: String): List<RemoteModelInfo> {
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    add(
                        RemoteModelInfo(
                            id = obj.getString("id"),
                            name = obj.optString("name", obj.getString("id")),
                            isFree = obj.optBoolean("isFree", false),
                            contextLength = if (obj.has("contextLength")) obj.optInt("contextLength") else null
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
