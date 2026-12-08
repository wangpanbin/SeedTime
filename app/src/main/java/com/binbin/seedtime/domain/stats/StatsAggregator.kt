package com.binbin.seedtime.domain.stats

import java.util.Calendar
import java.util.TimeZone

/** 一条已完成的专注记录（领域视图，与 Room 实体解耦） */
data class FocusRecord(
    val id: Long,
    val subjectId: Long?,
    val startedAt: Long,
    val actualMillis: Long,
    val status: String
)

/** 科目时长分布 */
data class SubjectSlice(
    val subjectId: Long?,
    val subjectName: String,
    val millis: Long,
    val ratio: Float
)

/** 账本聚合结果 */
data class LedgerSummary(
    val totalMillis: Long,
    val bySubject: List<SubjectSlice>,
    val completedCount: Int,
    val streakDays: Int
)

/** 统计维度 */
enum class StatsRange(val label: String) {
    DAY("日"), WEEK("周"), MONTH("月")
}

/**
 * 时间账本聚合（Plan：日 / 周 / 月总时长、科目占比、连续打卡天数）。
 * 纯逻辑，JVM 可测。
 */
object StatsAggregator {

    const val STATUS_COMPLETED = "COMPLETED"

    /** 取某个时间范围内的记录（半开区间 [from, until)） */
    fun filterInRange(records: List<FocusRecord>, from: Long, until: Long): List<FocusRecord> =
        records.filter { it.startedAt >= from && it.startedAt < until }

    /** 总时长（只算已完成） */
    fun totalMillis(records: List<FocusRecord>): Long =
        records.filter { it.status == STATUS_COMPLETED }.sumOf { it.actualMillis }

    /**
     * 科目分布。ratio 基于总时长计算；总时长为 0 时 ratio 全为 0。
     * subjectId 为 null 的归到「未分类」。
     */
    fun bySubject(
        records: List<FocusRecord>,
        names: Map<Long?, String>
    ): List<SubjectSlice> {
        val completed = records.filter { it.status == STATUS_COMPLETED }
        val total = completed.sumOf { it.actualMillis }
        val grouped = completed.groupBy { it.subjectId }
        return grouped.entries
            .map { (subjectId, list) ->
                val millis = list.sumOf { it.actualMillis }
                SubjectSlice(
                    subjectId = subjectId,
                    subjectName = names[subjectId] ?: "未分类",
                    millis = millis,
                    ratio = if (total > 0) millis.toFloat() / total.toFloat() else 0f
                )
            }
            .sortedByDescending { it.millis }
    }

    /**
     * 连续打卡天数。
     * 打卡判定：当天累计完成时长 ≥ thresholdMinutes * 60000。
     * 从今天（或最近有打卡的那天）往回数，中断即止。
     */
    fun streakDays(
        records: List<FocusRecord>,
        thresholdMinutes: Int,
        today: Long,
        zone: TimeZone = TimeZone.getDefault()
    ): Int {
        val threshold = thresholdMinutes * 60_000L
        if (threshold <= 0) return 0

        val perDay = records
            .filter { it.status == STATUS_COMPLETED }
            .groupBy { startOfDay(it.startedAt, zone) }
            .mapValues { (_, list) -> list.sumOf { it.actualMillis } }
            .filterValues { it >= threshold }

        if (perDay.isEmpty()) return 0

        val todayStart = startOfDay(today, zone)
        // 今天还没打卡时，从昨天开始数（当天尚在进行中，不算断签）
        var cursor = if (perDay.containsKey(todayStart)) todayStart else previousDay(todayStart, zone)
        var streak = 0
        while (perDay.containsKey(cursor)) {
            streak++
            cursor = previousDay(cursor, zone)
        }
        return streak
    }

    /** 某天的起止（本地时区） */
    fun dayRange(timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val start = startOfDay(timestamp, zone)
        return start to (start + DAY_MILLIS)
    }

    /** 本周起止（周一为一周之始） */
    fun weekRange(timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val start = startOfDay(timestamp, zone)
        val dow = dayOfWeek(start, zone)
        val weekStart = start - (dow - 1) * DAY_MILLIS
        return weekStart to (weekStart + 7 * DAY_MILLIS)
    }

    /** 本月起止 */
    fun monthRange(timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = timestamp
        cal.set(Calendar.DAY_OF_MONTH, 1)
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        val start = cal.timeInMillis
        cal.add(Calendar.MONTH, 1)
        return start to cal.timeInMillis
    }

    fun rangeFor(range: StatsRange, timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> =
        when (range) {
            StatsRange.DAY -> dayRange(timestamp, zone)
            StatsRange.WEEK -> weekRange(timestamp, zone)
            StatsRange.MONTH -> monthRange(timestamp, zone)
        }

    /**
     * 前一天零点。用 Calendar 逐日回退而不是减 24h，
     * 否则夏令时切换那天会算错一天、断签判定跟着错。
     */
    fun previousDay(dayStart: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = dayStart
        cal.add(Calendar.DAY_OF_MONTH, -1)
        return startOfDay(cal.timeInMillis, zone)
    }

    /** 某天的起止（本地时区，跨夏令时安全） */
    fun startOfDay(timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = timestamp
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    /**
     * 星期几：周一=1 … 周日=7。
     * 注意 Calendar.DAY_OF_WEEK 是周日=1 … 周六=7，此处做一次转换，
     * 否则 weekRange 会把周起始算错一天。
     */
    fun dayOfWeek(dayStart: Long, zone: TimeZone = TimeZone.getDefault()): Int {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = dayStart
        val raw = cal.get(Calendar.DAY_OF_WEEK)
        return if (raw == Calendar.SUNDAY) 7 else raw - 1
    }

    const val DAY_MILLIS = 24L * 60 * 60 * 1000
}
