# AGENTS.md

> 种时光 · SeedTime —— Android 专注计时 + 锁机 App，零联网、数据只存本机。

## 定位与边界

- 单模块 `:app`（`com.binbin.seedtime`），分层 `domain/`（纯 Kotlin）→ `data/`（Room + Repository）→ `ui/`（Compose）；`service/` 承载前台服务、无障碍服务、广播接收器与 WorkManager；`di/ServiceLocator` 是手写依赖容器（刻意不引 Hilt/Koin）。
- **唯一的联网行为是检查更新**：一次 GET GitHub Releases API，不带用户数据、不做统计上报、默认不自动检查。
- 锁屏专注页 `ui/lockui/LockActivity` 一个 Activity 两种模式（锁机 / 展示），由 `domain/lock/LockScreenGate.isLockMode()` 统一判定；熄屏与解锁广播由服务监听（页面先 onStop 再收广播会丢事件）。真·AOD 第三方做不到，边界见 `docs/locking-capability.md`，决策见 ADR-0004。
- 文档入口：`docs/README.md`（索引）、`GLOSSARY.md`（统一语言）、`docs/adr/`（决策记录）、`docs/release.md`（发版手册）。

## 常用命令

项目根目录执行（Windows 用 `gradlew.bat`）：

```bash
.\gradlew.bat assembleDebug        # → app/build/outputs/apk/debug/app-debug.apk
.\gradlew.bat testDebugUnitTest    # JVM 单测
.\gradlew.bat lintDebug            # → app/build/reports/lint-results-debug.html
.\gradlew.bat installDebug         # 需真机或模拟器
.\gradlew.bat assembleDebug "-Pseedtime.versionName=1.0.9"
```

- PowerShell 里 `-P...` 必须加引号，否则 Gradle 只收到 `.versionName=...` 并报 `Task not found`。
- 交付前跑 `assembleDebug` + `testDebugUnitTest` + `lintDebug`（CI 门禁是同样三件事）。
- `gradlew.bat clean` 可能因 `app/build` 被占用失败，先 `gradlew.bat --stop`。
- 发版流程、签名 secrets、指纹校验见 `docs/release.md`；校验产物签名：
  `D:\dev\sdk\build-tools\36.0.0\apksigner.bat verify --print-certs app\build\outputs\apk\release\app-release.apk`

## 护栏

规则本体在 `app/src/test/` 的测试里，改代码前先看对应测试的断言消息；本文件不重复叙述它们。

- `ArchitectureGuardTest` —— 结构红线（domain 依赖、模糊、联网路径、清单权限、迁移与 schema 逐列定义、文案落位、透彩光数量、依赖坐标），每条判定分支都带反例自检。
- `data/db/MigrationPlanTest` —— 迁移计划与破坏性回退。
- `ui/theme/GlassContrastTest`、`ui/theme/ThemePaletteTest` —— 色值可读性与色表语义。改色跑不过说明新色真的读不清，不要调松阈值。
- `ui/motion/MotionSpecTest` —— 动效时序关系。
- 其余测试按包名对应各自的业务规则。
- `verification/focus-timer-service/` + `verify-focus-timer-service` 技能 —— 锁机编排（服务 / 无障碍 / 定时 Worker / 开机恢复的组合）的 TLA+ 模型检查，`python verification/focus-timer-service/check.py --trace`。改到 `FocusTimerService.kt`、`LockRuntime.kt`、`LockAccessibilityService.kt`、`ScheduledLockWorker.kt`、`BootReceiver.kt`、`EscapeDialog.kt`、`TimerEngine.advance` 或设置页的锁机开关时走这个技能；基线里 7 条护栏本来就该破（已知缺陷表在技能里），多出来或少掉的反例才要管。

## 代码风格（机器判不了的部分）

- Kotlin 官方风格，4 空格缩进；注释用中文。
- 界面文案进 `res/values/strings.xml`；`domain/` 与 `data/` 只产出标识、枚举、数值，文案由 `ui/` 或 `service/` 拼装（例外清单与理由在 `ArchitectureGuardTest.kt` 同文件的 `Guards.TEXT_ALLOWLIST`）。
- 落库存稳定 key，不存展示名；旧中文值在 `from()` 里做别名兼容。
- 外观是液态玻璃矩阵：4 柔光色组 × 明暗三态（ADR-0003 取代 ADR-0001 的色表机制）。功能色手写在 `ui/theme/Palette.kt`，面与描边由 `ui/theme/Glass.kt` 合成，不手写、不做动态取色。
- 玻璃是拟态的（清透面 + 顶左渐变棱 + 同色焦散底影），只给页面级容器卡（`SectionCard` / `GlassContainer`）；Dialog / Chip / TextField 不进玻璃。
- 锁屏专注页是全站唯一近黑底例外（`LockScreenField`）：长时间常亮，亮底既耗电又烧屏。
- 图表色板 `ChartPalettes` 独立于色组，同一科目换外观必须同色；不要再给科目另造一套配色，`SubjectEntity.colorHex` 只服务科目管理页的色点。
- 界面坚持少字：功能说明写进 `docs/`，界面只留结论与状态。
- 动效手感没有自动化验收，必须按 `docs/acceptance-liquid-glass.md` 在真机上逐项签收。

## 安全红线

- 不得新增第二条联网路径、不得新增 `QUERY_ALL_PACKAGES`、不得申请 `SYSTEM_ALERT_WINDOW`。唯一例外是 `data/repo/UpdateRepository.kt` 里检查更新的那一次 GET。结构层面由 `ArchitectureGuardTest` 拦（网络 import、全限定名、`WebView`、连接调用；清单权限），语义层面（"顺便上报一次崩溃""加个远程配置"）只能靠人，破线需先改本文件与 `docs/release.md`。
- 不得引入数据库破坏性回退；升版必须在 `data/db/MigrationPlan.kt` 登记真实迁移，缺一级就让它打不开。
- PIN 只存 PBKDF2 派生结果与随机盐，比较用常数时间；账本哈希链写入必须与记录落库同事务；导出加密走 AES/GCM，密钥由用户口令派生、不硬编码。
- 密钥文件与口令不得进版本库，也不得写进 `app/build.gradle.kts`。
- **仓库必须保持公开**：检查更新走 GitHub 匿名 API，私有仓会让 `releases/latest` 返回 404，功能直接失效。

## 已知坑

- 构建报错可能对不上眼前的源码：先 `gradlew.bat --stop`、结束残留的 `kotlin-compiler-embeddable`，再 `compileDebugKotlin --rerun-tasks` 全量重编确认，不要据此断言代码有错而急着改源码。
- JDK 25 下 Kotlin 回退到 JVM_24 目标，构建时会打印该警告，属正常现象。
- `app/build.gradle.kts` 里 `testOptions.unitTests.isIncludeAndroidResources` 与 `androidComponents.beforeVariants` 的 `enableUnitTest` 缺一不可，且必须转 `HasUnitTestBuilder`（写成 `variant.enableUnitTest` 或转 `ApplicationVariantBuilder` 编译不过）。CI 只跑 `testDebugUnitTest`，删掉一处不会红。
- 改 workflow 先在临时分支 `workflow_dispatch` 试跑，别直接打 tag。

## 协作约定

- 从 `main` 切分支，不直接推主干；不自动 `git commit` / `git push`，提交前先给变更摘要。
- 提交信息用简洁英文，遵循 conventional commits（`feat:` / `fix:` / `docs:` / `refactor:`）。
- 业务规则变更先在 `domain/` 落纯逻辑 + 单测，再由 `ui/` 或 `service/` 消费。
- 改动涉及权限、导出格式、哈希链、加密算法时，同步更新 `AndroidManifest.xml` 顶部注释与本文件对应条目。

## Agent skills

- Issue tracker（GitHub Issues + `gh`）：`docs/agents/issue-tracker.md`
- Triage 标签：`docs/agents/triage-labels.md`
- Domain 文档（`GLOSSARY.md` + `docs/adr/`）：`docs/agents/domain.md`
