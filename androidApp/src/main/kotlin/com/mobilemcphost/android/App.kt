package com.mobilemcphost.android

import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mobilemcphost.android.di.AppContainer
import com.mobilemcphost.android.ui.ChatScreen
import com.mobilemcphost.android.ui.ServerEditPresenter
import com.mobilemcphost.android.ui.ServerEditScreen
import com.mobilemcphost.android.ui.ServersScreen
import com.mobilemcphost.android.ui.SessionsScreen
import com.mobilemcphost.android.ui.SettingsScreen
import com.mobilemcphost.android.ui.ToolsPresenter
import com.mobilemcphost.android.ui.ToolsScreen
import com.mobilemcphost.android.ui.theme.AppTheme
import androidx.compose.runtime.remember

private val TOP_LEVEL_ROUTES = setOf("sessions", "servers", "settings")

@Composable
fun App(container: AppContainer) {
    AppTheme {
        val navController = rememberNavController()
        val backStackEntry by navController.currentBackStackEntryAsState()
        val currentRoute = backStackEntry?.destination?.route

        Scaffold(
            bottomBar = {
                if (currentRoute in TOP_LEVEL_ROUTES) {
                    NavigationBar {
                        NavigationBarItem(
                            selected = currentRoute == "sessions",
                            onClick = { navController.navigateTopLevel("sessions") },
                            icon = { Icon(Icons.Filled.List, contentDescription = null) },
                            label = { Text("会话") },
                        )
                        NavigationBarItem(
                            selected = currentRoute == "servers",
                            onClick = { navController.navigateTopLevel("servers") },
                            icon = { Icon(Icons.Filled.Build, contentDescription = null) },
                            label = { Text("MCP") },
                        )
                        NavigationBarItem(
                            selected = currentRoute == "settings",
                            onClick = { navController.navigateTopLevel("settings") },
                            icon = { Icon(Icons.Filled.Settings, contentDescription = null) },
                            label = { Text("设置") },
                        )
                    }
                }
            }
        ) { padding ->
            NavHost(
                navController = navController,
                startDestination = "sessions",
                modifier = Modifier.padding(padding),
            ) {
                composable("sessions") {
                    SessionsScreen(
                        presenter = container.sessions,
                        onOpenSession = { id -> navController.navigate("chat/$id") },
                    )
                }
                composable("chat/{sessionId}") { entry ->
                    val id = entry.arguments?.getString("sessionId") ?: return@composable
                    ChatScreen(
                        presenter = container.chat(id),
                        onBack = { navController.popBackStack() },
                    )
                }
                composable("servers") {
                    ServersScreen(
                        presenter = container.servers,
                        onEdit = { id -> navController.navigate("server_edit/$id") },
                        onTools = { id -> navController.navigate("tools/$id") },
                    )
                }
                composable("server_edit/{serverId}") { entry ->
                    val raw = entry.arguments?.getString("serverId")
                    val serverId = if (raw == null || raw == "new") null else raw
                    val presenter = remember(raw) { ServerEditPresenter(container, serverId) }
                    ServerEditScreen(presenter = presenter, onDone = { navController.popBackStack() })
                }
                composable("tools/{serverId}") { entry ->
                    val id = entry.arguments?.getString("serverId") ?: return@composable
                    val presenter = remember(id) { ToolsPresenter(container, id) }
                    ToolsScreen(presenter = presenter, onBack = { navController.popBackStack() })
                }
                composable("settings") {
                    SettingsScreen(presenter = container.settings)
                }
            }
        }
    }
}

private fun androidx.navigation.NavHostController.navigateTopLevel(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) { saveState = true }
        launchSingleTop = true
        restoreState = true
    }
}
