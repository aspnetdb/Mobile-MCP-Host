package com.mobilemcphost.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobilemcphost.shared.mcp.McpConfigParser

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ServerEditScreen(
    presenter: ServerEditPresenter,
    onDone: () -> Unit,
) {
    val state by presenter.state.collectAsState()
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var showJsonImportDialog by remember { mutableStateOf(false) }

    LaunchedEffect(state.saved, state.deleted) {
        if (state.saved || state.deleted) onDone()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        if (state.serverId == null) "添加 MCP 服务" else "编辑 MCP 服务",
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onDone) { Icon(Icons.Filled.ArrowBack, contentDescription = "返回") }
                },
                actions = {
                    if (state.serverId != null) {
                        IconButton(onClick = { showDeleteConfirm = true }) {
                            Icon(Icons.Filled.Delete, contentDescription = "删除", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                    TextButton(onClick = { presenter.save() }) { Text("保存") }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // JSON Import Button
            OutlinedButton(
                onClick = { showJsonImportDialog = true },
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("  从 JSON 导入配置")
            }

            OutlinedTextField(
                value = state.name,
                onValueChange = { presenter.patch { copy(name = it) } },
                label = { Text("名称 *") },
                supportingText = { Text("用于展示与工具前缀，例如 Matica") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.url,
                onValueChange = { presenter.patch { copy(url = it) } },
                label = { Text("Streamable HTTP URL *") },
                supportingText = { Text("例如 https://host/mcp，支持 Tailscale / Cloudflare Tunnel 端点") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )
            OutlinedTextField(
                value = state.bearerToken,
                onValueChange = { presenter.patch { copy(bearerToken = it) } },
                label = { Text("Bearer Token（可选）") },
                supportingText = { Text("自动作为 Authorization: Bearer <token> 请求头发送") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
            )

            Text("自定义请求头（可选）", style = MaterialTheme.typography.titleSmall)
            state.headers.forEachIndexed { index, pair ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = pair.key,
                        onValueChange = { v ->
                            presenter.patch {
                                copy(headers = headers.mapIndexed { i, h -> if (i == index) h.copy(key = v) else h })
                            }
                        },
                        label = { Text("Header") },
                        singleLine = true,
                        modifier = Modifier.weight(0.4f),
                    )
                    OutlinedTextField(
                        value = pair.value,
                        onValueChange = { v ->
                            presenter.patch {
                                copy(headers = headers.mapIndexed { i, h -> if (i == index) h.copy(value = v) else h })
                            }
                        },
                        label = { Text("值") },
                        singleLine = true,
                        modifier = Modifier.weight(0.6f).padding(start = 8.dp),
                    )
                    IconButton(onClick = { presenter.removeHeader(index) }) {
                        Icon(Icons.Filled.Close, contentDescription = "移除该请求头")
                    }
                }
            }
            TextButton(onClick = { presenter.addHeader() }) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(" 添加请求头")
            }

            state.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }

            Button(
                onClick = { presenter.test() },
                enabled = !state.testing,
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (state.testing) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text("  测试中…")
                } else {
                    Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text("  测试连接")
                }
            }

            state.testResult?.let { result -> TestResultCard(result) }
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("删除 MCP 服务") },
            text = { Text("确定删除「${state.name}」？") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    presenter.delete()
                }) { Text("删除", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("取消") }
            },
        )
    }

    if (showJsonImportDialog) {
        JsonImportDialog(
            onDismiss = { showJsonImportDialog = false },
            onImport = { jsonText ->
                val result = McpConfigParser.parse(jsonText)
                if (result.servers.isNotEmpty()) {
                    val server = result.servers.first()
                    presenter.patch {
                        copy(
                            name = server.name,
                            url = server.url,
                            bearerToken = server.bearerToken,
                            headers = server.headers.map { (k, v) -> HeaderPair(k, v) },
                        )
                    }
                    showJsonImportDialog = false
                    null
                } else {
                    result.errors.firstOrNull() ?: "未找到有效的服务器配置"
                }
            },
        )
    }
}

@Composable
private fun TestResultCard(result: com.mobilemcphost.shared.mcp.ConnectionTestResult) {
    val accent = if (result.ok) Color(0xFF8BD8B0) else MaterialTheme.colorScheme.error
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                if (result.ok) "✓ 连接成功（${result.elapsedMs} ms）" else "✗ 连接失败（${result.elapsedMs} ms）",
                color = accent,
                style = MaterialTheme.typography.titleSmall,
            )
            if (result.ok) {
                Text("服务：${result.serverName ?: "?"} ${result.serverVersion ?: ""}", style = MaterialTheme.typography.bodySmall)
                Text("协议：${result.protocolVersion ?: "?"}", style = MaterialTheme.typography.bodySmall)
                Text("工具数量：${result.toolCount}", style = MaterialTheme.typography.bodySmall)
                if (result.tools.isNotEmpty()) {
                    Text(
                        result.tools.joinToString("、") { it.name },
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            } else {
                Text(
                    result.error ?: "未知错误",
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
}

@Composable
private fun JsonImportDialog(
    onDismiss: () -> Unit,
    onImport: (String) -> String?,
) {
    var jsonText by remember { mutableStateOf("") }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("从 JSON 导入") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "粘贴 MCP 服务器配置 JSON，支持以下格式：",
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    """{
  "mcpServers": {
    "server-name": {
      "url": "https://...",
      "headers": { "Authorization": "Bearer xxx" }
    }
  }
}""",
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = jsonText,
                    onValueChange = {
                        jsonText = it
                        errorMessage = null
                    },
                    label = { Text("JSON 配置") },
                    placeholder = { Text("粘贴 JSON 到这里...") },
                    minLines = 8,
                    maxLines = 12,
                    modifier = Modifier.fillMaxWidth(),
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace),
                )
                errorMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val error = onImport(jsonText)
                if (error != null) {
                    errorMessage = error
                } else {
                    onDismiss()
                }
            }) {
                Text("导入")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
