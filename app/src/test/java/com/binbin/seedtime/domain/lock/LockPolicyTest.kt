package com.binbin.seedtime.domain.lock

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 锁机判定、紧急退出配额、违规后果 */
class LockPolicyTest {

    @Test
    fun `非白名单应用被拦截`() {
        val decision = WhitelistPolicy.evaluate("com.tencent.mm", setOf("com.android.chrome"))
        assertTrue(decision.blocked)
        assertEquals(ConstraintLevel.BEST_EFFORT, decision.level)
    }

    @Test
    fun `白名单应用放行`() {
        assertFalse(WhitelistPolicy.evaluate("com.android.chrome", setOf("com.android.chrome")).blocked)
    }

    @Test
    fun `自身与输入法永远放行`() {
        assertFalse(WhitelistPolicy.evaluate("com.binbin.seedtime", emptySet()).blocked)
        assertFalse(WhitelistPolicy.evaluate("com.android.inputmethod.latin", emptySet()).blocked)
        assertTrue(WhitelistPolicy.isAlwaysAllowed("com.android.inputmethod.pinyin.other"))
    }

    @Test
    fun `无法识别前台应用时不拦截`() {
        assertFalse(WhitelistPolicy.evaluate(null, emptySet()).blocked)
    }

    @Test
    fun `紧急退出配额按自然日重置`() {
        val quota = EscapeQuota(limitPerDay = 3)
        var state = EscapeQuota.State(usedDate = "2026-03-10", usedCount = 2)
        assertEquals(1, quota.remaining(state, "2026-03-10"))
        assertTrue(quota.canEscape(state, "2026-03-10"))

        state = quota.consume(state, "2026-03-10")
        assertEquals(3, state.usedCount)
        assertEquals(0, quota.remaining(state, "2026-03-10"))
        assertFalse(quota.canEscape(state, "2026-03-10"))

        // 换一天：配额回到 3
        assertEquals(3, quota.remaining(state, "2026-03-11"))
        assertTrue(quota.canEscape(state, "2026-03-11"))
    }

    @Test
    fun `消耗配额在跨日时从零开始计数`() {
        val quota = EscapeQuota(limitPerDay = 3)
        val old = EscapeQuota.State(usedDate = "2026-03-09", usedCount = 3)
        val next = quota.consume(old, "2026-03-10")
        assertEquals("2026-03-10", next.usedDate)
        assertEquals(1, next.usedCount)
    }

    @Test
    fun `配额用完后剩余不为负`() {
        val quota = EscapeQuota(limitPerDay = 1)
        val state = EscapeQuota.State("2026-03-10", 5)
        assertEquals(0, quota.remaining(state, "2026-03-10"))
    }

    @Test
    fun `有违规时本次专注作废且断连击`() {
        assertEquals(ViolationPolicy.STATUS_ABORTED, ViolationPolicy.finalStatus(1))
        assertTrue(ViolationPolicy.breaksStreak(1))

        assertEquals(ViolationPolicy.STATUS_COMPLETED, ViolationPolicy.finalStatus(0))
        assertFalse(ViolationPolicy.breaksStreak(0))
    }
}
