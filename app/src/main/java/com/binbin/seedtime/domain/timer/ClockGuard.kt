package com.binbin.seedtime.domain.timer

import kotlin.math.abs

/**
 * 时钟漂移检测（Plan：防改系统时间只能尽力而为，是风控提示不是安全边界）。
 *
 * 原理：单调时钟（elapsedRealtime 语义）不受用户改系统时间影响，
 * 而墙钟（currentTimeMillis）会。若两者增量出现显著偏差，说明墙钟被改过。
 */
object ClockGuard {

    /** 允许的漂移阈值（毫秒）。系统 NTP 校时通常在秒级，留 30 秒余量。 */
    const val TOLERANCE_MILLIS = 30_000L

    data class DriftResult(
        val driftMillis: Long,
        val tampered: Boolean
    )

    /**
     * @param wallDelta 墙钟增量
     * @param monotonicDelta 单调时钟增量
     */
    fun check(wallDelta: Long, monotonicDelta: Long): DriftResult {
        val drift = wallDelta - monotonicDelta
        return DriftResult(drift, abs(drift) > TOLERANCE_MILLIS)
    }

    /**
     * 恢复计时状态：重启后单调时钟归零，无法直接用原锚点。
     * 退化为「上次已知墙钟 + 已流逝时长」，并标记降级。
     */
    fun recover(
        savedAnchorWallClock: Long,
        savedElapsedMillis: Long,
        plannedMillis: Long,
        nowWallClock: Long
    ): TimerState {
        val elapsed = (nowWallClock - savedAnchorWallClock).coerceAtLeast(0L)
        val remaining = (plannedMillis - elapsed).coerceAtLeast(0L)
        return TimerState(
            phase = TimerPhase.FOCUSING,
            plannedMillis = plannedMillis,
            remainingMillis = remaining,
            elapsedMillis = elapsed,
            degraded = true,
            anchorWallClock = savedAnchorWallClock,
            anchorRealtime = 0L
        )
    }
}
