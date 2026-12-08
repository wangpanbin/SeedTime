package com.binbin.seedtime.domain.achieve

/** 成就定义 */
data class AchievementRule(
    val code: String,
    val title: String,
    val description: String,
    val target: Int
)

/** 成就引擎输入 */
data class AchievementInput(
    val streakDays: Int,
    val totalHours: Int,
    val totalSessions: Int,
    val totalSubjects: Int,
    val ddayCount: Int
)

/**
 * 成就规则引擎（Plan V4）。纯逻辑，JVM 可测。
 */
object AchievementRules {

    val ALL = listOf(
        AchievementRule("streak_7", "七日不辍", "连续打卡 7 天", 7),
        AchievementRule("streak_30", "月度坚持", "连续打卡 30 天", 30),
        AchievementRule("hours_100", "百时沉淀", "累计专注 100 小时", 100),
        AchievementRule("hours_10", "十小时起步", "累计专注 10 小时", 10),
        AchievementRule("sessions_100", "百次专注", "完成 100 次专注", 100),
        AchievementRule("subjects_5", "博学", "使用过 5 个不同科目", 5),
        AchievementRule("dday_3", "三战定局", "设置 3 个重要考试节点", 3)
    )

    /** 计算每个成就的当前进度 */
    fun progress(rule: AchievementRule, input: AchievementInput): Int = when (rule.code) {
        "streak_7", "streak_30" -> input.streakDays
        "hours_100", "hours_10" -> input.totalHours
        "sessions_100" -> input.totalSessions
        "subjects_5" -> input.totalSubjects
        "dday_3" -> input.ddayCount
        else -> 0
    }

    /** 返回本次新解锁的成就 */
    fun evaluate(input: AchievementInput, previouslyUnlocked: Set<String>): List<AchievementRule> =
        ALL.filter { rule ->
            rule.code !in previouslyUnlocked && progress(rule, input) >= rule.target
        }
}