package com.example.network

import com.example.model.AiProviderConfig
import com.example.security.AndroidKeystoreSecretVault
import com.example.security.SecretStore
import okhttp3.Call
import java.io.IOException

data class StreamProgress(
    val providerId: String,
    val providerName: String,
    val baseUrl: String,
    val modelId: String,
    val partialText: String,
    val ttftMs: Long?,
    val isFreemodel: Boolean
)

object StreamIntensityCalculator {
    fun isFreemodelProvider(providerId: String, providerName: String, baseUrl: String): Boolean {
        return baseUrl.contains("freemodel.in", ignoreCase = true) ||
            providerId.equals("freemodel", ignoreCase = true) ||
            providerName.contains("freemodel", ignoreCase = true)
    }

    fun updateFromDelta(
        deltaChars: Int,
        elapsedMs: Long,
        previousIntensity: Float,
        isFreemodel: Boolean
    ): Float {
        if (deltaChars <= 0) return previousIntensity
        val dtSec = (elapsedMs.coerceIn(16L, 1200L)) / 1000f
        val charsPerSec = deltaChars / dtSec
        // Map typical LLM stream speed (~15..140 chars/sec) into 0.30..1.0
        val normalized = ((charsPerSec - 10f) / 115f).coerceIn(0f, 1f)
        val freemodelBoost = if (isFreemodel) 0.10f else 0f
        val target = (0.34f + normalized * 0.62f + freemodelBoost).coerceIn(0.30f, 1.0f)
        // Fast attack, smooth release
        val alpha = if (target >= previousIntensity) 0.65f else 0.35f
        return (previousIntensity + (target - previousIntensity) * alpha).coerceIn(0.24f, 1.0f)
    }

    fun decayAfterPause(currentIntensity: Float, silenceMs: Long): Float {
        if (silenceMs < 180L) return currentIntensity
        val floor = 0.24f
        return (floor + (currentIntensity - floor) * 0.72f).coerceIn(floor, 1.0f)
    }
}

class AiProviderOrchestrator(
    private val client: AiProviderClient,
    private val secretStore: SecretStore
) {
    suspend fun completeWithPolicy(
        providers: List<AiProviderConfig>,
        allowCrossProviderFallback: Boolean,
        messages: List<ChatPromptMessage>,
        onActiveCall: (Call) -> Unit,
        onStreamChunk: (StreamProgress) -> Unit
    ): AiCompletionOutcome {
        val enabled = providers.filter { it.isEnabled }.sortedBy { it.sortOrder }
        if (enabled.isEmpty()) {
            return AiCompletionOutcome.Failure(
                errors = listOf("No AI provider is enabled. Enable one in Settings → AI Providers.")
            )
        }

        val errors = mutableListOf<String>()

        for ((index, provider) in enabled.withIndex()) {
            if (index > 0 && !allowCrossProviderFallback) {
                return AiCompletionOutcome.Failure(
                    errors = errors + "Cross-provider fallback is disabled in Settings → AI Providers, so your conversation was not sent to ${provider.name}.",
                    blockedByFallbackPolicy = true
                )
            }

            val apiKey = secretStore.getKey(AndroidKeystoreSecretVault.providerAlias(provider.id))
            if (apiKey.isNullOrBlank()) {
                errors.add("${provider.name}: API key not set.")
                continue
            }

            val isFreemodel = StreamIntensityCalculator.isFreemodelProvider(
                providerId = provider.id,
                providerName = provider.name,
                baseUrl = provider.baseUrl
            )

            val result = client.streamChatCompletion(
                baseUrl = provider.baseUrl,
                apiKey = apiKey,
                modelId = provider.modelId,
                messages = messages,
                onActiveCall = onActiveCall,
                onPartialText = { partial, resolvedModel, ttft ->
                    onStreamChunk(
                        StreamProgress(
                            providerId = provider.id,
                            providerName = provider.name,
                            baseUrl = provider.baseUrl,
                            modelId = resolvedModel,
                            partialText = partial,
                            ttftMs = ttft,
                            isFreemodel = isFreemodel
                        )
                    )
                }
            )

            val value = result.getOrNull()
            if (value != null) {
                return AiCompletionOutcome.Success(
                    providerId = provider.id,
                    providerName = provider.name,
                    requestedModel = provider.modelId,
                    resolvedModel = value.resolvedModel,
                    text = value.fullText,
                    ttftMs = value.ttftMs,
                    totalMs = value.totalMs,
                    usedFallback = index > 0
                )
            }

            val error = result.exceptionOrNull()
            if (error is IOException && error.message?.contains("Canceled", ignoreCase = true) == true) {
                return AiCompletionOutcome.Cancelled
            }
            errors.add("${provider.name}: ${error?.message ?: "Request failed"}")
        }

        return AiCompletionOutcome.Failure(errors = errors, blockedByFallbackPolicy = false)
    }
}
