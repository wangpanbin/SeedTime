package com.binbin.seedtime.domain.remind

import java.util.Calendar
import java.util.TimeZone

/** 提醒类型（Plan 决策 14：每类独立开关） */
enum class ReminderType(val key: String) {
    HABIT("habit"),
    BREAK("break"),
    REGRESSION("regression"),
    DDAY("dday")
}

/** 一条待发提醒 */
data class ReminderDecision(
    val type: ReminderType,
    val title: String,
    val body: String,
    val fired: Boolean
)

/** 提醒规则所需的输入（纯数据，便于单测） */
data class ReminderInput(
    /** 当前是当天的第几分钟（0..1439） */
    val minuteOfDay: Int,
    /** 今天是否已打卡（达成阈值） */
    val checkedInToday: Boolean,
    /** 距离上次专注过去了几天；null 表示从未专注过 */
    val daysSinceLastSession: Int?,
    /** 连续专注分钟数（用于久坐提醒） */
    val continuousFocusMinutes: Int,
    /** 最近的 D-Day 剩余天数；null 表示没有 */
    val daysToDday: Int?,
    /** 历史习惯时段（分钟数列表） */
    val habitHeatmap: List<Int> = emptyList(),
    /** 习惯时段起止（分钟） */
    val habitWindowStart: Int = 19 * 60,
    val habitWindowEnd: Int = 22 * 60,
    /** 静音时段起止（分钟）；跨零点时 start > end */
    val quietStart: Int = 23 * 60,
    val quietEnd: Int = 7 * 60,
    val quietEnabled: Boolean = false
)

/**
 * 提醒调度决策（Plan V3）。
 *
 * 全部走 WorkManager 周期任务，**不申请精确闹钟权限**——
 * 「习惯学习提醒」本就是「大概那个时段提醒你」，晚几分钟无伤大雅。
 */
object ReminderRules {

    /** 久坐提醒阈值：连续专注满 50 分钟 */
    const val SEDENTARY_MINUTES = 50

    /** 遗忘回归阈值：连续两天没学 */
    const val REGRESSION_DAYS = 2

    /** D-Day 加强：剩余天数越近，频次越高 */
    fun ddayIntensity(daysToDday: Int?): Int = when {
        daysToDday == null -> 0
        daysToDday <= 3 -> 3
        daysToDday <= 7 -> 2
        daysToDday <= 14 -> 1
        else -> 0
    }

    /** 是否落在静音时段内（支持跨零点） */
    fun inQuietWindow(minuteOfDay: Int, quietStart: Int, quietEnd: Int): Boolean =
        if (quietStart <= quietEnd) {
            minuteOfDay in quietStart until quietEnd
        } else {
            // 跨零点，如 23:00 -> 07:00
            minuteOfDay >= quietStart || minuteOfDay < quietEnd
        }

    /** 是否在习惯时段内 */
    fun inHabitWindow(minuteOfDay: Int, start: Int, end: Int): Boolean =
        if (start <= end) minuteOfDay in start until end
        else minuteOfDay >= start || minuteOfDay < end

    /**
     * 习惯学习提醒：只在习惯时段内推，且今天还没打卡才有意义。
     * 数据不足（热图为空）时退化为固定习惯时段。
     */
    fun habitReminder(input: ReminderInput, enabled: Boolean): ReminderDecision? {
        if (!enabled) return null
        if (input.checkedInToday) return null
        if (!inHabitWindow(input.minuteOfDay, input.habitWindowStart, input.habitWindowEnd)) return null
        return ReminderDecision(
            type = ReminderType.HABIT,
            title = "该学习了",
            body = "这个时段你通常最专注，先开始一个番茄。",
            fired = true
        )
    }

    /** 久坐 + 护眼提醒（20-20-20 法则） */
    fun breakReminder(input: ReminderInput, enabled: Boolean): ReminderDecision? {
        if (!enabled) return null
        if (input.continuousFocusMinutes < SEDENTARY_MINUTES) return null
        return ReminderDecision(
            type = ReminderType.BREAK,
            title = "该休息一下了",
            body = "连续专注 " + input.continuousFocusMinutes + " 分钟，看看远处 20 秒。",
            fired = true
        )
    }

    /** 遗忘回归提醒：连续两天没学，温和提醒 */
    fun regressionReminder(input: ReminderInput, enabled: Boolean): ReminderDecision? {
        if (!enabled) return null
        val days = input.daysSinceLastSession ?: return null
        if (days < REGRESSION_DAYS) return null
        return ReminderDecision(
            type = ReminderType.REGRESSION,
            title = "断了 " + days + " 天了",
            body = "要续上吗？先从 25 分钟开始。",
            fired = true
        )
    }

    /** D-Day 加强提醒 */
    fun ddayReminder(input: ReminderInput, enabled: Boolean): ReminderDecision? {
        if (!enabled) return null
        val days = input.daysToDday ?: return null
        if (ddayIntensity(days) == 0) return null
        return ReminderDecision(
            type = ReminderType.DDAY,
            title = "D-Day 还有 " + days + " 天",
            body = "冲刺阶段，把专注时间留给最要紧的科目。",
            fired = true
        )
    }

    /**
     * 汇总所有提醒。静音时段内一律不推（Plan 决策 14：统一静音时段）。
     */
    fun evaluate(
        input: ReminderInput,
        habitEnabled: Boolean,
        breakEnabled: Boolean,
        regressionEnabled: Boolean,
        ddayEnabled: Boolean
    ): List<ReminderDecision> {
        if (input.quietEnabled && inQuietWindow(input.minuteOfDay, input.quietStart, input.quietEnd)) {
            return emptyList()
        }
        return listOfNotNull(
            habitReminder(input, habitEnabled),
            breakReminder(input, breakEnabled),
            regressionReminder(input, regressionEnabled),
            ddayReminder(input, ddayEnabled)
        )
    }

    /** 当天第几分钟 */
    fun minuteOfDay(timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Int {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = timestamp
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }
}