package com.binbin.seedtime.domain.timer

/**
 * 计时状态机（Plan 状态语义）：IDLE → FOCUSING ↔ PAUSED → BREAKING → IDLE。
 * LOCKED 不是独立状态值，而是 FOCUSING 下的一个标记（是否锁机由设置决定）。
 *
 * PAUSED 是 v2 新增的第四个状态：暂停期间不推进、不计入账本，
 * 锁机不解除（暂停不等于放弃，不触发违规后果）。
 */
enum class TimerPhase { IDLE, FOCUSING, PAUSED, BREAKING }

/** 计时状态快照。UI 只读，不反写。 */
data class TimerState(
    val phase: TimerPhase = TimerPhase.IDLE,
    val plannedMillis: Long = 0L,
    val remainingMillis: Long = 0L,
    val elapsedMillis: Long = 0L,
    val subjectId: Long? = null,
    val subjectName: String? = null,
    val lockActive: Boolean = false,
    val violationCount: Int = 0,
    val cycleIndex: Int = 0,
    val degraded: Boolean = false,
    val anchorRealtime: Long = 0L,
    val anchorWallClock: Long = 0L,
    /** 本次专注累计暂停时长（毫秒），不计入账本 */
    val pausedMillis: Long = 0L,
    /** 本次专注已完成的暂停次数（恢复时 +1） */
    val pauseCount: Int = 0,
    /** 当前这一段暂停的起点；不在暂停中时为 0 */
    val pauseStartedRealtime: Long = 0L
) {
    val running: Boolean get() = phase != TimerPhase.IDLE

    val paused: Boolean get() = phase == TimerPhase.PAUSED

    /** 进度 0f..1f，专注与休息都用它驱动环形进度 */
    val progress: Float
        get() = if (plannedMillis <= 0L) 0f
        else ((elapsedMillis.toDouble() / plannedMillis.toDouble()).coerceIn(0.0, 1.0)).toFloat()
}

/** 番茄比例配置 */
data class PomodoroConfig(
    val focusMinutes: Int = 25,
    val shortBreakMinutes: Int = 5,
    val longBreakMinutes: Int = 15,
    val longBreakEvery: Int = 4
) {
    // 休息走长休还是短休，由 breakMinutesAfterFocus 按轮次决定（每 longBreakEvery 轮一次长休）。

    fun breakMinutesAfterFocus(cycleIndex: Int): Int =
        if (longBreakEvery > 0 && (cycleIndex + 1) % longBreakEvery == 0) longBreakMinutes
        else shortBreakMinutes
}

/**
 * 计时引擎：纯逻辑，不依赖 Android 框架，便于 JVM 单元测试。
 *
 * 计时基准用单调时钟（elapsedRealtime 语义），不受用户改系统时间影响。
 * 这里以注入的 nowRealtime 表示，测试可完全控制时间流逝。
 */
class TimerEngine(private val config: PomodoroConfig) {

    /**
     * 由锚点与当前单调时钟计算剩余时间。
     * anchorRealtime = 开始专注时的单调时钟读数。
     */
    fun remaining(anchorRealtime: Long, plannedMillis: Long, nowRealtime: Long): Long {
        val elapsed = (nowRealtime - anchorRealtime).coerceAtLeast(0L)
        return (plannedMillis - elapsed).coerceAtLeast(0L)
    }

    fun elapsed(anchorRealtime: Long, nowRealtime: Long): Long =
        (nowRealtime - anchorRealtime).coerceAtLeast(0L)

    /** 专注是否到点 */
    fun isFocusFinished(anchorRealtime: Long, plannedMillis: Long, nowRealtime: Long): Boolean =
        remaining(anchorRealtime, plannedMillis, nowRealtime) == 0L

    /** 下一阶段的计划时长（毫秒） */
    fun nextPlannedMillis(phase: TimerPhase, cycleIndex: Int): Long {
        val minutes = when (phase) {
            TimerPhase.FOCUSING -> config.focusMinutes
            TimerPhase.BREAKING -> config.breakMinutesAfterFocus(cycleIndex)
            TimerPhase.IDLE, TimerPhase.PAUSED -> 0
        }
        return minutes * 60_000L
    }

    /**
     * 暂停：冻结剩余时间与已用时间。
     * 锚点不动，恢复时再把锚点后移暂停的时长，
     * 这样单调时钟基准不变，暂停期间不计入账本。
     */
    fun pause(state: TimerState, nowRealtime: Long): TimerState {
        if (state.phase != TimerPhase.FOCUSING) return state
        return state.copy(
            phase = TimerPhase.PAUSED,
            remainingMillis = remaining(state.anchorRealtime, state.plannedMillis, nowRealtime),
            elapsedMillis = elapsed(state.anchorRealtime, nowRealtime),
            // 计数发生在"按下暂停"那一刻：「暂停后直接结束」也要能看到暂停次数
            pauseCount = state.pauseCount + 1,
            pauseStartedRealtime = nowRealtime
        )
    }

    /** 恢复：把锚点后移暂停掉的时长，剩余时间接着刚才继续 */
    fun resume(state: TimerState, nowRealtime: Long): TimerState {
        if (state.phase != TimerPhase.PAUSED) return state
        val pausedFor = (nowRealtime - state.pauseStartedRealtime).coerceAtLeast(0L)
        return state.copy(
            phase = TimerPhase.FOCUSING,
            anchorRealtime = state.anchorRealtime + pausedFor,
            pausedMillis = state.pausedMillis + pausedFor,
            pauseStartedRealtime = 0L
        )
    }

    /**
     * 推进状态机。返回新状态。
     * 休息期不锁机（Plan 默认项）。
     */
    fun advance(state: TimerState, nowRealtime: Long): TimerState {
        return when (state.phase) {
            TimerPhase.IDLE -> state
            // 暂停中不推进：剩余时间冻结，锁机不动
            TimerPhase.PAUSED -> state
            TimerPhase.FOCUSING -> {
                if (isFocusFinished(state.anchorRealtime, state.plannedMillis, nowRealtime)) {
                    val nextCycle = state.cycleIndex + 1
                    val breakMillis = nextPlannedMillis(TimerPhase.BREAKING, state.cycleIndex)
                    state.copy(
                        phase = TimerPhase.BREAKING,
                        plannedMillis = breakMillis,
                        remainingMillis = breakMillis,
                        elapsedMillis = 0L,
                        anchorRealtime = nowRealtime,
                        lockActive = false,
                        cycleIndex = nextCycle
                    )
                } else {
                    val remaining = remaining(state.anchorRealtime, state.plannedMillis, nowRealtime)
                    state.copy(
                        remainingMillis = remaining,
                        elapsedMillis = elapsed(state.anchorRealtime, nowRealtime)
                    )
                }
            }
            TimerPhase.BREAKING -> {
                if (isFocusFinished(state.anchorRealtime, state.plannedMillis, nowRealtime)) {
                    val focusMillis = nextPlannedMillis(TimerPhase.FOCUSING, state.cycleIndex)
                    // lockActive 交给上层服务决定：下一轮是否重新上锁取决于设置里的锁机开关
                    state.copy(
                        phase = TimerPhase.FOCUSING,
                        plannedMillis = focusMillis,
                        remainingMillis = focusMillis,
                        elapsedMillis = 0L,
                        anchorRealtime = nowRealtime
                    )
                } else {
                    state.copy(
                        remainingMillis = remaining(state.anchorRealtime, state.plannedMillis, nowRealtime),
                        elapsedMillis = elapsed(state.anchorRealtime, nowRealtime)
                    )
                }
            }
        }
    }

    /**
     * 开始一次专注。
     * @param plannedMillis 本次专注计划时长（一键 25/45/60 可覆盖默认配置）
     */
    fun startFocus(
        subjectId: Long?,
        subjectName: String?,
        nowRealtime: Long,
        lockActive: Boolean,
        plannedMillis: Long
    ): TimerState {
        val planned = plannedMillis
        return TimerState(
            phase = TimerPhase.FOCUSING,
            plannedMillis = planned,
            remainingMillis = planned,
            elapsedMillis = 0L,
            subjectId = subjectId,
            subjectName = subjectName,
            lockActive = lockActive,
            cycleIndex = 0,
            anchorRealtime = nowRealtime,
            anchorWallClock = 0L
        )
    }
}
