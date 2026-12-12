# Mobile MCP Host

> Autonomous agent for managing multiple remote MCP servers

Mobile MCP Host turns your phone into a graphical **MCP host**: manage remote
**Streamable HTTP** MCP servers, bind them per chat session, and let an LLM
agent autonomously orchestrate their tools — with a human in the loop for
sensitive calls.

Android-first (Jetpack Compose, Material 3, dark-first UI). The entire
protocol and business layer is shared Kotlin Multiplatform code; an iOS app
reusing it is planned.

No bundled model. No subscription. No account. **Bring your own
OpenAI-compatible API key.**

## Product positioning

- **One phone, many servers.** If you run MCP servers on cloud hosts or home
  machines — your own tools, dev harnesses, automation bridges — this app is
  a single graphical control point for all of them, with no cap on how many
  you connect.
- **The agent drives, you approve.** Inside a session the LLM decides which
  tools to call across all bound servers. Calls to tools you flagged as
  sensitive pop an approval dialog first, and servers can request extra input
  from you via MCP elicitation forms.
- **General-purpose and independent.** Not a companion app or remote control
  for any particular agent product — a standalone MCP host that works with
  any OpenAI-compatible LLM endpoint.
- **Free and open source (MIT).** Every feature ships without tiers or
  in-app purchases; you only pay your own LLM provider.

## Features

- **Unlimited MCP servers** — connect any number of remote Streamable HTTP
  servers and enable several at once in the same conversation.
- **Graphical management panel** — form-based create / edit / delete (no
  hand-written JSON): name, URL, custom headers, bearer token, per-server
  enable switch.
- **One-click connectivity test** — runs `initialize` + `tools/list` and
  reports server name, protocol version, tool count and latency.
- **Tool browser** — per-server tool list with descriptions and input-schema
  preview, plus a **per-tool “needs approval” switch**.
- **Session-level MCP groups** — every chat session binds its own subset of
  servers; only tools of bound *and* enabled servers are injected into that
  session’s LLM context.
- **Agent loop** — multi-round autonomous tool calling with streaming output
  and per-call cards showing arguments, results and status.
- **Approval & elicitation dialogs** — approve or deny sensitive tool calls;
  answer server elicitation requests with a dynamic form
  (submit / decline / cancel).
- **BYOK LLM settings** — any OpenAI-compatible Chat Completions endpoint
  (OpenRouter, Qwen compatible-mode, self-hosted proxies, …), with system
  prompt, temperature, max tool-call rounds and a connection test.
- **On-device persistence** — sessions, messages and settings live in local
  SQLite (SQLDelight). No telemetry, no cloud sync.

## How it differs from Joey

Joey MCP Client is currently the only other Android app positioned as a
dedicated MCP host. Comparison based on its public Play Store listing and
README as of December 2026:

| | Mobile MCP Host | Joey (public materials) |
|---|---|---|
| Concurrent MCP servers | Unlimited, free | Lite: 1 server / 1 session; unlimited requires Premium ($4.99) |
| Session-level MCP groups | ✅ per-session binding | ❌ global toggles only |
| One-click connectivity test | ✅ | not documented |
| Per-tool approval switch | ✅ | not documented (elicitation forms only) |
| MCP elicitation | ✅ | ✅ |
| BYOK OpenAI-compatible endpoint | ✅ core by design | store listing says yes; README roadmap unchecked |
| Sampling (`sampling/createMessage`) | not yet (roadmap) | ✅ |
| MCP OAuth 2.1 | not yet (roadmap); custom headers + bearer token supported | claimed in README |
| Source license | MIT (open source) | FSL-1.1-MIT (source-available, no competing use) |

> **Clean-room note.** This project is a black-box, independent
> implementation built solely against the public MCP specification and
> publicly available feature descriptions. No FSL-licensed (Joey) or
> AGPL-licensed (RikkaHub) source code was accessed or copied.
> See [INDEPENDENCE.md](INDEPENDENCE.md).

## Architecture

```
shared/       Kotlin Multiplatform module (commonMain)
├── mcp/      Streamable HTTP MCP client: JSON-RPC 2.0, SSE streaming
│             responses, Mcp-Session-Id handling, elicitation callbacks,
│             paginated tools/list
├── llm/      OpenAI-compatible Chat Completions streaming client
│             (incremental tool_calls assembly)
├── agent/    Agent loop orchestration: tool aggregation across servers
│             (server__tool namespacing), per-tool approval gate,
│             elicitation bridge, dangling tool_call recovery
└── data/     SQLDelight persistence (servers, sessions, messages,
              bindings, approval flags, LLM config)
androidApp/   Jetpack Compose + Material 3 (dark-first) — shipping now
iosApp/       Planned: native shell reusing the shared framework
```

Stack: Kotlin 2.1 · ktor 3 (OkHttp / Darwin engines) · SQLDelight 2 ·
kotlinx.serialization / coroutines / datetime · Compose Material 3.

iOS targets are enabled automatically when building on a macOS host
(Kotlin/Native cannot cross-compile from Linux; see `shared/build.gradle.kts`).

## Build & run

Requirements: JDK 17+, Android SDK (compileSdk 35). Put
`sdk.dir=<path to your Android SDK>` in `local.properties`.

```bash
./gradlew :androidApp:assembleDebug
# artifact: androidApp/build/outputs/apk/debug/androidApp-debug.apk
adb install androidApp/build/outputs/apk/debug/androidApp-debug.apk
```

Minimum Android 8.0 (minSdk 26). Endpoints behind tunnels (Tailscale,
Cloudflare Tunnel) work out of the box; cleartext HTTP is allowed for LAN
debugging — use HTTPS for production endpoints.

## Usage

1. **Settings** — enter your LLM base URL (e.g.
   `https://dashscope.aliyuncs.com/compatible-mode/v1`), API key and model →
   test connection → save.
2. **MCP** — add a remote server: name + Streamable HTTP URL (+ token /
   headers) → test connection → save. Flip on *Needs approval* for sensitive
   tools in the tool list.
3. **Sessions** — start a chat, bind the servers this session should use
   (`MCP·n` button), then talk to the agent in natural language.

## Non-goals

- ❌ Local models / Ollama
- ❌ stdio MCP servers (remote Streamable HTTP only)
- ❌ Bundled models, subscriptions or any paywall
- ❌ Being the remote control of one specific agent product

## Roadmap

- **Bot Adapter layer** — extend the `ToolProvider` abstraction (currently
  wrapping MCP servers) to also wrap cloud bots (Grok, OpenAI, Claude, …) so
  their function tools appear alongside MCP tools in the same agent loop,
  with the same per-tool approval and session-binding UX. Design doc:
  [`docs/bot-adapter-design.md`](docs/bot-adapter-design.md).
- MCP OAuth 2.1 authorization flow
- `sampling/createMessage` support
- iOS app on the shared KMP core

## License

MIT © 2026 Yang Zhou — see [LICENSE](LICENSE).
Independent-implementation record: [INDEPENDENCE.md](INDEPENDENCE.md).
