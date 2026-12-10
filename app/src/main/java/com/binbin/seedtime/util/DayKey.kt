package com.binbin.seedtime.util

import java.util.Calendar
import java.util.Locale

/**
 * 民用日期键 `yyyy-MM-dd`。
 *
 * 紧急退出配额（`SettingsRepository.readEscapeUsage`）与锁屏页的配额显示都按它比对，
 * 两处必须给出**逐字相同**的字符串，否则会出现「界面说还能退 3 次、实际一次就拒」。
 * 所以放在一处，而不是各留一个私有副本。
 */
fun todayKey(): String {
    val cal = Calendar.getInstance()
    return String.format(
        Locale.CHINA,
        "%04d-%02d-%02d",
        cal.get(Calendar.YEAR),
        cal.get(Calendar.MONTH) + 1,
        cal.get(Calendar.DAY_OF_MONTH)
    )
}
