package com.binbin.seedtime.ui.dday

import android.app.DatePickerDialog
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.data.db.DdayEntity
import com.binbin.seedtime.data.repo.DdayRepository
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.dday.DdayKind
import com.binbin.seedtime.ui.theme.DangerRed
import com.binbin.seedtime.ui.theme.InfoBlue
import com.binbin.seedtime.ui.theme.Bg
import com.binbin.seedtime.ui.theme.Outline
import com.binbin.seedtime.ui.theme.Surface
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import com.binbin.seedtime.ui.theme.WarnAmber
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * D-Day 倒计时页。最多 3 个目标，超限由仓库返回 false，界面必须提示而不是静默丢弃。
 *
 * 文案全部来自既有 string resource，本文件没有直写中文文案。
 */
@Composable
fun DdayScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) { ServiceLocator.ddays(context) }
    val ddays by repository.ddays.collectAsState(initial = emptyList())

    var deleteTarget by remember { mutableStateOf<DdayEntity?>(null) }
    var pendingDelete by remember { mutableStateOf<DdayEntity?>(null) }
    var pendingAdd by remember { mutableStateOf<DdayDraft?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var limitHit by remember { mutableStateOf(false) }

    BackHandler(onBack = onBack)

    LaunchedEffect(pendingDelete) {
        val target = pendingDelete ?: return@LaunchedEffect
        repository.delete(target.id)
        pendingDelete = null
    }

    LaunchedEffect(pendingAdd) {
        val draft = pendingAdd ?: return@LaunchedEffect
        // 仓库超限会返回 false，这时必须把上限告诉用户
        val added = repository.add(draft.title, draft.date, draft.kind)
        if (!added) limitHit = true
        pendingAdd = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        PageHeader(
            title = stringResource(R.string.dday_manage),
            onBack = onBack
        )
        HorizontalDivider(color = Outline)

        if (ddays.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.dday_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextTertiary
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(items = ddays, key = { it.id }) { dday ->
                    DdayRow(
                        dday = dday,
                        onDelete = { deleteTarget = dday }
                    )
                    HorizontalDivider(color = Outline)
                }
            }
        }

        if (limitHit || ddays.size >= DdayRepository.MAX_EVENTS) {
            Text(
                text = stringResource(R.string.dday_limit),
                style = MaterialTheme.typography.labelSmall,
                color = WarnAmber,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
        }

        Button(
            onClick = { showAddDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(text = stringResource(R.string.dday_add))
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = Surface,
            title = {
                Text(
                    text = stringResource(R.string.dday_delete_confirm, target.title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDelete = target
                        deleteTarget = null
                    }
                ) {
                    Text(text = stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) {
                    Text(text = stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showAddDialog) {
        AddDdayDialog(
            onDismiss = { showAddDialog = false },
            onConfirm = { title, date, kind ->
                pendingAdd = DdayDraft(title = title, date = date, kind = kind)
                showAddDialog = false
            }
        )
    }
}

/**
 * 单个目标：名称 + 类型 + 剩余天数 + 删除。
 */
@Composable
private fun DdayRow(
    dday: DdayEntity,
    onDelete: () -> Unit
) {
    val daysLeft: Long = daysUntilToday(dday.date)
    val countdownText: String = when {
        daysLeft == 0L -> stringResource(R.string.home_dday_today)
        daysLeft < 0L -> stringResource(R.string.dday_overdue)
        else -> stringResource(R.string.dday_left, daysLeft.toInt())
    }
    val countdownColor: Color = when {
        daysLeft == 0L -> TextSecondary
        daysLeft < 0L -> DangerRed
        else -> InfoBlue
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = dday.title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Spacer(modifier = Modifier.height(4.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = stringResource(kindLabelRes(DdayKind.from(dday.kind))),
                    style = MaterialTheme.typography.labelSmall,
                    color = kindColor(DdayKind.from(dday.kind))
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = countdownText,
                    style = MaterialTheme.typography.labelSmall,
                    color = countdownColor
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = formatDate(dday.date),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextTertiary
                )
            }
        }
        TextButton(
            onClick = onDelete,
            colors = ButtonDefaults.textButtonColors(contentColor = DangerRed)
        ) {
            Text(text = stringResource(R.string.action_delete))
        }
    }
}

/**
 * 新增目标对话框：名称 + 日期 + 类型。
 * 日期用平台 DatePickerDialog，选中结果从 listener 回调拿（对话框本身不返回结果）。
 */
@Composable
private fun AddDdayDialog(
    onDismiss: () -> Unit,
    onConfirm: (String, Long, DdayKind) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf("") }
    var dateMillis by remember { mutableLongStateOf(startOfDay(System.currentTimeMillis())) }
    var kind by remember { mutableStateOf(DdayKind.DEFAULT) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface,
        title = {
            Text(
                text = stringResource(R.string.dday_add),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.dday_name)) }
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.dday_date),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(4.dp))
                TextButton(
                    onClick = {
                        val picked = Calendar.getInstance()
                        picked.timeInMillis = dateMillis
                        DatePickerDialog(
                            context,
                            { _, year, month, dayOfMonth ->
                                dateMillis = startOfDay(year, month + 1, dayOfMonth)
                            },
                            picked.get(Calendar.YEAR),
                            picked.get(Calendar.MONTH),
                            picked.get(Calendar.DAY_OF_MONTH)
                        ).show()
                    }
                ) {
                    Text(
                        text = formatDate(dateMillis),
                        style = MaterialTheme.typography.titleMedium,
                        color = TextPrimary
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.dday_kind),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row {
                    DdayKind.entries.forEach { item ->
                        FilterChip(
                            selected = kind == item,
                            onClick = { kind = item },
                            label = {
                                Text(
                                    text = stringResource(kindLabelRes(item)),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            },
                            modifier = Modifier.padding(end = 8.dp)
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(title.trim(), dateMillis, kind) },
                enabled = title.isNotBlank()
            ) {
                Text(text = stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(text = stringResource(R.string.action_cancel))
            }
        }
    )
}

/**
 * 顶部一行：标题 + 返回。
 */
@Composable
private fun PageHeader(
    title: String,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onBack) {
            Text(text = stringResource(R.string.action_back))
        }
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary
        )
    }
}

/**
 * 待新增的目标内容。做成不可变数据类，才能作为 LaunchedEffect 的 key。
 */
private data class DdayDraft(
    val title: String,
    val date: Long,
    val kind: DdayKind
)

/** 类型标签的文案。领域层只给枚举，展示名在 strings.xml。 */
@StringRes
private fun kindLabelRes(kind: DdayKind): Int = when (kind) {
    DdayKind.POSTGRAD -> R.string.dday_kind_postgrad
    DdayKind.CET -> R.string.dday_kind_cet
    DdayKind.FINAL -> R.string.dday_kind_final
}

/**
 * 类型标签的颜色。只用既有语义色，不新增色系。
 * 颜色现在跟着主题走，所以必须标 @Composable（只能在组合期取色）。
 */
@Composable
private fun kindColor(kind: DdayKind): Color = when (kind) {
    DdayKind.POSTGRAD -> WarnAmber
    DdayKind.CET -> InfoBlue
    else -> TextSecondary
}

/**
 * 距离今天还有几天（正数=将来，0=今天，负数=已过期）。
 * 用民用日期算法换算天数，避开夏令时造成的 23/25 小时误差。
 */
private fun daysUntilToday(target: Long): Long {
    val today = Calendar.getInstance()
    val targetCalendar = Calendar.getInstance()
    targetCalendar.timeInMillis = target
    return epochDay(targetCalendar) - epochDay(today)
}

/**
 * 把日历换算成「距 1970-01-01 的天数」，只取年月日，忽略时分秒与时区偏移。
 */
private fun epochDay(calendar: Calendar): Long {
    val year: Int = calendar.get(Calendar.YEAR)
    val month: Int = calendar.get(Calendar.MONTH) + 1
    val day: Int = calendar.get(Calendar.DAY_OF_MONTH)
    val shifted: Int = if (month <= 2) year - 1 else year
    val era: Long = (if (shifted >= 0) shifted else shifted - 399).toLong() / 400L
    val yearOfEra: Long = (shifted - era * 400L).toLong()
    val dayOfYear: Long = ((153L * (if (month > 2) month - 3 else month + 9) + 2L) / 5L + day - 1L)
    val dayOfEra: Long = yearOfEra * 365L + yearOfEra / 4L - yearOfEra / 100L + dayOfYear
    return era * 146097L + dayOfEra - 719468L
}

/**
 * 把时间戳落到当天 00:00:00，保证日期比较与展示都只看「哪一天」。
 */
private fun startOfDay(millis: Long): Long {
    val calendar = Calendar.getInstance()
    calendar.timeInMillis = millis
    calendar.set(Calendar.HOUR_OF_DAY, 0)
    calendar.set(Calendar.MINUTE, 0)
    calendar.set(Calendar.SECOND, 0)
    calendar.set(Calendar.MILLISECOND, 0)
    return calendar.timeInMillis
}

/**
 * 把时间戳落到指定年月日的 00:00:00。
 */
private fun startOfDay(year: Int, month: Int, day: Int): Long {
    val calendar = Calendar.getInstance()
    calendar.clear()
    calendar.set(year, month - 1, day, 0, 0, 0)
    return calendar.timeInMillis
}

/**
 * 日期展示格式。
 */
private fun formatDate(millis: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(millis))
