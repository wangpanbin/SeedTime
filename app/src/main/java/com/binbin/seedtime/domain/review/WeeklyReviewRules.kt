package com.binbin.seedtime.domain.review

import com.binbin.seedtime.domain.task.TaskStatus
import java.util.Calendar
import java.util.TimeZone

/** 回顾用的任务快照 */
data class ReviewTask(
    val id: Long,
    val title: String,
    val status: TaskStatus,
    val createdAt: Long,
    val completedAt: Long? = null,
    /** 最近一次有进展的时间（创建 / 完成 / 子任务勾选） */
    val lastActiveAt: Long,
    val isTemplate: Boolean = false
)

/** 回顾用的专注记录快照 */
data class ReviewSession(
    val startedAt: Long,
    val actualMillis: Long,
    val status: String
)

/** 没推进的任务与断档天数 */
data class StalledTask(
    val title: String,
    val idleDays: Long
)

/** 一周的回顾汇总（应用内清单与 Markdown 报告共用同一份数据） */
data class WeeklyReviewSummary(
    val weekStart: Long,
    val weekEnd: Long,
    val completedTitles: List<String>,
    val stalled: List<StalledTask>,
    val focusTotalMillis: Long,
    /** 本周专注时长最高的那一天（本地零点）；没有记录时为 null */
    val bestDayStart: Long?,
    val bestDayMillis: Long,
    /** 本周有完成记录的天数 */
    val activeDays: Int
)

/**
 * 每周回顾的汇总规则（纯函数，时间注入）。
 *
 * 口径：
 * - 完成的任务 = 本周内 completedAt 落在当周的任务（不含重复模板本身）；
 * - 没推进的任务 = 当周开始时仍未完成、且本周没有任何进展的任务，
 *   断档天数按「最近一次有进展」到「今天」的民用日差计算；
 * - 专注时长只统计 COMPLETED 的会话，按 startedAt 落入当周；
 * - 最高产的一天按当天累计完成时长取，平手取更早的一天。
 */
object WeeklyReviewRules {

    private const val STATUS_COMPLETED = "COMPLETED"

    fun summarize(
        weekStart: Long,
        tasks: List<ReviewTask>,
        sessions: List<ReviewSession>,
        today: Long,
        zone: TimeZone = TimeZone.getDefault()
    ): WeeklyReviewSummary {
        val weekEnd = addDays(weekStart, 7, zone)

        val completed = tasks
            .filterNot { it.isTemplate }
            .filter { it.status == TaskStatus.DONE }
            .filter { task -> task.completedAt?.let { it >= weekStart && it < weekEnd } == true }
            .sortedBy { it.completedAt }

        val stalled = tasks
            .filterNot { it.isTemplate }
            .filter { it.status == TaskStatus.OPEN }
            .filter { it.createdAt < weekEnd }
            .filter { task ->
                // 本周有过进展（完成时间或最近活动落在本周）就不算没推进
                val activeThisWeek = (task.completedAt ?: task.lastActiveAt) >= weekStart
                !activeThisWeek
            }
            .map { task ->
                StalledTask(
                    title = task.title,
                    idleDays = civilDays(task.lastActiveAt, today, zone).coerceAtLeast(0L)
                )
            }
            .sortedByDescending { it.idleDays }

        val completedSessions = sessions
            .filter { it.status == STATUS_COMPLETED }
            .filter { it.startedAt >= weekStart && it.startedAt < weekEnd }

        val focusTotal = completedSessions.sumOf { it.actualMillis }
        val perDay = completedSessions
            .groupBy { startOfDay(it.startedAt, zone) }
            .mapValues { (_, list) -> list.sumOf { it.actualMillis } }
        val best = perDay.entries
            .sortedWith(compareByDescending<Map.Entry<Long, Long>> { it.value }.thenBy { it.key })
            .firstOrNull()

        return WeeklyReviewSummary(
            weekStart = weekStart,
            weekEnd = weekEnd,
            completedTitles = completed.map { it.title },
            stalled = stalled,
            focusTotalMillis = focusTotal,
            bestDayStart = best?.key,
            bestDayMillis = best?.value ?: 0L,
            activeDays = perDay.size
        )
    }

    /** 本周的起点（周一零点） */
    fun weekStart(timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        var cursor = startOfDay(timestamp, zone)
        while (dayOfWeekMondayFirst(cursor, zone) != 1) {
            cursor = addDays(cursor, -1, zone)
        }
        return cursor
    }

    fun startOfDay(timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = timestamp
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }

    fun addDays(dayStart: Long, days: Int, zone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = dayStart
        cal.add(Calendar.DAY_OF_MONTH, days)
        return startOfDay(cal.timeInMillis, zone)
    }

    /** 两个时刻之间的民用日差（夏令时安全） */
    fun civilDays(from: Long, to: Long, zone: TimeZone = TimeZone.getDefault()): Long =
        civilDay(to, zone) - civilDay(from, zone)

    /** 周一=1 … 周日=7 */
    fun dayOfWeekMondayFirst(dayStart: Long, zone: TimeZone = TimeZone.getDefault()): Int {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = dayStart
        val raw = cal.get(Calendar.DAY_OF_WEEK)
        return if (raw == Calendar.SUNDAY) 7 else raw - 1
    }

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
}
