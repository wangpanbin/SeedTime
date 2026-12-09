package com.binbin.seedtime.domain.remind

import java.util.Calendar
import java.util.TimeZone

/** 提醒类型（Plan 决策 14：每类独立开关） */
enum class ReminderType(val key: String) {
    HABIT("habit"),
    BREAK("break"),
    REGRESSION("regression"),
    DDAY("dday"),

    /** 每周回顾：周日傍晚提醒一次，当周已经写过就不再推 */
    WEEKLY_REVIEW("weekly_review")
}

/**
 * 一条待发提醒。
 *
 * **领域层不持有任何界面文案**：只产「哪一类提醒 + 要填进模板的那个数」，
 * 标题与正文由 `service/reminder/ReminderWorker.kt` 从 `strings.xml` 组装。
 * 这样 `domain/` 保持零 Android 依赖（拿不到 `stringResource` 也不该拿到），
 * 以后加语种也不用回来改规则。
 */
data class ReminderDecision(
    val type: ReminderType,
    /**
     * 模板占位参数，按类型含义不同：
     * [ReminderType.BREAK] 为连续专注分钟数，[ReminderType.REGRESSION] 为已断天数，
     * [ReminderType.DDAY] 为剩余天数，[ReminderType.HABIT] 无参数（null）。
     */
    val value: Int? = null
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
    val quietEnabled: Boolean = false,
    /** 星期几：周一=1 … 周日=7 */
    val dayOfWeek: Int = 1,
    /** 当周是否已经写过每周回顾 */
    val reviewDoneThisWeek: Boolean = false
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
        return ReminderDecision(ReminderType.HABIT)
    }

    /** 久坐 + 护眼提醒（20-20-20 法则） */
    fun breakReminder(input: ReminderInput, enabled: Boolean): ReminderDecision? {
        if (!enabled) return null
        if (input.continuousFocusMinutes < SEDENTARY_MINUTES) return null
        return ReminderDecision(ReminderType.BREAK, input.continuousFocusMinutes)
    }

    /** 遗忘回归提醒：连续两天没学，温和提醒 */
    fun regressionReminder(input: ReminderInput, enabled: Boolean): ReminderDecision? {
        if (!enabled) return null
        val days = input.daysSinceLastSession ?: return null
        if (days < REGRESSION_DAYS) return null
        return ReminderDecision(ReminderType.REGRESSION, days)
    }

    /** D-Day 加强提醒 */
    fun ddayReminder(input: ReminderInput, enabled: Boolean): ReminderDecision? {
        if (!enabled) return null
        val days = input.daysToDday ?: return null
        if (ddayIntensity(days) == 0) return null
        return ReminderDecision(ReminderType.DDAY, days)
    }

    /** 每周回顾提醒的触发时间：周日 18:00 之后 */
    const val REVIEW_REMIND_DAY_OF_WEEK = 7
    const val REVIEW_REMIND_MINUTE = 18 * 60

    /**
     * 每周回顾提醒：周日傍晚，当周还没写过才推。
     * 应用不主动联网，所以提醒只是「该回顾了」的本地提示。
     */
    fun weeklyReviewReminder(input: ReminderInput, enabled: Boolean): ReminderDecision? {
        if (!enabled) return null
        if (input.reviewDoneThisWeek) return null
        if (input.dayOfWeek != REVIEW_REMIND_DAY_OF_WEEK) return null
        if (input.minuteOfDay < REVIEW_REMIND_MINUTE) return null
        return ReminderDecision(ReminderType.WEEKLY_REVIEW)
    }

    /**
     * 汇总所有提醒。静音时段内一律不推（Plan 决策 14：统一静音时段）。
     */
    fun evaluate(
        input: ReminderInput,
        habitEnabled: Boolean,
        breakEnabled: Boolean,
        regressionEnabled: Boolean,
        ddayEnabled: Boolean,
        reviewEnabled: Boolean = false
    ): List<ReminderDecision> {
        if (input.quietEnabled && inQuietWindow(input.minuteOfDay, input.quietStart, input.quietEnd)) {
            return emptyList()
        }
        return listOfNotNull(
            habitReminder(input, habitEnabled),
            breakReminder(input, breakEnabled),
            regressionReminder(input, regressionEnabled),
            ddayReminder(input, ddayEnabled),
            weeklyReviewReminder(input, reviewEnabled)
        )
    }

    /** 当天第几分钟 */
    fun minuteOfDay(timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Int {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = timestamp
        return cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
    }
}