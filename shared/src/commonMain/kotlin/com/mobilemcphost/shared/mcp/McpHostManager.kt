package com.mobilemcphost.shared.mcp

import com.mobilemcphost.shared.data.ServerConfig
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.datetime.Clock

/** Result of the one-click connectivity test (differentiator feature). */
data class ConnectionTestResult(
    val ok: Boolean,
    val serverName: String?,
    val serverVersion: String?,
    val protocolVersion: String?,
    val toolCount: Int,
    val elapsedMs: Long,
    val error: String?,
    val tools: List<McpTool>,
)

/**
 * Keeps live [McpSession]s keyed by server id, caches their tool lists and
 * provides the one-shot connectivity test. Sessions are re-established
 * automatically when the server configuration (url/headers) changes.
 */
class McpHostManager(
    private val httpClient: HttpClient,
    private val scope: CoroutineScope,
) {
    private val mutex = Mutex()
    private val sessions = mutableMapOf<String, McpSession>()
    private val toolsCache = mutableMapOf<String, List<McpTool>>()
    private val fingerprints = mutableMapOf<String, String>()

    private fun fingerprint(server: ServerConfig): String {
        val headers = server.effectiveHeaders().entries.sortedBy { it.key }
            .joinToString(",") { "${it.key}=${it.value}" }
        return "${server.url}|$headers"
    }

    /** Returns an initialized session for [server], reconnecting when its config changed. */
    suspend fun obtain(server: ServerConfig): McpSession = mutex.withLock {
        val fp = fingerprint(server)
        val existing = sessions[server.id]
        if (existing != null && fingerprints[server.id] == fp) {
            return@withLock existing
        }
        if (existing != null) {
            scope.launch { runCatching { existing.close() } }
        }
        val session = McpSession(httpClient, server.url, server.effectiveHeaders(), scope)
        session.initialize()
        sessions[server.id] = session
        fingerprints[server.id] = fp
        toolsCache.remove(server.id)
        session
    }

    suspend fun toolsFor(server: ServerConfig): List<McpTool> {
        toolsCache[server.id]?.let { return it }
        val session = obtain(server)
        val tools = session.listTools()
        mutex.withLock { toolsCache[server.id] = tools }
        return tools
    }

    suspend fun sessionFor(serverId: String): McpSession? = mutex.withLock { sessions[serverId] }

    suspend fun refreshTools(server: ServerConfig): List<McpTool> {
        mutex.withLock { toolsCache.remove(server.id) }
        return toolsFor(server)
    }

    suspend fun invalidate(serverId: String) {
        val old = mutex.withLock {
            fingerprints.remove(serverId)
            toolsCache.remove(serverId)
            sessions.remove(serverId)
        }
        old?.let { scope.launch { runCatching { it.close() } } }
    }

    suspend fun disconnectAll() {
        val all = mutex.withLock {
            fingerprints.clear()
            toolsCache.clear()
            val copy = sessions.values.toList()
            sessions.clear()
            copy
        }
        all.forEach { runCatching { it.close() } }
    }

    /** One-click connectivity test: initialize + tools/list on a throwaway session. */
    suspend fun testConnection(server: ServerConfig): ConnectionTestResult {
        val started = Clock.System.now().toEpochMilliseconds()
        val probe = McpSession(httpClient, server.url, server.effectiveHeaders(), scope)
        return try {
            val init = probe.initialize(timeoutMs = 20_000)
            val tools = probe.listTools()
            ConnectionTestResult(
                ok = true,
                serverName = init.serverInfo?.name,
                serverVersion = init.serverInfo?.version,
                protocolVersion = init.protocolVersion,
                toolCount = tools.size,
                elapsedMs = Clock.System.now().toEpochMilliseconds() - started,
                error = null,
                tools = tools,
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            ConnectionTestResult(
                ok = false,
                serverName = null,
                serverVersion = null,
                protocolVersion = null,
                toolCount = 0,
                elapsedMs = Clock.System.now().toEpochMilliseconds() - started,
                error = e.message ?: e.toString(),
                tools = emptyList(),
            )
        } finally {
            runCatching { probe.close() }
        }
    }
}
