package com.mobilemcphost.android.ui

import com.mobilemcphost.android.di.AppContainer
import com.mobilemcphost.shared.mcp.McpTool
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class ToolsState(
    val loading: Boolean = false,
    val error: String? = null,
    val tools: List<McpTool> = emptyList(),
    val approvals: Map<String, Boolean> = emptyMap(),
)

/** Created per navigation (remember) — tool list is re-fetched on open. */
class ToolsPresenter(
    private val container: AppContainer,
    private val serverId: String,
) {
    private val _state = MutableStateFlow(ToolsState())
    val state: StateFlow<ToolsState> = _state.asStateFlow()

    init {
        container.scope.launch {
            container.repos.approvalsFlow(serverId).collect { map ->
                _state.value = _state.value.copy(approvals = map)
            }
        }
        reload()
    }

    fun reload() {
        _state.value = _state.value.copy(loading = true, error = null)
        container.scope.launch {
            val cfg = container.repos.serverById(serverId)
            if (cfg == null) {
                _state.value = _state.value.copy(loading = false, error = "MCP 服务不存在")
                return@launch
            }
            try {
                val tools = container.mcpManager.refreshTools(cfg)
                _state.value = _state.value.copy(loading = false, tools = tools)
            } catch (e: Exception) {
                _state.value = _state.value.copy(loading = false, error = e.message ?: e.toString())
            }
        }
    }

    fun setApproval(toolName: String, needs: Boolean) {
        container.scope.launch { container.repos.setApproval(serverId, toolName, needs) }
    }
}
