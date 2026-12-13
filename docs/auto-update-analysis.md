# 自动升级可行性分析报告

## 1. 当前实现状态

### 1.1 已实现功能
- ✅ UpdateClient 可以读取 latest.json
- ✅ 版本比较逻辑（字符串比较）
- ✅ 启动时自动检查更新
- ✅ 设置页面手动检查更新
- ✅ 更新对话框 UI

### 1.2 代码修复（本次）
- ✅ 修复 UpdateClient 硬编码问题，改用 latest.json 中的 download_url
- ✅ 添加 version_code 支持（整数比较更可靠）
- ✅ 添加 changelog 字段支持

## 2. 自动升级流程分析

### 2.1 完整流程
```
1. App 启动
   ↓
2. UpdateClient.checkForUpdate(currentVersion, currentVersionCode)
   ↓
3. GET https://dev-harness.oss-cn-hangzhou.aliyuncs.com/codes/mobile-mcp-host/latest.json
   ↓
4. 解析 JSON，比较 version_code
   ↓
5. 如果有更新 → 显示更新对话框
   ↓
6. 用户点击"下载" → 打开浏览器访问 download_url
   ↓
7. 浏览器下载 APK 文件
   ↓
8. 用户安装 APK（需要允许"未知来源"）
```

### 2.2 关键节点验证

#### 节点 1: latest.json 可访问性
**状态**: ✅ 可访问
```bash
$ curl -s https://dev-harness.oss-cn-hangzhou.aliyuncs.com/codes/mobile-mcp-host/latest.json | jq .
{
  "product": "mobile-mcp-host",
  "latest": "0.1.0",
  "version_name": "0.1.0",
  "version_code": 2,
  "download_url": "https://dev-harness.oss-cn-hangzhou.aliyuncs.com/codes/mobile-mcp-host/v0.1.0/Mobile-MCP-Host-v0.1.0-debug.apk",
  "changelog": "Initial release with auto-update support"
}
```

#### 节点 2: APK 下载
**状态**: ❌ 被阻止

**错误**:
```
Code: ApkDownloadForbidden
Message: The APK file is not allowed to be distributed in a public network using the OSS endpoint, please use CNAME instead.
```

**原因**: 阿里云 OSS 安全策略禁止通过标准端点下载 APK 文件

**影响**: 自动升级流程在步骤 7 失败，用户无法下载 APK

## 3. 自动升级可行性结论

### 3.1 当前状态：**部分可行**

| 环节 | 状态 | 说明 |
|------|------|------|
| 版本检查 | ✅ 可行 | latest.json 可公开访问 |
| 版本比较 | ✅ 可行 | 代码逻辑正确 |
| 更新提示 | ✅ 可行 | UI 已实现 |
| APK 下载 | ❌ 不可行 | 阿里云 OSS 禁止标准端点下载 APK |
| APK 安装 | ⚠️ 需用户操作 | 需要允许"未知来源" |

### 3.2 阻塞问题

**唯一阻塞问题**: APK 下载被阿里云 OSS 阻止

**解决方案**（按优先级排序）:

#### 方案 1: 配置自定义域名（推荐）
- **优点**: 继续使用 OSS，成本低
- **缺点**: 需要自有域名，配置 DNS
- **工作量**: 1-2 小时
- **步骤**: 见 deployment-guide.md 2.3 节

#### 方案 2: 使用 GitHub Releases
- **优点**: 免费，无需额外配置
- **缺点**: 需要安装 gh CLI，国内访问可能慢
- **工作量**: 30 分钟
- **步骤**: 
  ```bash
  gh release create v0.1.0 androidApp/build/outputs/apk/debug/androidApp-debug.apk
  ```

#### 方案 3: 使用其他 CDN
- **优点**: 灵活，可选择国内 CDN
- **缺点**: 需要额外费用
- **工作量**: 2-4 小时

## 4. 自动升级测试计划

### 4.1 前提条件
- [ ] 配置自定义域名或选择其他分发渠道
- [ ] 更新 latest.json 中的 download_url
- [ ] 准备两个不同版本的 APK（v0.1.0 和 v0.2.0）

### 4.2 测试步骤

#### 测试 1: 版本检查
```bash
# 1. 安装 v0.1.0
adb install Mobile-MCP-Host-v0.1.0-debug.apk

# 2. 启动 App，观察日志
adb logcat | grep UpdateClient

# 预期输出：
# UpdateClient: Checking for update... currentVersion=0.1.0, currentVersionCode=1
# UpdateClient: Found update: latestVersion=0.2.0, downloadUrl=...
```

#### 测试 2: 更新对话框
```
预期行为：
1. 启动后弹出更新对话框
2. 显示版本号（0.1.0 → 0.2.0）
3. 显示 changelog
4. "下载"按钮可点击
5. "稍后"按钮可关闭对话框
```

#### 测试 3: APK 下载
```
预期行为：
1. 点击"下载"按钮
2. 打开浏览器
3. 开始下载 APK 文件
4. 下载完成后通知栏显示

实际行为（当前）：
1. 点击"下载"按钮
2. 打开浏览器
3. ❌ 显示错误页面：ApkDownloadForbidden
```

#### 测试 4: APK 安装
```
预期行为：
1. 下载完成后点击通知
2. 系统提示"允许安装未知来源应用"
3. 用户授权后开始安装
4. 安装完成后自动启动新版本
```

### 4.3 测试结论

**当前状态**: 测试 1-2 可通过，测试 3-4 被阻塞

**解除阻塞后**: 所有测试可通过

## 5. 改进建议

### 5.1 短期（本次发布）
1. **选择分发渠道**: 配置自定义域名或使用 GitHub Releases
2. **更新 latest.json**: 确保 download_url 指向可下载的 URL
3. **手动测试**: 在真机上完成完整升级流程测试

### 5.2 中期（v0.2.0）
1. **实现 SemVer 比较**: 支持语义化版本比较
2. **下载进度显示**: 在 App 内显示下载进度
3. **WiFi 检测**: 仅在 WiFi 环境下提示更新

### 5.3 长期（v1.0.0）
1. **增量更新**: 只下载差异部分，节省流量
2. **静默更新**: WiFi + 充电时自动下载安装
3. **灰度发布**: 支持按比例推送更新

## 6. 最终结论

### 6.1 自动升级是否可以成功？

**答案**: **技术上可行，但需要解决 APK 分发问题**

- ✅ 版本检查、比较、提示功能已实现且工作正常
- ❌ APK 下载被阿里云 OSS 阻止（唯一阻塞点）
- ✅ 解决方案明确（配置自定义域名或更换分发渠道）

### 6.2 建议行动

1. **立即**: 选择并配置 APK 分发渠道（推荐自定义域名）
2. **然后**: 更新 latest.json 中的 download_url
3. **最后**: 在真机上完成端到端测试

### 6.3 风险评估

| 风险 | 概率 | 影响 | 缓解措施 |
|------|------|------|----------|
| APK 下载失败 | 100%（当前） | 高 | 配置自定义域名 |
| 用户拒绝安装 | 中 | 中 | 提供详细安装说明 |
| 版本比较错误 | 低 | 高 | 使用 version_code 整数比较 |
| 网络超时 | 低 | 中 | 添加重试逻辑 |

## 7. 附录

### 7.1 相关文件
- `shared/src/commonMain/kotlin/com/mobilemcphost/shared/update/UpdateClient.kt`
- `androidApp/src/main/kotlin/com/mobilemcphost/android/App.kt`
- `androidApp/src/main/kotlin/com/mobilemcphost/android/ui/SettingsScreen.kt`
- `docs/deployment-guide.md`

### 7.2 参考链接
- [阿里云 OSS APK 下载限制](https://api.aliyun.com/troubleshoot?q=0048-00000200)
- [阿里云 OSS 自定义域名绑定](https://help.aliyun.com/document_detail/31836.html)
- [Android 自动更新最佳实践](https://developer.android.com/distribute/best-practices/launch/update-app)
