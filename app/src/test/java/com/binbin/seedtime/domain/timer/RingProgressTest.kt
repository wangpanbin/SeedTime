package com.binbin.seedtime.domain.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 锁屏专注页进度环的几何护栏：除零、越界、方向（满环递减） */
class RingProgressTest {

    private val delta = 0.0001f

    @Test
    fun `刚开始时是满环`() {
        assertEquals(1f, RingProgress.remainingFraction(25 * 60_000L, 25 * 60_000L), delta)
        assertEquals(360f, RingProgress.sweepDegrees(25 * 60_000L, 25 * 60_000L), delta)
    }

    @Test
    fun `走到一半时环也剩一半`() {
        assertEquals(0.5f, RingProgress.remainingFraction(30_000L, 60_000L), delta)
        assertEquals(180f, RingProgress.sweepDegrees(30_000L, 60_000L), delta)
    }

    @Test
    fun `到点归零`() {
        assertEquals(0f, RingProgress.remainingFraction(0L, 60_000L), delta)
        assertEquals(0f, RingProgress.sweepDegrees(0L, 60_000L), delta)
    }

    @Test
    fun `计划时长为零或负数时不产生 NaN`() {
        // 分母为 0 是最危险的一条：算出 NaN 会让 drawArc 画出整屏空白
        assertEquals(0f, RingProgress.remainingFraction(60_000L, 0L), delta)
        assertEquals(0f, RingProgress.remainingFraction(60_000L, -1L), delta)
        assertTrue(RingProgress.sweepDegrees(60_000L, 0L).isFinite())
    }

    @Test
    fun `越界值被夹到 0 到 1`() {
        // 剩余时间比计划还长（时钟回拨 / 恢复会话异常）
        assertEquals(1f, RingProgress.remainingFraction(120_000L, 60_000L), delta)
        // 剩余时间为负（点击暂停瞬间的差值抖动）
        assertEquals(0f, RingProgress.remainingFraction(-5_000L, 60_000L), delta)
    }

    @Test
    fun `环随时间单调变短`() {
        val planned = 25 * 60_000L
        var previous = RingProgress.sweepDegrees(planned, planned)
        for (minute in 1..25) {
            val sweep = RingProgress.sweepDegrees(planned - minute * 60_000L, planned)
            assertTrue("第 $minute 分钟的环必须比上一分钟短", sweep < previous)
            previous = sweep
        }
    }
}
