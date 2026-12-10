package com.binbin.seedtime.domain.timer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 番茄状态机：IDLE → FOCUSING → BREAKING → FOCUSING …（纯逻辑，时间全部注入） */
class TimerEngineTest {

    private val config = PomodoroConfig(
        focusMinutes = 25,
        shortBreakMinutes = 5,
        longBreakMinutes = 15,
        longBreakEvery = 4
    )
    private val engine = TimerEngine(config)

    private fun start(atRealtime: Long = 0L) =
        engine.startFocus(subjectId = 1L, subjectName = "数学", nowRealtime = atRealtime, lockActive = true, plannedMillis = 25 * 60_000L)

    @Test
    fun `开始专注后剩余时间等于计划时长`() {
        val state = start()
        assertEquals(TimerPhase.FOCUSING, state.phase)
        assertEquals(25 * 60_000L, state.remainingMillis)
        assertEquals(0L, state.elapsedMillis)
        assertTrue(state.running)
    }

    @Test
    fun `计时推进只改变剩余与已用`() {
        val state = engine.advance(start(), 60_000L)
        assertEquals(TimerPhase.FOCUSING, state.phase)
        assertEquals(24 * 60_000L, state.remainingMillis)
        assertEquals(60_000L, state.elapsedMillis)
    }

    @Test
    fun `到点后进入短休息并解除锁定`() {
        val focus = start()
        val breaking = engine.advance(focus, 25 * 60_000L)
        assertEquals(TimerPhase.BREAKING, breaking.phase)
        assertEquals(5 * 60_000L, breaking.plannedMillis)
        assertFalse(breaking.lockActive)
        assertEquals(1, breaking.cycleIndex)
    }

    @Test
    fun `第四轮休息是长休`() {
        var state = start()
        var now = 0L
        val breakLengths = ArrayList<Long>()

        repeat(4) {
            now += 25 * 60_000L // 专注跑完
            state = engine.advance(state, now)
            assertEquals(TimerPhase.BREAKING, state.phase)
            breakLengths.add(state.plannedMillis)

            now += state.plannedMillis // 休息跑完
            state = engine.advance(state, now)
            assertEquals(TimerPhase.FOCUSING, state.phase)
        }

        assertEquals(listOf(5 * 60_000L, 5 * 60_000L, 5 * 60_000L, 15 * 60_000L), breakLengths)
    }

    @Test
    fun `休息结束回到专注且时长回到配置值`() {
        var state = start()
        state = engine.advance(state, 25 * 60_000L) // 进休息
        state = engine.advance(state, 25 * 60_000L + 5 * 60_000L) // 休息结束
        assertEquals(TimerPhase.FOCUSING, state.phase)
        assertEquals(25 * 60_000L, state.plannedMillis)
        assertEquals(0L, state.elapsedMillis)
    }

    @Test
    fun `remaining 不会为负`() {
        assertEquals(0L, engine.remaining(anchorRealtime = 0L, plannedMillis = 1000L, nowRealtime = 5000L))
    }

    @Test
    fun `时钟回退不会产生负的已用时长`() {
        assertEquals(0L, engine.elapsed(anchorRealtime = 5000L, nowRealtime = 1000L))
    }

    @Test
    fun `IDLE 状态推进无副作用`() {
        val idle = TimerState()
        assertEquals(idle, engine.advance(idle, 12_345L))
    }

    @Test
    fun `番茄配置决定休息长度`() {
        assertEquals(5, config.breakMinutesAfterFocus(0))
        assertEquals(5, config.breakMinutesAfterFocus(2))
        assertEquals(15, config.breakMinutesAfterFocus(3))
        assertEquals(15, config.breakMinutesAfterFocus(7))
    }

    // ---- 暂停（v2 新增的第四态）----

    @Test
    fun `暂停后剩余时间冻结`() {
        val focusing = engine.advance(start(), 10 * 60_000L)
        val paused = engine.pause(focusing, 10 * 60_000L)
        assertEquals(TimerPhase.PAUSED, paused.phase)
        assertTrue(paused.paused)
        assertEquals(15 * 60_000L, paused.remainingMillis)
        assertEquals(10 * 60_000L, paused.elapsedMillis)

        // 暂停期间推进不改变任何计时数字
        val stillPaused = engine.advance(paused, 20 * 60_000L)
        assertEquals(paused, stillPaused)
        assertEquals(15 * 60_000L, stillPaused.remainingMillis)
    }

    @Test
    fun `恢复后接着剩余时间继续且暂停时长不计入账本`() {
        val focusing = engine.advance(start(), 10 * 60_000L)
        val paused = engine.pause(focusing, 10 * 60_000L)
        // 暂停 5 分钟
        val resumed = engine.resume(paused, 15 * 60_000L)
        assertEquals(TimerPhase.FOCUSING, resumed.phase)
        assertEquals(1, resumed.pauseCount)
        assertEquals(5 * 60_000L, resumed.pausedMillis)
        // 锚点后移 5 分钟：15 分钟时已用仍是 10 分钟
        assertEquals(10 * 60_000L, engine.elapsed(resumed.anchorRealtime, 15 * 60_000L))
        assertEquals(15 * 60_000L, engine.remaining(resumed.anchorRealtime, resumed.plannedMillis, 15 * 60_000L))
    }

    @Test
    fun `暂停两次各计一次且可观总暂停时长`() {
        var state = engine.advance(start(), 5 * 60_000L)
        state = engine.pause(state, 5 * 60_000L)
        state = engine.resume(state, 8 * 60_000L) // 暂停 3 分钟
        state = engine.advance(state, 10 * 60_000L)
        state = engine.pause(state, 10 * 60_000L)
        state = engine.resume(state, 12 * 60_000L) // 暂停 2 分钟
        assertEquals(2, state.pauseCount)
        assertEquals(5 * 60_000L, state.pausedMillis)
        // 已用时长 = 12 分钟扣掉两次暂停的 5 分钟
        assertEquals(7 * 60_000L, engine.elapsed(state.anchorRealtime, 12 * 60_000L))
    }

    @Test
    fun `非专注状态调暂停或恢复无效`() {
        val idle = TimerState()
        assertEquals(idle, engine.pause(idle, 1_000L))
        assertEquals(idle, engine.resume(idle, 1_000L))
    }

    @Test
    fun `暂停后直接结束也算一次暂停`() {
        // 计数发生在按下暂停那一刻：暂停后不恢复、直接结束，也要能看到暂停次数
        val focusing = engine.advance(start(), 5 * 60_000L)
        val paused = engine.pause(focusing, 5 * 60_000L)
        assertEquals(TimerPhase.PAUSED, paused.phase)
        assertEquals(1, paused.pauseCount)
    }
}
