package com.binbin.seedtime.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

/**
 * 语义色入口。全部是 `@Composable` 只读属性：值由当前主题与明暗决定，
 * 真正的色值表在 [Palette.kt]（纯 Kotlin，不依赖 Compose）。
 *
 * 这样写的好处是调用点保持「`color = TextPrimary`」这种直白形态（历史上有 280+ 处），
 * 而颜色会随主题切换自动重组；代价是非组合期（普通函数、`remember{}` 里）引用会编译报错——
 * 这正是我们要的护栏，把颜色往正确的时机推。
 *
 * 命名保持明暗中立：不要 reintroduce `NightXxx` 这类只在深色下成立的名字。
 */

/** 强调色：按钮底、进度环、选中态、关键数字 */
val Accent: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accent.toColor()

/** 强调色的深一档：只作容器底色（primaryContainer），不承载正文 */
val AccentDim: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accentDim.toColor()

/**
 * 强调色的亮一档：底部导航选中文字等需要更高亮度的场合。
 *
 * **使用边界**：只能压在不透明的卡面 / 底栏上（对比度 ≥ 3:1）。
 * 玻璃化之后页面底是带彩相的柔光（如 #DCEAE4），这档亮色在上面只有 2.7:1，
 * 直接写在页面上属于不可读——`GlassContrastTest` 因此**不**把它纳入「柔光场上可读」那组。
 */
val AccentBright: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accentBright.toColor()

/** 强调色/语义色底上的前景色（反色文字） */
val AccentInk: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.accentInk.toColor()

// 背景层：页面底 → 卡片 → 卡片内的次级面
val Bg: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.bg.toColor()
val Surface: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.surface.toColor()
val SurfaceHigh: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.surfaceHigh.toColor()

/** 分割线 / 输入框描边 */
val Outline: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.outline.toColor()

// 文本层：三级递弱
val TextPrimary: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.textPrimary.toColor()
val TextSecondary: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.textSecondary.toColor()
val TextTertiary: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.textTertiary.toColor()

// 语义色：只表达状态，不作装饰；不随主题色相变（红永远是红）
val DangerRed: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.danger.toColor()
val WarnAmber: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.warn.toColor()
val InfoBlue: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.info.toColor()

/** 色表用 Long 存 0xAARRGGBB，这里统一转 Compose Color */
internal fun Long.toColor(): Color = Color(this)

// ---------------------------------------------------------------------------
// 液态玻璃：卡面 / 棱 / 焦散影
// ---------------------------------------------------------------------------
// 这三组值全部来自 `LocalLiquid`，与 `LocalPalette` 同源；单独暴露是让调用点
// 写 `border(1.4.dp, Brush.linearGradient(listOf(GlassRimStrong, ...)))` 这种直白形态。

/** 玻璃卡面（不透明，已含柔光合成结果） */
val GlassBody: Color @Composable @ReadOnlyComposable get() = LocalLiquid.current.glass.body.toColor()

/** 玻璃卡内的次级面（嵌块、条目底） */
val GlassBodyHigh: Color @Composable @ReadOnlyComposable get() = LocalLiquid.current.glass.bodyHigh.toColor()

/** 主角卡：多一层该色组的彩光（全站只给 1~2 块） */
val GlassBodyGlow: Color @Composable @ReadOnlyComposable get() = LocalLiquid.current.glass.bodyGlow.toColor()

/** 顶左镜面棱的强段 */
val GlassRimStrong: Color @Composable @ReadOnlyComposable get() = LocalLiquid.current.glass.rimStrong.toColor()

/** 棱远离光源那一侧的衰减段 */
val GlassRimWeak: Color @Composable @ReadOnlyComposable get() = LocalLiquid.current.glass.rimWeak.toColor()

/** 同色系焦散底影 */
val GlassCaustic: Color @Composable @ReadOnlyComposable get() = LocalLiquid.current.glass.caustic.toColor()

// 图表色板预转一次，避免每次重组都 map 一份新列表。
// 仍然只在组合期経由 [ChartColors] 暴露，保持「非组合期取不到色」的护栏。
private val LightChartColors: List<Color> = ChartPalettes.LIGHT.map { it.toColor() }
private val DarkChartColors: List<Color> = ChartPalettes.DARK.map { it.toColor() }

/**
 * 图表扇区色板（科目占比环用）。明暗各一套、与主题色相无关：
 * 同一科目在 4 个主题下都是同一色，「颜色 → 科目」的记忆不会因为换主题而作废。
 *
 * 下标由 `domain/stats/SliceColors.kt` 算好；「未分类」不占色板，由调用方用中性灰。
 */
val ChartColors: List<Color> @Composable @ReadOnlyComposable
    get() = if (LocalPalette.current.dark) DarkChartColors else LightChartColors
