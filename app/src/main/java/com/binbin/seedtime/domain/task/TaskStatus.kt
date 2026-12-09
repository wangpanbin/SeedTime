package com.binbin.seedtime.domain.task

/**
 * 任务状态。存储用稳定 key，展示名由 UI 从字符串资源取。
 */
enum class TaskStatus(val key: String) {
    OPEN("OPEN"),
    DONE("DONE");

    companion object {
        fun from(key: String?): TaskStatus =
            entries.firstOrNull { it.key == key } ?: OPEN
    }
}

/** 项目状态。归档/完成后从日常清单里收起。 */
enum class ProjectStatus(val key: String) {
    ACTIVE("ACTIVE"),
    COMPLETED("COMPLETED"),
    ARCHIVED("ARCHIVED");

    /** 是否还出现在日常清单里 */
    val visibleInDailyList: Boolean get() = this == ACTIVE

    companion object {
        fun from(key: String?): ProjectStatus =
            entries.firstOrNull { it.key == key } ?: ACTIVE
    }
}

/**
 * 任务在任务页里的分区。今天该做的 / 以后要做的 / 已完成。
 */
enum class TaskBucket {
    TODAY,
    LATER,
    DONE
}
