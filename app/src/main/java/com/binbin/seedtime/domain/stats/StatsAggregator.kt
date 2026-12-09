package com.binbin.seedtime.domain.stats

import java.util.Calendar
import java.util.TimeZone

/** 一条已完成的专注记录（领域视图，与 Room 实体解耦） */
data class FocusRecord(
    val id: Long,
    val subjectId: Long?,
    val startedAt: Long,
    val actualMillis: Long,
    val status: String,
    /** LIVE 实时 / BACKFILL 补录；展示时用来标注来源 */
    val source: String = "LIVE"
)

/** 一天里某个小时的专注时长（0..23 点） */
data class HourSlice(
    val hour: Int,
    val millis: Long
)

/** 科目时长分布 */
data class SubjectSlice(
    val subjectId: Long?,
    /** 科目名；null 表示未分类（展示名由 UI 层用字符串资源渲染） */
    val subjectName: String?,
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

/**
 * 统计维度。文案在 `res/values/strings.xml`（`stats_range_*`），由 UI 层映射，
 * 领域层不持有任何界面文案。
 */
enum class StatsRange {
    DAY, WEEK, MONTH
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
     * subjectId 为 null 的归到「未分类」，此时 subjectName 也为 null——
     * 领域层不写中文，展示名由 UI 用字符串资源兜底。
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
                    subjectName = names[subjectId],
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

    /**
     * 一天 24 小时的专注时长分布（跨零点与夏令时安全）。
     *
     * 按「本地小时」归集：一条跨越整点的记录会被拆到两个小时里，
     * 所以分布值不会被记到起始小时上；夏令时跳过的小时自然为空，重复的小时合并。
     */
    fun hourlyDistribution(
        records: List<FocusRecord>,
        zone: TimeZone = TimeZone.getDefault()
    ): List<HourSlice> {
        val buckets = LongArray(24)
        records
            .filter { it.status == STATUS_COMPLETED && it.actualMillis > 0L }
            .forEach { record ->
                var cursor = record.startedAt
                val end = record.startedAt + record.actualMillis
                while (cursor < end) {
                    val cal = Calendar.getInstance(zone)
                    cal.timeInMillis = cursor
                    val hour = cal.get(Calendar.HOUR_OF_DAY)
                    cal.set(Calendar.MINUTE, 0)
                    cal.set(Calendar.SECOND, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    cal.add(Calendar.HOUR_OF_DAY, 1)
                    val segmentEnd = minOf(end, cal.timeInMillis)
                    // 防御：时区数据异常时 nextHourStart 可能不大于 cursor，避免死循环
                    if (segmentEnd <= cursor) break
                    buckets[hour] += segmentEnd - cursor
                    cursor = segmentEnd
                }
            }
        return (0..23).map { HourSlice(hour = it, millis = buckets[it]) }
    }

    /** 分布里时长最大的小时；全为 0 时返回 null */
    fun peakHour(slices: List<HourSlice>): HourSlice? =
        slices.maxByOrNull { it.millis }?.takeIf { it.millis > 0L }

    /** 某天的起止（本地时区） */
    fun dayRange(timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val start = startOfDay(timestamp, zone)
        return start to nextDay(start, zone)
    }

    /** 本周起止（周一为一周之始） */
    fun weekRange(timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Pair<Long, Long> {
        val start = startOfDay(timestamp, zone)
        val dow = dayOfWeek(start, zone)
        // 逐日回退到本周一，不用固定 24h 减法，否则夏令时切换那天会差一小时
        var weekStart = start
        repeat(dow - 1) { weekStart = previousDay(weekStart, zone) }
        // 终点同样按日历推进，保证返回的是「周一零点 → 下周一零点」
        return weekStart to addDays(weekStart, 7, zone)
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

    /**
     * 后一天零点。用 Calendar 逐日推进而不是加 24h，
     * 否则夏令时切换那天会算错一天，跨天边界会重复计入或漏计。
     */
    fun nextDay(dayStart: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = dayStart
        cal.add(Calendar.DAY_OF_MONTH, 1)
        return startOfDay(cal.timeInMillis, zone)
    }

    /**
     * 从某天零点往后推 n 天的零点。用 Calendar 加天数而不是加 n * 24h，
     * 否则跨夏令时的那一周会多算或少算一小时。
     */
    fun addDays(dayStart: Long, days: Int, zone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = dayStart
        cal.add(Calendar.DAY_OF_MONTH, days)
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
     * 两个本地零点之间相差的自然日天数（夏令时安全）。
     *
     * 只按本地年/月/日计算，忽略时区偏移与夏令时造成的 23/25 小时日，
     * 因此跨夏令时切换日也是 1 天，而不是固定 24h 算术算出来的 0 天。
     * 语义与 ui/dday/DdayScreen.kt 的 epochDay() 换算一致。
     *
     * @param from 起点时间戳（通常是本地零点）
     * @param to 终点时间戳（通常是本地零点）
     * @return to 相对 from 的自然日差：to 在未来为正，在过去为负，同一天为 0
     */
    fun daysBetween(from: Long, to: Long, zone: TimeZone = TimeZone.getDefault()): Long =
        civilDay(to, zone) - civilDay(from, zone)

    /**
     * 把时刻换算成「距 1970-01-01 的民用日序」。
     * 只取年/月/日，忽略时分秒与时区偏移，所以夏令时切换日不会被算短或算长。
     */
    private fun civilDay(millis: Long, zone: TimeZone): Long {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = millis
        val year = cal.get(Calendar.YEAR)
        val month = cal.get(Calendar.MONTH) + 1
        val day = cal.get(Calendar.DAY_OF_MONTH)
        val shifted = if (month <= 2) year - 1 else year
        val era = (if (shifted >= 0) shifted else shifted - 399).toLong() / 400L
        val yearOfEra = (shifted - era * 400L).toLong()
        val dayOfYear = (153L * (if (month > 2) month - 3 else month + 9) + 2L) / 5L + day - 1L
        val dayOfEra = yearOfEra * 365L + yearOfEra / 4L - yearOfEra / 100L + dayOfYear
        return era * 146097L + dayOfEra - 719468L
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
