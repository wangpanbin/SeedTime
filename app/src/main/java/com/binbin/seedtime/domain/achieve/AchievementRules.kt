package com.binbin.seedtime.domain.achieve

/**
 * 成就定义。
 *
 * **只持有业务字段**：`code` 作为稳定标识（同时是 `AchievementEntity` 主键），`target` 是解锁阈值。
 * 标题与描述属于界面文案，在 `res/values/strings.xml`（`achievement_*`），
 * 由 `util/AchievementText.kt` 按 code 映射——领域层因此保持零 Android 依赖。
 */
data class AchievementRule(
    val code: String,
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
        AchievementRule("streak_7", 7),
        AchievementRule("streak_30", 30),
        AchievementRule("hours_100", 100),
        AchievementRule("hours_10", 10),
        AchievementRule("sessions_100", 100),
        AchievementRule("subjects_5", 5),
        AchievementRule("dday_3", 3)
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