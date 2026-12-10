package com.binbin.seedtime.service

import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.binbin.seedtime.MainActivity
import com.binbin.seedtime.R
import com.binbin.seedtime.data.db.SessionEntity
import com.binbin.seedtime.data.db.ViolationEntity
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.lock.ViolationPolicy
import com.binbin.seedtime.domain.lock.isLockMode
import com.binbin.seedtime.domain.remind.ReminderRules
import com.binbin.seedtime.domain.timer.ClockGuard
import com.binbin.seedtime.domain.timer.PomodoroConfig
import com.binbin.seedtime.domain.timer.TimerEngine
import com.binbin.seedtime.domain.timer.TimerPhase
import com.binbin.seedtime.domain.timer.TimerState
import com.binbin.seedtime.ui.lockui.LockActivity
import com.binbin.seedtime.util.formatCountdown
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.util.concurrent.CopyOnWriteArrayList

/**
 * 计时前台服务（Plan 决策 5：FGS 类型 specialUse）。
 *
 * 唯一事实源：计时状态由本服务持有的 StateFlow 决定，UI 只读不写。
 * 计时基准用 SystemClock.elapsedRealtime()（单调，不受改系统时间影响）。
 * START_STICKY：进程被杀后由系统重建，从持久化锚点恢复。
 */
class FocusTimerService : android.app.Service() {

    companion object {
        const val ACTION_START = "com.binbin.seedtime.action.START"
        const val ACTION_STOP = "com.binbin.seedtime.action.STOP"
        const val ACTION_ABORT = "com.binbin.seedtime.action.ABORT"
        const val ACTION_RESTORE = "com.binbin.seedtime.action.RESTORE"
        const val ACTION_PAUSE = "com.binbin.seedtime.action.PAUSE"
        const val ACTION_RESUME = "com.binbin.seedtime.action.RESUME"

        const val EXTRA_SUBJECT_ID = "subject_id"
        const val EXTRA_SUBJECT_NAME = "subject_name"
        const val EXTRA_LOCK = "lock"
        const val EXTRA_MINUTES = "minutes"
        const val EXTRA_REMAINING_MILLIS = "remaining_millis"
        const val EXTRA_STARTED_AT = "started_at"

        const val NOTIFICATION_ID = 1001

        /** 完成提醒的通知 id：必须与常驻通知分开，否则会把它顶掉 */
        const val FOCUS_DONE_NOTIFICATION_ID = 1002

        /** 计时状态单例：UI 与服务共享同一份状态 */
        @Volatile
        private var instance: FocusTimerService? = null

        fun current(): FocusTimerService? = instance

        // 状态放在 companion 而不是实例上：
        // UI 可能在服务尚未创建时就在组合（冷启动首页），此时也要能读到 IDLE 状态，
        // 否则首页会一直显示旧的空快照。
        internal val _state = MutableStateFlow(TimerState())

        /** 计时状态：UI 直接读，不依赖服务实例是否已创建 */
        val state: StateFlow<TimerState> = _state.asStateFlow()
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var tickJob: Job? = null

    private lateinit var engine: TimerEngine
    private var config = PomodoroConfig()

    /** 违规包名队列：专注结束时才知道 session id，先缓冲再落库 */
    private val pendingViolations = CopyOnWriteArrayList<String>()

    /** 本次专注的墙钟起点（落库用；恢复会话时来自持久化锚点） */
    private var sessionStartedWall: Long = 0L

    /** 设置里的锁机开关：番茄第二轮要靠它决定是否重新上锁 */
    private var lockEnabledInSettings: Boolean = false

    /** 展示模式开关：锁机未开启时是否也在锁屏上显示专注页（专注开始时读一次） */
    @Volatile
    private var lockScreenDisplayEnabled: Boolean = false

    /**
     * 一次性初始化：配置与开关注定要先从 DataStore 读回来。
     *
     * 为什么是一个 `Deferred` 而不是「onCreate 里启动一个协程慢慢读」：
     * `onStartCommand` 是同步的，`startFocus()` 又当场就要 `config`（计划时长）与两个开关。
     * 旧写法里冷启动首个命令会在读盘完成前就跑，拿到的是 `PomodoroConfig()` 的默认值
     * （25/5/15/4）而不是用户设定值；`lockScreenDisplayEnabled` 同理恒为 false。
     * 改成「命令先 await 它」后，这两条竞态从根本上不存在。
     *
     * LAZY：`onCreate` 里 `start()` 提前启动，没人 await 也不会阻碍服务启动。
     */
    private val ready: Deferred<Unit> = scope.async(start = CoroutineStart.LAZY) { loadSettings() }

    /** `onDestroy` 后到达的命令不能在已销毁的服务上跑（`startForeground` 会抛） */
    @Volatile
    private var destroyed = false

    /**
     * 上一次推给系统的通知的关键值（阶段 | 是否暂停 | 剩余秒）。
     *
     * tick 循环是 500ms 一次，原来每次都 rebuild 一遍通知；加上进度条之后
     * 那就是每秒两次跨进程 binder 调用。用「剩余秒数变了才推」节流到最多 1 次/秒。
     */
    private var lastNotificationKey: String? = null

    /**
     * 亮屏 / 熄屏 / 解锁三个广播都在服务里收。
     *
     * 为何不能放在 `LockActivity` 里：熄屏时 **Activity 先 `onStop`、`SCREEN_OFF` 才到**，
     * 接收器那时已反注册，于是“见过锁屏态”永远是 false、解锁不会收起页面（真机实测也确实如此）。
     * 而服务在整个专注期间都活着，每个事件都收得到。
     * 顺带把“拉起 / 收起”两件事收到同一处：它们本来就是同一个决策的两面。
     */
    private val screenStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val action = intent?.action
            if (action == Intent.ACTION_SCREEN_OFF) {
                sawLockedSinceLaunch = true
                // 真机验收靠这两行日志确认“服务确实收到了熄屏/解锁”（页面侧收不到，见类注释）
                android.util.Log.i("SeedTime", "熄屏：已记录锁屏态")
                return
            }
            if (action != Intent.ACTION_SCREEN_ON && action != Intent.ACTION_USER_PRESENT) return
            if (action == Intent.ACTION_USER_PRESENT) {
                android.util.Log.i(
                    "SeedTime",
                    "解锁事件：见过锁屏=" + sawLockedSinceLaunch + " 页面在显示=" + LockActivity.isShowing()
                )
            }
            scope.launch(Dispatchers.Main.immediate) {
                ready.await()
                if (destroyed) return@launch
                when (action) {
                    Intent.ACTION_SCREEN_ON -> maybeLaunchLockScreen("screen_on")
                    else -> dismissLockScreenIfDisplaying("user_present")
                }
            }
        }
    }

    /**
     * 自本次专注开始以来是否见过锁屏（熄屏）态。
     *
     * 没有它就等于让任何一次解锁广播都能关掉展示页——而展示页可能刚从首页被点开，
     * 此刻根本不在锁屏上。
     */
    @Volatile
    private var sawLockedSinceLaunch = false

    /** 解锁后收起展示页（锁机模式不收起：那里退出必须走 PIN 与配额） */
    private suspend fun dismissLockScreenIfDisplaying(reason: String) {
        if (!sawLockedSinceLaunch) return
        if (!LockActivity.isShowing()) return
        val state = _state.value
        val scheduled = ServiceLocator.settings(this@FocusTimerService).isScheduledLockEngaged()
        if (isLockMode(state.lockActive, LockRuntime.active, scheduled)) return
        android.util.Log.i("SeedTime", "解锁收起专注页（$reason）")
        LockActivity.finishCurrent()
    }

    /** 用于防改时间的漂移检测基准 */
    private var lastWallClock = 0L
    private var lastRealtime = 0L

    /** 读设置。只由 [ready] 调一次；失败也不能把服务卡死，所以整段包在 runCatching 里。 */
    private suspend fun loadSettings() {
        runCatching {
            val settings = ServiceLocator.settings(this@FocusTimerService)
            config = PomodoroConfig(
                focusMinutes = settings.focusMinutes.first(),
                shortBreakMinutes = settings.shortBreakMinutes.first(),
                longBreakMinutes = settings.longBreakMinutes.first(),
                longBreakEvery = settings.longBreakEvery.first()
            )
            engine = TimerEngine(config)
            lockEnabledInSettings = settings.currentLockEnabled()
            // 展示模式开关只在专注开始时读一次：一次专注内改设置不该让页面忽然冒出来
            lockScreenDisplayEnabled = settings.currentLockScreenFocus()
        }.onFailure {
            android.util.Log.w("SeedTime", "读取计时设置失败，本次使用默认值: " + it.message)
            // 半途失败也要给后续命令一个可用的引擎
            engine = TimerEngine(config)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        // 先把读盘启动起来；具体命令在 onStartCommand 里 await 它
        ready.start()

        // 亮屏 / 熄屏 / 解锁广播：这三个在 Android 8+ 都只能动态注册，服务活着期间正好是这个窗口。
        // 注册失败（例如系统回收）不让服务起不来，所以包在 runCatching 里。
        runCatching {
            ContextCompat.registerReceiver(
                this,
                screenStateReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_SCREEN_ON)
                    addAction(Intent.ACTION_SCREEN_OFF)
                    addAction(Intent.ACTION_USER_PRESENT)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }.onFailure {
            android.util.Log.w("SeedTime", "注册亮屏广播失败: " + it.message)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // 命令一律等设置读完再执行；派发挂在**主线程队列**上，保证先后顺序与旧版一致
        // （「开始」紧接「暂停/结束」时不能被乱序执行）。
        if (intent?.action != null) {
            scope.launch(Dispatchers.Main.immediate) {
                ready.await()
                if (destroyed) return@launch
                dispatch(intent)
            }
        }
        return android.app.Service.START_STICKY
    }

    private fun dispatch(intent: Intent) {
        when (intent.action) {
            ACTION_START -> {
                val subjectId = intent.getLongExtra(EXTRA_SUBJECT_ID, -1L).takeIf { it >= 0 }
                val subjectName = intent.getStringExtra(EXTRA_SUBJECT_NAME)
                val lock = intent.getBooleanExtra(EXTRA_LOCK, false)
                val minutes = intent.getIntExtra(EXTRA_MINUTES, -1).takeIf { it > 0 }
                startFocus(subjectId, subjectName, lock, minutes, null)
            }
            ACTION_RESTORE -> {
                val subjectName = intent.getStringExtra(EXTRA_SUBJECT_NAME)
                val remaining = intent.getLongExtra(EXTRA_REMAINING_MILLIS, 0L)
                val startedAt = intent.getLongExtra(EXTRA_STARTED_AT, System.currentTimeMillis())
                startFocus(null, subjectName, true, null, remaining, startedAt)
            }
            // 锁机期间的停止请求必须走紧急退出（PIN + 每日配额），
            // 未经验证的调用由 stopTimer 内部拒绝
            ACTION_STOP -> stopTimer()
            ACTION_ABORT -> stopTimer()
            ACTION_PAUSE -> pauseTimer()
            ACTION_RESUME -> resumeTimer()
        }
    }

    /**
     * 开始一次专注。
     * @param minutes 指定时长（一键 25/45/60）；null 表示用设置里的默认专注时长
     * @param remainingMillis 恢复会话时剩余毫秒；null 表示全新开始
     */
    private fun startFocus(
        subjectId: Long?,
        subjectName: String?,
        lock: Boolean,
        minutes: Int?,
        remainingMillis: Long?,
        startedAtWall: Long? = null
    ) {
        ensureEngine()
        pendingViolations.clear()
        // 新一轮专注重新计「是否见过锁屏」
        sawLockedSinceLaunch = false
        val now = SystemClock.elapsedRealtime()
        lastWallClock = System.currentTimeMillis()
        lastRealtime = now
        sessionStartedWall = startedAtWall ?: lastWallClock

        val planned = remainingMillis
            ?: ((minutes ?: config.focusMinutes).coerceIn(1, 240) * 60_000L)
        _state.value = engine.startFocus(subjectId, subjectName, now, lock, planned)
        // 观察渠道：调试与真机验收都靠这几行日志定位（不依赖界面渲染）
        android.util.Log.i(
            "SeedTime",
            "开始专注 planned=" + planned / 1000 + "s lock=" + lock + " subject=" + subjectName
        )

        if (lock) {
            activateLock()
        } else {
            maybeLaunchLockScreen("focus_start")
        }
        startForeground(NOTIFICATION_ID, buildNotification(_state.value))
        lastNotificationKey = notificationKey(_state.value)
        startTicking()
    }

    /**
     * `engine` 是 `lateinit`，由 [loadSettings] 在 [ready] 完成时赋值（失败分支也会赋一个默认配置的）。
     * 命令路径已保证先 `ready.await()`，所以这里实际上永远不会走到“未初始化”分支；
     * 保留它只是为了不依赖 `lateinit` 的全局隐式约定——当它不是热路径时，代价可以忽略。
     */
    private fun ensureEngine() {
        if (!::engine.isInitialized) {
            engine = TimerEngine(config)
        }
    }

    /**
     * 开启锁机：把白名单与锁定状态推给无障碍拦截服务，
     * 并持久化本次锁机会话（重启后据此恢复）。
     *
     * 状态写进 LockRuntime（进程级单例）而不只是推给服务实例：
     * 无障碍服务可能此刻尚未连接（刚授权 / 被系统杀后重建），推送会丢锁，读模式不会。
     */
    private fun activateLock() {
        scope.launch {
            val settings = ServiceLocator.settings(this@FocusTimerService)
            val list = settings.currentWhitelist()
            LockRuntime.setWhitelist(list)
            LockRuntime.setActive(true)
            LockAccessibilityService.instance?.updateWhitelist(list)
            LockAccessibilityService.instance?.setLockActive(true)
            settings.saveLockSession(
                startedAt = sessionStartedWall,
                plannedMillis = _state.value.plannedMillis,
                subjectName = _state.value.subjectName
            )
        }
        // 锁机模式必拉（无论展示开关）：这一次是从前台发起的启动，BAL 不会拦
        maybeLaunchLockScreen("activate_lock")
    }

    private fun startTicking() {
        tickJob?.cancel()
        tickJob = scope.launch {
            while (true) {
                delay(500)
                val now = SystemClock.elapsedRealtime()
                val wall = System.currentTimeMillis()

                // 防改时间：墙钟与单调时钟增量对比
                val drift = ClockGuard.check(wall - lastWallClock, now - lastRealtime)
                lastWallClock = wall
                lastRealtime = now
                if (drift.tampered) {
                    markDegraded()
                }

                val prev = _state.value
                if (!prev.running) continue
                var next = engine.advance(prev, now)

                // 状态已被并发替换（「结束专注」同步复位、或开了新一轮）就放弃这一轮：
                // 否则过期的推进结果会把界面又写回「专注进行中」，甚至再落一条账本。
                if (_state.value !== prev) continue

                when {
                    // 专注结束：落库并解除锁定
                    prev.phase == TimerPhase.FOCUSING && next.phase == TimerPhase.BREAKING -> {
                        android.util.Log.i(
                            "SeedTime",
                            "专注结束 elapsed=" + prev.elapsedMillis / 1000 + "s violations=" + prev.violationCount
                        )
                        persistSession(prev)
                        releaseLock()
                        notifyFocusDone(prev)
                    }
                    // 休息结束：进入下一轮专注，按设置决定是否重新上锁
                    prev.phase == TimerPhase.BREAKING && next.phase == TimerPhase.FOCUSING -> {
                        android.util.Log.i("SeedTime", "休息结束，进入下一轮专注")
                        // 新一轮 = 新的会话锚点，同时清掉上一轮已落库的违规流水。
                        // 不清会把上一轮的 startedAt 和违规算到这一轮头上。
                        sessionStartedWall = System.currentTimeMillis()
                        pendingViolations.clear()
                        if (lockEnabledInSettings) {
                            next = next.copy(lockActive = true)
                        }
                        _state.value = next
                        if (lockEnabledInSettings) {
                            activateLock()
                        }
                        continue
                    }
                }

                _state.value = next
                updateNotification()
            }
        }
    }

    private fun markDegraded() {
        _state.value = _state.value.copy(degraded = true)
    }

    /** 违规：记一次并把本次专注置为作废（Plan 决策 8） */
    fun registerViolation(packageName: String) {
        pendingViolations.add(packageName)
        val current = _state.value
        _state.value = current.copy(violationCount = pendingViolations.size)
    }

    /**
     * 暂停。只冻结计时，不解除锁机、不写账本、不作废本次专注。
     */
    fun pauseTimer() {
        val current = _state.value
        if (current.phase != TimerPhase.FOCUSING) return
        ensureEngine()
        _state.value = engine.pause(current, SystemClock.elapsedRealtime())
        updateNotification()
    }

    /** 恢复：接着刚才的剩余时间走，暂停时长不计入账本 */
    fun resumeTimer() {
        val current = _state.value
        if (current.phase != TimerPhase.PAUSED) return
        ensureEngine()
        val next = engine.resume(current, SystemClock.elapsedRealtime())
        _state.value = next
        // 恢复时把防改时间的基准重新对齐，否则暂停期间的时间差会被当成篡改
        lastWallClock = System.currentTimeMillis()
        lastRealtime = SystemClock.elapsedRealtime()
        updateNotification()
    }

    /** 到点落库。哈希链在 DAO 内同一事务完成。 */
    private suspend fun persistSession(state: TimerState) {
        val db = ServiceLocator.database(this@FocusTimerService)
        val actual = state.elapsedMillis
        val status = ViolationPolicy.finalStatus(state.violationCount)
        val entity = SessionEntity(
            subjectId = state.subjectId,
            plannedMinutes = (state.plannedMillis / 60000L).toInt(),
            startedAt = sessionStartedWall.takeIf { it > 0 } ?: System.currentTimeMillis() - actual,
            endedAt = System.currentTimeMillis(),
            actualMillis = actual,
            status = status,
            violationCount = state.violationCount,
            plannedBreakMinutes = config.shortBreakMinutes,
            prevHash = "",
            hash = "",
            source = SessionEntity.SOURCE_LIVE,
            pauseCount = state.pauseCount
        )
        val id = db.sessionDao().appendWithChain(entity)
        // 违规流水挂到真实 session 上（此前会用未落库的 0 号 id）
        pendingViolations.forEach { pkg ->
            db.violationDao().insert(
                ViolationEntity(
                    sessionId = id,
                    at = System.currentTimeMillis(),
                    packageName = pkg
                )
            )
        }
        pendingViolations.clear()
        ServiceLocator.settings(this@FocusTimerService).clearLockSession()
    }

    /**
     * 提前结束（用户主动停止或紧急退出）。
     *
     * 一律记为作废：只有自然到点（persistSession）才算完成。
     * 否则「结束专注」会拿一个 5 秒的会话换一次「完成次数」，账本就没有意义了。
     */
    fun stopTimer(verifiedEscape: Boolean = false) {
        val current = _state.value
        // 幂等闸门：连点「结束专注」、通知按钮与紧急退出可能在同一瞬间各触发一次，
        // 只处理第一次。判据直接看 phase，因为下面的复位是同步发生的：
        // 复位后 running 为 false，后续调用在这里就返回，不会各写一条账本。
        if (current.phase == TimerPhase.IDLE) {
            // 服务可能刚被 startService 唤起却无事可做，顺手收掉，避免留下空转实例
            stopSelf()
            return
        }
        // 锁机中只有校验过 PIN 与配额的紧急退出能结束专注。
        // 首页按钮、外部 action 等入口一律拒绝，避免绕过受控路径。
        if (!verifiedEscape && (current.lockActive || LockRuntime.active)) {
            android.util.Log.w("SeedTime", "锁机中拒绝未经紧急退出的停止请求")
            return
        }

        // 复位必须发生在任何可能再次触发的入口之前，所以先取快照、再做同步复位。
        // 快照里带上违规列表与墙钟起点：复位后 pendingViolations 会清空，
        // 期间若又开了新一次专注，也不会把新会话的违规挂到这条记录上。
        val violations = pendingViolations.toList()
        val startedAtWall = sessionStartedWall
        pendingViolations.clear()
        tickJob?.cancel()
        tickJob = null
        // 界面立刻回到空闲态「开始专注」，不等落库完成；
        // 复位位置也在 stopSelf() 之前，不会因为服务已停而执行不到。
        _state.value = TimerState()
        // 解锁同步做：落库可能要几十毫秒，锁不该拖着不放。
        // 放到落库协程末尾还有害——期间若已开新一轮专注，晚到的解锁会解掉新会话的锁。
        releaseLock()

        scope.launch {
            val db = ServiceLocator.database(this@FocusTimerService)
            val actual = current.elapsedMillis
            val status = ViolationPolicy.STATUS_ABORTED
            android.util.Log.i(
                "SeedTime",
                "提前结束 elapsed=" + current.elapsedMillis / 1000 + "s phase=" + current.phase
            )
            val entity = SessionEntity(
                subjectId = current.subjectId,
                plannedMinutes = (current.plannedMillis / 60000L).toInt(),
                startedAt = startedAtWall.takeIf { it > 0 } ?: System.currentTimeMillis() - actual,
                endedAt = System.currentTimeMillis(),
                actualMillis = actual,
                status = status,
                violationCount = current.violationCount,
                plannedBreakMinutes = 0,
                prevHash = "",
                hash = "",
                source = SessionEntity.SOURCE_LIVE,
                pauseCount = current.pauseCount
            )
            val id = db.sessionDao().appendWithChain(entity)
            violations.forEach { pkg ->
                db.violationDao().insert(
                    ViolationEntity(
                        sessionId = id,
                        at = System.currentTimeMillis(),
                        packageName = pkg
                    )
                )
            }
            // 落库期间若已经开了新一轮专注（界面一复位就能点「开始专注」），
            // 这两步必须让位：清锁机会话会抹掉新会话的锚点，
            // stopSelf 会直接杀掉正在跑新会话的服务。
            if (!_state.value.running) {
                ServiceLocator.settings(this@FocusTimerService).clearLockSession()
                stopSelf()
            }
        }
    }

    /** 完成提醒：只在「自然到点」时发（提前结束不算完成，也没有必要吵人一下） */
    private suspend fun notifyFocusDone(state: TimerState) {
        val settings = ServiceLocator.settings(this@FocusTimerService)
        // 静音时段：只静默，不丢通知——用户醒来还能看到「你完成了一次专注」
        val quiet = quietWindowNow(
            quietEnabled = settings.quietEnabled.first(),
            start = settings.quietStartMinute.first(),
            end = settings.quietEndMinute.first()
        )

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val minutes = (state.elapsedMillis / 60_000L).toInt().coerceAtLeast(1)
        // 休息时长按本次轮次算（长休 / 短休），与引擎的判定同源
        val breakMinutes = config.breakMinutesAfterFocus(state.cycleIndex)
        val builder = NotificationCompat.Builder(this, NotificationChannels.FOCUS_DONE)
            .setSmallIcon(R.drawable.ic_stat_seed)
            .setContentTitle(getString(R.string.notification_focus_done_title))
            .setContentText(
                getString(R.string.notification_focus_done_text, minutes, breakMinutes)
            )
            .setAutoCancel(true)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        if (quiet) {
            // setSilent 同时关掉声音与震动（包括渠道默认的震动）
            builder.setSilent(true)
        }

        val manager = getSystemService(NotificationManager::class.java) ?: return
        // 通知权限可能在自启动后被回收；发不出去也不该让计时协程崩掉
        runCatching { manager.notify(FOCUS_DONE_NOTIFICATION_ID, builder.build()) }
    }

    /** 是否落在静音时段内：时刻拆解与区间判定都复用既有纯函数，不在这里另写一份 */
    private fun quietWindowNow(quietEnabled: Boolean, start: Int, end: Int): Boolean {
        if (!quietEnabled) return false
        val minuteOfDay = ReminderRules.minuteOfDay(System.currentTimeMillis())
        return ReminderRules.inQuietWindow(minuteOfDay, start, end)
    }

    /** 解开锁机（休息期不锁机） */
    fun releaseLock() {
        _state.value = _state.value.copy(lockActive = false)
        LockRuntime.setActive(false)
        LockAccessibilityService.instance?.setLockActive(false)
    }

    /**
     * 是否该把专注页盖到锁屏上：锁机模式必拉，展示模式看开关。
     *
     * BAL 阶梯（如实写在 docs/locking-capability.md）：
     * - 无障碍服务在线时，系统把这个应用当作「已被系统绑定的服务」，后台 startActivity 通常能成功；
     * - 展示模式且无障碍关闭时，Android 10+ 会拦掉后台启动 Activity——这是平台限制，
     *   所以只记日志不崩，不能向用户承诺「熄屏后一定看得到」。
     */
    private fun maybeLaunchLockScreen(reason: String) {
        val state = _state.value
        if (!state.running) return
        val lockMode = isLockMode(state.lockActive, LockRuntime.active, scheduledEngaged = false)
        if (!lockMode && !lockScreenDisplayEnabled) return
        if (LockActivity.isShowing()) return
        launchLockActivity(reason)
    }

    /**
     * 拉起锁屏专注页。
     * 后台启动 Activity 受 Android 10+ BAL 限制，可能被拒；
     * 拦截与计时本身都不依赖这个界面，所以失败不阻断锁机。
     */
    private fun launchLockActivity(reason: String) {
        val intent = Intent(this, LockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        runCatching { startActivity(intent) }.onFailure {
            android.util.Log.w("SeedTime", "拉起专注页失败($reason): " + it.message)
        }
    }

    /**
     * 常驻通知：Android 16+ 走 ProgressStyle（可被提升为 Live Update，在锁屏 / AOD 上整条展开），
     * 低版本用 NotificationCompat 的线性进度兜底。
     *
     * 通知这条路线能画的东西就是「线性进度 + 文案 + 状态标 chip」，没有 RemoteViews：
     * 自定义布局会让 Live Update 直接丧失提升资格（而且 Android 12+ 上观感很差）。
     * 圆形进度环只能活在我们自己的 Activity 里。
     */
    private fun buildNotification(state: TimerState): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val paused = state.paused
        val title = getString(
            if (paused) R.string.notification_timer_paused_title
            else R.string.notification_timer_title
        )
        val remaining = formatCountdown(state.remainingMillis)
        val text = getString(
            if (paused) R.string.notification_timer_progress_paused else R.string.notification_timer_progress_text,
            remaining
        )
        val percent = (state.progress * 100f).toInt().coerceIn(0, 100)

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
            // ---- Android 16+：进度型通知，请求提升为 Live Update ----
            //
            // 提升要求（官方文档）：ongoing、有 contentTitle、不用自定义 RemoteViews、
            // 不 setColorized、渠道不是 IMPORTANCE_MIN、不是组摘要。当前都满足。
            //
            // requestPromotedOngoing 在 API 36.1 才以方法形式出现，但 36.1 的 SDK_INT 仍是 36，
            // 编译期无法区分 36.0 / 36.1——直接调方法会在 36.0 设备上 NoSuchMethodError。
            // 所以一律用 extras 的字符串键（新系统认，旧系统忽略）。
            val builder = Notification.Builder(this, NotificationChannels.TIMER)
                .setSmallIcon(R.drawable.ic_stat_seed)
                .setContentTitle(title)
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setStyle(
                    Notification.ProgressStyle()
                        .setProgress(percent)
                        .setProgressSegments(
                            listOf(Notification.ProgressStyle.Segment(100))
                        )
                )
                .setShortCriticalText(
                    if (paused) getString(R.string.notification_short_paused)
                    else getString(
                        R.string.notification_short_remaining,
                        ((state.remainingMillis + 59_999L) / 60_000L).toInt().coerceAtLeast(0)
                    )
                )
                .addExtras(
                    Bundle().apply { putBoolean("android.requestPromotedOngoing", true) }
                )
            val notification = builder.build()
            logPromotion(notification)
            notification
        } else {
            // ---- 低版本：普通常驻进度通知 ----
            NotificationCompat.Builder(this, NotificationChannels.TIMER)
                .setSmallIcon(R.drawable.ic_stat_seed)
                .setContentTitle(title)
                .setContentText(text)
                .setProgress(100, percent, false)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setContentIntent(open)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .build()
        }
    }

    /**
     * 把「这条通知到底具不具备被提升为 Live Update 的条件」写进日志。
     *
     * 真机验收 N15 只靠它判定（本机与 CI 都没有 36.1 设备）：两个 API 都是 API 36 起的，
     * 而这个函数只会在 `SDK_INT >= 36` 的分支里被调用。
     * 注意它只报告**系统层面**的结论：用户仍可能在系统设置里单独关掉本应用的 Live Update。
     */
    private fun logPromotion(notification: Notification) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.BAKLAVA) return
        val manager = getSystemService(NotificationManager::class.java)
        android.util.Log.i(
            "SeedTime",
            "计时通知：可提升=" + notification.hasPromotableCharacteristics() +
                " 允许提升=" + (manager?.canPostPromotedNotifications() ?: false)
        )
    }

    /**
     * 推送通知。节流到「剩余秒数 / 阶段 / 是否暂停真的变了」才重建：
     * tick 是 500ms 一次，不节流就是每秒两次跨进程 binder 调用。
     */
    private fun updateNotification(force: Boolean = false) {
        val state = _state.value
        val key = notificationKey(state)
        if (!force && key == lastNotificationKey) return
        lastNotificationKey = key
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(state))
    }

    /** 通知的「内容指纹」：这三个值没变就没必要重建通知 */
    private fun notificationKey(state: TimerState): String =
        "${state.phase}|${state.paused}|${state.remainingMillis / 1000L}"

    override fun onDestroy() {
        destroyed = true
        tickJob?.cancel()
        tickJob = null
        // 亮屏 / 熄屏 / 解锁广播必须反注册：服务会反复创建销毁，漏一次就是一份泄漏的接收器
        runCatching { unregisterReceiver(screenStateReceiver) }
        lastNotificationKey = null
        // releaseLock 只是给几个 volatile 标记赋值，同步调用即可，
        // 原来包在 scope.launch 里，服务已经销毁后协程可能来不及执行。
        releaseLock()
        // 进程级状态归零：stopSelf 自停与系统回收两条路径都会走到这里。
        // 不复位的话首页会一直停在「专注进行中」，再次点击还会重复落库。
        _state.value = TimerState()
        instance = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): android.os.IBinder? = null
}
