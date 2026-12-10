package com.binbin.seedtime.ui.components.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.ui.theme.GlassBody
import com.binbin.seedtime.ui.theme.GlassBodyGlow
import com.binbin.seedtime.ui.theme.GlassRimStrong
import com.binbin.seedtime.ui.theme.GlassRimWeak
import com.binbin.seedtime.ui.theme.GlassCaustic
import com.binbin.seedtime.ui.theme.concentricInnerRadius

/**
 * 玻璃体系的几何常量。
 *
 * **数学同心圆角**：`R_inner = max(0, R_outer - padding)`，算式本身在
 * `ui/theme/Glass.kt` 的 [concentricInnerRadius]（纯 Kotlin，可 JVM 测）。
 * 26 - 10 = 16：外卡 26dp、内边距 10dp、内部模块 16dp。
 */
object GlassDefaults {
    val OuterRadius: Dp = 26.dp
    val InnerPadding: Dp = 10.dp

    /** 交给内部模块用的圆角，保证与外层同心 */
    val InnerRadius: Dp
        @Composable get() = concentricInnerRadius(OuterRadius.value, InnerPadding.value).dp
}

/**
 * 液态玻璃容器。
 *
 * 提示词里的「立体真液态玻璃」在 `minSdk 24` 上**没有模糊可用**（`Modifier.blur` 要 API 31+），
 * 所以立体感不靠模糊，靠三件事，缺一不可：
 *
 * 1. **清透面**：卡体是 `GlassBody`（不透明合成色），不是厚白底——白到发闷就没有玻璃感；
 * 2. **顶左亮棱**：1.4dp 的渐变描边，亮段落在左上（光源方向），到右下淡成透明；
 * 3. **同色焦散底影**：阴影颜色取自该色组的强调色，而不是死灰——这是「彩影不泛白」的关键。
 *
 * 注意 [Modifier.shadow] 的 ambientColor / spotColor 只在 API 28+ 生效，更低版本会退成黑色阴影。
 * 这是刻意接受的降级：低版本上「影」还在，只是丢了色相，不值得为此加一条渲染分支。
 *
 * @param glow 主角卡开关。全站只给首页计时卡与账本主数字卡两块（80/20 法则的 20）
 */
@Composable
fun GlassContainer(
    modifier: Modifier = Modifier,
    glow: Boolean = false,
    radius: Dp = GlassDefaults.OuterRadius,
    elevation: Dp = 12.dp,
    contentPadding: PaddingValues = PaddingValues(GlassDefaults.InnerPadding),
    content: @Composable ColumnScope.() -> Unit
) {
    Box(modifier = modifier.glassSkin(glow = glow, radius = radius, elevation = elevation)) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(contentPadding),
            content = content
        )
    }
}

/**
 * 只画「玻璃的皮」：清透面 + 顶左亮棱 + 同色焦散影。
 *
 * 从 [GlassContainer] 拆出来是为了共享元素转场：详情页的卡面骨架要在共享层里、
 * 文字要在共享层外，所以那里需要的是「一层皮」而不是一个带内容列的容器。
 */
@Composable
fun Modifier.glassSkin(
    glow: Boolean = false,
    radius: Dp = GlassDefaults.OuterRadius,
    elevation: Dp = 12.dp
): Modifier {
    val shape = RoundedCornerShape(radius)
    val body = if (glow) GlassBodyGlow else GlassBody
    val caustic = GlassCaustic

    return this
        .shadow(
            elevation = elevation,
            shape = shape,
            ambientColor = caustic,
            spotColor = caustic
        )
        .background(body, shape)
        // 镜面棱：左上强、中部弱、右下透明。三段落在一根 1.4dp 的描边上。
        .border(
            width = 1.4.dp,
            brush = Brush.linearGradient(
                listOf(
                    GlassRimStrong,
                    GlassRimWeak,
                    Color.Transparent
                )
            ),
            shape = shape
        )
}
