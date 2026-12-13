package com.mobilemcphost.android

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.List
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.mobilemcphost.android.di.AppContainer
import com.mobilemcphost.android.ui.*
import com.mobilemcphost.android.ui.theme.AppTheme
import com.mobilemcphost.android.update.UpdateDownloader
import com.mobilemcphost.shared.update.UpdateCheckResult
import kotlinx.coroutines.launch

private val TOP_LEVEL_ROUTES = setOf("sessions", "servers", "settings")

@Composable
fun App(container: AppContainer) {
    val context = LocalContext.current
    var updateResult by remember { mutableStateOf<UpdateCheckResult?>(null) }
    var showDownloadDialog by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(0) }
    var isDownloading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val downloader = remember { UpdateDownloader(context) }

    // Check for updates on startup
    LaunchedEffect(Unit) {
        val packageInfo = context.packageManager.getPackageInfo(context.packageName, 0)
        val versionName = packageInfo.versionName ?: "0.0.0"
        val result = container.updateClient.checkForUpdate(versionName)
        if (result.hasUpdate) {
            updateResult = result
        }
    }

    // Update dialog
    updateResult?.let { result ->
        if (showDownloadDialog) {
            // Download progress dialog
            AlertDialog(
                onDismissRequest = { if (!result.forced) showDownloadDialog = false },
                title = { Text("正在下载更新") },
                text = {
                    Column {
                        Text("版本 ${result.latestVersion}")
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            progress = { downloadProgress / 100f },
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("$downloadProgress%")
                    }
                },
                confirmButton = {},
            )
        } else {
            // Update available dialog
            AlertDialog(
                onDismissRequest = { if (!result.forced) updateResult = null },
                title = { Text("发现新版本 ${result.latestVersion}") },
                text = {
                    Text(
                        buildString {
                            if (!result.changelog.isNullOrBlank()) {
                                append(result.changelog)
                                append("\n\n")
                            }
                            append("当前版本：${result.currentVersion}")
                        }
                    )
                },
                confirmButton = {
                    TextButton(onClick = {
                        showDownloadDialog = true
                        isDownloading = true
                        scope.launch {
                            // Try ZIP download first
                            val zipUrl = result.downloadUrlZip
                            if (zipUrl != null) {
                                val apkFile = downloader.downloadAndExtractApk(
                                    url = zipUrl,
                                    onProgress = { progress -> downloadProgress = progress }
                                )
                                if (apkFile != null) {
                                    downloader.installApk(apkFile)
                                    isDownloading = false
                                    showDownloadDialog = false
                                    if (!result.forced) updateResult = null
                                    return@launch
                                }
                            }
                            
                            // Fallback to APK download via browser
                            result.downloadUrl?.let { url ->
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                                context.startActivity(intent)
                            }
                            isDownloading = false
                            showDownloadDialog = false
                            if (!result.forced) updateResult = null
                        }
                    }) {
                        Text("立即下载")
                    }
                },
                dismissButton = if (!result.forced) {
                    { TextButton(onClick = { updateResult = null }) { Text("稍后") } }
                } else null,
            )
        }
    }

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
