# iosApp（规划中）

iOS 版本将在后续迭代中加入，方向已定：

- **UI**：SwiftUI（原生体验优先；是否改用 Compose Multiplatform for iOS 在 iOS 版本启动时评估，两条路对共享层设计零影响）。
- **业务层**：直接复用 `shared/` 的 Kotlin 共享层（MCP 客户端、LLM 客户端、Agent 循环、SQLDelight 持久化），通过 XCFramework 暴露给 Swift。
- **准备度**：`shared/src/iosMain/` 已就位（ktor Darwin 引擎、NativeSqliteDriver 工厂）；iOS targets（iosX64 / iosArm64 / iosSimulatorArm64）在 macOS 主机上自动启用（Kotlin/Native 不支持 Linux 交叉编译，见 `shared/build.gradle.kts`）。

## 在 macOS 上启用

```bash
./gradlew :shared:linkDebugFrameworkIosSimulatorArm64   # 验证共享层编译
# 然后用 XcodeGen / 手工创建 Xcode 工程，嵌入 shared.framework，SwiftUI 调用共享层
```
