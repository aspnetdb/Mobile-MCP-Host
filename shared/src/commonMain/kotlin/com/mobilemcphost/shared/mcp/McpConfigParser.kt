package com.mobilemcphost.shared.mcp

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Parses MCP server configs from a JSON string.
 *
 * Supports the standard `mcpServers` format used by Claude Desktop, Cline, etc.:
 * ```json
 * {
 *   "mcpServers": {
 *     "my-server": {
 *       "url": "https://example.com/mcp",
 *       "headers": { "Authorization": "Bearer xxx" }
 *     }
 *   }
 * }
 * ```
 *
 * Also supports a flat single-server format:
 * ```json
 * { "url": "https://example.com/mcp", "headers": { ... } }
 * ```
 */
object McpConfigParser {

    private val json = Json { ignoreUnknownKeys = true }

    data class ParsedServer(
        val name: String,
        val url: String,
        val headers: Map<String, String>,
        val bearerToken: String,
    )

    data class ParseResult(
        val servers: List<ParsedServer>,
        val errors: List<String>,
    )

    /**
     * Parse a JSON config string into a list of server configs.
     */
    fun parse(jsonText: String): ParseResult {
        val errors = mutableListOf<String>()
        val servers = mutableListOf<ParsedServer>()

        val trimmed = jsonText.trim()
        if (trimmed.isEmpty()) {
            return ParseResult(emptyList(), listOf("配置内容为空"))
        }

        val root = try {
            json.parseToJsonElement(trimmed).jsonObject
        } catch (e: Exception) {
            return ParseResult(emptyList(), listOf("JSON 解析失败：${e.message}"))
        }

        // Check for mcpServers wrapper
        val mcpServers = root["mcpServers"]
        if (mcpServers != null) {
            // Standard multi-server format
            try {
                val serversObj = mcpServers.jsonObject
                for ((name, value) in serversObj) {
                    try {
                        val serverObj = value.jsonObject
                        val parsed = parseSingleServer(name, serverObj)
                        if (parsed != null) servers.add(parsed)
                        else errors.add("服务器「$name」缺少 url 字段")
                    } catch (e: Exception) {
                        errors.add("服务器「$name」解析失败：${e.message}")
                    }
                }
            } catch (e: Exception) {
                errors.add("mcpServers 字段格式错误：${e.message}")
            }
        } else if (root.containsKey("url")) {
            // Flat single-server format
            try {
                val parsed = parseSingleServer("imported", root)
                if (parsed != null) servers.add(parsed)
                else errors.add("缺少 url 字段")
            } catch (e: Exception) {
                errors.add("解析失败：${e.message}")
            }
        } else {
            errors.add("未找到 mcpServers 或 url 字段")
        }

        return ParseResult(servers, errors)
    }

    private fun parseSingleServer(name: String, obj: JsonObject): ParsedServer? {
        val url = (obj["url"] as? JsonPrimitive)?.contentOrNull
            ?: (obj["endpoint"] as? JsonPrimitive)?.contentOrNull
            ?: return null

        // Extract headers
        val headers = mutableMapOf<String, String>()
        var bearerToken = ""

        val headersObj = obj["headers"] as? JsonObject
        if (headersObj != null) {
            for ((key, value) in headersObj) {
                val strValue = (value as? JsonPrimitive)?.contentOrNull ?: continue
                val sanitized = strValue.replace(Regex("[\\x00-\\x1F\\x7F]"), "").trim()
                if (key.equals("Authorization", ignoreCase = true) && sanitized.startsWith("Bearer ", ignoreCase = true)) {
                    bearerToken = sanitized.removePrefix("Bearer ").removePrefix("bearer ")
                } else {
                    headers[key] = sanitized
                }
            }
        }

        // Also check for a top-level "token" or "bearerToken" field
        if (bearerToken.isEmpty()) {
            val token = (obj["token"] as? JsonPrimitive)?.contentOrNull
                ?: (obj["bearerToken"] as? JsonPrimitive)?.contentOrNull
            if (token != null) bearerToken = token.replace(Regex("[\\x00-\\x1F\\x7F]"), "").trim()
        }

        return ParsedServer(
            name = name,
            url = url,
            headers = headers,
            bearerToken = bearerToken,
        )
    }
}
