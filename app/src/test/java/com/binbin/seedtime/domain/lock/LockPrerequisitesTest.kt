package com.binbin.seedtime.domain.lock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 锁机开启前置条件：没设 PIN 不许开、配额下限是 1、两处界面共用量程。
 * 这三条是 v2 批次 0 的核心缺陷护栏。
 */
class LockPrerequisitesTest {

    @Test
    fun `未设置 PIN 时不允许开启锁机`() {
        assertEquals(
            LockPrerequisites.Gate.PIN_REQUIRED,
            LockPrerequisites.evaluate(pinConfigured = false, escapeLimitPerDay = 3)
        )
        assertFalse(LockPrerequisites.canEnableLock(pinConfigured = false, escapeLimitPerDay = 3))
    }

    @Test
    fun `配额为 0 时不允许开启锁机`() {
        assertEquals(
            LockPrerequisites.Gate.QUOTA_INVALID,
            LockPrerequisites.evaluate(pinConfigured = true, escapeLimitPerDay = 0)
        )
        assertFalse(LockPrerequisites.canEnableLock(pinConfigured = true, escapeLimitPerDay = 0))
    }

    @Test
    fun `PIN 已设置且配额合法时允许开启`() {
        assertTrue(LockPrerequisites.canEnableLock(pinConfigured = true, escapeLimitPerDay = 1))
        assertTrue(LockPrerequisites.canEnableLock(pinConfigured = true, escapeLimitPerDay = 10))
    }

    @Test
    fun `配额量程下限是 1 上限是 10`() {
        assertEquals(1, LockPrerequisites.ESCAPE_LIMIT_RANGE.first)
        assertEquals(10, LockPrerequisites.ESCAPE_LIMIT_RANGE.last)
        assertEquals(1, LockPrerequisites.ESCAPE_LIMIT_MIN)
        assertEquals(10, LockPrerequisites.ESCAPE_LIMIT_MAX)
    }

    @Test
    fun `旧设置里存过 0 会被抬到下限 1`() {
        assertEquals(1, LockPrerequisites.normalizeQuota(0))
        assertEquals(1, LockPrerequisites.normalizeQuota(-5))
        assertEquals(10, LockPrerequisites.normalizeQuota(99))
        assertEquals(3, LockPrerequisites.normalizeQuota(3))
    }
}
