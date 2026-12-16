package com.mobilemcphost.shared.llm

import com.mobilemcphost.shared.data.LlmSettings
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.readUTF8Line
import kotlinx.serialization.json.Json

/**
 * Minimal OpenAI-compatible chat client (BYOK).
 * Works with any endpoint speaking the OpenAI Chat Completions protocol
 * (DashScope/Qwen compatible-mode, OpenRouter, self-hosted proxies, ...).
 */
class OpenAiCompatClient(private val httpClient: HttpClient) {

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = false
    }

    companion object {
        /** Remove control characters, trim whitespace from API keys. */
        fun sanitizeApiKey(key: String): String {
            return key
                .replace(Regex("[\\x00-\\x1F\\x7F]"), "") // Remove control characters
                .trim()
        }
    }

    /** Accepts bases with or without `/v1`, and full `/chat/completions` URLs. */
    internal fun endpoint(settings: LlmSettings): String {
        val base = settings.baseUrl.trim().trimEnd('/')
        return when {
            base.endsWith("/chat/completions") -> base
            base.endsWith("/v1") -> "$base/chat/completions"
            else -> "$base/v1/chat/completions"
        }
    }

    /**
     * Streams one chat completion. Content deltas are pushed to [onContentDelta];
     * tool-call deltas are accumulated and returned assembled.
     */
    suspend fun streamChat(
        settings: LlmSettings,
        messages: List<ChatMessage>,
        tools: List<ToolSpec>,
        onContentDelta: (String) -> Unit,
    ): LlmTurnResult {
        val request = ChatRequest(
            model = settings.model,
            messages = messages,
            tools = tools.ifEmpty { null },
            toolChoice = if (tools.isEmpty()) null else "auto",
            stream = true,
            temperature = settings.temperature,
        )
        val body = json.encodeToString(ChatRequest.serializer(), request)
        val content = StringBuilder()
        val calls = mutableMapOf<Int, ToolCallAccumulator>()
        var finishReason: String? = null

        httpClient.preparePost(endpoint(settings)) {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer ${sanitizeApiKey(settings.apiKey)}")
            header(HttpHeaders.Accept, "text/event-stream")
            setBody(body)
        }.execute { response ->
            if (!response.status.isSuccess()) {
                val text = runCatching { response.bodyAsText() }.getOrDefault("")
                throw LlmException("LLM HTTP ${response.status.value}: ${text.take(500)}")
            }
            val channel = response.bodyAsChannel()
            while (true) {
                val line = channel.readUTF8Line() ?: break
                if (!line.startsWith("data:")) continue
                val payload = line.removePrefix("data:").trim()
                if (payload.isEmpty() || payload == "[DONE]") continue
                val chunk = runCatching { json.decodeFromString(ChatChunk.serializer(), payload) }
                    .getOrNull() ?: continue
                chunk.error?.message?.let { throw LlmException(it) }
                val choice = chunk.choices.firstOrNull() ?: continue
                choice.delta?.let { delta ->
                    delta.content?.let { piece ->
                        if (piece.isNotEmpty()) {
                            content.append(piece)
                            onContentDelta(piece)
                        }
                    }
                    delta.toolCalls?.forEach { dtc ->
                        val acc = calls.getOrPut(dtc.index) { ToolCallAccumulator() }
                        dtc.id?.takeIf { it.isNotBlank() }?.let { acc.id = it }
                        dtc.function?.name?.let { acc.name.append(it) }
                        dtc.function?.arguments?.let { acc.args.append(it) }
                    }
                }
                choice.finishReason?.let { finishReason = it }
            }
        }

        val assembled = calls.entries.sortedBy { it.key }.map { it.value.toToolCall() }
        return LlmTurnResult(content.toString(), assembled, finishReason)
    }

    /** Non-streaming ping used by the settings screen "test" button. */
    suspend fun testConnection(settings: LlmSettings): String {
        val request = ChatRequest(
            model = settings.model,
            messages = listOf(ChatMessage(role = "user", content = "ping")),
            stream = false,
            temperature = 0.0,
        )
        val response = httpClient.post(endpoint(settings)) {
            contentType(ContentType.Application.Json)
            header(HttpHeaders.Authorization, "Bearer ${sanitizeApiKey(settings.apiKey)}")
            setBody(json.encodeToString(ChatRequest.serializer(), request))
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) {
            throw LlmException("LLM HTTP ${response.status.value}: ${text.take(500)}")
        }
        val parsed = runCatching { json.decodeFromString(ChatResponseFull.serializer(), text) }.getOrNull()
        parsed?.error?.message?.let { throw LlmException(it) }
        return "OK — ${settings.model} responded"
    }

    /**
     * Fetch available models from the /models endpoint.
     * Returns a list of model IDs. Supports both text and image models.
     */
    suspend fun listModels(settings: LlmSettings): List<LlmModel> {
        val base = settings.baseUrl.trim().trimEnd('/')
        val modelsUrl = when {
            base.endsWith("/v1") -> "$base/models"
            else -> "$base/v1/models"
        }
        val response = httpClient.get(modelsUrl) {
            header(HttpHeaders.Authorization, "Bearer ${sanitizeApiKey(settings.apiKey)}")
        }
        val text = response.bodyAsText()
        if (!response.status.isSuccess()) {
            throw LlmException("Models HTTP ${response.status.value}: ${text.take(500)}")
        }
        val parsed = runCatching { json.decodeFromString(ModelsListResponse.serializer(), text) }.getOrNull()
        return parsed?.data ?: emptyList()
    }

    private class ToolCallAccumulator {
        var id: String = ""
        val name = StringBuilder()
        val args = StringBuilder()
        fun toToolCall() = ToolCall(
            id = id,
            function = FunctionCall(name = name.toString(), arguments = args.toString()),
        )
    }
}
