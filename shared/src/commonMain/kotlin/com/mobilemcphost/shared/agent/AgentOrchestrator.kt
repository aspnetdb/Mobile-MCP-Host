package com.mobilemcphost.shared.agent

import com.mobilemcphost.shared.data.DEFAULT_SESSION_TITLE
import com.mobilemcphost.shared.data.Repositories
import com.mobilemcphost.shared.llm.ChatMessage
import com.mobilemcphost.shared.llm.FunctionSpec
import com.mobilemcphost.shared.llm.OpenAiCompatClient
import com.mobilemcphost.shared.llm.ToolCall
import com.mobilemcphost.shared.llm.ToolSpec
import com.mobilemcphost.shared.mcp.JsonRpcResult
import com.mobilemcphost.shared.mcp.McpHostManager
import com.mobilemcphost.shared.mcp.McpToolResult
import com.mobilemcphost.shared.mcp.ServerRequestHandler
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.put

/**
 * The autonomous agent loop:
 *  1. aggregate tools from every MCP server bound to this session
 *     (only tools of servers enabled AND bound to the session are injected
 *     into the LLM context — not the global tool list);
 *  2. stream one LLM turn; if it requests tool calls, execute them through
 *     the right MCP session — gated by the per-tool approval switch — and
 *     feed results back;
 *  3. repeat until the LLM answers without tool calls or the turn limit hits.
 *
 * MCP elicitation requests arriving inside a tool call are routed to the UI
 * bridge as blocking dialogs before the call proceeds.
 */
class AgentOrchestrator(
    private val repos: Repositories,
    private val mcpManager: McpHostManager,
    private val llmClient: OpenAiCompatClient,
) {
    private val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    data class ToolRoute(val serverId: String, val serverName: String, val toolName: String)

    private val emptyObjectSchema: JsonElement = buildJsonObject {
        put("type", "object")
        put("properties", buildJsonObject { })
    }

    suspend fun runTurn(sessionId: String, userText: String, bridge: AgentUiBridge) {
        val settings = repos.llmSettings()
        if (!settings.isConfigured) {
            record(sessionId, "event", "LLM 未配置：请先到「设置」填写 Base URL / API Key / 模型名。", isError = true)
            bridge.onEvent(AgentEvent.TurnFinished)
            return
        }

        val session = repos.sessionById(sessionId)
        if (session != null && session.title == DEFAULT_SESSION_TITLE) {
            val auto = userText.trim().take(28)
            if (auto.isNotBlank()) repos.renameSession(sessionId, auto)
        }

        record(sessionId, "user", userText)
        repos.touchSession(sessionId)

        // --- aggregate tools from session-bound, enabled MCP servers ---
        val routes = LinkedHashMap<String, ToolRoute>()
        val toolSpecs = mutableListOf<ToolSpec>()
        val failures = mutableListOf<String>()
        for (server in repos.serversForSession(sessionId).filter { it.enabled }) {
            try {
                mcpManager.obtain(server).serverRequestHandler = elicitationHandler(bridge)
                for (tool in mcpManager.toolsFor(server)) {
                    val llmName = uniqueToolName(routes, server.name, tool.name)
                    routes[llmName] = ToolRoute(server.id, server.name, tool.name)
                    toolSpecs.add(
                        ToolSpec(
                            function = FunctionSpec(
                                name = llmName,
                                description = tool.description?.takeIf { it.isNotBlank() }
                                    ?: "[MCP ${server.name}] ${tool.name}",
                                parameters = tool.inputSchema ?: emptyObjectSchema,
                            )
                        )
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                failures += "${server.name}: ${e.message ?: e.toString()}"
            }
        }
        if (failures.isNotEmpty()) {
            record(sessionId, "event", "MCP 连接失败 — ${failures.joinToString("；")}", isError = true)
            bridge.onEvent(AgentEvent.Notice("MCP 连接失败", true))
        }

        val messages = buildHistory(sessionId, settings.systemPrompt)
        var pendingCalls: List<ToolCall> = emptyList()
        var turns = 0
        try {
            while (turns < settings.maxTurns) {
                turns++
                val result = llmClient.streamChat(settings, messages, toolSpecs) { delta ->
                    bridge.onEvent(AgentEvent.AssistantDelta(delta))
                }
                if (result.content.isNotBlank()) {
                    record(sessionId, "assistant", result.content)
                    messages.add(ChatMessage(role = "assistant", content = result.content))
                    bridge.onEvent(AgentEvent.AssistantDone(result.content))
                }
                if (result.toolCalls.isEmpty()) break

                pendingCalls = result.toolCalls
                record(
                    sessionId, "assistant", "",
                    toolCallsJson = json.encodeToString(ListSerializer(ToolCall.serializer()), result.toolCalls),
                )
                messages.add(
                    ChatMessage(
                        role = "assistant",
                        content = result.content.ifBlank { null },
                        toolCalls = result.toolCalls,
                    )
                )

                for (call in result.toolCalls) {
                    val route = routes[call.function.name]
                    val displayName = route?.let { "${it.serverName}.${it.toolName}" } ?: call.function.name
                    val argsPretty = prettyJson(call.function.arguments)
                    bridge.onEvent(AgentEvent.ToolCallStarted(call.id, displayName, argsPretty))
                    val (text, isError) = executeTool(route, call, argsPretty, bridge)
                    record(sessionId, "tool", text, toolCallId = call.id, toolName = displayName, isError = isError)
                    messages.add(ChatMessage(role = "tool", content = text, toolCallId = call.id))
                    bridge.onEvent(AgentEvent.ToolCallFinished(call.id, displayName, text, isError))
                }
                pendingCalls = emptyList()
            }
            if (turns >= settings.maxTurns) {
                record(sessionId, "event", "已达到最大工具调用轮数（${settings.maxTurns}），本轮停止。", isError = true)
            }
        } catch (e: CancellationException) {
            withContext(NonCancellable) {
                record(sessionId, "event", "本轮已停止。", isError = true)
                fillDangling(sessionId, messages, pendingCalls, "工具调用未完成：本轮被停止。")
                repos.touchSession(sessionId)
            }
            bridge.onEvent(AgentEvent.TurnFinished)
            return
        } catch (e: Exception) {
            val msg = e.message ?: e.toString()
            record(sessionId, "event", "Agent 错误：$msg", isError = true)
            fillDangling(sessionId, messages, pendingCalls, "工具调用未完成：$msg")
            bridge.onEvent(AgentEvent.Notice(msg, true))
        }
        repos.touchSession(sessionId)
        bridge.onEvent(AgentEvent.TurnFinished)
    }

    // ------------------------------------------------------------------

    private suspend fun executeTool(
        route: ToolRoute?,
        call: ToolCall,
        argsPretty: String,
        bridge: AgentUiBridge,
    ): Pair<String, Boolean> {
        if (route == null) return "未知工具 '${call.function.name}'。" to true
        val args = parseArguments(call.function.arguments)
        if (repos.needsApproval(route.serverId, route.toolName)) {
            val approved = bridge.requestToolApproval(call.id, "${route.serverName}.${route.toolName}", argsPretty)
            if (!approved) return "用户拒绝了本次工具调用。" to true
        }
        val session = mcpManager.sessionFor(route.serverId)
            ?: return "'${route.serverName}' 的 MCP 会话已断开。" to true
        return try {
            val result = session.callTool(route.toolName, args)
            flattenContent(result) to result.isError
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            "工具调用失败：${e.message ?: e.toString()}" to true
        }
    }

    private suspend fun fillDangling(
        sessionId: String,
        messages: MutableList<ChatMessage>,
        pending: List<ToolCall>,
        note: String,
    ) {
        for (call in pending) {
            repos.insertMessage(sessionId, "tool", note, toolCallId = call.id, toolName = call.function.name, isError = true)
            messages.add(ChatMessage(role = "tool", content = note, toolCallId = call.id))
        }
    }

    private suspend fun buildHistory(sessionId: String, systemPrompt: String): MutableList<ChatMessage> {
        val out = mutableListOf<ChatMessage>()
        if (systemPrompt.isNotBlank()) out.add(ChatMessage(role = "system", content = systemPrompt))
        for (r in repos.messagesList(sessionId)) {
            when (r.role) {
                "user" -> out.add(ChatMessage(role = "user", content = r.content))
                "assistant" -> {
                    val callsJson = r.toolCallsJson
                    if (!callsJson.isNullOrBlank()) {
                        val calls = runCatching {
                            json.decodeFromString(ListSerializer(ToolCall.serializer()), callsJson)
                        }.getOrDefault(emptyList())
                        out.add(ChatMessage(role = "assistant", content = r.content.ifBlank { null }, toolCalls = calls))
                    } else if (r.content.isNotBlank()) {
                        out.add(ChatMessage(role = "assistant", content = r.content))
                    }
                }
                "tool" -> out.add(ChatMessage(role = "tool", content = r.content, toolCallId = r.toolCallId ?: ""))
                // "event" rows are UI-only and never sent back to the LLM
            }
        }
        return out
    }

    private fun elicitationHandler(bridge: AgentUiBridge): ServerRequestHandler = handler@{ method, params ->
        when (method) {
            "elicitation/create" -> {
                val message = (params?.get("message") as? JsonPrimitive)?.contentOrNull
                    ?: "MCP 服务器请求补充信息。"
                val fields = parseRequestedSchema(params?.get("requestedSchema") as? JsonObject)
                val response = bridge.requestElicitation(ElicitationRequest(message, fields))
                JsonRpcResult.Success(
                    buildJsonObject {
                        put("action", response.action)
                        if (response.action == "accept" && response.values.isNotEmpty()) {
                            put("content", buildJsonObject {
                                response.values.forEach { (k, v) -> put(k, v) }
                            })
                        }
                    }
                )
            }
            else -> JsonRpcResult.Failure(-32601, "Method not supported: $method")
        }
    }

    private fun parseRequestedSchema(schema: JsonObject?): List<ElicitationField> {
        val props = schema?.get("properties") as? JsonObject ?: return emptyList()
        val required = (schema["required"] as? JsonArray)
            ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
            ?.toSet() ?: emptySet()
        return props.map { (name, el) ->
            val obj = el as? JsonObject
            ElicitationField(
                name = name,
                description = (obj?.get("description") as? JsonPrimitive)?.contentOrNull,
                type = (obj?.get("type") as? JsonPrimitive)?.contentOrNull ?: "string",
                enumValues = (obj?.get("enum") as? JsonArray)
                    ?.mapNotNull { (it as? JsonPrimitive)?.contentOrNull } ?: emptyList(),
                required = name in required,
            )
        }
    }

    private fun flattenContent(result: McpToolResult): String {
        if (result.content.isEmpty()) return "(空结果)"
        val text = result.content.joinToString("\n") { c ->
            when (c.type) {
                "text" -> c.text ?: ""
                "image" -> "[图片 ${c.mimeType ?: "image"}]"
                "audio" -> "[音频 ${c.mimeType ?: "audio"}]"
                "resource", "resource_link", "embedded_resource" ->
                    "[资源] ${c.resource?.toString()?.take(2000) ?: c.text ?: ""}"
                else -> c.text ?: c.toString()
            }
        }
        return text.ifBlank { "(空结果)" }
    }

    private fun parseArguments(raw: String): JsonObject {
        if (raw.isBlank()) return buildJsonObject { }
        return runCatching { Json.parseToJsonElement(raw) as? JsonObject }.getOrNull() ?: buildJsonObject { }
    }

    private fun prettyJson(raw: String): String {
        if (raw.isBlank()) return "{}"
        val pretty = Json { prettyPrint = true }
        return runCatching { pretty.encodeToString(JsonElement.serializer(), Json.parseToJsonElement(raw)) }
            .getOrDefault(raw)
    }

    private fun uniqueToolName(routes: Map<String, ToolRoute>, serverName: String, toolName: String): String {
        val s = sanitize(serverName).take(20).ifBlank { "srv" }
        val t = sanitize(toolName).take(40).ifBlank { "tool" }
        val base = "${s}__${t}"
        var name = base.take(64)
        var i = 2
        while (routes.containsKey(name)) {
            val suffix = "_$i"
            name = base.take(64 - suffix.length) + suffix
            i++
        }
        return name
    }

    private fun sanitize(raw: String): String = buildString(raw.length) {
        for (c in raw) {
            append(if ((c.isLetterOrDigit() && c.code < 128) || c == '_' || c == '-') c else '_')
        }
    }

    private suspend fun record(
        sessionId: String,
        role: String,
        content: String,
        toolCallsJson: String? = null,
        toolCallId: String? = null,
        toolName: String? = null,
        isError: Boolean = false,
    ) = repos.insertMessage(sessionId, role, content, toolCallsJson, toolCallId, toolName, isError)
}
