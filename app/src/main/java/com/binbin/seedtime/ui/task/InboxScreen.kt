package com.binbin.seedtime.ui.task

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.data.db.InboxItemEntity
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.ui.components.PageHeader
import com.binbin.seedtime.ui.components.SectionCard
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.AccentInk
import com.binbin.seedtime.ui.theme.Bg
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 收集箱：未分类的速记。转任务时顺手指定项目与科目，转换是原子的
 * （插入任务 + 删除速记在同一事务里），不会出现两份。
 */
@Composable
fun InboxScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { ServiceLocator.tasks(context) }
    val inbox by repo.inbox.collectAsState(initial = emptyList())
    val projects by repo.projects.collectAsState(initial = emptyList())
    val subjects by ServiceLocator.subjects(context).subjects.collectAsState(initial = emptyList())

    var quickAdd by remember { mutableStateOf("") }
    var converting by remember { mutableStateOf<InboxItemEntity?>(null) }

    fun add() {
        val title = quickAdd
        if (title.isBlank()) return
        scope.launch {
            repo.addInboxItem(title)
            quickAdd = ""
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
        PageHeader(title = stringResource(R.string.task_inbox), onBack = onBack)

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = quickAdd,
                onValueChange = { quickAdd = it },
                placeholder = { Text(stringResource(R.string.task_add_hint)) },
                singleLine = true,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = { add() }) {
                Text(stringResource(R.string.task_add), color = Accent)
            }
        }

        Spacer(Modifier.height(12.dp))

        if (inbox.isEmpty()) {
            Text(
                text = stringResource(R.string.inbox_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = TextTertiary,
                modifier = Modifier.padding(vertical = 24.dp)
            )
        } else {
            SectionCard(title = stringResource(R.string.task_inbox)) {
                inbox.forEach { item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.bodyLarge,
                                color = TextPrimary
                            )
                            Text(
                                text = SimpleDateFormat("M月d日", Locale.CHINA)
                                    .format(Date(item.createdAt)),
                                style = MaterialTheme.typography.bodySmall,
                                color = TextTertiary
                            )
                        }
                        TextButton(onClick = { converting = item }) {
                            Text(stringResource(R.string.inbox_convert), color = Accent)
                        }
                        TextButton(onClick = { scope.launch { repo.deleteInboxItem(item.id) } }) {
                            Text(stringResource(R.string.inbox_delete), color = TextSecondary)
                        }
                    }
                }
            }
        }
    }

    converting?.let { item ->
        InboxConvertDialog(
            item = item,
            projects = projects.map { it.name to it.id },
            subjects = subjects.map { it.name to it.id },
            onDismiss = { converting = null },
            onConfirm = { title, projectId, subjectId ->
                scope.launch {
                    repo.convertInboxItem(
                        itemId = item.id,
                        title = title,
                        projectId = projectId,
                        subjectId = subjectId
                    )
                    converting = null
                }
            }
        )
    }
}

@Composable
private fun InboxConvertDialog(
    item: InboxItemEntity,
    projects: List<Pair<String, Long>>,
    subjects: List<Pair<String, Long>>,
    onDismiss: () -> Unit,
    onConfirm: (String, Long?, Long?) -> Unit
) {
    var title by remember { mutableStateOf(item.title) }
    var projectId by remember { mutableStateOf<Long?>(null) }
    var subjectId by remember { mutableStateOf<Long?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.inbox_convert)) },
        text = {
            Column {
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text(stringResource(R.string.task_title_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.task_project),
                    style = MaterialTheme.typography.labelLarge,
                    color = TextSecondary
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = projectId == null,
                        onClick = { projectId = null },
                        label = { Text(stringResource(R.string.task_none)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent,
                            selectedLabelColor = AccentInk,
                            labelColor = TextSecondary
                        )
                    )
                    projects.take(3).forEach { (name, id) ->
                        FilterChip(
                            selected = projectId == id,
                            onClick = { projectId = if (projectId == id) null else id },
                            label = { Text(name) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Accent,
                                selectedLabelColor = AccentInk,
                                labelColor = TextSecondary
                            )
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.task_subject),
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
            TextButton(
                enabled = title.isNotBlank(),
                onClick = { onConfirm(title, projectId, subjectId) }
            ) {
                Text(stringResource(R.string.inbox_convert), color = Accent)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = TextSecondary)
            }
        }
    )
}
