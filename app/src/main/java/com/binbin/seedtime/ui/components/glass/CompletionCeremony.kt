package com.binbin.seedtime.ui.components.glass

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.ui.motion.CeremonyEasing
import com.binbin.seedtime.ui.motion.MotionSpec
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.GlassBodyHigh
import com.binbin.seedtime.ui.theme.TextSecondary
import kotlin.math.cos
import kotlin.math.sin

/**
 * 完成仪式的星花粒子。
 *
 * 提示词的硬要求是「**严禁横线划掉**」——所以任务完成不能只是 `TextDecoration.LineThrough`，
 * 而是在勾选框四周绽开一圈翡翠星花。
 *
 * 三条克制原则（否则就变成提示词明确反对的「密集粒子特效」）：
 * 1. 粒子数固定 6~10 颗（[MotionSpec.CEREMONY_PARTICLES]），不做第二波；
 * 2. 位移与角度是一张**确定性的表**，在 `remember` 里算一次，不在绘制阶段取随机数——
 *    随机位置每帧都会跳，看起来像卡顿，而且没法复现；
 * 3. 只在「未完成 → 完成」这一刻触发。已经完成的任务重新组合时不重放，
 *    否则列表滚动一次就放一次烟花。
 */
@Composable
fun CompletionCeremony(
    active: Boolean,
    modifier: Modifier = Modifier,
    color: Color = Accent
) {
    // 8 个方向 + 轻微错位的距离：完全等距会看起来像机械齿轮
    val sparks = remember {
        List(MotionSpec.CEREMONY_PARTICLES) { index ->
            val angleDeg = index * (360f / MotionSpec.CEREMONY_PARTICLES) + 12f
            Spark(
                radians = Math.toRadians(angleDeg.toDouble()),
                distance = 12f + (index % 3) * 2.5f,
                radius = 2.6f + (index % 2) * 0.8f
            )
        }
    }
    // 入场即播：调用方（TasksScreen 的 Popup）每次换一个新实例，
    // 所以初值必须取决于 active，而不是「上一次是什么」。
    // 曾经的 `wasActive = mutableStateOf(active)` 让它永远看不到「从 false 变 true」那一瞬，
    // progress 停在 1f，星花一颗也不会画出来（真机上就是不亮的）。
    val progress = remember { Animatable(if (active) 0f else 1f) }

    LaunchedEffect(active) {
        if (active) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(MotionSpec.CEREMONY_MS, easing = CeremonyEasing)
            )
        }
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        // 在**绘制阶段**读动画值：读在组合期会让整棵子树逐帧重组
        val t = progress.value
        if (t >= 1f) return@Canvas
        val center = Offset(size.width / 2f, size.height / 2f)
        val unit = size.minDimension / 40f
        // 前 60% 起飞，后 40% 淡出：寿命短的粒子才像「光」，寿命长的像「碎片」
        val travel = CeremonyEasing.transform(t)
        val alpha = (1f - t).coerceIn(0f, 1f)
        sparks.forEach { spark ->
            val radius = spark.distance * unit * travel
            val position = Offset(
                center.x + (cos(spark.radians) * radius).toFloat(),
                center.y + (sin(spark.radians) * radius).toFloat()
            )
            val r = spark.radius * unit * (1f - t * 0.6f)
            // 星花 = 两条交叉的短线，横竖各一根：比实心圆更「星」也更省绘制
            drawLine(
                color = color.copy(alpha = alpha),
                start = Offset(position.x - r, position.y),
                end = Offset(position.x + r, position.y),
                strokeWidth = 1.2f * unit,
                cap = StrokeCap.Round
            )
            drawLine(
                color = color.copy(alpha = alpha),
                start = Offset(position.x, position.y - r),
                end = Offset(position.x, position.y + r),
                strokeWidth = 1.2f * unit,
                cap = StrokeCap.Round
            )
        }
        // 中心一圈极淡的扩散环：给眼睛一条「从这里发生」的线索
        drawCircle(
            color = color.copy(alpha = alpha * 0.35f),
            radius = 6f * unit * travel,
            center = center,
            style = Stroke(width = 1f * unit)
        )
    }
}

private data class Spark(val radians: Double, val distance: Float, val radius: Float)

/**
 * 「完成于 HH:MM」时间戳胶囊。
 *
 * 为什么要有：横线划掉被禁掉之后，「这条任务确实完成了」这件事就失去了唯一的行内证据。
 * 时间戳胶囊补上它，并且比横线多给一条信息（什么时候完成的）。
 */
@Composable
fun CompletedStamp(time: String, modifier: Modifier = Modifier) {
    Text(
        text = time,
        style = androidx.compose.material3.MaterialTheme.typography.labelSmall,
        color = TextSecondary,
        modifier = modifier
            .background(GlassBodyHigh, RoundedCornerShape(999.dp))
            .padding(horizontal = 8.dp, vertical = 2.dp)
    )
}

/**
 * 会「合焦」的数字。
 *
 * 锁死 `fontFeatureSettings = "tnum"`（表格数字）：等宽数字是**唯一的**防抖动手段——
 * 用比例数字时，`11:59` 变成 `11:58` 会因为字形宽度不同让整行左右乱晃。
 *
 * 数值变化时的过渡用「微虚焦 → 清晰」的近似：**不用** `Modifier.blur`（`minSdk 24` 上无效，
 * 且逐帧 GPU 采样），而是让小数字缩一点、亮度压一点再回位。视觉上等价，
 * 但只在图层属性上动，不触发重采样。
 */
@Composable
fun FocusedNumber(
    text: String,
    style: TextStyle,
    color: Color,
    modifier: Modifier = Modifier
) {
    val focus = remember { Animatable(1f) }
    LaunchedEffect(text) {
        focus.snapTo(0f)
        focus.animateTo(1f, tween(MotionSpec.NUMBER_FOCUS_MS, easing = CeremonyEasing))
    }
    val focusValue = focus.value

    Text(
        text = text,
        style = style.copy(
            fontFeatureSettings = "tnum",
            letterSpacing = style.letterSpacing * (1f + 0.10f * (1f - focusValue))
        ),
        color = color,
        modifier = modifier
            .graphicsLayer {
                // 0.72 → 1.0：起始略微「灰」一点，合焦后恢复正常
                alpha = 0.72f + 0.28f * focusValue
            }
    )
}
