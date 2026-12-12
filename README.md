# Mobile MCP Host

> Autonomous agent for managing multiple remote MCP servers — 手机上的 MCP Host，让 LLM Agent 自主编排你云端的 MCP 工具。

安卓优先（iOS 复用共享层，后续版本）。无内置模型、无订阅、全程 BYOK（自带 OpenAI 兼容 LLM Key）。

## 是什么

Mobile MCP Host 是一个运行在手机上的 **MCP Host**（MCP Client + LLM Agent 控制器）：

- 你在云主机上部署了若干 **Streamable HTTP MCP Server**（自研工具、OpenCode、测试 Harness……）
- 本 App 把它们图形化管理起来，并在同一个 Agent 会话里**同时启用多个 MCP**
- LLM 自主判断调用哪个服务的哪个工具，高危调用**先经你批准**再执行

## 功能

| 模块 | 能力 |
|---|---|
| MCP 管理面板 | 表单化增删改（无需手写 JSON）：名称 / Streamable HTTP URL / 自定义请求头 / Bearer Token；独立启用开关；**一键连通测试**（initialize + tools/list，显示服务名、协议版本、工具数、耗时）；工具列表预览（描述 + 入参 Schema） |
| Agent 对话 | 自然语言下发任务；内置 Agent 循环（LLM 自主多轮工具调用）；工具调用可视化卡片（入参 / 返回 / 状态，区分 LLM 输出、工具请求、工具返回、人工确认节点）；流式输出 |
| 人工审批 | **per-tool 审批开关**（工具列表里逐个设置，开启后每次调用先弹窗批准）；支持 MCP **elicitation**（服务器请求补充信息时弹出动态表单，可提交 / 拒绝 / 取消） |
| 会话级 MCP 分组 | 每个会话自选绑定一组 MCP 服务，只有绑定且启用的服务的工具会注入该会话的 LLM 上下文（**不限数量**，无任何付费墙） |
| LLM 配置（BYOK） | 自定义 Base URL / API Key / 模型名，兼容 OpenAI Chat Completions 协议（通义千问 compatible-mode、OpenRouter、自建代理等）；系统提示词、温度、最大工具调用轮数可调；一键测试连接 |
| 会话管理 | 新建 / 重命名 / 删除；历史持久化本地（SQLDelight/SQLite） |

### 明确不做（范围约束）

- ❌ 本地模型 / Ollama；❌ stdio 本地 MCP；❌ 内置模型或订阅付费；❌ 任何单一 Agent 产品的专属遥控器 —— 这是通用独立 MCP Host。

## 架构

Kotlin Multiplatform 单仓库，核心协议与业务逻辑全部在共享层，写一次、双端复用：

```
shared/            KMP common module（平台无关）
├── mcp/           MCP Streamable HTTP 客户端（JSON-RPC 2.0、SSE 流式响应、
│                  Mcp-Session-Id 会话管理、elicitation 回调、tools 分页）
├── llm/           OpenAI 兼容 Chat Completions 流式客户端（tool_calls 增量组装）
├── agent/         Agent 循环编排：多 server 工具聚合（server__tool 前缀防冲突）、
│                  per-tool 审批门、elicitation 桥接、失败兜底（悬空 tool_call 补齐）
└── data/          SQLDelight 持久化（服务器 / 会话 / 消息 / 绑定 / 审批配置 / LLM 配置）
androidApp/        Jetpack Compose + Material 3（暗色优先），先交付
iosApp/            （规划中）SwiftUI + shared framework，复用全部共享层
```

技术栈：Kotlin 2.1 · ktor 3（OkHttp/Darwin 引擎）· SQLDelight 2 · kotlinx.serialization / coroutines / datetime · Compose Material 3。

iOS target 在 macOS 主机上自动启用（Kotlin/Native 不支持从 Linux 交叉编译，见 `shared/build.gradle.kts`）。

## 构建运行

环境：JDK 17+，Android SDK（compileSdk 35），`local.properties` 里写 `sdk.dir=<你的 Android SDK 路径>`。

```bash
./gradlew :androidApp:assembleDebug
# 产物：androidApp/build/outputs/apk/debug/androidApp-debug.apk
adb install androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

最低系统要求 Android 8.0（minSdk 26）。端点支持隧道/内网穿透后的地址（Tailscale / Cloudflare Tunnel）；为便于局域网调试，App 允许明文 HTTP（生产端点请使用 HTTPS）。

## 使用

1. 「设置」页填 LLM：Base URL（如 `https://dashscope.aliyuncs.com/compatible-mode/v1`）、API Key、模型名 → 测试连接 → 保存
2. 「MCP」页添加远端服务：名称 + Streamable HTTP URL（+ Token/请求头）→ 测试连接 → 保存；在工具列表里为高危工具打开「人工审批」
3. 「会话」页新建对话 → 右上角 `MCP·n` 绑定本会话要用的服务 → 直接用自然语言下发任务

## 许可与独立性声明

本项目为**独立实现**：仅对标公开功能描述与 MCP 公开规范，未访问、未参考 Joey MCP Client（FSL-1.1-MIT，禁止竞争性使用）及 RikkaHub（AGPL-3.0）的任何源码。详见 [INDEPENDENCE.md](INDEPENDENCE.md)。

本项目代码以 MIT License 发布（见 LICENSE）。
