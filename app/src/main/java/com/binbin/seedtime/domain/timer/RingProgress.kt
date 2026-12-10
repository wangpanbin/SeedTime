package com.binbin.seedtime.domain.timer

/**
 * 锁屏专注页进度环的几何计算。
 *
 * 环是**满环递减**的（决策：环长 = 还剩多少），所以这里算的是「剩余比例」而不是
 * [TimerState.progress]（那个是已完成比例，给别处用）。
 *
 * 纯 Kotlin、无 Compose 依赖，边界（除零、越界、负值）都由单测盯住——
 * 环是整页最大的视觉元素，分母为 0 时画出一条 NaN 弧会让整屏消失，
 * 这种症状在真机上很难定位，必须在 JVM 层就钉死。
 */
object RingProgress {

    /** 整圈扫过的角度（度）。从 12 点方向顺时针。 */
    const val FULL_SWEEP_DEGREES = 360f

    /** 12 点方向：Compose `drawArc` 的 0° 在 3 点方向，所以起点是 -90°。 */
    const val START_ANGLE_DEGREES = -90f

    /**
     * 剩余比例，0f..1f。
     *
     * @param remaining 剩余毫秒（时钟回拨等异常可能给负值，一律夹到 0）
     * @param planned 本段计划毫秒；<= 0 时返回 0f（画不出环，但也不能画出 NaN）
     */
    fun remainingFraction(remaining: Long, planned: Long): Float {
        if (planned <= 0L) return 0f
        val raw = remaining.toDouble() / planned.toDouble()
        // NaN 走 coerceIn 会原样返回 NaN，所以先挡掉非有限值
        if (!raw.isFinite()) return 0f
        return raw.coerceIn(0.0, 1.0).toFloat()
    }

    /** 进度弧的扫过角度（度），直接喂给 `drawArc(sweepAngle = …)`。 */
    fun sweepDegrees(remaining: Long, planned: Long): Float =
        FULL_SWEEP_DEGREES * remainingFraction(remaining, planned)
}
