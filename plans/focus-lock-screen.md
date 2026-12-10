# 锁屏专注模式（Lock-screen focus display）

> 状态：**已完成问询（5 轮，19 个决策），待评审**。

## Context

原型图给出一个「深色半透明 + 薄荷绿进度环 + 大号倒计时 + 鼓励语气泡 + 底部『专注进行中 · 请勿打扰』」的锁屏画面，
目标：手机熄屏/锁屏状态下能直观看到剩余学习时间、进度与鼓励语，并新增「锁屏显示开关」「鼓励语轮换」「专注完成提醒」「防误触」四项。

三条硬事实决定了落地方案：

1. **这个页面已经存在。** `ui/lockui/LockActivity.kt` 已经是盖在 keyguard 上的全屏页（`showOnLockScreen` + `setShowWhenLocked` + `setTurnScreenOn` + 深色 + 大号倒计时 + 励志语 + PIN 紧急退出），
   只是**只在锁机开启时**被 `FocusTimerService.activateLock()` 拉起，且视觉是纯文本竖排，没有环/气泡/胶囊。
2. **真·AOD 第三方做不到**，而且现状自相矛盾：`LockActivity` 带 `FLAG_KEEP_SCREEN_ON`，专注期间屏幕根本不会熄，「熄屏后仍可见」永远不会发生。
3. **锁屏/AOD 上唯一能真的显示我们内容的合法通道是 Android 16 Live Update**（`Notification.ProgressStyle`，API 36 + `POST_PROMOTED_NOTIFICATIONS`，被提升后在锁屏与 AOD 上整条展开）。
   它禁止自定义 `RemoteViews`、只支持线性进度 → **圆形进度环只能活在我们自己的 Activity 里**。

## 已定决策（问询结论）

| # | 决策 | 结论 |
| --- | --- | --- |
| 1 | 载体 | **就地重做 `LockActivity`**，不新增 Activity |
| 2 | 模式 | 一个 Activity 两种模式：`锁机模式`（阻断 + PIN 退出，锁机开着必然出现）与 `展示模式`（不阻断，由新开关控制） |
| 3 | 展示模式脱身 | **解锁自动收起**（`ACTION_USER_PRESENT`）+ 返回键 / 上滑 / 顶部下滑随时收起 |
| 4 | 熄屏策略 | 新增「专注时保持屏幕常亮」开关，**默认开**（保持现有锁机行为不变） |
| 5 | 锁屏显示开关 | 新增「锁屏专注显示」，**默认关**，放设置「番茄」分区 |
| 6 | 通知 | **升级为 Live Update + 低版本兜底**；不加任何动作按钮；点击仍打开首页 |
| 7 | 鼓励语 | **气泡取代现有随机励志语**，复用现有 `quoteEnabled` 开关，按进度分四段 |
| 8 | 环形方向 | **满环递减**（环长 = 剩余比例） |
| 9 | 环色 | **跟随当前色组 `Accent`**（生长绿即原型薄荷绿），不新增固定色 |
| 10 | 底色 | **近黑极暗柔光底**（常亮省电 + 防烧屏），不再用 `.lightBackdrop()` |
| 11 | 大时钟 | **自绘**（等宽数字），接受与状态栏小时间并存 |
| 12 | 完成提醒 | **新渠道 + 声音 + 震动**，尊重现有静音窗口 |
| 13 | 安全标注 | 三行「约束/服务不可用」**锁机保留、展示隐藏** |
| 14 | 休息/暂停 | **复用同一页**（环与文案按各自比例重算） |
| 15 | 再入口 | **复用首页「返回锁机」按钮**，展示模式下文案改「锁屏专注」 |
| 16 | 收起提示 | 展示模式底部极淡「上滑收起」一行；锁机模式不显示 |
| 17 | 拉起时机 | **每次亮屏尽力拉起**（`SCREEN_ON` + keyguard 判定），失败只记日志 |
| 18 | 文档 | Manifest 注释 + AGENTS.md + `docs/locking-capability.md` + `manual-acceptance.md` / `acceptance-liquid-glass.md` 全改 |
| 19 | 语料位置 | 鼓励语料留在 `domain/quote/`（AGENTS.md 已明确它是「语料而非标签」的合法例外），阶段枚举由 domain 产出 |

## Approach

### A. 设置（两个新开关）

`SettingsRepository` 新增两个 bool key：

- `LOCK_SCREEN_FOCUS`（`lock_screen_focus`，默认 `false`）：展示模式是否启用
- `KEEP_SCREEN_ON_FOCUS`（`keep_screen_on_focus`，默认 `true`）：专注期间是否 `FLAG_KEEP_SCREEN_ON`

**必须同步登记到 `boolKeys` 类型表**——`snapshot()` / `restore()` 是按 5 张类型表回写的，漏登记 = 导出/导入静默丢值。
再加 `flow` + `setXxx()` + `suspend currentXxx()`（服务侧读取，照 `currentLockEnabled()` 的形态）。
UI 放在 `SettingsScreen` 的「番茄」`SectionCard` 里（两个 `SettingRow` + `Switch`），不放进锁机配置页。

### B. 锁屏页重构（核心）

`ui/lockui/` 内新增组件文件，`LockActivity` 只留窗口/生命周期：

1. **模式推导**（不新增 intent extra，避免状态不一致）：
   `lockMode = timer.lockActive || LockRuntime.active || scheduledEngaged`；否则 `displayMode`。
2. **近黑底**：新增 `ui/components/glass/LockScreenBackdrop.kt` 的 `Modifier.lockScreenBackdrop()`
   —— `drawRect(锁屏底常量)` + 复用 `LocalLiquid.current.field.blobs` 以 **α ≤ 0.06** 重绘柔光（不改 `Glass.kt` 的合成数据，护栏不受影响）。
   锁屏底常量（近黑）同时加进 `ui/theme/Glass.kt`（纯 Kotlin），供 `GlassContrastTest` 断言，保证「画的」与「测的」是同一个值。
3. **自绘大时钟**：`HH:mm` 等宽数字（`FocusedNumber`），`TextPrimary`，48–56sp；下方一行状态副行（`subjectName` / 「专注学习中…」/「休息中」/「已暂停」）。
   时间源用 `remember` 的 `LaunchedEffect` 每分钟对齐刷新（不在组合期算时间）。
4. **进度环** `FocusRing`：`Canvas` + 两段 `drawArc`（`startAngle = -90f`，`Stroke(width = 12.dp, cap = Round)`）：
   轨道 `Accent.copy(alpha = 0.18f)`，进度 `Accent`；`sweep = 360f * remainingFraction`。
   环内垂直居中：沙漏/种子图标（复用现有 `R.drawable.ic_stat_seed` 或补一个 drawable）+ `FocusedNumber` 倒计时（`displayLarge`）+「剩余时间」小字。
   环尺寸 `fillMaxWidth(0.72f) + aspectRatio(1f)`；**不加模糊/发光**（ADR-0003 决策 4 禁止模糊，用 alpha 与描边表达立体）。
5. **鼓励语气泡**：`GlassContainer(glow = false)` 圆角胶囊，两行文案（主句 + 副句），切换用 `Crossfade(MotionSpec.EMPHASIS_DURATION_MS)`（200ms，在 340ms 硬上限内）。
6. **底部状态胶囊**：`GlassContainer(glow = false)` + 小锁图标 + 「专注进行中 · 请勿打扰」/「休息中 · 稍后继续」；
   展示模式下其下加极淡「上滑收起」（`TextTertiary`，12sp），锁机模式下改为三行约束标注 + `EscapeButton()`。
7. **手势与生命周期**：
   - 锁机模式：`BackHandler { }`（现状保留）
   - 展示模式：`BackHandler { finish() }` + `pointerInput` 竖直上滑 `finish()`
   - 展示模式自动收起：动态注册 `ACTION_USER_PRESENT`，**只在「先观察到锁屏态」之后**才响应解锁收起
     （否则用户从首页点「锁屏专注」进来时屏幕本来就没锁，会立刻被收起——状态机用 `remember { mutableStateOf(false) }` 记 `sawLocked`）
   - `FLAG_KEEP_SCREEN_ON` 改成由 `keepScreenOn` 设置决定（读一次即可，页面生命周期短）
8. **降级提示**保留（`timer.degraded`）。

### C. 服务（拉起时机 + 通知 + 完成提醒）

`FocusTimerService`：

1. `onCreate` 多读两个设置：`lockScreenDisplayEnabled`、`keepScreenOn`（照 `lockEnabledInSettings` 的既有套路，读一次存字段）。
2. `maybeLaunchLockScreen()` 取代 `launchLockActivity()`：锁机模式必拉起；展示模式仅当开关打开。`runCatching` 不变（BAL 失败不阻断锁机）。
3. **动态注册 `ACTION_SCREEN_ON`**（在 `onCreate` 注册、`onDestroy` 反注册）：
   亮屏时若 `state.running` 且（锁机模式 或 展示开关开）→ `startActivity`，`runCatching` + `Log.w`。
   **BAL 阶梯（如实写进文档）**：无障碍服务在线时系统视该应用为「已被系统绑定的服务」，拉起义成功率显著更高；展示模式未开无障碍时大概率被拦，只记日志。
4. **通知升级**：
   - `SDK_INT >= 36`：用 **platform** `Notification.Builder` + `Notification.ProgressStyle().setProgress(percent).setProgressSegments(listOf(Segment(100)))`
     + `setShortCriticalText(剩余分钟，≤7 字符，暂停时「已暂停」)` + `addExtras(Bundle().putBoolean("android.requestPromotedOngoing", true))`；
     若编译期 `setRequestPromotedOngoing` 可用（API 36.1+）则优先用它。
     ⚠️ 不得用 `RemoteViews`、不得 `setColorized`、渠道不得 `IMPORTANCE_MIN`（当前 `timer` 是 `IMPORTANCE_LOW`，合规）。
   - `SDK_INT < 36`：现有 `NotificationCompat.Builder` + `setProgress(100, percent, false)` + 文案「剩 18:42」。
   - 两条路共用 `contentIntent`（`MainActivity`）、`setOngoing(true)`、`setOnlyAlertOnce(true)`。
   - **节流**：现在 `updateNotification()` 每 500ms 重建一次；改为「剩余秒数 / phase / paused 三元组变化时才重建」，即最多 1 次/秒。
5. **完成提醒**：在 `FOCUSING → BREAKING` 分支里，除 `persistSession` / `releaseLock` 外新增 `notifyFocusDone(prev)`：
   渠道 `focus_done`（`IMPORTANCE_DEFAULT` + 震动 + 默认提示音），通知 id `1002`，文案「专注完成 / 已专注 25 分钟，休息 5 分钟」；
   若落在现有静音窗口（`QUIET_ENABLED` + `QUIET_START/END`）内则 `setSilent(true)` 并去掉震动。
6. `NotificationChannels.ensure()` 里注册新渠道 + 两条 strings。

### D. domain 纯逻辑（先写单测）

- `domain/timer/RingProgress.kt`：`fun remainingFraction(remaining: Long, planned: Long): Float`（clamp 0..1，`planned <= 0` 返回 0f）
- `domain/quote/EncouragementRules.kt`：`enum class EncourageStage { PAUSED, REST, OPENING, STEADY, PUSH, FINAL_MINUTE }`
  + `fun stageOf(phase: TimerPhase, paused: Boolean, elapsedFraction: Float, remainingMillis: Long): EncourageStage`
  优先级：暂停 > 休息 > 最后一分钟（`remainingMillis ≤ 60_000` 且非休息）> 按 `elapsedFraction` 三段（<0.15 开局 / <0.6 稳步 / 其余冲刺）
- `domain/quote/Quotes.kt` 扩展：`fun of(stage: EncourageStage): Pair<String, String>`（**按 stage 取固定一条**，不随机——保证同一段内不闪字，跨 session 仍可多样）

### E. 首页入口

`ui/home/HomeScreen.kt` 计时中那一行按钮：把「返回锁机」的显示条件改为 `lockEngaged || (running && lockScreenDisplayEnabled)`，
文案 `if (lockEngaged) R.string.home_back_to_lock else R.string.home_open_lock_screen`，点击照现有做法 `startActivity(LockActivity, NEW_TASK|SINGLE_TOP|CLEAR_TOP)`。

## Files to modify

| 文件 | 改动 |
| --- | --- |
| `app/src/main/java/com/binbin/seedtime/data/repo/SettingsRepository.kt` | 2 个新 key + flow/setter/suspend 读 + **登记 `boolKeys`** |
| `app/src/main/java/com/binbin/seedtime/ui/lockui/LockActivity.kt` | 大改：模式推导、手势、时钟、环、气泡、胶囊、常亮开关、解锁收起 |
| `app/src/main/java/com/binbin/seedtime/ui/lockui/FocusLockScreen.kt`（新） | 页面主体 Compose（从 Activity 里拆出来） |
| `app/src/main/java/com/binbin/seedtime/ui/lockui/FocusRing.kt`（新） | 进度环 Canvas 组件 |
| `app/src/main/java/com/binbin/seedtime/ui/components/glass/LockScreenBackdrop.kt`（新） | `Modifier.lockScreenBackdrop()` |
| `app/src/main/java/com/binbin/seedtime/ui/theme/Glass.kt` | 新增「锁屏近黑底」常量（纯 Kotlin，供绘制与单测共用） |
| `app/src/main/java/com/binbin/seedtime/service/FocusTimerService.kt` | 拉起策略、SCREEN_ON 注册、通知升级 + 节流、完成提醒 |
| `app/src/main/java/com/binbin/seedtime/service/NotificationChannels.kt` | 新渠道 `focus_done` |
| `app/src/main/java/com/binbin/seedtime/service/reminder/ReminderWorker.kt` | 复用其静音窗口判定（抽成可共用的小函数，不复制逻辑） |
| `app/src/main/java/com/binbin/seedtime/domain/timer/RingProgress.kt`（新） | 剩余比例纯函数 |
| `app/src/main/java/com/binbin/seedtime/domain/quote/EncouragementRules.kt`（新） | 阶段枚举 + 判定 |
| `app/src/main/java/com/binbin/seedtime/domain/quote/Quotes.kt` | 加 `of(stage)`，保留 `random()` |
| `app/src/main/java/com/binbin/seedtime/ui/settings/SettingsScreen.kt` | 番茄分区两个新开关 |
| `app/src/main/java/com/binbin/seedtime/ui/home/HomeScreen.kt` | 「返回锁机」→「锁屏专注」入口 |
| `app/src/main/AndroidManifest.xml` | `POST_PROMOTED_NOTIFICATIONS` + 顶部注释登记 |
| `app/src/main/res/values/strings.xml` | 约 12 条新文案 |
| `app/src/test/.../EncouragementRulesTest.kt`、`RingProgressTest.kt`（新） | JVM 单测 |
| `app/src/test/.../ui/theme/GlassContrastTest.kt` | 近黑底上新色值断言（8 套色组） |
| `AGENTS.md`、`docs/locking-capability.md`、`docs/manual-acceptance.md`、`docs/acceptance-liquid-glass.md` | 能力边界 + 真机验收项 |
| `docs/adr/0004-lock-screen-focus.md`（建议新增） | 记录「近黑底 / 自绘时钟 / Live Update / 展示模式退出」四个偏离 ADR-0003 的决策 |

## Reuse

| 需求 | 复用 | 位置 |
| --- | --- | --- |
| 盖锁屏 + 深色 + 收起 | `LockActivity` 现有窗口逻辑、`finishCurrent()`、`currentRef` | `ui/lockui/LockActivity.kt` |
| 圆环绘制范式（轨道 + 圆头进度弧） | `drawArc` 用法 | `ui/stats/SubjectDonut.kt:122,145` |
| 等宽数字 + 合焦 | `FocusedNumber` | `ui/components/Common.kt` |
| 玻璃胶囊 | `GlassContainer(glow = false)` | `ui/components/glass/GlassContainer.kt` |
| 柔光场数据 | `LocalLiquid.current.field.blobs` | `ui/theme/Glass.kt`、`LightBackdrop.kt` |
| 计时状态 | `FocusTimerService.state`（`planned/remaining/elapsed/paused/phase/subjectName/degraded`） | `domain/timer/TimerEngine.kt:13` |
| 动效时长 | `MotionSpec.EMPHASIS_DURATION_MS` / `EMPHASIS_HARD_CAP_MS` | `ui/motion/MotionSpec.kt` |
| 静音窗口判定 | `ReminderWorker` 现有实现 | `service/reminder/ReminderWorker.kt` |
| 锁机配置页的励志语开关 | `quoteEnabled`（文案不改，语义升级为「鼓励语」） | `ui/settings/SettingsScreen.kt:491`、`ui/lockconfig/LockConfigScreen.kt:315` |

## Steps

- [x] 1. `RingProgress` + `EncouragementRules` + `Quotes.of(stage)`（纯 Kotlin），配 `RingProgressTest` / `EncouragementRulesTest`（边界：planned=0、fraction 越界、最后一分钟、休息、暂停）
- [x] 2. `SettingsRepository` 两个新 key，登记 `boolKeys`；设置页「番茄」分区两个开关 + strings
- [x] 3. `Glass.kt` 加锁屏近黑底常量；`GlassContrastTest` 补断言（正文 7:1 / 弱化 4.5:1 / 图形 3:1，8 套色组）
- [x] 4. `LockScreenBackdrop.kt`：近黑底 + α≤0.06 柔光
- [x] 5. `FocusRing.kt`：满环递减 + 圆头端点 + 环内居中内容槽
- [x] 6. `FocusLockScreen.kt`：大时钟 / 副行 / 环 / 鼓励气泡 / 状态胶囊 / 降级提示 / 展示模式「上滑收起」
- [x] 7. `LockActivity` 改造：模式推导、`keepScreenOn` 开关、展示模式返回/上滑/解锁收起（`sawLocked` 状态机）、锁机模式保留 `BackHandler{}` + 三行标注 + `EscapeButton`
- [x] 8. `FocusTimerService`：`maybeLaunchLockScreen()`、`SCREEN_ON` 动态注册、通知两条路 + 节流
- [x] 9. 完成提醒：`focus_done` 渠道 + `notifyFocusDone` + 静音窗口抑制
- [x] 10. Manifest 加 `POST_PROMOTED_NOTIFICATIONS` + 顶部注释
- [x] 11. 首页「返回锁机 → 锁屏专注」入口
- [x] 12. 文档四份（+ 建议 ADR-0004）
- [x] 13. `assembleDebug` + `testDebugUnitTest` + `lintDebug` 全绿

## Verification

**自动**
- `.\gradlew.bat testDebugUnitTest`（新增 2 个测试类；`GlassContrastTest` / `ThemePaletteTest` / `MotionSpecTest` 不得回归）
- `.\gradlew.bat lintDebug`（0 error；新权限与新常量不得引入新警告类别）
- `.\gradlew.bat assembleDebug`

**真机（写进 `docs/manual-acceptance.md`）**
1. 展示模式 × 常亮开/关：开始专注 → 锁屏页出现 → 按压电源 → 亮屏 → 页面回来（拉起失败则记录机型与日志）
2. 解锁（指纹）后自动收起，前台回到解锁前在用的 App
3. 展示模式上滑 / 返回键收起；首页「锁屏专注」按钮能再次打开
4. 锁机模式：三行约束标注仍在、`EscapeButton` PIN + 配额仍生效、返回键仍被吞
5. 环：25:00 满环 → 逐分钟可见变短 → 到点归零；休息段环按休息比例重算
6. 鼓励语：跨越 15% / 60% / 最后一分钟时各换一次，切换 ≤200ms、不闪字
7. 通知：Android 16 QPR1+ 上看锁屏是否整条展开 + 状态栏 chip（**本机若无 36.1 设备，此项只能靠 `hasPromotableCharacteristics()` / `canPostPromotedNotifications()` 日志确认，如实记录**）；低版本看线性进度与「剩 mm:ss」
8. 完成提醒：自然到点出声 + 震动；静音窗口内静默；通知渠道可单独关闭
9. 暂停：环冻结、文案「已暂停」、chip 变「已暂停」；恢复后继续
10. `docs/acceptance-liquid-glass.md` 补「锁屏页近黑底 + 暗环境下观感」主观项

## 已知风险

- **Live Update 提升需要 API 36.1+ 设备**：本机/CI 都无法验证，只能靠日志与系统文档；若用户设备是 Android 16.0，则退化为普通进度通知（不崩、无 chip）。
- **`NotificationCompat.ProgressStyle` 与 platform `Notification.ProgressStyle` 不可混用**：Project 用 core-ktx 1.17.0，两条路要各自成套（platform Builder ↔ platform Style）。
- **BAL 拉起不保证**：展示模式未开无障碍时可能被系统拦；这是平台限制，文档必须如实写「尽力而为」，不能承诺「熄屏即可见」。
- **`FLAG_KEEP_SCREEN_ON` 默认开 = 耗电 + OLED 烧屏**：静态元素（大时钟、底胶囊）建议加极缓慢的整体位移或降低亮度对比；至少在 `acceptance-liquid-glass.md` 记一条主观观察项。
- **展示模式「解锁自动收起」的 `sawLocked` 状态机**：写错会导致页面一进去就消失（用户从首页进入时本来没锁屏）。这是本方案最容易出 bug 的一处，必须真机验。
- **重启恢复**：`BootReceiver` 只在存在锁机会话锚点时恢复，展示模式结束后不恢复计时（沿现状，文档记为已知边界）。
- **`Quotes.kt` 存中文语料**：这是 AGENTS.md 里点名的合法例外（语料而非标签），新增语料照此惯例，不要搬进 `strings.xml`，否则与「不写死中文」的护栏纠缠。
