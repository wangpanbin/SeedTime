package com.binbin.seedtime.domain.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 收集箱转任务：计划必须同时包含「建任务」与「删速记」，否则会出现两份。 */
class InboxConversionTest {

    private val item = InboxConversion.InboxSnapshot(id = 42L, title = "  复习单词  ", createdAt = 1L)

    @Test
    fun `转换计划包含源条目且非空`() {
        val plan = InboxConversion.plan(item, projectId = 7L, subjectId = 3L)
        assertEquals("复习单词", plan.taskTitle)
        assertEquals(listOf(42L), plan.removeInboxIds)
        assertEquals(7L, plan.projectId)
        assertEquals(3L, plan.subjectId)
        assertTrue(plan.isAtomic)
    }

    @Test
    fun `用户改过的标题优先`() {
        val plan = InboxConversion.plan(item, title = "  背 100 个单词 ")
        assertEquals("背 100 个单词", plan.taskTitle)
    }

    @Test
    fun `空白标题退回原速记标题`() {
        val plan = InboxConversion.plan(item, title = "   ")
        assertEquals("复习单词", plan.taskTitle)
        assertTrue(plan.isAtomic)
    }

    @Test
    fun `没有要删除的条目就不算原子计划`() {
        val broken = InboxConversion.Plan(
            taskTitle = "任务",
            projectId = null,
            subjectId = null,
            removeInboxIds = emptyList()
        )
        assertFalse(broken.isAtomic)
    }

    @Test
    fun `空标题不接受`() {
        assertNull(InboxConversion.normalizeTitle("   "))
        assertEquals("写论文", InboxConversion.normalizeTitle("  写论文  "))
    }
}
