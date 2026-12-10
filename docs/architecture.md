# 种时光（SeedTime）架构说明

> 面向维护者。产品决策以 Plan 为唯一权威；本文只解释「代码是怎么组织的、为什么这么切」。

## 1. 分层

```
app/src/main/java/com/binbin/seedtime/
├── MainActivity.kt          唯一 Activity 入口（Compose 单 Activity）
├── SeedTimeApp.kt           Application：通知渠道 + 提醒周期任务 + 更新检查注册
├── audio/WhiteNoisePlayer   白噪音播放（预制素材优先，程序合成兜底）
├── data/
│   ├── db/                  Room 实体 / DAO / 哈希链 / 数据库单例
│   ├── repo/                仓库层（科目、会话、D-Day、成就、设置、检查更新）
│   └── export/              JSON / CSV 导出、JSON 导入
├── di/ServiceLocator.kt     手写依赖容器（不引 Hilt/Koin）
├── domain/                  纯 Kotlin 逻辑，零 Android 依赖 → 可 JVM 单测
│   ├── timer/               番茄状态机（含暂停态）+ 时钟风控
│   ├── stats/               账本聚合（日/周/月、科目占比、连击、24 小时时段分布）
│   ├── task/                任务状态流转、子任务向上传播、收集箱转任务、重复任务展开
│   ├── review/              每周回顾汇总与 Markdown 报告渲染
│   ├── goal/                日 / 周 / 月时长目标的达标与差额
│   ├── lock/                白名单判定、紧急退出配额、锁机前置条件、定时锁机窗口
│   ├── remind/              五类提醒决策
│   ├── achieve/             成就规则
│   ├── update/              版本号比较 + GitHub Release JSON 解析（纯 Kotlin）
│   └── quote/               锁机励志语库
├── service/
│   ├── FocusTimerService    前台服务，计时状态唯一事实源（含暂停 / 恢复）
│   ├── LockAccessibility…   无障碍拦截执行者
│   ├── LockAdminReceiver    设备管理员（极限档防卸载）
│   ├── BootReceiver         重启后恢复锁机会话
│   ├── lock/                定时锁机周期检查（ScheduledLockWorker）
│   ├── reminder/            WorkManager 周期提醒（含每周回顾提醒）
│   ├── update/              WorkManager 每日检查更新（仅开关打开时存在）
│   └── achievement/         成就同步与解锁通知
├── ui/                      Compose 界面（只读状态，不写业务）
└── util/                    PBKDF2 / PIN 哈希
```

### 关键划分原则

1. **domain 层不 import android.***：所有判断逻辑（状态机、聚合、规则、配额、时钟风控）都是纯函数，才能在 `app/src/test` 里以 JVM 单测覆盖。这是本项目测试策略的地基。
2. **Service 是唯一的状态写入方**：`TimerState` 由 `FocusTimerService` 持有（状态变量放在 companion，UI 冷启动也能读到 IDLE），界面只 `collectAsState` + 发 Intent 命令。
3. **页面不接触 NavController**：所有导航接线集中在 `ui/nav/SeedTimeNavHost.kt`，页面签名统一 `XxxScreen(onBack: () -> Unit)`。
4. **一个 Activity**：`MainActivity`（主页签）与 `LockActivity`（独立 task、全屏锁屏专注页：锁机模式 / 展示模式两种，见 ADR-0004）。

## 2. 数据流

```
用户点「开始专注」
        │  Intent(ACTION_START)
        ▼
FocusTimerService ──► TimerEngine（纯逻辑，elapsedRealtime 基准）
        │                    │
        │                    ▼
        │             MutableStateFlow<TimerState>（companion）
        │                    │
        │        ┌───────────┴────────────┐
        │        ▼                        ▼
        │   HomeScreen / LockActivity     FocusTimerService.tick
        │                                 ├─ 到点 → 落库（哈希链事务）
        │                                 ├─ 违规 → ViolationEntity
        │                                 └─ 锁机 → LockAccessibilityService
        ▼
SettingsRepository(DataStore)   Room(sessions/subjects/ddays/achievements/violations)
        │                                    │
        ▼                                    ▼
ReminderWorker（30 分钟周期）        StatsAggregator → 账本页 / 成就页
```

## 3. 计时为什么用单调时钟

- 基准是 `SystemClock.elapsedRealtime()`，用户改系统时间不会影响倒计时（在本次进程内）。
- 墙钟只用于两条记录：落库的 `startedAt`，以及重启恢复。
- `ClockGuard` 在 tick 中比较「墙钟增量 vs 单调时钟增量」，偏差超过 30 秒即把状态标记为 `degraded`（UI 提示「检测到系统时间被修改」）。**这是风控提示，不是安全边界。**

### 「一键时长」只作用于第一轮

首页的 25/45/60（或自定义）只决定**本次第一轮**专注的长度；休息结束进入下一轮时，长度回到设置里的「专注时长」。这是有意的：一键是「现在就想开始 45 分钟」，而番茄循环的节奏应该由配置决定。

第一轮与后续轮次的边界在 `FocusTimerService` 的 tick 里：`BREAKING → FOCUSING` 时重置 `sessionStartedWall`（新一轮开始时间）并清空 `pendingViolations`（上一轮的违规已落库）。否则第二轮会把第一轮的 `startedAt` 和违规算到自己头上——这是开发期实际踩到的 bug。

### 锁机状态为什么有 `LockRuntime`

`FocusTimerService`（计时）与 `LockAccessibilityService`（拦截）是两个独立绑定的服务，谁先起来都不一定：用户可能刚授权无障碍，或者服务被系统杀掉后重建。如果只在「专注开始那一刻」把 `lockActive` 推给无障碍服务实例，实例还没连上就会丢锁。

所以锁定状态放在进程级单例 `LockRuntime`（`@Volatile`），拦截侧**每次事件时直接读**：推模式换成读模式，天然自愈。进程被杀后状态归零，由 `BootReceiver` 从持久化的锁机会话恢复。

> 这条是模拟器 E2E 时发现的：拦机完全没生效，日志显示无障碍服务当时尚未连接。

## 4. 账本防篡改（哈希链）

- 每条 `sessions` 行带 `prevHash` + `hash`，`hash = SHA256(canonical(字段串) + "|" + prevHash)`，链首 `prevHash = GENESIS`。
- 写入与取链尾必须在同一事务（`SessionDao.appendWithChain`，`@Transaction`）。
- 启动/账本页会 `verifyChain()`，返回第一处断裂下标；界面文案「账本完整 / 账本异常，第 N 条起对不上」。
- 边界：本地库终究可以被有 root 的工具改写并重算全链，本机制是**检测**不是**阻止**。

## 5. 依赖注入

`ServiceLocator` 是手写单例容器（`@Volatile` + `synchronized`）。原因：这是自用侧载应用，Hilt 会带来注解处理器、构建时间与版本耦合风险，收益不成比例。

## 6. 测试

```powershell
$env:JAVA_HOME='D:\develop\Java\jdk-25'; .\gradlew.bat testDebugUnitTest --no-daemon --console=plain
```

当前 193 个 JVM 用例，覆盖：

| 目标 | 文件 |
|---|---|
| PBKDF2-HMAC-SHA256 标准向量、PIN 哈希 | `util/Pbkdf2Test` |
| 番茄状态机（含长休轮次、暂停 / 恢复） | `domain/timer/TimerEngineTest` |
| 时钟风控与重启恢复 | `domain/timer/ClockGuardTest` |
| 账本聚合、日切、连击、跨夏令时、24 小时时段分布 | `domain/stats/StatsAggregatorTest`、`HourlyDistributionTest` |
| 哈希链正常 / 篡改 / 断链 / 补录的插入序语义 | `data/db/HashChainTest`、`BackfillChainTest` |
| 显式迁移计划护栏（缺一级就红） | `data/db/MigrationPlanTest` |
| 导出 JSON / CSV 往返（含 v1 与 v2 兼容） | `data/export/DataExporterTest` |
| 任务状态流转、子任务向上传播、项目进度、归属校验 | `domain/task/TaskRulesTest` |
| 重复任务展开（注入今天、跨月、跨时区） | `domain/task/RepeatExpanderTest` |
| 收集箱转任务的原子性 | `domain/task/InboxConversionTest` |
| 每周回顾汇总与报告数字 | `domain/review/WeeklyReviewRulesTest` |
| 时长目标达标与差额 | `domain/goal/GoalRulesTest` |
| 锁机前置条件（PIN + 配额下限 1）、定时锁机窗口 | `domain/lock/LockPrerequisitesTest`、`ScheduledLockWindowTest` |
| 提醒决策、静音时段 | `domain/remind/ReminderRulesTest` |
| 成就进度与解锁 | `domain/achieve/AchievementRulesTest` |
| 白名单判定、退出配额、违规后果 | `domain/lock/LockPolicyTest` |
| 主题与图表色板的对比度 | `ui/theme/ThemePaletteTest` |
| 版本号比较、GitHub Release JSON 解析 | `domain/update/VersionRulesTest`、`ReleasePayloadTest` |

AES-GCM 加密导出未进 JVM 单测（`javax.crypto` 在单测里是 android.jar 的空壳），由真机验收脚本覆盖。

单测已经真实报出一个生产缺陷，保留这件事作为提醒：`Pbkdf2.hexToBytes` 曾用 `Char.digitToIntOrNull()`（默认十进制）解析十六进制，
`a–f` 全部静默变成 0，导致盐 / IV 解码错误。现改用 `Character.digit(c, 16)`，由 `十六进制编解码往返` 用例守住。

## 8. 界面结构

```
SeedTimeNavHost（Scaffold + 底部导航）
├─ 首页 HomeScreen ──► 科目 / 目标 / 锁机配置          （一个字没改，一键专注原样保留）
├─ 账本 StatsScreen（日/周/月 + 科目环 + 时段分布 + 目标 + 补录 + 最近记录 + 链完整性）
├─ 任务 TasksScreen ──► 收集箱 / 项目 / 每周回顾
├─ 成就 AchievementScreen
└─ 设置 SettingsScreen ──► 锁机配置（含定时锁机）/ 白名单（可搜索）/ 权限引导
```

- 任务页是 v2 新增的第五个页签；收集箱、项目、每周回顾是它的**二级页**，
  底部栏不会随功能堆叠越变越长（ADR-0002 的界面纪律）。
- 页面不知道 `NavController` 的存在，接线全部在 `ui/nav/SeedTimeNavHost.kt`。
- `Scaffold` 只把**底部**内边距传给页面；顶部由各页面的 `statusBarsPadding()` 负责，
  两边都加会出现双重留白（E2E 时实际看到过，已修）。
- 导出 / 导入 / 回顾报告都走 SAF（`CreateDocument` / `OpenDocument`）+ `contentResolver`，不申请存储权限。
- 设置页末尾是「版本」区块：一行检查更新（副标题承载状态：未检查 / 检查中 / 已是最新 / 发现新版本 / 失败）、一个「每天自动检查」开关；页脚只留一句新口径文案 + 版本号。

## 7b. v2 新增的运行时机制

**暂停。** 计时状态机从三态变四态：`IDLE → FOCUSING ↔ PAUSED → BREAKING → IDLE`。
暂停时冻结剩余时间与已用时间；恢复时把单调时钟锚点后移暂停的毫秒量，
因此暂停时长不会进入账本，锁机也不解除（暂停不等于放弃，不触发违规）。
本次专注结束会把 `pauseCount` 一并落库，首页休息态与账本记录都会显示。

**补录。** `SessionRepository.recordBackfill` 以插入顺序把记录接到链尾，
业务时间（`startedAt`）可以落在过去，`source = BACKFILL`。链保证插入序而非时间序，
详见 `docs/data-format.md`。

**定时锁机。** `ScheduledLockWorker` 每 15 分钟检查一次当前是否落在每日窗口内
（`domain/lock/ScheduledLockWindow`，支持跨零点），落在窗口内就复用既有锁机流程：
写 `LockRuntime` + 推白名单给无障碍服务 + 常驻通知 + 尽力拉起 `LockActivity`。不申请精确闹钟权限，界面如实标注「最晚可能晚 15 分钟生效」。

**重复任务。** 模板行（`isTemplate = true`，`repeatRule = DAILY`）由 `RepeatExpander`
在应用启动与打开任务页时展开成当天实例；`(templateId, instanceDay)` 上有唯一索引，展开幂等。
模板永远保持未完成，实例完成不回写模板。

**迁移。** schema 从 1 升到 2，迁移语句全部登记在 `data/db/MigrationPlan.kt`，
没有「缺迁移就重建」的兜底。`MigrationPlanTest` 断言每一级都登记了真实迁移。

## 9. 已知取舍

- **通知栏**：不遮挡、不隐藏他人通知（Plan 阶段用户主动决定不做）。
- **防强制结束**：消费级 Android 无 API，做不到；`BootReceiver` 只在重启/换包后恢复。
- **白噪音**：预制素材优先——res/raw 下三条 mp3（雨声 / 图书馆 / 空灵，合计约 490KB），素材在制作阶段做过首尾等功率交叉淡化，循环点无缝；素材缺失或解码失败时回退程序合成。素材由 `tools/generate_ambience.py` 离线生成 + ffmpeg 处理，可重跑。

## 10. 检查更新（唯一的网络边界）

```
设置页点「检查更新」                          WorkManager（每天一次，默认关）
        │                                              │
        └──────────────► data/repo/UpdateRepository.check() ◄───┘
                                    │
                     GET https://api.github.com/repos/wangpanbin/SeedTime/releases/latest
                                    │  8s 连接/读取超时；带 User-Agent + Accept
                                    ▼
                     domain/update/ReleaseParser.parse(json)
                                    │
                     domain/update/VersionRules.compare(最新, 本地 versionName)
                                    │
              ┌─────────────────────┼──────────────────────┐
          UpToDate              Available                 Failed
        （只改副标题）      （弹窗 + 去下载）      （弹窗 + 打开 Releases 页）
```

- **分层与其它功能完全一致**：解析与比较在 `domain/`（纯 Kotlin，JVM 可测），HTTP 在 `data/repo/`（`HttpURLConnection`，不引 OkHttp），界面在 `ui/settings/`，周期任务在 `service/update/`。
- **只读不写**：仓库层不缓存远端数据，只回一个 `UpdateResult`；「上次检查时间」写 DataStore（`update_auto_check` / `last_update_check_at`）。
- **不自己安装**：`Available` 只把 `browser_download_url` 交给系统浏览器，因此不需要 `REQUEST_INSTALL_PACKAGES` 与 FileProvider。
- **失败不重试**：Worker 永远返回 `success`，网络异常一律收敛为「检查失败」；否则 WorkManager 的重试退避会在断网时反复唤醒。
- 版本号比较规则必须与构建脚本一致：`domain/update/VersionRules.code` 与 `app/build.gradle.kts` 的 `major*10000+minor*100+patch` 同源（`VersionRulesTest` 锁定）。
