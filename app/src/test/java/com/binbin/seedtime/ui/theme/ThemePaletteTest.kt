package com.binbin.seedtime.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 色表对比度护栏（纯 JVM，不碰 Android / Compose）。
 *
 * 为什么要有：4 个主题 × 明暗 2 = 8 套、每套 16 个色值，光靠肉眼 review
 * 根本看不出 4.5:1 和 4.3:1 的差别。这里按 WCAG 2.1 算相对亮度，
 * 把「文本能读、按钮字能读」变成可执行的断言：以后调色值或新增主题，
 * 只要有一条不达标就红。
 *
 * 阈值取 WCAG AA：
 * - 正文 ≥ 7:1（我们只有三级文本，主文本按 AAA 要求，弱化文本 AA 4.5 / 3.0）
 * - 强调色上的文字（onPrimary）≥ 4.5:1
 * - 强调色/语义色作为图形或大字 ≥ 3:1 可用，这里统一按 4.5:1 要求语义色
 */
class ThemePaletteTest {

    private fun palettes(): List<Palette> = ThemeId.entries.flatMap { id ->
        listOf(SeedPalettes.of(id, dark = true), SeedPalettes.of(id, dark = false))
    }

    /** 相对亮度，WCAG 2.1 定义 */
    private fun luminance(argb: Long): Double {
        fun channel(shift: Int): Double {
            val raw = ((argb shr shift) and 0xFF).toInt() / 255.0
            return if (raw <= 0.03928) raw / 12.92 else Math.pow((raw + 0.055) / 1.055, 2.4)
        }
        return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
    }

    private fun contrast(a: Long, b: Long): Double {
        val la = luminance(a)
        val lb = luminance(b)
        val hi = maxOf(la, lb)
        val lo = minOf(la, lb)
        return (hi + 0.05) / (lo + 0.05)
    }

    private fun assertContrast(name: String, fg: Long, bg: Long, min: Double) {
        val ratio = contrast(fg, bg)
        assertTrue(
            "$name 对比度 ${"%.2f".format(ratio)}:1 低于要求 $min:1" +
                "（fg=#${fg.toString(16)} bg=#${bg.toString(16)}）",
            ratio >= min
        )
    }

    @Test
    fun `每套配色都覆盖 4 个主题 x 明暗 2`() {
        val all = palettes()
        assertTrue("应有 8 套配色，实际 ${all.size}", all.size == 8)
        all.forEach { assertTrue("主题 id 缺失", it.themeId in ThemeId.entries) }
    }

    @Test
    fun `生长绿深色与旧版本逐像素一致`() {
        // 老版本升级后落在「生长绿 + 深色」，画面必须零变化
        val p = SeedPalettes.of(ThemeId.GROWTH, dark = true)
        assertTrue(p.bg == 0xFF0E1210L)
        assertTrue(p.surface == 0xFF161B18L)
        assertTrue(p.surfaceHigh == 0xFF1E2521L)
        assertTrue(p.outline == 0xFF2C3530L)
        assertTrue(p.textPrimary == 0xFFE8EDE9L)
        assertTrue(p.textSecondary == 0xFF9AA79FL)
        assertTrue(p.textTertiary == 0xFF6B7870L)
        assertTrue(p.accent == 0xFF3FBF7FL)
        assertTrue(p.accentDim == 0xFF2E8F5BL)
        assertTrue(p.accentBright == 0xFF5FD69AL)
        assertTrue(p.accentInk == 0xFF07130CL)
    }

    @Test
    fun `正文文本在页面底与卡片上都够亮`() {
        palettes().forEach { p ->
            val tag = "${p.themeId.key}/${if (p.dark) "dark" else "light"}"
            assertContrast("$tag textPrimary/bg", p.textPrimary, p.bg, 7.0)
            assertContrast("$tag textPrimary/surface", p.textPrimary, p.surface, 7.0)
            assertContrast("$tag textSecondary/bg", p.textSecondary, p.bg, 4.5)
            assertContrast("$tag textSecondary/surface", p.textSecondary, p.surface, 4.5)
            assertContrast("$tag textTertiary/bg", p.textTertiary, p.bg, 3.0)
            assertContrast("$tag textTertiary/surface", p.textTertiary, p.surface, 3.0)
        }
    }

    @Test
    fun `强调色可读且能承载反色文字`() {
        palettes().forEach { p ->
            val tag = "${p.themeId.key}/${if (p.dark) "dark" else "light"}"
            // accent 上永远配 accentInk（按钮底 + 反色字、FilterChip 选中态）
            assertContrast("$tag accentInk/accent", p.accentInk, p.accent, 4.5)
            // accentDim 只作容器底色（primaryContainer），不承载正文，3:1 能看出层次即可
            assertContrast("$tag accentDim/surface", p.accentDim, p.surface, 3.0)
            // accent / accentBright 作为图形与选中态文字，在底与卡片上都要看得出
            assertContrast("$tag accent/bg", p.accent, p.bg, 3.0)
            assertContrast("$tag accent/surface", p.accent, p.surface, 3.0)
            assertContrast("$tag accentBright/surface", p.accentBright, p.surface, 3.0)
        }
    }

    @Test
    fun `语义色作为小字也必须读得清`() {
        palettes().forEach { p ->
            val tag = "${p.themeId.key}/${if (p.dark) "dark" else "light"}"
            assertContrast("$tag danger/bg", p.danger, p.bg, 4.5)
            assertContrast("$tag warn/bg", p.warn, p.bg, 4.5)
            assertContrast("$tag info/bg", p.info, p.bg, 4.5)
        }
    }

    @Test
    fun `图表色板两套各八色`() {
        assertTrue("浅色图表色板应有 ${ChartPalettes.SIZE} 色", ChartPalettes.LIGHT.size == ChartPalettes.SIZE)
        assertTrue("深色图表色板应有 ${ChartPalettes.SIZE} 色", ChartPalettes.DARK.size == ChartPalettes.SIZE)
        ChartPalettes.LIGHT.forEach { assertTrue("浅色图表色必须是不透明色", (it ushr 24) == 0xFFL) }
        ChartPalettes.DARK.forEach { assertTrue("深色图表色必须是不透明色", (it ushr 24) == 0xFFL) }
        assertTrue(
            "图表色板内不得有重复色值",
            ChartPalettes.LIGHT.toSet().size == ChartPalettes.SIZE &&
                ChartPalettes.DARK.toSet().size == ChartPalettes.SIZE
        )
    }

    /**
     * 扇区是「非文本图形」，按 WCAG 2.1 的 3:1 门槛断言——不能用正文的 4.5/7:1，
     * 否则为了凑对比度会把色相压成一片灰，反而失去区分度。
     */
    @Test
    fun `图表色在卡片底上都看得见`() {
        // 浅色：四套主题共用同一张白卡，只需盯 #FFFFFF
        val lightSurface = SeedPalettes.of(ThemeId.GROWTH, dark = false).surface
        ChartPalettes.LIGHT.forEachIndexed { index, color ->
            assertContrast("chartLight[$index]/surface", color, lightSurface, 3.0)
        }

        // 深色：四套主题的卡片底不相等，最暗与最亮两个都要过
        val darkSurfaces = ThemeId.entries.map { SeedPalettes.of(it, dark = true).surface }
        ChartPalettes.DARK.forEachIndexed { index, color ->
            darkSurfaces.forEach { surface ->
                assertContrast("chartDark[$index]/surface", color, surface, 3.0)
            }
        }
    }

    /**
     * 两个相邻扇区的色相不能太近，否则「不同科目不同色」就名不副实。
     * 按色环算最近的两个相邻色相差，要求 ≥ 30°。
     */
    @Test
    fun `图表色在色环上均匀铺开`() {
        listOf("light" to ChartPalettes.LIGHT, "dark" to ChartPalettes.DARK).forEach { (tag, colors) ->
            val hues = colors.map { hueOf(it) }.sorted()
            val gaps = (1 until hues.size).map { hues[it] - hues[it - 1] } +
                (360.0 - hues.last() + hues.first())
            val minGap = gaps.min()
            assertTrue(
                "$tag 图表色相邻色相差 ${"%.1f".format(minGap)}° 小于 30°（gaps=${gaps.map { "%.1f".format(it) }}）",
                minGap >= 30.0
            )
        }
    }

    /** RGB → HSL 的色相角（0~360），只用来算色环间距 */
    private fun hueOf(argb: Long): Double {
        val r = ((argb shr 16) and 0xFF).toDouble() / 255.0
        val g = ((argb shr 8) and 0xFF).toDouble() / 255.0
        val b = (argb and 0xFF).toDouble() / 255.0
        val max = maxOf(r, g, b)
        val min = minOf(r, g, b)
        val delta = max - min
        if (delta == 0.0) return 0.0
        val hue = when (max) {
            r -> 60.0 * (((g - b) / delta) % 6.0)
            g -> 60.0 * (((b - r) / delta) + 2.0)
            else -> 60.0 * (((r - g) / delta) + 4.0)
        }
        return (hue + 360.0) % 360.0
    }

    @Test
    fun `明暗两套的底色确实方向相反`() {
        ThemeId.entries.forEach { id ->
            val dark = SeedPalettes.of(id, dark = true)
            val light = SeedPalettes.of(id, dark = false)
            assertTrue("${id.key} 深色底应比浅色底暗", luminance(dark.bg) < luminance(light.bg))
            assertTrue("${id.key} 深色 surface 应比 bg 亮", luminance(dark.surface) > luminance(dark.bg))
            assertTrue("${id.key} 浅色 surface 应比 bg 亮", luminance(light.surface) > luminance(light.bg))
        }
    }

    @Test
    fun `未知的持久化 key 回落到默认值`() {
        assertTrue(ThemeId.from(null) == ThemeId.DEFAULT)
        assertTrue(ThemeId.from("nope") == ThemeId.DEFAULT)
        assertTrue(ThemeMode.from(null) == ThemeMode.DEFAULT)
        assertTrue(ThemeMode.from("nope") == ThemeMode.DEFAULT)
        ThemeId.entries.forEach { assertTrue(ThemeId.from(it.key) == it) }
        ThemeMode.entries.forEach { assertTrue(ThemeMode.from(it.key) == it) }
    }
}
