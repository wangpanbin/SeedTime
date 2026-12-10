package com.binbin.seedtime.domain.task

/**
 * 任务规则的领域快照。
 *
 * 只带规则需要的字段，不直接依赖 Room 实体：这样规则可以在 JVM 上测，
 * 数据层换存储也不影响这里。
 */
data class TaskSnapshot(
    val id: Long,
    val title: String,
    val status: TaskStatus = TaskStatus.OPEN,
    val projectId: Long? = null,
    val subjectId: Long? = null,
    val dueAt: Long? = null,
    val createdAt: Long = 0L,
    val completedAt: Long? = null,
    val isTemplate: Boolean = false,
    val templateId: Long? = null,
    val instanceDay: Long? = null,
    val repeatRule: RepeatRule = RepeatRule.NONE,
    val plannedPomodoros: Int = 1
)

/** 子任务快照 */
data class SubtaskSnapshot(
    val id: Long,
    val taskId: Long,
    val title: String,
    val done: Boolean = false
)

/** 子任务进度 */
data class SubtaskProgress(
    val total: Int,
    val done: Int
) {
    /** 没有子任务时进度为 0（不把「没拆过」算成完成） */
    val ratio: Float get() = if (total <= 0) 0f else done.toFloat() / total.toFloat()
    val allDone: Boolean get() = total > 0 && done == total
}

/**
 * 任务与子任务的状态流转规则（纯函数，全部可 JVM 测）。
 */
object TaskRules {

    /** 某个任务的子任务进度 */
    fun progress(subtasks: List<SubtaskSnapshot>): SubtaskProgress =
        SubtaskProgress(total = subtasks.size, done = subtasks.count { it.done })

    /**
     * 勾完所有子任务后父任务的状态。
     *
     * 规则：有子任务且全部完成 → DONE；否则保持 OPEN。
     * 子任务没做完时父任务不能是 DONE——否则进度是假的。
     */
    fun parentStatusAfterSubtasks(subtasks: List<SubtaskSnapshot>): TaskStatus =
        if (progress(subtasks).allDone) TaskStatus.DONE else TaskStatus.OPEN

    /**
     * 勾选/取消勾选一个子任务之后，父任务是否要跟着变。
     * @param current 父任务当前状态
     * @return 父任务的目标状态
     */
    fun statusAfterSubtaskToggle(
        current: TaskStatus,
        subtasksAfter: List<SubtaskSnapshot>
    ): TaskStatus = when {
        // 全部勾完：父任务自动完成
        progress(subtasksAfter).allDone -> TaskStatus.DONE
        // 任一子任务被取消：父任务退回未完成，进度必须真实
        current == TaskStatus.DONE -> TaskStatus.OPEN
        else -> current
    }

    /**
     * 任务分区。
     *
     * @param todayEnd 今天 24:00（本地时区）的时间戳
     * @param now 当前时间，用来判断是否已逾期
     */
    fun bucket(task: TaskSnapshot, todayEnd: Long, now: Long): TaskBucket = when {
        task.status == TaskStatus.DONE -> TaskBucket.DONE
        task.dueAt != null && task.dueAt < todayEnd -> TaskBucket.TODAY
        else -> TaskBucket.LATER
    }

    /** 是否逾期（未完成且截止时间已过） */
    fun isOverdue(task: TaskSnapshot, now: Long): Boolean =
        task.status == TaskStatus.OPEN && task.dueAt != null && task.dueAt < now

    /** 项目的任务进度（以任务条数计） */
    fun projectProgress(tasks: List<TaskSnapshot>): SubtaskProgress =
        SubtaskProgress(
            total = tasks.size,
            done = tasks.count { it.status == TaskStatus.DONE }
        )

    /**
     * 归属校验：任务的所属项目与科目都必须存在，或为空。
     * 用了不存在的 id 会把任务挂到看不见的地方，属于数据错误。
     */
    fun hasValidOwnership(
        projectId: Long?,
        subjectId: Long?,
        projectIds: Set<Long>,
        subjectIds: Set<Long>
    ): Boolean = (projectId == null || projectId in projectIds) &&
        (subjectId == null || subjectId in subjectIds)

    /**
     * 任务可以作为专注入口的条件：未完成、且不是重复模板
     * （模板本身不出现在今天的清单里，也不该被当成一次专注的目标）。
     */
    fun canStartFocus(task: TaskSnapshot): Boolean =
        task.status == TaskStatus.OPEN && !task.isTemplate

    /**
     * 项目完成或归档后，它的任务不再出现在日常清单里（用户故事 19）。
     *
     * 没挂项目、或项目已不存在（悬空 id）时按可见处理：
     * 宁可多显示一条，也不要凭空把一个真实存在的任务藏掉。
     */
    fun isVisibleInDailyList(projectId: Long?, projectStatuses: Map<Long, ProjectStatus>): Boolean {
        if (projectId == null) return true
        val status = projectStatuses[projectId] ?: return true
        return status.visibleInDailyList
    }

    /**
     * 删除一个任务会连带删掉的东西。UI 用它在确认对话框里如实报出影响面：
     * 「删除任务前有确认」是硬规则，不能静默丢子任务。
     */
    data class DeletionPlan(
        val taskId: Long,
        val subtaskIds: List<Long>
    )

    fun deletionPlan(task: TaskSnapshot, subtasks: List<SubtaskSnapshot>): DeletionPlan =
        DeletionPlan(
            taskId = task.id,
            subtaskIds = subtasks.filter { it.taskId == task.id }.map { it.id }
        )
}
