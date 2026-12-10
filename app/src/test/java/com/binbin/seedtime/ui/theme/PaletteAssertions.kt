package com.binbin.seedtime.ui.theme

import org.junit.Assert.assertTrue

/**
 * 两套配色护栏共用的对比度断言。
 *
 * 抽出来的理由很实际：`ThemePaletteTest` 与 `GlassContrastTest` 各自抄一份时，
 * 「4.5:1 到底是怎么算的」就有了两个可能漂移的版本，而这两个文件的结论互相引用。
 * 对比度算法本身在 `Glass.kt`（prod 代码，纯 Kotlin），这里只做断言拼装。
 */
internal fun assertContrast(name: String, fg: Long, bg: Long, min: Double) {
    val ratio = contrastOf(fg, bg)
    assertTrue(
        "$name 对比度 ${"%.2f".format(ratio)}:1 低于要求 $min:1" +
            "（fg=#${fg.toString(16)} bg=#${bg.toString(16)}）",
        ratio >= min
    )
}
