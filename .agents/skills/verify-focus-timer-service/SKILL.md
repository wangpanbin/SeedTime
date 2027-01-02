---
name: verify-focus-timer-service
description: 跑 SeedTime 计时服务编排的 TLA+ 模型检查（锁机生命周期 + 账本落库）。改动触及 FocusTimerService.kt、LockRuntime.kt、LockAccessibilityService.kt、ScheduledLockWorker.kt、BootReceiver.kt、EscapeDialog.kt、TimerEngine.advance、设置页的锁机 / 定时锁机开关，或交付前想确认「锁机没被改坏」时使用。
---

# verify-focus-timer-service

`verification/focus-timer-service/FocusTimerService.tla` 把 `FocusTimerService` 与它周围的锁机编排（`LockRuntime`、无障碍服务、定时锁机 Worker、开机恢复、紧急退出、两个设置开关）写成了一个 TLA+ 模型：一个动作 = 一段两个挂起点之间的同步代码。TLC 枚举这些动作的所有交错，检查 8 条**护栏**（不变式）。单元测试只覆盖单个纯函数；这里查的是它们**组合起来**会不会把人锁死、把锁悄悄放掉、往账本里写错行。

**同步提交：`5379efa`**。模型描述的是这个提交上的代码。确认模型仍与代码一致后，才把它前移到新提交。

## 步骤

### 1. 改动有没有碰到覆盖代码

```sh
git diff --name-only 5379efa -- \
  app/src/main/java/com/binbin/seedtime/service/FocusTimerService.kt \
  app/src/main/java/com/binbin/seedtime/domain/timer/TimerEngine.kt \
  app/src/main/java/com/binbin/seedtime/service/LockRuntime.kt \
  app/src/main/java/com/binbin/seedtime/service/LockAccessibilityService.kt \
  app/src/main/java/com/binbin/seedtime/service/lock/ScheduledLockWorker.kt \
  app/src/main/java/com/binbin/seedtime/service/BootReceiver.kt \
  app/src/main/java/com/binbin/seedtime/service/TimeChangeReceiver.kt \
  app/src/main/java/com/binbin/seedtime/ui/lock/EscapeDialog.kt \
  app/src/main/java/com/binbin/seedtime/ui/settings/SettingsScreen.kt \
  app/src/main/java/com/binbin/seedtime/ui/lockconfig/LockConfigScreen.kt \
  app/src/main/java/com/binbin/seedtime/ui/home/HomeScreen.kt \
  app/src/main/java/com/binbin/seedtime/ui/task/TaskUi.kt \
  app/src/main/java/com/binbin/seedtime/data/repo/SettingsRepository.kt
```

- 输出为空：直接做第 2 步，做完就结束。
- 有输出：先做第 4 步（对照覆盖记录逐段重读改动过的函数，更新模型），再做第 2 步。

完成标准：对 diff 里每一个 hunk，都能说出它对应覆盖记录里的哪一行（或明确「这一行不建模，因为……」）。

### 2. 跑检查

```sh
python verification/focus-timer-service/check.py --trace
```

首次运行会下载 TLC 1.7.4（固定 sha256）到 `build/verification/tla2tools-1.7.4/`，之后离线；Java 取 `JAVA` 环境变量，没有就取 PATH 上的 `java`（11+）。基线约 15 秒。

完成标准：命令退出，末行是「结果：与预期完全一致」或「结果：N 处与预期不符」。

### 3. 读结果

每个变体一行 `[OK ]` / `[差异]`，下面列它打破的护栏与最短反例。

- `[OK ] 基线` + 列出的反例都在「已知缺陷」表里：代码现状没变，收工。
- `!! 新反例：X`：X 不在该变体的预期集合里 → 要么代码多了一个缺陷，要么模型没跟上代码（见下一节）。
- `!! 预期会破却没破：X`：已知的缺陷突然不破了 → 代码其实已经修好（把对应修复开关加进 cfg）或者模型把它藏掉了。
- `注意：X 的反例路径缺最后一个状态`：TLC 1.7.4 广度优先偶尔少打印反例的最后一个状态，判定不受影响；最后一个动作就是路径末尾那个挂起中的落库 / 恢复动作（`AbortRowCommitted`、`BootRestores`）。需要完整状态就打开 `build/verification/out/<变体>/tlc-X.out`。

反例里的动作名就是模型动作名；对照下面的覆盖记录换成人话（例：`WindowFlips → WorkerChecks → ToggleScheduledOff` = 进入定时窗口、Worker 上了锁、用户在设置里关掉定时锁机）。

### 4. 覆盖代码变了：更新模型

对 diff 里的每个函数，按「覆盖记录」找到对应动作，把改动翻译进 `FocusTimerService.tla`：

- 新的挂起点 → 把一个动作拆成两个（看 `TickFocusCompletes` / `TickRowCommitted` / `TickPersistFinish` 是怎么拆 `persistSession` 的）。
- 新的分支或新的 `LockRuntime.setActive` / `saveLockSession` / `appendWithChain` 调用 → 加进对应动作，`UNCHANGED` 列表里去掉被改的变量（TLC 会报「not completely specified」，照着补）。
- 新的用户入口（新按钮、新广播）→ 新动作，并加进 `Next`。
- 修好了「已知缺陷」表里的某一条 → 在 `check.py` 的 `FIXES` 里找到它的修复开关，把开关名加进 `FocusTimerService.cfg` 的 `AppliedFixes`，再在表里标「已落地」。`check.py` 会自动把它从基线预期里拿掉，并继续用「去掉这个修复」的变体证明护栏仍会咬人。

然后重跑第 2 步；一致后把本文顶部的同步提交改成当前 `git rev-parse --short HEAD`，与代码同一个提交入库。

完成标准：`check.py --all` 退出码为 0（基线 + 全部修复 + 逐个去修复 + 文本变异全部与预期一致），同步提交已前移。

## 真缺陷还是建模误差

先问一句：**把反例翻译成用户操作，每一步在真机上做得到吗？**

| 看到什么 | 多半是 | 怎么确认 |
|---|---|---|
| 每一步都是用户做得到的事，最后状态里护栏确实不成立 | 真缺陷 | 按「已知缺陷」表的格式写进交付说明；别改模型让它过 |
| 反例里某一步在代码里根本走不到（守卫条件抄错、挂起点多了或少了） | 建模误差 | 重读那一段代码，改动作；改完必须重跑 `--all` |
| 反例最后一步是「挂起中的协程恢复」，而且窗口只有几毫秒 | 真缺陷但窄 | 照样报告，标注「毫秒级窗口」；见已知缺陷表的 D7 / D11 |
| 只有 `--all` 的某个「去掉修复」变体破，基线不破 | 修复之间的耦合 | 看 `FIXES` 表第二列，把新耦合的不变式加进去 |

## 覆盖记录

模型动作 ↔ 代码（路径相对 `app/src/main/java/com/binbin/seedtime/`，行号以同步提交为准）：

| 模型动作 | 代码 | 备注 |
|---|---|---|
| `StartFocus` | `service/FocusTimerService.kt` `startFocus()` 279–313；入口 `ui/home/HomeScreen.kt` 309–327、`ui/task/TaskUi.kt` 26–40 | lock 取自 `lockSetting`；服务不存在时 `onCreate` → `loadSettings()` 193–211 缓存 `cachedLock` |
| `StopSync` / `Stop` | `FocusTimerService.kt` `stopTimer()` 同步部分 485–515；入口 `HomeScreen.kt` 264–281 | IDLE 闸门、锁机中拒绝未验证请求、快照、`releaseLock()` |
| `Escape` | `ui/lock/EscapeDialog.kt` `attemptEscape()` 67–99 | `stopTimer(verifiedEscape = true)` + 解除定时锁机；中间一次 DataStore 读不单独建模 |
| `Pause` / `Resume` | `FocusTimerService.kt` `pauseTimer()` 424–430、`resumeTimer()` 433–443；`domain/timer/TimerEngine.kt` `pause()` 96、`resume()` 109 | 只动 phase |
| `ToggleLockSetting` | 设置页 `settings.setLockEnabled(...)` | 只影响下一次 `StartFocus` 的 lock 与下一个服务实例的 `cachedLock` |
| `ToggleScheduledOff` | `ui/settings/SettingsScreen.kt` 476–485、`ui/lockconfig/LockConfigScreen.kt` 245–254 | 只建「生效期间关掉」这一支 |
| `WindowFlips` | 墙钟跨过 `domain/lock/ScheduledLockWindow` 的边界 | 环境动作 |
| `Violation` | `FocusTimerService.kt` `registerViolation()` 415–419；调用方 `service/LockAccessibilityService.kt` 111、`service/TimeChangeReceiver.kt` | 不看 phase |
| `TickFocusCompletes` | `FocusTimerService.kt` `startTicking()` 377–385 进 `persistSession()` 446–477：用 `prev` 构造实体，停在 `appendWithChain` 464 | 此刻 `_state.value` 仍是 FOCUSING |
| `TickRowCommitted` | `persistSession()` 返回后：`clearLockSession()` 476 → `releaseLock()` 383 → 进 `notifyFocusDone()` 560–593 的 DataStore 读 | 协程被 cancel 则只有行入库（假设见下） |
| `TickPersistFinish` | `notifyFocusDone()` 返回 → `_state.value = next`（BREAKING）404 | |
| `TickBreakCompletes` | `startTicking()` 387–401；`TimerEngine.kt` `advance()` BREAKING 支 150–166 | `copy` 不重置 `violationCount` |
| `AbortRowCommitted` / `AbortFinish` / `StopTail` | `stopTimer()` 的协程 517–556 | `clearLockSession()` 553 与 `stopSelf()` 554 在 `!running` 时才做 |
| `ActivationResumes` | `FocusTimerService.kt` `activateLock()` 333–349 的协程体 | 跑在服务 `scope` 上，`onDestroy` 不取消 |
| `ReleaseLock` | `FocusTimerService.kt` `releaseLock()` 603–607 | 无条件 `LockRuntime.setActive(false)` |
| `WorkerChecks` | `service/lock/ScheduledLockWorker.kt` `doWork()` 27–48、`engageScheduledLock()` 51–67、`releaseScheduledLock()` 73–81 | |
| `A11yConnects` / `A11yDisconnects` | `LockAccessibilityService.kt` `onServiceConnected()` 69–78、`onDestroy()` 116–122 → `service/LockRuntime.kt` `onServiceConnected()` 37、`onServiceDisconnected()` 41–44 | 连接时不重读计时状态 |
| `ServiceDestroyed` | `FocusTimerService.kt` `onDestroy()` 751–766 | |
| `ProcessDies` | 进程被杀：内存全丢，`START_STICKY` 带 null intent 重启时 `onStartCommand` 237–248 什么都不做 | |
| `AppReopens` | 用户重开 App 看到首页空闲 | 修复开关的落点 |
| `BootExpired` / `BootRestores` | `service/BootReceiver.kt` `onReceive()` 23–60 → `dispatch(ACTION_RESTORE)` 259–264 → `startFocus(lock = true)` | `remaining` 正负由 TLC 任选 |

## 护栏与已知缺陷

护栏（`FocusTimerService.tla` 不变式；人话与 `check.py` 的 `INVARIANTS` 同源）：

| 护栏 | 一句话 | 破了之后 |
|---|---|---|
| `LockHasReason` | 拦截开着就必须有原因（专注锁机 或 定时锁机生效） | 没有专注也没有窗口，人却被拦着、停止被拒，只能杀进程 |
| `LockIsEnforced` | 锁机模式显示中且无障碍服务连着，拦截标记必须亮着（`activateLock` 协程在途的几毫秒除外） | 界面是锁机模式，切出去的 App 一个都不拦 |
| `EscapeHolds` | 窗口内紧急退出过，本段窗口内定时锁机不能再生效 | 一次退出只买到不到 15 分钟，配额照扣 |
| `OneRowPerFocus` | 一轮专注最多一条账本记录 | 同一段专注出现两次，或多一条不存在的「作废」 |
| `NoDiscardedFocus` | 开始新一轮不会顶掉正在跑的那一轮 | 跑到一半的专注无声消失 |
| `AbortedOnlyWhenViolated` | 本轮零违规就不会记成 ABORTED | 一轮违规，后面自动接上的每轮都作废 |
| `NoPhantomRestore` | 开机 / 覆盖安装只恢复用户眼里还在跑的专注 | 早已丢掉的专注重启后带着锁凭空出现 |
| `PauseKeepsLock` | 暂停前锁着的专注，暂停期间仍然锁着 | 暂停期间切出去不拦 |

同步提交 `5379efa` 上的已知缺陷（都**没有**修，`AppliedFixes = {}`）；每条对应 `check.py` `FIXES` 里一个修复开关，开关的模型分支就是修好之后应有的行为：

| # | 缺陷（代码位置） | 用户怎么遇到 | 护栏 | 可达性 |
|---|---|---|---|---|
| D1 | `releaseLock()` 无条件 `LockRuntime.setActive(false)`（603–607） | 定时锁机生效中，一轮专注到点 / 被停 → 定时锁机的拦截顺手被解掉，直到下一次 Worker 检查（≤15 分钟） | LockIsEnforced | 每次都发生 |
| D2 | 无障碍服务 `onDestroy` 清 `active`，`onServiceConnected` 不重新置位（LockRuntime 41–44 / LockAccessibilityService 69–78） | 锁机专注中服务被重建或被用户关再开 → 本轮余下时间拦截失效，界面仍是锁机模式 | LockIsEnforced | 服务一重连就发生 |
| D3 | 两处设置页关「定时锁机」不清 `LockRuntime.active`（SettingsScreen 476–485 / LockConfigScreen 245–254） | 生效中关掉开关 → `isLockMode` 仍为 true，返回键被吞、仍拦截；紧急退出不解锁（`isScheduledLockEngaged` 已是 false），Worker 已取消 → **没有任何界面路径能解锁** | LockHasReason | 一步操作 |
| D4 | `releaseScheduledLock()` 判 `running` 而不是 `lockActive`（ScheduledLockWorker 76） | 窗口内开了一轮**没开锁机**的专注 → 窗口结束拦截不解，这轮专注期间停止要走 PIN | LockHasReason | 常见组合 |
| D5 | 紧急退出解除定时锁机后没人记住，下一次 Worker 检查又上锁（ScheduledLockWorker 42–43） | 窗口内紧急退出 ≤15 分钟后被锁回，配额 -1 | EscapeHolds | 每次都发生（产品意图待确认） |
| D6 | `stopTimer()` 没有 BREAKING 分支（485–557）：用休息时长和上一轮的起点 / 科目 / 违规数构造一条 ABORTED | 休息中点「结束专注」→ 账本多一条不存在的「作废」记录（总时长只算 COMPLETED，所以时间轴脏、统计不脏） | OneRowPerFocus | 一步操作 |
| D7 | 到点落库的几十毫秒里 `_state.value` 仍是 FOCUSING，`stopTimer()` 照常通过闸门（382 / 490） | 同一段专注写两行（COMPLETED + ABORTED） | OneRowPerFocus | 毫秒级窗口 |
| D8 | `startFocus()` 不检查是否已有专注在跑（279–313）；任务页入口无守卫（TaskUi 26–40） | 专注中从任务页再点「开始专注」→ 前一轮无声消失；若前一轮锁着，还会留下「拦截亮着没原因」与残留锁机会话 | NoDiscardedFocus, LockHasReason, NoPhantomRestore | 一步操作 |
| D9 | `advance()` BREAKING→FOCUSING 用 `copy` 不重置 `violationCount`（TimerEngine 150–166） | 一轮违规后，自动接上的每一轮都记 ABORTED，连击全断 | AbortedOnlyWhenViolated | 每次都发生 |
| D10 | 进程死亡后无人清 `LOCK_SESSION_*`，只有 BootReceiver 读它；`LockRuntime` 注释里的「会从持久化恢复」在不重启的进程死亡下不成立 | 锁机专注中进程被杀 → 重开 App 空闲 → 计划时长内重启 / 覆盖安装 → 带锁的专注凭空出现 | NoPhantomRestore | 需要重启落在计划时长内 |
| D11 | `activateLock()` 协程不复查就 `setActive(true)` / `saveLockSession`（333–349），且不受 `onDestroy` 取消 | 开始锁机专注的几毫秒内紧急退出 → 协程恢复后锁又亮起、会话又被保存 | LockHasReason, NoPhantomRestore | 毫秒级窗口 |
| D12 | `stopTimer()` 的 `clearLockSession()` 排在落库之后（552–555） | 紧急退出后、落库协程清会话前进程死掉 → 重启凭空恢复已退出的专注 | NoPhantomRestore | 毫秒级窗口 + 重启 |

## 模型边界与假设

边界（`Bound` 与各动作守卫里的「模型边界」注释）：账本最多 2 行、最多 2 轮专注、每轮最多 1 次违规；同一时刻最多一笔到点落库、一个 stop 落库协程在途；无障碍断开只在锁着时模拟；定时锁机开关只在生效期间关、不再打开；空闲期不记违规；没东西可丢时不模拟进程死亡；开机时 `remaining` 的正负由 TLC 任选。TLC 对越界状态照样检查护栏，只是不再往后探索。

假设（模型里当真、代码里没有直接证据的三条）：

1. 协程被 cancel 后，已经进了 Room 事务的那次 `appendWithChain` 仍会提交（Room 在事务线程上跑完才丢弃结果）。D7 依赖这一条。
2. `stopSelf()` 之后系统一定回调 `onDestroy`，且两个服务实例不会重叠。
3. `isLockMode` 三源（`lockActive` / `LockRuntime.active` / `scheduledEngaged`）就是界面判定锁机模式的全部；页面渲染本身不建模。

时间抽象成「tick 让专注或休息到点」与「墙钟跨过窗口边界」两个环境动作，没有具体时长；所以护栏都是安全性质，不涉及「多久」。

## 没有覆盖的

- 真机行为：所有反例都是模型层面的，D7 / D11 / D12 这三条毫秒级窗口没有在设备上复现过。
- 活性（「锁着的专注最终会结束」「Worker 最终会重新上锁」）、死锁、通知与界面渲染、`ClockGuard` 降级、每日配额计数、`pauseCount` / `degraded` / `subjectId` 跨周期带值。
- 读代码看到但没建模的两条：到点落库的 `actualMillis` 取的是上一 tick 的 `elapsedMillis`，比计划少不到 500 ms，完成通知因此显示「已专注 24 分钟」（25 分钟专注）；`ACTION_TIME_CHANGED` 在休息期到达会把违规数带给下一轮。
- 画整张状态图：基线 300 多万个状态，超过 `/statechart` 的 500 状态预算，它只会画反例路径。

## 画状态图

要看反例怎么走、或全部修复后系统怎么在状态间移动，用 `/statechart` 跑同一个 spec（它用自己固定的 TLC 版本；本机已有 `build/verification/tla2tools-1.7.4/tla2tools.jar`，它的 SKILL.md 写了怎么指向现成的 jar）。视图模块 `verification/focus-timer-service/view.mjs` 把状态与箭头换成人话。`/statechart` 的命令、选项与路径随版本变化，以它的 SKILL.md 为准。它的 TLC 同样可能少打印最后一个状态——对照 `check.py --trace` 的结果读。
