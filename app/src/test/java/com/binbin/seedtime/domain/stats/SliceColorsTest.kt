package com.binbin.seedtime.domain.stats

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 配色下标分配：确定性、不撞色、顺序无关。
 *
 * 这些性质是「系统随机配色」能被用户理解的前提——看起来随机，但同一科目不会自己变色，
 * 所以断言的重点不是某个具体色号，而是这三条不变量。
 */
class SliceColorsTest {

    private val palette = 8

    @Test
    fun `同一批科目重复调用结果一致`() {
        val ids = listOf<Long?>(1L, 2L, 3L)
        assertEquals(
            SliceColors.assign(ids, palette),
            SliceColors.assign(ids, palette)
        )
    }

    @Test
    fun `乱序输入结果一致`() {
        val ids = listOf<Long?>(3L, 1L, 7L, 2L, 5L)
        val expected = SliceColors.assign(ids, palette)
        assertEquals(expected, SliceColors.assign(ids.reversed(), palette))
        assertEquals(expected, SliceColors.assign(ids.shuffled(java.util.Random(42)), palette))
    }

    @Test
    fun `时长排序不影响配色`() {
        // 场景：同一个科目某天时长第一、另一天第二。配色只认 id 集合，不认顺序
        val monday = listOf<Long?>(1L, 2L, 3L)
        val tuesday = listOf<Long?>(2L, 3L, 1L)
        assertEquals(SliceColors.assign(monday, palette), SliceColors.assign(tuesday, palette))
    }

    @Test
    fun `色板够用时同一张图里不撞色`() {
        val ids = (1L..palette.toLong()).toList()
        val slots = SliceColors.assign(ids, palette).values.toList()
        assertEquals("8 个科目应有 8 个不同色位", palette, slots.toSet().size)
    }

    @Test
    fun `色位永远落在色板范围内`() {
        val ids = (1L..40L).toList()
        SliceColors.assign(ids, palette).forEach { (id, slot) ->
            assertTrue("id=$id 的色位 $slot 越界", slot in 0 until palette)
        }
    }

    @Test
    fun `超出色板容量时依旧给满一轮且允许回绕`() {
        val ids = (1L..11L).toList()
        val slots = SliceColors.assign(ids, palette)

        assertEquals(11, slots.size)
        // 前 8 个互不相同
        val firstEight = ids.take(palette).map { slots.getValue(it) }
        assertEquals(palette, firstEight.toSet().size)
        // 第 9 个之后只能回绕，但仍在范围内，且同一 id 仍恒定
        assertTrue(slots.getValue(9L) in 0 until palette)
        assertEquals(slots, SliceColors.assign(ids.shuffled(java.util.Random(7)), palette))
    }

    @Test
    fun `未分类映射到哨兵且不占色板预算`() {
        val ids = listOf<Long?>(null, 1L, 2L, 3L, 4L, 5L, 6L, 7L, 8L)
        val slots = SliceColors.assign(ids, palette)

        assertEquals(SliceColors.UNASSIGNED, slots[null])
        // 8 个真实科目仍然各占一格，没有被「未分类」挤掉
        val realSlots = slots.filterKeys { it != null }.values.toList()
        assertEquals(palette, realSlots.toSet().size)
        assertTrue("未分类不得占用真实色位", SliceColors.UNASSIGNED !in realSlots)
    }

    @Test
    fun `没有未分类时不产生 null 键`() {
        assertTrue(null !in SliceColors.assign(listOf<Long?>(1L, 2L), palette).keys)
    }

    @Test
    fun `重复 id 只分配一次`() {
        val slots = SliceColors.assign(listOf<Long?>(4L, 4L, 4L, 5L), palette)
        assertEquals(2, slots.size)
        assertTrue(slots.containsKey(4L) && slots.containsKey(5L))
    }

    @Test
    fun `空输入得到空表`() {
        assertTrue(SliceColors.assign(emptyList(), palette).isEmpty())
    }

    @Test
    fun `单色板时所有科目同色但不崩`() {
        val slots = SliceColors.assign(listOf<Long?>(1L, 2L, 3L), 1)
        assertTrue(slots.values.all { it == 0 })
    }

    @Test(expected = IllegalArgumentException::class)
    fun `色板容量为 0 时拒绝执行`() {
        SliceColors.assign(listOf<Long?>(1L), 0)
    }
}
