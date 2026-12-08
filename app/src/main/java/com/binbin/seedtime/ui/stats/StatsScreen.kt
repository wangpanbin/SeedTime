package com.binbin.seedtime.ui.stats

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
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
import com.binbin.seedtime.ui.theme.GrowthGreen
import com.binbin.seedtime.ui.theme.GrowthGreenInk
import com.binbin.seedtime.ui.theme.NightBg
import com.binbin.seedtime.ui.theme.NightSurfaceHigh
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary

/**
 * 时间账本：日 / 周 / 月总时长、科目占比、连续打卡。
 * 数据全部本地聚合，不联网。
 */
@Composable
fun StatsScreen() {
    val context = LocalContext.current
    var range by remember { mutableStateOf(StatsRange.DAY) }
    var summary by remember { mutableStateOf<LedgerSummary?>(null) }
    var chainBrokenAt by remember { mutableStateOf(-1) }

    LaunchedEffect(range) {
        val sessions = ServiceLocator.sessions(context)
        val records = sessions.allRecords()
        val names = HashMap<Long?, String>()
        ServiceLocator.subjects(context).allOnce().forEach { names[it.id] = it.name }
        val now = System.currentTimeMillis()
        val (from, until) = StatsAggregator.rangeFor(range, now)
        val inRange = StatsAggregator.filterInRange(records, from, until)
        val threshold = ServiceLocator.settings(context).currentCheckinThreshold()
        summary = LedgerSummary(
            totalMillis = StatsAggregator.totalMillis(inRange),
            bySubject = StatsAggregator.bySubject(inRange, names),
            completedCount = inRange.count { it.status == StatsAggregator.STATUS_COMPLETED },
            streakDays = StatsAggregator.streakDays(records, threshold, now)
        )
        chainBrokenAt = sessions.verifyChain()
    }

    val current = summary

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NightBg)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 32.dp)
    ) {
        Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            StatsRange.entries.forEach { item ->
                FilterChip(
                    selected = range == item,
                    onClick = { range = item },
                    label = { Text(item.label) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = GrowthGreen,
                        selectedLabelColor = GrowthGreenInk,
                        labelColor = TextSecondary
                    )
                )
            }
        }

        Spacer(Modifier.height(16.dp))

        if (current == null || (current.totalMillis == 0L && current.completedCount == 0)) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 80.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.stats_empty),
                    color = TextTertiary,
                    textAlign = TextAlign.Center
                )
            }
            return@Column
        }

        SectionCard(title = stringResource(R.string.stats_total)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
            ) {
                StatTile(
                    label = stringResource(R.string.stats_total),
                    value = formatDuration(current.totalMillis),
                    modifier = Modifier.weight(1f),
                    accent = true
                )
                StatTile(
                    label = stringResource(R.string.stats_streak),
                    value = current.streakDays.toString() + " " + stringResource(R.string.stats_days_unit),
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
                current.bySubject.forEach { slice ->
                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = slice.subjectName,
                                color = TextPrimary,
                                style = MaterialTheme.typography.bodyLarge
                            )
                            Text(
                                text = formatDuration(slice.millis),
                                color = TextSecondary,
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .background(NightSurfaceHigh, RoundedCornerShape(3.dp))
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(slice.ratio.coerceIn(0f, 1f))
                                    .height(6.dp)
                                    .background(GrowthGreen, RoundedCornerShape(3.dp))
                            )
                        }
                    }
                }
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
            color = if (chainBrokenAt >= 0) {
                com.binbin.seedtime.ui.theme.DangerRed
            } else {
                TextTertiary
            },
            style = MaterialTheme.typography.bodySmall
        )
    }
}

/** 毫秒转「X 小时 Y 分 / Y 分钟」 */
fun formatDuration(millis: Long): String {
    val totalMinutes = millis / 60000L
    val hours = totalMinutes / 60L
    val minutes = totalMinutes % 60L
    return when {
        hours > 0L -> hours.toString() + " 小时 " + minutes.toString() + " 分"
        minutes > 0L -> minutes.toString() + " 分钟"
        else -> "0 分钟"
    }
}
