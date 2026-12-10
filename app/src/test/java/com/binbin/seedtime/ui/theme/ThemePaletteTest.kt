package com.binbin.seedtime.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 色表对比度护栏（纯 JVM，不碰 Android / Compose）。
 *
 * 为什么要有：4 个柔光色组 × 明暗 2 = 8 套、每套 16 个色值，光靠肉眼 review
 * 根本看不出 4.5:1 和 4.3:1 的差别。这里按 WCAG 2.1 算相对亮度，
 * 把「文本能读、按钮字能读」变成可执行的断言：以后调色值或新增色组，
 * 只要有一条不达标就红。
 *
 * 亮度与对比度算法直接用 `Glass.kt` 里那份：玻璃卡面的「合成后对比度」断言（`GlassContrastTest`）
 * 用的是同一个函数，两套护栏才不会一套说能读、另一套说不能读。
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

    private fun assertContrast(name: String, fg: Long, bg: Long, min: Double) {
        val ratio = contrastOf(fg, bg)
        assertTrue(
            "$name 对比度 ${"%.2f".format(ratio)}:1 低于要求 $min:1" +
                "（fg=#${fg.toString(16)} bg=#${bg.toString(16)}）",
            ratio >= min
        )
    }

    @Test
    fun `每套配色都覆盖 4 个色组 x 明暗 2`() {
        val all = palettes()
        assertTrue("应有 8 套配色，实际 ${all.size}", all.size == 8)
        all.forEach { assertTrue("色组 id 缺失", it.themeId in ThemeId.entries) }
    }

    /**
     * 反向护栏：卡面必须是真的合成出来的,不能是手写的近似值。
     *
     * 旧版这里有一条「生长绿深色与旧版本逐像素一致」，那是 ADR-0001 时代「老用户升级画面零变化」
     * 的承诺。玻璃体系里那个承诺已经作废（新的卡面是「柔光 + 玻璃」的合成结果，
     * 不可能是旧像素），所以删掉它、换成这条——合成链一旦断开，下面的 7:1 就是空话。
     */
    @Test
    fun `卡面与页面底都来自同一份光场`() {
        ThemeId.entries.forEach { id ->
            listOf(false, true).forEach { dark ->
                val look = SeedPalettes.look(id, dark)
                val p = look.palette
                assertTrue(
                    "${id.key}/${if (dark) "dark" else "light"} bg 必须等于光场基色",
                    p.bg == look.field.base
                )
                assertTrue(
                    "${id.key}/${if (dark) "dark" else "light"} surface 必须等于玻璃卡面",
                    p.surface == look.glass.body
                )
            }
        }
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
        // 浅色：四套色组的页面底不同，卡面的合成结果也不同，四张都要盯
        ThemeId.entries.forEach { id ->
            val lightSurface = SeedPalettes.of(id, dark = false).surface
            ChartPalettes.LIGHT.forEachIndexed { index, color ->
                assertContrast("${id.key} chartLight[$index]/surface", color, lightSurface, 3.0)
            }
        }

        // 深色：四套色组的卡面不相等，逐套都要过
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

    /** RGB → HSL 的色相角（0~360），只用来算色环间距。用 `Glass.kt` 里那份实现。 */
    private fun hueOf(argb: Long): Double = com.binbin.seedtime.ui.theme.hueOf(argb)

    @Test
    fun `明暗两套的底色确实方向相反`() {
        ThemeId.entries.forEach { id ->
            val dark = SeedPalettes.of(id, dark = true)
            val light = SeedPalettes.of(id, dark = false)
            assertTrue("${id.key} 深色底应比浅色底暗", luminanceOf(dark.bg) < luminanceOf(light.bg))
            assertTrue("${id.key} 深色 surface 应比 bg 亮", luminanceOf(dark.surface) > luminanceOf(dark.bg))
            assertTrue("${id.key} 浅色 surface 应比 bg 亮", luminanceOf(light.surface) > luminanceOf(light.bg))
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
