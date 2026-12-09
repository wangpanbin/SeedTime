package com.binbin.seedtime.ui.subject

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.data.db.SubjectEntity
import com.binbin.seedtime.data.repo.SubjectRepository
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.ui.theme.DangerRed
import com.binbin.seedtime.ui.theme.Bg
import com.binbin.seedtime.ui.theme.Outline
import com.binbin.seedtime.ui.theme.Surface
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary

/**
 * 科目管理页：预置科目不可删，用户科目可删可加。
 *
 * 文案全部来自既有 string resource，本文件没有直写中文文案。
 * 交互只保留结论：色块 + 名称 + 内置标记 + 删除，没有说明性段落。
 */
@Composable
fun SubjectManageScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val repository = remember(context) { ServiceLocator.subjects(context) }
    val subjects by repository.subjects.collectAsState(initial = emptyList())

    // 待删除目标与「正在删除」分开存：前者控制对话框可见性，后者驱动落库。
    var deleteTarget by remember { mutableStateOf<SubjectEntity?>(null) }
    var pendingDelete by remember { mutableStateOf<SubjectEntity?>(null) }
    var pendingAdd by remember { mutableStateOf<SubjectDraft?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var editTarget by remember { mutableStateOf<SubjectEntity?>(null) }
    var pendingEdit by remember { mutableStateOf<Pair<SubjectEntity, SubjectDraft>?>(null) }

    BackHandler(onBack = onBack)

    LaunchedEffect(Unit) {
        // 首次进入补齐预置科目，否则新装用户看到的是空列表
        repository.ensureBuiltins()
    }

    LaunchedEffect(pendingDelete) {
        // 挂起调用放在 LaunchedEffect 里：点击只是改状态，落库由副作用统一执行
        val target = pendingDelete ?: return@LaunchedEffect
        repository.delete(target.id)
        pendingDelete = null
    }

    LaunchedEffect(pendingAdd) {
        val draft = pendingAdd ?: return@LaunchedEffect
        repository.add(draft.name, draft.colorHex)
        pendingAdd = null
    }

    // 改名字与颜色：不必删了重建（用户故事 54）
    LaunchedEffect(pendingEdit) {
        val (subject, draft) = pendingEdit ?: return@LaunchedEffect
        repository.update(subject.copy(name = draft.name, colorHex = draft.colorHex))
        pendingEdit = null
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        PageHeader(
            title = stringResource(R.string.subject_manage),
            onBack = onBack
        )
        HorizontalDivider(color = Outline)

        if (subjects.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = stringResource(R.string.subject_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = TextTertiary
                )
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(items = subjects, key = { it.id }) { subject ->
                    SubjectRow(
                        subject = subject,
                        onEdit = { editTarget = subject },
                        onDelete = { deleteTarget = subject }
                    )
                    HorizontalDivider(color = Outline)
                }
            }
        }

        Button(
            onClick = { showAddDialog = true },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Text(text = stringResource(R.string.subject_add))
        }
    }

    deleteTarget?.let { target ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = Surface,
            title = {
                Text(
                    text = stringResource(R.string.subject_delete_confirm, target.name),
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
        SubjectDialog(
            title = stringResource(R.string.subject_add),
            initialName = "",
            initialColor = PRESET_COLORS.first(),
            onDismiss = { showAddDialog = false },
            onConfirm = { name, colorHex ->
                pendingAdd = SubjectDraft(name = name, colorHex = colorHex)
                showAddDialog = false
            }
        )
    }

    editTarget?.let { subject ->
        SubjectDialog(
            title = stringResource(R.string.subject_edit),
            initialName = subject.name,
            initialColor = subject.colorHex,
            onDismiss = { editTarget = null },
            onConfirm = { name, colorHex ->
                pendingEdit = subject to SubjectDraft(name = name, colorHex = colorHex)
                editTarget = null
            }
        )
    }
}

/**
 * 新增 / 编辑科目对话框：名称必填，颜色从预置科目色板里挑。
 */
@Composable
private fun SubjectDialog(
    title: String,
    initialName: String,
    initialColor: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var name by remember { mutableStateOf(initialName) }
    var selectedColor by remember { mutableStateOf(initialColor) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface,
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    singleLine = true,
                    label = { Text(text = stringResource(R.string.subject_name)) }
                )
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = stringResource(R.string.subject_color),
                    style = MaterialTheme.typography.labelSmall,
                    color = TextSecondary
                )
                Spacer(modifier = Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    PRESET_COLORS.forEach { hex ->
                        ColorSwatch(
                            hex = hex,
                            selected = hex == selectedColor,
                            onClick = { selectedColor = hex }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(name.trim(), selectedColor) },
                enabled = name.isNotBlank()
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
 * 单行科目：色块 + 名称 + 内置标记 + 删除。
 */
@Composable
private fun SubjectRow(
    subject: SubjectEntity,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    val builtinHint: String = stringResource(R.string.subject_builtin)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onEdit)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(18.dp)
                .background(parseHexColor(subject.colorHex, Outline), CircleShape)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(
            text = subject.name,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        if (subject.builtin) {
            Text(
                text = builtinHint,
                style = MaterialTheme.typography.labelSmall,
                color = TextTertiary,
                modifier = Modifier.padding(end = 8.dp)
            )
        }
        TextButton(
            onClick = onDelete,
            enabled = !subject.builtin,
            colors = ButtonDefaults.textButtonColors(
                contentColor = DangerRed,
                disabledContentColor = TextTertiary
            ),
            modifier = Modifier.semantics { contentDescription = builtinHint }
        ) {
            Text(text = stringResource(R.string.action_delete))
        }
    }
}

/**
 * 颜色色块。选中时加粗描边，避免再引入第二套色系做高亮。
 */
@Composable
private fun ColorSwatch(
    hex: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(32.dp)
            .background(parseHexColor(hex, Outline), CircleShape)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) TextPrimary else Outline,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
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
 * 待新增的科目内容。做成不可变数据类，才能作为 LaunchedEffect 的 key。
 */
private data class SubjectDraft(
    val name: String,
    val colorHex: String
)

/**
 * 可选色板：以预置科目色为底，再补两个中性/警示色，保证「一个主色」的同时仍有区分度。
 */
private val PRESET_COLORS: List<String> =
    (SubjectRepository.BUILT_INS.map { it.second } + listOf("#E5645C", "#9AA79F")).distinct()

/**
 * 解析 #RRGGBB / #AARRGGBB 颜色串；解析失败时退回调用方给的 fallback（通常是描边色），
 * 避免整行崩掉。fallback 由调用方传，是因为它是主题色，只能在组合期取。
 */
private fun parseHexColor(hex: String, fallback: Color): Color {
    val cleaned: String = hex.removePrefix("#")
    val value: Long? = cleaned.toLongOrNull(16)
    if (value == null) return fallback
    return when (cleaned.length) {
        6 -> Color(value or 0xFF000000L)
        8 -> Color(value)
        else -> fallback
    }
}
