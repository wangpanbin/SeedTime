# AGENTS.md

> 种时光 · SeedTime —— Android 专注计时 + 锁机 App，零联网、数据只存本机。

## 项目速览

- **技术栈**：Kotlin 2.2.10、Jetpack Compose（Material3，BOM 2026.02.01）、Room 2.8.5（KSP）、DataStore Preferences、WorkManager 2.10.0
- **构建**：Gradle 9.6.0 + AGP 9.5.0（Gradle KTS）；compileSdk 37、targetSdk 36、minSdk 24、Java 11 字节码
- **结构**：单模块 `:app`，包名 `com.binbin.seedtime`
- **架构**：分层 —— `domain/`（纯 Kotlin，不依赖 Android 框架）→ `data/`（Room + Repository）→ `ui/`（Compose）；`service/` 承载前台服务、无障碍服务、广播接收器、WorkManager
- **数据库**：schema **v2**（v1→2 为显式迁移，见 `data/db/MigrationPlan.kt`）；新增项目、任务、子任务、收集箱、每周回顾五张表
- **底部导航**：5 个页签（首页 / 账本 / 任务 / 成就 / 设置）；收集箱、项目、每周回顾是任务页下的二级页
- **核心约束**：**唯一的联网行为是检查更新**（一次 GET GitHub Releases API，不携带任何用户数据、不做统计上报，且默认不自动检查）；专注记录用 SHA-256 哈希链防篡改；退出 PIN 用 PBKDF2-HMAC-SHA256 加盐哈希
- **锁屏专注页**：`ui/lockui/LockActivity` 一个 Activity 两种模式（锁机模式 / 展示模式，由 `domain/lock/LockScreenGate.isLockMode()` 统一判定：计时锁定 | 运行时锁定 | 定时锁机）；展示模式默认关，开关在设置「番茄」分区；「专注时保持屏幕常亮」默认开；常驻通知在 Android 16+ 请求提升为 Live Update（需 `POST_PROMOTED_NOTIFICATIONS`，不涉及联网）。**熄屏 / 解锁广播由服务监听**（页面先 onStop 再收广播，会丢事件）。**真·AOD 第三方做不到**，能力边界写在 `docs/locking-capability.md` §1.1，决策与真机结论见 **ADR-0004**
- **依赖管理**：版本统一在 `gradle/libs.versions.toml` 声明；仓库已配阿里云镜像（国内本地默认走），`FAIL_ON_PROJECT_REPOS` 生效。**CI 用 `SEEDTIME_NO_MIRROR=1` 关掉镜像直连官方源**——境外 runner 上阿里云镜像会让 Gradle 插件解析直接失败（KSP marker 在官方源都存在，却报 `not found in any of the following sources`）
- **仓库状态**：已 `git init`，远端 GitHub（wangpanbin/SeedTime），默认分支 `main`；CI 在 `.github/workflows/`（PR 门禁 + tag 发版），发版手册见 `docs/release.md`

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

# 发版：推 tag 触发 CI 出签名 APK 并建 Release（详见 docs/release.md）
git tag -a v1.0.1 -m "这一版改了什么"
git push origin main; git push origin v1.0.1
gh run watch

# 本地指定版本号构建（CI 之外想验证版本号/覆盖安装）
.\gradlew.bat assembleDebug "-Pseedtime.versionName=1.0.9"
```

- **PowerShell 里 `-P...` 必须加引号**：`"-Pseedtime.versionName=1.0.9"`。不加引号会被 PowerShell 当成自己的参数吃掉 `-Pseedtime`，Gradle 只收到 `.versionName=1.0.9` 并报 `Task '.versionName=...' not found`

- 仪器测试：`.\gradlew.bat connectedDebugAndroidTest`（**需真机或模拟器**，未接设备时无法运行）
- 安装到设备：`.\gradlew.bat installDebug`（**需真机或模拟器**）
- **`gradlew.bat tasks` 已可用**（Compose Preview 需要单元测试资源，`app/build.gradle.kts` 已配好，见「已知坑」）
- **`gradlew.bat clean` 可能因 `app/build` 被占用而失败**（Gradle 守护进程或 Android Studio 持有 `R.jar` 句柄）；先 `gradlew.bat --stop` 再重试

## 目录结构

```
app/src/main/java/com/binbin/seedtime/
├── data/          # Room 实体与 DAO、Repository、JSON/CSV 导入导出
│   ├── db/        # 实体、DAO、哈希链、数据库单例
│   ├── export/    # 数据导出（含 AES/GCM 可选加密）与导入
│   └── repo/      # 各领域 Repository
├── domain/        # 纯 Kotlin 业务规则，JVM 可测，禁止 import android.*
│   ├── timer/     # 计时状态机（IDLE / FOCUSING / PAUSED / BREAKING）、时钟守卫
│   ├── stats/     # 时间账本聚合、24 小时时段分布、占比环配色下标（SliceColors）
│   ├── task/      # 任务状态流转、子任务向上传播、收集箱转任务、重复任务展开
│   ├── review/    # 每周回顾汇总与 Markdown 报告渲染
│   ├── goal/      # 日 / 周 / 月时长目标的达标与差额
│   ├── lock/      # 白名单判定、锁机前置条件（PIN + 配额）、定时锁机窗口
│   ├── achieve/   # 成就规则
│   ├── remind/    # 提醒规则（含每周回顾提醒）
│   ├── dday/      # D-Day 类型（存储 key + 旧中文兼容）
│   └── quote/     # 励志语
├── service/       # 前台计时服务（含暂停）、无障碍拦截、开机/时间变更广播、提醒 Worker、成就同步、定时锁机 Worker、更新检查 Worker
├── ui/            # Compose 页面（按功能分目录）、主题、导航、动效
│   ├── theme/     # Palette.kt / Glass.kt（纯 Kotlin）+ Color.kt / Theme.kt（Compose 桥接）
│   ├── lockui/    # 锁屏专注页（一个 Activity 两种模式）、进度环 FocusRing
│   ├── components/glass/  # 玻璃卡、柔光场、完成仪式、液态刻度尺、弯月水杯
│   ├── motion/    # MotionSpec（纯 Kotlin 数字）+ MotionEasing / DropletOverlay
│   └── prism/     # 棱镜开屏
├── di/            # 手写依赖容器 ServiceLocator（刻意不引 Hilt/Koin）
├── audio/         # 白噪音播放
└── util/          # Pbkdf2、PinHasher、AchievementText（成就 code → 文案资源）
```

- `app/schemas/` —— Room 导出 schema，改实体后须同步提交
- `artwork/` —— 应用图标与封面素材：提示词、抠图结果、密度切图脚本；说明见 `artwork/README.md`
- `app/src/main/res/mipmap-*/` —— 启动图标：legacy 方形/圆形 + 自适应图标三层（背景/前景/monochrome），见 `artwork/README.md`
- `docs/` —— 架构说明、锁机能力边界、权限与 ROM 引导、导出格式、**真机手动验收脚本**（`manual-acceptance.md` 是功能验收，`acceptance-liquid-glass.md` 是玻璃与动效的主观项验收）
- `docs/adr/` —— 架构决策记录：`0001` 外观（已被取代，但“4 色相 × 明暗三态 / 锁机固定深色 / 不做动态取色”仍成立）、**`0002` 液态玻璃（现行外观机制：合成后对比度、拟态玻璃、零重影时序）**
- `docs/agents/` —— 工程技能配置：issue tracker、triage 标签表、domain 文档消费规则
- `docs/spec/` —— 迭代规格文档（`seedtime-v2.md`）；根目录 `GLOSSARY.md` 是统一语言表
- `.github/workflows/` —— CI 门禁（`ci.yml`）与发版（`release.yml`）；改 workflow 后先在临时分支 `workflow_dispatch` 试跑，别直接打 tag
- `tools/` —— 本机辅助脚本：数据库查询、界面截图、素材生成、`gen_release_keystore.py`（生成 release keystore 并写 `local.properties`）

## 代码风格

- Kotlin 官方风格（`kotlin.code.style=official`），4 空格缩进，IDE code scheme 为 `KOTLIN_OFFICIAL`
- **注释与文档注释用中文**，与现有代码保持一致
- 界面文案一律进 `res/values/strings.xml`，不在代码里写死中文；**`domain/` 与 `data/` 也不得住界面文案**（它们拿不到 `stringResource`，写了就只能写死中文）。三种已落地的形态照拄即可：
  - 提醒：`domain/remind` 只产 `ReminderDecision(type, value)`，`service/reminder/ReminderWorker.kt` 从 strings.xml 拼标题与正文；
  - 成就：`AchievementRule(code, target)` 只持标识与阈值，`util/AchievementText.kt` 按 code 映射标题/描述（UI 与通知共用）；
  - 导入失败：`DataImporter.Result(failure, chainBrokenAt)` 只用枚举回报，提示语由 `ui/settings/SettingsScreen.kt` 映射。
  - 存储值同理：落库存**稳定 key** 而不是展示名（`domain/dday/DdayKind`），旧中文值在 `from()` 里做迁移别名兼容，不改数据库也不丢行。
- 反例（刻意保留，不要拿它们当惯例）：`domain/quote/Quotes.kt` 的憲志语、`data/export/DataExporter.kt` 的 CSV 表头与状态列 —— 前者是语料而不是标签，后者是 `docs/data-format.md` 里已固定的文件格式契约。
- 外观是**液态玻璃矩阵**：4 个柔光色组（生长绿 / 海蓝 / 樱粉 / 紫罗兰）× 明暗三态（跟随系统 / 浅色 / 深色）。`theme_id` 四个旧 key 一个没改，只是语义从「主题」变成「柔光色组」，所以 DataStore 与导出文件零迁移（见 **ADR-0003**，它取代了 ADR-0001 的色表机制）。锁机全屏页跟深色形态，无障碍遮罩维持纯色
- 色值分两层：**功能色**（文本 / 强调 / 语义）手写在 `ui/theme/Palette.kt` 的 `RawStops`；**面与描边**不手写，由 `ui/theme/Glass.kt` 的 `LightField` + `GlassTokens` **合成**得出（`Palette.surface` 就是画出来的那个不透明色）。两个文件都是纯 Kotlin（不 import Compose/Android），Compose 层与无障碍服务共用；`ui/theme/Color.kt` 是`@Composable` 只读属性的桥接层，签名未变（280+ 调用点零改动）。不做动态取色
- 玻璃是**拟态**的：`minSdk 24` 上没有模糊可用（`Modifier.blur` 无效、`RenderEffect` 要 31），立体感靠「清透面 + 顶左 1.4dp 渐变棱 + 同色焦散底影」；**禁止引入任何模糊**（ADR-0003 决策 4）
- **锁屏专注页是全站唯一的近黑底例外**：底色取 `ui/theme/Glass.kt` 的 `LockScreenField`（基色 `#050806`，柔光 α 0.06）——这个页面会长时间常亮，亮底既耗电又烧屏。它仍不是纯黑，而且绘制与断言用的是同一份数据（ADR-0004 决策 2）
- 玻璃只给**页面级容器卡**（`SectionCard` / `GlassContainer`）：`MaterialTheme.colorScheme.surface` 永远映射到不透明合成色，Dialog / Chip / TextField 不进玻璃（ADR-0003 决策 5）
- 「二八法则」：全站只有**首页计时卡 + 账本主数字卡**两块允许 `glow = true` 透彩光，其余卡片必须无色
- 动效集中在 `ui/motion/`：`MotionSpec` 只放数字（纯 Kotlin，JVM 可测），`MotionEasing` 才建 Compose 对象。**展开 / 收起一律 200ms、硬上限 340ms**；零重影靠「共享元素只包卡面骨架 + 文字 0–60ms 隐去 / 100–200ms 浮现」这套机制，不靠调参。动效只用 `Animatable` / `animateFloatAsState`，不在组合期做耗时计算
- 另有**独立于色组的图表色板** `ChartPalettes`（`Palette.kt`，明暗各 8 色）：账本页科目占比环的扇区色，同一科目在 4 个色组下必须同色，否则「颜色 → 科目」的记忆每换一次外观就作废。扇区色位由 `domain/stats/SliceColors.kt` 按 subjectId 哈希 + 线性探测算出（看起来随机、实则稳定，同一张图不撞色）；**不要再给科目另造一套配色**，`SubjectEntity.colorHex` 只服务于科目管理页自己的色点
- **改色值必须让两套护栏同时保持全绿**：`GlassContrastTest`（合成后对比度：正文 7:1 / 弱化 4.5:1 / 图形 3:1，4 色组 × 明暗 2 = 8 套全覆盖；外加装饰层 alpha 与饱和度上限）与 `ThemePaletteTest`（色表语义、图表色板 3:1 图形口径与色相间距）。改色之后跑不过，说明新色真的读不清，不要去调松阈值
- 界面坚持「少字」：功能说明写进 `docs/`，界面上只留结论与状态
- 依赖必须先进 `libs.versions.toml`，不要在模块内自加仓库
- **不要在静态字段里持有 Context 或服务实例**：无障碍服务曾用 `companion object` 强引用自身（服务→overlay View→Context），lint 报 `StaticFieldLeak`；现改用 `WeakReference`，见 `service/LockAccessibilityService.kt`

## 测试

- 单元测试：`.\gradlew.bat testDebugUnitTest`（JUnit4，**237 个用例 / 30 个测试类**，均在 `app/src/test/`；其中 `ui/theme/GlassContrastTest` 是玻璃的合成后对比度与合成链可复算护栏（含锁屏近黑底 `LockScreenField` 在 4 个色组上的可读性），`ui/theme/ThemePaletteTest` 是色表语义、图表色板 3:1 与色相间距护栏，`ui/motion/MotionSpecTest` 是 200ms / 0–60ms / 100–200ms 等**时序关系**的护栏（防止后人把时长改回 400ms），`domain/timer/RingProgressTest` 是进度环的除零/越界/单调递减护栏，`domain/quote/EncouragementRulesTest` 是鼓励语阶段判定与语料完整性护栏，`domain/stats/SliceColorsTest` 是配色下标的确定性/不撞色护栏，`domain/stats/HourlyDistributionTest` 是 24 小时时段分布的拆分/夏令时护栏，`domain/task/*` 是任务体系、项目可见性与重复任务展开护栏，`domain/review/WeeklyReviewRulesTest` 是回顾汇总与报告数字护栏，`domain/goal/GoalRulesTest` 是目标达标与差额护栏，`domain/lock/LockPrerequisitesTest` / `ScheduledLockWindowTest` 是锁机前置条件与跨零点窗口护栏，`data/db/MigrationPlanTest` 是「漏写迁移」的唯一护栏，`data/db/BackfillChainTest` 是补录的插入序语义护栏，`domain/dday/DdayKindTest` 是 D-Day 存储值向后兼容护栏，`domain/update/*` 是版本比较与 GitHub JSON 解析护栏，都不依赖 Android 运行时）
- **动效没有自动化验收**（无 UI 测试、无截图基线，ADR-0003 已记录这个取舍）：手感必须按 `docs/acceptance-liquid-glass.md` 在真机上逐项签收
- 仪器测试：`.\gradlew.bat connectedDebugAndroidTest`（`app/src/androidTest/` 目前只有默认模板用例，没有 Compose UI 测试）
- Lint：`.\gradlew.bat lintDebug`（当前 0 error；警告 50 条 + 2 hints，均非阻塞项：主要是资源未使用、依赖可升级（GradleDependency）与 `UseKtx` / `InlinedApi` / `OldTargetApi` 这类；v2 新增的 `MissingPermission`（定时锁机通知）与 `LocalContextGetResourceValueCall`（事件回调里取字符串）已用带注释的 `@SuppressLint` 逐点说明，没有全局关规则。`StaticFieldLeak` 内存泄漏已修复，见「代码风格」）
- **`domain/` 层必须保持零 Android 依赖**（当前已成立），这样计时、聚合、判定逻辑都能用 JVM 单测覆盖；新增业务规则先补 JVM 单测
- 改完跑一遍 `assembleDebug` + `testDebugUnitTest` + `lintDebug` 再交付

## 发布签名

- release 签名配置在 `app/build.gradle.kts` 的 `signingConfigs` / `buildTypes.release`；凭据读取顺序为**环境变量 → `-P` 属性 → `local.properties`**（`SEEDTIME_RELEASE_STORE_FILE` / `STORE_PASSWORD` / `KEY_ALIAS` / `KEY_PASSWORD`，也支持 `-Pseedtime.release.*`，最后才是 `local.properties` 的 `seedtime.release.*` 键）
- **CI 用环境变量传口令**：这样口令不会出现在进程参数与构建日志里；GitHub Secrets 有 `RELEASE_KEYSTORE_BASE64` / `RELEASE_STORE_PASSWORD` / `RELEASE_KEY_ALIAS` / `RELEASE_KEY_PASSWORD` 四个，配置命令见 `docs/release.md`
- `local.properties` 与 keystore 文件（`app/seedtime-release.jks`、`*.jks`、`*.keystore`）都已在 `.gitignore` 中忽略；**密钥文件与口令都不得进入版本库，也不得写进 `app/build.gradle.kts`**
- 凭据缺失时 release 仍会构建，但产物未签名并打印警告；本机 keystore 用 `keytool -genkeypair -keystore app/seedtime-release.jks -alias seedtime-release` 生成（口令随机生成后写入 `local.properties`）
- 校验签名：`D:\dev\sdk\build-tools\36.0.0\apksigner.bat verify --print-certs app\build\outputs\apk\release\app-release.apk`
- debug 变体仍用默认 debug 签名，不受影响

## CI/CD 与发布

- 两条工作流：`ci.yml`（push main / PR / 手动：`assembleDebug` + `testDebugUnitTest` + `lintDebug`，0 error 门槛）、`release.yml`（推 `v*.*.*` tag：签名 + 指纹校验 + 建 Release）
- 版本号单一事实源是 **git tag**：`versionName` 取 tag，`versionCode = major*10000 + minor*100 + patch`（`v1.0.1` → `10001`）。本地不传属性时默认 `1.0.0` / `10000`
- **仓库必须保持公开**：应用内检查更新走 GitHub 匿名 API，私有仓会让 `releases/latest` 返回 404，功能直接失效
- `release.yml` 有两道闸门：**versionCode 必须严格大于上一个 tag**（否则装不上）、**4 个签名 secret 必须齐备**（否则会静默发出未签名包）
- 签名证书指纹可用仓库 Variable `EXPECTED_CERT_SHA256` 钉死；首次发版日志里会打印实际值
- 完整发版流程、`gh secret set` 命令、排错表见 **`docs/release.md`**

## 安全红线

- **不得新增第二条联网路径** —— 当前 `INTERNET` 权限只为「检查更新」而存在：`data/repo/UpdateRepository.kt` 里那一次 GET `api.github.com`，不携带任何用户数据、不做统计上报、默认不自动检查。新增任何其它网络请求（广告、统计、云同步、远程配置）都属于破线，需先改本文件与 `docs/release.md`
- **不得新增 QUERY_ALL_PACKAGES** —— 白名单选择器用 `<queries>` 的 LAUNCHER 意图枚举桌面应用
- **不得申请 SYSTEM_ALERT_WINDOW** —— 锁机覆盖层走无障碍服务的 `TYPE_ACCESSIBILITY_OVERLAY`
- PIN 只存 PBKDF2 派生结果与随机盐，不存明文；比较用常数时间比较（`PinHasher.constantTimeEquals`）
- 账本哈希链写入必须与记录落库同事务，否则链会断裂
- **不得引入任何数据库破坏性回退** —— 升版必须在 `data/db/MigrationPlan.kt` 登记真实迁移（缺一级就报错），不许用「重建数据库并清空表」兜底
- 导出文件若加密走 AES/GCM；密钥由用户口令派生，不硬编码

## 已知坑

- **`gradlew.bat tasks` 曾失败（已修好）**：AGP 的 Compose Preview 任务需要单元测试资源。`app/build.gradle.kts` 里两处都已配好，缺一不可：
  1. `testOptions.unitTests.isIncludeAndroidResources = true`（解决 debug 变体）
  2. `androidComponents { beforeVariants { variant -> (variant as com.android.build.api.variant.HasUnitTestBuilder).enableUnitTest = true } }`（解决 release 变体）
     —— 注意必须转成 `HasUnitTestBuilder`，直接写 `variant.enableUnitTest` 或转 `ApplicationVariantBuilder` 都编译不过
- **schema 2 的迁移语句必须与 Room 导出的 schema 逐字一致**：`app/schemas/com.binbin.seedtime.data.db.SeedTimeDatabase/2.json` 里的 `createSql` 就是迁移里 `CREATE TABLE` 的模板（列顺序、NOT NULL、默认值、索引名）。改错任何一个字，Room 会在打开数据库时因版本校验失败而崩，真机一装新版本就能看到
- **构建报错可能对不上你眼前的源码**：若报错指向的 import 明明就在文件里，先怀疑编译器读到的不是当前磁盘内容（例如文件正被外部程序改写、Kotlin 守护进程持有旧快照）。此时 `gradlew.bat --stop`、结束残留的 `kotlin-compiler-embeddable` 进程，再执行 `compileDebugKotlin --rerun-tasks` 强制全量重编确认——不要据此断言代码有错而急着改源码
- **数据库升级只走迁移计划**：`data/db/MigrationPlan.kt` 是「版本区间 → 迁移步骤」的唯一事实源，`SeedTimeDatabase` 只按它注册真实迁移，**构建路径里没有任何破坏性回退分支**（Room 的 `fallbackToDestructiveMigration` 一族一律不许出现）。缺一级迁移时数据库会明确打不开——这是刻意的：报错能修，静默清空用户账本修不回来。`MigrationPlanTest` 盯的就是这条线
- 根目录 `build-log-*.txt` 是历史构建日志，已从工作区删除（`.gitignore` 仍保留该规则）；**不要**拿旧日志判断当前构建状态

## 协作约定

- 从主干 `main` 切分支，不直接推主干
- 提交信息用简洁英文，遵循 conventional commits（`feat:` / `fix:` / `docs:` / `refactor:`）
- 业务规则变更先在 `domain/` 落纯逻辑 + 单测，再由 `ui/` 或 `service/` 消费
- 改动涉及权限、导出格式、哈希链、加密算法时，同步更新 `AndroidManifest.xml` 顶部注释与本文件对应条目

## Agent skills

### Issue tracker

Issues 与规格存放在 GitHub Issues（`gh` CLI）。见 `docs/agents/issue-tracker.md`。

### Triage labels

五个 canonical triage 角色沿用默认标签名（`needs-triage` / `needs-info` / `ready-for-agent` / `ready-for-human` / `wontfix`）。见 `docs/agents/triage-labels.md`。

### Domain docs

单上下文布局：根目录 `GLOSSARY.md` + `docs/adr/`。见 `docs/agents/domain.md`。
