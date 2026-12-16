package com.mobilemcphost.shared.llm

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

/** OpenAI-compatible chat API wire models (BYOK; works with any compatible endpoint). */

@Serializable
data class FunctionCall(
    val name: String = "",
    val arguments: String = "",
)

@Serializable
data class ToolCall(
    val id: String = "",
    val type: String = "function",
    val function: FunctionCall = FunctionCall(),
)

@Serializable
data class ChatMessage(
    val role: String,
    val content: String? = null,
    @SerialName("tool_calls") val toolCalls: List<ToolCall>? = null,
    @SerialName("tool_call_id") val toolCallId: String? = null,
)

@Serializable
data class FunctionSpec(
    val name: String,
    val description: String? = null,
    val parameters: JsonElement? = null,
)

@Serializable
data class ToolSpec(
    val type: String = "function",
    val function: FunctionSpec,
)

@Serializable
data class ChatRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val tools: List<ToolSpec>? = null,
    @SerialName("tool_choice") val toolChoice: String? = null,
    val stream: Boolean = true,
    val temperature: Double? = null,
)

@Serializable
data class ErrorBody(
    val message: String? = null,
    val type: String? = null,
)

// ---- streaming ----

@Serializable
data class DeltaFunction(
    val name: String? = null,
    val arguments: String? = null,
)

@Serializable
data class DeltaToolCall(
    val index: Int = 0,
    val id: String? = null,
    val type: String? = null,
    val function: DeltaFunction? = null,
)

@Serializable
data class StreamDelta(
    val role: String? = null,
    val content: String? = null,
    @SerialName("tool_calls") val toolCalls: List<DeltaToolCall>? = null,
)

@Serializable
data class StreamChoice(
    val index: Int = 0,
    val delta: StreamDelta? = null,
    @SerialName("finish_reason") val finishReason: String? = null,
)

@Serializable
data class ChatChunk(
    val id: String? = null,
    val choices: List<StreamChoice> = emptyList(),
    val error: ErrorBody? = null,
)

// ---- non-streaming (connection test) ----

@Serializable
data class FullChoice(
    val message: ChatMessage? = null,
    @SerialName("finish_reason") val finishReason: String? = null,
)

@Serializable
data class ChatResponseFull(
    val choices: List<FullChoice> = emptyList(),
    val error: ErrorBody? = null,
)

// ---- models list ----

@Serializable
data class LlmModel(
    val id: String,
    val created: Long? = null,
    val ownedBy: String? = null,
)

@Serializable
data class ModelsListResponse(
    val data: List<LlmModel> = emptyList(),
)

data class LlmTurnResult(
    val content: String,
    val toolCalls: List<ToolCall>,
    val finishReason: String?,
)

class LlmException(message: String) : Exception(message)
