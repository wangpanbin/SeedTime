package com.binbin.seedtime.ui.components.glass

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import com.binbin.seedtime.ui.theme.LightField
import com.binbin.seedtime.ui.theme.LocalLiquid
import com.binbin.seedtime.ui.theme.toColor

/**
 * 全屏柔光场：整个 App 的地基（提示词的第一条硬要求：不许把玻璃放在纯白或纯黑纸上）。
 *
 * 三条硬约束，破一条就不成立：
 *
 * 1. **只有一层，且不随内容滚动**。它挂在导航壳的背景上，页面内容从它上面滚过去。
 *    如果光场跟着内容滚，玻璃与柔光会相对滑动，「透」立刻穿帮——这是正确性问题，不是手感问题。
 * 2. **绝不放纯白或纯黑纸**。底色永远是带一点色相的柔光基色（[LightField.base]）。
 * 3. **四团低饱和柔光**（α ≤ 0.24）。数据在 `ui/theme/Glass.kt` 里是纯 Kotlin 的，
 *    单测拿同一份数据算「最坏合成点」，所以这里只负责画，不负责算。
 *
 * 衰减必须与 `LightField.backdropCandidates` 的采样模型一致（线性衰减到半径外为 0），
 * 两边各写一条曲线的话，单测算出的「最坏点」就不再是屏幕上真实存在的像素。
 */
private fun DrawScope.drawLightField(field: LightField) {
    drawRect(field.base.toColor())

    // 圆心按宽高各自归一化，半径按长边缩放：宽屏上柔光稍微铺开一点，比按短边更自然。
    val unit = maxOf(size.width, size.height)
    field.blobs.forEach { blob ->
        val center = Offset(blob.cx * size.width, blob.cy * size.height)
        val radius = blob.radius * unit
        if (radius > 0f) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(blob.color.toColor(), Color.Transparent),
                    center = center,
                    radius = radius
                ),
                radius = radius,
                center = center
            )
        }
    }
}

/** 把柔光场画在任意容器背后（导航壳、锁机全屏页各用一次，保证两处是同一张底） */
@Composable
fun Modifier.lightBackdrop(): Modifier {
    val field = LocalLiquid.current.field
    return drawBehind { drawLightField(field) }
}

/**
 * 把**任意**一份光场画在容器背后。
 *
 * 锁屏专注页的柔光强度与正常页面差一个数量级（见 `ui/theme/Glass.kt` 的 `LockScreenField`），
 * 所以它传自己那份 field 进来。衰减曲线共用 [drawLightField]，绝不另写一份——
 * 两边曲线不一致时，纯 Kotlin 层算出的「最坏像素」就不再是屏幕上真实的像素。
 */
@Composable
fun Modifier.lightBackdropOf(field: LightField): Modifier = drawBehind { drawLightField(field) }
