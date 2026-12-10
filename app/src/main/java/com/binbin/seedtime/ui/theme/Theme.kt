package com.binbin.seedtime.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import androidx.core.graphics.drawable.toDrawable

/**
 * 当前生效的配色。默认给深色生长绿，保证任何「忘了包主题」的组合也不会崩。
 * 用 static 版本：主题切换整棵树一起重组，不需要细粒度追踪。
 */
val LocalPalette = staticCompositionLocalOf { SeedPalettes.darkOf(ThemeId.DEFAULT) }

/**
 * 当前生效的完整外观（色表 + 光场 + 玻璃参数）。
 *
 * 三者必须一起切换：玻璃卡面是按光场算出来的，只换色表不换光场，卡面就会「透」错颜色。
 */
val LocalLiquid = staticCompositionLocalOf { SeedPalettes.look(ThemeId.DEFAULT, dark = true) }

/**
 * 外观入口。
 *
 * 参数名里的 `themeId` 是历史命名（落库 key 不能改，见 ADR-0003 决策 1），语义已是**柔光色组**。
 *
 * 不做动态取色（Android 12+ wallpaper 取色）——色相由用户显式选择，
 * 保证「4 个柔光色组 × 明暗 2 种」这个矩阵是唯一事实源，机型之间观感一致。
 *
 * @param themeId 4 个柔光色组之一（`ThemeId` 是旧名，不重命名以免动到持久化 key）
 * @param mode 跟随系统 / 浅色 / 深色
 * @param forceDark 非空时忽略 [mode]：锁机全屏页固定深色（浅色锁机会失去阻断感）
 */
@Composable
fun SeedTimeTheme(
    themeId: ThemeId = ThemeId.DEFAULT,
    mode: ThemeMode = ThemeMode.DEFAULT,
    forceDark: Boolean? = null,
    content: @Composable () -> Unit
) {
    val dark = forceDark ?: when (mode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }
    val palette = SeedPalettes.of(themeId, dark)
    val look = SeedPalettes.look(themeId, dark)

    // 状态栏/导航栏图标明暗必须跟着走：enableEdgeToEdge 之后是透明栏，
    // 浅色底上若还是白色图标就等于没有图标。
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !dark
            controller.isAppearanceLightNavigationBars = !dark
            // 窗口底色也跟着换：Activity.onCreate 里已按启动缓存设过一次，
            // 这里保证运行中改主题后背景不再漏出旧色（例如系统栏那一圈）。
            window.setBackgroundDrawable(palette.bg.toInt().toDrawable())
        }
    }

    CompositionLocalProvider(LocalPalette provides palette, LocalLiquid provides look) {
        MaterialTheme(
            colorScheme = palette.toColorScheme(),
            typography = Typography,
            content = content
        )
    }
}

/**
 * 色表 → Material3 角色映射。
 * 只映射本项目真正用到的角色；其余交给各组件默认值，
 * 免得出现「映射了但没人用」的影子配置。
 */
private fun Palette.toColorScheme() = when (dark) {
    true -> darkColorScheme(
        primary = accent.toColor(),
        onPrimary = accentInk.toColor(),
        primaryContainer = accentDim.toColor(),
        onPrimaryContainer = accentInk.toColor(),
        secondary = textSecondary.toColor(),
        onSecondary = accentInk.toColor(),
        tertiary = info.toColor(),
        onTertiary = accentInk.toColor(),
        background = bg.toColor(),
        onBackground = textPrimary.toColor(),
        surface = surface.toColor(),
        onSurface = textPrimary.toColor(),
        surfaceVariant = surfaceHigh.toColor(),
        onSurfaceVariant = textSecondary.toColor(),
        outline = outline.toColor(),
        outlineVariant = surfaceHigh.toColor(),
        error = danger.toColor(),
        onError = accentInk.toColor(),
        scrim = bg.toColor()
    )

    false -> lightColorScheme(
        primary = accent.toColor(),
        onPrimary = accentInk.toColor(),
        primaryContainer = accentDim.toColor(),
        onPrimaryContainer = accentInk.toColor(),
        secondary = textSecondary.toColor(),
        onSecondary = accentInk.toColor(),
        tertiary = info.toColor(),
        onTertiary = accentInk.toColor(),
        background = bg.toColor(),
        onBackground = textPrimary.toColor(),
        surface = surface.toColor(),
        onSurface = textPrimary.toColor(),
        surfaceVariant = surfaceHigh.toColor(),
        onSurfaceVariant = textSecondary.toColor(),
        outline = outline.toColor(),
        outlineVariant = surfaceHigh.toColor(),
        error = danger.toColor(),
        onError = Color.White,
        scrim = bg.toColor()
    )
}

/** 从任意 Context 往上找 Activity（Compose 的 LocalView.context 可能是 ContextWrapper） */
internal fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

/**
 * 非组合期的明暗判定：Activity 要在 `setContent` 之前给窗口设底色，那时还没有 Composition。
 * 「跟随系统」直接读 uiMode 配置，与 [isSystemInDarkTheme] 等价。
 */
fun ThemeMode.isDark(context: Context): Boolean = when (this) {
    ThemeMode.SYSTEM -> (context.resources.configuration.uiMode and
        android.content.res.Configuration.UI_MODE_NIGHT_MASK) ==
        android.content.res.Configuration.UI_MODE_NIGHT_YES

    ThemeMode.LIGHT -> false
    ThemeMode.DARK -> true
}
