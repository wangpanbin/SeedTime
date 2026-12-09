package com.binbin.seedtime.domain.goal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 时长目标：达标判定与差额计算。 */
class GoalRulesTest {

    @Test
    fun `达到配额算达标`() {
        val progress = GoalRules.evaluate(quotaMinutes = 60, actualMillis = 60 * 60_000L)
        assertTrue(progress.achieved)
        assertEquals(0L, progress.remainingMillis)
        assertEquals(1f, progress.ratio, 0.0001f)
    }

    @Test
    fun `没达到如实显示差额`() {
        val progress = GoalRules.evaluate(quotaMinutes = 60, actualMillis = 25 * 60_000L)
        assertFalse(progress.achieved)
        assertEquals(35 * 60_000L, progress.remainingMillis)
        assertEquals(35L, progress.remainingMillis / 60_000L)
    }

    @Test
    fun `超过配额时差额为 0 不出现负数`() {
        val progress = GoalRules.evaluate(quotaMinutes = 30, actualMillis = 90 * 60_000L)
        assertTrue(progress.achieved)
        assertEquals(0L, progress.remainingMillis)
    }

    @Test
    fun `没设目标时既不算达标也不算落后`() {
        val progress = GoalRules.evaluate(quotaMinutes = 0, actualMillis = 120 * 60_000L)
        assertFalse(progress.achieved)
        assertEquals(0f, progress.ratio, 0.0001f)
        assertFalse(FocusQuota().hasAnyGoal)
        assertTrue(FocusQuota(dayMinutes = 10).hasAnyGoal)
    }

    @Test
    fun `三个口径一起算且互不影响`() {
        val goals = GoalRules.evaluateAll(
            quota = FocusQuota(dayMinutes = 60, weekMinutes = 300, monthMinutes = 1200),
            dayMillis = 30 * 60_000L,
            weekMillis = 400 * 60_000L,
            monthMillis = 900 * 60_000L
        )
        assertFalse(goals.day.achieved)
        assertTrue(goals.week.achieved)
        assertFalse(goals.month.achieved)
        assertEquals(30L, goals.day.remainingMillis / 60_000L)
        assertEquals(300L, goals.month.remainingMillis / 60_000L)
    }
}
