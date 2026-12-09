package com.binbin.seedtime.domain.goal

/**
 * 时长目标的配额（分钟）。存在设置仓储里，不建表——
 * 「今天达标了」这类状态一律现算，避免出现两份事实源。
 */
data class FocusQuota(
    val dayMinutes: Int = 0,
    val weekMinutes: Int = 0,
    val monthMinutes: Int = 0
) {
    /** 是否至少设了一个目标；没设目标时界面不显示达标结论 */
    val hasAnyGoal: Boolean get() = dayMinutes > 0 || weekMinutes > 0 || monthMinutes > 0
}

/** 某一个口径的目标达成情况 */
data class GoalProgress(
    val quotaMinutes: Int,
    val actualMillis: Long
) {
    val actualMinutes: Long get() = actualMillis / 60_000L

    /** 未设目标（配额 ≤ 0）时不算达标，也不算落后 */
    val achieved: Boolean get() = quotaMinutes > 0 && actualMillis >= quotaMinutes * 60_000L

    /** 还差多少毫秒；已达标为 0（如实显示差额，不显示负数） */
    val remainingMillis: Long
        get() = ((quotaMinutes * 60_000L) - actualMillis).coerceAtLeast(0L)

    /** 进度比例，未设目标时为 0 */
    val ratio: Float
        get() = if (quotaMinutes <= 0) 0f
        else ((actualMillis.toDouble() / (quotaMinutes * 60_000L)).coerceIn(0.0, 1.0)).toFloat()
}

/**
 * 时长目标判定（纯函数）。额度按自然日 / 自然周 / 自然月，边界由调用方注入。
 */
object GoalRules {

    fun evaluate(quotaMinutes: Int, actualMillis: Long): GoalProgress =
        GoalProgress(quotaMinutes = quotaMinutes, actualMillis = actualMillis)

    /** 三个口径一起算；没设目标的口径也返回对象，界面可自行隐藏 */
    fun evaluateAll(quota: FocusQuota, dayMillis: Long, weekMillis: Long, monthMillis: Long): Goals {
        return Goals(
            day = evaluate(quota.dayMinutes, dayMillis),
            week = evaluate(quota.weekMinutes, weekMillis),
            month = evaluate(quota.monthMinutes, monthMillis)
        )
    }

    data class Goals(
        val day: GoalProgress,
        val week: GoalProgress,
        val month: GoalProgress
    )
}
