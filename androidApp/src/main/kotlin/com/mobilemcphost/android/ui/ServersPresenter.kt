package com.mobilemcphost.android.ui

import com.mobilemcphost.android.di.AppContainer
import com.mobilemcphost.shared.data.ServerConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class ServersPresenter(private val container: AppContainer) {

    private val _servers = MutableStateFlow<List<ServerConfig>>(emptyList())
    val servers: StateFlow<List<ServerConfig>> = _servers.asStateFlow()

    init {
        container.scope.launch {
            container.repos.serversFlow().collect { _servers.value = it }
        }
    }

    fun setEnabled(id: String, enabled: Boolean) {
        container.scope.launch {
            container.repos.setServerEnabled(id, enabled)
            if (!enabled) container.mcpManager.invalidate(id)
        }
    }

    fun delete(id: String) {
        container.scope.launch {
            container.repos.deleteServer(id)
            container.mcpManager.invalidate(id)
        }
    }
}
