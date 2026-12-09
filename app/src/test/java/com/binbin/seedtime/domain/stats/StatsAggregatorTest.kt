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

    /**
     * 断言某个时刻的本地墙钟正好是指定日期的零点。
     * 用 Calendar 字段逐项比对，而不是只比毫秒差，
     * 这样「差一小时但毫秒数恰好对」的错误也能被抓住。
     */
    private fun assertLocalMidnight(millis: Long, zone: TimeZone, year: Int, month: Int, day: Int) {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = millis
        assertEquals(year, cal.get(Calendar.YEAR))
        assertEquals(month - 1, cal.get(Calendar.MONTH))
        assertEquals(day, cal.get(Calendar.DAY_OF_MONTH))
        assertEquals(0, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
        assertEquals(0, cal.get(Calendar.SECOND))
        assertEquals(0, cal.get(Calendar.MILLISECOND))
    }

    /** 断言某个时刻的本地墙钟是周一零点 */
    private fun assertLocalMondayMidnight(millis: Long, zone: TimeZone) {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = millis
        assertEquals(Calendar.MONDAY, cal.get(Calendar.DAY_OF_WEEK))
        assertEquals(0, cal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, cal.get(Calendar.MINUTE))
        assertEquals(0, cal.get(Calendar.SECOND))
        assertEquals(0, cal.get(Calendar.MILLISECOND))
    }

    /**
     * 测试独立算子：用 Calendar 逐日推进，用 (年, 年内第几天) 字段判断是否跨过一天，
     * 统计两个本地零点之间跨了几个自然日。
     * 不依赖被测实现，也不依赖毫秒差，所以能独立当断言基准。
     */
    private fun countCivilDays(from: Long, to: Long, zone: TimeZone): Int {
        val target = Calendar.getInstance(zone).apply { timeInMillis = to }
        val cursor = Calendar.getInstance(zone).apply { timeInMillis = from }
        var days = 0
        while (cursor.get(Calendar.YEAR) != target.get(Calendar.YEAR) ||
            cursor.get(Calendar.DAY_OF_YEAR) != target.get(Calendar.DAY_OF_YEAR)
        ) {
            cursor.add(Calendar.DAY_OF_MONTH, 1)
            days++
        }
        return days
    }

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
    fun `未分类科目的名字由 UI 层兜底`() {
        val slices = StatsAggregator.bySubject(
            listOf(record(1, at(2026, 3, 1, 9), 60_000L, subjectId = null)),
            emptyMap()
        )
        // 领域层不写中文：未分类时 subjectId 与 subjectName 同时为 null
        assertEquals(null, slices.single().subjectId)
        assertEquals(null, slices.single().subjectName)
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
    fun `跨夏令时的周起止都落在当地周一零点`() {
        val newYork = TimeZone.getTimeZone("America/New_York")
        // 2026-03-08 是美东夏令时开始日（当天 23 小时），所在周是 03-02 ~ 03-09
        val (springStart, springEnd) = StatsAggregator.weekRange(at(2026, 3, 8, 12, zone = newYork), newYork)
        assertLocalMondayMidnight(springStart, newYork)
        assertLocalMidnight(springStart, newYork, 2026, 3, 2)
        assertLocalMondayMidnight(springEnd, newYork)
        assertLocalMidnight(springEnd, newYork, 2026, 3, 9)
        // 这一周实际只有 167 小时，固定 24h 算术会算成 168 小时
        assertEquals(167 * 60 * 60 * 1000L, springEnd - springStart)

        // 2026-11-01 是美东夏令时结束日（当天 25 小时），所在周是 10-26 ~ 11-02
        val (fallStart, fallEnd) = StatsAggregator.weekRange(at(2026, 11, 1, 12, zone = newYork), newYork)
        assertLocalMondayMidnight(fallStart, newYork)
        assertLocalMidnight(fallStart, newYork, 2026, 10, 26)
        assertLocalMondayMidnight(fallEnd, newYork)
        assertLocalMidnight(fallEnd, newYork, 2026, 11, 2)
        // 这一周实际有 169 小时，固定 24h 算术会算成 168 小时
        assertEquals(169 * 60 * 60 * 1000L, fallEnd - fallStart)
    }

    @Test
    fun `跨夏令时的日终点是次日本地零点`() {
        val newYork = TimeZone.getTimeZone("America/New_York")
        // 2026-03-08 夏令时开始，当天只有 23 小时
        val (springStart, springEnd) = StatsAggregator.dayRange(at(2026, 3, 8, 12, zone = newYork), newYork)
        assertLocalMidnight(springStart, newYork, 2026, 3, 8)
        assertLocalMidnight(springEnd, newYork, 2026, 3, 9)
        assertEquals(23 * 60 * 60 * 1000L, springEnd - springStart)

        // 2026-11-01 夏令时结束，当天有 25 小时
        val (fallStart, fallEnd) = StatsAggregator.dayRange(at(2026, 11, 1, 12, zone = newYork), newYork)
        assertLocalMidnight(fallStart, newYork, 2026, 11, 1)
        assertLocalMidnight(fallEnd, newYork, 2026, 11, 2)
        assertEquals(25 * 60 * 60 * 1000L, fallEnd - fallStart)
    }

    @Test
    fun `午夜切换时区的周起点也落在当地周一零点`() {
        // 2026-11-01 古巴夏令时结束发生在午夜零点，
        // 这一周的周一零点用固定 24h 减法会被算成 01:00
        val havana = TimeZone.getTimeZone("America/Havana")
        val (weekStart, weekEnd) = StatsAggregator.weekRange(at(2026, 11, 1, 12, zone = havana), havana)
        assertLocalMondayMidnight(weekStart, havana)
        assertLocalMidnight(weekStart, havana, 2026, 10, 26)
        assertLocalMondayMidnight(weekEnd, havana)
        assertLocalMidnight(weekEnd, havana, 2026, 11, 2)
    }

    @Test
    fun `跨春令时的自然日天数差按民用日期算`() {
        val newYork = TimeZone.getTimeZone("America/New_York")
        // 2026-03-08 是美东夏令时开始日：当天只有 23 小时
        val mar7 = at(2026, 3, 7, 0, zone = newYork)
        val mar8 = at(2026, 3, 8, 0, zone = newYork)
        val mar9 = at(2026, 3, 9, 0, zone = newYork)
        val mar10 = at(2026, 3, 10, 0, zone = newYork)

        // 用 Calendar 字段确认这些时刻确实是预期的本地零点
        assertLocalMidnight(mar7, newYork, 2026, 3, 7)
        assertLocalMidnight(mar8, newYork, 2026, 3, 8)
        assertLocalMidnight(mar9, newYork, 2026, 3, 9)
        assertLocalMidnight(mar10, newYork, 2026, 3, 10)

        // 跨 23 小时日只有 23 小时：固定 24h 算术会把「明天」算成「今天」
        assertEquals(23 * 60 * 60 * 1000L, mar9 - mar8)
        assertEquals(0L, (mar9 - mar8) / StatsAggregator.DAY_MILLIS)
        assertEquals(1L, StatsAggregator.daysBetween(mar8, mar9, newYork))
        assertEquals(-1L, StatsAggregator.daysBetween(mar9, mar8, newYork))
        assertEquals(1L, StatsAggregator.daysBetween(mar7, mar8, newYork))
        assertEquals(2L, StatsAggregator.daysBetween(mar8, mar10, newYork))
        assertEquals(3L, StatsAggregator.daysBetween(mar7, mar10, newYork))

        // 与用 Calendar 字段独立算出的自然日天数一致
        assertEquals(
            countCivilDays(mar8, mar9, newYork),
            StatsAggregator.daysBetween(mar8, mar9, newYork).toInt()
        )
        assertEquals(
            countCivilDays(mar7, mar10, newYork),
            StatsAggregator.daysBetween(mar7, mar10, newYork).toInt()
        )
    }

    @Test
    fun `跨秋令时的自然日天数差按民用日期算`() {
        val newYork = TimeZone.getTimeZone("America/New_York")
        // 2026-11-01 是美东夏令时结束日：当天有 25 小时
        val oct31 = at(2026, 10, 31, 0, zone = newYork)
        val nov1 = at(2026, 11, 1, 0, zone = newYork)
        val nov2 = at(2026, 11, 2, 0, zone = newYork)
        val nov3 = at(2026, 11, 3, 0, zone = newYork)

        assertLocalMidnight(oct31, newYork, 2026, 10, 31)
        assertLocalMidnight(nov1, newYork, 2026, 11, 1)
        assertLocalMidnight(nov2, newYork, 2026, 11, 2)
        assertLocalMidnight(nov3, newYork, 2026, 11, 3)

        assertEquals(25 * 60 * 60 * 1000L, nov2 - nov1)
        assertEquals(1L, StatsAggregator.daysBetween(oct31, nov1, newYork))
        assertEquals(1L, StatsAggregator.daysBetween(nov1, nov2, newYork))
        assertEquals(-1L, StatsAggregator.daysBetween(nov2, nov1, newYork))
        assertEquals(2L, StatsAggregator.daysBetween(nov1, nov3, newYork))
        assertEquals(2L, StatsAggregator.daysBetween(oct31, nov2, newYork))
        assertEquals(0L, StatsAggregator.daysBetween(nov1, nov1, newYork))

        // 与用 Calendar 字段独立算出的自然日天数一致
        assertEquals(
            countCivilDays(oct31, nov3, newYork),
            StatsAggregator.daysBetween(oct31, nov3, newYork).toInt()
        )
    }

    @Test
    fun `回拨日的剩余时间按自然日算而不是按满 24 小时算`() {
        val newYork = TimeZone.getTimeZone("America/New_York")
        // 2026-11-01 当天有 25 小时，上午九点到次日零点只隔 15 小时，
        // 但已经跨了一个自然日，固定 24h 算术会算成 0 天
        val nov1Morning = at(2026, 11, 1, 9, zone = newYork)
        val nov2 = at(2026, 11, 2, 0, zone = newYork)
        assertEquals(15 * 60 * 60 * 1000L, nov2 - nov1Morning)
        assertEquals(0L, (nov2 - nov1Morning) / StatsAggregator.DAY_MILLIS)
        assertEquals(1L, StatsAggregator.daysBetween(nov1Morning, nov2, newYork))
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
