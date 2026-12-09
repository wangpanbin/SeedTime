package com.binbin.seedtime.util

import androidx.annotation.StringRes
import com.binbin.seedtime.R

/**
 * 成就 code → 文案资源。
 *
 * `domain/achieve/AchievementRules.kt` 只产出 `code` + `target`（纯 Kotlin，拿不到 Context），
 * 展示与通知需要的标题/描述在这里映射到 `strings.xml`。放在 `util/` 是因为
 * `ui/achievement/AchievementScreen.kt`（展示）与 `service/achievement/AchievementSync.kt`
 * （解锁通知）两边都要用，谁都不该反向依赖对方的层。
 */
object AchievementText {

    /** 成就标题；遇到库里出现本版本不认识的 code 时退回通用文案，不崩也不露英文 key */
    @StringRes
    fun titleRes(code: String): Int = when (code) {
        "streak_7" -> R.string.achievement_streak_7_title
        "streak_30" -> R.string.achievement_streak_30_title
        "hours_100" -> R.string.achievement_hours_100_title
        "hours_10" -> R.string.achievement_hours_10_title
        "sessions_100" -> R.string.achievement_sessions_100_title
        "subjects_5" -> R.string.achievement_subjects_5_title
        "dday_3" -> R.string.achievement_dday_3_title
        else -> R.string.achievement_unknown
    }

    /** 成就描述（达成条件） */
    @StringRes
    fun descriptionRes(code: String): Int = when (code) {
        "streak_7" -> R.string.achievement_streak_7_desc
        "streak_30" -> R.string.achievement_streak_30_desc
        "hours_100" -> R.string.achievement_hours_100_desc
        "hours_10" -> R.string.achievement_hours_10_desc
        "sessions_100" -> R.string.achievement_sessions_100_desc
        "subjects_5" -> R.string.achievement_subjects_5_desc
        "dday_3" -> R.string.achievement_dday_3_desc
        else -> R.string.achievement_unknown
    }
}
