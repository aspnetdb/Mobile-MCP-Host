package com.mobilemcphost.android.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mobilemcphost.shared.agent.ElicitationRequest
import com.mobilemcphost.shared.agent.ElicitationResponse
import com.mobilemcphost.shared.data.MessageRecord
import com.mobilemcphost.shared.data.ServerConfig
import com.mobilemcphost.shared.llm.ToolCall
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json

private val uiJson = Json { ignoreUnknownKeys = true }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    presenter: ChatPresenter,
    onBack: () -> Unit,
) {
    val title by presenter.title.collectAsState()
    val messages by presenter.messages.collectAsState()
    val allServers by presenter.allServers.collectAsState()
    val boundIds by presenter.boundIds.collectAsState()
    val isRunning by presenter.isRunning.collectAsState()
    val streamingText by presenter.streamingText.collectAsState()
    val activeCalls by presenter.activeCalls.collectAsState()
    val pendingApproval by presenter.pendingApproval.collectAsState()
    val pendingElicitation by presenter.pendingElicitation.collectAsState()

    var input by remember { mutableStateOf("") }
    var showBinding by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val extraItems = (if (streamingText.isNotEmpty()) 1 else 0) + (if (isRunning && streamingText.isEmpty()) 1 else 0)
    val totalItems = messages.size + extraItems
    LaunchedEffect(totalItems, streamingText.length / 64) {
        if (totalItems > 0) listState.animateScrollToItem(totalItems - 1)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        title.ifBlank { "对话" },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        style = MaterialTheme.typography.titleMedium,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    TextButton(onClick = { showBinding = true }) {
                        Text("MCP·${boundIds.count { id -> allServers.any { it.id == id && it.enabled } }}")
                    }
                    IconButton(onClick = { presenter.refreshMcpTools() }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "刷新工具列表")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
    ) { padding ->
        Column(
            Modifier
                .padding(padding)
                .imePadding()
                .fillMaxSize()
        ) {
            LazyColumn(
                state = listState,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(messages, key = { it.id }) { msg ->
                    when (msg.role) {
                        "user" -> UserBubble(msg.content)
                        "assistant" ->
                            if (msg.toolCallsJson != null) {
                                ToolCallCards(msg, messages, activeCalls)
                            } else {
                                AssistantBubble(msg.content, streaming = false)
                            }
                        "tool" -> Unit // rendered inside ToolCallCards, paired with its call
                        "event" -> EventRow(msg.content, msg.isError)
                    }
                }
                if (streamingText.isNotEmpty()) {
                    item { AssistantBubble(streamingText, streaming = true) }
                }
                if (isRunning && streamingText.isEmpty()) {
                    item { ThinkingRow() }
                }
            }

            InputBar(
                value = input,
                isRunning = isRunning,
                onValueChange = { input = it },
                onSend = {
                    presenter.send(input)
                    input = ""
                },
                onStop = { presenter.stop() },
            )
        }
    }

    if (showBinding) {
        ModalBottomSheet(onDismissRequest = { showBinding = false }) {
            BindingSheet(
                servers = allServers,
                boundIds = boundIds,
                onToggle = { id, bound -> presenter.toggleBound(id, bound) },
            )
        }
    }

    pendingApproval?.let { pending ->
        ApprovalDialog(
            pending = pending,
            onResolve = { presenter.resolveApproval(it) },
        )
    }

    pendingElicitation?.let { pending ->
        ElicitationDialog(
            request = pending.request,
            onResponse = { presenter.resolveElicitation(it) },
        )
    }
}

// ------------------------------------------------------------------ bubbles

@Composable
private fun UserBubble(text: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
            shape = RoundedCornerShape(16.dp, 16.dp, 4.dp, 16.dp),
            modifier = Modifier.fillMaxWidth(0.85f).wrapContentWidth(Alignment.End),
        ) {
            Text(text, Modifier.padding(12.dp), style = MaterialTheme.typography.bodyMedium)
        }
    }
}

@Composable
private fun AssistantBubble(text: String, streaming: Boolean) {
    Row(Modifier.fillMaxWidth()) {
        Surface(
            color = MaterialTheme.colorScheme.surfaceVariant,
            contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
            shape = RoundedCornerShape(16.dp, 16.dp, 16.dp, 4.dp),
            modifier = Modifier.fillMaxWidth(0.9f).wrapContentWidth(Alignment.Start),
        ) {
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text + if (streaming) " ▌" else "",
                    Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }
    }
}

@Composable
private fun EventRow(text: String, isError: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            Icons.Filled.Warning,
            contentDescription = null,
            modifier = Modifier.size(14.dp).padding(top = 2.dp),
            tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.outline,
        )
        Text(
            text,
            Modifier.padding(start = 6.dp),
            style = MaterialTheme.typography.bodySmall,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ThinkingRow() {
    Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
        Text(
            " 思考中…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ------------------------------------------------------------- tool calls

@Composable
private fun ToolCallCards(
    assistantMessage: MessageRecord,
    allMessages: List<MessageRecord>,
    activeCalls: Map<String, ActiveCall>,
) {
    val calls = remember(assistantMessage.id, assistantMessage.toolCallsJson) {
        runCatching {
            uiJson.decodeFromString(
                ListSerializer(ToolCall.serializer()),
                assistantMessage.toolCallsJson ?: "[]",
            )
        }.getOrDefault(emptyList())
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        for (call in calls) {
            val result = allMessages.firstOrNull { it.role == "tool" && it.toolCallId == call.id }
            val active = activeCalls[call.id]
            val status = when {
                result != null -> if (result.isError) ToolCallStatus.ERROR else ToolCallStatus.DONE
                active != null -> active.status
                else -> ToolCallStatus.QUEUED
            }
            val displayName = active?.displayName ?: prettifyToolName(call.function.name)
            val argsJson = active?.argsJson ?: call.function.arguments
            ToolCallCard(
                displayName = displayName,
                argsJson = argsJson,
                result = result,
                status = status,
            )
        }
    }
}

private fun prettifyToolName(raw: String): String {
    val idx = raw.indexOf("__")
    return if (idx > 0) raw.substring(0, idx) + "." + raw.substring(idx + 2) else raw
}

@Composable
private fun ToolCallCard(
    displayName: String,
    argsJson: String,
    result: MessageRecord?,
    status: ToolCallStatus,
) {
    var expanded by remember { mutableStateOf(false) }
    val (statusLabel, statusColor) = when (status) {
        ToolCallStatus.QUEUED -> "排队中" to MaterialTheme.colorScheme.outline
        ToolCallStatus.RUNNING -> "执行中" to MaterialTheme.colorScheme.primary
        ToolCallStatus.AWAITING_APPROVAL -> "待审批" to Color(0xFFFFB74D)
        ToolCallStatus.DONE -> "完成" to Color(0xFF8BD8B0)
        ToolCallStatus.ERROR -> "失败/拒绝" to MaterialTheme.colorScheme.error
    }
    Card(
        onClick = { expanded = !expanded },
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (status == ToolCallStatus.RUNNING || status == ToolCallStatus.AWAITING_APPROVAL) {
                    CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                } else {
                    Icon(
                        Icons.Filled.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = statusColor,
                    )
                }
                Text(
                    "  $displayName",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f),
                )
                Text(statusLabel, style = MaterialTheme.typography.labelSmall, color = statusColor)
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
            }
            if (expanded) {
                Text(
                    "入参",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
                Text(
                    argsJson.ifBlank { "{}" },
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                        .verticalScroll(rememberScrollState()),
                )
                if (result != null) {
                    Text(
                        if (result.isError) "返回（错误）" else "返回",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (result.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    Text(
                        result.content,
                        style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                        color = if (result.isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState()),
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------------- input bar

@Composable
private fun InputBar(
    value: String,
    isRunning: Boolean,
    onValueChange: (String) -> Unit,
    onSend: () -> Unit,
    onStop: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 3.dp) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.Bottom,
        ) {
            OutlinedTextField(
                value = value,
                onValueChange = onValueChange,
                modifier = Modifier.weight(1f),
                placeholder = { Text("用自然语言下发任务…") },
                maxLines = 4,
                shape = RoundedCornerShape(20.dp),
            )
            if (isRunning) {
                IconButton(onClick = onStop, modifier = Modifier.padding(start = 4.dp)) {
                    Icon(Icons.Filled.Close, contentDescription = "停止", tint = MaterialTheme.colorScheme.error)
                }
            } else {
                IconButton(
                    onClick = onSend,
                    enabled = value.isNotBlank(),
                    modifier = Modifier.padding(start = 4.dp),
                ) {
                    Icon(Icons.Filled.Send, contentDescription = "发送", tint = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

// --------------------------------------------------- session MCP binding

@Composable
private fun BindingSheet(
    servers: List<ServerConfig>,
    boundIds: Set<String>,
    onToggle: (String, Boolean) -> Unit,
) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 32.dp)) {
        Text("本会话绑定的 MCP 服务", style = MaterialTheme.typography.titleMedium)
        Text(
            "只有绑定且启用的服务，其工具才会注入本会话的 LLM 上下文（会话级 MCP 分组）。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        if (servers.isEmpty()) {
            Text(
                "还没有配置任何 MCP 服务，请先到「MCP」标签页添加。",
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(vertical = 16.dp),
            )
        }
        for (server in servers) {
            Row(
                Modifier.fillMaxWidth().padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(
                    checked = server.id in boundIds,
                    enabled = server.enabled,
                    onCheckedChange = { onToggle(server.id, it) },
                )
                Column(Modifier.weight(1f).padding(start = 8.dp)) {
                    Text(server.name, style = MaterialTheme.typography.bodyLarge)
                    Text(
                        server.url,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (!server.enabled) {
                    Text(
                        "已停用",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.outline,
                    )
                }
            }
        }
    }
}

// ------------------------------------------------------- approval dialog

@Composable
private fun ApprovalDialog(
    pending: PendingApproval,
    onResolve: (Boolean) -> Unit,
) {
    AlertDialog(
        onDismissRequest = { onResolve(false) },
        icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = Color(0xFFFFB74D)) },
        title = { Text("高危调用需人工审批") },
        text = {
            Column {
                Text(pending.displayName, style = MaterialTheme.typography.titleSmall)
                Text(
                    pending.argsJson,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.Monospace, fontSize = 11.sp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .heightIn(max = 240.dp)
                        .verticalScroll(rememberScrollState()),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onResolve(true) }) {
                Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                Text(" 批准执行", color = Color(0xFF8BD8B0))
            }
        },
        dismissButton = {
            TextButton(onClick = { onResolve(false) }) {
                Text("拒绝", color = MaterialTheme.colorScheme.error)
            }
        },
    )
}

// ---------------------------------------------------- elicitation dialog

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ElicitationDialog(
    request: ElicitationRequest,
    onResponse: (ElicitationResponse) -> Unit,
) {
    val values = remember(request) { mutableStateMapOf<String, String>() }
    AlertDialog(
        onDismissRequest = { onResponse(ElicitationResponse("cancel", emptyMap())) },
        title = { Text("MCP 服务器请求补充信息") },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 400.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(request.message, style = MaterialTheme.typography.bodyMedium)
                for (field in request.fields) {
                    if (field.enumValues.isNotEmpty()) {
                        Text(
                            field.name + if (field.required) " *" else "",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (option in field.enumValues) {
                                FilterChip(
                                    selected = values[field.name] == option,
                                    onClick = { values[field.name] = option },
                                    label = { Text(option) },
                                )
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = values[field.name] ?: "",
                            onValueChange = { values[field.name] = it },
                            label = { Text(field.name + if (field.required) " *" else "") },
                            supportingText = field.description?.let { { Text(it) } },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onResponse(ElicitationResponse("accept", values.toMap())) },
                enabled = request.fields.filter { it.required }.all { !values[it.name].isNullOrBlank() },
            ) { Text("提交") }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { onResponse(ElicitationResponse("decline", emptyMap())) }) {
                    Text("拒绝", color = MaterialTheme.colorScheme.error)
                }
                TextButton(onClick = { onResponse(ElicitationResponse("cancel", emptyMap())) }) {
                    Text("取消")
                }
            }
        },
    )
}
