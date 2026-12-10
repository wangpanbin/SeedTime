package com.binbin.seedtime.ui.components.glass

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.AccentDim
import com.binbin.seedtime.ui.theme.GlassRimStrong
import com.binbin.seedtime.ui.theme.TextTertiary
import kotlin.math.sin

/**
 * 双波弯月水杯：时长目标的进度视觉。
 *
 * 为什么不用进度条：提示词要求「进度展示优先用会轻轻晃动的玻璃液面弯月水杯取代呆板直线进度条」，
 * 而且本仓**原本一条进度条都没有**（`GoalRow` 只有文字），所以这是一个净新增的可视化，
 * 不是把某个已有组件换皮。它只用在账本页的**日**目标上：周/月两行继续用文字，
 * 免得账本页同时出现三张图表（占比环 + 24 小时柱状 + 水杯）视觉过载。
 *
 * 两条波浪用不同相位与明暗：一条是液面（亮），一条是次级反光（暗）。
 * 晃动周期 6.4s、幅度极小——「会呼吸」而不是「在震动」。
 *
 * @param progress 0..1，调用方负责裁剪（目标未设置时传 0）
 */
@Composable
fun CrescentCup(
    progress: Float,
    modifier: Modifier = Modifier,
    fillColor: Color = Accent,
    waveColor: Color = AccentDim
) {
    val clamped = progress.coerceIn(0f, 1f)
    // 颜色必须在进 DrawScope 前读好：`@Composable` 只读属性不能在绘制作用域里取
    val rimColor = GlassRimStrong
    val tickColor = TextTertiary
    val transition = rememberInfiniteTransition(label = "cup")

    // 两条波错开相位：同相位会看起来像一根线在整体上下平移，立刻失去「液体」的感觉
    val phaseA by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * Math.PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 6400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phaseA"
    )
    val phaseB by transition.animateFloat(
        initialValue = (Math.PI / 2).toFloat(),
        targetValue = (2 * Math.PI + Math.PI / 2).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phaseB"
    )

    Canvas(modifier = modifier.fillMaxSize()) {
        val radius = size.minDimension / 2f
        val center = Offset(size.width / 2f, size.height / 2f)
        val surfaceY = center.y + radius - 2f * radius * clamped

        // 杯身裁剪：液体只画在圆内，于是液面自然形成一弯月牙
        val cup = Path().apply { addOval(Rect(center, radius)) }

        clipPath(cup) {
            // 主液面
            drawPath(
                path = wavePath(
                    width = size.width,
                    surfaceY = surfaceY,
                    amplitude = 2.6.dp.toPx(),
                    wavelength = size.width * 0.9f,
                    phase = phaseA
                ),
                color = fillColor.copy(alpha = 0.34f)
            )
            // 次级反光：振幅更小、相位更慢，让液面「有两层」
            drawPath(
                path = wavePath(
                    width = size.width,
                    surfaceY = surfaceY + 3.dp.toPx(),
                    amplitude = 1.6.dp.toPx(),
                    wavelength = size.width * 1.4f,
                    phase = phaseB
                ),
                color = waveColor.copy(alpha = 0.30f)
            )
        }

        // 杯口：玻璃的棱。空杯时也能看出这是个杯子
        drawCircle(
            color = rimColor,
            radius = radius - 0.7.dp.toPx(),
            center = center,
            style = Stroke(width = 1.4.dp.toPx())
        )
        // 刻度线：一条极淡的水平基准，用来读「过半了没有」
        val halfY = center.y
        drawLine(
            color = tickColor.copy(alpha = 0.35f),
            start = Offset(center.x - radius * 0.55f, halfY),
            end = Offset(center.x + radius * 0.55f, halfY),
            strokeWidth = 1.dp.toPx()
        )
    }
}

/** 一条正弦液面：从左侧边缘正弦起伏到右侧，再闭合成一个「水面以下」的实心区域 */
private fun wavePath(
    width: Float,
    surfaceY: Float,
    amplitude: Float,
    wavelength: Float,
    phase: Float,
    samples: Int = 24
): Path = Path().apply {
    moveTo(0f, surfaceY + amplitude * sin(phase))
    for (i in 1..samples) {
        val x = width * i / samples
        val y = surfaceY + amplitude * sin(phase + 2f * Math.PI.toFloat() * x / wavelength)
        lineTo(x, y)
    }
    lineTo(width, surfaceY + amplitude * sin(phase) + 4000f)
    lineTo(0f, surfaceY + amplitude * sin(phase) + 4000f)
    close()
}
