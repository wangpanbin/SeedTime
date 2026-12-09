package com.binbin.seedtime.ui.stats

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.domain.stats.SliceColors
import com.binbin.seedtime.domain.stats.SubjectSlice
import com.binbin.seedtime.ui.theme.ChartColors
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import kotlin.math.roundToInt

/**
 * 科目时长占比环。
 *
 * 为什么手画 Canvas：工程没有图表库，`ui/components/Common.kt` 的底部导航图标已经确立了
 * 「Canvas 直接画几何图形」的惯例；环图只有几段圆弧，不值得为此引一个依赖。
 *
 * 配色不在本文件决定：色位来自 `SliceColors`（纯逻辑、可测），色值来自 `ChartPalettes`
 * （明暗各 8 色、与主题色相无关），这里只负责把两者拼上画布。因此换日期、换档位、切主题
 * 都不会让同一个科目改色。
 *
 * 扇区内不写字——占比低于 5% 时根本放不下，精确值交给图例。
 *
 * @param slices 科目分布，调用方已按时长降序排好
 * @param totalMillis 总时长，显示在环心
 */
@Composable
fun SubjectDonut(
    slices: List<SubjectSlice>,
    totalMillis: Long,
    modifier: Modifier = Modifier
) {
    val palette = ChartColors
    val neutral = TextTertiary
    val slots = remember(slices, palette.size) {
        SliceColors.assign(slices.map { it.subjectId }, palette.size)
    }
    val colors = slices.map { slice ->
        val slot = slots[slice.subjectId] ?: SliceColors.UNASSIGNED
        // 「未分类」给中性灰：它不是科目，抢眼的彩色反而误导
        if (slot == SliceColors.UNASSIGNED || slot !in palette.indices) neutral else palette[slot]
    }
    val chartDescription = stringResource(R.string.stats_chart_desc)

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier = Modifier.fillMaxWidth(),
            contentAlignment = Alignment.Center
        ) {
            Canvas(
                modifier = Modifier
                    .size(168.dp)
                    .semantics { contentDescription = chartDescription }
            ) { drawSlices(slices, colors, this) }

            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = formatDuration(totalMillis),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                Text(
                    text = stringResource(R.string.stats_total),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        slices.forEachIndexed { index, slice ->
            LegendRow(
                color = colors[index],
                slice = slice,
                modifier = Modifier.padding(vertical = 5.dp)
            )
        }
    }
}

/**
 * 画环。抽成独立函数是为了让 Canvas 里的逻辑段落短到能一眼看完。
 */
private fun drawSlices(
    slices: List<SubjectSlice>,
    colors: List<Color>,
    scope: androidx.compose.ui.graphics.drawscope.DrawScope
) = with(scope) {
    val thickness = size.minDimension * 0.17f
    val radius = size.minDimension / 2f - thickness / 2f
    val stroke = Stroke(width = thickness)

    if (slices.size == 1) {
        // 单科目 100% 时环本身就是闭合的，留缝反而像渲染出错
        drawArc(
            color = colors.first(),
            startAngle = -90f,
            sweepAngle = 360f,
            useCenter = false,
            style = stroke
        )
        return@with
    }

    // 2dp 换算成角度：半径越大，同样宽的间隙对应的角度越小
    val gapDegrees = if (radius > 0f) {
        Math.toDegrees((2.dp.toPx() / radius).toDouble()).toFloat()
    } else {
        0f
    }

    var start = -90f
    slices.forEachIndexed { index, slice ->
        val sweep = slice.ratio.coerceIn(0f, 1f) * 360f
        // 小扇区付不起这道缝：不留缝，但要让它以细线的形式真实存在
        val gap = if (sweep > gapDegrees * 3f) gapDegrees else 0f
        if (sweep > 0f) {
            drawArc(
                color = colors[index],
                startAngle = start + gap / 2f,
                sweepAngle = sweep - gap,
                useCenter = false,
                style = stroke
            )
        }
        start += sweep
    }
}

/** 图例一行：色点 + 科目名 + 时长 + 百分比 */
@Composable
private fun LegendRow(
    color: Color,
    slice: SubjectSlice,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(color, CircleShape)
        )
        Text(
            text = stringResource(R.string.stats_subject_uncategorized),
            style = MaterialTheme.typography.bodyLarge,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = formatDuration(slice.millis),
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Spacer(Modifier.width(2.dp))
        Text(
            text = (slice.ratio * 100f).roundToInt().toString() + "%",
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary,
            modifier = Modifier.width(40.dp),
            textAlign = TextAlign.End
        )
    }
}
