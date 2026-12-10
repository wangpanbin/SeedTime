package com.binbin.seedtime.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 液态玻璃的合成后护栏（纯 JVM，不碰 Android / Compose）。
 *
 * 这个文件存在的唯一理由：**玻璃是半透明的，所以「token 上的对比度」不一定是「屏幕上的对比度」**。
 *
 * 光场（4 团柔光）+ 卡面（中性卡体 + ≤10% 的柔光）叠出来的真实像素，由 `LiquidPalettes`
 * 在纯 Kotlin 里算好并直接当成不透明色画出来。于是这里断言的每一个值，都是用户真正看到的那个像素。
 * 若有人日后把卡面改成「Compose 里现叠一层半透明」，本文件不会红——但 `GlassTokens` 的
 * 「合成链可复算」用例会红，因为那时画出来的色不再是这里算出的色。
 */
class GlassContrastTest {

    private fun lookTag(look: LiquidLook): String {
        val p = look.palette
        return "${p.themeId.key}/${if (p.dark) "dark" else "light"}"
    }

    @Test
    fun `4 个色组 × 明暗共 8 套，一套都不能少`() {
        val all = LiquidPalettes.all()
        assertTrue("应有 8 套外观，实际 ${all.size}", all.size == 8)
        ThemeId.entries.forEach { id ->
            assertTrue("缺少浅色 ${id.key}", LiquidPalettes.of(id, false).palette.dark.not())
            assertTrue("缺少深色 ${id.key}", LiquidPalettes.of(id, true).palette.dark)
        }
    }

    @Test
    fun `卡面画出来的颜色必须能从合成链复算`() {
        LiquidPalettes.all().forEach { look ->
            val g = look.glass
            val candidates = look.field.backdropCandidates
            val tag = lookTag(look)

            val expected = candidates.map { composite(g.cardBase, withAlpha(it, g.tintAlpha)) }
            assertTrue(
                "$tag body=#${g.body.toString(16)} 不在「卡体 + 柔光 tint」的合成结果里：" +
                    "画出来的色与算出来的色必须是同一个",
                g.body in expected
            )

            val expectedGlow = candidates.map {
                composite(composite(g.cardBase, withAlpha(it, g.tintAlpha)), g.glowTint)
            }
            assertTrue(
                "$tag bodyGlow=#${g.bodyGlow.toString(16)} 不在「卡体 + tint + 彩光」的合成结果里",
                g.bodyGlow in expectedGlow
            )

            // 三个卡面都必须是**不透明**的：半透明卡面会让上面的文本断言再次变成空话
            listOf("body" to g.body, "bodyHigh" to g.bodyHigh, "bodyGlow" to g.bodyGlow)
                .forEach { (name, color) ->
                    assertTrue(
                        "$tag $name 必须不透明（实际 alpha=${alphaOf(color)}）",
                        alphaOf(color) >= 1.0
                    )
                }
        }
    }

    @Test
    fun `正文在每个卡面上都够亮`() {
        LiquidPalettes.all().forEach { look ->
            val p = look.palette
            val g = look.glass
            val tag = lookTag(look)
            listOf("body" to g.body, "bodyHigh" to g.bodyHigh, "bodyGlow" to g.bodyGlow)
                .forEach { (name, color) ->
                    assertContrast("$tag textPrimary/$name", p.textPrimary, color, 7.0)
                    assertContrast("$tag textSecondary/$name", p.textSecondary, color, 4.5)
                    assertContrast("$tag textTertiary/$name", p.textTertiary, color, 3.0)
                    // 强调色作为图形/选中态文字
                    assertContrast("$tag accent/$name", p.accent, color, 3.0)
                    assertContrast("$tag accentBright/$name", p.accentBright, color, 3.0)
                    assertContrast("$tag accentDim/$name", p.accentDim, color, 3.0)
                }
            // 按钮底 + 反色字（accent 不随玻璃变，但这层关系必须一直成立）
            assertContrast("$tag accentInk/accent", p.accentInk, p.accent, 4.5)
        }
    }

    @Test
    fun `直接写在柔光场上的文字也要读得清`() {
        // 玻璃化之后，页面根容器不再填自己的底色：文字（标题、副文本、警告小字）直接坐在柔光场上。
        // 于是必须对光场的**每一个**采样点成立，而不是只看基色——只看基色就等于把小字当成看不见。
        LiquidPalettes.all().forEach { look ->
            val p = look.palette
            val tag = lookTag(look)
            look.field.backdropCandidates.forEachIndexed { index, backdrop ->
                assertContrast("$tag textPrimary/backdrop[$index]", p.textPrimary, backdrop, 7.0)
                assertContrast("$tag textSecondary/backdrop[$index]", p.textSecondary, backdrop, 4.5)
                assertContrast("$tag textTertiary/backdrop[$index]", p.textTertiary, backdrop, 3.0)
                assertContrast("$tag accent/backdrop[$index]", p.accent, backdrop, 3.0)
                // accentBright 不在这一组：它是「更高一档亮度」的选中态文字，
                // 专供不透明底（底栏卡面）用，在带彩相的柔光页底上只有 2.7:1，不可读。
                // 这条边界写在 `Color.kt` 的 AccentBright 注释里；它自己的 3:1 在卡面那组断言里。
                assertContrast("$tag danger/backdrop[$index]", p.danger, backdrop, 4.5)
                assertContrast("$tag warn/backdrop[$index]", p.warn, backdrop, 4.5)
                assertContrast("$tag info/backdrop[$index]", p.info, backdrop, 4.5)
            }
        }
    }

    @Test
    fun `装饰层的三条 alpha 上限真的是上限`() {
        LiquidPalettes.all().forEach { look ->
            val g = look.glass
            val tag = lookTag(look)

            look.field.blobs.forEachIndexed { index, blob ->
                val a = alphaOf(blob.color)
                assertTrue(
                    "$tag blob[$index] alpha=$a 超过上限 ${GlassLimits.BLOB_ALPHA_MAX}",
                    a <= GlassLimits.BLOB_ALPHA_MAX + 1e-6
                )
            }

            assertTrue(
                "$tag tintAlpha=${g.tintAlpha} 超过上限 ${GlassLimits.TINT_ALPHA_MAX}",
                g.tintAlpha <= GlassLimits.TINT_ALPHA_MAX + 1e-6
            )
            assertTrue(
                "$tag glowTint alpha=${alphaOf(g.glowTint)} 超过上限 ${GlassLimits.TINT_ALPHA_MAX}",
                alphaOf(g.glowTint) <= GlassLimits.TINT_ALPHA_MAX + 1e-6
            )
            listOf("rimStrong" to g.rimStrong, "rimWeak" to g.rimWeak).forEach { (name, color) ->
                val a = alphaOf(color)
                assertTrue(
                    "$tag $name alpha=$a 超过上限 ${GlassLimits.RIM_ALPHA_MAX}",
                    a <= GlassLimits.RIM_ALPHA_MAX + 1e-6
                )
            }
        }
    }

    @Test
    fun `装饰色不许是高饱和紫粉`() {
        // 提示词禁的是「#7C3AED / #EC4899 那种高饱和紫粉渐变」。
        // 落成可断言的规则：装饰层（柔光 / 棱 / 焦散影）的 HSL 饱和度一律 ≤ 0.55。
        LiquidPalettes.all().forEach { look ->
            val tag = lookTag(look)
            val g = look.glass
            look.field.blobs.forEachIndexed { index, blob ->
                val s = saturationOf(blob.color)
                assertTrue(
                    "$tag blob[$index] 饱和度 ${"%.2f".format(s)} 超过 ${GlassLimits.DECOR_SATURATION_MAX}",
                    s <= GlassLimits.DECOR_SATURATION_MAX + 1e-6
                )
            }
            listOf("rimWeak" to g.rimWeak, "caustic" to g.caustic).forEach { (name, color) ->
                val s = saturationOf(color)
                assertTrue(
                    "$tag $name 饱和度 ${"%.2f".format(s)} 超过 ${GlassLimits.DECOR_SATURATION_MAX}",
                    s <= GlassLimits.DECOR_SATURATION_MAX + 1e-6
                )
            }
        }
    }

    @Test
    fun `光场不得把玻璃放在纯白或纯黑纸上`() {
        // 提示词的硬要求：底色必须先铺柔光，不能是 #FFFFFF / #000000。
        // 这里顺带钉住「卡片总是抬起来」：卡面亮度必须高于页面底。
        LiquidPalettes.all().forEach { look ->
            val tag = lookTag(look)
            val base = look.field.base
            assertTrue("$tag 光场基色不得是纯白", base != 0xFFFFFFFFL)
            assertTrue("$tag 光场基色不得是纯黑", base != 0xFF000000L)
            assertTrue(
                "$tag 卡面亮度必须高于页面底（${"%.3f".format(luminanceOf(look.glass.body))} " +
                    "vs ${"%.3f".format(luminanceOf(base))}）",
                luminanceOf(look.glass.body) > luminanceOf(base)
            )
            assertTrue(
                "$tag 次级面亮度必须高于页面底",
                luminanceOf(look.glass.bodyHigh) > luminanceOf(base)
            )
        }
    }

    @Test
    fun `四团柔光铺得开，不是一整页单色`() {
        LiquidPalettes.all().forEach { look ->
            val tag = lookTag(look)
            assertTrue("$tag 柔光应有 4 团（含基色）实际 ${look.field.blobs.size}", look.field.blobs.size == 4)
            val hues = look.field.blobs.map { hueOf(it.color) }.sorted()
            val maxGap = (1 until hues.size).maxOf { hues[it] - hues[it - 1] }
            assertTrue(
                "$tag 相邻柔光色相最大间隔 ${"%.1f".format(maxGap)}°，说明四团挤在同一色相上",
                maxGap >= 30.0
            )
            look.field.blobs.forEach { blob ->
                assertTrue("$tag 柔光中心 cx 越界", blob.cx in 0f..1f)
                assertTrue("$tag 柔光中心 cy 越界", blob.cy in 0f..1f)
                assertTrue("$tag 柔光半径必须为正", blob.radius > 0f)
            }
        }
    }

    @Test
    fun `主角卡的彩光真的把两块卡拉开了`() {
        // 80/20 里的那 20%：主角卡必须能和普通卡区分开，否则「只挑 1–2 块」就白挑了。
        //
        // 原先用色相差 > 1° 当断言，在 ocean 上是不成立的：它的强调色相与页面柔光同族，
        // 混完 hue 几乎不动，但**顔色确实变了**（亮度与饱和度都变了）。
        // 所以改成逐通道差值：这才是「两块卡看起来不是同一个色」的最小证据。
        ThemeId.entries.forEach { id ->
            val light = LiquidPalettes.of(id, false)
            val distance = channelDistance(light.glass.bodyGlow, light.glass.body)
            assertTrue(
                "浅色 ${id.key} 主角卡与普通卡只差 $distance 个色阶，用户看不出区别",
                distance >= 3
            )
        }
    }

    private fun channelDistance(a: Long, b: Long): Int =
        Math.abs(channelOf(a, 16) - channelOf(b, 16)) +
            Math.abs(channelOf(a, 8) - channelOf(b, 8)) +
            Math.abs(channelOf(a, 0) - channelOf(b, 0))

    // -----------------------------------------------------------------------
    // 锁屏专注页（ADR-0004）：近黑底上的可读性
    // -----------------------------------------------------------------------

    @Test
    fun `锁屏页的近黑底不是纯黑，且比正常页面底更暗`() {
        assertTrue("锁屏底不得是纯黑（否则玻璃棱与焦散影全消失）", LockScreenField.BASE != 0xFF000000L)
        LockScreenField.all().forEach { field ->
            assertTrue("锁屏光场基色必须是 LockScreenField.BASE", field.base == LockScreenField.BASE)
            field.blobs.forEachIndexed { index, blob ->
                val a = alphaOf(blob.color)
                assertTrue(
                    "锁屏柔光[$index] alpha=$a 超过上限 ${LockScreenField.BLOB_ALPHA}",
                    a <= LockScreenField.BLOB_ALPHA + 1e-6
                )
                assertTrue(
                    "锁屏柔光[$index] 必须是低饱和装饰色",
                    saturationOf(blob.color) <= GlassLimits.DECOR_SATURATION_MAX + 1e-6
                )
            }
            // 「近黑」必须是可量化的：比任何一套正常深色页面底都暗
            ThemeId.entries.forEach { id ->
                val pageBase = LiquidPalettes.of(id, dark = true).field.base
                assertTrue(
                    "锁屏底亮度 ${luminanceOf(field.base)} 应低于 ${id.key} 的深色页面底",
                    luminanceOf(field.base) < luminanceOf(pageBase)
                )
            }
        }
    }

    @Test
    fun `锁屏页上的文本与环色在任何采样点都读得清`() {
        // 锁屏页固定深色（LockActivity 强制 forceDark），所以取深色色表。
        // 与正常页面一样，断言必须覆盖光场的**每一个**采样点，而不只是基色。
        ThemeId.entries.forEach { id ->
            val field = LockScreenField.of(id)
            val raw = RawStops.of(id, dark = true)
            field.backdropCandidates.forEachIndexed { index, backdrop ->
                assertContrast("锁屏 ${id.key}[$index] textPrimary", raw.textPrimary, backdrop, 7.0)
                assertContrast("锁屏 ${id.key}[$index] textSecondary", raw.textSecondary, backdrop, 4.5)
                assertContrast("锁屏 ${id.key}[$index] textTertiary", raw.textTertiary, backdrop, 3.0)
                // 进度环是「非文本图形」，WCAG 门槛 3:1
                assertContrast("锁屏 ${id.key}[$index] accent", raw.accent, backdrop, 3.0)
                assertContrast("锁屏 ${id.key}[$index] warn", raw.warn, backdrop, 4.5)
            }
            // 环的轨道：α 0.18 的 accent 压在同一张底上，不得读成「没有轨道」
            val trackOnBase = composite(field.base, withAlpha(raw.accent, 0.18f))
            assertTrue(
                "锁屏 ${id.key} 的环轨道与底几乎无差，用户看不出轨道存在",
                contrastOf(trackOnBase, field.base) > 1.05
            )
        }
    }
}
