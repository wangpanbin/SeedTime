package com.binbin.seedtime.ui.nav

/**
 * 导航路由常量。集中一处，避免各页面各写字符串导致拼错。
 */
object Routes {
    const val HOME = "home"
    const val STATS = "stats"
    const val TASKS = "tasks"
    const val SUBJECTS = "subjects"
    const val DDAYS = "ddays"
    const val ACHIEVEMENTS = "achievements"
    const val SETTINGS = "settings"
    const val LOCK_CONFIG = "lock_config"
    const val WHITELIST = "whitelist"
    const val PERMISSION_GUIDE = "permission_guide"

    // 任务页的二级页：收集箱、项目、每周回顾
    const val INBOX = "inbox"
    const val PROJECTS = "projects"
    const val WEEKLY_REVIEW = "weekly_review"
}
