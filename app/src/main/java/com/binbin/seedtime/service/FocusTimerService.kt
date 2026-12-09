package com.binbin.seedtime.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Intent
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import com.binbin.seedtime.MainActivity
import com.binbin.seedtime.R
import com.binbin.seedtime.data.db.SessionEntity
import com.binbin.seedtime.data.db.ViolationEntity
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.lock.ViolationPolicy
import com.binbin.seedtime.domain.timer.ClockGuard
import com.binbin.seedtime.domain.timer.PomodoroConfig
import com.binbin.seedtime.domain.timer.TimerEngine
import com.binbin.seedtime.domain.timer.TimerPhase
import com.binbin.seedtime.domain.timer.TimerState
import com.binbin.seedtime.ui.lockui.LockActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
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

    /** 用于防改时间的漂移检测基准 */
    private var lastWallClock = 0L
    private var lastRealtime = 0L

    override fun onCreate() {
        super.onCreate()
        instance = this
        scope.launch {
            val settings = ServiceLocator.settings(this@FocusTimerService)
            config = PomodoroConfig(
                focusMinutes = settings.focusMinutes.first(),
                shortBreakMinutes = settings.shortBreakMinutes.first(),
                longBreakMinutes = settings.longBreakMinutes.first(),
                longBreakEvery = settings.longBreakEvery.first()
            )
            engine = TimerEngine(config)
            lockEnabledInSettings = settings.currentLockEnabled()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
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
        return android.app.Service.START_STICKY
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

        if (lock) activateLock()
        startForeground(NOTIFICATION_ID, buildNotification())
        startTicking()
    }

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
        launchLockActivity()
    }

    /**
     * 拉起锁机全屏界面。
     * 后台启动 Activity 受 Android 10+ BAL 限制，可能被拒；
     * 拦截本身不依赖这个界面（靠无障碍覆盖层），所以失败不阻断锁机。
     */
    private fun launchLockActivity() {
        val intent = Intent(this, LockActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        runCatching { startActivity(intent) }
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

    /** 解除锁机（休息期不锁机） */
    fun releaseLock() {
        _state.value = _state.value.copy(lockActive = false)
        LockRuntime.setActive(false)
        LockAccessibilityService.instance?.setLockActive(false)
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val paused = _state.value.paused
        return NotificationCompat.Builder(this, NotificationChannels.TIMER)
            .setSmallIcon(R.drawable.ic_stat_seed)
            .setContentTitle(
                getString(
                    if (paused) R.string.notification_timer_paused_title
                    else R.string.notification_timer_title
                )
            )
            .setContentText(
                getString(
                    if (paused) R.string.notification_timer_paused_text
                    else R.string.notification_timer_text
                )
            )
            .setOngoing(true)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .build()
    }

    private fun updateNotification() {
        val manager = getSystemService(android.app.NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification())
    }

    override fun onDestroy() {
        tickJob?.cancel()
        tickJob = null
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
