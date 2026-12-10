package com.binbin.seedtime.domain.quote

import com.binbin.seedtime.domain.timer.TimerPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 鼓励语阶段判定与语料的护栏 */
class EncouragementRulesTest {

    private fun stage(
        phase: TimerPhase = TimerPhase.FOCUSING,
        fraction: Float = 0f,
        remaining: Long = 10 * 60_000L
    ) = EncouragementRules.stageOf(phase, fraction, remaining)

    @Test
    fun `暂停优先于一切`() {
        assertEquals(
            EncourageStage.PAUSED,
            stage(phase = TimerPhase.PAUSED, fraction = 0.9f, remaining = 30_000L)
        )
    }

    @Test
    fun `休息段压过最后一分钟`() {
        // 休息只剩 30 秒时不该显示「最后一分钟」的收束语气
        assertEquals(
            EncourageStage.REST,
            stage(phase = TimerPhase.BREAKING, remaining = 30_000L)
        )
    }

    @Test
    fun `最后一分钟优先于三分段`() {
        // 240 分钟的长专注在剩 61 秒时，已完成比例 > 0.99——必须是 FINAL_MINUTE 而不是 PUSH
        assertEquals(
            EncourageStage.FINAL_MINUTE,
            stage(fraction = 0.99f, remaining = 60_000L)
        )
        assertEquals(
            EncourageStage.FINAL_MINUTE,
            stage(fraction = 0.05f, remaining = 1L)
        )
    }

    @Test
    fun `三分段边界`() {
        assertEquals(EncourageStage.OPENING, stage(fraction = 0f, remaining = 25 * 60_000L))
        assertEquals(EncourageStage.OPENING, stage(fraction = 0.149f, remaining = 25 * 60_000L))
        assertEquals(EncourageStage.STEADY, stage(fraction = 0.15f, remaining = 25 * 60_000L))
        assertEquals(EncourageStage.STEADY, stage(fraction = 0.599f, remaining = 25 * 60_000L))
        assertEquals(EncourageStage.PUSH, stage(fraction = 0.6f, remaining = 25 * 60_000L))
        assertEquals(EncourageStage.PUSH, stage(fraction = 1f, remaining = 25 * 60_000L))
    }

    @Test
    fun `越界与 NaN 的已完成比例不抛异常`() {
        assertEquals(EncourageStage.OPENING, stage(fraction = -3f))
        assertEquals(EncourageStage.PUSH, stage(fraction = 12f))
        assertEquals(EncourageStage.OPENING, stage(fraction = Float.NaN))
    }

    @Test
    fun `每个阶段都有语料且是两句话`() {
        EncourageStage.entries.forEach { stage ->
            val pool = Quotes.poolOf(stage)
            assertTrue("阶段 $stage 必须有语料", pool.isNotEmpty())
            pool.forEach { quote ->
                assertTrue("主句不能为空：$stage", quote.main.isNotBlank())
                assertTrue("副句不能为空：$stage", quote.sub.isNotBlank())
                assertNotEquals("主句与副句不能一模一样：$stage", quote.main, quote.sub)
            }
        }
    }

    @Test
    fun `同一个 seed 取到同一条`() {
        assertEquals(
            Quotes.of(EncourageStage.STEADY, 7),
            Quotes.of(EncourageStage.STEADY, 7)
        )
    }

    @Test
    fun `不同 seed 能取到不同条目`() {
        val pool = Quotes.poolOf(EncourageStage.OPENING)
        val picked = (0 until pool.size * 3).map { Quotes.of(EncourageStage.OPENING, it) }.toSet()
        assertEquals("seed 轮转必须覆盖整个池子", pool.size, picked.size)
    }

    @Test
    fun `负数 seed 不会崩`() {
        assertNotEquals(null, Quotes.of(EncourageStage.PUSH, Int.MIN_VALUE))
    }

    @Test
    fun `语料不跨阶段串味`() {
        // 随机语料池（persistence 等）不该出现在阶段语料里
        val staged = EncourageStage.entries
            .flatMap { Quotes.poolOf(it) }
            .flatMap { listOf(it.main, it.sub) }
            .toSet()
        repeat(40) {
            assertTrue("random() 与阶段语料应是两套", Quotes.random() !in staged)
        }
    }
}
