package com.binbin.seedtime.ui.task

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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.data.db.ProjectEntity
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.task.ProjectStatus
import com.binbin.seedtime.domain.task.SubtaskProgress
import com.binbin.seedtime.domain.task.TaskStatus
import com.binbin.seedtime.ui.components.PageHeader
import com.binbin.seedtime.ui.components.SectionCard
import com.binbin.seedtime.ui.components.ThinDivider
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.Bg
import com.binbin.seedtime.ui.theme.DangerRed
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import kotlinx.coroutines.launch

/**
 * 项目：需要多个任务才能达成的成果。
 *
 * 进度按「已完成子任务 / 总子任务」显示；没有子任务时退回任务条数进度。
 * 归档与完成后从日常清单里收起，但任务本身都还在。
 */
@Composable
fun ProjectsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { ServiceLocator.tasks(context) }
    val projects by repo.projects.collectAsState(initial = emptyList())
    val tasks by repo.tasks.collectAsState(initial = emptyList())
    val subtasks by repo.subtasks.collectAsState(initial = emptyList())

    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<ProjectEntity?>(null) }
    var deleting by remember { mutableStateOf<ProjectEntity?>(null) }

    fun progressOf(projectId: Long): SubtaskProgress {
        val projectTasks = tasks.filter { it.projectId == projectId && !it.isTemplate }
        val subIds = projectTasks.map { it.id }.toSet()
        val subList = subtasks.filter { it.taskId in subIds }
        return if (subList.isEmpty()) {
            SubtaskProgress(
                total = projectTasks.size,
                done = projectTasks.count { TaskStatus.from(it.status) == TaskStatus.DONE }
            )
        } else {
            SubtaskProgress(total = subList.size, done = subList.count { it.done })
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
        PageHeader(title = stringResource(R.string.task_projects), onBack = onBack)

        val active = projects.filter { ProjectStatus.from(it.status).visibleInDailyList }
        val hidden = projects.filterNot { ProjectStatus.from(it.status).visibleInDailyList }

        if (projects.isEmpty()) {
            Text(
                text = stringResource(R.string.project_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = TextTertiary,
                modifier = Modifier.padding(vertical = 24.dp)
            )
        } else {
            SectionCard(title = stringResource(R.string.project_active)) {
                active.forEachIndexed { index, project ->
                    if (index > 0) ThinDivider()
                    ProjectRow(
                        project = project,
                        progress = progressOf(project.id),
                        onClick = { editing = project }
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        TextButton(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.project_new), color = Accent)
        }

        if (hidden.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            SectionCard(title = stringResource(R.string.project_archived)) {
                hidden.forEachIndexed { index, project ->
                    if (index > 0) ThinDivider()
                    ProjectRow(
                        project = project,
                        progress = progressOf(project.id),
                        onClick = { editing = project }
                    )
                }
            }
        }
    }

    if (creating) {
        ProjectNameDialog(
            initial = "",
            onDismiss = { creating = false },
            onConfirm = { name ->
                scope.launch {
                    repo.addProject(name)
                    creating = false
                }
            }
        )
    }

    editing?.let { project ->
        val status = ProjectStatus.from(project.status)
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(project.name, color = TextPrimary) },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.project_progress, progressOf(project.id).done, progressOf(project.id).total),
                        color = TextSecondary
                    )
                    Spacer(Modifier.height(10.dp))
                    if (status == ProjectStatus.ACTIVE) {
                        TextButton(onClick = {
                            scope.launch {
                                repo.setProjectStatus(project.id, ProjectStatus.COMPLETED)
                                editing = null
                            }
                        }) {
                            Text(stringResource(R.string.project_complete), color = Accent)
                        }
                        TextButton(onClick = {
                            scope.launch {
                                repo.setProjectStatus(project.id, ProjectStatus.ARCHIVED)
                                editing = null
                            }
                        }) {
                            Text(stringResource(R.string.project_archive), color = TextSecondary)
                        }
                    } else {
                        TextButton(onClick = {
                            scope.launch {
                                repo.setProjectStatus(project.id, ProjectStatus.ACTIVE)
                                editing = null
                            }
                        }) {
                            Text(stringResource(R.string.project_restore), color = Accent)
                        }
                    }
                    TextButton(onClick = { deleting = project }) {
                        Text(stringResource(R.string.project_delete), color = DangerRed)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editing = null }) {
                    Text(stringResource(R.string.action_close), color = TextSecondary)
                }
            }
        )
    }

    deleting?.let { project ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.project_delete), color = TextPrimary) },
            text = { Text(stringResource(R.string.project_delete_note)) },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        // 删项目不删任务：任务退回「不挂项目」
                        repo.deleteProjectKeepTasks(project.id)
                        deleting = null
                        editing = null
                    }
                }) {
                    Text(stringResource(R.string.project_delete), color = DangerRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleting = null }) {
                    Text(stringResource(R.string.action_cancel), color = TextSecondary)
                }
            }
        )
    }
}

@Composable
private fun ProjectRow(project: ProjectEntity, progress: SubtaskProgress, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = project.name,
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary
            )
            Text(
                text = stringResource(R.string.project_progress, progress.done, progress.total),
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
                textDecoration = TextDecoration.None
            )
        }
        Text(
            text = "${(progress.ratio * 100).toInt()}%",
            style = MaterialTheme.typography.labelLarge,
            color = Accent
        )
    }
}

@Composable
private fun ProjectNameDialog(
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var name by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.project_new)) },
        text = {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text(stringResource(R.string.project_name)) },
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(enabled = name.isNotBlank(), onClick = { onConfirm(name.trim()) }) {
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
