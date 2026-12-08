package com.binbin.seedtime.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

/**
 * 深色主题为唯一形态（Plan 决策 6：深色为主 + 单一主色）。
 * 不提供动态取色——那会让主色在不同机型上偏离 #3FBF7F，破坏「一个强调色」的一致性。
 */
private val SeedTimeColorScheme = darkColorScheme(
    primary = GrowthGreen,
    onPrimary = GrowthGreenInk,
    primaryContainer = GrowthGreenDim,
    onPrimaryContainer = TextPrimary,
    secondary = TextSecondary,
    onSecondary = NightBg,
    tertiary = InfoBlue,
    onTertiary = NightBg,
    background = NightBg,
    onBackground = TextPrimary,
    surface = NightSurface,
    onSurface = TextPrimary,
    surfaceVariant = NightSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    outline = NightOutline,
    outlineVariant = NightSurfaceHigh,
    error = DangerRed,
    onError = TextPrimary,
    scrim = NightBg
)

@Composable
fun SeedTimeTheme(
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = SeedTimeColorScheme,
        typography = Typography,
        content = content
    )
}
