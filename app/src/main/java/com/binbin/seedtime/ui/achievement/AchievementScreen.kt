package com.binbin.seedtime.ui.achievement

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.data.db.AchievementEntity
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.achieve.AchievementRule
import com.binbin.seedtime.domain.achieve.AchievementRules
import com.binbin.seedtime.service.achievement.AchievementSync
import com.binbin.seedtime.ui.components.PageHeader
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.Bg
import com.binbin.seedtime.ui.theme.Outline
import com.binbin.seedtime.ui.theme.SurfaceHigh
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import com.binbin.seedtime.util.AchievementText

/**
 * 成就页（Plan V4）。
 *
 * 只展示结论：标题 + 一句条件 + 进度条。已解锁用唯一的强调色「生长绿」，
 * 未解锁保持中性灰——全页只有一处彩色，避免变成徽章墙。
 */
@Composable
fun AchievementScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember { ServiceLocator.achievements(context) }
    val rows by repository.achievements.collectAsState(initial = emptyList())

    BackHandler(onBack = onBack)

    // 进入页面时按当前账本刷新一次进度：解锁判定与展示用同一套输入
    LaunchedEffect(Unit) {
        AchievementSync.snapshot(context)
    }

    val byCode: Map<String, AchievementEntity> = rows.associateBy { it.code }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        PageHeader(title = stringResource(R.string.achievement_title), onBack = onBack)
        HorizontalDivider(color = Outline)

        LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
            items(items = AchievementRules.ALL, key = { it.code }) { rule ->
                val row = byCode[rule.code]
                AchievementRow(rule = rule, row = row)
                HorizontalDivider(color = Outline)
            }
        }
    }
}

@Composable
private fun AchievementRow(rule: AchievementRule, row: AchievementEntity?) {
    val unlocked = row?.unlockedAt != null
    val progress = (row?.progress ?: 0).coerceIn(0, rule.target)
    val ratio = if (rule.target <= 0) 0f else progress.toFloat() / rule.target.toFloat()
    // 标题/描述不在领域层：按 code 从 strings.xml 取
    val title = stringResource(AchievementText.titleRes(rule.code))
    val description = stringResource(AchievementText.descriptionRes(rule.code))

    Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = if (unlocked) Accent else TextPrimary
            )
            Text(
                text = if (unlocked) {
                    stringResource(R.string.achievement_unlocked)
                } else {
                    stringResource(R.string.achievement_progress, progress, rule.target)
                },
                style = MaterialTheme.typography.labelLarge,
                color = if (unlocked) Accent else TextTertiary
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = TextSecondary
        )
        Spacer(Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .background(SurfaceHigh, RoundedCornerShape(3.dp))
        ) {
            if (ratio > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(ratio.coerceIn(0f, 1f))
                        .height(6.dp)
                        .background(
                            if (unlocked) Accent else TextTertiary,
                            RoundedCornerShape(3.dp)
                        )
                )
            }
        }
    }
}
