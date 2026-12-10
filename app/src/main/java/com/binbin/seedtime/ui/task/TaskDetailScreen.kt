package com.binbin.seedtime.ui.task

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.task.TaskStatus
import com.binbin.seedtime.ui.components.formatClock
import com.binbin.seedtime.ui.components.glass.CompletedStamp
import com.binbin.seedtime.ui.components.glass.GlassContainer
import com.binbin.seedtime.ui.components.glass.glassSkin
import com.binbin.seedtime.ui.motion.EmphasisEasing
import com.binbin.seedtime.ui.motion.MotionSpec
import com.binbin.seedtime.ui.nav.sharedCard
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import kotlinx.coroutines.launch

/**
 * 只读任务详情页：共享元素转场的落点。
 *
 * ## 为什么是「只读」
 *
 * 编辑表单仍然是 `TaskEditorDialog`（一个对话框），本页不接管编辑。把表单整页化会让
 * 「改个截止日」变成一次页面跳转，得不偿失。所以这里是**看**的地方，编辑按钮把请求交回任务页。
 *
 * ## 零重影是怎么做到的
 *
 * 1. 共享元素只包**卡面骨架**（`glassSkin`），不含任何文字；
 * 2. 列表侧的旧文字在 [MotionSpec.OLD_TEXT_HIDE_END_MS] 内隐去（由任务行自己排期）；
 * 3. 本页文字从 [MotionSpec.NEW_CONTENT_IN_START_MS] 才开始浮现，
 *    在 [MotionSpec.NEW_CONTENT_IN_END_MS] 完成——三段互不重叠，任何一帧都不会有两层文字同时半透明。
 */
@Composable
fun TaskDetailScreen(
    taskId: Long,
    onBack: () -> Unit,
    onEdit: (Long) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { ServiceLocator.tasks(context) }

    val tasks by repo.tasks.collectAsState(initial = emptyList())
    val subtasks by repo.subtasks.collectAsState(initial = emptyList())
    val projects by repo.projects.collectAsState(initial = emptyList())
    val subjects by ServiceLocator.subjects(context).subjects.collectAsState(initial = emptyList())

    val task = tasks.firstOrNull { it.id == taskId }

    // 文字浮现排期：进入晚 100ms、出 60ms。进出用不同 spec，回退时不拖泥带水。
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    val textAlpha by animateFloatAsState(
        targetValue = if (visible) 1f else 0f,
        animationSpec = if (visible) {
            tween(
                durationMillis = MotionSpec.NEW_CONTENT_IN_END_MS - MotionSpec.NEW_CONTENT_IN_START_MS,
                delayMillis = MotionSpec.NEW_CONTENT_IN_START_MS,
                easing = EmphasisEasing
            )
        } else {
            tween(durationMillis = MotionSpec.OLD_TEXT_HIDE_END_MS, easing = EmphasisEasing)
        },
        label = "detailTextAlpha"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 8.dp, bottom = 32.dp)
    ) {
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.action_back), color = TextSecondary)
        }

        if (task == null) {
            // 任务被删掉（或从通知进入时数据尚未就绪）时不留白屏，直接说明情况
            Spacer(Modifier.height(24.dp))
            Text(stringResource(R.string.task_empty), color = TextTertiary)
            return@Column
        }

        val done = TaskStatus.from(task.status) == TaskStatus.DONE
        val projectName = projects.firstOrNull { it.id == task.projectId }?.name
        val subjectName = subjects.firstOrNull { it.id == task.subjectId }?.name
        val meta = listOfNotNull(projectName, subjectName).joinToString(" · ")

        // 头部：骨架在共享层里，文字在共享层外（见类注释）
        Box(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .sharedCard(taskCardKey(taskId))
                    .glassSkin(radius = 26.dp)
            )
            Column(
                modifier = Modifier
                    .padding(horizontal = 26.dp, vertical = 22.dp)
                    .graphicsLayer { alpha = textAlpha }
            ) {
                Text(
                    text = task.title,
                    style = MaterialTheme.typography.headlineSmall,
                    color = TextPrimary
                )
                if (meta.isNotEmpty()) {
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextSecondary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                val completedAt = task.completedAt
                if (done && completedAt != null) {
                    CompletedStamp(
                        time = stringResource(
                            R.string.task_completed_at,
                            formatClock(context, completedAt)
                        ),
                        modifier = Modifier.padding(top = 8.dp)
                    )
                }
                TaskUi.dueLabel(context, task.dueAt)?.let { due ->
                    Text(
                        text = due,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
                if (task.plannedPomodoros > 1) {
                    Text(
                        text = stringResource(R.string.task_pomodoros, task.plannedPomodoros),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextTertiary,
                        modifier = Modifier.padding(top = 6.dp)
                    )
                }
            }
        }

        val mine = subtasks.filter { it.taskId == task.id }
        if (mine.isNotEmpty()) {
            Spacer(Modifier.height(14.dp))
            GlassContainer(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = stringResource(R.string.task_subtask),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary,
                    modifier = Modifier.graphicsLayer { alpha = textAlpha }
                )
                mine.forEach { sub ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .graphicsLayer { alpha = textAlpha },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (sub.done) "·" else "○",
                            color = if (sub.done) Accent else TextTertiary,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            text = sub.title,
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (sub.done) TextTertiary else TextPrimary
                        )
                    }
                }
            }
        }

        if (task.note.isNotBlank()) {
            Spacer(Modifier.height(14.dp))
            GlassContainer(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = task.note,
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextSecondary,
                    modifier = Modifier.graphicsLayer { alpha = textAlpha }
                )
            }
        }

        Spacer(Modifier.height(18.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = textAlpha },
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (!done && !task.isTemplate) {
                TextButton(
                    onClick = {
                        scope.launch { TaskUi.startFocusForTask(context, task, subjectName) }
                    }
                ) {
                    Text(stringResource(R.string.task_start_focus), color = Accent)
                }
            }
            TextButton(onClick = { onEdit(task.id) }) {
                Text(stringResource(R.string.action_edit), color = Accent)
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

/** 共享元素 key：列表行与本页必须拼出同一个字符串 */
fun taskCardKey(taskId: Long): String = "task-card-$taskId"
