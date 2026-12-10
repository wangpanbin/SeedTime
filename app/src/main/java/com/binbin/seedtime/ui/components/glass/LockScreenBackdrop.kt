package com.binbin.seedtime.ui.components.glass

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.binbin.seedtime.ui.theme.LocalLiquid
import com.binbin.seedtime.ui.theme.LockScreenField

/**
 * 锁屏专注页的底色。
 *
 * 与全站其它页面共用同一套「柔光场 + 玻璃」的机制，只换了一组数据：
 * 基色压到近黑、四团柔光的 alpha 降到 0.06（见 [LockScreenField]）。
 *
 * 为什么换掉而不用默认柔光场：这个页面会长时间常亮（「专注时保持屏幕常亮」默认开），
 * 页面底越亮，耗电与 OLED 烧屏越狠；而深夜里一块发光的浅色底本身就是反效果的。
 *
 * 这里只负责「取数据 + 调用共用绘制」，不自己写衰减曲线——
 * 曲线必须与 `LightBackdrop` 完全同源，否则纯 Kotlin 层算出的最坏像素会对不上屏幕上的真实像素。
 */
@Composable
fun Modifier.lockScreenBackdrop(): Modifier {
    val themeId = LocalLiquid.current.palette.themeId
    return lightBackdropOf(LockScreenField.of(themeId))
}
