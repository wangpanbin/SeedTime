package com.binbin.seedtime.domain.task

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.TimeZone

/**
 * 重复任务展开：时间全部注入，断言模板展开成当天实例、实例完成不影响模板、
 * 模板本身不进清单、跨时区与跨月边界正确。
 */
class RepeatExpanderTest {

    private val utc: TimeZone = TimeZone.getTimeZone("UTC")
    private val shanghai: TimeZone = TimeZone.getTimeZone("Asia/Shanghai")

    private fun day(year: Int, month: Int, dayOfMonth: Int, zone: TimeZone = utc): Long {
        val cal = Calendar.getInstance(zone)
        cal.clear()
        cal.set(year, month - 1, dayOfMonth, 0, 0, 0)
        return cal.timeInMillis
    }

    private fun template(
        id: Long = 10L,
        title: String = "每天读三十页",
        repeat: RepeatRule = RepeatRule.DAILY,
        dueAt: Long? = null
    ) = TaskSnapshot(
        id = id,
        title = title,
        isTemplate = true,
        repeatRule = repeat,
        dueAt = dueAt,
        plannedPomodoros = 2
    )

    @Test
    fun `模板展开成当天实例`() {
        val today = day(2026, 2, 9)
        val drafts = RepeatExpander.draftsFor(
            templates = listOf(template()),
            existing = emptyList(),
            today = today,
            zone = utc
        )
        assertEquals(1, drafts.size)
        assertEquals("每天读三十页", drafts.single().title)
        assertEquals(10L, drafts.single().templateId)
        assertEquals(today, drafts.single().instanceDay)
        assertEquals(2, drafts.single().plannedPomodoros)
    }

    @Test
    fun `同一天重复展开是幂等的`() {
        val today = day(2026, 2, 9)
        val existing = listOf(
            TaskSnapshot(id = 100, title = "每天读三十页", templateId = 10L, instanceDay = today)
        )
        val drafts = RepeatExpander.draftsFor(listOf(template()), existing, today, utc)
        assertTrue(drafts.isEmpty())
    }

    @Test
    fun `实例完成不影响模板状态`() {
        val drafts = RepeatExpander.draftsFor(listOf(template()), emptyList(), day(2026, 2, 9), utc)
        assertEquals(1, drafts.size)
        // 模板永远保持 OPEN：实例完成后再算一次，仍然能展开
        val again = RepeatExpander.draftsFor(
            listOf(template()),
            listOf(TaskSnapshot(id = 11, title = "实例", templateId = 10L, instanceDay = day(2026, 2, 9))),
            day(2026, 2, 10),
            utc
        )
        assertEquals(1, again.size)
        assertEquals(TaskStatus.OPEN, RepeatExpander.templateStatusAfterInstanceDone(template()))
    }

    @Test
    fun `不是模板的任务不参与展开`() {
        val task = TaskSnapshot(id = 20, title = "普通任务", dueAt = null)
        assertTrue(RepeatExpander.draftsFor(listOf(task), emptyList(), day(2026, 2, 9), utc).isEmpty())
    }

    @Test
    fun `不重复的模板不展开`() {
        val drafts = RepeatExpander.draftsFor(
            templates = listOf(template(repeat = RepeatRule.NONE)),
            existing = emptyList(),
            today = day(2026, 2, 9),
            zone = utc
        )
        assertTrue(drafts.isEmpty())
    }

    @Test
    fun `模板截止日早于今天时不再展开`() {
        val today = day(2026, 2, 9)
        val expired = template(dueAt = day(2026, 2, 8))
        assertTrue(RepeatExpander.draftsFor(listOf(expired), emptyList(), today, utc).isEmpty())
        // 截止日就是今天仍然展开
        val lastDay = template(dueAt = today)
        assertEquals(1, RepeatExpander.draftsFor(listOf(lastDay), emptyList(), today, utc).size)
    }

    @Test
    fun `跨月边界按本地零点展开`() {
        val today = day(2026, 1, 31)
        val drafts = RepeatExpander.draftsFor(listOf(template()), emptyList(), today, utc)
        assertEquals(today, drafts.single().instanceDay)
        // 下一天（2 月 1 日）能再展开一条新实例
        val next = RepeatExpander.draftsFor(
            listOf(template()),
            emptyList(),
            day(2026, 2, 1),
            utc
        )
        assertEquals(1, next.size)
        assertEquals(day(2026, 2, 1), next.single().instanceDay)
    }

    @Test
    fun `跨时区时实例日期按传入时区归一`() {
        // 2026-02-09 20:00 UTC = 2026-02-10 04:00 上海
        val instant = day(2026, 2, 9, utc) + 20 * 3_600_000L
        val shanghaiDay = RepeatExpander.startOfDay(instant, shanghai)
        assertEquals(day(2026, 2, 10, shanghai), shanghaiDay)

        val drafts = RepeatExpander.draftsFor(listOf(template()), emptyList(), instant, shanghai)
        assertEquals(day(2026, 2, 10, shanghai), drafts.single().instanceDay)
    }

    @Test
    fun `项目完成或归档后不再展开它的重复模板`() {
        val today = day(2026, 2, 9)
        val inProject = template(id = 30L).copy(projectId = 5L)
        val looseTemplate = template(id = 31L)

        // 项目 5 已归档：带项目的模板不展开，不挂项目的模板照旧展开
        val drafts = RepeatExpander.draftsFor(
            templates = listOf(inProject, looseTemplate),
            existing = emptyList(),
            today = today,
            zone = utc,
            visibleProjectIds = setOf(9L)
        )
        assertEquals(listOf(31L), drafts.map { it.templateId })

        // 不传可见项目集合时退为不按项目过滤（保持旧调用方行为）
        assertEquals(
            2,
            RepeatExpander.draftsFor(listOf(inProject, looseTemplate), emptyList(), today, utc).size
        )
    }
}
