package com.mobilemcphost.android.ui

import com.mobilemcphost.android.di.AppContainer
import com.mobilemcphost.shared.data.ServerConfig
import com.mobilemcphost.shared.mcp.ConnectionTestResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class HeaderPair(val key: String, val value: String)

data class ServerEditState(
    val serverId: String? = null,
    val name: String = "",
    val url: String = "",
    val bearerToken: String = "",
    val headers: List<HeaderPair> = emptyList(),
    val saved: Boolean = false,
    val deleted: Boolean = false,
    val error: String? = null,
    val testing: Boolean = false,
    val testResult: ConnectionTestResult? = null,
)

/** Created per navigation (remember), not cached — form state is screen-local. */
class ServerEditPresenter(
    private val container: AppContainer,
    serverId: String?,
) {
    private val scope = container.scope

    private val _state = MutableStateFlow(ServerEditState(serverId = serverId))
    val state: StateFlow<ServerEditState> = _state.asStateFlow()

    init {
        if (serverId != null) {
            scope.launch {
                val s = container.repos.serverById(serverId) ?: return@launch
                _state.value = _state.value.copy(
                    name = s.name,
                    url = s.url,
                    bearerToken = s.bearerToken,
                    headers = s.headers.map { HeaderPair(it.key, it.value) },
                )
            }
        }
    }

    fun patch(transform: ServerEditState.() -> ServerEditState) {
        _state.value = _state.value.transform()
    }

    fun addHeader() = patch { copy(headers = headers + HeaderPair("", "")) }

    fun removeHeader(index: Int) = patch {
        copy(headers = headers.filterIndexed { i, _ -> i != index })
    }

    fun save() {
        val s = _state.value
        if (s.name.isBlank() || s.url.isBlank()) {
            patch { copy(error = "名称和 URL 不能为空") }
            return
        }
        if (!s.url.startsWith("http://") && !s.url.startsWith("https://")) {
            patch { copy(error = "URL 必须以 http:// 或 https:// 开头") }
            return
        }
        scope.launch {
            val headers = s.headers.filter { it.key.isNotBlank() }.associate { it.key.trim() to it.value }
            val id = container.repos.saveServer(s.serverId, s.name, s.url, headers, s.bearerToken)
            s.serverId?.let { container.mcpManager.invalidate(it) }
            _state.value = _state.value.copy(serverId = id, saved = true, error = null)
        }
    }

    fun test() {
        val s = _state.value
        if (s.url.isBlank()) {
            patch { copy(error = "请先填写 URL") }
            return
        }
        patch { copy(testing = true, testResult = null, error = null) }
        scope.launch {
            val headers = s.headers.filter { it.key.isNotBlank() }.associate { it.key.trim() to it.value }
            val probe = ServerConfig(
                id = s.serverId ?: "probe",
                name = s.name.ifBlank { "server" },
                url = s.url.trim(),
                headers = headers,
                bearerToken = s.bearerToken,
                enabled = true,
                createdAt = "",
            )
            val result = container.mcpManager.testConnection(probe)
            _state.value = _state.value.copy(testing = false, testResult = result)
        }
    }

    fun delete() {
        val id = _state.value.serverId ?: return
        scope.launch {
            container.repos.deleteServer(id)
            container.mcpManager.invalidate(id)
            _state.value = _state.value.copy(deleted = true)
        }
    }
}
