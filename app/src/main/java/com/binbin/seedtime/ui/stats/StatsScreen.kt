package com.binbin.seedtime.ui.stats

import android.app.DatePickerDialog
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.stats.LedgerSummary
import com.binbin.seedtime.domain.stats.StatsAggregator
import com.binbin.seedtime.domain.stats.StatsRange
import com.binbin.seedtime.ui.components.SectionCard
import com.binbin.seedtime.ui.components.StatTile
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.AccentInk
import com.binbin.seedtime.ui.theme.Bg
import com.binbin.seedtime.ui.theme.DangerRed
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import java.util.Calendar

/**
 * 时间账本：日 / 周 / 月总时长、科目占比环、连续打卡。
 * 数据全部本地聚合，不联网。
 *
 * 「日 / 周 / 月」三档共用同一个**锚点日期**：选中某一天后，切到周就是那天所在周、切到月就是
 * 那天所在月。否则用户选了 3 月 5 日再切「月」，画面会莫名跳回本月，选中就白选了。
 */
@Composable
fun StatsScreen() {
    val context = LocalContext.current
    var range by remember { mutableStateOf(StatsRange.DAY) }
    var anchor by remember {
        mutableLongStateOf(StatsAggregator.startOfDay(System.currentTimeMillis()))
    }
    var summary by remember { mutableStateOf<LedgerSummary?>(null) }
    var chainBrokenAt by remember { mutableIntStateOf(-1) }

    LaunchedEffect(range, anchor) {
        val sessions = ServiceLocator.sessions(context)
        val records = sessions.allRecords()
        val names = HashMap<Long?, String>()
        ServiceLocator.subjects(context).allOnce().forEach { names[it.id] = it.name }
        val now = System.currentTimeMillis()
        val (from, until) = StatsAggregator.rangeFor(range, anchor)
        val inRange = StatsAggregator.filterInRange(records, from, until)
        val threshold = ServiceLocator.settings(context).currentCheckinThreshold()
        summary = LedgerSummary(
            totalMillis = StatsAggregator.totalMillis(inRange),
            bySubject = StatsAggregator.bySubject(inRange, names),
            completedCount = inRange.count { it.status == StatsAggregator.STATUS_COMPLETED },
            // 连续打卡是「到今天为止」的语义，必须用真实 now：
            // 这里若跟着锚点日期走，回看历史那天就会把连击数字也一起改写
            streakDays = StatsAggregator.streakDays(records, threshold, now)
        )
        chainBrokenAt = sessions.verifyChain()
    }

    val current = summary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 32.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            StatsRange.entries.forEach { item ->
                FilterChip(
                    selected = range == item,
                    onClick = { range = item },
                    label = { Text(stringResource(item.labelRes())) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Accent,
                        selectedLabelColor = AccentInk,
                        labelColor = TextSecondary
                    )
                )
            }
        }

        DateAnchorRow(
            anchor = anchor,
            onPick = { anchor = it }
        )

        if (current == null || (current.totalMillis == 0L && current.completedCount == 0)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 72.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.stats_empty),
                    color = TextTertiary,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            SectionCard(title = stringResource(R.string.stats_total)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    StatTile(
                        label = stringResource(R.string.stats_total),
                        value = formatDuration(current.totalMillis),
                        modifier = Modifier.weight(1f),
                        accent = true
                    )
                    StatTile(
                        label = stringResource(R.string.stats_streak),
                        value = current.streakDays.toString() + " " +
                            stringResource(R.string.stats_days_unit),
                        modifier = Modifier.weight(1f)
                    )
                    StatTile(
                        label = stringResource(R.string.stats_sessions),
                        value = current.completedCount.toString(),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            SectionCard(title = stringResource(R.string.stats_by_subject)) {
                if (current.bySubject.isEmpty()) {
                    Text(
                        text = stringResource(R.string.stats_empty),
                        color = TextTertiary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    SubjectDonut(
                        slices = current.bySubject,
                        totalMillis = current.totalMillis
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            // 账本完整性：哈希链被改库篡改时会在这里露出来
            Text(
                text = if (chainBrokenAt >= 0) {
                    stringResource(R.string.stats_chain_broken, chainBrokenAt + 1)
                } else {
                    stringResource(R.string.stats_chain_ok)
                },
                color = if (chainBrokenAt >= 0) DangerRed else TextTertiary,
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

/**
 * 档位文案映射。`StatsRange` 是领域类型，不能持有界面文案，
 * 所以「日 / 周 / 月」在这里落到 `strings.xml`（`stats_range_*` 早就有了，之前被枚举里写死的中文顶掉）。
 */
private fun StatsRange.labelRes(): Int = when (this) {
    StatsRange.DAY -> R.string.stats_range_day
    StatsRange.WEEK -> R.string.stats_range_week
    StatsRange.MONTH -> R.string.stats_range_month
}

/**
 * 锚点日期一行：显示「今天 / 昨天 / 3月5日 / 2025年3月5日」，点开平台日历。
 *
 * 用平台 `DatePickerDialog` 而不是 Material3 的 `DatePicker`，与 `ui/dday/DdayScreen.kt` 保持一致，
 * 工程不为此再引一块没被用过的新组件面积。
 */
@Composable
private fun DateAnchorRow(
    anchor: Long,
    onPick: (Long) -> Unit
) {
    val context = LocalContext.current
    val today = remember { StatsAggregator.startOfDay(System.currentTimeMillis()) }
    val label = dateAnchorLabel(anchor, today)

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(
            onClick = {
                val picked = Calendar.getInstance().apply { timeInMillis = anchor }
                DatePickerDialog(
                    context,
                    { _, year, month, dayOfMonth ->
                        onPick(startOfLocalDay(year, month + 1, dayOfMonth))
                    },
                    picked.get(Calendar.YEAR),
                    picked.get(Calendar.MONTH),
                    picked.get(Calendar.DAY_OF_MONTH)
                ).apply {
                    // 未来的专注时长没有意义，别让人选进一个永远空着的日子
                    datePicker.maxDate = System.currentTimeMillis()
                }.show()
            }
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.titleSmall,
                color = TextPrimary
            )
        }
        Spacer(Modifier.weight(1f))
        if (anchor != today) {
            // 选跑偏了要能一键回到今天，否则只能在一堆日期里找回来
            TextButton(onClick = { onPick(today) }) {
                Text(
                    text = stringResource(R.string.stats_date_today),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextSecondary
                )
            }
        }
    }
}

/**
 * 锚点日期的展示文案。
 * 同年内省掉年份，跨年才补上——顶部这一行不该为了极端情况常年占宽度。
 */
@Composable
private fun dateAnchorLabel(anchor: Long, today: Long): String {
    val back = StatsAggregator.daysBetween(anchor, today)
    if (back == 0L) return stringResource(R.string.stats_date_today)
    if (back == 1L) return stringResource(R.string.stats_date_yesterday)

    val date = Calendar.getInstance().apply { timeInMillis = anchor }
    val year = date.get(Calendar.YEAR)
    val month = date.get(Calendar.MONTH) + 1
    val day = date.get(Calendar.DAY_OF_MONTH)
    val todayYear = Calendar.getInstance().apply { timeInMillis = today }.get(Calendar.YEAR)
    return if (year == todayYear) {
        stringResource(R.string.stats_date_month_day, month, day)
    } else {
        stringResource(R.string.stats_date_year_month_day, year, month, day)
    }
}

/** 指定年月日的本地零点。逐字段设值而不是加减毫秒，夏令时切换日也是正确的零点。 */
private fun startOfLocalDay(year: Int, month: Int, day: Int): Long {
    val calendar = Calendar.getInstance()
    calendar.clear()
    calendar.set(year, month - 1, day, 0, 0, 0)
    return calendar.timeInMillis
}

/**
 * 毫秒转「X 小时 Y 分 / Y 分钟」。
 *
 * 文案进 `strings.xml`（`stats_duration_*`）而不是拼接中文字符串：工程规则是界面文案一律资源化，
 * 即使目前只有中文一套，也能保证以后加语种时不用回头改调用点。
 */
@Composable
fun formatDuration(millis: Long): String {
    val totalMinutes = millis / 60000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0L) {
        stringResource(R.string.stats_duration_hours_minutes, hours, minutes)
    } else {
        stringResource(R.string.stats_duration_minutes, minutes)
    }
}
