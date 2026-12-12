package com.mobilemcphost.android.di

import android.content.Context
import com.mobilemcphost.android.ui.ChatPresenter
import com.mobilemcphost.android.ui.ServersPresenter
import com.mobilemcphost.android.ui.SessionsPresenter
import com.mobilemcphost.android.ui.SettingsPresenter
import com.mobilemcphost.shared.agent.AgentOrchestrator
import com.mobilemcphost.shared.data.DatabaseDriverFactory
import com.mobilemcphost.shared.data.Repositories
import com.mobilemcphost.shared.db.AppDatabase
import com.mobilemcphost.shared.llm.OpenAiCompatClient
import com.mobilemcphost.shared.mcp.McpHostManager
import com.mobilemcphost.shared.update.UpdateClient
import com.mobilemcphost.shared.util.createPlatformHttpClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

/**
 * Manual DI container living in the Application scope — survives configuration
 * changes, so running agent turns and MCP sessions are not torn down on rotation.
 */
class AppContainer(context: Context) {

    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val httpClient = createPlatformHttpClient()
    private val database = AppDatabase(DatabaseDriverFactory(context.applicationContext).createDriver())

    val repos = Repositories(database, Dispatchers.IO)
    val mcpManager = McpHostManager(httpClient, scope)
    val llmClient = OpenAiCompatClient(httpClient)
    val orchestrator = AgentOrchestrator(repos, mcpManager, llmClient)
    val updateClient = UpdateClient(httpClient)

    val sessions = SessionsPresenter(this)
    val servers = ServersPresenter(this)
    val settings = SettingsPresenter(this)

    private val chats = mutableMapOf<String, ChatPresenter>()

    fun chat(sessionId: String): ChatPresenter =
        chats.getOrPut(sessionId) { ChatPresenter(this, sessionId) }

    fun releaseChat(sessionId: String) {
        chats.remove(sessionId)?.dispose()
    }
}
