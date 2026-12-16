package com.mobilemcphost.android.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.mobilemcphost.android.update.UpdateDownloader
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(presenter: SettingsPresenter) {
    val state by presenter.state.collectAsState()
    val settings = state.settings
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val downloader = remember { UpdateDownloader(context) }
    
    var showDownloadDialog by remember { mutableStateOf(false) }
    var downloadProgress by remember { mutableStateOf(0) }
    var isDownloading by remember { mutableStateOf(false) }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text("LLM 配置（BYOK）", style = MaterialTheme.typography.titleMedium)
        Text(
            "兼容 OpenAI Chat Completions 协议的任意服务均可：通义千问 compatible-mode、OpenRouter、自建代理等。密钥只保存在本机。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        OutlinedTextField(
            value = settings.baseUrl,
            onValueChange = { v -> presenter.update { it.copy(baseUrl = v) } },
            label = { Text("Base URL *") },
            supportingText = { Text("例如 https://dashscope.aliyuncs.com/compatible-mode/v1") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = settings.apiKey,
            onValueChange = { v -> presenter.update { it.copy(apiKey = v) } },
            label = { Text("API Key *") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )

        // Model picker with auto-load
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.availableModels.isNotEmpty()) {
                // Dropdown menu for models
                var expanded by remember { mutableStateOf(false) }
                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { expanded = !expanded },
                    modifier = Modifier.weight(1f),
                ) {
                    OutlinedTextField(
                        value = settings.model,
                        onValueChange = { v -> presenter.update { it.copy(model = v) } },
                        label = { Text("模型名 *") },
                        readOnly = true,
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded = expanded) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .menuAnchor(),
                    )
                    ExposedDropdownMenu(
                        expanded = expanded,
                        onDismissRequest = { expanded = false },
                    ) {
                        state.availableModels.forEach { model ->
                            DropdownMenuItem(
                                text = { Text(model.id, style = MaterialTheme.typography.bodySmall) },
                                onClick = {
                                    presenter.update { it.copy(model = model.id) }
                                    expanded = false
                                },
                            )
                        }
                    }
                }
            } else {
                OutlinedTextField(
                    value = settings.model,
                    onValueChange = { v -> presenter.update { it.copy(model = v) } },
                    label = { Text("模型名 *") },
                    supportingText = { Text("例如 qwen-plus、deepseek-chat") },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                )
            }
            OutlinedButton(
                onClick = { presenter.loadModels() },
                enabled = !state.loadingModels,
            ) {
                if (state.loadingModels) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                } else {
                    Text("加载模型")
                }
            }
        }
        if (state.modelsError != null) {
            Text(
                "✗ ${state.modelsError}",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        if (state.availableModels.isNotEmpty()) {
            Text(
                "已加载 ${state.availableModels.size} 个模型",
                color = MaterialTheme.colorScheme.secondary,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        OutlinedTextField(
            value = settings.systemPrompt,
            onValueChange = { v -> presenter.update { it.copy(systemPrompt = v) } },
            label = { Text("系统提示词") },
            minLines = 3,
            modifier = Modifier.fillMaxWidth(),
        )

        Column {
            Text(
                "温度：${String.format("%.1f", settings.temperature)}",
                style = MaterialTheme.typography.titleSmall,
            )
            Slider(
                value = settings.temperature.toFloat(),
                onValueChange = { v -> presenter.update { it.copy(temperature = (v * 10).roundToInt() / 10.0) } },
                valueRange = 0f..2f,
            )
        }

        Column {
            Text(
                "单轮最大工具调用次数：${settings.maxTurns}",
                style = MaterialTheme.typography.titleSmall,
            )
            Slider(
                value = settings.maxTurns.toFloat(),
                onValueChange = { v -> presenter.update { it.copy(maxTurns = (v / 5).roundToInt().coerceAtLeast(1) * 5) } },
                valueRange = 5f..50f,
            )
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Button(onClick = { presenter.save() }) { Text("保存") }
            OutlinedButton(onClick = { presenter.test() }, enabled = !state.testing) { Text("测试连接") }
            if (state.testing) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }

        if (state.saved) {
            Text("✓ 已保存", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
        }
        state.testResult?.let {
            Text("✓ $it", color = MaterialTheme.colorScheme.secondary, style = MaterialTheme.typography.bodySmall)
        }
        state.testError?.let {
            Text("✗ $it", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        // Update check section
        Text("软件更新", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
        
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            OutlinedButton(
                onClick = { presenter.checkForUpdate() },
                enabled = !state.checkingUpdate
            ) { Text("检查更新") }
            if (state.checkingUpdate) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            }
        }

        state.updateResult?.let { result ->
            Card(
                colors = CardDefaults.cardColors(
                    containerColor = if (result.hasUpdate) 
                        MaterialTheme.colorScheme.secondaryContainer 
                    else 
                        MaterialTheme.colorScheme.surfaceVariant
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (result.hasUpdate) {
                        Text(
                            "✓ 发现新版本",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            "当前版本: ${result.currentVersion}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        Text(
                            "最新版本: ${result.latestVersion}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                        
                        if (showDownloadDialog) {
                            // Download progress
                            Column(modifier = Modifier.padding(top = 8.dp)) {
                                Text("正在下载...", style = MaterialTheme.typography.bodySmall)
                                Spacer(modifier = Modifier.height(4.dp))
                                LinearProgressIndicator(
                                    progress = { downloadProgress / 100f },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text("$downloadProgress%", style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            Button(
                                onClick = {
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
                                    }
                                },
                                enabled = !isDownloading,
                                modifier = Modifier.padding(top = 8.dp)
                            ) {
                                Text("下载更新")
                            }
                        }
                    } else {
                        Text(
                            "✓ 已是最新版本",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            "当前版本: ${result.currentVersion}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    result.changelog?.let { changelog ->
                        Text(
                            changelog,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                    }
                }
            }
        }

        Text(
            "关于 — Mobile MCP Host v${state.currentVersion}\n" +
                "手机上的 MCP Host：连接多个远端 Streamable HTTP MCP 服务，" +
                "由 LLM Agent 自主编排工具完成任务。无内置模型、无订阅，全程 BYOK。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 24.dp),
        )
    }
}
