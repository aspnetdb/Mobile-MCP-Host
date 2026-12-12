# Bot Adapter 层设计文档

> 本文档描述 Bot Adapter 层的架构设计，为未来接入云 Bot（Grok、OpenAI、Claude 等）预留扩展点。
> **当前 MVP 不实现任何 Bot Adapter**，只确保核心循环的 `ToolProvider` 抽象可扩展。

## 1. 设计目标

让云 Bot 以"进程内虚拟 MCP Server"的方式与真 MCP 工具**同质暴露**给 Agent 循环：
- 用户界面统一（Bot 和 MCP Server 在会话绑定列表里并列展示）
- 调度逻辑统一（Agent 循环不区分工具来自真 MCP 还是 Bot）
- 审批机制统一（Bot 的敏感操作也走 per-tool 审批门）

## 2. 核心抽象：ToolProvider

```kotlin
interface ToolProvider {
    val id: String           // 唯一标识（server id 或 bot id）
    val displayName: String  // 展示名（用于 UI 和工具前缀）
    
    /** 返回该 provider 暴露的所有工具（MCP tools 或 Bot functions） */
    suspend fun listTools(): List<ToolSpec>
    
    /** 执行工具调用，返回结果 */
    suspend fun callTool(toolName: String, arguments: JsonObject): ToolResult
    
    /** 释放资源（关闭连接、取消订阅等） */
    suspend fun close()
}
```

**现有实现**：`McpServerProvider` 包装 `McpSession`，把 MCP 工具转成 `ToolSpec`。

**未来实现**：
- `GrokBotProvider`：调用 `api.x.ai/v1` Responses API，把 Grok Bot 的 function tools 暴露为 `ToolSpec`
- `OpenAiBotProvider`：调用 OpenAI Responses API 或 Assistants API
- `ClaudeBotProvider`：调用 Claude Messages API + Managed Agents（beta）

## 3. 接入面差异矩阵

| Bot | 官方 API | 认证方式 | 工具调用能力 | MCP 兼容性 | 接入难度 |
|---|---|---|---|---|---|
| **Grok** | `api.x.ai/v1` Responses | Bearer key | function tools；Grok Bot 本身支持自定义 MCP server（Streamable HTTP/SSE/stdio、OAuth 2.1+DCR、elicitation） | ✅ 原生 MCP host | 易（OpenAI 兼容） |
| **OpenAI** | Responses API + Workspace Agents API | access token | Responses 原生 `mcp` 工具 + Secure MCP Tunnel（私网 MCP 免公网）+ 审批开关 | ✅ 原生 MCP host | 中（生态最全，但 OpenAI 自己想吃掉编排循环） |
| **Claude** | Messages API + Managed Agents（beta） | x-api-key + Platform OAuth/Linked billing（beta） | MCP connector + MCP Tunnels | ✅ 原生 MCP host | 中（API 稳定但 Managed Agents/OAuth 全 beta） |
| **Gemini** | AI Studio API | key/OAuth | function calling、grounding、computer use | ❌ API 本体无 MCP host 原语 | 中（语义映射） |
| **Qoder/通义灵码** | Cloud Agents API + 开源 Agent SDK + CLI | service account | Qoder 是 MCP client（IDE+CLI）；无"Qoder bot 作为 server"端点 | 🟡 协议上最像"可编程云 Bot" | 中（国内账号/网络/配额文档、海外触达） |

**消费账号接入（禁区）**：ChatGPT/Grok/Gemini 消费 App 账号态的第三方调用无合法 API；逆向生态量级惊人（chatgpt2api 7.1k★、grok2api 7.9k★），但 ToS/封号/Cloudflare/Play 下架四杀 —— **产品绝不内置**。合规替代 = 用户自行把逆向网关填成"OpenAI 兼容 provider"（App 不预置不宣传）。

**两条可申请的官方"订阅代用"通道**：
1. **OpenAI SIWC 开源伙伴**（用户 Plus/Pro 额度在开源 App 内合法使用，当前 limited trial 制）
2. **Anthropic OAuth Apps + Linked billing**（beta）

## 4. Agent 循环改造点

当前 `AgentOrchestrator` 直接依赖 `McpHostManager`。改造为依赖 `ToolProvider` 列表：

```kotlin
class AgentOrchestrator(
    private val repos: Repositories,
    private val providers: List<ToolProvider>,  // 替代 mcpManager
    private val llmClient: OpenAiCompatClient,
)
```

**工具聚合逻辑**：
```kotlin
for (provider in providers.filter { it.isEnabled() }) {
    for (tool in provider.listTools()) {
        val llmName = uniqueToolName(routes, provider.displayName, tool.name)
        routes[llmName] = ToolRoute(provider.id, provider.displayName, tool.name)
        toolSpecs.add(tool.toToolSpec(llmName))
    }
}
```

**工具执行**：
```kotlin
val provider = providers.first { it.id == route.providerId }
val result = provider.callTool(route.toolName, args)
```

## 5. UI 改造点

### 5.1 会话绑定界面

当前 `BindingSheet` 只展示 MCP Server。改造为展示 `ToolProvider` 列表：
- MCP Server（来自 `McpServerProvider`）
- Bot（来自 `GrokBotProvider` / `OpenAiBotProvider` / ...）

每个 provider 显示：
- 名称
- 类型图标（MCP / Bot）
- 启用开关
- 工具数量

### 5.2 设置页

新增 "Bot 配置" 区域：
- Grok API Key
- OpenAI API Key（如果不用 BYOK LLM 的同一个 key）
- Claude API Key
- 各 Bot 的启用开关

**注意**：如果用户已经在 BYOK LLM 配置里填了 OpenAI 兼容端点，Bot 配置可以复用同一个 key（避免重复填写）。

## 6. 审批与合规边界

### 6.1 审批机制

Bot 的敏感操作也走 per-tool 审批门：
- `repos.needsApproval(providerId, toolName)` 查询审批配置
- `bridge.requestToolApproval(...)` 弹窗等待用户批准

### 6.2 消费账号态禁区

**严禁内置**：
- 任何消费级 App（ChatGPT/Grok/Gemini）的账号态逆向网关
- 任何预置的"用你的订阅额度"入口

**合规替代**：
- 只提供"OpenAI 兼容 provider 自定义端点"入口
- 用户自行填逆向网关 URL，我们不知情不宣传

### 6.3 官方"订阅代用"通道跟踪

- OpenAI SIWC 开源伙伴申请状态
- Anthropic OAuth Apps + Linked billing beta 申请状态

列为调研跟踪项，不阻塞 MVP。

## 7. 最小代码改动点评估

未来接入一个 Bot 时，需要的最小改动：

1. **新增 `XxxBotProvider` 实现**（~200 行）
   - 调用 Bot 的 API
   - 把 Bot 的 function tools 转成 `ToolSpec`
   - 把 `ToolSpec` 调用结果转成 `ToolResult`

2. **UI 新增配置入口**（~100 行）
   - 设置页新增 Bot API Key 输入框
   - 会话绑定列表展示 Bot

3. **无需改动**：
   - Agent 循环（已抽象为 `ToolProvider`）
   - 审批机制（已抽象为 `needsApproval` + `requestToolApproval`）
   - 持久化层（只需新增 `botConfig` 表，不影响现有表）

## 8. 验收标准（未来实现时）

- [ ] 同一会话可同时启用多个 MCP Server + 多个 Bot
- [ ] Agent 循环不区分工具来自 MCP 还是 Bot（统一调度）
- [ ] Bot 的敏感操作走 per-tool 审批
- [ ] 消费账号接入绝不内置（代码审查 + Play 上架审核）
- [ ] 文档更新（README 补 "Bot Adapter / Multi-provider orchestration" 章节）

## 9. 参考产物

- 调研报告：`/root/work/mcp-host-research/direction-b-bot-adapter.md`
- 对比矩阵：`/root/work/mcp-host-research/direction-b-adapter-matrix.csv`
- 来源快照：`/root/work/mcp-host-research/sources/`
