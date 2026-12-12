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
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(presenter: SettingsPresenter) {
    val state by presenter.state.collectAsState()
    val settings = state.settings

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
        OutlinedTextField(
            value = settings.model,
            onValueChange = { v -> presenter.update { it.copy(model = v) } },
            label = { Text("模型名 *") },
            supportingText = { Text("例如 qwen-plus、deepseek-chat") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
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

        Text(
            "关于 — Mobile MCP Host v0.1.0\n" +
                "手机上的 MCP Host：连接多个远端 Streamable HTTP MCP 服务，" +
                "由 LLM Agent 自主编排工具完成任务。无内置模型、无订阅，全程 BYOK。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 24.dp),
        )
    }
}
