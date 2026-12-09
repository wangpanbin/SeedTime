package com.binbin.seedtime.domain.stats

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * 时段分布：跨整点拆分、跨零点、夏令时跳过的钟点不重复计入。
 */
class HourlyDistributionTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")

    private fun at(year: Int, month: Int, day: Int, hour: Int, minute: Int = 0, zone: TimeZone = utc): Long {
        val cal = Calendar.getInstance(zone)
        cal.clear()
        cal.set(year, month - 1, day, hour, minute, 0)
        return cal.timeInMillis
    }

    @Test
    fun `返回二十四个小时桶`() {
        val slices = StatsAggregator.hourlyDistribution(emptyList(), utc)
        assertEquals(24, slices.size)
        assertEquals(0, slices.first().hour)
        assertEquals(23, slices.last().hour)
    }

    @Test
    fun `跨整点的记录被拆到两个小时`() {
        val record = FocusRecord(
            id = 1,
            subjectId = null,
            startedAt = at(2026, 2, 9, 9, 30),
            actualMillis = 60 * 60_000L,
            status = StatsAggregator.STATUS_COMPLETED
        )
        val slices = StatsAggregator.hourlyDistribution(listOf(record), utc)
        assertEquals(30 * 60_000L, slices[9].millis)
        assertEquals(30 * 60_000L, slices[10].millis)
    }

    @Test
    fun `同一小时的多条记录累加且只算已完成`() {
        val records = listOf(
            FocusRecord(1, null, at(2026, 2, 9, 9, 0), 15 * 60_000L, StatsAggregator.STATUS_COMPLETED),
            FocusRecord(2, null, at(2026, 2, 9, 9, 20), 15 * 60_000L, StatsAggregator.STATUS_COMPLETED),
            FocusRecord(3, null, at(2026, 2, 9, 9, 40), 60 * 60_000L, "ABORTED")
        )
        val slices = StatsAggregator.hourlyDistribution(records, utc)
        assertEquals(30 * 60_000L, slices[9].millis)
        assertEquals(9, StatsAggregator.peakHour(slices)?.hour)
    }

    @Test
    fun `跨零点按本地小时分别归集`() {
        val record = FocusRecord(
            id = 1,
            subjectId = null,
            startedAt = at(2026, 2, 9, 23, 30),
            actualMillis = 60 * 60_000L,
            status = StatsAggregator.STATUS_COMPLETED
        )
        val slices = StatsAggregator.hourlyDistribution(listOf(record), utc)
        assertEquals(30 * 60_000L, slices[23].millis)
        assertEquals(30 * 60_000L, slices[0].millis)
    }

    @Test
    fun `夏令时跳过的小时留空不重复计入`() {
        val newYork = TimeZone.getTimeZone("America/New_York")
        // 2026-03-08 凌晨 2 点拨快一小时：本地 1:30 → 3:30 实际只过了 60 分钟
        val started = at(2026, 3, 8, 1, 30, newYork)
        val record = FocusRecord(
            id = 1,
            subjectId = null,
            startedAt = started,
            actualMillis = 60 * 60_000L,
            status = StatsAggregator.STATUS_COMPLETED
        )
        val slices = StatsAggregator.hourlyDistribution(listOf(record), newYork)
        assertEquals(30 * 60_000L, slices[1].millis)
        assertEquals(30 * 60_000L, slices[3].millis)
        assertEquals(0L, slices[2].millis)
        // 总和不因时区跳变而丢失或翻倍
        assertEquals(60 * 60_000L, slices.sumOf { it.millis })
    }

    @Test
    fun `没有记录时峰值是 null`() {
        assertEquals(null, StatsAggregator.peakHour(StatsAggregator.hourlyDistribution(emptyList(), utc)))
    }
}
