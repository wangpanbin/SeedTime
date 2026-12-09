package com.binbin.seedtime.ui.task

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.data.db.ProjectEntity
import com.binbin.seedtime.data.db.SubjectEntity
import com.binbin.seedtime.data.db.SubtaskEntity
import com.binbin.seedtime.data.db.TaskEntity
import com.binbin.seedtime.domain.stats.StatsAggregator
import com.binbin.seedtime.domain.task.RepeatRule
import com.binbin.seedtime.ui.components.NumberStepper
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.AccentInk
import com.binbin.seedtime.ui.theme.DangerRed
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary

/** 编辑结果。新建与修改共用一份草稿，避免两套入口各写一遍保存逻辑。 */
data class TaskDraft(
    val title: String,
    val note: String,
    val projectId: Long?,
    val subjectId: Long?,
    val pomodoros: Int,
    val dueAt: Long?,
    val repeatDaily: Boolean
)

/**
 * 任务编辑对话框：标题、备注、项目、科目、预计番茄数、截止日、重复、子任务。
 *
 * 子任务只在已存在的任务上可编辑（新建时先保存，再打开加子任务），
 * 这样「插入任务」与「插入子任务」不会在同一个事务里互相依赖。
 */
@Composable
fun TaskEditorDialog(
    task: TaskEntity?,
    projects: List<ProjectEntity>,
    subjects: List<SubjectEntity>,
    subtasks: List<SubtaskEntity>,
    onDismiss: () -> Unit,
    onSave: (TaskDraft) -> Unit,
    onDelete: (() -> Unit)?,
    onAddSubtask: (String) -> Unit,
    onToggleSubtask: (SubtaskEntity, Boolean) -> Unit,
    onDeleteSubtask: (SubtaskEntity) -> Unit,
    onStartFocus: (() -> Unit)?
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(task?.title ?: "") }
    var note by remember { mutableStateOf(task?.note ?: "") }
    var projectId by remember { mutableStateOf(task?.projectId) }
    var subjectId by remember { mutableStateOf(task?.subjectId) }
    var pomodoros by remember { mutableStateOf(task?.plannedPomodoros ?: 1) }
    var dueAt by remember { mutableStateOf(task?.dueAt) }
    var repeatDaily by remember {
        mutableStateOf(task != null && RepeatRule.from(task.repeatRule) == RepeatRule.DAILY)
    }
    var newSubtask by remember { mutableStateOf("") }

    val today = StatsAggregator.startOfDay(System.currentTimeMillis())
    val draft = TaskDraft(
        title = title.trim(),
        note = note,
        projectId = projectId,
        subjectId = subjectId,
        pomodoros = pomodoros,
        dueAt = dueAt,
        repeatDaily = repeatDaily
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                stringResource(if (task == null) R.string.task_new else R.string.task_edit),
                color = TextPrimary
            )
        },
        text = {
            Column(
                modifier = Modifier
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.task_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = note,
                    onValueChange = { note = it },
                    label = { Text(stringResource(R.string.task_note)) },
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.task_project),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Chip(
                        label = stringResource(R.string.task_none),
                        selected = projectId == null,
                        onClick = { projectId = null }
                    )
                    projects.filter { it.status == "ACTIVE" }.take(4).forEach { project ->
                        Chip(
                            label = project.name,
                            selected = projectId == project.id,
                            onClick = { projectId = if (projectId == project.id) null else project.id }
                        )
                    }
                }

                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.task_subject),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Chip(
                        label = stringResource(R.string.task_none),
                        selected = subjectId == null,
                        onClick = { subjectId = null }
                    )
                    subjects.take(4).forEach { subject ->
                        Chip(
                            label = subject.name,
                            selected = subjectId == subject.id,
                            onClick = { subjectId = if (subjectId == subject.id) null else subject.id }
                        )
                    }
                }

                NumberStepper(
                    label = stringResource(R.string.task_pomodoros_label),
                    value = pomodoros,
                    range = 1..12,
                    onChange = { pomodoros = it }
                )

                Spacer(Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.task_due),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                ) {
                    Chip(
                        label = stringResource(R.string.task_due_today),
                        selected = dueAt != null && StatsAggregator.daysBetween(today, dueAt!!) == 0L,
                        onClick = { dueAt = StatsAggregator.nextDay(today) - 1 }
                    )
                    Chip(
                        label = stringResource(R.string.task_due_tomorrow),
                        selected = dueAt != null &&
                            StatsAggregator.daysBetween(today, dueAt!!) == 1L,
                        onClick = { dueAt = StatsAggregator.addDays(today, 2) - 1 }
                    )
                    Chip(
                        label = stringResource(R.string.task_due_clear),
                        selected = dueAt == null,
                        onClick = { dueAt = null }
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.task_repeat_daily),
                            style = MaterialTheme.typography.bodyLarge,
                            color = TextPrimary
                        )
                        Text(
                            text = stringResource(R.string.task_repeat_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextTertiary
                        )
                    }
                    Switch(checked = repeatDaily, onCheckedChange = { repeatDaily = it })
                }

                // 子任务：只有已存在的任务才有 id 可挂
                if (task != null && !task.isTemplate) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.task_subtask),
                        style = MaterialTheme.typography.labelLarge,
                        color = TextSecondary
                    )
                    subtasks.forEach { subtask ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Checkbox(
                                checked = subtask.done,
                                onCheckedChange = { onToggleSubtask(subtask, it) },
                                colors = CheckboxDefaults.colors(checkedColor = Accent)
                            )
                            Text(
                                text = subtask.title,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (subtask.done) TextTertiary else TextPrimary
                            )
                            TextButton(onClick = { onDeleteSubtask(subtask) }) {
                                Text("×", color = TextSecondary)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = newSubtask,
                            onValueChange = { newSubtask = it },
                            placeholder = { Text(stringResource(R.string.task_subtask_add_hint)) },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = {
                            val value = newSubtask.trim()
                            if (value.isNotEmpty()) {
                                onAddSubtask(value)
                                newSubtask = ""
                            }
                        }) {
                            Text(stringResource(R.string.task_add), color = Accent)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = draft.title.isNotEmpty(),
                onClick = { onSave(draft) }
            ) {
                Text(stringResource(R.string.action_save), color = Accent)
            }
        },
        dismissButton = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.task_delete), color = DangerRed)
                    }
                }
                if (onStartFocus != null) {
                    TextButton(onClick = onStartFocus) {
                        Text(stringResource(R.string.task_start_focus), color = AccentInk)
                    }
                }
                TextButton(onClick = onDismiss) {
                    Text(stringResource(R.string.action_cancel), color = TextSecondary)
                }
            }
        }
    )
}

@Composable
private fun Chip(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = Accent,
            selectedLabelColor = AccentInk,
            labelColor = TextSecondary
        )
    )
}
