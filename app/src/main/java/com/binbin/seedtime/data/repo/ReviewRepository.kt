package com.binbin.seedtime.data.repo

import com.binbin.seedtime.data.db.SeedTimeDatabase
import com.binbin.seedtime.data.db.WeeklyReviewEntity
import com.binbin.seedtime.domain.review.ReviewSession
import com.binbin.seedtime.domain.review.ReviewTask
import com.binbin.seedtime.domain.review.WeeklyReviewReport
import com.binbin.seedtime.domain.review.WeeklyReviewRules
import com.binbin.seedtime.domain.review.WeeklyReviewSummary
import com.binbin.seedtime.domain.task.TaskStatus
import kotlinx.coroutines.flow.Flow
import java.util.TimeZone

/**
 * 每周回顾仓库。
 *
 * 汇总一律现算（任务表 + 账本），只有用户写的小结落库；
 * 报告文本由领域层纯函数渲染，这里只负责取数与保存。
 */
class ReviewRepository(private val db: SeedTimeDatabase) {

    val reviews: Flow<List<WeeklyReviewEntity>> = db.weeklyReviewDao().all()

    /** 任务快照，「最近有进展」取创建 / 完成 / 子任务完成里最晚的那个 */
    suspend fun reviewTasksOnce(): List<ReviewTask> {
        val subtasks = db.subtaskDao().allOnce().groupBy { it.taskId }
        return db.taskDao().allOnce().map { task ->
            val lastSubtaskAt = subtasks[task.id]
                ?.mapNotNull { it.completedAt }
                ?.maxOrNull() ?: 0L
            ReviewTask(
                id = task.id,
                title = task.title,
                status = TaskStatus.from(task.status),
                createdAt = task.createdAt,
                completedAt = task.completedAt,
                lastActiveAt = maxOf(
                    task.createdAt,
                    task.completedAt ?: 0L,
                    lastSubtaskAt
                ),
                isTemplate = task.isTemplate
            )
        }
    }

    suspend fun sessionsBetween(from: Long, until: Long): List<ReviewSession> =
        db.sessionDao().allBetween(from, until).map {
            ReviewSession(
                startedAt = it.startedAt,
                actualMillis = it.actualMillis,
                status = it.status
            )
        }

    /** 某周的汇总；[weekStart] 是当周周一零点 */
    suspend fun summaryFor(
        weekStart: Long,
        today: Long = System.currentTimeMillis(),
        zone: TimeZone = TimeZone.getDefault()
    ): WeeklyReviewSummary {
        val weekEnd = WeeklyReviewRules.addDays(weekStart, 7, zone)
        return WeeklyReviewRules.summarize(
            weekStart = weekStart,
            tasks = reviewTasksOnce(),
            sessions = sessionsBetween(weekStart, weekEnd),
            today = today,
            zone = zone
        )
    }

    suspend fun answersFor(weekStart: Long): WeeklyReviewReport.Answers {
        val row = db.weeklyReviewDao().byWeek(weekStart) ?: return WeeklyReviewReport.Answers()
        return WeeklyReviewReport.Answers(
            wins = row.wins,
            blockers = row.blockers,
            nextSteps = row.nextSteps,
            note = row.note
        )
    }

    /** 每周一条：重复保存覆盖同一条（weekStart 上有唯一索引） */
    suspend fun saveAnswers(
        weekStart: Long,
        answers: WeeklyReviewReport.Answers,
        now: Long = System.currentTimeMillis()
    ) {
        val existing = db.weeklyReviewDao().byWeek(weekStart)
        db.weeklyReviewDao().upsert(
            WeeklyReviewEntity(
                id = existing?.id ?: 0L,
                weekStart = weekStart,
                wins = answers.wins,
                blockers = answers.blockers,
                nextSteps = answers.nextSteps,
                note = answers.note,
                createdAt = existing?.createdAt ?: now
            )
        )
    }

    suspend fun allOnce(): List<WeeklyReviewEntity> = db.weeklyReviewDao().allOnce()

    /** 生成某周的 Markdown 报告（应用内清单与导出文件共用） */
    suspend fun markdownFor(
        weekStart: Long,
        today: Long = System.currentTimeMillis(),
        zone: TimeZone = TimeZone.getDefault()
    ): String {
        val summary = summaryFor(weekStart, today, zone)
        return WeeklyReviewReport.render(summary, answersFor(weekStart), zone)
    }
}
