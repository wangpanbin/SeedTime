package com.binbin.seedtime.domain.lock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 定时锁机窗口：跨零点、起止相同、时长与误差说明。 */
class ScheduledLockWindowTest {

    @Test
    fun `普通窗口按起点含终点不含判断`() {
        val window = ScheduledLockWindow.Window(startMinute = 9 * 60, endMinute = 12 * 60)
        assertTrue(ScheduledLockWindow.isWithin(window, 9 * 60))
        assertTrue(ScheduledLockWindow.isWithin(window, 11 * 60 + 59))
        assertFalse(ScheduledLockWindow.isWithin(window, 12 * 60))
        assertFalse(ScheduledLockWindow.isWithin(window, 8 * 60 + 59))
    }

    @Test
    fun `跨零点窗口覆盖午夜两侧`() {
        val window = ScheduledLockWindow.Window(startMinute = 23 * 60, endMinute = 7 * 60)
        assertTrue(ScheduledLockWindow.crossesMidnight(23 * 60, 7 * 60))
        assertTrue(ScheduledLockWindow.isWithin(window, 23 * 60))
        assertTrue(ScheduledLockWindow.isWithin(window, 23 * 60 + 30))
        assertTrue(ScheduledLockWindow.isWithin(window, 0))
        assertTrue(ScheduledLockWindow.isWithin(window, 6 * 60 + 59))
        assertFalse(ScheduledLockWindow.isWithin(window, 7 * 60))
        assertFalse(ScheduledLockWindow.isWithin(window, 12 * 60))
    }

    @Test
    fun `起止相同视为未配置不会整天锁死`() {
        val window = ScheduledLockWindow.Window(startMinute = 8 * 60, endMinute = 8 * 60)
        assertFalse(ScheduledLockWindow.isWithin(window, 8 * 60))
        assertFalse(ScheduledLockWindow.isWithin(window, 20 * 60))
        assertEquals(0, ScheduledLockWindow.durationMinutes(window))
    }

    @Test
    fun `跨零点窗口时长按跨天算`() {
        val window = ScheduledLockWindow.Window(startMinute = 23 * 60, endMinute = 7 * 60)
        assertEquals(8 * 60, ScheduledLockWindow.durationMinutes(window))
    }

    @Test
    fun `检查周期与误差说明一致`() {
        assertEquals(15, ScheduledLockWindow.CHECK_PERIOD_MINUTES)
        assertEquals(15, ScheduledLockWindow.deviationLabelMinutes())
    }

    @Test
    fun `一天内分钟数换算`() {
        assertEquals(0, ScheduledLockWindow.minuteOfDay(0, 0))
        assertEquals(23 * 60 + 59, ScheduledLockWindow.minuteOfDay(23, 59))
    }
}
