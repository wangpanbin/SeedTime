package com.binbin.seedtime.util

import java.util.Locale

/**
 * 倒计时文本（`mm:ss`，超过 99 分钟自然变成 `100:00`）。
 *
 * 抽出来的理由很具体：首页计时卡、锁屏专注页、常驻通知三处都要显示同一个倒计时，
 * 各写一份 `%02d:%02d` 时，只要有一处忘了 `coerceAtLeast(0)`，时钟抖动导致的 -1ms 就会
 * 显示成 `00:-1` 这样的鬼东西。
 *
 * 放 `util/` 而不是 `ui/`：`service/` 也要用（通知文案），而 `service` 不该反向依赖 `ui`。
 * 注意它只是**数字**排版，不是界面文案，所以不违反「文案一律进 strings.xml」。
 */
fun formatCountdown(millis: Long): String {
    val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
    return String.format(Locale.CHINA, "%02d:%02d", totalSeconds / 60, totalSeconds % 60)
}

/** 分钟数 → `HH:mm`（定时锁机窗口这类「一天中的某个时刻」用） */
fun formatMinuteOfDay(minute: Int): String =
    String.format(Locale.CHINA, "%02d:%02d", minute / 60, minute % 60)
