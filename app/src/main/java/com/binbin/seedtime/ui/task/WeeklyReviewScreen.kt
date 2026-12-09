package com.binbin.seedtime.ui.task

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.review.WeeklyReviewReport
import com.binbin.seedtime.domain.review.WeeklyReviewRules
import com.binbin.seedtime.domain.review.WeeklyReviewSummary
import com.binbin.seedtime.ui.components.PageHeader
import com.binbin.seedtime.ui.components.SectionCard
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.Bg
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 每周回顾：自动汇总 + 结构化小结 + 可导出的 Markdown 报告。
 *
 * 数据只在本机：汇总从任务表与账本现算，报告由用户自己选目录写文件，
 * 不经过任何服务器。
 */
@Composable
@android.annotation.SuppressLint("LocalContextGetResourceValueCall")
fun WeeklyReviewScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { ServiceLocator.reviews(context) }
    val saved by repo.reviews.collectAsState(initial = emptyList())

    val currentWeek = remember { WeeklyReviewRules.weekStart(System.currentTimeMillis()) }
    var weekStart by remember { mutableStateOf(currentWeek) }
    var summary by remember { mutableStateOf<WeeklyReviewSummary?>(null) }
    var wins by remember { mutableStateOf("") }
    var blockers by remember { mutableStateOf("") }
    var nextSteps by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var toast by remember { mutableStateOf<String?>(null) }

    // 切换周（或刚进来）时重新取汇总与已写的小结
    LaunchedEffect(weekStart) {
        summary = repo.summaryFor(weekStart)
        val answers = repo.answersFor(weekStart)
        wins = answers.wins
        blockers = answers.blockers
        nextSteps = answers.nextSteps
        note = answers.note
    }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/markdown")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val markdown = repo.markdownFor(weekStart)
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use {
                        it.write(markdown.toByteArray(Charsets.UTF_8))
                    } != null
                }.getOrDefault(false)
            }
            toast = context.getString(
                if (ok) R.string.review_export_done else R.string.review_export_failed
            )
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
    ) {
        PageHeader(title = stringResource(R.string.task_review), onBack = onBack)

        val data = summary
        if (data != null) {
            SectionCard(title = weekLabel(weekStart)) {
                Text(
                    text = stringResource(R.string.review_completed, data.completedTitles.size),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                if (data.completedTitles.isEmpty()) {
                    Text(stringResource(R.string.review_none), color = TextTertiary)
                } else {
                    data.completedTitles.forEach {
                        Text("· $it", style = MaterialTheme.typography.bodyMedium, color = TextSecondary)
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.review_stalled, data.stalled.size),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                if (data.stalled.isEmpty()) {
                    Text(stringResource(R.string.review_none), color = TextTertiary)
                } else {
                    data.stalled.forEach {
                        Text(
                            text = stringResource(R.string.review_stalled_item, it.title, it.idleDays),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.review_focus),
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                Text(
                    text = stringResource(
                        R.string.review_focus_total,
                        (data.focusTotalMillis / 60_000L).toInt()
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                Text(
                    text = stringResource(R.string.review_active_days, data.activeDays),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary
                )
                data.bestDayStart?.let { best ->
                    Text(
                        text = stringResource(
                            R.string.review_best_day,
                            dayLabel(best),
                            (data.bestDayMillis / 60_000L).toInt()
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        SectionCard(title = stringResource(R.string.review_answers)) {
            AnswerField(stringResource(R.string.review_answers_wins), wins) { wins = it }
            AnswerField(stringResource(R.string.review_answers_blockers), blockers) { blockers = it }
            AnswerField(stringResource(R.string.review_answers_next), nextSteps) { nextSteps = it }
            AnswerField(stringResource(R.string.review_answers_note), note) { note = it }
            Row(modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = {
                    scope.launch {
                        repo.saveAnswers(
                            weekStart,
                            WeeklyReviewReport.Answers(wins, blockers, nextSteps, note)
                        )
                        toast = context.getString(R.string.review_saved)
                    }
                }) {
                    Text(stringResource(R.string.action_save), color = Accent)
                }
                TextButton(onClick = {
                    exportLauncher.launch(fileName(weekStart))
                }) {
                    Text(stringResource(R.string.review_export), color = Accent)
                }
            }
            toast?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = Accent)
            }
        }

        if (saved.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SectionCard(title = stringResource(R.string.review_history)) {
                saved.forEach { row ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { weekStart = row.weekStart }
                            .padding(vertical = 8.dp)
                    ) {
                        Text(
                            text = weekLabel(row.weekStart),
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (row.weekStart == weekStart) Accent else TextPrimary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AnswerField(label: String, value: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        minLines = 2
    )
}

private fun weekLabel(weekStart: Long): String {
    val end = WeeklyReviewRules.addDays(weekStart, 6)
    val fmt = SimpleDateFormat("M月d日", Locale.CHINA)
    return fmt.format(Date(weekStart)) + " ~ " + fmt.format(Date(end))
}

private fun dayLabel(millis: Long): String =
    SimpleDateFormat("M月d日", Locale.CHINA).format(Date(millis))

private fun fileName(weekStart: Long): String =
    "seedtime-review-" + SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date(weekStart)) + ".md"
