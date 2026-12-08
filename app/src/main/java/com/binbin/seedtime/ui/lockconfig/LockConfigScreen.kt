package com.binbin.seedtime.ui.lockconfig

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.data.repo.LockTier
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.service.LockAdminReceiver
import com.binbin.seedtime.ui.theme.DangerRed
import com.binbin.seedtime.ui.theme.GrowthGreen
import com.binbin.seedtime.ui.theme.GrowthGreenInk
import com.binbin.seedtime.ui.theme.NightBg
import com.binbin.seedtime.ui.theme.NightOutline
import com.binbin.seedtime.ui.theme.NightSurface
import com.binbin.seedtime.ui.theme.NightSurfaceHigh
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import com.binbin.seedtime.util.PinHasher
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

/**
 * 锁机配置页。
 *
 * 页面只做「配置 + 展示」，不承担拦截逻辑：真正的执行方在
 * LockAccessibilityService（白名单拦截）与 LockAdminReceiver（防卸载）。
 *
 * 直写中文文案（待并入 strings.xml）：
 * - "再次输入"：确认密码输入框的标签，现有 string 只有对话框标题，没有确认框标签。
 * - "两次输入不一致"：两次输入不同时的错误提示，现有 string 语义均为「位数不对」，不适用。
 * - "等 N 个"：白名单应用超过 5 个时的省略说明，现有 string 只能表达总数。
 * - "该设置项在本机不可用"：系统设置页打开失败时的 Toast 文案，现有 string 无对应语义。
 */
@Composable
fun LockConfigScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { ServiceLocator.settings(context) }

    val lockEnabled by settings.lockEnabled.collectAsState(initial = false)
    val tierName by settings.lockTier.collectAsState(initial = LockTier.STANDARD.name)
    val whitelist by settings.lockWhitelist.collectAsState(initial = emptySet())
    val escapeLimit by settings.escapeLimitPerDay.collectAsState(initial = 3)
    val quoteEnabled by settings.quoteEnabled.collectAsState(initial = true)

    var pinConfigured by remember { mutableStateOf(false) }
    var adminActive by remember { mutableStateOf(false) }
    var showTierDialog by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }

    // 白名单里存的是包名，要显示应用名就得先枚举桌面应用
    val launcherApps by produceState(initialValue = emptyList<LauncherApp>(), context) {
        value = withContext(Dispatchers.IO) { queryLauncherApps(context) }
    }
    val labelByPackage = remember(launcherApps) {
        launcherApps.associate { app -> app.packageName to app.label }
    }

    // 密码只存哈希，判断「已设置」只能读一次快照
    LaunchedEffect(Unit) {
        val (_, hash) = settings.currentEscapePin()
        pinConfigured = hash.isNotEmpty()
    }

    // 设备管理员状态只有系统能改，回到本页时重新读一次
    RefreshOnResume { adminActive = LockAdminReceiver.isActive(context) }

    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NightBg)
            .systemBarsPadding()
    ) {
        ScreenHeader(title = stringResource(R.string.lock_config_title), onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ConfigCard {
                SwitchRow(
                    title = stringResource(R.string.settings_lock_enabled),
                    checked = lockEnabled,
                    onCheckedChange = { value ->
                        scope.launch { settings.setLockEnabled(value) }
                    }
                )
            }

            ConfigCard {
                SectionTitle(text = stringResource(R.string.settings_lock_tier))
                TierRow(
                    label = stringResource(R.string.settings_tier_standard),
                    selected = tierName == LockTier.STANDARD.name,
                    onClick = { scope.launch { settings.setLockTier(LockTier.STANDARD.name) } }
                )
                TierRow(
                    label = stringResource(R.string.settings_tier_extreme),
                    selected = tierName == LockTier.EXTREME.name,
                    onClick = { showTierDialog = true }
                )
            }

            ConfigCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.settings_escape_pin),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = if (pinConfigured) {
                                stringResource(R.string.settings_escape_pin_set)
                            } else {
                                stringResource(R.string.settings_escape_pin_unset)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (pinConfigured) GrowthGreen else TextTertiary
                        )
                    }
                    TextButton(onClick = { showPinDialog = true }) {
                        Text(
                            text = stringResource(
                                if (pinConfigured) R.string.action_edit else R.string.action_add
                            ),
                            color = GrowthGreen
                        )
                    }
                }
            }

            ConfigCard {
                SectionTitle(text = stringResource(R.string.settings_escape_limit))
                LimitRow(
                    values = 1..5,
                    selected = escapeLimit,
                    onSelect = { value ->
                        scope.launch { settings.setEscapeLimitPerDay(value) }
                    }
                )
                LimitRow(
                    values = 6..10,
                    selected = escapeLimit,
                    onSelect = { value ->
                        scope.launch { settings.setEscapeLimitPerDay(value) }
                    }
                )
            }

            ConfigCard {
                SwitchRow(
                    title = stringResource(R.string.settings_quote_enabled),
                    checked = quoteEnabled,
                    onCheckedChange = { value ->
                        scope.launch { settings.setQuoteEnabled(value) }
                    }
                )
            }

            ConfigCard {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.lock_device_admin),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary
                        )
                        Text(
                            text = if (adminActive) {
                                stringResource(R.string.lock_device_admin_granted)
                            } else {
                                stringResource(R.string.guide_not_granted)
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (adminActive) GrowthGreen else TextTertiary
                        )
                    }
                    TextButton(
                        onClick = {
                            val intent = if (adminActive) {
                                LockAdminReceiver.deactivateIntent(context)
                            } else {
                                LockAdminReceiver.adminIntent(context)
                            }
                            launchSystemPage(context, intent)
                        }
                    ) {
                        Text(
                            text = stringResource(
                                if (adminActive) {
                                    R.string.lock_device_admin_revoke
                                } else {
                                    R.string.lock_device_admin_grant
                                }
                            ),
                            color = GrowthGreen
                        )
                    }
                }
            }

            ConfigCard {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = stringResource(R.string.settings_whitelist),
                            style = MaterialTheme.typography.titleMedium,
                            color = TextPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            text = stringResource(R.string.settings_whitelist_count, whitelist.size),
                            style = MaterialTheme.typography.bodyMedium,
                            color = GrowthGreen
                        )
                    }
                    if (whitelist.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        val names = whitelist.sorted().map { pkg -> labelByPackage[pkg] ?: pkg }
                        Text(
                            text = names.take(5).joinToString("、"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = TextSecondary
                        )
                        if (names.size > 5) {
                            Spacer(Modifier.height(2.dp))
                            // 本行文案待并入 strings.xml：现有 string 只能表达总数，无法表达「其余 N 个」
                            Text(
                                text = "等 " + (names.size - 5) + " 个",
                                style = MaterialTheme.typography.bodySmall,
                                color = TextTertiary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
        }
    }

    if (showTierDialog) {
        AlertDialog(
            onDismissRequest = { showTierDialog = false },
            title = { Text(stringResource(R.string.settings_tier_extreme)) },
            text = { Text(stringResource(R.string.settings_tier_extreme_note)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showTierDialog = false
                        scope.launch { settings.setLockTier(LockTier.EXTREME.name) }
                    }
                ) {
                    Text(stringResource(R.string.action_confirm), color = GrowthGreen)
                }
            },
            dismissButton = {
                TextButton(onClick = { showTierDialog = false }) {
                    Text(stringResource(R.string.action_cancel), color = TextSecondary)
                }
            }
        )
    }

    if (showPinDialog) {
        PinDialog(
            onDismiss = { showPinDialog = false },
            onSave = { pin ->
                scope.launch {
                    val salt = PinHasher.newSalt()
                    // PBKDF2 12 万次迭代，放后台线程避免掉帧
                    val hash = withContext(Dispatchers.Default) { PinHasher.hash(pin, salt) }
                    settings.setEscapePin(hash, salt)
                    pinConfigured = true
                }
                showPinDialog = false
            }
        )
    }
}

/**
 * 设置 6 位退出密码。
 *
 * 两次输入必须一致才允许保存；位数不足时用既有的 escape_pin_invalid 提示。
 */
@Composable
private fun PinDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }

    val invalidText = stringResource(R.string.escape_pin_invalid)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.settings_escape_pin_dialog)) },
        text = {
            Column {
                OutlinedTextField(
                    value = first,
                    onValueChange = { value -> first = value.filter(Char::isDigit).take(6) },
                    label = { Text(stringResource(R.string.escape_pin_hint)) },
                    singleLine = true,
                    isError = errorText != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = second,
                    onValueChange = { value -> second = value.filter(Char::isDigit).take(6) },
                    // 本行文案待并入 strings.xml：现有 string 缺少「确认密码」输入框标签
                    label = { Text("再次输入") },
                    singleLine = true,
                    isError = errorText != null,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    visualTransformation = PasswordVisualTransformation()
                )
                val message = errorText
                if (message != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = DangerRed
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    when {
                        first.length != 6 -> errorText = invalidText
                        // 本行文案待并入 strings.xml：现有 string 无「两次输入不一致」语义
                        first != second -> errorText = "两次输入不一致"
                        else -> onSave(first)
                    }
                }
            ) {
                Text(stringResource(R.string.action_save), color = GrowthGreen)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel), color = TextSecondary)
            }
        }
    )
}

@Composable
private fun ScreenHeader(title: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = 8.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TextButton(onClick = onBack) {
            Text(stringResource(R.string.action_back), color = TextSecondary)
        }
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun ConfigCard(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(NightSurface)
            .border(1.dp, NightOutline, RoundedCornerShape(16.dp)),
        content = content
    )
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelLarge,
        color = TextTertiary,
        modifier = Modifier.padding(start = 16.dp, top = 12.dp, bottom = 4.dp)
    )
}

@Composable
private fun SwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = TextPrimary,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun TierRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Spacer(Modifier.width(4.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (selected) GrowthGreen else TextPrimary
        )
    }
}

@Composable
private fun LimitRow(values: IntRange, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        values.forEach { value ->
            LimitOption(
                value = value,
                selected = value == selected,
                onClick = { onSelect(value) }
            )
        }
    }
}

@Composable
private fun LimitOption(value: Int, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .width(44.dp)
            .height(36.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) GrowthGreen else NightSurfaceHigh)
            .border(
                width = 1.dp,
                color = if (selected) GrowthGreen else NightOutline,
                shape = RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = value.toString(),
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) GrowthGreenInk else TextSecondary
        )
    }
}

/**
 * 回到页面时执行一次回调。
 *
 * 设备管理员是否激活、通知权限是否授予都只能从系统侧读，
 * 用户去系统设置改完再回来时必须重新取一次，否则界面会一直显示旧状态。
 */
@Composable
private fun RefreshOnResume(onResume: () -> Unit) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
}

/**
 * 打开系统设置页。
 *
 * 厂商 ROM 未必提供对应 Activity，统一兜底成 Toast，不能让应用崩在这。
 */
private fun launchSystemPage(context: Context, intent: Intent) {
    try {
        if (context !is Activity) {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        // 本行文案待并入 strings.xml：现有 string 无「系统设置页不可用」语义
        Toast.makeText(context, "该设置项在本机不可用", Toast.LENGTH_SHORT).show()
    }
}

/** 桌面应用（可启动入口） */
private data class LauncherApp(val packageName: String, val label: String)

/**
 * 枚举本机所有可启动应用。
 *
 * Manifest 已用 <queries> 声明 LAUNCHER 意图，无需 QUERY_ALL_PACKAGES。
 */
private fun queryLauncherApps(context: Context): List<LauncherApp> {
    val pm = context.packageManager
    val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
    } else {
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(intent, 0)
    }
    val collator = Collator.getInstance(Locale.CHINA)
    return resolved
        .map { info ->
            val pkg = info.activityInfo.packageName
            val label = try {
                info.activityInfo.loadLabel(pm).toString()
            } catch (_: Exception) {
                pkg
            }
            LauncherApp(packageName = pkg, label = label)
        }
        .distinctBy { app -> app.packageName }
        .sortedWith(compareBy(collator) { app -> app.label })
}
