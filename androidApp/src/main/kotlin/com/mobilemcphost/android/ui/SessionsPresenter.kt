package com.mobilemcphost.android.ui

import com.mobilemcphost.android.di.AppContainer
import com.mobilemcphost.shared.data.SessionSummary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class SessionsPresenter(private val container: AppContainer) {

    private val _sessions = MutableStateFlow<List<SessionSummary>>(emptyList())
    val sessions: StateFlow<List<SessionSummary>> = _sessions.asStateFlow()

    init {
        container.scope.launch {
            container.repos.sessionsFlow().collect { _sessions.value = it }
        }
    }

    suspend fun createSession(): String = container.repos.createSession()

    fun rename(id: String, title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        container.scope.launch { container.repos.renameSession(id, clean) }
    }

    fun delete(id: String) {
        container.scope.launch {
            container.repos.deleteSession(id)
            container.releaseChat(id)
        }
    }
}
