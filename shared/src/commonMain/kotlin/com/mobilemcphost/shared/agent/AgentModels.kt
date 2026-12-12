package com.mobilemcphost.shared.agent

/** Ephemeral events emitted while a turn runs; the DB remains the source of truth for history. */
sealed interface AgentEvent {
    data class AssistantDelta(val text: String) : AgentEvent
    data class AssistantDone(val text: String) : AgentEvent
    data class ToolCallStarted(val callId: String, val displayName: String, val argsJson: String) : AgentEvent
    data class ToolCallFinished(val callId: String, val displayName: String, val resultText: String, val isError: Boolean) : AgentEvent
    data class Notice(val text: String, val isError: Boolean = false) : AgentEvent
    data object TurnFinished : AgentEvent
}

/** One form field described by an MCP elicitation requestedSchema property. */
data class ElicitationField(
    val name: String,
    val description: String?,
    val type: String,
    val enumValues: List<String>,
    val required: Boolean,
)

data class ElicitationRequest(
    val message: String,
    val fields: List<ElicitationField>,
)

/** action: accept | decline | cancel */
data class ElicitationResponse(
    val action: String,
    val values: Map<String, String>,
)

/**
 * Bridge between the headless agent loop and the platform UI.
 * Implementations show dialogs and return the user's decision.
 */
interface AgentUiBridge {
    suspend fun requestToolApproval(callId: String, displayName: String, argsJson: String): Boolean
    suspend fun requestElicitation(request: ElicitationRequest): ElicitationResponse
    fun onEvent(event: AgentEvent)
}
