package com.mobilemcphost.android.ui

import com.mobilemcphost.android.di.AppContainer
import com.mobilemcphost.shared.agent.AgentEvent
import com.mobilemcphost.shared.agent.AgentUiBridge
import com.mobilemcphost.shared.agent.ElicitationRequest
import com.mobilemcphost.shared.agent.ElicitationResponse
import com.mobilemcphost.shared.data.MessageRecord
import com.mobilemcphost.shared.data.ServerConfig
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

enum class ToolCallStatus { QUEUED, RUNNING, AWAITING_APPROVAL, DONE, ERROR }

data class ActiveCall(
    val callId: String,
    val displayName: String,
    val argsJson: String,
    val status: ToolCallStatus,
)

data class PendingApproval(
    val callId: String,
    val displayName: String,
    val argsJson: String,
)

data class PendingElicitation(val request: ElicitationRequest)

/**
 * Chat screen state holder for one session. Cached per session id inside
 * [AppContainer] so an agent turn survives configuration changes.
 */
class ChatPresenter(
    private val container: AppContainer,
    val sessionId: String,
) {
    private val scope = container.scope
    private val repos = container.repos

    private val _title = MutableStateFlow("")
    val title: StateFlow<String> = _title.asStateFlow()

    private val _messages = MutableStateFlow<List<MessageRecord>>(emptyList())
    val messages: StateFlow<List<MessageRecord>> = _messages.asStateFlow()

    private val _allServers = MutableStateFlow<List<ServerConfig>>(emptyList())
    val allServers: StateFlow<List<ServerConfig>> = _allServers.asStateFlow()

    private val _boundIds = MutableStateFlow<Set<String>>(emptySet())
    val boundIds: StateFlow<Set<String>> = _boundIds.asStateFlow()

    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _streamingText = MutableStateFlow("")
    val streamingText: StateFlow<String> = _streamingText.asStateFlow()

    private val _activeCalls = MutableStateFlow<Map<String, ActiveCall>>(emptyMap())
    val activeCalls: StateFlow<Map<String, ActiveCall>> = _activeCalls.asStateFlow()

    private val _pendingApproval = MutableStateFlow<PendingApproval?>(null)
    val pendingApproval: StateFlow<PendingApproval?> = _pendingApproval.asStateFlow()

    private val _pendingElicitation = MutableStateFlow<PendingElicitation?>(null)
    val pendingElicitation: StateFlow<PendingElicitation?> = _pendingElicitation.asStateFlow()

    private var turnJob: Job? = null
    private var approvalDeferred: CompletableDeferred<Boolean>? = null
    private var elicitationDeferred: CompletableDeferred<ElicitationResponse>? = null

    init {
        scope.launch {
            repos.messagesFlow(sessionId).collect {
                _messages.value = it
                refreshTitle()
            }
        }
        scope.launch { repos.serversFlow().collect { _allServers.value = it } }
        scope.launch { repos.boundServerIdsFlow(sessionId).collect { _boundIds.value = it } }
        scope.launch { refreshTitle() }
    }

    private suspend fun refreshTitle() {
        _title.value = repos.sessionById(sessionId)?.title ?: ""
    }

    fun send(rawText: String) {
        val text = rawText.trim()
        if (text.isEmpty() || _isRunning.value) return
        _isRunning.value = true
        turnJob = scope.launch {
            try {
                container.orchestrator.runTurn(sessionId, text, bridge)
            } finally {
                _isRunning.value = false
                _streamingText.value = ""
                _activeCalls.value = emptyMap()
                refreshTitle()
            }
        }
    }

    fun stop() {
        turnJob?.cancel()
    }

    fun toggleBound(serverId: String, bound: Boolean) {
        scope.launch { repos.setServerBound(sessionId, serverId, bound) }
    }

    fun refreshMcpTools() {
        scope.launch {
            for (server in repos.serversForSession(sessionId).filter { it.enabled }) {
                runCatching { container.mcpManager.refreshTools(server) }
            }
        }
    }

    fun resolveApproval(approved: Boolean) {
        approvalDeferred?.complete(approved)
    }

    fun resolveElicitation(response: ElicitationResponse) {
        elicitationDeferred?.complete(response)
    }

    fun dispose() {
        turnJob?.cancel()
    }

    private val bridge = object : AgentUiBridge {

        override suspend fun requestToolApproval(callId: String, displayName: String, argsJson: String): Boolean {
            val deferred = CompletableDeferred<Boolean>()
            approvalDeferred = deferred
            _pendingApproval.value = PendingApproval(callId, displayName, argsJson)
            updateCallStatus(callId, ToolCallStatus.AWAITING_APPROVAL)
            return try {
                deferred.await()
            } finally {
                _pendingApproval.value = null
                approvalDeferred = null
                updateCallStatus(callId, ToolCallStatus.RUNNING)
            }
        }

        override suspend fun requestElicitation(request: ElicitationRequest): ElicitationResponse {
            val deferred = CompletableDeferred<ElicitationResponse>()
            elicitationDeferred = deferred
            _pendingElicitation.value = PendingElicitation(request)
            return try {
                deferred.await()
            } finally {
                _pendingElicitation.value = null
                elicitationDeferred = null
            }
        }

        override fun onEvent(event: AgentEvent) {
            when (event) {
                is AgentEvent.AssistantDelta -> _streamingText.value += event.text
                is AgentEvent.AssistantDone -> _streamingText.value = ""
                is AgentEvent.ToolCallStarted -> {
                    _streamingText.value = ""
                    _activeCalls.value = _activeCalls.value +
                        (event.callId to ActiveCall(event.callId, event.displayName, event.argsJson, ToolCallStatus.RUNNING))
                }
                is AgentEvent.ToolCallFinished -> {
                    val prev = _activeCalls.value[event.callId]
                    val status = if (event.isError) ToolCallStatus.ERROR else ToolCallStatus.DONE
                    _activeCalls.value = _activeCalls.value +
                        (event.callId to ActiveCall(event.callId, event.displayName, prev?.argsJson ?: "", status))
                }
                is AgentEvent.Notice -> Unit
                AgentEvent.TurnFinished -> Unit
            }
        }
    }

    private fun updateCallStatus(callId: String, status: ToolCallStatus) {
        val current = _activeCalls.value[callId] ?: return
        _activeCalls.value = _activeCalls.value + (callId to current.copy(status = status))
    }
}
