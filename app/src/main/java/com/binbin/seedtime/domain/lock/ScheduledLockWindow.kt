package com.binbin.seedtime.domain.lock

/**
 * 定时锁机的窗口判定。
 *
 * 与提醒同一哲学：不申请精确闹钟权限，用周期性后台任务近似到点。
 * 窗口用「一天内的第几分钟」（0..1439）表示，支持跨零点
 * ——23:00 → 次日 07:00 是熬夜用户最常见的配置。
 */
object ScheduledLockWindow {

    /** 检查周期（分钟）。界面必须如实标注这个偏差上限，不能让人以为锁机精确到分。 */
    const val CHECK_PERIOD_MINUTES = 15

    /** 一分钟里的时间表示 */
    data class Window(val startMinute: Int, val endMinute: Int)

    /** 是否跨零点 */
    fun crossesMidnight(startMinute: Int, endMinute: Int): Boolean = startMinute > endMinute

    /**
     * @param minuteOfDay 当前时刻转成的一天内分钟数（0..1439）
     */
    fun isWithin(window: Window, minuteOfDay: Int): Boolean {
        val start = window.startMinute.coerceIn(0, 1439)
        val end = window.endMinute.coerceIn(0, 1439)
        if (start == end) return false // 起止相同视为未配置，避免整天锁死
        return if (start < end) {
            minuteOfDay in start until end
        } else {
            // 跨零点：窗口被午夜切成两段
            minuteOfDay >= start || minuteOfDay < end
        }
    }

    /** 窗口时长（分钟），跨零点时按跨天计算 */
    fun durationMinutes(window: Window): Int {
        val start = window.startMinute.coerceIn(0, 1439)
        val end = window.endMinute.coerceIn(0, 1439)
        return when {
            start == end -> 0
            start < end -> end - start
            else -> 1440 - start + end
        }
    }

    /** 把时刻（epoch millis + 时区偏移分钟）换成一天内分钟数 */
    fun minuteOfDay(hour: Int, minute: Int): Int = hour * 60 + minute

    /** 界面上的误差说明用的上界 */
    fun deviationLabelMinutes(): Int = CHECK_PERIOD_MINUTES
}
