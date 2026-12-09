package com.binbin.seedtime.domain.dday

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * D-Day 类型的存储兼容。
 *
 * 这条护栏的意义：改版后新写入用英文 key，但老库里存的是中文。
 * 只要 [DdayKind.from] 两种都认，升级就不需要写数据迁移。
 */
class DdayKindTest {

    @Test
    fun `新写入的 key 能解析回来`() {
        DdayKind.entries.forEach { assertEquals(it, DdayKind.from(it.key)) }
    }

    @Test
    fun `旧版本直接存的中文也能解析`() {
        assertEquals(DdayKind.POSTGRAD, DdayKind.from("考研"))
        assertEquals(DdayKind.CET, DdayKind.from("四六级"))
        assertEquals(DdayKind.FINAL, DdayKind.from("期末"))
    }

    @Test
    fun `认不出来的值落到默认类型而不是崩`() {
        assertEquals(DdayKind.DEFAULT, DdayKind.from(null))
        assertEquals(DdayKind.DEFAULT, DdayKind.from(""))
        assertEquals(DdayKind.DEFAULT, DdayKind.from("别的什么"))
    }

    @Test
    fun `key 唯一且不含中文`() {
        val keys = DdayKind.entries.map { it.key }
        assertEquals(keys.size, keys.toSet().size)
        keys.forEach { key ->
            // 落库值必须是稳定标识：出现中文就说明又把展示名写进了存储
            assertEquals("key 不应包含非 ASCII 字符: $key", key.all { it.code < 128 }, true)
        }
    }
}
