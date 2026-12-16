package com.mobilemcphost.shared.data

/** Domain models mapped from SQLDelight rows. */

data class ServerConfig(
    val id: String,
    val name: String,
    val url: String,
    val headers: Map<String, String>,
    val bearerToken: String,
    val enabled: Boolean,
    val createdAt: String,
) {
    /** Custom headers + Authorization from the dedicated bearer token field. */
    fun effectiveHeaders(): Map<String, String> {
        val map = LinkedHashMap(headers)
        if (bearerToken.isNotBlank() && map.keys.none { it.equals("Authorization", ignoreCase = true) }) {
            map["Authorization"] = "Bearer ${sanitizeHeaderValue(bearerToken)}"
        }
        return map
    }

    companion object {
        /** Remove control characters, trim whitespace from header values. */
        fun sanitizeHeaderValue(value: String): String {
            return value
                .replace(Regex("[\\x00-\\x1F\\x7F]"), "") // Remove control characters
                .trim()
        }
    }
}

data class SessionSummary(
    val id: String,
    val title: String,
    val updatedAt: String,
)

/**
 * Persisted chat row. Roles:
 *  - "user"      user text
 *  - "assistant" LLM output; when [toolCallsJson] is set this row records the tool_calls batch
 *  - "tool"      tool execution result ([toolCallId] links it to the call, [isError] marks failure/decline)
 *  - "event"     system notices (errors, cancellations) — never sent back to the LLM
 */
data class MessageRecord(
    val id: Long,
    val sessionId: String,
    val role: String,
    val content: String,
    val toolCallsJson: String?,
    val toolCallId: String?,
    val toolName: String?,
    val isError: Boolean,
    val createdAt: String,
)

const val DEFAULT_SESSION_TITLE = "New conversation"

data class LlmSettings(
    val baseUrl: String = "",
    val apiKey: String = "",
    val model: String = "",
    val systemPrompt: String = DEFAULT_SYSTEM_PROMPT,
    val temperature: Double = 0.7,
    val maxTurns: Int = 25,
) {
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()

    companion object {
        const val DEFAULT_SYSTEM_PROMPT =
            "You are a helpful assistant running on a phone. " +
                "You can call tools exposed by remote MCP servers. " +
                "Pick the right tool, pass correct arguments, inspect results and continue until the task is done. " +
                "Answer in the same language the user writes in."
    }
}
