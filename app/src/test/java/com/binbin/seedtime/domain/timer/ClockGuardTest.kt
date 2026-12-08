package com.binbin.seedtime.domain.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 时钟风控：改系统时间检测（尽力而为，不是安全边界）与重启恢复 */
class ClockGuardTest {

    @Test
    fun `墙钟与单调时钟同步时不算异常`() {
        val result = ClockGuard.check(wallDelta = 10_000L, monotonicDelta = 10_000L)
        assertFalse(result.tampered)
        assertEquals(0L, result.driftMillis)
    }

    @Test
    fun `秒级 NTP 校时仍在容差内`() {
        assertFalse(ClockGuard.check(wallDelta = 15_000L, monotonicDelta = 5_000L).tampered)
        assertFalse(ClockGuard.check(wallDelta = -10_000L, monotonicDelta = 5_000L).tampered)
    }

    @Test
    fun `墙钟被前调会被识别`() {
        val result = ClockGuard.check(wallDelta = 60 * 60_000L, monotonicDelta = 1_000L)
        assertTrue(result.tampered)
    }

    @Test
    fun `墙钟被回拨会被识别`() {
        val result = ClockGuard.check(wallDelta = -60 * 60_000L, monotonicDelta = 1_000L)
        assertTrue(result.tampered)
    }

    @Test
    fun `重启后按墙钟恢复剩余时间`() {
        val planned = 25 * 60_000L
        val anchorWall = 1_700_000_000_000L
        val state = ClockGuard.recover(
            savedAnchorWallClock = anchorWall,
            savedElapsedMillis = 0L,
            plannedMillis = planned,
            nowWallClock = anchorWall + 5 * 60_000L
        )
        assertEquals(TimerPhase.FOCUSING, state.phase)
        assertEquals(20 * 60_000L, state.remainingMillis)
        assertEquals(5 * 60_000L, state.elapsedMillis)
        // 单调时钟归零，状态必须标记为降级，UI 才能如实提示
        assertTrue(state.degraded)
    }

    @Test
    fun `恢复时若已超时则剩余为零`() {
        val state = ClockGuard.recover(
            savedAnchorWallClock = 1_000L,
            savedElapsedMillis = 0L,
            plannedMillis = 60_000L,
            nowWallClock = 1_000L + 90_000L
        )
        assertEquals(0L, state.remainingMillis)
    }
}
