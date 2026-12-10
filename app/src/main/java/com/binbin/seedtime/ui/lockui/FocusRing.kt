package com.binbin.seedtime.ui.lockui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.domain.timer.RingProgress
import com.binbin.seedtime.ui.motion.MotionSpec
import com.binbin.seedtime.ui.theme.Accent
import kotlin.math.cos
import kotlin.math.sin

/** 环轨道的透明度。压得住但不能消失——`GlassContrastTest` 断言它与底的对比度 > 1.05。 */
private const val TRACK_ALPHA = 0.18f

/** 环宽（dp）。原型约 12dp；再细就没有「坨玻璃」的体量感。 */
private val RING_STROKE = 12.dp

/**
 * 锁屏专注页的进度环：**满环递减**，环长 = 还剩多少时间。
 *
 * 为什么是递减而不是递增（见计划决策 8）：25:00 时应当是一整圈满环，
 * 用户扫一眼就能读出「还剩这么多」，不需要先理解「填满代表结束」这层换算。
 *
 * 立体感一律靠 alpha 与描边，**不用模糊**（ADR-0003 决策 4：minSdk 24 上 `Modifier.blur` 无效）。
 * 端点的「水滴感」用两层同心圆点出来，与 `LiquidMinuteScale` 的指示器同一种手法。
 *
 * @param remainingMillis 剩余毫秒
 * @param plannedMillis 本段计划毫秒（休息段传休息时长，环自然按休息比例重算）
 * @param content 环内的居中内容（倒计时与「剩余时间」小字由调用方给）
 */
@Composable
fun FocusRing(
    remainingMillis: Long,
    plannedMillis: Long,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    val accent = Accent
    val target = RingProgress.remainingFraction(remainingMillis, plannedMillis)
    // 每 500ms 推进一次状态，这里再平滑一小段，避免整秒跳变时环「咔」一下
    val fraction by animateFloatAsState(
        targetValue = target,
        animationSpec = tween(durationMillis = MotionSpec.NUMBER_FOCUS_MS),
        label = "focusRing"
    )
    val sweep = RingProgress.FULL_SWEEP_DEGREES * fraction

    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val thickness = RING_STROKE.toPx()
            val inset = thickness / 2f
            val arcSize = Size(size.width - thickness, size.height - thickness)
            val topLeft = Offset(inset, inset)
            val stroke = Stroke(width = thickness, cap = StrokeCap.Round)

            // 轨道：整圈淡色，代表「计划的总量」
            drawArc(
                color = accent.copy(alpha = TRACK_ALPHA),
                startAngle = RingProgress.START_ANGLE_DEGREES,
                sweepAngle = RingProgress.FULL_SWEEP_DEGREES,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = stroke
            )

            if (sweep <= 0f) return@Canvas

            // 进度：同色，长度 = 剩余比例
            drawArc(
                color = accent,
                startAngle = RingProgress.START_ANGLE_DEGREES,
                sweepAngle = sweep,
                useCenter = false,
                topLeft = topLeft,
                size = arcSize,
                style = stroke
            )

            // 端点水滴：一圈柔光 + 一个实心点，替代模糊做「发亮」
            val radius = size.minDimension / 2f - thickness / 2f
            val endRadians = Math.toRadians(
                (RingProgress.START_ANGLE_DEGREES + sweep).toDouble()
            )
            val center = Offset(size.width / 2f, size.height / 2f)
            val end = Offset(
                x = center.x + radius * cos(endRadians).toFloat(),
                y = center.y + radius * sin(endRadians).toFloat()
            )
            drawCircle(color = accent.copy(alpha = 0.22f), radius = thickness * 0.62f, center = end)
            drawCircle(color = Color.White.copy(alpha = 0.55f), radius = thickness * 0.20f, center = end)
        }

        content()
    }
}
