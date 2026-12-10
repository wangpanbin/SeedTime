package com.binbin.seedtime.domain.lock

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 锁屏专注页的模式护栏。
 *
 * 这个文件的存在理由不是「测一个 OR 有什么好测的」，而是钉住**三个来源一个都不能漏**：
 * 任何一项被从实现里删掉，这里就有一条用例变红。历史上漏掉「定时锁机」的直接后果是
 * 「定时锁机窗口内一解锁就把锁机页关掉」。
 */
class LockScreenGateTest {

    @Test
    fun `三个来源任一为真就是锁机模式`() {
        assertTrue(isLockMode(lockActive = true, runtimeLocked = false, scheduledEngaged = false))
        assertTrue(isLockMode(lockActive = false, runtimeLocked = true, scheduledEngaged = false))
        assertTrue(isLockMode(lockActive = false, runtimeLocked = false, scheduledEngaged = true))
    }

    @Test
    fun `三个来源全假才是展示模式`() {
        assertFalse(isLockMode(lockActive = false, runtimeLocked = false, scheduledEngaged = false))
    }

    @Test
    fun `定时锁机单独就能成立（无计时也要算锁机）`() {
        // 这一条是回归护栏：定时锁机窗口内没有计时，前两个来源必然为假
        assertTrue(isLockMode(lockActive = false, runtimeLocked = false, scheduledEngaged = true))
    }
}
