package com.mobilemcphost.shared.update

import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * Version metadata from OSS latest.json
 */
@Serializable
data class VersionInfo(
    val product: String,
    val latest: String,
    val stable: String?,
    val pinned: List<String> = emptyList(),
    val updated_at: String,
    val download_url: String? = null,
    val download_url_zip: String? = null,
    val changelog: String? = null,
    val version_code: Long? = null
)

/**
 * Update check result
 */
data class UpdateCheckResult(
    val hasUpdate: Boolean,
    val currentVersion: String,
    val latestVersion: String,
    val downloadUrl: String?,
    val downloadUrlZip: String?,
    val changelog: String?,
    val forced: Boolean = false
)

/**
 * Auto-update client that checks OSS for new versions.
 * No AK/SK required - uses public OSS endpoint.
 */
class UpdateClient(
    private val httpClient: HttpClient,
    private val ossBaseUrl: String = "https://dev-harness.oss-cn-hangzhou.aliyuncs.com/codes/mobile-mcp-host"
) {
    private val json = Json { ignoreUnknownKeys = true }

    /**
     * Check for updates by fetching latest.json from OSS
     */
    suspend fun checkForUpdate(currentVersion: String, currentVersionCode: Long = 0): UpdateCheckResult {
        return try {
            val latestJson = httpClient.get("$ossBaseUrl/latest.json").bodyAsText()
            val versionInfo = json.decodeFromString(VersionInfo.serializer(), latestJson)
            
            // 优先使用 version_code 比较（整数比较更可靠）
            val hasUpdate = if (versionInfo.version_code != null && currentVersionCode > 0) {
                versionInfo.version_code > currentVersionCode
            } else {
                // 回退到字符串比较
                val currentBuildId = extractBuildId(currentVersion)
                val latestBuildId = versionInfo.latest
                currentBuildId != latestBuildId && isVersionNewer(currentBuildId, latestBuildId)
            }
            
            // 构建下载 URL
            val downloadUrl = if (hasUpdate) {
                versionInfo.download_url ?: "$ossBaseUrl/v${versionInfo.latest}/Mobile-MCP-Host-v${versionInfo.latest}-debug.apk"
            } else null
            
            val downloadUrlZip = if (hasUpdate) {
                versionInfo.download_url_zip ?: "$ossBaseUrl/v${versionInfo.latest}/Mobile-MCP-Host-v${versionInfo.latest}-debug.zip"
            } else null
            
            UpdateCheckResult(
                hasUpdate = hasUpdate,
                currentVersion = currentVersion,
                latestVersion = versionInfo.latest,
                downloadUrl = downloadUrl,
                downloadUrlZip = downloadUrlZip,
                changelog = versionInfo.changelog
            )
        } catch (e: Exception) {
            UpdateCheckResult(
                hasUpdate = false,
                currentVersion = currentVersion,
                latestVersion = currentVersion,
                downloadUrl = null,
                downloadUrlZip = null,
                changelog = null
            )
        }
    }

    private fun extractBuildId(version: String): String {
        // Version format: "0.1.0" or "20261212-194500-xxxxxxxx"
        return if (version.contains("-")) version else version
    }

    private fun isVersionNewer(current: String, latest: String): Boolean {
        // Build ID format: YYYYMMDD-HHMMSS-xxxxxxxx
        // Simple string comparison works for chronological ordering
        return latest > current
    }
}
