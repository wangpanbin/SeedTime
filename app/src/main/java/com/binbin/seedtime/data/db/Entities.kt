package com.binbin.seedtime.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import com.binbin.seedtime.domain.task.ProjectStatus
import com.binbin.seedtime.domain.task.RepeatRule
import com.binbin.seedtime.domain.task.TaskStatus

/**
 * 一次专注（或休息）记录。
 * prevHash / hash 构成 SHA-256 哈希链，用于检测本地账本被直接改库篡改（Plan 决策 15）。
 */
@Entity(
    tableName = "sessions",
    indices = [Index("subjectId"), Index("startedAt"), Index("status")]
)
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val subjectId: Long?,
    val plannedMinutes: Int,
    val startedAt: Long,
    val endedAt: Long?,
    val actualMillis: Long,
    val status: String,
    val violationCount: Int = 0,
    val plannedBreakMinutes: Int = 0,
    val prevHash: String,
    val hash: String,
    /**
     * 记录来源：LIVE（实时计时）/ BACKFILL（时间轴补录）。
     * 默认值写进 schema，v1 老库升级时由迁移语句补上，见 [MigrationPlan]。
     */
    @ColumnInfo(defaultValue = "LIVE") val source: String = SOURCE_LIVE,
    /** 本次专注中暂停的次数（补录恒为 0） */
    @ColumnInfo(defaultValue = "0") val pauseCount: Int = 0,
    /** 用户给这条记录起的名字（可空，便于回看时想起当时在做什么） */
    val note: String? = null
) {
    companion object {
        const val SOURCE_LIVE = "LIVE"
        const val SOURCE_BACKFILL = "BACKFILL"
    }
}

/** 科目 */
@Entity(tableName = "subjects", indices = [Index(value = ["name"], unique = true)])
data class SubjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val colorHex: String,
    val builtin: Boolean = false,
    val sortOrder: Int = 0
)

/** 番茄轮次 */
@Entity(
    tableName = "pomodoro_cycles",
    indices = [Index("sessionId"), Index("cycleIndex")]
)
data class PomodoroCycleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val cycleIndex: Int,
    val phase: String,
    val completedAt: Long?
)

/** D-Day 事件 */
@Entity(tableName = "ddays")
data class DdayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val date: Long,
    val kind: String,
    val createdAt: Long
)

/** 违规流水：切出白名单的记录 */
@Entity(
    tableName = "violations",
    indices = [Index("sessionId"), Index("at")]
)
data class ViolationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val at: Long,
    val packageName: String
)

/** 成就 */
@Entity(tableName = "achievements")
data class AchievementEntity(
    @PrimaryKey val code: String,
    val unlockedAt: Long?,
    val progress: Int = 0,
    val target: Int = 1
)

/** 项目：需要多个任务才能达成的成果 */
@Entity(tableName = "projects", indices = [Index("status")])
data class ProjectEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val note: String = "",
    /** [ProjectStatus] 的稳定存储键 */
    val status: String = ProjectStatus.ACTIVE.key,
    val createdAt: Long,
    val completedAt: Long? = null,
    val sortOrder: Int = 0
)

/**
 * 任务。
 *
 * 重复任务用「模板行 + 当天实例行」表示：[isTemplate] 为真的行带 [repeatRule]，
 * 实例行的 [templateId] 指回模板、[instanceDay] 记住自己是哪天展开出来的。
 * [instanceDay] 上建了 (templateId, instanceDay) 唯一索引，用于让展开幂等。
 */
@Entity(
    tableName = "tasks",
    indices = [
        Index("projectId"),
        Index("subjectId"),
        Index("status"),
        Index("dueAt"),
        Index("templateId"),
        Index(value = ["templateId", "instanceDay"], unique = true)
    ]
)
data class TaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val note: String = "",
    val projectId: Long? = null,
    val subjectId: Long? = null,
    /** [TaskStatus] 的稳定存储键 */
    val status: String = TaskStatus.OPEN.key,
    val plannedPomodoros: Int = 1,
    val dueAt: Long? = null,
    /** [RepeatRule] 的稳定存储键；NONE 表示不重复 */
    val repeatRule: String = RepeatRule.NONE.key,
    val isTemplate: Boolean = false,
    val templateId: Long? = null,
    val instanceDay: Long? = null,
    val createdAt: Long,
    val completedAt: Long? = null,
    val sortOrder: Int = 0
)

/** 子任务：全部完成时父任务自动完成 */
@Entity(tableName = "subtasks", indices = [Index("taskId")])
data class SubtaskEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val taskId: Long,
    val title: String,
    val done: Boolean = false,
    val createdAt: Long,
    val completedAt: Long? = null,
    val sortOrder: Int = 0
)

/** 收集箱：未经分类的速记 */
@Entity(tableName = "inbox_items")
data class InboxItemEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val createdAt: Long
)

/** 每周回顾：每周一条，重复回顾覆盖同一条 */
@Entity(tableName = "weekly_reviews", indices = [Index(value = ["weekStart"], unique = true)])
data class WeeklyReviewEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** 当周周一零点（本地时区） */
    val weekStart: Long,
    val wins: String = "",
    val blockers: String = "",
    val nextSteps: String = "",
    val note: String = "",
    val createdAt: Long
)
