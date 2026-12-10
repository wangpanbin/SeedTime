package com.binbin.seedtime.data.repo

import androidx.room.withTransaction
import com.binbin.seedtime.data.db.InboxItemEntity
import com.binbin.seedtime.data.db.ProjectEntity
import com.binbin.seedtime.data.db.SeedTimeDatabase
import com.binbin.seedtime.data.db.SubtaskEntity
import com.binbin.seedtime.data.db.TaskEntity
import com.binbin.seedtime.domain.stats.StatsAggregator
import com.binbin.seedtime.domain.task.InboxConversion
import com.binbin.seedtime.domain.task.ProjectStatus
import com.binbin.seedtime.domain.task.RepeatExpander
import com.binbin.seedtime.domain.task.RepeatRule
import com.binbin.seedtime.domain.task.SubtaskSnapshot
import com.binbin.seedtime.domain.task.TaskRules
import com.binbin.seedtime.domain.task.TaskSnapshot
import com.binbin.seedtime.domain.task.TaskStatus
import kotlinx.coroutines.flow.Flow
import java.util.TimeZone

/**
 * 任务体系仓库：任务、子任务、项目、收集箱、重复任务展开。
 *
 * 所有「一次必须做完两件事」的写入都走 [SeedTimeDatabase.withTransaction]，
 * 尤其是收集箱转任务（插入任务 + 删除速记）——只做一半会让同一条速记出现两次。
 */
class TaskRepository(private val db: SeedTimeDatabase) {

    private val taskDao = db.taskDao()
    private val subtaskDao = db.subtaskDao()
    private val projectDao = db.projectDao()
    private val inboxDao = db.inboxDao()

    val tasks: Flow<List<TaskEntity>> = taskDao.all()
    val subtasks: Flow<List<SubtaskEntity>> = subtaskDao.all()
    val projects: Flow<List<ProjectEntity>> = projectDao.all()
    val inbox: Flow<List<InboxItemEntity>> = inboxDao.all()

    // ---- 任务 ----

    suspend fun addTask(
        title: String,
        note: String = "",
        projectId: Long? = null,
        subjectId: Long? = null,
        plannedPomodoros: Int = 1,
        dueAt: Long? = null,
        repeatRule: RepeatRule = RepeatRule.NONE,
        now: Long = System.currentTimeMillis()
    ): Long {
        val isTemplate = repeatRule != RepeatRule.NONE
        // 归属校验：导入或旧数据里可能出现悬空的项目/科目 id，
        // 直接落库会把任务挂到一个看不见的地方；这里退为「不挂」，不丢掉任务本身。
        val (safeProjectId, safeSubjectId) = sanitizeOwnership(projectId, subjectId)
        return taskDao.insert(
            TaskEntity(
                title = title.trim(),
                note = note,
                projectId = safeProjectId,
                subjectId = safeSubjectId,
                status = TaskStatus.OPEN.key,
                plannedPomodoros = plannedPomodoros.coerceAtLeast(1),
                dueAt = dueAt,
                repeatRule = repeatRule.key,
                isTemplate = isTemplate,
                createdAt = now
            )
        )
    }

    suspend fun updateTask(task: TaskEntity) {
        val (safeProjectId, safeSubjectId) = sanitizeOwnership(task.projectId, task.subjectId)
        taskDao.update(task.copy(projectId = safeProjectId, subjectId = safeSubjectId))
    }

    /**
     * 勾选/取消一个任务。
     * 父任务被取消时子任务不动；子任务全勾完才由 [toggleSubtask] 自动完成父任务。
     */
    suspend fun setTaskDone(taskId: Long, done: Boolean, now: Long = System.currentTimeMillis()) {
        val task = taskDao.byId(taskId) ?: return
        taskDao.update(
            task.copy(
                status = if (done) TaskStatus.DONE.key else TaskStatus.OPEN.key,
                completedAt = if (done) now else null
            )
        )
    }

    /** 删除任务：先删子任务，避免留下孤儿行 */
    suspend fun deleteTask(taskId: Long) {
        db.withTransaction {
            subtaskDao.deleteByTask(taskId)
            taskDao.delete(taskId)
        }
    }

    // ---- 子任务 ----

    suspend fun addSubtask(
        taskId: Long,
        title: String,
        now: Long = System.currentTimeMillis()
    ): Long = subtaskDao.insert(
        SubtaskEntity(taskId = taskId, title = title.trim(), createdAt = now)
    )

    /**
     * 勾选子任务，并让父任务跟着变：全部完成 → 父任务完成；
     * 取消勾选后不再是全部完成 → 父任务退回未完成。两步在同一事务里。
     */
    suspend fun toggleSubtask(
        taskId: Long,
        subtaskId: Long,
        done: Boolean,
        now: Long = System.currentTimeMillis()
    ) {
        db.withTransaction {
            val subtask = subtaskDao.byTask(taskId).firstOrNull { it.id == subtaskId } ?: return@withTransaction
            subtaskDao.update(
                subtask.copy(
                    done = done,
                    completedAt = if (done) now else null
                )
            )
            val task = taskDao.byId(taskId) ?: return@withTransaction
            val after = subSnapshots(taskId)
            val next = TaskRules.statusAfterSubtaskToggle(TaskStatus.from(task.status), after)
            if (TaskStatus.from(task.status) != next) {
                taskDao.update(
                    task.copy(
                        status = next.key,
                        completedAt = if (next == TaskStatus.DONE) now else null
                    )
                )
            }
        }
    }

    suspend fun deleteSubtask(taskId: Long, subtaskId: Long) {
        db.withTransaction {
            subtaskDao.delete(subtaskId)
            val task = taskDao.byId(taskId) ?: return@withTransaction
            val after = subSnapshots(taskId)
            // 删到一条子任务都不剩时父任务保持原状，不因「0 条全完成」被误判
            if (after.isNotEmpty()) {
                val next = TaskRules.statusAfterSubtaskToggle(TaskStatus.from(task.status), after)
                if (TaskStatus.from(task.status) != next) {
                    taskDao.update(
                        task.copy(
                            status = next.key,
                            completedAt = if (next == TaskStatus.DONE) System.currentTimeMillis() else null
                        )
                    )
                }
            }
        }
    }

    suspend fun subtasksOf(taskId: Long): List<SubtaskEntity> = subtaskDao.byTask(taskId)

    // ---- 项目 ----

    suspend fun addProject(name: String, note: String = "", now: Long = System.currentTimeMillis()): Long =
        projectDao.insert(
            ProjectEntity(name = name.trim(), note = note, createdAt = now)
        )

    suspend fun updateProject(project: ProjectEntity) = projectDao.update(project)

    suspend fun setProjectStatus(projectId: Long, status: ProjectStatus, now: Long = System.currentTimeMillis()) {
        val project = projectDao.byId(projectId) ?: return
        projectDao.update(
            project.copy(
                status = status.key,
                completedAt = if (status == ProjectStatus.COMPLETED) now else null
            )
        )
    }

    /**
     * 删除项目**不删任务**：任务退回「不挂项目」，
     * 否则一次误删会连带丢掉整个项目的关键任务（用户故事 31 的同一类风险）。
     */
    suspend fun deleteProjectKeepTasks(projectId: Long) {
        db.withTransaction {
            taskDao.detachProject(projectId)
            projectDao.delete(projectId)
        }
    }

    suspend fun projectsOnce(): List<ProjectEntity> = projectDao.allOnce()

    // ---- 收集箱 ----

    suspend fun addInboxItem(title: String, now: Long = System.currentTimeMillis()): Long? {
        val normalized = InboxConversion.normalizeTitle(title) ?: return null
        return inboxDao.insert(InboxItemEntity(title = normalized, createdAt = now))
    }

    suspend fun deleteInboxItem(id: Long) = inboxDao.delete(id)

    /**
     * 收集箱转任务：插入任务与删除速记在同一事务里，保证不会出现两份。
     */
    suspend fun convertInboxItem(
        itemId: Long,
        title: String? = null,
        projectId: Long? = null,
        subjectId: Long? = null,
        now: Long = System.currentTimeMillis()
    ): Long? {
        val item = inboxDao.allOnce().firstOrNull { it.id == itemId } ?: return null
        val plan = InboxConversion.plan(
            item = InboxConversion.InboxSnapshot(item.id, item.title, item.createdAt),
            title = title,
            projectId = projectId,
            subjectId = subjectId
        )
        if (!plan.isAtomic) return null
        return db.withTransaction {
            val id = taskDao.insert(
                TaskEntity(
                    title = plan.taskTitle,
                    projectId = plan.projectId,
                    subjectId = plan.subjectId,
                    status = TaskStatus.OPEN.key,
                    createdAt = now
                )
            )
            plan.removeInboxIds.forEach { inboxDao.delete(it) }
            id
        }
    }

    suspend fun inboxOnce(): List<InboxItemEntity> = inboxDao.allOnce()

    // ---- 重复任务 ----

    /**
     * 把到期的重复模板展开成今天的实例。幂等：同一天重复调用不会重复插入
     * （唯一索引 + 领域层判重双保险）。
     *
     * @param today 今天的本地零点；由调用方注入，便于测试
     */
    suspend fun expandRepeatingTasks(
        today: Long,
        zone: TimeZone = TimeZone.getDefault(),
        now: Long = System.currentTimeMillis()
    ): Int {
        val all = taskDao.allOnce()
        // 项目完成或归档后不再展开它的重复模板（用户故事 19）
        val visibleProjectIds = projectDao.allOnce()
            .filter { ProjectStatus.from(it.status).visibleInDailyList }
            .map { it.id }
            .toSet()
        val drafts = RepeatExpander.draftsFor(
            templates = all.map { it.toSnapshot() },
            existing = all.filter { it.templateId != null }.map { it.toSnapshot() },
            today = today,
            zone = zone,
            visibleProjectIds = visibleProjectIds
        )
        if (drafts.isEmpty()) return 0
        val todayEnd = StatsAggregator.nextDay(RepeatExpander.startOfDay(today, zone), zone) - 1
        db.withTransaction {
            drafts.forEach { draft ->
                taskDao.insert(
                    TaskEntity(
                        title = draft.title,
                        projectId = draft.projectId,
                        subjectId = draft.subjectId,
                        status = TaskStatus.OPEN.key,
                        plannedPomodoros = draft.plannedPomodoros,
                        // 今天的实例截止在今晚 23:59:59，既落在「今天」分区，又不会被判逾期
                        dueAt = todayEnd,
                        repeatRule = RepeatRule.NONE.key,
                        isTemplate = false,
                        templateId = draft.templateId,
                        instanceDay = draft.instanceDay,
                        createdAt = now
                    )
                )
            }
        }
        return drafts.size
    }

    private suspend fun subSnapshots(taskId: Long): List<SubtaskSnapshot> =
        subtaskDao.byTask(taskId).map {
            SubtaskSnapshot(id = it.id, taskId = it.taskId, title = it.title, done = it.done)
        }

    /** 把悬空的项目 / 科目 id 退为空，保证任务不会挂到看不见的父对象上 */
    private suspend fun sanitizeOwnership(projectId: Long?, subjectId: Long?): Pair<Long?, Long?> {
        val projectIds = projectDao.allOnce().map { it.id }.toSet()
        val subjectIds = db.subjectDao().allOnce().map { it.id }.toSet()
        if (TaskRules.hasValidOwnership(projectId, subjectId, projectIds, subjectIds)) {
            return projectId to subjectId
        }
        val safeProject = projectId?.takeIf { it in projectIds }
        val safeSubject = subjectId?.takeIf { it in subjectIds }
        return safeProject to safeSubject
    }
}

/** 实体 → 领域快照 */
fun TaskEntity.toSnapshot(): TaskSnapshot = TaskSnapshot(
    id = id,
    title = title,
    status = TaskStatus.from(status),
    projectId = projectId,
    subjectId = subjectId,
    dueAt = dueAt,
    createdAt = createdAt,
    completedAt = completedAt,
    isTemplate = isTemplate,
    templateId = templateId,
    instanceDay = instanceDay,
    repeatRule = RepeatRule.from(repeatRule),
    plannedPomodoros = plannedPomodoros
)
