package com.binbin.seedtime.ui.whitelist

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.ui.theme.GrowthGreen
import com.binbin.seedtime.ui.theme.NightBg
import com.binbin.seedtime.ui.theme.NightOutline
import com.binbin.seedtime.ui.theme.NightSurface
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.Collator
import java.util.Locale

/**
 * 白名单应用选择页。
 *
 * 锁机期间只有白名单里的应用能留在前台（由 LockAccessibilityService 执行），
 * 所以这页勾选什么，等于锁机时放行什么。
 *
 * 直写中文文案（待并入 strings.xml）：
 * - "锁机期间只允许这里勾选的应用继续使用"：页面用途说明，现有 string 没有对应说明文案。
 */
@Composable
fun WhitelistPickerScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { ServiceLocator.settings(context) }

    val stored by settings.lockWhitelist.collectAsState(initial = emptySet<String>())
    // 本地改动优先于仓库值，避免每次勾选都被 Flow 回写冲掉
    var localSelection by remember { mutableStateOf<Set<String>?>(null) }
    val selected = localSelection ?: stored

    var query by remember { mutableStateOf("") }

    // 枚举桌面应用要走包管理器，放后台线程
    val apps by produceState(initialValue = emptyList<LauncherApp>(), context) {
        value = withContext(Dispatchers.IO) { queryLauncherApps(context) }
    }
    val visible = remember(apps, query) {
        val keyword = query.trim()
        if (keyword.isEmpty()) {
            apps
        } else {
            apps.filter { app -> app.label.contains(keyword, ignoreCase = true) }
        }
    }

    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NightBg)
            .systemBarsPadding()
    ) {
        ScreenHeader(
            title = stringResource(R.string.lock_whitelist_title),
            onBack = onBack
        )

        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Text(
                text = stringResource(R.string.lock_whitelist_selected, selected.size),
                style = MaterialTheme.typography.titleMedium,
                color = GrowthGreen
            )
            Spacer(Modifier.height(4.dp))
            // 本行文案待并入 strings.xml：现有 string 没有「白名单作用」的说明文案
            Text(
                text = "锁机期间只允许这里勾选的应用继续使用",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
            if (selected.isEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(R.string.lock_whitelist_empty_selected),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary
                )
            }
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { value -> query = value },
                label = { Text(stringResource(R.string.lock_whitelist_search)) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(10.dp))
        }

        if (visible.isEmpty()) {
            Text(
                text = stringResource(R.string.lock_whitelist_empty),
                style = MaterialTheme.typography.bodyLarge,
                color = TextTertiary,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                items(visible, key = { app -> app.packageName }) { app ->
                    AppRow(
                        label = app.label,
                        checked = app.packageName in selected,
                        onToggle = {
                            val next = if (app.packageName in selected) {
                                selected - app.packageName
                            } else {
                                selected + app.packageName
                            }
                            localSelection = next
                            scope.launch { settings.setLockWhitelist(next) }
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun AppRow(label: String, checked: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = TextPrimary
        )
    }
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
