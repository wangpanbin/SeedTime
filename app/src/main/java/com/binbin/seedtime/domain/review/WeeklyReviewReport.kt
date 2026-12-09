package com.binbin.seedtime.domain.review

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 回顾报告的 Markdown 渲染（纯函数）。
 *
 * 报告是用户带走的文件，标题与措辞属于**文件格式契约**（见 docs/data-format.md），
 * 与界面文案不同：改这里等于改格式，需要同步文档。
 */
object WeeklyReviewReport {

    /** 结构化回答字段，落库与导出都用这几列，不用自由格式 JSON */
    data class Answers(
        val wins: String = "",
        val blockers: String = "",
        val nextSteps: String = "",
        val note: String = ""
    )

    fun render(
        summary: WeeklyReviewSummary,
        answers: Answers = Answers(),
        zone: TimeZone = TimeZone.getDefault()
    ): String {
        val sb = StringBuilder()
        sb.append("# 每周回顾 ").append(date(summary.weekStart, zone))
            .append(" ~ ").append(date(addDays(summary.weekEnd, -1, zone), zone))
            .append("\n\n")

        sb.append("## 本周完成（").append(summary.completedTitles.size).append(" 项）\n")
        if (summary.completedTitles.isEmpty()) {
            sb.append("- 无\n")
        } else {
            summary.completedTitles.forEach { sb.append("- ").append(it).append('\n') }
        }
        sb.append('\n')

        sb.append("## 没推进的任务（").append(summary.stalled.size).append(" 项）\n")
        if (summary.stalled.isEmpty()) {
            sb.append("- 无\n")
        } else {
            summary.stalled.forEach {
                sb.append("- ").append(it.title)
                    .append("（断档 ").append(it.idleDays).append(" 天）\n")
            }
        }
        sb.append('\n')

        sb.append("## 专注\n")
        sb.append("- 总时长：").append(summary.focusTotalMillis / 60_000L).append(" 分钟")
            .append("（").append(durationText(summary.focusTotalMillis)).append("）\n")
        sb.append("- 有记录的天数：").append(summary.activeDays).append(" 天\n")
        val best = summary.bestDayStart
        if (best != null) {
            sb.append("- 最高产的一天：").append(date(best, zone))
                .append("（").append(summary.bestDayMillis / 60_000L).append(" 分钟）\n")
        } else {
            sb.append("- 最高产的一天：无记录\n")
        }
        sb.append('\n')

        sb.append("## 我写的小结\n")
        sb.append("### 本周收获\n").append(answers.wins.ifBlank { "—" }).append("\n\n")
        sb.append("### 卡住的地方\n").append(answers.blockers.ifBlank { "—" }).append("\n\n")
        sb.append("### 下周打算\n").append(answers.nextSteps.ifBlank { "—" }).append("\n\n")
        sb.append("### 备注\n").append(answers.note.ifBlank { "—" }).append('\n')
        return sb.toString()
    }

    /** 「4 小时 30 分」；不足一小时只写分钟 */
    fun durationText(millis: Long): String {
        val totalMinutes = millis / 60_000L
        val hours = totalMinutes / 60
        val minutes = totalMinutes % 60
        return if (hours > 0) "$hours 小时 $minutes 分" else "$minutes 分"
    }

    private fun date(millis: Long, zone: TimeZone): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).apply { timeZone = zone }.format(Date(millis))

    private fun addDays(dayStart: Long, days: Int, zone: TimeZone): Long {
        val cal = java.util.Calendar.getInstance(zone)
        cal.timeInMillis = dayStart
        cal.add(java.util.Calendar.DAY_OF_MONTH, days)
        return cal.timeInMillis
    }
}
