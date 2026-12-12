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
    val updated_at: String
)

/**
 * Update check result
 */
data class UpdateCheckResult(
    val hasUpdate: Boolean,
    val currentVersion: String,
    val latestVersion: String,
    val downloadUrl: String?,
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
    suspend fun checkForUpdate(currentVersion: String): UpdateCheckResult {
        return try {
            val latestJson = httpClient.get("$ossBaseUrl/latest.json").bodyAsText()
            val versionInfo = json.decodeFromString(VersionInfo.serializer(), latestJson)
            
            val currentBuildId = extractBuildId(currentVersion)
            val latestBuildId = versionInfo.latest
            
            val hasUpdate = currentBuildId != latestBuildId && isVersionNewer(currentBuildId, latestBuildId)
            
            UpdateCheckResult(
                hasUpdate = hasUpdate,
                currentVersion = currentVersion,
                latestVersion = latestBuildId,
                downloadUrl = if (hasUpdate) "$ossBaseUrl/builds/$latestBuildId/Mobile-MCP-Host-v0.1.0-release.apk" else null,
                changelog = null // Could fetch CHANGELOG.md if needed
            )
        } catch (e: Exception) {
            UpdateCheckResult(
                hasUpdate = false,
                currentVersion = currentVersion,
                latestVersion = currentVersion,
                downloadUrl = null,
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
