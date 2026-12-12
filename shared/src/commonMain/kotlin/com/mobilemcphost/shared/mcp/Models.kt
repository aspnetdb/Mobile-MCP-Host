package com.mobilemcphost.shared.mcp

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject

/**
 * MCP / JSON-RPC 2.0 wire models.
 *
 * Independently implemented from the public MCP specification
 * (Streamable HTTP transport, protocol revisions 2025-03-26 / 2025-06-18).
 */

@Serializable
data class JsonRpcError(
    val code: Int,
    val message: String,
    val data: JsonElement? = null,
)

/**
 * One envelope type for requests, notifications, responses and server-initiated
 * requests. Discrimination:
 *  - method != null && id != null  -> request (ours or server-initiated)
 *  - method != null && id == null  -> notification
 *  - id != null && method == null  -> response
 */
@Serializable
data class JsonRpcMessage(
    val jsonrpc: String = "2.0",
    val id: JsonElement? = null,
    val method: String? = null,
    val params: JsonObject? = null,
    val result: JsonElement? = null,
    val error: JsonRpcError? = null,
)

@Serializable
data class McpTool(
    val name: String,
    val description: String? = null,
    val inputSchema: JsonElement? = null,
)

@Serializable
data class McpContent(
    val type: String,
    val text: String? = null,
    val data: String? = null,
    val mimeType: String? = null,
    val resource: JsonElement? = null,
)

@Serializable
data class McpToolResult(
    val content: List<McpContent> = emptyList(),
    val isError: Boolean = false,
)

@Serializable
data class McpImplementation(
    val name: String? = null,
    val version: String? = null,
)

@Serializable
data class InitializeResult(
    val protocolVersion: String? = null,
    val serverInfo: McpImplementation? = null,
    val capabilities: JsonObject? = null,
)

class McpException(message: String) : Exception(message)
