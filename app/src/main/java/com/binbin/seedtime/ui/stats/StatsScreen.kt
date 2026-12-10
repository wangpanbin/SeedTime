package com.binbin.seedtime.ui.stats

import android.app.DatePickerDialog
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.data.db.SessionEntity
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.goal.GoalRules
import com.binbin.seedtime.domain.goal.GoalProgress
import com.binbin.seedtime.domain.stats.HourSlice
import com.binbin.seedtime.domain.stats.LedgerSummary
import com.binbin.seedtime.domain.stats.StatsAggregator
import com.binbin.seedtime.domain.stats.StatsRange
import com.binbin.seedtime.ui.components.NumberStepper
import com.binbin.seedtime.ui.components.SectionCard
import com.binbin.seedtime.ui.components.StatTile
import com.binbin.seedtime.ui.components.glass.CrescentCup
import com.binbin.seedtime.ui.components.ThinDivider
import com.binbin.seedtime.ui.components.formatMonthDayTime
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.AccentInk
import com.binbin.seedtime.ui.theme.ChartColors
import com.binbin.seedtime.ui.theme.DangerRed
import com.binbin.seedtime.ui.theme.SurfaceHigh
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * 时间账本：日 / 周 / 月总时长、科目占比环、连续打卡、时段分布、目标达成。
 * 数据全部本地聚合，不联网。
 *
 * 「日 / 周 / 月」三档共用同一个**锚点日期**：选中某一天后，切到周就是那天所在周、切到月就是
 * 那天所在月。否则用户选了 3 月 5 日再切「月」，画面会莫名跳回本月，选中就白选了。
 */
@Composable
fun StatsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sessions = remember { ServiceLocator.sessions(context) }
    val settings = remember { ServiceLocator.settings(context) }

    var range by remember { mutableStateOf(StatsRange.DAY) }
    var anchor by remember {
        mutableLongStateOf(StatsAggregator.startOfDay(System.currentTimeMillis()))
    }
    var summary by remember { mutableStateOf<LedgerSummary?>(null) }
    var hourly by remember { mutableStateOf<List<HourSlice>>(emptyList()) }
    var goals by remember { mutableStateOf<GoalRules.Goals?>(null) }
    var chainBrokenAt by remember { mutableIntStateOf(-1) }
    var recordVersion by remember { mutableIntStateOf(0) }
    var renaming by remember { mutableStateOf<SessionEntity?>(null) }
    var showBackfill by remember { mutableStateOf(false) }

    LaunchedEffect(range, anchor, recordVersion) {
        val records = sessions.allRecords()
        val names = HashMap<Long?, String>()
        ServiceLocator.subjects(context).allOnce().forEach { names[it.id] = it.name }
        val now = System.currentTimeMillis()
        val (from, until) = StatsAggregator.rangeFor(range, anchor)
        val inRange = StatsAggregator.filterInRange(records, from, until)
        val threshold = settings.currentCheckinThreshold()
        summary = LedgerSummary(
            totalMillis = StatsAggregator.totalMillis(inRange),
            bySubject = StatsAggregator.bySubject(inRange, names),
            completedCount = inRange.count { it.status == StatsAggregator.STATUS_COMPLETED },
            // 连续打卡是「到今天为止」的语义，必须用真实 now
            streakDays = StatsAggregator.streakDays(records, threshold, now)
        )
        hourly = StatsAggregator.hourlyDistribution(inRange)
        chainBrokenAt = sessions.verifyChain()

        // 目标按自然日 / 周 / 月现算，不存冗余状态
        val (dayGoal, weekGoal, monthGoal) = settings.currentGoals()
        val (dayFrom, dayUntil) = StatsAggregator.dayRange(now)
        val (weekFrom, weekUntil) = StatsAggregator.weekRange(now)
        val (monthFrom, monthUntil) = StatsAggregator.monthRange(now)
        goals = GoalRules.evaluateAll(
            com.binbin.seedtime.domain.goal.FocusQuota(dayGoal, weekGoal, monthGoal),
            dayMillis = StatsAggregator.totalMillis(StatsAggregator.filterInRange(records, dayFrom, dayUntil)),
            weekMillis = StatsAggregator.totalMillis(StatsAggregator.filterInRange(records, weekFrom, weekUntil)),
            monthMillis = StatsAggregator.totalMillis(StatsAggregator.filterInRange(records, monthFrom, monthUntil))
        )
    }

    val recent by sessions.recentEntities(30).collectAsState(initial = emptyList())
    val subjects by ServiceLocator.subjects(context).subjects.collectAsState(initial = emptyList())
    val current = summary

    Column(
        modifier = Modifier
            .fillMaxSize()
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
            // 全站两块「主角卡」之二：账本页的主数字卡允许透彩光
            SectionCard(title = stringResource(R.string.stats_total), glow = true) {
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

            // 时段分布：跟着日 / 周 / 月一起切换
            SectionCard(title = stringResource(R.string.stats_hours_title)) {
                if (hourly.all { it.millis == 0L }) {
                    Text(
                        text = stringResource(R.string.stats_hours_empty),
                        color = TextTertiary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                } else {
                    HourDistribution(slices = hourly)
                    statsPeak(hourly)?.let { peak ->
                        Text(
                            text = stringResource(R.string.stats_hours_peak, peak.hour),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 时长目标：达标如实说达标，没达标如实报差额
        goals?.let { goal ->
            SectionCard(title = stringResource(R.string.stats_goal_title)) {
                GoalRow(
                    label = stringResource(R.string.stats_goal_day),
                    progress = goal.day,
                    // 日目标用双波弯月水杯：周/月继续用文字，免得账本页变成三张图表互抢
                    cup = true
                )
                GoalRow(
                    label = stringResource(R.string.stats_goal_week),
                    progress = goal.week
                )
                GoalRow(
                    label = stringResource(R.string.stats_goal_month),
                    progress = goal.month
                )
            }
            Spacer(Modifier.height(14.dp))
        }

        // 时间轴：最近记录，补录与实时分开标注，可以改名字
        SectionCard(title = stringResource(R.string.stats_recent)) {
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = { showBackfill = true }) {
                    Text(stringResource(R.string.backfill), color = Accent)
                }
            }
            if (recent.isEmpty()) {
                Text(
                    text = stringResource(R.string.stats_empty),
                    color = TextTertiary,
                    style = MaterialTheme.typography.bodyMedium
                )
            } else {
                recent.forEachIndexed { index, record ->
                    if (index > 0) ThinDivider()
                    RecordRow(
                        record = record,
                        subjectName = record.subjectId?.let { id ->
                            subjects.firstOrNull { it.id == id }?.name
                        },
                        onClick = { renaming = record }
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // 账本完整性：哈希链被改库篡改时会在这里露出来。
        // 补录同样会进入链尾，所以「补录后链是绿的」不能当作审计证据（见 docs/data-format.md）。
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

    renaming?.let { record ->
        RenameDialog(
            record = record,
            onDismiss = { renaming = null },
            onSave = { note ->
                scope.launch {
                    sessions.renameRecord(record.id, note)
                    renaming = null
                    recordVersion++
                }
            }
        )
    }

    if (showBackfill) {
        BackfillDialog(
            subjects = subjects.map { it.name to it.id },
            onDismiss = { showBackfill = false },
            onConfirm = { subjectId, dayStart, hour, minutes ->
                scope.launch {
                    sessions.recordBackfill(
                        subjectId = subjectId,
                        startedAt = dayStart + hour * 3_600_000L,
                        actualMillis = minutes * 60_000L
                    )
                    showBackfill = false
                    recordVersion++
                }
            }
        )
    }
}

/** 24 小时分布柱状图。用图表色板的固定强调色，与主题无关。 */
@Composable
private fun HourDistribution(slices: List<HourSlice>) {
    val max = slices.maxOfOrNull { it.millis }?.coerceAtLeast(1L) ?: 1L
    // 图表色板与主题色相无关：换主题时同一张图的颜色不变（spec：与主题无关的固定配色）
    val barColor = ChartColors.first()
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(110.dp)
    ) {
        val barWidth = size.width / (slices.size * 1.6f)
        val gap = (size.width - barWidth * slices.size) / (slices.size - 1).coerceAtLeast(1)
        slices.forEachIndexed { index, slice ->
            val ratio = slice.millis.toFloat() / max.toFloat()
            val height = size.height * ratio
            drawRect(
                color = barColor,
                topLeft = Offset(
                    x = index * (barWidth + gap),
                    y = size.height - height
                ),
                size = Size(barWidth, height)
            )
        }
    }
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text("0", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        Text("12", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
        Text("23", style = MaterialTheme.typography.labelSmall, color = TextTertiary)
    }
}

private fun statsPeak(slices: List<HourSlice>): HourSlice? =
    slices.maxByOrNull { it.millis }?.takeIf { it.millis > 0L }

@Composable
private fun GoalRow(
    label: String,
    progress: GoalProgress,
    cup: Boolean = false
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (cup) {
            CrescentCup(
                // ratio 由 domain 层算好（未设目标时为 0），界面不再重复一遍除法
                progress = progress.ratio,
                modifier = Modifier
                    .size(46.dp)
                    .padding(end = 12.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = TextPrimary)
            Text(
                text = if (progress.quotaMinutes <= 0) {
                    stringResource(R.string.stats_goal_unset)
                } else {
                    stringResource(R.string.stats_goal_value, progress.quotaMinutes) + " · " +
                        formatDuration(progress.actualMillis)
                },
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary
            )
        }
        Text(
            text = when {
                progress.quotaMinutes <= 0 -> "—"
                progress.achieved -> stringResource(R.string.stats_goal_achieved)
                else -> stringResource(
                    R.string.stats_goal_remaining,
                    (progress.remainingMillis / 60_000L).toInt()
                )
            },
            style = MaterialTheme.typography.labelLarge,
            color = if (progress.achieved) Accent else TextSecondary
        )
    }
}

@Composable
@android.annotation.SuppressLint("LocalContextGetResourceValueCall")
private fun RecordRow(
    record: SessionEntity,
    subjectName: String?,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val backfilled = record.source == SessionEntity.SOURCE_BACKFILL
    val duration = durationText(context, record.actualMillis)
    val date = formatMonthDayTime(context, record.startedAt)
    val detail = buildString {
        append(date)
        append(" · ")
        append(duration)
        if (backfilled) {
            append(" · ")
            append(context.getString(R.string.record_source_backfill))
        }
        if (record.pauseCount > 0) {
            append(" · ")
            append(context.getString(R.string.record_pauses, record.pauseCount))
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = record.note?.takeIf { it.isNotBlank() }
                    ?: subjectName
                    ?: stringResource(R.string.stats_subject_uncategorized),
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary
            )
            Text(
                text = detail,
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary
            )
        }
        Text(
            text = stringResource(R.string.record_rename),
            style = MaterialTheme.typography.labelMedium,
            color = TextSecondary
        )
    }
}

@Composable
private fun RenameDialog(
    record: SessionEntity,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var note by remember { mutableStateOf(record.note ?: "") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.record_rename)) },
        text = {
            OutlinedTextField(
                value = note,
                onValueChange = { note = it },
                placeholder = { Text(stringResource(R.string.record_rename_hint)) },
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(note) }) {
                Text(stringResource(R.string.action_save), color = Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = TextSecondary)
            }
        }
    )
}

/** 补录：日期 + 小时 + 时长 + 科目。业务时间在过去，链上按插入顺序排。 */
@Composable
private fun BackfillDialog(
    subjects: List<Pair<String, Long>>,
    onDismiss: () -> Unit,
    onConfirm: (Long?, Long, Int, Int) -> Unit
) {
    val today = StatsAggregator.startOfDay(System.currentTimeMillis())
    var dayOffset by remember { mutableIntStateOf(0) }
    var hour by remember { mutableIntStateOf(20) }
    var minutes by remember { mutableIntStateOf(25) }
    var subjectId by remember { mutableStateOf<Long?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.backfill_title)) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    text = stringResource(R.string.backfill_date),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(
                        stringResource(R.string.backfill_today) to 0,
                        stringResource(R.string.backfill_yesterday) to 1,
                        stringResource(R.string.backfill_day_before) to 2
                    ).forEach { (label, offset) ->
                        FilterChip(
                            selected = dayOffset == offset,
                            onClick = { dayOffset = offset },
                            label = { Text(label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Accent,
                                selectedLabelColor = AccentInk,
                                labelColor = TextSecondary
                            )
                        )
                    }
                }
                NumberStepper(
                    label = stringResource(R.string.backfill_hour),
                    value = hour,
                    range = 0..23,
                    onChange = { hour = it }
                )
                NumberStepper(
                    label = stringResource(R.string.backfill_minutes),
                    value = minutes,
                    range = 5..240,
                    onChange = { minutes = it }
                )
                Text(
                    text = stringResource(R.string.backfill_subject),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = subjectId == null,
                        onClick = { subjectId = null },
                        label = { Text(stringResource(R.string.task_none)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent,
                            selectedLabelColor = AccentInk,
                            labelColor = TextSecondary
                        )
                    )
                    subjects.take(3).forEach { (name, id) ->
                        FilterChip(
                            selected = subjectId == id,
                            onClick = { subjectId = if (subjectId == id) null else id },
                            label = { Text(name) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Accent,
                                selectedLabelColor = AccentInk,
                                labelColor = TextSecondary
                            )
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val dayStart = StatsAggregator.addDays(today, -dayOffset)
                onConfirm(subjectId, dayStart, hour, minutes)
            }) {
                Text(stringResource(R.string.action_save), color = Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = TextSecondary)
            }
        }
    )
}

/**
 * 档位文案映射。`StatsRange` 是领域类型，不能持有界面文案，
 * 所以「日 / 周 / 月」在这里落到 `strings.xml`。
 */
private fun StatsRange.labelRes(): Int = when (this) {
    StatsRange.DAY -> R.string.stats_range_day
    StatsRange.WEEK -> R.string.stats_range_week
    StatsRange.MONTH -> R.string.stats_range_month
}

/**
 * 锚点日期一行：显示「今天 / 昨天 / 3月5日 / 2025年3月5日」，点开平台日历。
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

/** 非 @Composable 场景（字符串拼接里）用的时长文案 */
private fun durationText(context: android.content.Context, millis: Long): String {
    val totalMinutes = millis / 60000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return if (hours > 0L) {
        context.getString(R.string.stats_duration_hours_minutes, hours, minutes)
    } else {
        context.getString(R.string.stats_duration_minutes, minutes)
    }
}
