package com.binbin.seedtime.ui.prism

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.ui.motion.EmphasisEasing
import com.binbin.seedtime.ui.motion.MotionSpec
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.Bg
import com.binbin.seedtime.ui.theme.LocalLiquid
import com.binbin.seedtime.ui.theme.toColor
import kotlin.math.cos
import kotlin.math.sin

/**
 * 开屏的「重播」入口。
 *
 * 用自增 tick 而不是布尔开关：重复点「重播」也必须重新播一次，
 * 布尔值第二次点就变成 no-op 了。
 */
object PrismRuntime {
    var replayTick by mutableIntStateOf(0)
        private set

    fun replay() {
        replayTick += 1
    }
}

/**
 * 0.85 秒的棱镜聚光开屏。
 *
 * ## 为什么用 `drawWithContent` 而不新建一个页面
 *
 * 提示词要的是「首次打开先展示 0.85s 微动效再平滑过渡入主页」。如果做成一个独立的开屏页，
 * 冷启动就会变成「系统 splash → 棱镜页 → 主页」三段，多一次可见的断点
 * （ADR-0001 已经记录过冷启动两段底色的毛病，不能再叠一层）。
 *
 * 这里的做法是：**底色与系统 splash 同色**（首帧从 `window_background` 衔接），
 * 棱镜画在整个 App 之上，播完淡出就是主页本身——视觉上只有一次开屏。
 *
 * 已知限制：API 31+ 的系统 splash 是「图标居中 + 底色」的固定版式，动画塞不进去。
 * 所以这里能做到的是**底色连续**，不是**动画连续**；中间那一下属于系统，不是 bug。
 */
@Composable
fun Modifier.prismReveal(): Modifier {
    val tick = PrismRuntime.replayTick
    var playing by remember(tick) { mutableStateOf(true) }
    val progress = remember(tick) { Animatable(0f) }

    // 颜色必须在进绘制作用域前取好（@Composable 只读属性不能在 DrawScope 里读）
    val bg = Bg
    val accent = Accent
    val field = LocalLiquid.current.field
    // 色散只用该色组柔光的三种色相，不铺一整条彩虹：
    // 提示词禁的是高饱和紫粉渐变，而「红橙黄绿青蓝紫」的色散同样会把界面拽回廉价感。
    val dispersion = field.blobs.take(3).map { it.color.toColor() }

    LaunchedEffect(tick) {
        if (playing) {
            progress.snapTo(0f)
            progress.animateTo(
                targetValue = 1f,
                animationSpec = tween(MotionSpec.PRISM_REVEAL_MS, easing = EmphasisEasing)
            )
            playing = false
        }
    }

    return this.drawWithContent {
        drawContent()
        if (!playing) return@drawWithContent
        drawPrismReveal(
            progress = progress.value,
            bg = bg,
            accent = accent,
            dispersion = dispersion
        )
    }
}

private fun DrawScope.drawPrismReveal(
    progress: Float,
    bg: Color,
    accent: Color,
    dispersion: List<Color>
) {
    // 0.00–0.62 聚光 / 0.62–0.80 光束穿过棱镜并展开 / 0.80–1.00 整体淡出露出主页
    val fadeOut = ((progress - 0.80f) / 0.20f).coerceIn(0f, 1f)
    val overlayAlpha = 1f - fadeOut

    // 不透明底：系统 splash 画的也是这个色，于是首帧看不出换场
    drawRect(color = bg.copy(alpha = overlayAlpha))

    val center = Offset(size.width / 2f, size.height * 0.46f)
    val radius = size.minDimension * 0.20f
    val focus = (progress / 0.62f).coerceIn(0f, 1f)
    val beam = ((progress - 0.28f) / 0.34f).coerceIn(0f, 1f)

    // 光源：从左侧射入的一道聚光，逐渐收束到棱镜左面
    if (beam > 0f) {
        val entryY = center.y
        val startX = -size.width * 0.1f + (center.x - radius * 0.86f) * beam
        drawLine(
            color = Color.White.copy(alpha = 0.75f * overlayAlpha),
            start = Offset(startX - size.width * 0.35f, entryY),
            end = Offset(center.x - radius * 0.86f, entryY),
            strokeWidth = (1.2.dp.toPx() + 1.6.dp.toPx() * beam),
            cap = StrokeCap.Round
        )
    }

    // 棱镜本体：正三角，顶点朝上
    val prism = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius * 0.866f, center.y + radius * 0.5f)
        lineTo(center.x - radius * 0.866f, center.y + radius * 0.5f)
        close()
    }
    drawPath(
        path = prism,
        color = accent.copy(alpha = (0.16f + 0.14f * focus) * overlayAlpha)
    )
    drawPath(
        path = prism,
        color = Color.White.copy(alpha = (0.42f + 0.34f * focus) * overlayAlpha),
        style = Stroke(width = 1.4.dp.toPx())
    )

    // 色散：三束从出射面射向右上 / 右 / 右下，展开量随聚光进度增长
    if (progress > 0.34f) {
        val spread = ((progress - 0.34f) / 0.46f).coerceIn(0f, 1f)
        val exitX = center.x + radius * 0.30f
        val exitY = center.y + radius * 0.10f
        dispersion.forEachIndexed { index, color ->
            val angle = (-22f + index * 22f) * (Math.PI / 180f)
            val length = size.width * (0.25f + 0.55f * spread)
            val end = Offset(
                x = exitX + (cos(angle) * length).toFloat(),
                y = exitY + (sin(angle) * length).toFloat()
            )
            drawLine(
                color = color.copy(alpha = (0.55f * (1f - fadeOut)) * (0.4f + 0.6f * spread)),
                start = Offset(exitX, exitY),
                end = end,
                strokeWidth = (1.4.dp.toPx() + 1.8.dp.toPx() * spread),
                cap = StrokeCap.Round
            )
        }
    }

    // 中心的光核：聚光最后收成一颗亮点，然后随淡出消失
    if (focus > 0.2f) {
        drawCircle(
            color = Color.White.copy(alpha = 0.22f * focus * overlayAlpha),
            radius = radius * (0.24f + 0.30f * focus),
            center = Offset(center.x, center.y + radius * 0.06f)
        )
    }
}
