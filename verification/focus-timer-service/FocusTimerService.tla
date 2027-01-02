---------------------------- MODULE FocusTimerService ----------------------------
(***************************************************************************)
(* SeedTime「计时前台服务」编排模型：锁机生命周期 + 账本落库。                  *)
(*                                                                          *)
(* 模的是下面几处代码在挂起点之间的同步代码段如何交错：                        *)
(*   service/FocusTimerService.kt          tick 循环、stopTimer、activateLock、onDestroy *)
(*   service/LockRuntime.kt                进程级锁机标记                                   *)
(*   service/LockAccessibilityService.kt   onServiceConnected / onDestroy                   *)
(*   service/lock/ScheduledLockWorker.kt   doWork                                           *)
(*   service/BootReceiver.kt               开机 / 覆盖安装后的恢复                         *)
(*   ui/lock/EscapeDialog.kt               紧急退出                                         *)
(*   ui/settings/SettingsScreen.kt 与 ui/lockconfig/LockConfigScreen.kt 的两个开关         *)
(*                                                                          *)
(* 一个动作 = 一段中间没有挂起点的同步代码；动作名 ↔ 函数的对照表在同目录 SKILL.md。   *)
(***************************************************************************)
EXTENDS Naturals, Sequences, TLC

CONSTANT AppliedFixes

(***************************************************************************)
(* AppliedFixes：代码里**已经落地**的修复（名字见下面的 FIX_*）。                     *)
(* 默认 cfg 给空集 = 代码现状；代码修好一个，就把它加进 cfg 并前移同步提交。        *)
(* check.py 会另外跑「全部修复」（证明不变式可满足）与「逐个去掉」（证明护栏会咬人）。 *)
(***************************************************************************)

FIX_RELEASE_RESPECTS_SCHEDULED == "release_respects_scheduled"
FIX_RELEASE_SCHEDULED_CHECKS_LOCK_ACTIVE == "release_scheduled_checks_lock_active"
FIX_TOGGLE_RELEASES_RUNTIME == "toggle_releases_runtime"
FIX_REARM_ON_RECONNECT == "rearm_on_reconnect"
FIX_ESCAPE_HOLDS == "escape_holds"
FIX_NO_BREAK_STOP_ROW == "no_break_stop_row"
FIX_STOP_WAITS_FOR_COMPLETION == "stop_waits_for_completion"
FIX_START_RESPECTS_RUNNING_FOCUS == "start_respects_running_focus"
FIX_RESET_VIOLATION_COUNT_PER_CYCLE == "reset_violation_count_per_cycle"
FIX_CLEAR_STALE_SESSION_ON_OPEN == "clear_stale_session_on_open"
FIX_ACTIVATION_RECHECKS == "activation_rechecks"
FIX_STOP_CLEARS_SESSION_FIRST == "stop_clears_session_first"

Fixed(f) == f \in AppliedFixes

IDLE == "IDLE"
FOCUSING == "FOCUSING"
PAUSED == "PAUSED"
BREAKING == "BREAKING"

(***************************************************************************)
(* 变量。前缀注释写的是它对应的代码里的东西。                                 *)
(***************************************************************************)
VARIABLES
  \* ---- 环境：用户的设置与墙钟 ----
  lockSetting,          \* LOCK_ENABLED：「专注时锁机」开关，首页 / 任务页点「开始专注」时现读
  cachedLock,           \* FocusTimerService.lockEnabledInSettings：服务创建时读一次，决定下一轮是否重新上锁
  scheduledEnabled,     \* SCHEDULED_LOCK_ENABLED：定时锁机开关
  inWindow,             \* 当前墙钟落在定时锁机窗口内
  escapedInWindow,      \* 本段窗口内发生过紧急退出（窗口翻转时清零）
  lockAtPause,          \* 按下暂停那一刻的 lockActive（用来写「暂停不解除锁机」）
  \* ---- FocusTimerService._state.value（TimerState）与违规缓冲 ----
  phase,                \* TimerPhase：IDLE | FOCUSING | PAUSED | BREAKING
  lockActive,           \* TimerState.lockActive
  violationCount,       \* TimerState.violationCount
  pendingViolations,    \* pendingViolations.size（focus 结束才知道 session id，先缓冲）
  \* ---- 服务实例与 tick 协程 ----
  serviceAlive,         \* FocusTimerService.instance != null
  stopRequested,        \* stopSelf() 已调用、onDestroy 尚未执行
  persistStage,         \* tick 协程的落库阶段：0 不在落库；1 停在 appendWithChain 里；2 行已入库、停在 notifyFocusDone 里
  tickCancelled,        \* tickJob.cancel() 发生在 persistStage # 0 期间
  completing,           \* 到点落库在途的那一行（挂起前就构造好的 SessionEntity）；"none" = 没有
  \* ---- stopTimer 启动的落库协程 ----
  abortPending,         \* 协程已启动、ABORTED 行尚未入库
  abortFinishing,       \* 行已入库、停在违规流水插入里，尚未走到 clearLockSession / stopSelf
  stopped,              \* stopTimer 取的快照（哪一轮、什么 phase、几次违规）；"none" = 没有
  \* ---- activateLock 协程 ----
  activating,           \* activateLock 的协程在途（尚未 LockRuntime.setActive(true)）
  \* ---- LockRuntime ----
  runtimeActive,        \* LockRuntime.active
  a11yConnected,        \* LockRuntime.accessibilityConnected
  \* ---- DataStore ----
  scheduledEngaged,     \* SCHEDULED_LOCK_ENGAGED
  lockSessionSaved,     \* LOCK_SESSION_* 三键非空
  \* ---- 账本与计数（模型自己的账，用来写不变式）----
  ledger,               \* 已入库的 session 行
  focusId,              \* 第几轮专注（0 = 没有在跑）
  focusesStarted,
  discarded,            \* 被「开始新一轮」顶掉、没留任何记录的专注次数
  cycleViolations,      \* 本轮专注期间真实发生的违规次数（事实，不是代码里的计数）
  wronglyAborted,       \* 本轮零违规却被记成 ABORTED 的行数
  focusOpen,            \* 用户眼里仍有一轮专注在跑（进程死了也保持，直到他们重开 App 看到空闲）
  phantom               \* 发生过「没人开始的专注被开机恢复出来」

vars ==
  <<lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow, lockAtPause,
    phase, lockActive, violationCount, pendingViolations,
    serviceAlive, stopRequested, persistStage, tickCancelled, completing,
    abortPending, abortFinishing, stopped,
    activating,
    runtimeActive, a11yConnected,
    scheduledEngaged, lockSessionSaved,
    ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
    focusOpen, phantom>>

(***************************************************************************)
(* 不变式：每条都是一句人话，括号里是它破了之后用户会遇到什么。见 SKILL.md。    *)
(***************************************************************************)
(* 锁机不会无故挂着：拦截开着，就必须有原因（专注锁机 或 定时锁机生效）。        *)
(* 破了 = 没有专注也没有定时窗口，人却还被拦着、停止被拒，只能杀进程。          *)
LockHasReason == runtimeActive => (lockActive \/ scheduledEngaged)

(* 该锁的时候拦截必须在线：专注标了锁机、或定时锁机生效，且无障碍服务连着，       *)
(* 那么拦截标记必须亮着（activateLock 协程在途的那几毫秒除外）。                 *)
(* 破了 = 界面显示锁机模式、返回键被吞，可切出去的 APP 一个都不拦。             *)
LockIsEnforced ==
  (lockActive \/ scheduledEngaged) /\ a11yConnected => (runtimeActive \/ activating)

(* 紧急退出在窗口内管用到窗口结束：PIN 过了、配额扣了，本段窗口内不能再被锁回去。 *)
(* 破了 = 一次紧急退出只买到不到一个检查周期（15 分钟）的自由，配额照扣。       *)
(* 只看定时锁机自己：退出后用户再开一轮锁机专注，拦截亮起来是应该的。          *)
EscapeHolds == ~escapedInWindow \/ ~scheduledEngaged

(* 一轮专注最多一条账本记录。                                                  *)
(* 破了 = 同一段专注在时间轴上出现两次；或休息期多出一条根本不存在的「作废」记录。 *)
OneRowPerFocus ==
  \A i \in 1..Len(ledger):
    \A j \in 1..Len(ledger):
      i # j => ledger[i].focus # ledger[j].focus

(* 开始新一轮不会顶掉正在跑的那一轮。                                          *)
(* 破了 = 跑到一半的专注无声消失，账本里没有它。                               *)
NoDiscardedFocus == discarded = 0

(* 只有本轮真的有违规，到点落库才会记成 ABORTED。                              *)
(* 破了 = 一轮违规，后面自动接上的每一轮专注都被记成作废，连击全部中断。          *)
AbortedOnlyWhenViolated == wronglyAborted = 0

(* 开机 / 覆盖安装只会恢复用户眼里还在跑的专注。                                *)
(* 破了 = 早已丢掉的专注在重启后凭空冒出来，而且带着锁。                       *)
NoPhantomRestore == ~phantom

(* 暂停不解除锁机（TimerEngine.kt 类注释：暂停不等于放弃）。                         *)
(* 破了 = 暂停期间切出去不被拦，恢复后也不再锁。                                *)
\* 到点落库在途（persistStage # 0）的那几十毫秒不算：那时暂停键按下去也会被随后的 BREAKING 覆盖，没有危害。
PauseKeepsLock == phase = PAUSED /\ persistStage = 0 => lockActive = lockAtPause

(***************************************************************************)
(* 公共片段                                                                    *)
(***************************************************************************)

(* FocusTimerService.releaseLock() 的 LockRuntime.setActive 这一半。
   代码无条件置 false——定时锁机开的锁也会被它顺手解掉。                         *)
ReleaseRuntime ==
  runtimeActive' = IF Fixed(FIX_RELEASE_RESPECTS_SCHEDULED) THEN scheduledEngaged ELSE FALSE

ReleaseLock == /\ lockActive' = FALSE
               /\ ReleaseRuntime

(* 落库期间若已经开了新一轮专注，这两步必须让位：
   if (!_state.value.running) { settings.clearLockSession(); stopSelf() } *)
StopTail ==
  IF phase = IDLE
  THEN /\ lockSessionSaved' = FALSE
       /\ stopRequested' = serviceAlive
  ELSE UNCHANGED <<lockSessionSaved, stopRequested>>

(***************************************************************************)
(* 动作：用户与环境                                                            *)
(***************************************************************************)

(* 设置页拨动「专注时锁机」开关（settings.setLockEnabled）。 *)
ToggleLockSetting ==
  /\ lockSetting' = ~lockSetting
  /\ UNCHANGED <<lockAtPause, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 phase, lockActive, violationCount, pendingViolations,
                 serviceAlive, stopRequested, persistStage, tickCancelled, completing,
                 abortPending, abortFinishing, stopped, activating,
                 runtimeActive, a11yConnected, scheduledEngaged, lockSessionSaved,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

(* SettingsScreen.kt / LockConfigScreen.kt 的定时锁机开关（关）：
     settings.setScheduledLockEnabled(false)
     settings.setScheduledLockEngaged(false)
     ScheduledLockScheduler.cancel(context)
   两处都不碰 LockRuntime.active 与无障碍遮罩。 *)
ToggleScheduledOff ==
  /\ scheduledEnabled
  /\ scheduledEngaged                       \* 模型边界：只在定时锁机生效期间关开关（唯一有意思的时机）
  /\ scheduledEnabled' = FALSE
  /\ scheduledEngaged' = FALSE
  /\ IF Fixed(FIX_TOGGLE_RELEASES_RUNTIME)
     THEN runtimeActive' = lockActive
     ELSE UNCHANGED runtimeActive
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, inWindow, escapedInWindow,
                 phase, lockActive, violationCount, pendingViolations,
                 serviceAlive, stopRequested, persistStage, tickCancelled, completing,
                 abortPending, abortFinishing, stopped, activating, a11yConnected, lockSessionSaved,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

(* 墙钟跨过窗口边界。 *)
WindowFlips ==
  /\ scheduledEnabled                       \* 模型边界：功能关了，窗口翻转没有意义
  /\ inWindow' = ~ inWindow
  /\ escapedInWindow' = FALSE
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled,
                 phase, lockActive, violationCount, pendingViolations,
                 serviceAlive, stopRequested, persistStage, tickCancelled, completing,
                 abortPending, abortFinishing, stopped, activating, runtimeActive, a11yConnected,
                 scheduledEngaged, lockSessionSaved,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

(***************************************************************************)
(* 首页 / 任务页「开始专注」→ ACTION_START → dispatch → startFocus。            *)
(* lock 现读 lockSetting（HomeScreen.kt 与 TaskUi.kt 都是）；服务不存在就先 onCreate
   （loadSettings 顺手把 lockSetting 缓存成 lockEnabledInSettings）。             *)
(* startFocus 不检查当前是否有专注在跑：_state.value 直接换成全新的 TimerState。 *)
(***************************************************************************)
StartFocus ==
  /\ (Fixed(FIX_START_RESPECTS_RUNNING_FOCUS) => phase \notin {FOCUSING, PAUSED})
  /\ serviceAlive' = TRUE
  /\ stopRequested' = FALSE
  /\ IF serviceAlive THEN UNCHANGED cachedLock ELSE cachedLock' = lockSetting
  /\ IF phase \in {FOCUSING, PAUSED} THEN discarded' = discarded + 1 ELSE UNCHANGED discarded
  /\ phase' = FOCUSING
  /\ lockActive' = lockSetting
  /\ violationCount' = 0                 \* engine.startFocus 给的是全新 TimerState
  /\ pendingViolations' = 0              \* pendingViolations.clear()
  /\ UNCHANGED persistStage              \* 旧 tick 协程若在落库，它的事还没完
  /\ tickCancelled' = (persistStage # 0) \* startTicking 先 cancel 旧 tickJob
  /\ activating' = (activating \/ lockSetting)  \* if (lock) activateLock()：只启动协程
  /\ focusId' = focusId + 1
  /\ focusesStarted' = focusesStarted + 1
  /\ cycleViolations' = 0
  /\ focusOpen' = TRUE
  /\ IF ~ serviceAlive /\ Fixed(FIX_CLEAR_STALE_SESSION_ON_OPEN)
     THEN lockSessionSaved' = FALSE      \* 进程死过又重开：上次那段专注已经没了
     ELSE UNCHANGED lockSessionSaved
  /\ UNCHANGED <<lockAtPause, lockSetting, scheduledEnabled, inWindow, escapedInWindow,
                 abortPending, abortFinishing, stopped, completing,
                 runtimeActive, a11yConnected, scheduledEngaged,
                 ledger, wronglyAborted, phantom>>

(***************************************************************************)
(* FocusTimerService.stopTimer(verifiedEscape) 的同步部分，除了 releaseLock。     *)
(* IDLE 闸门：stopSelf() 后直接返回，不碰任何锁。                               *)
(* 锁机中（lockActive 或 LockRuntime.active）只有 verifiedEscape 能继续。        *)
(* SessionEntity 在协程启动前就用快照构造好，所以行的归属在这里就定下来。          *)
(***************************************************************************)
StopSync(verified) ==
  IF phase = IDLE
  THEN /\ stopRequested' = serviceAlive
       /\ UNCHANGED <<phase, violationCount, pendingViolations, serviceAlive,
                     persistStage, tickCancelled, completing,
                     abortPending, abortFinishing, stopped, focusOpen, lockSessionSaved>>
  ELSE /\ verified \/ ~ (lockActive \/ runtimeActive)
       /\ ~ abortPending /\ ~ abortFinishing  \* 模型边界：最多一个 stop 落库协程在途
       /\ (Fixed(FIX_STOP_WAITS_FOR_COMPLETION) => persistStage = 0)
       /\ phase' = IDLE
       /\ UNCHANGED <<serviceAlive, persistStage, completing>>
       /\ violationCount' = 0
       /\ pendingViolations' = 0
       /\ tickCancelled' = IF persistStage # 0 THEN TRUE ELSE tickCancelled
       /\ IF phase \in {FOCUSING, PAUSED} THEN focusOpen' = FALSE ELSE UNCHANGED focusOpen
       /\ IF phase = BREAKING /\ Fixed(FIX_NO_BREAK_STOP_ROW)
          THEN /\ UNCHANGED <<abortPending, abortFinishing, stopped>>
               /\ stopRequested' = serviceAlive
          ELSE /\ abortPending' = TRUE
               /\ abortFinishing' = FALSE
               /\ stopped' = [focus |-> focusId, from |-> phase,
                              violations |-> pendingViolations, cycleViolations |-> cycleViolations]
               /\ UNCHANGED stopRequested
       /\ IF (lockActive \/ runtimeActive) /\ Fixed(FIX_STOP_CLEARS_SESSION_FIRST)
          THEN lockSessionSaved' = FALSE      \* 停止锁机专注：先清锁机会话，再慢慢落库
          ELSE UNCHANGED lockSessionSaved

StopCommon ==
  UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow,
             activating, a11yConnected,
             ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted, phantom>>

(* 首页「结束专注」在未锁机时直接发 ACTION_STOP / ACTION_ABORT。
   _state.value = TimerState() 之后才是 releaseLock()，IDLE 时根本不走到这里；
   但 IDLE 蕴含 lockActive = FALSE，所以 lockActive' = FALSE 两种情况都成立。 *)
Stop ==
  /\ StopSync(FALSE)
  /\ StopCommon
  /\ lockActive' = FALSE
  /\ IF phase = IDLE THEN UNCHANGED runtimeActive ELSE ReleaseRuntime
  /\ UNCHANGED <<scheduledEngaged, escapedInWindow>>

(* 首页「结束专注」在锁机时弹 EscapeDialog；PIN 与配额都过了才走到这里。
   EscapeDialog.attemptEscape：consumeEscape → stopTimer(verifiedEscape = true)，然后
   if (settings.isScheduledLockEngaged()) { setScheduledLockEngaged(false);
        LockRuntime.setActive(false); a11y.setLockActive(false); cancel notifier }
   stopTimer 与读 scheduledEngaged 之间只隔一次 DataStore 读，中间态不单独建模。 *)
Escape ==
  /\ StopSync(TRUE)
  /\ StopCommon
  /\ lockActive' = FALSE
  /\ IF scheduledEngaged
     THEN /\ scheduledEngaged' = FALSE
          /\ runtimeActive' = FALSE
          /\ escapedInWindow' = inWindow
     ELSE /\ IF phase = IDLE THEN UNCHANGED runtimeActive ELSE ReleaseRuntime
          /\ UNCHANGED <<scheduledEngaged, escapedInWindow>>

(* HomeScreen 的暂停 / 继续 → ACTION_PAUSE / ACTION_RESUME → pauseTimer / resumeTimer。
   只动 phase：锁机标记与 LockRuntime 都不碰（暂停不等于放弃）。 *)
Pause ==
  /\ phase = FOCUSING
  /\ phase' = PAUSED
  /\ lockAtPause' = lockActive
  /\ UNCHANGED <<lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 lockActive, violationCount, pendingViolations,
                 serviceAlive, stopRequested, persistStage, tickCancelled, completing,
                 abortPending, abortFinishing, stopped, activating, runtimeActive, a11yConnected,
                 scheduledEngaged, lockSessionSaved,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

Resume ==
  /\ phase = PAUSED
  /\ phase' = FOCUSING
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 lockActive, violationCount, pendingViolations,
                 serviceAlive, stopRequested, persistStage, tickCancelled, completing,
                 abortPending, abortFinishing, stopped, activating, runtimeActive, a11yConnected,
                 scheduledEngaged, lockSessionSaved,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

(***************************************************************************)
(* 动作：FocusTimerService 内部                                                  *)
(***************************************************************************)

(* FocusTimerService.registerViolation(pkg)：
   LockAccessibilityService.onAccessibilityEvent 拦到切出时调；TimeChangeReceiver 改时间时也调。
   pendingViolations.add + violationCount = pendingViolations.size，不看 phase。 *)
Violation ==
  /\ serviceAlive
  /\ phase # IDLE                           \* 模型边界：空闲期的违规不留任何痕迹
  /\ pendingViolations < 1                 \* 模型边界：每轮最多记一次
  /\ pendingViolations' = pendingViolations + 1
  /\ violationCount' = pendingViolations + 1
  /\ IF phase \in {FOCUSING, PAUSED} THEN cycleViolations' = cycleViolations + 1 ELSE UNCHANGED cycleViolations
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 phase, lockActive,
                 serviceAlive, stopRequested, persistStage, tickCancelled, completing,
                 abortPending, abortFinishing, stopped, activating, runtimeActive, a11yConnected,
                 scheduledEnabled, scheduledEngaged, lockSessionSaved,
                 ledger, focusId, focusesStarted, discarded, wronglyAborted,
                 focusOpen, phantom>>

(***************************************************************************)
(* startTicking 的循环体，专注到点这支：                                       *)
(*   engine.advance 判定 remaining == 0 → 进入 when 的第一支，调 persistSession(prev)：
   先用 prev 构造好 SessionEntity（status = ViolationPolicy.finalStatus(violationCount)），
   第一个挂起点是 db.sessionDao().appendWithChain(entity)。                        *)
(* 注意此刻 _state.value 还是 prev（FOCUSING）：落库完成前界面不会切到休息。       *)
(***************************************************************************)
TickFocusCompletes ==
  /\ phase = FOCUSING
  /\ persistStage = 0                      \* 模型边界：最多一笔到点落库在途
  /\ completing' = [focus |-> focusId, violations |-> violationCount, cycleViolations |-> cycleViolations]
  /\ persistStage' = 1
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 phase, lockActive, violationCount, pendingViolations,
                 serviceAlive, stopRequested, tickCancelled,
                 abortPending, abortFinishing, stopped, activating, runtimeActive, a11yConnected,
                 scheduledEngaged, lockSessionSaved,
                 ledger, focusId, focusesStarted, discarded,
                 cycleViolations, wronglyAborted, focusOpen, phantom>>

(***************************************************************************)
(* appendWithChain 返回：行已入库。                                              *)
(* 协程若已被 cancel（stopTimer / startTicking / onDestroy 在落库期间调了 tickJob.cancel），
   Room 的挂起点直接抛 CancellationException：后面 clearLockSession、releaseLock、
   notifyFocusDone、_state.value = next 一律不执行——但行已经写进去了。
   没被 cancel：接着跑 pendingViolations.forEach { insert } → settings.clearLockSession
   → releaseLock()，然后在 notifyFocusDone 的 DataStore 读取处再次挂起。          *)
(***************************************************************************)
TickRowCommitted ==
  /\ persistStage = 1
  /\ ledger' = Append(ledger,
      [kind |-> "completed", focus |-> completing.focus, from |-> FOCUSING,
       status |-> IF completing.violations > 0 THEN "ABORTED" ELSE "COMPLETED",
       violations |-> completing.violations, cycleViolations |-> completing.cycleViolations])
  /\ wronglyAborted' = IF completing.violations > 0 /\ completing.cycleViolations = 0 THEN wronglyAborted + 1 ELSE wronglyAborted
  /\ pendingViolations' = 0                \* pendingViolations.clear()
  /\ focusOpen' = (focusId # completing.focus)   \* 这一行记的那轮专注到此为止；落库期间若开了新一轮，它还开着
  /\ tickCancelled' = FALSE
  /\ completing' = "none"
  /\ UNCHANGED phase                      \* _state.value = next 要等 TickPersistFinish
  /\ IF tickCancelled
     THEN /\ persistStage' = 0
          /\ UNCHANGED <<lockActive, runtimeActive, lockSessionSaved>>
     ELSE /\ persistStage' = 2
          /\ lockSessionSaved' = FALSE      \* clearLockSession()
          /\ ReleaseLock                    \* releaseLock()
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 violationCount, serviceAlive, stopRequested,
                 abortPending, abortFinishing, stopped,
                 activating, a11yConnected, scheduledEngaged,
                 focusId, focusesStarted, discarded, cycleViolations, phantom>>

(* notifyFocusDone 返回 → _state.value = next（BREAKING）→ updateNotification()。
   协程若在这段里被 cancel，next 丢弃，界面停在别处已复位的 IDLE。 *)
TickPersistFinish ==
  /\ persistStage = 2
  /\ persistStage' = 0
  /\ tickCancelled' = FALSE
  /\ IF tickCancelled THEN UNCHANGED phase ELSE phase' = BREAKING
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 lockActive, violationCount, pendingViolations, serviceAlive, stopRequested, completing,
                 abortPending, abortFinishing, stopped,
                 activating, runtimeActive, a11yConnected, scheduledEngaged, lockSessionSaved,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

(***************************************************************************)
(* startTicking 的循环体，休息结束这支（同步，无挂起点）：                         *)
(*   sessionStartedWall = now; pendingViolations.clear();                      *)
(*   if (lockEnabledInSettings) next = next.copy(lockActive = true);           *)
(*   _state.value = next; if (lockEnabledInSettings) activateLock()            *)
(* engine.advance 的 BREAKING 支用 state.copy 只换 phase / 时长 / 锚点，            *)
(* violationCount 原样带进下一轮。                                              *)
(***************************************************************************)
TickBreakCompletes ==
  /\ phase = BREAKING
  /\ persistStage = 0
  /\ phase' = FOCUSING
  /\ pendingViolations' = 0
  /\ violationCount' = IF Fixed(FIX_RESET_VIOLATION_COUNT_PER_CYCLE) THEN 0 ELSE violationCount
  /\ lockActive' = cachedLock
  /\ activating' = (activating \/ cachedLock)
  /\ focusId' = focusId + 1
  /\ focusesStarted' = focusesStarted + 1
  /\ cycleViolations' = 0
  /\ focusOpen' = TRUE
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 serviceAlive, stopRequested, persistStage, tickCancelled, completing,
                 abortPending, abortFinishing, stopped,
                 runtimeActive, a11yConnected,
                 scheduledEngaged, lockSessionSaved,
                 ledger, discarded, wronglyAborted, phantom>>

(***************************************************************************)
(* stopTimer 启动的落库协程：appendWithChain 返回，ABORTED 行已入库。              *)
(* 快照里的 violations 若非空，forEach { insert } 是挂起点，所以拆成两步。         *)
(***************************************************************************)
AbortRowCommitted ==
  /\ abortPending
  /\ ledger' = Append(ledger,
      [kind |-> "stopped", focus |-> stopped.focus, from |-> stopped.from,
       status |-> "ABORTED", violations |-> stopped.violations, cycleViolations |-> stopped.cycleViolations])
  /\ abortPending' = FALSE
  /\ stopped' = "none"
  /\ IF stopped.violations > 0
     THEN /\ abortFinishing' = TRUE
          /\ UNCHANGED <<lockSessionSaved, stopRequested>>
     ELSE /\ abortFinishing' = FALSE
          /\ StopTail
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 phase, lockActive, violationCount, pendingViolations,
                 serviceAlive, persistStage, tickCancelled, completing,
                 activating, runtimeActive, a11yConnected, scheduledEngaged,
                 focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

AbortFinish ==
  /\ abortFinishing
  /\ abortFinishing' = FALSE
  /\ StopTail
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 phase, lockActive, violationCount, pendingViolations,
                 serviceAlive, persistStage, tickCancelled, completing,
                 abortPending, stopped,
                 activating, runtimeActive, a11yConnected, scheduledEngaged,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

(***************************************************************************)
(* activateLock() 启动的协程体：                                               *)
(*   settings.currentWhitelist → LockRuntime.setWhitelist / setActive(true)
   → a11y?.setLockActive(true) → settings.saveLockSession                       *)
(* 协程属于服务的 scope（onDestroy 不取消它），且不检查 destroyed、不重读 phase。 *)
(***************************************************************************)
ActivationResumes ==
  /\ activating
  /\ UNCHANGED lockAtPause
  /\ IF Fixed(FIX_ACTIVATION_RECHECKS) /\ ~ lockActive
     THEN /\ activating' = FALSE
          /\ UNCHANGED <<runtimeActive, lockSessionSaved>>
     ELSE /\ activating' = FALSE
          /\ runtimeActive' = TRUE
          /\ lockSessionSaved' = TRUE
  /\ UNCHANGED <<lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 phase, lockActive, violationCount, pendingViolations,
                 serviceAlive, stopRequested, persistStage, tickCancelled, completing,
                 abortPending, abortFinishing, stopped, a11yConnected, scheduledEngaged,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

(***************************************************************************)
(* 动作：定时锁机、无障碍服务、服务生命周期                                      *)
(***************************************************************************)

(* ScheduledLockWorker.doWork（功能开着时每 15 分钟一次；关掉时 Worker 被取消）。 *)
(*   窗口内 engageScheduledLock：LockRuntime.setActive(true); setScheduledLockEngaged(true)  *)
(*   窗口外 releaseScheduledLock：if (engaged) { setEngaged(false);
        if (!FocusTimerService.state.value.running) LockRuntime.setActive(false) }         *)
(***************************************************************************)
WorkerChecks ==
  /\ scheduledEnabled
  /\ IF inWindow /\ ~ (Fixed(FIX_ESCAPE_HOLDS) /\ escapedInWindow)
     THEN /\ runtimeActive' = TRUE
          /\ scheduledEngaged' = TRUE
     ELSE IF scheduledEngaged
          THEN /\ scheduledEngaged' = FALSE
               /\ IF phase = IDLE \/ (Fixed(FIX_RELEASE_SCHEDULED_CHECKS_LOCK_ACTIVE) /\ ~ lockActive)
                  THEN runtimeActive' = FALSE
                  ELSE UNCHANGED runtimeActive
          ELSE UNCHANGED <<runtimeActive, scheduledEngaged>>
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, inWindow, escapedInWindow,
                 phase, lockActive, violationCount, pendingViolations,
                 serviceAlive, stopRequested, persistStage, tickCancelled, completing,
                 abortPending, abortFinishing, stopped, activating, a11yConnected,
                 scheduledEnabled, lockSessionSaved,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

(* LockAccessibilityService.onServiceConnected：
   只置 accessibilityConnected = true 并按需补白名单，不重读 FocusTimerService.state。 *)
A11yConnects ==
  /\ ~ a11yConnected
  /\ a11yConnected' = TRUE
  /\ IF Fixed(FIX_REARM_ON_RECONNECT)
     THEN runtimeActive' = (lockActive \/ scheduledEngaged)
     ELSE UNCHANGED runtimeActive
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 phase, lockActive, violationCount, pendingViolations,
                 serviceAlive, stopRequested, persistStage, tickCancelled, completing,
                 abortPending, abortFinishing, stopped, activating,
                 scheduledEngaged, lockSessionSaved,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

(* LockAccessibilityService.onDestroy → LockRuntime.onServiceDisconnected()：
   accessibilityConnected = false; active = false。计时状态里的 lockActive 不动。 *)
A11yDisconnects ==
  /\ a11yConnected
  /\ runtimeActive                          \* 模型边界：只在锁着时模拟断开
  /\ a11yConnected' = FALSE
  /\ runtimeActive' = FALSE
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 phase, lockActive, violationCount, pendingViolations,
                 serviceAlive, stopRequested, persistStage, tickCancelled, completing,
                 abortPending, abortFinishing, stopped, activating,
                 scheduledEngaged, lockSessionSaved,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

(***************************************************************************)
(* FocusTimerService.onDestroy（stopSelf 之后系统回调）：                         *)
(*   tickJob.cancel(); releaseLock(); _state.value = TimerState(); instance = null *)
(***************************************************************************)
ServiceDestroyed ==
  /\ serviceAlive
  /\ stopRequested
  /\ serviceAlive' = FALSE
  /\ stopRequested' = FALSE
  /\ phase' = IDLE
  /\ ReleaseLock
  /\ violationCount' = 0
  /\ pendingViolations' = 0
  /\ IF persistStage # 0 THEN tickCancelled' = TRUE ELSE UNCHANGED tickCancelled
  /\ IF phase \in {FOCUSING, PAUSED} THEN focusOpen' = FALSE ELSE UNCHANGED focusOpen
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 persistStage, completing, abortPending, abortFinishing, stopped,
                 activating, a11yConnected, scheduledEngaged, lockSessionSaved,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted, phantom>>

(***************************************************************************)
(* 进程被杀（ROM 清后台、崩溃）。内存全丢；DataStore 不丢。
   注意：START_STICKY 重启带的是 null intent，onStartCommand 什么都不做——
   没有任何人从持久化的 lockSession 恢复（只有 BootReceiver 会）。 *)
ProcessDies ==
  /\ serviceAlive \/ runtimeActive \/ scheduledEngaged   \* 模型边界：没东西可丢时不模拟
  /\ phase' = IDLE
  /\ lockActive' = FALSE
  /\ violationCount' = 0
  /\ pendingViolations' = 0
  /\ serviceAlive' = FALSE
  /\ stopRequested' = FALSE
  /\ persistStage' = 0
  /\ tickCancelled' = FALSE
  /\ completing' = "none"
  /\ abortPending' = FALSE
  /\ abortFinishing' = FALSE
  /\ stopped' = "none"
  /\ activating' = FALSE
  /\ runtimeActive' = FALSE
  /\ a11yConnected' = FALSE
  /\ escapedInWindow' = FALSE
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, scheduledEngaged, lockSessionSaved, inWindow,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted,
                 focusOpen, phantom>>

(* 用户重新打开 App，首页显示空闲：之前那轮专注在他们眼里已经结束了。 *)
AppReopens ==
  /\ ~ serviceAlive
  /\ focusOpen' = FALSE
  /\ IF Fixed(FIX_CLEAR_STALE_SESSION_ON_OPEN)
     THEN lockSessionSaved' = FALSE
     ELSE UNCHANGED lockSessionSaved
  /\ UNCHANGED <<lockAtPause, lockSetting, cachedLock, scheduledEnabled, inWindow, escapedInWindow,
                 phase, lockActive, violationCount, pendingViolations,
                 serviceAlive, stopRequested, persistStage, tickCancelled, completing,
                 abortPending, abortFinishing, stopped, activating, runtimeActive, a11yConnected,
                 scheduledEngaged,
                 ledger, focusId, focusesStarted, discarded, cycleViolations, wronglyAborted, phantom>>

(***************************************************************************)
(* BootReceiver.onReceive（BOOT_COMPLETED / MY_PACKAGE_REPLACED，进程必然刚死过）：
   val session = settings.readLockSession() ?: return
   val remaining = session.plannedMillis - (now - session.startedAt)
   if (remaining <= 0) clearLockSession()
   else startForegroundService(ACTION_RESTORE) → startFocus(null, name, lock = true, …) *)
BootCommon ==
  /\ lockSessionSaved
  /\ UNCHANGED <<lockAtPause, lockSetting, scheduledEnabled, scheduledEngaged, inWindow,
                 ledger, discarded, wronglyAborted>>
  /\ violationCount' = 0
  /\ pendingViolations' = 0
  /\ stopRequested' = FALSE
  /\ persistStage' = 0
  /\ tickCancelled' = FALSE
  /\ completing' = "none"
  /\ abortPending' = FALSE
  /\ abortFinishing' = FALSE
  /\ stopped' = "none"
  /\ a11yConnected' = FALSE
  /\ escapedInWindow' = FALSE

(* remaining <= 0：专注时间早走完了，只清会话。 *)
BootExpired ==
  /\ BootCommon
  /\ lockSessionSaved' = FALSE
  /\ phase' = IDLE
  /\ lockActive' = FALSE
  /\ serviceAlive' = FALSE
  /\ activating' = FALSE
  /\ runtimeActive' = FALSE
  /\ UNCHANGED <<cachedLock, focusId, focusesStarted, cycleViolations, focusOpen, phantom>>

(* remaining > 0：ACTION_RESTORE → startFocus(null, name, lock = true, remaining, startedAt)。 *)
BootRestores ==
  /\ BootCommon
  /\ phase' = FOCUSING
  /\ lockActive' = TRUE
  /\ serviceAlive' = TRUE
  /\ activating' = TRUE
  /\ runtimeActive' = FALSE
  /\ cachedLock' = lockSetting            \* onCreate → loadSettings
  /\ UNCHANGED lockSessionSaved
  /\ focusId' = focusId + 1
  /\ focusesStarted' = focusesStarted + 1
  /\ cycleViolations' = 0
  /\ focusOpen' = TRUE
  /\ IF focusOpen THEN UNCHANGED phantom ELSE phantom' = TRUE

Init ==
  /\ lockSetting = TRUE
  /\ cachedLock = TRUE
  /\ scheduledEnabled = TRUE
  /\ inWindow = FALSE
  /\ escapedInWindow = FALSE
  /\ lockAtPause = FALSE
  /\ phase = IDLE
  /\ lockActive = FALSE
  /\ violationCount = 0
  /\ pendingViolations = 0
  /\ serviceAlive = FALSE
  /\ stopRequested = FALSE
  /\ persistStage = 0
  /\ tickCancelled = FALSE
  /\ completing = "none"
  /\ abortPending = FALSE
  /\ abortFinishing = FALSE
  /\ stopped = "none"
  /\ activating = FALSE
  /\ runtimeActive = FALSE
  /\ a11yConnected = TRUE
  /\ scheduledEngaged = FALSE
  /\ lockSessionSaved = FALSE
  /\ ledger = <<>>
  /\ focusId = 0
  /\ focusesStarted = 0
  /\ discarded = 0
  /\ cycleViolations = 0
  /\ wronglyAborted = 0
  /\ focusOpen = FALSE
  /\ phantom = FALSE

Next ==
  \/ ToggleLockSetting
  \/ ToggleScheduledOff
  \/ WindowFlips
  \/ StartFocus
  \/ Stop
  \/ Escape
  \/ Pause
  \/ Resume
  \/ Violation
  \/ TickFocusCompletes
  \/ TickRowCommitted
  \/ TickPersistFinish
  \/ TickBreakCompletes
  \/ AbortRowCommitted
  \/ AbortFinish
  \/ ActivationResumes
  \/ WorkerChecks
  \/ A11yConnects
  \/ A11yDisconnects
  \/ ServiceDestroyed
  \/ ProcessDies
  \/ AppReopens
  \/ BootExpired
  \/ BootRestores

Spec == Init /\[][Next]_vars

(* 模型边界（cfg 里 CONSTRAINT 引用它）。TLC 对越界状态照样检查不变式，只是不再往后探索。 *)
Bound == /\ Len(ledger) <= 2
         /\ focusesStarted <= 2

=============================================================================
