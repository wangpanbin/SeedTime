package com.binbin.seedtime.ui.theme

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 玻璃数学的几何/函数护栏（纯 JVM）。
 *
 * 为什么单独一个文件：`GlassContrastTest` 盯的是**读得清读不清**，
 * 这里盯的是**算式对不对**。放在一起时，一条失败的断言会让人分不清
 * 「颜色选得不好」还是「代码写错了」。
 *
 * 这里的对象都是实现过程中改过两次的地方（最坏点采样、同心圆角），
 * 单测的价值在于：下次再有人改它们，能立刻知道改坏的是哪一条性质。
 */
class GlassGeometryTest {

    @Test
    fun `内外圆角同心：内 = 外 - 内边距`() {
        // 这是 GlassDefaults 的算式：26 - 10 = 16
        assertTrue("26 - 10 应为 16", concentricInnerRadius(26f, 10f) == 16f)
        // 内边距吃了整个圆角时退化成直角，而不是负数
        assertTrue("padding == outer 时应为 0", concentricInnerRadius(12f, 12f) == 0f)
        assertTrue("padding > outer 时也应为 0（不能出现负半径）", concentricInnerRadius(8f, 20f) == 0f)
        // 单调：padding 越大，内圆角越小
        var previous = Float.MAX_VALUE
        listOf(0f, 2f, 6f, 10f, 14f).forEach { padding ->
            val inner = concentricInnerRadius(26f, padding)
            assertTrue("内圆角必须随内边距单调不增", inner <= previous)
            previous = inner
        }
    }

    @Test
    fun `合成函数的基本性质`() {
        // 不透明盖上去 = 直接取 overlay
        assertTrue("alpha=1 时应完全覆盖", composite(0xFF000000L, 0xFFFFFFFFL) == 0xFFFFFFFFL)
        // 全透明盖上去 = 底不变
        assertTrue("alpha=0 时应保留底色", composite(0xFF123456L, 0x00FFFFFFL) == 0xFF123456L)
        // 结果永远不透明：这是「断言指向真实像素」的前提
        assertTrue("合成结果必须不透明", alphaOf(composite(0xFF102030L, 0x80FFFFFFL)) >= 1.0)
        // 居中值：50% 白压在中灰上，必须比灰亮、比白暗
        val mid = composite(0xFF808080L, 0x80FFFFFFL)
        assertTrue("50% 白压中灰应更亮", luminanceOf(mid) > luminanceOf(0xFF808080L))
        assertTrue("50% 白压中灰不应超过白", luminanceOf(mid) < luminanceOf(0xFFFFFFFFL))
    }

    @Test
    fun `HSL 往返：饱和度与色相都不漂移`() {
        listOf(0f, 32f, 158f, 205f, 268f, 340f).forEach { hue ->
            val color = hslOf(hue, 0.44f, 0.6f)
            val backHue = hueOf(color)
            val gap = minOf(
                Math.abs(backHue - hue) % 360.0,
                360.0 - Math.abs(backHue - hue) % 360.0
            )
            assertTrue("色相 $hue 往返后在 $backHue，偏差 ${"%.2f".format(gap)}° 过大", gap <= 1.5)
            assertTrue(
                "饱和度往返后为 ${"%.3f".format(saturationOf(color))}，与构造值 0.44 不符",
                Math.abs(saturationOf(color) - 0.44) <= 0.02
            )
        }
    }

    @Test
    fun `光场采样必须覆盖真实像素，而不是只取样几个点`() {
        LiquidPalettes.all().forEach { look ->
            val field = look.field
            val tag = "${look.palette.themeId.key}/${if (look.palette.dark) "dark" else "light"}"
            val candidates = field.backdropCandidates

            // 1 + 4 团柔光的圆心 + 16x16 网格
            assertTrue(
                "$tag 采样点应为 261 个（基色 + 4 个圆心 + 16×16），实际 ${candidates.size}",
                candidates.size == 1 + field.blobs.size + 16 * 16
            )
            // 基色必在其中，否则「页面底」这个最基本的像素都没被检查过
            assertTrue("$tag 采样必须包含光场基色", field.base in candidates)

            // 每团柔光中心处的真实像素也必须在采样集合里/或落在采样亮度区间内。
            // 这一条是「采样是真实像素的保守估计」的最小证据：
            // 如果采样漏掉了某团柔光的中心，区间就会收窄，断言就变成了自欺。
            val sampledLum = candidates.map { luminanceOf(it) }
            field.blobs.forEachIndexed { index, blob ->
                val atCenter = composite(field.base, blob.color)
                val lum = luminanceOf(atCenter)
                assertTrue(
                    "$tag blob[$index] 中心亮度 ${"%.4f".format(lum)} 落在采样区间 " +
                        "[${"%.4f".format(sampledLum.min())}, ${"%.4f".format(sampledLum.max())}] 之外：采样漏掉了真实像素",
                    lum >= sampledLum.min() - 1e-9 && lum <= sampledLum.max() + 1e-9
                )
            }
        }
    }

    @Test
    fun `采样点不得全部相等，否则最坏点判断退化成看基色`() {
        LiquidPalettes.all().forEach { look ->
            val tag = "${look.palette.themeId.key}/${if (look.palette.dark) "dark" else "light"}"
            val distinct = look.field.backdropCandidates.toSet().size
            assertTrue(
                "$tag 采样出的颜色只有 $distinct 种：柔光没有起作用（或半径太小什么都没盖到）",
                distinct >= 4
            )
        }
    }
}
