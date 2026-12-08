package com.binbin.seedtime.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 账本哈希链：正常链、改字段、断链三种情形 */
class HashChainTest {

    /** 复刻 SessionDao.appendWithChain 的行为，避免测试依赖 Room */
    private fun buildChain(vararg sessions: SessionEntity): List<SessionEntity> {
        val out = ArrayList<SessionEntity>()
        var prev = HashChain.GENESIS
        sessions.forEachIndexed { index, session ->
            val sealed = session.copy(id = index + 1L, prevHash = prev, hash = "")
                .let { it.copy(hash = HashChain.compute(it)) }
            out.add(sealed)
            prev = sealed.hash
        }
        return out
    }

    private fun session(
        startedAt: Long,
        actualMillis: Long = 25 * 60_000L,
        status: String = "COMPLETED",
        violations: Int = 0
    ) = SessionEntity(
        subjectId = 1L,
        plannedMinutes = 25,
        startedAt = startedAt,
        endedAt = startedAt + actualMillis,
        actualMillis = actualMillis,
        status = status,
        violationCount = violations,
        plannedBreakMinutes = 5,
        prevHash = "",
        hash = ""
    )

    @Test
    fun `正常链校验通过`() {
        val chain = buildChain(session(1_000L), session(2_000L), session(3_000L))
        assertEquals(-1, HashChain.verify(chain))
        assertTrue(HashChain.isIntact(chain))
    }

    @Test
    fun `改动任一条的字段会被定位到该条`() {
        val chain = buildChain(session(1_000L), session(2_000L), session(3_000L))
        val tampered = chain.mapIndexed { index, row ->
            if (index == 1) row.copy(actualMillis = 60 * 60_000L) else row
        }
        assertEquals(1, HashChain.verify(tampered))
    }

    @Test
    fun `删除中间一条会导致链断裂`() {
        val chain = buildChain(session(1_000L), session(2_000L), session(3_000L))
        val broken = listOf(chain[0], chain[2])
        assertEquals(1, HashChain.verify(broken))
    }

    @Test
    fun `首条 prevHash 必须是 GENESIS`() {
        val chain = buildChain(session(1_000L))
        val forged = listOf(chain[0].copy(prevHash = "SOMETHING"))
        assertEquals(0, HashChain.verify(forged))
    }

    @Test
    fun `空链视为完整`() {
        assertEquals(-1, HashChain.verify(emptyList()))
    }

    @Test
    fun `同一记录重复计算结果稳定`() {
        val row = session(1_000L).copy(prevHash = HashChain.GENESIS)
        assertEquals(HashChain.compute(row), HashChain.compute(row))
    }

    @Test
    fun `违规次数参与哈希`() {
        val base = session(1_000L).copy(prevHash = HashChain.GENESIS)
        val withViolation = base.copy(violationCount = 1)
        assertTrue(HashChain.compute(base) != HashChain.compute(withViolation))
    }
}
