package com.binbin.seedtime.domain.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 任务规则：状态流转、子任务向上传播、项目进度、归属校验、删除影响面。
 * 只测外部可观察的行为，时间与 id 全部由用例提供。
 */
class TaskRulesTest {

    private fun subtask(id: Long, done: Boolean, taskId: Long = 1L) = SubtaskSnapshot(
        id = id,
        taskId = taskId,
        title = "子任务 $id",
        done = done
    )

    @Test
    fun `子任务全部完成后父任务自动完成`() {
        val after = listOf(subtask(1, true), subtask(2, true))
        assertEquals(TaskStatus.DONE, TaskRules.parentStatusAfterSubtasks(after))
    }

    @Test
    fun `子任务没做完时父任务保持未完成`() {
        val after = listOf(subtask(1, true), subtask(2, false))
        assertEquals(TaskStatus.OPEN, TaskRules.parentStatusAfterSubtasks(after))
    }

    @Test
    fun `没有子任务时不会把父任务判成完成`() {
        val progress = TaskRules.progress(emptyList())
        assertEquals(0, progress.total)
        assertEquals(0f, progress.ratio, 0.0001f)
        assertFalse(progress.allDone)
        assertEquals(TaskStatus.OPEN, TaskRules.parentStatusAfterSubtasks(emptyList()))
    }

    @Test
    fun `勾完最后一个子任务父任务变完成`() {
        val after = listOf(subtask(1, true), subtask(2, true))
        assertEquals(
            TaskStatus.DONE,
            TaskRules.statusAfterSubtaskToggle(TaskStatus.OPEN, after)
        )
    }

    @Test
    fun `取消一个子任务后已完成父任务退回未完成`() {
        val after = listOf(subtask(1, true), subtask(2, false))
        assertEquals(
            TaskStatus.OPEN,
            TaskRules.statusAfterSubtaskToggle(TaskStatus.DONE, after)
        )
    }

    @Test
    fun `进度比例按已完成子任务计算`() {
        val progress = TaskRules.progress(listOf(subtask(1, true), subtask(2, false), subtask(3, false)))
        assertEquals(3, progress.total)
        assertEquals(1, progress.done)
        assertEquals(1f / 3f, progress.ratio, 0.0001f)
    }

    @Test
    fun `项目进度按任务条数统计`() {
        val tasks = listOf(
            TaskSnapshot(id = 1, title = "甲", status = TaskStatus.DONE),
            TaskSnapshot(id = 2, title = "乙", status = TaskStatus.OPEN),
            TaskSnapshot(id = 3, title = "丙", status = TaskStatus.DONE)
        )
        val progress = TaskRules.projectProgress(tasks)
        assertEquals(3, progress.total)
        assertEquals(2, progress.done)
    }

    @Test
    fun `任务分区按截止日落到今天或以后`() {
        val todayEnd = 2_000_000_000_000L
        val now = todayEnd - 3_600_000L
        val today = TaskSnapshot(id = 1, title = "今天", dueAt = todayEnd - 1)
        val later = TaskSnapshot(id = 2, title = "以后", dueAt = todayEnd + 86_400_000L)
        val noDue = TaskSnapshot(id = 3, title = "无截止")
        val done = TaskSnapshot(id = 4, title = "完成", status = TaskStatus.DONE)

        assertEquals(TaskBucket.TODAY, TaskRules.bucket(today, todayEnd, now))
        assertEquals(TaskBucket.LATER, TaskRules.bucket(later, todayEnd, now))
        assertEquals(TaskBucket.LATER, TaskRules.bucket(noDue, todayEnd, now))
        assertEquals(TaskBucket.DONE, TaskRules.bucket(done, todayEnd, now))
    }

    @Test
    fun `逾期判据只看未完成且有截止日`() {
        val now = 1_000L
        assertTrue(TaskRules.isOverdue(TaskSnapshot(1, "甲", dueAt = 999L), now))
        assertFalse(TaskRules.isOverdue(TaskSnapshot(2, "乙", dueAt = 999L, status = TaskStatus.DONE), now))
        assertFalse(TaskRules.isOverdue(TaskSnapshot(3, "丙", dueAt = null), now))
    }

    @Test
    fun `归属校验要求项目与科目都存在`() {
        assertTrue(TaskRules.hasValidOwnership(1L, 2L, setOf(1L), setOf(2L)))
        assertTrue(TaskRules.hasValidOwnership(null, null, emptySet(), emptySet()))
        assertFalse(TaskRules.hasValidOwnership(9L, null, setOf(1L), setOf(2L)))
        assertFalse(TaskRules.hasValidOwnership(null, 9L, setOf(1L), setOf(2L)))
    }

    @Test
    fun `重复模板不能直接开始专注`() {
        assertFalse(TaskRules.canStartFocus(TaskSnapshot(1, "每天读书", isTemplate = true)))
        assertFalse(TaskRules.canStartFocus(TaskSnapshot(2, "已完成", status = TaskStatus.DONE)))
        assertTrue(TaskRules.canStartFocus(TaskSnapshot(3, "写作业")))
    }

    @Test
    fun `删除计划会列出要一起删掉的子任务`() {
        val task = TaskSnapshot(id = 7, title = "大任务")
        val plan = TaskRules.deletionPlan(
            task,
            listOf(subtask(1, true, taskId = 7), subtask(2, false, taskId = 7), subtask(3, false, taskId = 8))
        )
        assertEquals(7L, plan.taskId)
        assertEquals(listOf(1L, 2L), plan.subtaskIds)
    }

    @Test
    fun `项目完成或归档后它的任务从日常清单收起`() {
        val statuses = mapOf(
            1L to ProjectStatus.ACTIVE,
            2L to ProjectStatus.COMPLETED,
            3L to ProjectStatus.ARCHIVED
        )
        assertTrue(TaskRules.isVisibleInDailyList(1L, statuses))
        assertFalse(TaskRules.isVisibleInDailyList(2L, statuses))
        assertFalse(TaskRules.isVisibleInDailyList(3L, statuses))
        // 不挂项目、或项目已不存在（悬空 id）时按可见处理，不凭空藏任务
        assertTrue(TaskRules.isVisibleInDailyList(null, statuses))
        assertTrue(TaskRules.isVisibleInDailyList(99L, statuses))
    }
}
