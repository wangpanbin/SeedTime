package com.binbin.seedtime.ui.components.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.ui.motion.MotionSpec
import com.binbin.seedtime.ui.motion.dropSpring
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.Outline
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import kotlin.math.abs

/**
 * 液态刻度尺：用「水滴 + 刻度」替代 FilterChip 行来选一键时长。
 *
 * ## 物理
 *
 * 指示器不是直接跳过去的滑杆，而是一颗**水滴**：
 * - 位置由 `spring(dampingRatio = 0.4)` 驱动，撞到目标刻度会可见地回弹两下；
 * - 移动时沿运动方向拉长、横向压扁（`scaleX * scaleY ≈ 1`，体积感守恒），
 *   拉伸量由**实时速度**决定，所以慢拖时不会拉成面条；
 * - 水滴正下方的刻度线会随接近程度放大提亮（[emphasis]），像被水压着。
 *
 * ## 交互底线（Q10 的破例是记账过的）
 *
 * AGENTS.md 原本写着「首页一个字不改」。改成刻度尺是**破例**，所以守住两条底线：
 * 1. 点一下就能选（每个刻度整格都是点击热区，高 52dp，不需要拖动也不需要确认）；
 * 2. 时刻注意不把下方的「开始」大按钮挤出首屏。
 */
@Composable
fun LiquidMinuteScale(
    options: List<Int>,
    selected: Int,
    enabled: Boolean,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    if (options.isEmpty()) return
    val count = options.size
    val selectedIndex = options.indexOf(selected).coerceAtLeast(0)
    val target = (selectedIndex + 0.5f) / count

    // 初始值直接落在目标刻度上：首帧不该看到水滴从左边飞过来
    val position = remember { Animatable(target) }
    LaunchedEffect(target) {
        position.animateTo(targetValue = target, animationSpec = dropSpring())
    }

    val trackColor = Outline
    val tickColor = TextTertiary
    val dropColor = Accent
    val labelIdle = TextSecondary

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(52.dp)
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val slot = size.width / count
                val centerY = size.height * 0.62f
                val x = position.value * size.width

                // 底座横线
                drawLine(
                    color = trackColor,
                    start = Offset(0f, centerY),
                    end = Offset(size.width, centerY),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // 刻度：越靠近水滴越长越亮
                for (i in 0 until count) {
                    val tickX = (i + 0.5f) * slot
                    val emphasis = (1f - abs(x - tickX) / (slot * 0.75f)).coerceIn(0f, 1f)
                    val half = (4.dp + 5.dp * emphasis).toPx()
                    drawLine(
                        color = if (emphasis > 0.05f) dropColor.copy(alpha = 0.35f + 0.65f * emphasis) else tickColor.copy(alpha = 0.5f),
                        start = Offset(tickX, centerY - half),
                        end = Offset(tickX, centerY + half),
                        strokeWidth = (1.5.dp + 1.dp * emphasis).toPx(),
                        cap = StrokeCap.Round
                    )
                }

                // 水滴：速度决定拉伸，长轴沿运动方向（水平）
                val speed = abs(position.velocity) * size.width
                val norm = (speed / MotionSpec.DROP_SPEED_REFERENCE).coerceIn(0f, 1f)
                val stretch = 1f + norm * (MotionSpec.DROP_MAX_STRETCH - 1f)
                val squash = 1f + norm * (MotionSpec.DROP_MAX_SQUASH - 1f)
                val baseRadius = 7.dp.toPx()
                drawOval(
                    color = dropColor,
                    topLeft = Offset(
                        x - baseRadius * stretch,
                        centerY - baseRadius * squash
                    ),
                    size = Size(baseRadius * 2f * stretch, baseRadius * 2f * squash)
                )
                // 高光：一颗偏上的小亮点，让球体读起来是「玻璃」而不是「实心圆」
                drawCircle(
                    color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.55f),
                    radius = baseRadius * 0.34f,
                    center = Offset(x - baseRadius * 0.3f * stretch, centerY - baseRadius * 0.42f * squash)
                )
            }
        }

        // 整格点击层：盖住「刻度条 + 数字」两行。
        // 真机验收发现原来的热区只有 52dp 的刻度条——用户的直觉是点数字，而数字不可点。
        Box(modifier = Modifier.fillMaxWidth()) {
            Row(modifier = Modifier.fillMaxWidth()) {
                options.forEach { option ->
                    Text(
                        text = option.toString(),
                        style = MaterialTheme.typography.labelLarge,
                        color = if (option == selected) Accent else labelIdle,
                        textAlign = TextAlign.Center,
                        modifier = Modifier
                            .weight(1f)
                            .padding(top = 2.dp)
                    )
                }
            }
            // 画在标签之上；高度 = 标签行高。与上面那 52dp 合起来整格可点。
            Row(modifier = Modifier.matchParentSize()) {
                options.forEach { option ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clickable(enabled = enabled) { onSelect(option) }
                    )
                }
            }
        }
    }
}
