package com.binbin.seedtime.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.ui.components.glass.FocusedNumber
import com.binbin.seedtime.ui.components.glass.GlassContainer
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.Outline
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 通用组件。界面坚持「少字」：这里只提供结论与状态的排版骨架，
 * 功能说明一律写进 docs/。
 */

/** 二级页统一的顶部一行：返回 + 标题 */
@Composable
fun PageHeader(title: String, onBack: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onBack) {
            Text(text = stringResource(R.string.action_back))
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}

/**
 * 分组卡片：一个标题 + 内容。
 *
 * 全站的卡片都收敛到这一个入口，于是「换一整套外观体系」只需要改
 * [GlassContainer]：圆角、棱、焦散影、卡面色都在那里，调用点不需要知道玻璃是怎么画的。
 *
 * @param glow 主角卡开关（80/20 法则的 20）。全站只允许 1~2 块，其余一律保持清透无色
 */
@Composable
fun SectionCard(
    title: String,
    modifier: Modifier = Modifier,
    glow: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    GlassContainer(modifier = modifier.fillMaxWidth(), glow = glow) {
        Text(title, style = MaterialTheme.typography.titleMedium, color = TextPrimary)
        Column(modifier = Modifier.padding(top = 10.dp), content = content)
    }
}

/** 设置项一行：标题 + 可选副标题 + 右侧内容 */
@Composable
fun SettingRow(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    onClick: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary
                )
            }
        }
        if (trailing != null) {
            Box(modifier = Modifier.padding(start = 12.dp)) { trailing() }
        }
    }
}

/**
 * 底部导航图标：工程没有引入图标库，用 Canvas 直接画几何图形，
 * 既避免新增依赖，也让四个图标的笔画风格一致。
 */
@Composable
fun NavIcon(kind: Int, active: Boolean, modifier: Modifier = Modifier) {
    val color = if (active) Accent else TextTertiary
    Canvas(modifier = modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = w * 0.09f
        when (kind) {
            // 首页：屋顶 + 屋身
            0 -> {
                drawLine(color, Offset(w / 2f, h * 0.12f), Offset(w * 0.10f, h * 0.52f), stroke)
                drawLine(color, Offset(w / 2f, h * 0.12f), Offset(w * 0.90f, h * 0.52f), stroke)
                drawRect(
                    color = color,
                    topLeft = Offset(w * 0.24f, h * 0.46f),
                    size = androidx.compose.ui.geometry.Size(w * 0.52f, h * 0.42f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke)
                )
            }
            // 账本：三根柱
            1 -> {
                drawRect(color, Offset(w * 0.14f, h * 0.56f), androidx.compose.ui.geometry.Size(w * 0.18f, h * 0.32f))
                drawRect(color, Offset(w * 0.41f, h * 0.34f), androidx.compose.ui.geometry.Size(w * 0.18f, h * 0.54f))
                drawRect(color, Offset(w * 0.68f, h * 0.18f), androidx.compose.ui.geometry.Size(w * 0.18f, h * 0.70f))
            }
            // 成就：菱形
            3 -> {
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(w / 2f, h * 0.12f)
                    lineTo(w * 0.88f, h / 2f)
                    lineTo(w / 2f, h * 0.88f)
                    lineTo(w * 0.12f, h / 2f)
                    close()
                }
                drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(stroke))
            }
            // 任务：勾选框 + 两条横线
            2 -> {
                drawRect(
                    color = color,
                    topLeft = Offset(w * 0.12f, h * 0.30f),
                    size = androidx.compose.ui.geometry.Size(w * 0.32f, h * 0.32f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(stroke)
                )
                drawLine(color, Offset(w * 0.54f, h * 0.46f), Offset(w * 0.90f, h * 0.46f), stroke)
                drawLine(color, Offset(w * 0.12f, h * 0.74f), Offset(w * 0.90f, h * 0.74f), stroke)
            }
            // 设置：三条滑杆
            else -> {
                drawLine(color, Offset(w * 0.12f, h * 0.26f), Offset(w * 0.88f, h * 0.26f), stroke)
                drawLine(color, Offset(w * 0.12f, h * 0.50f), Offset(w * 0.88f, h * 0.50f), stroke)
                drawLine(color, Offset(w * 0.12f, h * 0.74f), Offset(w * 0.88f, h * 0.74f), stroke)
                drawCircle(color, w * 0.10f, Offset(w * 0.68f, h * 0.26f))
                drawCircle(color, w * 0.10f, Offset(w * 0.36f, h * 0.50f))
                drawCircle(color, w * 0.10f, Offset(w * 0.58f, h * 0.74f))
            }
        }
    }
}

/** 统计数字块。数值用 [FocusedNumber]：等宽数字 + 变化时微虚焦合焦，不左右乱晃 */
@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Boolean = false
) {
    Column(modifier = modifier) {
        FocusedNumber(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = if (accent) Accent else TextPrimary
        )
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
    }
}

/** 细分割线 */
@Composable
fun ThinDivider(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Outline)
    )
}

/** 数字加减器：不用弹窗，减少一层交互 */
@Composable
fun NumberStepper(
    label: String,
    value: Int,
    range: IntRange,
    onChange: (Int) -> Unit
) {
    SettingRow(
        title = label,
        trailing = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { if (value > range.first) onChange(value - 1) },
                    enabled = value > range.first
                ) {
                    Text("-", color = TextSecondary)
                }
                Text(
                    text = value.toString(),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
                TextButton(
                    onClick = { if (value < range.last) onChange(value + 1) },
                    enabled = value < range.last
                ) {
                    Text("+", color = TextSecondary)
                }
            }
        }
    )
}

/**
 * 日期格式串也是界面文案：模式里的「月 / 日」是中文，不能写死在代码里。
 * 各页面共用 `strings.xml` 里的 pattern，后续加语种 / 换排版只改一处。
 */
fun formatMonthDay(context: android.content.Context, millis: Long): String =
    SimpleDateFormat(context.getString(R.string.date_pattern_month_day), Locale.CHINA)
        .format(Date(millis))

fun formatMonthDayTime(context: android.content.Context, millis: Long): String =
    SimpleDateFormat(context.getString(R.string.date_pattern_month_day_time), Locale.CHINA)
        .format(Date(millis))

/** 只取钟点（完成时间胶囊用）。pattern 同样进 strings.xml，与上面两条同一规矩。 */
fun formatClock(context: android.content.Context, millis: Long): String =
    SimpleDateFormat(context.getString(R.string.date_pattern_clock), Locale.CHINA)
        .format(Date(millis))
