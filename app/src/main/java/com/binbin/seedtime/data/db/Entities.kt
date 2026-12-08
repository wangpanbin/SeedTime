package com.binbin.seedtime.data.db

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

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
    val hash: String
)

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
