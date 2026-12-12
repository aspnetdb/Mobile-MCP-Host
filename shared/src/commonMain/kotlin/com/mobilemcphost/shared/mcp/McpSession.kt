package com.mobilemcphost.shared.mcp

import io.ktor.client.HttpClient
import io.ktor.client.request.accept
import io.ktor.client.request.delete
import io.ktor.client.request.header
import io.ktor.client.request.headers
import io.ktor.client.request.preparePost
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsChannel
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readUTF8Line
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put
import kotlin.concurrent.Volatile

/** Reply to a server-initiated JSON-RPC request. */
sealed interface JsonRpcResult {
    data class Success(val result: JsonElement) : JsonRpcResult
    data class Failure(val code: Int, val message: String) : JsonRpcResult
}

/** Handles a server-initiated request (e.g. elicitation/create) and produces a reply. */
typealias ServerRequestHandler = suspend (method: String, params: JsonObject?) -> JsonRpcResult

/**
 * A single MCP Streamable HTTP session.
 *
 * Transport rules implemented (MCP spec, Streamable HTTP):
 *  - every client message is a HTTP POST with JSON body;
 *  - `Accept: application/json, text/event-stream`;
 *  - the server may answer with a single JSON body or with an SSE stream that
 *    can carry server-initiated requests (elicitation) before the final response;
 *  - the `Mcp-Session-Id` response header from `initialize` is echoed on every
 *    subsequent request;
 *  - `DELETE` terminates the session (best effort).
 *
 * Only Streamable HTTP is implemented — no stdio, by design.
 */
class McpSession(
    private val httpClient: HttpClient,
    private val url: String,
    private val customHeaders: Map<String, String>,
    private val scope: CoroutineScope,
) {
    companion object {
        const val PROTOCOL_VERSION = "2025-06-18"
        const val CLIENT_NAME = "Mobile MCP Host"
        const val CLIENT_VERSION = "0.1.0"
    }

    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = true
    }

    @Volatile
    private var mcpSessionId: String? = null

    @Volatile
    var serverRequestHandler: ServerRequestHandler? = null

    @Volatile
    var serverInfo: InitializeResult? = null
        private set

    private val mutex = Mutex()
    private var idCounter = 0L
    private val pending = mutableMapOf<Long, CompletableDeferred<JsonRpcMessage>>()

    private suspend fun nextId(): Long = mutex.withLock { idCounter++ }

    suspend fun initialize(timeoutMs: Long = 30_000): InitializeResult {
        val params = buildJsonObject {
            put("protocolVersion", PROTOCOL_VERSION)
            put("capabilities", buildJsonObject {
                put("elicitation", buildJsonObject { })
            })
            put("clientInfo", buildJsonObject {
                put("name", CLIENT_NAME)
                put("version", CLIENT_VERSION)
            })
        }
        val result = withTimeout(timeoutMs) { request("initialize", params) }
            ?: throw McpException("initialize: server returned no result")
        val init = json.decodeFromJsonElement(InitializeResult.serializer(), result)
        serverInfo = init
        notify("notifications/initialized")
        return init
    }

    /** Sends a JSON-RPC request and suspends until the matching response arrives. */
    suspend fun request(method: String, params: JsonObject? = null): JsonElement? {
        val id = nextId()
        val deferred = CompletableDeferred<JsonRpcMessage>()
        mutex.withLock { pending[id] = deferred }
        try {
            postMessage(JsonRpcMessage(id = JsonPrimitive(id), method = method, params = params))
            val response = deferred.await()
            response.error?.let { throw McpException("MCP error ${it.code}: ${it.message}") }
            return response.result
        } finally {
            mutex.withLock { pending.remove(id) }
        }
    }

    /** Sends a JSON-RPC notification (no response expected). */
    suspend fun notify(method: String, params: JsonObject? = null) {
        postMessage(JsonRpcMessage(method = method, params = params))
    }

    suspend fun listTools(): List<McpTool> {
        val tools = mutableListOf<McpTool>()
        var cursor: String? = null
        do {
            val params = buildJsonObject { cursor?.let { put("cursor", it) } }
            val result = withTimeout(30_000) { request("tools/list", params) } ?: break
            val obj = result as? JsonObject ?: break
            (obj["tools"] as? JsonArray)?.forEach { el ->
                runCatching { tools.add(json.decodeFromJsonElement(McpTool.serializer(), el)) }
            }
            cursor = (obj["nextCursor"] as? JsonPrimitive)?.contentOrNull
        } while (!cursor.isNullOrEmpty())
        return tools
    }

    suspend fun callTool(name: String, arguments: JsonObject): McpToolResult {
        val params = buildJsonObject {
            put("name", name)
            put("arguments", arguments)
        }
        val result = request("tools/call", params)
            ?: return McpToolResult(listOf(McpContent(type = "text", text = "(no result)")), isError = true)
        return runCatching { json.decodeFromJsonElement(McpToolResult.serializer(), result) }
            .getOrElse { McpToolResult(listOf(McpContent(type = "text", text = result.toString()))) }
    }

    suspend fun ping(): Boolean = runCatching { request("ping") != null }.getOrDefault(false)

    suspend fun close() {
        val sid = mcpSessionId ?: return
        mcpSessionId = null
        runCatching {
            httpClient.delete(url) {
                applyCustomHeaders()
                sid.let { header("Mcp-Session-Id", it) }
            }
        }
    }

    // ------------------------------------------------------------------
    // transport internals
    // ------------------------------------------------------------------

    private suspend fun postMessage(message: JsonRpcMessage) {
        val body = json.encodeToString(JsonRpcMessage.serializer(), message)
        httpClient.preparePost(url) {
            applyCustomHeaders()
            contentType(ContentType.Application.Json)
            accept(ContentType.Application.Json)
            accept(ContentType.Text.EventStream)
            mcpSessionId?.let { header("Mcp-Session-Id", it) }
            setBody(body)
        }.execute { response -> handleHttpResponse(response) }
    }

    private suspend fun handleHttpResponse(response: HttpResponse) {
        response.headers["Mcp-Session-Id"]?.let { mcpSessionId = it }
        if (!response.status.isSuccess()) {
            val text = runCatching { response.bodyAsText() }.getOrDefault("")
            val suffix = if (text.isNotBlank()) ": ${text.take(300)}" else ""
            throw McpException("HTTP ${response.status.value} from MCP server$suffix")
        }
        val ctHeader = response.headers[HttpHeaders.ContentType]?.lowercase() ?: ""
        val isSse = ctHeader.startsWith("text/event-stream")
        if (isSse) {
            consumeSse(response.bodyAsChannel())
        } else {
            val text = response.bodyAsText()
            if (text.isNotBlank()) handleIncomingText(text)
        }
    }

    private suspend fun consumeSse(channel: ByteReadChannel) {
        val data = StringBuilder()
        while (true) {
            val line = channel.readUTF8Line() ?: break
            when {
                line.isEmpty() -> {
                    if (data.isNotEmpty()) {
                        handleIncomingText(data.toString())
                        data.setLength(0)
                    }
                }
                line.startsWith(":") -> Unit // SSE comment / keep-alive
                line.startsWith("data:") -> {
                    if (data.isNotEmpty()) data.append('\n')
                    data.append(line.removePrefix("data:").removePrefix(" "))
                }
                // event:, id:, retry: fields are not needed for MCP dispatch
            }
        }
        if (data.isNotEmpty()) handleIncomingText(data.toString())
    }

    private suspend fun handleIncomingText(text: String) {
        val msg = runCatching { json.decodeFromString(JsonRpcMessage.serializer(), text) }
            .getOrElse { return }
        handleIncoming(msg)
    }

    private suspend fun handleIncoming(msg: JsonRpcMessage) {
        when {
            msg.method != null && msg.id != null -> handleServerRequest(msg)
            msg.id != null -> {
                val id = (msg.id as? JsonPrimitive)?.longOrNull() ?: return
                val deferred = mutex.withLock { pending[id] }
                deferred?.complete(msg)
            }
            else -> Unit // server notification: nothing to do
        }
    }

    private fun handleServerRequest(msg: JsonRpcMessage) {
        val id = msg.id ?: return
        scope.launch {
            val reply = try {
                when (val result = serverRequestHandler?.invoke(msg.method ?: "", msg.params)) {
                    null -> JsonRpcMessage(id = id, error = JsonRpcError(-32601, "Method not found"))
                    is JsonRpcResult.Success -> JsonRpcMessage(id = id, result = result.result)
                    is JsonRpcResult.Failure -> JsonRpcMessage(id = id, error = JsonRpcError(result.code, result.message))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                JsonRpcMessage(id = id, error = JsonRpcError(-32603, e.message ?: "Internal error"))
            }
            runCatching { postMessage(reply) }
        }
    }

    private fun io.ktor.client.request.HttpRequestBuilder.applyCustomHeaders() {
        headers {
            for ((k, v) in customHeaders) append(k, v)
        }
    }

    private fun JsonPrimitive.longOrNull(): Long? = contentOrNull?.toLongOrNull()
}
