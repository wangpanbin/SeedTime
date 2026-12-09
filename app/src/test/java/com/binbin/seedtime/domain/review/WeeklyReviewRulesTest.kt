package com.binbin.seedtime.domain.review

import com.binbin.seedtime.domain.task.TaskStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * 每周回顾：完成与未完成任务归集、专注时长汇总、断档天数、Markdown 报告里的数字。
 * 断言数字本身，不只断言字符串相等。
 */
class WeeklyReviewRulesTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    private fun at(year: Int, month: Int, day: Int, hour: Int = 12): Long {
        val cal = Calendar.getInstance(utc)
        cal.clear()
        cal.set(year, month - 1, day, hour, 0, 0)
        return cal.timeInMillis
    }

    private val weekStart = at(2026, 2, 9, 0) // 周一零点
    private val weekEnd = at(2026, 2, 16, 0)

    @Test
    fun `周一零点就是本周起点`() {
        assertEquals(weekStart, WeeklyReviewRules.weekStart(at(2026, 2, 11, 9), utc))
    }

    @Test
    fun `汇总本周完成与没推进的任务`() {
        val tasks = listOf(
            ReviewTask(
                id = 1, title = "背单词", status = TaskStatus.DONE,
                createdAt = at(2026, 2, 1), completedAt = at(2026, 2, 10), lastActiveAt = at(2026, 2, 10)
            ),
            ReviewTask(
                id = 2, title = "写论文", status = TaskStatus.OPEN,
                createdAt = at(2026, 2, 1), lastActiveAt = at(2026, 2, 2)
            ),
            ReviewTask(
                id = 3, title = "做真题", status = TaskStatus.OPEN,
                createdAt = at(2026, 2, 8), lastActiveAt = at(2026, 2, 11)
            )
        )
        val summary = WeeklyReviewRules.summarize(
            weekStart = weekStart,
            tasks = tasks,
            sessions = emptyList(),
            today = at(2026, 2, 12),
            zone = utc
        )
        assertEquals(listOf("背单词"), summary.completedTitles)
        assertEquals(1, summary.stalled.size)
        assertEquals("写论文", summary.stalled.single().title)
        // 2 月 2 日 → 2 月 12 日 = 断档 10 天
        assertEquals(10L, summary.stalled.single().idleDays)
        assertEquals(0L, summary.focusTotalMillis)
    }

    @Test
    fun `专注时长与最高产的一天按当周已完成会话算`() {
        val sessions = listOf(
            ReviewSession(at(2026, 2, 10, 9), 25 * 60_000L, "COMPLETED"),
            ReviewSession(at(2026, 2, 10, 14), 35 * 60_000L, "COMPLETED"),
            ReviewSession(at(2026, 2, 12, 9), 20 * 60_000L, "COMPLETED"),
            // 作废的不算
            ReviewSession(at(2026, 2, 12, 15), 50 * 60_000L, "ABORTED"),
            // 上周的不算
            ReviewSession(at(2026, 2, 5, 9), 90 * 60_000L, "COMPLETED")
        )
        val summary = WeeklyReviewRules.summarize(weekStart, emptyList(), sessions, at(2026, 2, 12), utc)
        assertEquals(80 * 60_000L, summary.focusTotalMillis)
        assertEquals(2, summary.activeDays)
        assertEquals(at(2026, 2, 10, 0), summary.bestDayStart)
        assertEquals(60 * 60_000L, summary.bestDayMillis)
    }

    @Test
    fun `被模板展开的任务与模板本身都不参与回顾`() {
        val tasks = listOf(
            ReviewTask(
                id = 1, title = "模板", status = TaskStatus.OPEN,
                createdAt = at(2026, 2, 1), lastActiveAt = at(2026, 2, 1), isTemplate = true
            )
        )
        val summary = WeeklyReviewRules.summarize(weekStart, tasks, emptyList(), at(2026, 2, 12), utc)
        assertTrue(summary.completedTitles.isEmpty())
        assertTrue(summary.stalled.isEmpty())
    }

    @Test
    fun `Markdown 报告包含关键数字`() {
        val summary = WeeklyReviewRules.summarize(
            weekStart = weekStart,
            tasks = listOf(
                ReviewTask(
                    id = 1, title = "背单词", status = TaskStatus.DONE,
                    createdAt = at(2026, 2, 1), completedAt = at(2026, 2, 10), lastActiveAt = at(2026, 2, 10)
                ),
                ReviewTask(
                    id = 2, title = "写论文", status = TaskStatus.OPEN,
                    createdAt = at(2026, 2, 1), lastActiveAt = at(2026, 2, 4)
                )
            ),
            sessions = listOf(ReviewSession(at(2026, 2, 11, 9), 90 * 60_000L, "COMPLETED")),
            today = at(2026, 2, 12),
            zone = utc
        )
        val markdown = WeeklyReviewReport.render(
            summary,
            WeeklyReviewReport.Answers(wins = "推进了两章", nextSteps = "继续背单词"),
            utc
        )
        assertTrue(markdown.contains("本周完成（1 项）"))
        assertTrue(markdown.contains("没推进的任务（1 项）"))
        // 总时长 90 分钟、断档 8 天、完成 1 项，数字必须真的算对
        assertTrue(markdown.contains("90 分钟"))
        assertTrue(markdown.contains("1 小时 30 分"))
        assertTrue(markdown.contains("断档 8 天"))
        assertTrue(markdown.contains("推进了两章"))
        assertTrue(markdown.contains("2026-02-09"))
    }
}
