package com.binbin.seedtime.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 补录与哈希链的语义：链保证的是**插入顺序**，不是业务时间顺序。
 *
 * 这条测试是文档 docs/data-format.md 里那段话的护栏：
 * 先补录 15 点、再补录 9 点，链仍然是绿的（因为按插入顺序接链尾），
 * 但这不代表记录按时间排好了。
 */
class BackfillChainTest {

    private fun append(
        chain: MutableList<SessionEntity>,
        startedAt: Long,
        source: String = SessionEntity.SOURCE_LIVE
    ): SessionEntity {
        val prev = chain.lastOrNull()?.hash ?: HashChain.GENESIS
        val raw = SessionEntity(
            subjectId = 1L,
            plannedMinutes = 25,
            startedAt = startedAt,
            endedAt = startedAt + 25 * 60_000L,
            actualMillis = 25 * 60_000L,
            status = "COMPLETED",
            violationCount = 0,
            plannedBreakMinutes = 0,
            prevHash = prev,
            hash = "",
            source = source
        )
        val sealed = raw.copy(hash = HashChain.compute(raw))
        chain.add(sealed)
        return sealed
    }

    @Test
    fun `补录以插入顺序进链尾且链校验通过`() {
        val chain = mutableListOf<SessionEntity>()
        append(chain, startedAt = 1_700_000_000_000L) // 实时
        append(chain, startedAt = 1_700_010_000_000L, source = SessionEntity.SOURCE_BACKFILL) // 先补录晚的
        append(chain, startedAt = 1_699_990_000_000L, source = SessionEntity.SOURCE_BACKFILL) // 再补录早的

        assertEquals(-1, HashChain.verify(chain))
        // 链上的顺序与插入顺序一致，而不是按 startedAt 排序
        assertEquals(
            listOf(1_700_000_000_000L, 1_700_010_000_000L, 1_699_990_000_000L),
            chain.map { it.startedAt }
        )
        assertTrue(chain.drop(1).all { it.source == SessionEntity.SOURCE_BACKFILL })
    }

    @Test
    fun `改掉补录记录的业务时间会断链`() {
        val chain = mutableListOf<SessionEntity>()
        append(chain, startedAt = 1_700_000_000_000L)
        append(chain, startedAt = 1_700_010_000_000L, source = SessionEntity.SOURCE_BACKFILL)

        val tampered = chain.toMutableList()
        tampered[1] = tampered[1].copy(startedAt = 1_600_000_000_000L)
        assertEquals(1, HashChain.verify(tampered))
    }

    @Test
    fun `来源与暂停次数不参与哈希`() {
        // 补录标记与暂停次数是展示属性，不进 canonical 字段；
        // 这样 v1 老记录升级后补上默认值不会导致整条链失效。
        val base = SessionEntity(
            subjectId = 1L,
            plannedMinutes = 25,
            startedAt = 1_700_000_000_000L,
            endedAt = 1_700_001_500_000L,
            actualMillis = 1_500_000L,
            status = "COMPLETED",
            violationCount = 0,
            plannedBreakMinutes = 5,
            prevHash = HashChain.GENESIS,
            hash = ""
        )
        val withExtras = base.copy(
            source = SessionEntity.SOURCE_BACKFILL,
            pauseCount = 3,
            note = "补录"
        )
        assertEquals(HashChain.compute(base), HashChain.compute(withExtras))
    }
}
