package com.example.network

import com.example.model.RemoteModelInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okio.BufferedSource
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

sealed class ProviderTestResult {
    data class Success(val latencyMs: Long, val resolvedModel: String) : ProviderTestResult()
    data class Failure(val errorMessage: String, val httpCode: Int? = null) : ProviderTestResult()
}

sealed class ModelFetchResult {
    data class Success(val models: List<RemoteModelInfo>) : ModelFetchResult()
    data class Failure(val errorMessage: String) : ModelFetchResult()
}

data class AiStreamResult(
    val fullText: String,
    val resolvedModel: String,
    val ttftMs: Long,
    val totalMs: Long
)

sealed class AiCompletionOutcome {
    data class Success(
        val providerId: String,
        val providerName: String,
        val requestedModel: String,
        val resolvedModel: String,
        val text: String,
        val ttftMs: Long,
        val totalMs: Long,
        val usedFallback: Boolean
    ) : AiCompletionOutcome()

    data class Failure(
        val errors: List<String>,
        val blockedByFallbackPolicy: Boolean = false
    ) : AiCompletionOutcome()

    data object Cancelled : AiCompletionOutcome()
}

data class ChatPromptMessage(
    val role: String,
    val content: String
)

/**
 * OpenAI-compatible HTTPS client supporting OpenRouter, Freemodel.in, and custom HTTPS endpoints.
 * Deliberately avoids logging Authorization headers or API keys.
 */
class AiProviderClient(
    private val okHttpClient: OkHttpClient = defaultClient()
) {
    fun normalizeHttpsBaseUrl(raw: String): String {
        val trimmed = raw.trim().trimEnd('/')
        require(trimmed.startsWith("https://", ignoreCase = true)) {
            "Only HTTPS endpoints are allowed for provider security."
        }
        return trimmed
    }

    suspend fun fetchModels(baseUrl: String, apiKey: String?): ModelFetchResult = withContext(Dispatchers.IO) {
        val normalized = runCatching { normalizeHttpsBaseUrl(baseUrl) }
            .getOrElse { return@withContext ModelFetchResult.Failure(it.message ?: "Invalid HTTPS URL") }

        val requestBuilder = Request.Builder()
            .url("$normalized/models")
            .get()
            .header("Accept", "application/json")
        if (!apiKey.isNullOrBlank()) {
            requestBuilder.header("Authorization", "Bearer ${apiKey.trim()}")
        }
        if (normalized.contains("openrouter.ai", ignoreCase = true)) {
            requestBuilder.header("X-Title", "JOYA AI")
        }

        runCatching {
            okHttpClient.newCall(requestBuilder.build()).execute().use { response ->
                val bodyStr = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    return@withContext ModelFetchResult.Failure("HTTP ${response.code}: ${extractErrorMessage(bodyStr)}")
                }
                val parsed = parseModelsJson(bodyStr, normalized)
                ModelFetchResult.Success(parsed)
            }
        }.getOrElse { ex ->
            ModelFetchResult.Failure(ex.message ?: "Network error fetching models")
        }
    }

    suspend fun testConnection(baseUrl: String, apiKey: String?, modelId: String): ProviderTestResult =
        withContext(Dispatchers.IO) {
            val normalized = runCatching { normalizeHttpsBaseUrl(baseUrl) }
                .getOrElse { return@withContext ProviderTestResult.Failure(it.message ?: "Invalid HTTPS URL") }

            if (apiKey.isNullOrBlank()) {
                return@withContext ProviderTestResult.Failure("API key is missing. Enter a key first.")
            }
            val startNs = System.nanoTime()
            val payload = JSONObject().apply {
                put("model", modelId.trim())
                put("max_tokens", 8)
                put("stream", false)
                put(
                    "messages",
                    JSONArray().put(
                        JSONObject().put("role", "user").put("content", "Reply with OK")
                    )
                )
            }

            val req = Request.Builder()
                .url("$normalized/chat/completions")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .header("Authorization", "Bearer ${apiKey.trim()}")
                .header("Content-Type", "application/json")
                .apply {
                    if (normalized.contains("openrouter.ai", ignoreCase = true)) {
                        header("X-Title", "JOYA AI")
                    }
                }
                .build()

            runCatching {
                okHttpClient.newCall(req).execute().use { response ->
                    val elapsedMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                    val bodyStr = response.body?.string().orEmpty()
                    if (!response.isSuccessful) {
                        val msg = when (response.code) {
                            401, 403 -> "Authentication failed (HTTP ${response.code}). Check your API key."
                            404 -> "Model or endpoint not found (HTTP 404)."
                            429 -> "Rate limited (HTTP 429)."
                            else -> "HTTP ${response.code}: ${extractErrorMessage(bodyStr)}"
                        }
                        return@withContext ProviderTestResult.Failure(msg, response.code)
                    }
                    val resolvedModel = runCatching {
                        JSONObject(bodyStr).optString("model", modelId)
                    }.getOrDefault(modelId).ifBlank { modelId }
                    ProviderTestResult.Success(elapsedMs, resolvedModel)
                }
            }.getOrElse { ex ->
                ProviderTestResult.Failure(ex.message ?: "Connection failed")
            }
        }

    suspend fun streamChatCompletion(
        baseUrl: String,
        apiKey: String,
        modelId: String,
        messages: List<ChatPromptMessage>,
        onActiveCall: (Call) -> Unit,
        onPartialText: (accumulatedText: String, resolvedModel: String, ttftMs: Long?) -> Unit
    ): Result<AiStreamResult> = withContext(Dispatchers.IO) {
        val normalized = runCatching { normalizeHttpsBaseUrl(baseUrl) }
            .getOrElse { return@withContext Result.failure(IllegalArgumentException(it.message)) }

        val startNs = System.nanoTime()
        val msgArray = JSONArray()
        messages.forEach { msg ->
            msgArray.put(JSONObject().put("role", msg.role).put("content", msg.content))
        }
        val payload = JSONObject().apply {
            put("model", modelId.trim())
            put("stream", true)
            put("temperature", 0.7)
            put("messages", msgArray)
        }

        val request = Request.Builder()
            .url("$normalized/chat/completions")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .header("Authorization", "Bearer ${apiKey.trim()}")
            .header("Content-Type", "application/json")
            .header("Accept", "text/event-stream")
            .apply {
                if (normalized.contains("openrouter.ai", ignoreCase = true)) {
                    header("X-Title", "JOYA AI")
                }
            }
            .build()

        val call = okHttpClient.newCall(request)
        onActiveCall(call)

        suspendCancellableCoroutine { continuation ->
            continuation.invokeOnCancellation {
                call.cancel()
            }

            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    if (continuation.isActive) {
                        continuation.resume(Result.failure(e))
                    }
                }

                override fun onResponse(call: Call, response: Response) {
                    response.use { resp ->
                        if (!resp.isSuccessful) {
                            val errBody = runCatching { resp.body?.string().orEmpty() }.getOrDefault("")
                            val msg = when (resp.code) {
                                401, 403 -> "Invalid API key (HTTP ${resp.code})"
                                429 -> "Rate limit reached (HTTP 429)"
                                else -> "HTTP ${resp.code}: ${extractErrorMessage(errBody)}"
                            }
                            if (continuation.isActive) {
                                continuation.resume(Result.failure(ProviderHttpException(resp.code, msg)))
                            }
                            return
                        }

                        val body = resp.body
                        if (body == null) {
                            if (continuation.isActive) {
                                continuation.resume(Result.failure(IOException("Empty response body")))
                            }
                            return
                        }

                        val contentType = resp.header("Content-Type").orEmpty()
                        if (!contentType.contains("text/event-stream", ignoreCase = true)) {
                            // Some custom OpenAI-compatible servers return non-streamed JSON even when stream=true
                            val raw = body.string()
                            val parsed = parseNonStreamingReply(raw, modelId)
                            val totalMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                            if (parsed.first.isNotBlank()) {
                                onPartialText(parsed.first, parsed.second, totalMs)
                                if (continuation.isActive) {
                                    continuation.resume(
                                        Result.success(
                                            AiStreamResult(
                                                fullText = parsed.first,
                                                resolvedModel = parsed.second,
                                                ttftMs = totalMs,
                                                totalMs = totalMs
                                            )
                                        )
                                    )
                                }
                                return
                            }
                        }

                        val buffer = StringBuilder()
                        var resolvedModel = modelId
                        var ttftMs: Long? = null

                        runCatching {
                            readSseLines(body.source()) { dataLine ->
                                if (call.isCanceled()) return@readSseLines
                                if (dataLine == "[DONE]") return@readSseLines
                                val json = runCatching { JSONObject(dataLine) }.getOrNull() ?: return@readSseLines
                                val modelInChunk = json.optString("model", "")
                                if (modelInChunk.isNotBlank()) {
                                    resolvedModel = modelInChunk
                                }
                                val choices = json.optJSONArray("choices") ?: return@readSseLines
                                if (choices.length() > 0) {
                                    val choice = choices.getJSONObject(0)
                                    val delta = choice.optJSONObject("delta")
                                    val chunkText = delta?.optString("content", "")
                                        ?: choice.optJSONObject("message")?.optString("content", "")
                                        ?: ""
                                    if (chunkText.isNotEmpty()) {
                                        if (ttftMs == null) {
                                            ttftMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                                        }
                                        buffer.append(chunkText)
                                        onPartialText(buffer.toString(), resolvedModel, ttftMs)
                                    }
                                }
                            }
                        }.onFailure { err ->
                            if (continuation.isActive) {
                                continuation.resume(Result.failure(err))
                            }
                            return
                        }

                        val totalMs = ((System.nanoTime() - startNs) / 1_000_000L).coerceAtLeast(1L)
                        val finalText = buffer.toString().trim()
                        if (finalText.isEmpty()) {
                            if (continuation.isActive) {
                                continuation.resume(Result.failure(IOException("Provider returned an empty response.")))
                            }
                        } else if (continuation.isActive) {
                            continuation.resume(
                                Result.success(
                                    AiStreamResult(
                                        fullText = finalText,
                                        resolvedModel = resolvedModel,
                                        ttftMs = ttftMs ?: totalMs,
                                        totalMs = totalMs
                                    )
                                )
                            )
                        }
                    }
                }
            })
        }
    }

    private fun readSseLines(source: BufferedSource, onData: (String) -> Unit) {
        while (!source.exhausted()) {
            val line = source.readUtf8Line() ?: break
            if (line.startsWith("data:")) {
                val payload = line.removePrefix("data:").trim()
                if (payload.isNotEmpty()) {
                    onData(payload)
                }
            }
        }
    }

    private fun parseNonStreamingReply(raw: String, fallbackModel: String): Pair<String, String> {
        return runCatching {
            val json = JSONObject(raw)
            val model = json.optString("model", fallbackModel).ifBlank { fallbackModel }
            val choices = json.optJSONArray("choices")
            val text = if (choices != null && choices.length() > 0) {
                choices.getJSONObject(0).optJSONObject("message")?.optString("content", "").orEmpty()
            } else ""
            text to model
        }.getOrDefault("" to fallbackModel)
    }

    private fun parseModelsJson(bodyStr: String, baseUrl: String): List<RemoteModelInfo> {
        val root = JSONObject(bodyStr)
        val array = root.optJSONArray("data") ?: return emptyList()
        val isFreemodelHost = baseUrl.contains("freemodel.in", ignoreCase = true)
        val result = ArrayList<RemoteModelInfo>(array.length())
        for (i in 0 until array.length()) {
            val item = array.optJSONObject(i) ?: continue
            val id = item.optString("id", "").trim()
            if (id.isEmpty()) continue
            val name = item.optString("name", id).ifBlank { id }
            val pricing = item.optJSONObject("pricing")
            val promptPrice = pricing?.optString("prompt", "")?.toDoubleOrNull()
            val completionPrice = pricing?.optString("completion", "")?.toDoubleOrNull()
            val isFree = id.endsWith(":free", ignoreCase = true) ||
                id.equals("openrouter/free", ignoreCase = true) ||
                (promptPrice != null && promptPrice == 0.0 && (completionPrice == null || completionPrice == 0.0)) ||
                isFreemodelHost
            val contextLen = item.optInt("context_length", 0).takeIf { it > 0 }
            result.add(RemoteModelInfo(id = id, name = name, isFree = isFree, contextLength = contextLen))
        }
        return result.sortedWith(compareByDescending<RemoteModelInfo> { it.isFree }.thenBy { it.id })
    }

    private fun extractErrorMessage(bodyStr: String): String {
        if (bodyStr.isBlank()) return "Unknown error"
        return runCatching {
            val json = JSONObject(bodyStr)
            json.optJSONObject("error")?.optString("message")
                ?: json.optString("message")
                ?: bodyStr.take(140)
        }.getOrDefault(bodyStr.take(140))
    }

    class ProviderHttpException(val code: Int, message: String) : IOException(message)

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient {
            return OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(60, TimeUnit.SECONDS)
                .writeTimeout(20, TimeUnit.SECONDS)
                .build()
        }
    }
}
