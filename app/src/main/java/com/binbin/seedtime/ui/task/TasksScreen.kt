package com.binbin.seedtime.ui.task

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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import com.binbin.seedtime.R
import com.binbin.seedtime.data.db.TaskEntity
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.stats.StatsAggregator
import com.binbin.seedtime.domain.task.TaskBucket
import com.binbin.seedtime.domain.task.TaskRules
import com.binbin.seedtime.domain.task.TaskStatus
import com.binbin.seedtime.ui.components.SectionCard
import com.binbin.seedtime.ui.components.ThinDivider
import com.binbin.seedtime.ui.components.formatClock
import com.binbin.seedtime.ui.components.glass.CompletedStamp
import com.binbin.seedtime.ui.components.glass.CompletionCeremony
import com.binbin.seedtime.ui.motion.MotionSpec
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.SurfaceHigh
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * 任务页（底部第五个页签）。
 *
 * 首页一个字不改：不想用任务时依然三秒开始专注。
 * 收集箱、项目、每周回顾都是这里的二级页，底部栏不会再变长。
 */
@Composable
@android.annotation.SuppressLint("LocalContextGetResourceValueCall")
fun TasksScreen(
    onOpenInbox: () -> Unit,
    onOpenProjects: () -> Unit,
    onOpenReview: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { ServiceLocator.tasks(context) }

    val tasks by repo.tasks.collectAsState(initial = emptyList())
    val subtasks by repo.subtasks.collectAsState(initial = emptyList())
    val projects by repo.projects.collectAsState(initial = emptyList())
    val inbox by repo.inbox.collectAsState(initial = emptyList())
    val subjects by ServiceLocator.subjects(context).subjects.collectAsState(initial = emptyList())

    var quickAdd by remember { mutableStateOf("") }
    var editing by remember { mutableStateOf<TaskEntity?>(null) }
    var creating by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf<TaskEntity?>(null) }

    // 完成仪式的触发点：勾选那一刻勾选框在**窗口坐标系**里的位置。
    //
    // 为什么不把粒子画在任务行里：勾选后任务立刻被归入「已完成」分区，那一行会被重组到
    // 另一张卡片里，行内的 Canvas 随实例消失，星花会连同动画一起被取消。
    // 所以改成屏幕级 overlay，并且用 Popup 它不需要包一层 Box 去重构整页布局。
    var burst by remember { mutableStateOf<CompletionBurst?>(null) }
    LaunchedEffect(burst) {
        if (burst != null) {
            delay(MotionSpec.CEREMONY_MS.toLong() + 40L)
            burst = null
        }
    }
    val burstSizePx = with(LocalDensity.current) { 64.dp.toPx() }

    // 打开任务页时把到期的重复模板展开成今天的实例（幂等）
    LaunchedEffect(Unit) {
        runCatching { repo.expandRepeatingTasks(TaskUi.todayStart()) }
    }

    val todayStart = StatsAggregator.startOfDay(System.currentTimeMillis())
    val todayEnd = StatsAggregator.nextDay(todayStart)
    val now = System.currentTimeMillis()

    val projectStatuses = remember(projects) {
        projects.associate { it.id to com.binbin.seedtime.domain.task.ProjectStatus.from(it.status) }
    }
    // 项目完成或归档后，它的任务与重复模板从日常清单里收起（用户故事 19）
    val activeTasks = tasks.filterNot { it.isTemplate }
        .filter { TaskRules.isVisibleInDailyList(it.projectId, projectStatuses) }
    val buckets = activeTasks.groupBy { task ->
            TaskRules.bucket(
                task = task.toSnapshotForBucket(),
                todayEnd = todayEnd,
                now = now
            )
        }
    val todayTasks = buckets[TaskBucket.TODAY].orEmpty()
    val laterTasks = buckets[TaskBucket.LATER].orEmpty()
    val doneTasks = buckets[TaskBucket.DONE].orEmpty().sortedByDescending { it.completedAt ?: 0L }
    val templates = tasks.filter { it.isTemplate }
        .filter { TaskRules.isVisibleInDailyList(it.projectId, projectStatuses) }

    val projectName = { id: Long? -> projects.firstOrNull { it.id == id }?.name }
    val subjectName = { id: Long? -> subjects.firstOrNull { it.id == id }?.name }
    val progressText = { task: TaskEntity ->
        val subs = subtasks.filter { it.taskId == task.id }
        if (subs.isEmpty()) null
        else context.getString(R.string.task_progress, subs.count { it.done }, subs.size)
    }

    fun submitQuickAdd() {
        val title = quickAdd
        if (title.isBlank()) return
        scope.launch {
            repo.addInboxItem(title)
            quickAdd = ""
        }
    }

    /**
     * 勾选 / 取消勾选。
     *
     * 写库立即执行（数据不能等动画），但**完成仪式在原地绽开**：位置取自勾选框当下的坐标，
     * 于是星花出现在手指刚点过的地方，而不是飘到「已完成」分区去放烟花。
     */
    fun toggleTask(task: TaskEntity, done: Boolean, bounds: Rect?) {
        scope.launch { repo.setTaskDone(task.id, done) }
        if (done && bounds != null) {
            burst = CompletionBurst(taskId = task.id, bounds = bounds)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 28.dp)
    ) {
        Text(
            text = stringResource(R.string.task_title),
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary
        )

        Spacer(Modifier.height(12.dp))

        // 快速记录：先进收集箱，不必等到想开始做事时才打开应用
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = quickAdd,
                onValueChange = { quickAdd = it },
                placeholder = { Text(stringResource(R.string.task_add_hint)) },
                singleLine = true,
                modifier = Modifier.weight(1f),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { submitQuickAdd() })
            )
            TextButton(onClick = { submitQuickAdd() }) {
                Text(stringResource(R.string.task_add), color = Accent)
            }
        }

        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            EntryChip(
                label = stringResource(R.string.task_inbox),
                count = inbox.size,
                onClick = onOpenInbox
            )
            EntryChip(
                label = stringResource(R.string.task_projects),
                count = projects.count { it.status == "ACTIVE" },
                onClick = onOpenProjects
            )
            EntryChip(
                label = stringResource(R.string.task_review),
                count = 0,
                onClick = onOpenReview
            )
        }

        Spacer(Modifier.height(16.dp))

        if (tasks.isEmpty()) {
            Text(
                text = stringResource(R.string.task_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = TextTertiary,
                modifier = Modifier.padding(vertical = 24.dp)
            )
        }

        TaskSection(
            title = stringResource(R.string.task_section_today),
            tasks = todayTasks,
            projectName = projectName,
            subjectName = subjectName,
            progressText = progressText,
            onToggle = ::toggleTask,
            onClick = { editing = it },
            onFocus = { task ->
                scope.launch { TaskUi.startFocusForTask(context, task, subjectName(task.subjectId)) }
            }
        )

        TaskSection(
            title = stringResource(R.string.task_section_later),
            tasks = laterTasks,
            projectName = projectName,
            subjectName = subjectName,
            progressText = progressText,
            onToggle = ::toggleTask,
            onClick = { editing = it },
            onFocus = { task ->
                scope.launch { TaskUi.startFocusForTask(context, task, subjectName(task.subjectId)) }
            }
        )

        if (templates.isNotEmpty()) {
            TaskSection(
                title = stringResource(R.string.task_section_repeat),
                tasks = templates,
                projectName = projectName,
                subjectName = subjectName,
                progressText = { null },
                onToggle = { _, _, _ -> },
                onClick = { editing = it },
                onFocus = null
            )
        }

        TaskSection(
            title = stringResource(R.string.task_section_done),
            tasks = doneTasks,
            projectName = projectName,
            subjectName = subjectName,
            progressText = progressText,
            onToggle = ::toggleTask,
            onClick = { editing = it },
            onFocus = null
        )

        Spacer(Modifier.height(16.dp))

        TextButton(onClick = { creating = true }, modifier = Modifier.fillMaxWidth()) {
            Text(stringResource(R.string.task_new), color = Accent)
        }
    }

    // 完成仪式 overlay：Popup 不占布局位置，也不需要把整页包进 Box
    burst?.let { pending ->
        val offset = IntOffset(
            (pending.bounds.center.x - burstSizePx / 2f).roundToInt(),
            (pending.bounds.center.y - burstSizePx / 2f).roundToInt()
        )
        Popup(
            popupPositionProvider = remember(pending) { FixedPositionProvider(offset) },
            properties = PopupProperties(focusable = false, clippingEnabled = false)
        ) {
            CompletionCeremony(
                active = true,
                modifier = Modifier.size(64.dp)
            )
        }
    }

    if (creating) {
        TaskEditorDialog(
            task = null,
            projects = projects,
            subjects = subjects,
            subtasks = emptyList(),
            onDismiss = { creating = false },
            onSave = { draft ->
                scope.launch {
                    repo.addTask(
                        title = draft.title,
                        note = draft.note,
                        projectId = draft.projectId,
                        subjectId = draft.subjectId,
                        plannedPomodoros = draft.pomodoros,
                        dueAt = draft.dueAt,
                        repeatRule = if (draft.repeatDaily) com.binbin.seedtime.domain.task.RepeatRule.DAILY
                        else com.binbin.seedtime.domain.task.RepeatRule.NONE
                    )
                    creating = false
                }
            },
            onDelete = null,
            onAddSubtask = { _ -> },
            onToggleSubtask = { _, _ -> },
            onDeleteSubtask = { _ -> },
            onStartFocus = null
        )
    }

    editing?.let { task ->
        TaskEditorDialog(
            task = task,
            projects = projects,
            subjects = subjects,
            subtasks = subtasks.filter { it.taskId == task.id },
            onDismiss = { editing = null },
            onSave = { draft ->
                scope.launch {
                    repo.updateTask(
                        task.copy(
                            title = draft.title,
                            note = draft.note,
                            projectId = draft.projectId,
                            subjectId = draft.subjectId,
                            plannedPomodoros = draft.pomodoros,
                            dueAt = draft.dueAt,
                            repeatRule = if (draft.repeatDaily) {
                                com.binbin.seedtime.domain.task.RepeatRule.DAILY.key
                            } else {
                                com.binbin.seedtime.domain.task.RepeatRule.NONE.key
                            },
                            isTemplate = draft.repeatDaily
                        )
                    )
                    editing = null
                }
            },
            onDelete = { deleting = task },
            onAddSubtask = { title -> scope.launch { repo.addSubtask(task.id, title) } },
            onToggleSubtask = { subtask, done ->
                scope.launch { repo.toggleSubtask(task.id, subtask.id, done) }
            },
            onDeleteSubtask = { subtask -> scope.launch { repo.deleteSubtask(task.id, subtask.id) } },
            onStartFocus = if (TaskRules.canStartFocus(task.toSnapshotForBucket())) {
                { scope.launch { TaskUi.startFocusForTask(context, task, subjectName(task.subjectId)) } }
            } else null
        )
    }

    deleting?.let { task ->
        val subCount = subtasks.count { it.taskId == task.id }
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text(stringResource(R.string.task_delete)) },
            text = {
                Text(
                    if (subCount > 0) {
                        stringResource(R.string.task_delete_confirm_subtasks, task.title, subCount)
                    } else {
                        stringResource(R.string.task_delete_confirm, task.title)
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        repo.deleteTask(task.id)
                        deleting = null
                        editing = null
                    }
                }) {
                    Text(stringResource(R.string.task_delete), color = com.binbin.seedtime.ui.theme.DangerRed)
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

/** 任务分区。空分区不显示标题，界面只留结论。 */
@Composable
private fun TaskSection(
    title: String,
    tasks: List<TaskEntity>,
    projectName: (Long?) -> String?,
    subjectName: (Long?) -> String?,
    progressText: (TaskEntity) -> String?,
    onToggle: (TaskEntity, Boolean, Rect?) -> Unit,
    onClick: (TaskEntity) -> Unit,
    onFocus: ((TaskEntity) -> Unit)?
) {
    if (tasks.isEmpty()) return
    val context = LocalContext.current
    Spacer(Modifier.height(10.dp))
    SectionCard(title = "$title（${tasks.size}）") {
        tasks.forEachIndexed { index, task ->
            if (index > 0) ThinDivider()
            TaskRow(
                task = task,
                subtitle = TaskUi.subtitle(
                    context = context,
                    task = task,
                    projectName = projectName(task.projectId),
                    subjectName = subjectName(task.subjectId),
                    progress = progressText(task)
                ),
                onToggle = { done, bounds -> onToggle(task, done, bounds) },
                onClick = { onClick(task) },
                onFocus = onFocus?.let { focus -> { focus(task) } }
            )
        }
    }
}

@Composable
private fun TaskRow(
    task: TaskEntity,
    subtitle: String?,
    onToggle: (Boolean, Rect?) -> Unit,
    onClick: () -> Unit,
    onFocus: (() -> Unit)?
) {
    val done = TaskStatus.from(task.status) == TaskStatus.DONE
    val context = LocalContext.current

    // 勾选框在窗口里的位置：完成仪式要回到手指刚点过的地方绽开（见 TasksScreen.toggleTask）
    var checkboxBounds by remember { mutableStateOf<Rect?>(null) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .onGloballyPositioned { checkboxBounds = it.boundsInWindow() },
            contentAlignment = Alignment.Center
        ) {
            Checkbox(
                checked = done,
                onCheckedChange = { onToggle(it, checkboxBounds) },
                colors = CheckboxDefaults.colors(checkedColor = Accent)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = task.title,
                style = MaterialTheme.typography.bodyLarge,
                // 提示词的铁律：严禁横线划掉。完成态改用「变淡退后一层」，
                // 再用下面的时间戳胶囊把「已完成」这件事说清楚（横线本来承担的职责）。
                color = if (done) TextPrimary.copy(alpha = MotionSpec.COMPLETED_TITLE_ALPHA) else TextPrimary
            )
            val completedAt = task.completedAt
            if (done && completedAt != null) {
                CompletedStamp(
                    time = stringResource(
                        R.string.task_completed_at,
                        formatClock(context, completedAt)
                    ),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        if (onFocus != null) {
            TextButton(onClick = onFocus) {
                Text(stringResource(R.string.task_start_focus), color = Accent)
            }
        }
    }
}

/** 二级页入口小胶囊 */
@Composable
private fun EntryChip(label: String, count: Int, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .background(SurfaceHigh, RoundedCornerShape(12.dp))
            .clickable { onClick() }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (count > 0) "$label $count" else label,
            style = MaterialTheme.typography.labelLarge,
            color = TextSecondary
        )
    }
}

/** 已在勾选位置绽开的仪式（窗口坐标系 + 任务 id，id 只用于日志与去重） */
private data class CompletionBurst(val taskId: Long, val bounds: Rect)

/** 把 Popup 钉在绝对窗口坐标上：完成仪式必须回到手指刚点过的位置 */
private class FixedPositionProvider(private val offset: IntOffset) : PopupPositionProvider {
    override fun calculatePosition(
        anchorBounds: IntRect,
        windowSize: IntSize,
        layoutDirection: LayoutDirection,
        popupContentSize: IntSize
    ): IntOffset = offset
}

/** 只给分区判定用的领域快照 */
private fun TaskEntity.toSnapshotForBucket() = com.binbin.seedtime.domain.task.TaskSnapshot(
    id = id,
    title = title,
    status = TaskStatus.from(status),
    projectId = projectId,
    subjectId = subjectId,
    dueAt = dueAt,
    createdAt = createdAt,
    completedAt = completedAt,
    isTemplate = isTemplate,
    templateId = templateId,
    plannedPomodoros = plannedPomodoros
)
