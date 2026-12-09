package com.binbin.seedtime.domain.achieve

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 成就引擎：进度换算与「只发新解锁」 */
class AchievementRulesTest {

    private fun input(
        streak: Int = 0,
        hours: Int = 0,
        sessions: Int = 0,
        subjects: Int = 0,
        ddays: Int = 0
    ) = AchievementInput(streak, hours, sessions, subjects, ddays)

    @Test
    fun `每个成就各自对应一个指标`() {
        val rules = AchievementRules.ALL.associateBy { it.code }
        val data = input(streak = 9, hours = 12, sessions = 30, subjects = 4, ddays = 2)

        assertEquals(9, AchievementRules.progress(rules.getValue("streak_7"), data))
        assertEquals(9, AchievementRules.progress(rules.getValue("streak_30"), data))
        assertEquals(12, AchievementRules.progress(rules.getValue("hours_10"), data))
        assertEquals(12, AchievementRules.progress(rules.getValue("hours_100"), data))
        assertEquals(30, AchievementRules.progress(rules.getValue("sessions_100"), data))
        assertEquals(4, AchievementRules.progress(rules.getValue("subjects_5"), data))
        assertEquals(2, AchievementRules.progress(rules.getValue("dday_3"), data))
    }

    @Test
    fun `达成条件即解锁`() {
        val newly = AchievementRules.evaluate(input(streak = 7), previouslyUnlocked = emptySet())
        assertTrue(newly.any { it.code == "streak_7" })
        // 30 天还没到
        assertTrue(newly.none { it.code == "streak_30" })
    }

    @Test
    fun `已解锁不会重复返回`() {
        val newly = AchievementRules.evaluate(
            input(streak = 40, hours = 120, sessions = 120, subjects = 6, ddays = 3),
            previouslyUnlocked = setOf("streak_7", "streak_30")
        )
        assertTrue(newly.none { it.code == "streak_7" || it.code == "streak_30" })
        assertEquals(5, newly.size)
    }

    @Test
    fun `刚好等于目标值也算达成`() {
        val newly = AchievementRules.evaluate(input(sessions = 100), previouslyUnlocked = emptySet())
        assertEquals(listOf("sessions_100"), newly.map { it.code })
    }

    @Test
    fun `空数据不解锁任何成就`() {
        assertTrue(AchievementRules.evaluate(input(), emptySet()).isEmpty())
    }

    @Test
    fun `成就定义唯一且带目标值`() {
        val codes = AchievementRules.ALL.map { it.code }
        assertEquals(codes.size, codes.toSet().size)
        // 领域层只持有 code + target，界面文案由 util/AchievementText 映射到 strings.xml
        assertTrue(AchievementRules.ALL.all { it.target > 0 && it.code.isNotBlank() })
    }
}
