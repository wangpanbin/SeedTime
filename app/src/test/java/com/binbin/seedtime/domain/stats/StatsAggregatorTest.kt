package com.binbin.seedtime.domain.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/** 账本聚合：日切、连击、科目占比（含跨夏令时的日切边界） */
class StatsAggregatorTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    private fun at(
        year: Int,
        month: Int,
        day: Int,
        hour: Int = 0,
        minute: Int = 0,
        zone: TimeZone = utc
    ): Long {
        val cal = Calendar.getInstance(zone)
        cal.clear()
        cal.set(year, month - 1, day, hour, minute, 0)
        return cal.timeInMillis
    }

    private fun record(
        id: Long,
        startedAt: Long,
        millis: Long,
        status: String = StatsAggregator.STATUS_COMPLETED,
        subjectId: Long? = 1L
    ) = FocusRecord(id, subjectId, startedAt, millis, status)

    @Test
    fun `总时长只算已完成`() {
        val records = listOf(
            record(1, at(2026, 3, 1, 9), 25 * 60_000L),
            record(2, at(2026, 3, 1, 10), 25 * 60_000L, status = "ABORTED"),
            record(3, at(2026, 3, 1, 11), 30 * 60_000L)
        )
        assertEquals(55 * 60_000L, StatsAggregator.totalMillis(records))
    }

    @Test
    fun `科目占比按总时长归一`() {
        val records = listOf(
            record(1, at(2026, 3, 1, 9), 30 * 60_000L, subjectId = 1L),
            record(2, at(2026, 3, 1, 10), 10 * 60_000L, subjectId = 2L)
        )
        val slices = StatsAggregator.bySubject(records, mapOf(1L to "数学", 2L to "英语"))
        assertEquals(2, slices.size)
        assertEquals("数学", slices[0].subjectName)
        assertEquals(0.75f, slices[0].ratio, 0.001f)
        assertEquals(0.25f, slices[1].ratio, 0.001f)
    }

    @Test
    fun `未分类科目的名字兜底`() {
        val slices = StatsAggregator.bySubject(
            listOf(record(1, at(2026, 3, 1, 9), 60_000L, subjectId = null)),
            emptyMap()
        )
        assertEquals("未分类", slices.single().subjectName)
    }

    @Test
    fun `范围过滤是半开区间`() {
        val from = at(2026, 3, 1)
        val until = at(2026, 3, 2)
        val records = listOf(
            record(1, from - 1, 60_000L),
            record(2, from, 60_000L),
            record(3, until - 1, 60_000L),
            record(4, until, 60_000L)
        )
        val inRange = StatsAggregator.filterInRange(records, from, until)
        assertEquals(listOf(2L, 3L), inRange.map { it.id })
    }

    @Test
    fun `连续打卡按阈值逐日累计`() {
        val today = at(2026, 3, 10, 12)
        val records = listOf(
            record(1, at(2026, 3, 10, 9), 30 * 60_000L),
            record(2, at(2026, 3, 9, 9), 30 * 60_000L),
            record(3, at(2026, 3, 8, 9), 15 * 60_000L), // 未达阈值
            record(4, at(2026, 3, 7, 9), 30 * 60_000L)
        )
        assertEquals(2, StatsAggregator.streakDays(records, 25, today, utc))
    }

    @Test
    fun `今天还没打卡时从昨天开始数`() {
        val today = at(2026, 3, 10, 8)
        val records = listOf(
            record(1, at(2026, 3, 9, 9), 30 * 60_000L),
            record(2, at(2026, 3, 8, 9), 30 * 60_000L)
        )
        assertEquals(2, StatsAggregator.streakDays(records, 25, today, utc))
    }

    @Test
    fun `同一天多次专注累加算一天`() {
        val today = at(2026, 3, 10, 21)
        val records = listOf(
            record(1, at(2026, 3, 10, 9), 15 * 60_000L),
            record(2, at(2026, 3, 10, 20), 15 * 60_000L)
        )
        assertEquals(1, StatsAggregator.streakDays(records, 25, today, utc))
    }

    @Test
    fun `无记录时连击为零`() {
        assertEquals(0, StatsAggregator.streakDays(emptyList(), 25, at(2026, 3, 10), utc))
    }

    @Test
    fun `日周月范围起点正确`() {
        val now = at(2026, 3, 11, 15) // 2026-03-11 是周三
        val (dayStart, dayEnd) = StatsAggregator.dayRange(now, utc)
        assertEquals(at(2026, 3, 11), dayStart)
        assertEquals(at(2026, 3, 12), dayEnd)

        val (weekStart, weekEnd) = StatsAggregator.weekRange(now, utc)
        assertEquals(at(2026, 3, 9), weekStart) // 周一
        assertEquals(at(2026, 3, 16), weekEnd)

        val (monthStart, monthEnd) = StatsAggregator.monthRange(now, utc)
        assertEquals(at(2026, 3, 1), monthStart)
        assertEquals(at(2026, 4, 1), monthEnd)
    }

    @Test
    fun `周一为一周之始`() {
        // 2026-03-15 是周日，应归到 3-09 那一周
        val (weekStart, _) = StatsAggregator.weekRange(at(2026, 3, 15, 20), utc)
        assertEquals(at(2026, 3, 9), weekStart)
    }

    @Test
    fun `跨夏令时的前一天用日历回退而不是减 24 小时`() {
        val newYork = TimeZone.getTimeZone("America/New_York")
        // 2026-11-01 是美东夏令时结束日（当天 25 小时）
        val nov2 = at(2026, 11, 2, 0, zone = newYork)
        val nov1 = StatsAggregator.previousDay(nov2, newYork)
        assertEquals(at(2026, 11, 1, 0, zone = newYork), nov1)
        assertEquals(25 * 60 * 60 * 1000L, nov2 - nov1)
    }

    @Test
    fun `跨夏令时的连击不会断`() {
        val newYork = TimeZone.getTimeZone("America/New_York")
        val today = at(2026, 11, 3, 10, zone = newYork)
        val records = listOf(
            record(1, at(2026, 11, 3, 9, zone = newYork), 30 * 60_000L),
            record(2, at(2026, 11, 2, 9, zone = newYork), 30 * 60_000L),
            record(3, at(2026, 11, 1, 9, zone = newYork), 30 * 60_000L)
        )
        assertEquals(3, StatsAggregator.streakDays(records, 25, today, newYork))
    }

    @Test
    fun `进度比例被夹在 0 到 1 之间`() {
        val half = com.binbin.seedtime.domain.timer.TimerState(
            plannedMillis = 1000L,
            elapsedMillis = 500L
        )
        assertEquals(0.5f, half.progress, 0.001f)
        val over = half.copy(elapsedMillis = 2000L)
        assertTrue(over.progress == 1f)
    }
}
