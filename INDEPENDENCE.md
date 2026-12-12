# 独立实现声明（Independent Implementation Record）

本文件记录 Mobile MCP Host 的开发合规边界与独立实现证据，供法务/验收审查。

## 背景红线

- 对标产品 **Joey MCP Client** 采用 **FSL-1.1-MIT** 许可证，明确禁止 Competing Use（竞争性使用）。
- 参照产品 **RikkaHub** 采用 **AGPL-3.0**，直接复制代码会构成衍生作品并触发传染性条款。

## 开发过程约束（已执行）

1. **未访问、未克隆、未阅读** Joey 的任何源码仓库（`benkaiser/joey-mcp-client` 及相关 Flutter 仓库），开发全程未发起对该仓库的任何网络请求。
2. **未复制** RikkaHub 的任何代码文件；"per-tool 审批开关"这一**产品思路**来自内部竞品调研报告对公开功能的文字描述（CERE-39 任务1 产物 `/root/work/mcp-host-research/`），实现为独立编写。
3. 功能需求的唯一来源：
   - Multica issue CERE-39 描述中的功能清单（用户本人撰写）；
   - 内部调研报告对竞品**公开商店描述 / README 功能列表**的文字总结（黑盒层面）；
   - MCP 官方公开规范（Streamable HTTP transport、elicitation、tools 协议，modelcontextprotocol.io 公开文档）与 OpenAI Chat Completions 公开 API 协议。
4. 全部代码由本项目开发者（吉尔弗约尔，架构师）在本仓库从零编写；git 提交历史即创作过程证据（提交时间线、逐步演进，无一次性倾倒的外部代码）。

## 实现独立性要点

- MCP Streamable HTTP 传输层（`shared/src/commonMain/.../mcp/McpSession.kt`）：按 MCP 公开规范自行实现 POST + JSON/SSE 双响应处理、`Mcp-Session-Id` 会话头、server-initiated request（elicitation）回调与 JSON-RPC 应答。
- LLM 客户端（`llm/OpenAiClient.kt`）：按 OpenAI 公开协议自行实现 SSE 流式解析与 tool_calls 增量组装。
- Agent 循环（`agent/AgentOrchestrator.kt`）：自行设计——多 server 工具以 `server__tool` 前缀聚合（OpenAI function name 字符集不含 `.`，故用 `__` 分隔并维护路由表）、只注入会话绑定服务的工具、审批门与 elicitation 桥接、异常时悬空 tool_call 补齐以保证后续请求合法。
- UI：Jetpack Compose Material 3 自行编写；"暗色、清爽"为通用视觉语言描述，不构成对任何产品界面的复制。

## 结论

本项目与 Joey / RikkaHub 之间仅存在**公开功能层面的对标关系**，代码层面无复制、无衍生，满足 FSL-1.1-MIT 与 AGPL-3.0 的合规要求。
