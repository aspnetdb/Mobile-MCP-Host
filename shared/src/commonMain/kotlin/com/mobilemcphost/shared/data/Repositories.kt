package com.mobilemcphost.shared.data

import app.cash.sqldelight.coroutines.asFlow
import app.cash.sqldelight.coroutines.mapToList
import com.mobilemcphost.shared.db.AppDatabase
import com.mobilemcphost.shared.db.McpServer
import com.mobilemcphost.shared.db.Message
import com.mobilemcphost.shared.util.nowIso
import com.mobilemcphost.shared.util.randomId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive

/** All local persistence, wrapped around the generated [AppDatabase]. */
class Repositories(
    private val db: AppDatabase,
    private val io: CoroutineDispatcher,
) {
    private val q get() = db.appDatabaseQueries
    private val json = Json { ignoreUnknownKeys = true }

    // ------------------------------------------------------------------ LLM

    suspend fun llmSettings(): LlmSettings = withContext(io) {
        val row = q.getLlmConfig().executeAsOneOrNull()
        if (row == null) LlmSettings() else LlmSettings(
            baseUrl = row.baseUrl,
            apiKey = row.apiKey,
            model = row.model,
            systemPrompt = row.systemPrompt.ifBlank { LlmSettings.DEFAULT_SYSTEM_PROMPT },
            temperature = row.temperature,
            maxTurns = row.maxTurns.toInt(),
        )
    }

    suspend fun saveLlmSettings(settings: LlmSettings) = withContext(io) {
        q.upsertLlmConfig(
            baseUrl = settings.baseUrl.trim(),
            apiKey = settings.apiKey.trim(),
            model = settings.model.trim(),
            systemPrompt = settings.systemPrompt,
            temperature = settings.temperature,
            maxTurns = settings.maxTurns.toLong(),
        )
    }

    // -------------------------------------------------------------- servers

    fun serversFlow(): Flow<List<ServerConfig>> =
        q.getAllServers().asFlow().mapToList(io).map { rows -> rows.map { it.toConfig() } }

    suspend fun serverById(id: String): ServerConfig? = withContext(io) {
        q.getServerById(id).executeAsOneOrNull()?.toConfig()
    }

    /** Insert (id == null) or update. Returns the server id. */
    suspend fun saveServer(
        id: String?,
        name: String,
        url: String,
        headers: Map<String, String>,
        bearerToken: String,
    ): String = withContext(io) {
        val serverId = id ?: randomId()
        val headersJson = JsonObject(headers.mapValues { JsonPrimitive(it.value) }).toString()
        if (id == null) {
            q.insertServer(serverId, name.trim(), url.trim(), headersJson, bearerToken.trim(), 1L, nowIso())
        } else {
            q.updateServer(name.trim(), url.trim(), headersJson, bearerToken.trim(), serverId)
        }
        serverId
    }

    suspend fun setServerEnabled(id: String, enabled: Boolean) = withContext(io) {
        q.setServerEnabled(if (enabled) 1L else 0L, id)
    }

    suspend fun deleteServer(id: String) = withContext(io) {
        q.deleteServer(id)
        q.deleteApprovalsForServer(id)
    }

    // ------------------------------------------------------------ approvals

    fun approvalsFlow(serverId: String): Flow<Map<String, Boolean>> =
        q.getApprovalsForServer(serverId).asFlow().mapToList(io)
            .map { rows -> rows.associate { it.toolName to (it.needsApproval == 1L) } }

    suspend fun needsApproval(serverId: String, toolName: String): Boolean = withContext(io) {
        q.getApprovalsForServer(serverId).executeAsList()
            .any { it.toolName == toolName && it.needsApproval == 1L }
    }

    suspend fun setApproval(serverId: String, toolName: String, needs: Boolean) = withContext(io) {
        q.upsertApproval(serverId, toolName, if (needs) 1L else 0L)
    }

    // ------------------------------------------------------------- sessions

    fun sessionsFlow(): Flow<List<SessionSummary>> =
        q.getAllSessions().asFlow().mapToList(io).map { rows ->
            rows.map { SessionSummary(it.id, it.title, it.updatedAt) }
        }

    suspend fun sessionById(id: String): SessionSummary? = withContext(io) {
        q.getSessionById(id).executeAsOneOrNull()?.let { SessionSummary(it.id, it.title, it.updatedAt) }
    }

    suspend fun createSession(title: String = DEFAULT_SESSION_TITLE): String = withContext(io) {
        val id = randomId()
        val now = nowIso()
        q.insertSession(id, title, now, now)
        id
    }

    suspend fun renameSession(id: String, title: String) = withContext(io) {
        q.renameSession(title, nowIso(), id)
    }

    suspend fun touchSession(id: String) = withContext(io) {
        q.touchSession(nowIso(), id)
    }

    suspend fun deleteSession(id: String) = withContext(io) {
        q.deleteMessagesForSession(id)
        q.deleteBindingsForSession(id)
        q.deleteSession(id)
    }

    // -------------------------------------------------- session MCP binding

    fun boundServerIdsFlow(sessionId: String): Flow<Set<String>> =
        q.boundServerIds(sessionId).asFlow().mapToList(io).map { it.toSet() }

    suspend fun boundServerIds(sessionId: String): Set<String> = withContext(io) {
        q.boundServerIds(sessionId).executeAsList().toSet()
    }

    suspend fun serversForSession(sessionId: String): List<ServerConfig> = withContext(io) {
        q.serversForSession(sessionId).executeAsList().map { it.toConfig() }
    }

    suspend fun setServerBound(sessionId: String, serverId: String, bound: Boolean) = withContext(io) {
        if (bound) q.bindServer(sessionId, serverId) else q.unbindServer(sessionId, serverId)
    }

    // ------------------------------------------------------------- messages

    fun messagesFlow(sessionId: String): Flow<List<MessageRecord>> =
        q.messagesForSession(sessionId).asFlow().mapToList(io).map { rows -> rows.map { it.toRecord() } }

    suspend fun messagesList(sessionId: String): List<MessageRecord> = withContext(io) {
        q.messagesForSession(sessionId).executeAsList().map { it.toRecord() }
    }

    suspend fun insertMessage(
        sessionId: String,
        role: String,
        content: String,
        toolCallsJson: String? = null,
        toolCallId: String? = null,
        toolName: String? = null,
        isError: Boolean = false,
    ) = withContext(io) {
        q.insertMessage(
            sessionId, role, content, toolCallsJson, toolCallId, toolName,
            if (isError) 1L else 0L, nowIso(),
        )
    }

    // -------------------------------------------------------------- mapping

    private fun McpServer.toConfig() = ServerConfig(
        id = id,
        name = name,
        url = url,
        headers = parseHeaders(headersJson),
        bearerToken = bearerToken,
        enabled = enabled == 1L,
        createdAt = createdAt,
    )

    private fun parseHeaders(raw: String): Map<String, String> = runCatching {
        (json.parseToJsonElement(raw) as? JsonObject)
            ?.mapValues { (it.value as? JsonPrimitive)?.content ?: it.value.toString() }
            ?: emptyMap()
    }.getOrDefault(emptyMap())

    private fun Message.toRecord() = MessageRecord(
        id = id,
        sessionId = sessionId,
        role = role,
        content = content,
        toolCallsJson = toolCallsJson,
        toolCallId = toolCallId,
        toolName = toolName,
        isError = isError == 1L,
        createdAt = createdAt,
    )
}
