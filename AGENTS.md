# AGENTS.md

> 种时光 · SeedTime —— Android 专注计时 + 锁机 App，零联网、数据只存本机。

## 项目速览

- **技术栈**：Kotlin 2.2.10、Jetpack Compose（Material3，BOM 2026.02.01）、Room 2.8.5（KSP）、DataStore Preferences、WorkManager 2.10.0
- **构建**：Gradle 9.6.0 + AGP 9.5.0（Gradle KTS）；compileSdk 37、targetSdk 36、minSdk 24、Java 11 字节码
- **结构**：单模块 `:app`，包名 `com.binbin.seedtime`
- **架构**：分层 —— `domain/`（纯 Kotlin，不依赖 Android 框架）→ `data/`（Room + Repository）→ `ui/`（Compose）；`service/` 承载前台服务、无障碍服务、广播接收器、WorkManager
- **核心约束**：**零联网**（不申请 INTERNET 权限）；专注记录用 SHA-256 哈希链防篡改；退出 PIN 用 PBKDF2-HMAC-SHA256 加盐哈希
- **依赖管理**：版本统一在 `gradle/libs.versions.toml` 声明；仓库已配阿里云镜像，`FAIL_ON_PROJECT_REPOS` 生效
- **待办**：本仓库**尚未 `git init`**，无默认分支、无远端

## 环境与工具链

- **工具链固定 JDK 25**：`gradle/gradle-daemon-jvm.properties` 声明 `toolchainVersion=25`，`gradle.properties` 的 `org.gradle.java.installations.paths` 指向本机 `D:/develop/Java/jdk-25`（另有 jdk-21 / jdk-17），并关闭自动下载（foojay 走 GitHub，国内不通）。**`JAVA_HOME` 保持 jdk-21 也能正常构建**——Kotlin 编译器按工具链解析 JDK，不看 `JAVA_HOME`
- **Android SDK**：`D:\dev\sdk`（由 `local.properties` 的 `sdk.dir` 指定，注意其中是 Java properties 转义写法）
- **Kotlin 目标版本**：JDK 25 下 Kotlin 回退到 JVM_24 目标，构建时会打印该警告，属正常现象

## 常用命令

在项目根目录执行（Windows 用 `gradlew.bat`）：

```bash
# 构建 Debug APK → app/build/outputs/apk/debug/app-debug.apk
.\gradlew.bat assembleDebug

# 单元测试（JVM）
.\gradlew.bat testDebugUnitTest

# Lint 检查 → app/build/reports/lint-results-debug.html
.\gradlew.bat lintDebug

# 安装到设备
.\gradlew.bat installDebug
```

- 仪器测试：`.\gradlew.bat connectedDebugAndroidTest`（**需真机或模拟器**，未接设备时无法运行）
- 安装到设备：`.\gradlew.bat installDebug`（**需真机或模拟器**）
- **`gradlew.bat tasks` 当前会失败**，原因与修法见「已知坑」
- **`gradlew.bat clean` 可能因 `app/build` 被占用而失败**（Gradle 守护进程或 Android Studio 持有 `R.jar` 句柄）；先 `gradlew.bat --stop` 再重试

## 目录结构

```
app/src/main/java/com/binbin/seedtime/
├── data/          # Room 实体与 DAO、Repository、JSON/CSV 导入导出
│   ├── db/        # 实体、DAO、哈希链、数据库单例
│   ├── export/    # 数据导出（含 AES/GCM 可选加密）与导入
│   └── repo/      # 各领域 Repository
├── domain/        # 纯 Kotlin 业务规则，JVM 可测，禁止 import android.*
│   ├── timer/     # 计时状态机、时钟守卫
│   ├── stats/     # 时间账本聚合
│   ├── lock/      # 白名单判定、约束等级
│   ├── achieve/   # 成就规则
│   ├── remind/    # 提醒规则
│   └── quote/     # 励志语
├── service/       # 前台计时服务、无障碍拦截服务、开机/时间变更广播、提醒 Worker、成就同步
├── ui/            # Compose 页面（按功能分目录）、主题、导航
├── di/            # 手写依赖容器 ServiceLocator（刻意不引 Hilt/Koin）
├── audio/         # 白噪音播放
└── util/          # Pbkdf2、PinHasher
```

- `app/schemas/` —— Room 导出 schema，改实体后须同步提交
- `docs/` —— 架构说明、锁机能力边界、权限与 ROM 引导、导出格式、**真机手动验收脚本**
- `tools/` —— 空目录，原来的 `VerifyCrypto.java` 已删除（PBKDF2 向量已进 JVM 单测）

## 代码风格

- Kotlin 官方风格（`kotlin.code.style=official`），4 空格缩进，IDE code scheme 为 `KOTLIN_OFFICIAL`
- **注释与文档注释用中文**，与现有代码保持一致
- 界面文案一律进 `res/values/strings.xml`，不在代码里写死中文
- 主题色收敛为**单一主色** `#3FBF7F`（`ui/theme/Color.kt`），其余为中性灰阶；深色主题是唯一形态，不做动态取色
- 界面坚持「少字」：功能说明写进 `docs/`（代码注释里已约定了这个去向，但该目录尚未创建），界面上只留结论与状态
- 依赖必须先进 `libs.versions.toml`，不要在模块内自加仓库

## 测试

- 单元测试：`.\gradlew.bat testDebugUnitTest`（JUnit4，73 个用例，均在 `app/src/test/`）
- 仪器测试：`.\gradlew.bat connectedDebugAndroidTest`（Compose UI 测试见 `app/src/androidTest/`）
- Lint：`.\gradlew.bat lintDebug`（当前 0 error；警告多为资源未使用与版本可升级）
- **`domain/` 层必须保持零 Android 依赖**（当前已成立），这样计时、聚合、判定逻辑都能用 JVM 单测覆盖；新增业务规则先补 JVM 单测
- 改完跑一遍 `assembleDebug` + `testDebugUnitTest` + `lintDebug` 再交付

## 安全红线

- **不得新增 INTERNET / ACCESS_NETWORK_STATE 权限** —— 本应用零联网是产品硬约束，不是可选项
- **不得新增 QUERY_ALL_PACKAGES** —— 白名单选择器用 `<queries>` 的 LAUNCHER 意图枚举桌面应用
- **不得申请 SYSTEM_ALERT_WINDOW** —— 锁机覆盖层走无障碍服务的 `TYPE_ACCESSIBILITY_OVERLAY`
- PIN 只存 PBKDF2 派生结果与随机盐，不存明文；比较用常数时间比较（`PinHasher.constantTimeEquals`）
- 账本哈希链写入必须与记录落库同事务，否则链会断裂
- 导出文件若加密走 AES/GCM；密钥由用户口令派生，不硬编码

## 已知坑

- **`gradlew.bat tasks` 会失败**：AGP 的 Compose Preview 任务需要单元测试资源。修法两处并用，缺一不可：
  1. `testOptions.unitTests.isIncludeAndroidResources = true`（解决 debug 变体）
  2. `androidComponents { beforeVariants { variant -> (variant as com.android.build.api.variant.HasUnitTestBuilder).enableUnitTest = true } }`（解决 release 变体）
     —— 注意必须转成 `HasUnitTestBuilder`，直接写 `variant.enableUnitTest` 或转 `ApplicationVariantBuilder` 都编译不过
- **构建报错可能对不上你眼前的源码**：若报错指向的 import 明明就在文件里，先怀疑编译器读到的不是当前磁盘内容（例如文件正被外部程序改写、Kotlin 守护进程持有旧快照）。此时 `gradlew.bat --stop`、结束残留的 `kotlin-compiler-embeddable` 进程，再执行 `compileDebugKotlin --rerun-tasks` 强制全量重编确认——不要据此断言代码有错而急着改源码
- **`fallbackToDestructiveMigration()` 已废弃**，Room 2.8.5 要求用带参数的重载
- 根目录 `build-log-*.txt` 是历史构建日志，已过期，**不要**拿它们判断当前构建状态

## 协作约定

- 仓库尚未初始化 git。初始化后建议默认分支 `main`，从主干切分支，不直接推主干
- 提交信息用简洁英文，遵循 conventional commits（`feat:` / `fix:` / `docs:` / `refactor:`）
- 业务规则变更先在 `domain/` 落纯逻辑 + 单测，再由 `ui/` 或 `service/` 消费
- 改动涉及权限、导出格式、哈希链、加密算法时，同步更新 `AndroidManifest.xml` 顶部注释与本文件对应条目
