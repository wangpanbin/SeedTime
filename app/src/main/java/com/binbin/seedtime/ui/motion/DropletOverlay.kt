package com.binbin.seedtime.ui.motion

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.unit.dp

/**
 * 跨区飞珠：给眼睛一条因果轨迹。
 *
 * 解决的是「点了一个按钮，屏幕另一个角落的数字变了」这种**因果断裂**：
 * 从被按下的位置发射一颗液态小水滴，沿抛物弧落进目标，激起一圈涟漪。
 *
 * ## 两条设计约束
 *
 * 1. **不做跨页签**（Q11）。跨页签需要全局 overlay，而且目标区在屏幕外，用户根本看不到落点，
 *    轨迹就变成了纯粹的装饰。所以只做同屏的两条：任务勾选 → 分区计数、首页开始专注 → 计时卡。
 * 2. **状态与动画解耦**（Q21）。写库永远立即执行；能不能让「显示」等落点，由调用点决定
 *    （任务页的计数会在落点后才更新，见 `TasksScreen.TaskSection`）。
 *
 * 坐标系用窗口坐标，绘制时减去本层的窗口原点：这样调用点只用 `boundsInWindow()`
 * 记录起终点，不需要关心自己嵌套了几层。
 */
class DropletController {

    internal class Flight(
        val id: Int,
        val from: Offset,
        val to: Offset,
        val onLanded: (() -> Unit)?
    )

    internal var flight by mutableStateOf<Flight?>(null)
        private set

    private var sequence = 0

    /** 是否有一颗珠子正在飞（调用点用它决定「显示要不要等落点」） */
    val isFlying: Boolean get() = flight != null

    fun launch(from: Offset, to: Offset, onLanded: (() -> Unit)? = null) {
        sequence += 1
        flight = Flight(sequence, from, to, onLanded)
    }

    /**
     * 落点回调之后再清空：不清空的话 [isFlying] 永远是 true，
     * 「飞珠结束后计数要不要跟随」的分支就再也不会进入。
     */
    internal fun clear(finished: Flight) {
        if (flight?.id == finished.id) flight = null
    }
}

@Composable
fun rememberDropletController(): DropletController = remember { DropletController() }

/**
 * 把飞珠层挂到任意容器上。
 *
 * 用 `drawWithContent` 而不是包一层 Box：这样不需要为了一个 300ms 的动效
 * 去重排整页的布局层级（列表页的根是一个长 Column，包 Box 要重排上百行）。
 */
@Composable
fun Modifier.dropletLayer(
    controller: DropletController,
    color: Color
): Modifier {
    val flight = controller.flight
    val progress = remember { Animatable(1f) }
    var origin by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(flight?.id) {
        val current = flight ?: return@LaunchedEffect
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = MotionSpec.DROPLET_FLIGHT_MS, easing = EmphasisEasing)
        )
        // 落点涟漪与状态更新同一帧：这是「因果」而不是「差不多同时」
        current.onLanded?.invoke()
        controller.clear(current)
    }

    return this
        .onGloballyPositioned { origin = it.positionInWindow() }
        .drawWithContent {
            drawContent()
            val current = flight ?: return@drawWithContent
            val t = progress.value
            if (t >= 1f) return@drawWithContent

            val start = current.from - origin
            val end = current.to - origin
            // 控制点抬到两点上方：抛物线比直线更像「被扔过去」
            val control = Offset(
                x = (start.x + end.x) / 2f,
                y = minOf(start.y, end.y) - 96f
            )
            val head = quadBezier(start, control, end, t)
            val radius = 5.5.dp.toPx()

            // 拖尾：三颗逐渐变小变淡的珠子，位置沿同一个贝塞尔往回取
            repeat(3) { index ->
                val back = (t - 0.055f * (index + 1)).coerceAtLeast(0f)
                val trail = quadBezier(start, control, end, back)
                drawCircle(
                    color = color.copy(alpha = 0.55f * (1f - index * 0.3f)),
                    radius = radius * (1f - 0.22f * (index + 1)),
                    center = trail
                )
            }
            drawCircle(color = color, radius = radius, center = head)

            // 落点涟漪：只在这一趟的最后 15% 出现，膨胀到 26dp 后消失
            if (t > 0.85f) {
                val ripple = (t - 0.85f) / 0.15f
                drawCircle(
                    color = color.copy(alpha = (1f - ripple) * 0.6f),
                    radius = 8.dp.toPx() + ripple * 26.dp.toPx(),
                    center = end,
                    style = Stroke(width = 1.6.dp.toPx())
                )
            }
        }
}

/** 二次贝塞尔求值 */
private fun quadBezier(p0: Offset, control: Offset, p1: Offset, t: Float): Offset {
    val u = 1f - t
    return Offset(
        x = u * u * p0.x + 2f * u * t * control.x + t * t * p1.x,
        y = u * u * p0.y + 2f * u * t * control.y + t * t * p1.y
    )
}
