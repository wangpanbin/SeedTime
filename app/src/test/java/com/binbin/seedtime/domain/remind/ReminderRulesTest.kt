package com.binbin.seedtime.domain.remind

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 提醒决策：静音时段、习惯时段、久坐阈值、遗忘回归、D-Day 强度 */
class ReminderRulesTest {

    private fun input(
        minute: Int = 20 * 60,
        checkedIn: Boolean = false,
        daysSince: Int? = null,
        continuous: Int = 0,
        daysToDday: Int? = null,
        quiet: Boolean = false
    ) = ReminderInput(
        minuteOfDay = minute,
        checkedInToday = checkedIn,
        daysSinceLastSession = daysSince,
        continuousFocusMinutes = continuous,
        daysToDday = daysToDday,
        habitWindowStart = 19 * 60,
        habitWindowEnd = 22 * 60,
        quietEnabled = quiet,
        quietStart = 23 * 60,
        quietEnd = 7 * 60
    )

    @Test
    fun `静音时段跨零点判断`() {
        assertTrue(ReminderRules.inQuietWindow(23 * 60 + 30, 23 * 60, 7 * 60))
        assertTrue(ReminderRules.inQuietWindow(2 * 60, 23 * 60, 7 * 60))
        assertFalse(ReminderRules.inQuietWindow(12 * 60, 23 * 60, 7 * 60))
        assertFalse(ReminderRules.inQuietWindow(7 * 60, 23 * 60, 7 * 60))
    }

    @Test
    fun `不跨零点的静音时段`() {
        assertTrue(ReminderRules.inQuietWindow(13 * 60, 12 * 60, 14 * 60))
        assertFalse(ReminderRules.inQuietWindow(15 * 60, 12 * 60, 14 * 60))
    }

    @Test
    fun `静音时段内一条提醒都不发`() {
        val decisions = ReminderRules.evaluate(
            input = input(minute = 23 * 60 + 30, continuous = 90, daysSince = 5, daysToDday = 2, quiet = true),
            habitEnabled = true,
            breakEnabled = true,
            regressionEnabled = true,
            ddayEnabled = true
        )
        assertTrue(decisions.isEmpty())
    }

    @Test
    fun `习惯提醒只在习惯时段且今天没打卡`() {
        assertNotNullDecision(ReminderRules.habitReminder(input(minute = 20 * 60), enabled = true))
        assertNull(ReminderRules.habitReminder(input(minute = 10 * 60), enabled = true))
        assertNull(ReminderRules.habitReminder(input(minute = 20 * 60, checkedIn = true), enabled = true))
        assertNull(ReminderRules.habitReminder(input(minute = 20 * 60), enabled = false))
    }

    @Test
    fun `久坐提醒到阈值才发`() {
        assertNull(ReminderRules.breakReminder(input(continuous = 49), enabled = true))
        assertNotNullDecision(ReminderRules.breakReminder(input(continuous = 50), enabled = true))
        assertNull(ReminderRules.breakReminder(input(continuous = 90), enabled = false))
    }

    @Test
    fun `遗忘回归需要连续两天没学`() {
        assertNull(ReminderRules.regressionReminder(input(daysSince = 1), enabled = true))
        assertNotNullDecision(ReminderRules.regressionReminder(input(daysSince = 2), enabled = true))
        // 从未专注过时不打扰
        assertNull(ReminderRules.regressionReminder(input(daysSince = null), enabled = true))
    }

    @Test
    fun `D-Day 强度分级`() {
        assertEquals(0, ReminderRules.ddayIntensity(null))
        assertEquals(3, ReminderRules.ddayIntensity(1))
        assertEquals(3, ReminderRules.ddayIntensity(3))
        assertEquals(2, ReminderRules.ddayIntensity(7))
        assertEquals(1, ReminderRules.ddayIntensity(14))
        assertEquals(0, ReminderRules.ddayIntensity(30))
    }

    @Test
    fun `D-Day 太远不发提醒`() {
        assertNull(ReminderRules.ddayReminder(input(daysToDday = 30), enabled = true))
        assertNotNullDecision(ReminderRules.ddayReminder(input(daysToDday = 5), enabled = true))
    }

    @Test
    fun `四类开关独立生效`() {
        val all = ReminderRules.evaluate(
            input = input(minute = 20 * 60, checkedIn = true, continuous = 60, daysSince = 5, daysToDday = 2),
            habitEnabled = true,
            breakEnabled = true,
            regressionEnabled = true,
            ddayEnabled = true
        )
        // 今天已打卡所以没有习惯提醒，其余三类各一条
        assertEquals(3, all.size)
        assertFalse(all.any { it.type == ReminderType.HABIT })

        val onlyDday = ReminderRules.evaluate(
            input = input(minute = 20 * 60, checkedIn = true, continuous = 60, daysSince = 5, daysToDday = 2),
            habitEnabled = false,
            breakEnabled = false,
            regressionEnabled = false,
            ddayEnabled = true
        )
        assertEquals(listOf(ReminderType.DDAY), onlyDday.map { it.type })
    }

    @Test
    fun `当天第几分钟换算正确`() {
        val utc = java.util.TimeZone.getTimeZone("UTC")
        val cal = java.util.Calendar.getInstance(utc)
        cal.clear()
        cal.set(2026, 2, 10, 13, 45, 0)
        assertEquals(13 * 60 + 45, ReminderRules.minuteOfDay(cal.timeInMillis, utc))
    }

    private fun assertNotNullDecision(decision: ReminderDecision?) {
        assertTrue("期望产生一条提醒", decision != null)
    }

    @Test
    fun `提醒只携带模板参数不携带文案`() {
        // 领域层不得出现界面文案：标题/正文由 service 层从 strings.xml 组装，
        // 这里只验证「模板要填的那个数」是正确的。
        assertEquals(50, ReminderRules.breakReminder(input(continuous = 50), enabled = true)?.value)
        assertEquals(3, ReminderRules.regressionReminder(input(daysSince = 3), enabled = true)?.value)
        assertEquals(5, ReminderRules.ddayReminder(input(daysToDday = 5), enabled = true)?.value)
        assertNull(ReminderRules.habitReminder(input(minute = 20 * 60), enabled = true)?.value)
    }
}
