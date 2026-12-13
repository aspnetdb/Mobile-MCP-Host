# Mobile MCP Host - 开发、部署与更新规范

## 1. 开发流程

### 1.1 代码仓库
- **主仓库**: https://github.com/aspnetdb/Mobile-MCP-Host
- **分支策略**: 单分支（main），直接推送
- **版本管理**: 语义化版本（SemVer），格式 `MAJOR.MINOR.PATCH`

### 1.2 构建命令
```bash
# 构建 Debug APK
./gradlew :androidApp:assembleDebug

# 构建 Release APK（需要签名配置）
./gradlew :androidApp:assembleRelease

# APK 输出位置
# Debug: androidApp/build/outputs/apk/debug/androidApp-debug.apk
# Release: androidApp/build/outputs/apk/release/androidApp-release.apk
```

### 1.3 版本号管理
- `androidApp/build.gradle.kts` 中维护：
  - `versionCode`: 整数，每次发布递增（用于版本比较）
  - `versionName`: 字符串，显示给用户（如 "0.1.0"）

## 2. 部署流程

### 2.1 OSS 存储结构
```
oss://dev-harness/codes/mobile-mcp-host/
├── latest.json                    # 版本元数据（公开读取）
├── v0.1.0/
│   └── Mobile-MCP-Host-v0.1.0-debug.apk
├── v0.2.0/
│   └── Mobile-MCP-Host-v0.2.0-release.apk
└── ...
```

### 2.2 发布步骤

#### 步骤 1: 构建 APK
```bash
cd /root/projects/mobile-mcp-host
./gradlew :androidApp:assembleDebug
```

#### 步骤 2: 上传 APK 到 OSS
```bash
# 上传 APK（需要自定义域名才能公开下载）
aliyun oss cp androidApp/build/outputs/apk/debug/androidApp-debug.apk \
  oss://dev-harness/codes/mobile-mcp-host/v0.1.0/Mobile-MCP-Host-v0.1.0-debug.apk \
  --endpoint oss-cn-hangzhou.aliyuncs.com
```

**⚠️ 重要**: 阿里云 OSS 禁止通过标准端点（`oss-cn-hangzhou.aliyuncs.com`）直接下载 APK 文件。需要配置自定义域名（CNAME）才能公开分发。

#### 步骤 3: 更新 latest.json
```json
{
  "product": "mobile-mcp-host",
  "latest": "0.1.0",
  "version_name": "0.1.0",
  "version_code": 2,
  "stable": null,
  "pinned": [],
  "updated_at": "2026-12-12T20:06:00Z",
  "download_url": "https://YOUR-CUSTOM-DOMAIN/codes/mobile-mcp-host/v0.1.0/Mobile-MCP-Host-v0.1.0-debug.apk",
  "changelog": "版本更新说明"
}
```

```bash
# 上传 latest.json
aliyun oss cp latest.json \
  oss://dev-harness/codes/mobile-mcp-host/latest.json \
  --endpoint oss-cn-hangzhou.aliyuncs.com -f
```

#### 步骤 4: 推送代码到 GitHub
```bash
git add -A
git commit -m "release: v0.1.0"
git push origin main
```

### 2.3 自定义域名配置（必需）

由于阿里云 OSS 安全策略，APK 文件必须通过自定义域名下载：

1. **准备域名**: 如 `download.example.com`
2. **配置 DNS**: 添加 CNAME 记录
   ```
   download.example.com.  CNAME  dev-harness.oss-cn-hangzhou.aliyuncs.com.
   ```
3. **OSS 控制台**: 
   - 进入 `dev-harness` bucket
   - "数据管理" → "域名管理" → "绑定自定义域名"
   - 输入 `download.example.com`
   - 开启"自动添加 CDN 域名"（可选）
4. **更新 Bucket Policy**: 确保自定义域名也允许公开读取

### 2.4 验证发布

```bash
# 验证 latest.json 可访问
curl -s https://dev-harness.oss-cn-hangzhou.aliyuncs.com/codes/mobile-mcp-host/latest.json | jq .

# 验证 APK 可下载（使用自定义域名）
curl -I https://YOUR-CUSTOM-DOMAIN/codes/mobile-mcp-host/v0.1.0/Mobile-MCP-Host-v0.1.0-debug.apk
```

## 3. 自动更新机制

### 3.1 更新检查流程

```
App 启动
  ↓
UpdateClient.checkForUpdate(currentVersion)
  ↓
GET https://dev-harness.oss-cn-hangzhou.aliyuncs.com/codes/mobile-mcp-host/latest.json
  ↓
比较 version_code（整数比较）
  ↓
如果有更新 → 显示更新对话框
  ↓
用户点击"下载" → 打开浏览器访问 download_url
```

### 3.2 关键代码位置

- **UpdateClient**: `shared/src/commonMain/kotlin/com/mobilemcphost/shared/update/UpdateClient.kt`
- **UI 集成**: 
  - 启动检查: `androidApp/src/main/kotlin/com/mobilemcphost/android/App.kt` (LaunchedEffect)
  - 手动检查: `androidApp/src/main/kotlin/com/mobilemcphost/android/ui/SettingsScreen.kt`

### 3.3 版本比较逻辑

```kotlin
// UpdateClient.kt 第 54 行
val hasUpdate = currentBuildId != latestBuildId && isVersionNewer(currentBuildId, latestBuildId)

// 比较方式：字符串比较（适用于 "YYYYMMDD-HHMMSS-xxxxxxxx" 格式）
private fun isVersionNewer(current: String, latest: String): Boolean {
    return latest > current
}
```

**问题**: 当前实现使用字符串比较，不支持语义化版本（如 "0.2.0" > "0.1.0"）。

## 4. 已知问题与解决方案

### 4.1 APK 下载被阻止

**问题**: 阿里云 OSS 禁止通过标准端点下载 APK 文件

**错误信息**:
```
Code: ApkDownloadForbidden
Message: The APK file is not allowed to be distributed in a public network using the OSS endpoint, please use CNAME instead.
```

**解决方案**: 配置自定义域名（见 2.3 节）

**替代方案**:
- 使用 GitHub Releases 分发 APK
- 使用其他 CDN 服务
- 通过应用商店分发

### 4.2 UpdateClient 硬编码问题

**问题**: `UpdateClient.kt` 第 60 行硬编码了 APK 文件名和版本号

```kotlin
downloadUrl = if (hasUpdate) "$ossBaseUrl/builds/$latestBuildId/Mobile-MCP-Host-v0.1.0-release.apk" else null
```

**影响**: 每次发布新版本都需要修改代码

**解决方案**: 使用 latest.json 中的 `download_url` 字段

```kotlin
@Serializable
data class VersionInfo(
    val product: String,
    val latest: String,
    val stable: String?,
    val pinned: List<String> = emptyList(),
    val updated_at: String,
    val download_url: String? = null,  // 添加此字段
    val changelog: String? = null
)

// 在 checkForUpdate 中
downloadUrl = versionInfo.download_url
```

### 4.3 版本号比较不支持 SemVer

**问题**: 当前使用字符串比较，无法正确处理 "0.10.0" > "0.9.0"

**解决方案**: 实现语义化版本比较

```kotlin
private fun isVersionNewer(current: String, latest: String): Boolean {
    // 解析 "MAJOR.MINOR.PATCH" 格式
    val currentParts = current.split(".").map { it.toIntOrNull() ?: 0 }
    val latestParts = latest.split(".").map { it.toIntOrNull() ?: 0 }
    
    // 逐位比较
    for (i in 0 until maxOf(currentParts.size, latestParts.size)) {
        val c = currentParts.getOrElse(i) { 0 }
        val l = latestParts.getOrElse(i) { 0 }
        if (l > c) return true
        if (l < c) return false
    }
    return false
}
```

## 5. 发布检查清单

- [ ] 更新 `androidApp/build.gradle.kts` 中的 `versionCode` 和 `versionName`
- [ ] 构建 APK 并测试
- [ ] 上传 APK 到 OSS（使用自定义域名）
- [ ] 更新 `latest.json`（包含正确的 `download_url`）
- [ ] 验证 `latest.json` 可公开访问
- [ ] 验证 APK 可通过自定义域名下载
- [ ] 推送代码到 GitHub
- [ ] 在真机上测试自动更新流程

## 6. 故障排查

### 6.1 自动更新不触发

**检查项**:
1. `latest.json` 是否可访问？
   ```bash
   curl -s https://dev-harness.oss-cn-hangzhou.aliyuncs.com/codes/mobile-mcp-host/latest.json
   ```
2. `version_code` 是否大于当前版本？
3. 网络连接是否正常？

### 6.2 APK 下载失败

**检查项**:
1. 是否配置了自定义域名？
2. Bucket Policy 是否允许公开读取？
3. DNS CNAME 记录是否正确？

### 6.3 版本比较错误

**检查项**:
1. `currentVersion` 格式是否正确？
2. `latest.json` 中的 `latest` 字段格式是否一致？
3. 字符串比较逻辑是否正确？

## 7. 未来改进

- [ ] 支持增量更新（只下载差异部分）
- [ ] 支持静默更新（WiFi 环境下自动下载）
- [ ] 支持更新进度显示
- [ ] 支持更新失败重试
- [ ] 支持多通道分发（GitHub Releases + OSS + CDN）
- [ ] 实现语义化版本比较
- [ ] 添加更新日志展示
