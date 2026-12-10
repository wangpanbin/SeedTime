package com.binbin.seedtime.domain.quote

import com.binbin.seedtime.domain.timer.TimerPhase

/**
 * 鼓励语阶段。锁屏专注页的文案气泡按它取语料。
 *
 * 为什么是「阶段」而不是「第几条」：
 * 文案要跟着专注走到哪一步变，而不是按定时器每 5 分钟抖一下——
 * 常亮屏幕上频繁换字既闪眼，也让「最后一分钟」这种与时间强相关的句子失去意义。
 */
enum class EncourageStage {
    /** 暂停中：不催，只等 */
    PAUSED,

    /** 休息段：语气要松下来 */
    REST,

    /** 刚开局：给推力 */
    OPENING,

    /** 稳步段：给稳定感 */
    STEADY,

    /** 冲刺段：给压强 */
    PUSH,

    /** 最后一分钟：给收束感。优先级高于三分段 */
    FINAL_MINUTE
}

/**
 * 阶段判定（纯逻辑，JVM 可测）。
 *
 * 优先级（高 → 低）：暂停 > 休息 > 最后一分钟 > 按已完成比例三分段。
 * 「最后一分钟」压在三分段之上，否则 240 分钟的长专注在 61 秒时还停留在「冲刺」，
 * 而这恰恰是最需要收束语气的一刻。
 */
object EncouragementRules {

    /** 开局段的上界（已完成比例） */
    const val OPENING_UNTIL = 0.15f

    /** 冲刺段的起点（已完成比例） */
    const val PUSH_FROM = 0.6f

    /** 进入「最后一分钟」的剩余毫秒阈值 */
    const val FINAL_MINUTE_MILLIS = 60_000L

    /**
     * @param phase 当前阶段（暂停由它自己表达，不再另收一个布尔参数——
     *              两个入参可以不一致，而“不一致时该信谁”没有正确答案）
     * @param elapsedFraction 已完成比例 0f..1f（来自 [com.binbin.seedtime.domain.timer.TimerState.progress]）
     * @param remainingMillis 剩余毫秒
     */
    fun stageOf(
        phase: TimerPhase,
        elapsedFraction: Float,
        remainingMillis: Long
    ): EncourageStage {
        if (phase == TimerPhase.PAUSED) return EncourageStage.PAUSED
        if (phase == TimerPhase.BREAKING) return EncourageStage.REST
        if (remainingMillis in 0..FINAL_MINUTE_MILLIS) return EncourageStage.FINAL_MINUTE

        // NaN / 越界都不该让文案凭空消失，按「刚开局」处理
        val fraction = if (elapsedFraction.isFinite()) elapsedFraction.coerceIn(0f, 1f) else 0f
        return when {
            fraction < OPENING_UNTIL -> EncourageStage.OPENING
            fraction < PUSH_FROM -> EncourageStage.STEADY
            else -> EncourageStage.PUSH
        }
    }
}
