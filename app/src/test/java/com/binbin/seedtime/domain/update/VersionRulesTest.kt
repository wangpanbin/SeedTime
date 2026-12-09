package com.binbin.seedtime.domain.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VersionRulesTest {

    @Test
    fun `识别 v 前缀与后缀`() {
        assertEquals(VersionRules.Version(1, 0, 1), VersionRules.parse("v1.0.1"))
        assertEquals(VersionRules.Version(1, 0, 1), VersionRules.parse("1.0.1"))
        assertEquals(VersionRules.Version(1, 0, 1, "beta"), VersionRules.parse("1.0.1-beta"))
        assertEquals(VersionRules.Version(2, 10, 3, "rc.1"), VersionRules.parse("  V2.10.3-rc.1  "))
    }

    @Test
    fun `非法版本号返回 null`() {
        assertNull(VersionRules.parse(null))
        assertNull(VersionRules.parse(""))
        assertNull(VersionRules.parse("   "))
        assertNull(VersionRules.parse("1.0"))
        assertNull(VersionRules.parse("1.0.0.0"))
        assertNull(VersionRules.parse("1.0.x"))
        assertNull(VersionRules.parse("latest"))
        assertNull(VersionRules.parse("1.0.0-"))
    }

    @Test
    fun `数字按数值比较而不是字典序`() {
        assertTrue(VersionRules.isNewer("10.0.0", "9.9.9"))
        assertFalse(VersionRules.isNewer("9.9.9", "10.0.0"))
        assertTrue(VersionRules.isNewer("1.10.0", "1.9.9"))
        assertTrue(VersionRules.isNewer("1.0.10", "1.0.9"))
    }

    @Test
    fun `相同版本不比新`() {
        assertFalse(VersionRules.isNewer("1.0.1", "1.0.1"))
        assertFalse(VersionRules.isNewer("v1.0.1", "1.0.1"))
        assertEquals(0, VersionRules.compare("v1.0.1", "1.0.1"))
    }

    @Test
    fun `正式版高于同号预发布版`() {
        assertTrue(VersionRules.isNewer("1.0.1", "1.0.1-beta"))
        assertFalse(VersionRules.isNewer("1.0.1-beta", "1.0.1"))
        assertTrue(VersionRules.isNewer("1.0.2-beta", "1.0.1"))
    }

    @Test
    fun `任一侧不可解析时判定为不比新`() {
        assertFalse(VersionRules.isNewer(null, "1.0.0"))
        assertFalse(VersionRules.isNewer("1.0.0", null))
        assertFalse(VersionRules.isNewer("garbage", "1.0.0"))
        assertNull(VersionRules.compare("1.0.0", "not-a-version"))
    }

    @Test
    fun `versionCode 与构建脚本算法一致`() {
        assertEquals(10001, VersionRules.parse("1.0.1")!!.code)
        assertEquals(10000, VersionRules.parse("1.0.0")!!.code)
        assertEquals(10203, VersionRules.parse("1.2.3")!!.code)
        assertEquals(21000, VersionRules.parse("2.10.0")!!.code)
    }
}
