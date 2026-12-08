package com.binbin.seedtime.ui.guide

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.binbin.seedtime.R
import com.binbin.seedtime.service.LockAccessibilityService
import com.binbin.seedtime.service.LockAdminReceiver
import com.binbin.seedtime.ui.theme.GrowthGreen
import com.binbin.seedtime.ui.theme.NightBg
import com.binbin.seedtime.ui.theme.NightOutline
import com.binbin.seedtime.ui.theme.NightSurface
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary

/**
 * 权限与后台自启引导页。
 *
 * 三项权限决定锁机能不能真正落地：
 * - 无障碍服务：负责拦截切出，缺了它锁机只是「尽力而为」。
 * - 通知：计时前台服务要能弹出常驻通知。
 * - 设备管理员：极限档靠它阻止卸载。
 *
 * 直写中文文案（待并入 strings.xml）：
 * - "权限清单"：区块标题，现有 string 只有页面标题，没有区块标题。
 * - "应用详情页"、"电池优化设置"：两个系统入口按钮，现有 string 无对应文案。
 * - "该设置项在本机不可用"：系统设置页打不开时的 Toast，现有 string 无对应语义。
 */
@Composable
fun PermissionGuideScreen(onBack: () -> Unit) {
    val context = LocalContext.current

    var accessibilityOn by remember { mutableStateOf(LockAccessibilityService.available) }
    var notificationOn by remember { mutableStateOf(notificationGranted(context)) }
    var adminOn by remember { mutableStateOf(LockAdminReceiver.isActive(context)) }

    // 用户去系统设置里改完再回来时，状态必须重新读
    RefreshOnResume {
        accessibilityOn = LockAccessibilityService.available
        notificationOn = notificationGranted(context)
        adminOn = LockAdminReceiver.isActive(context)
    }

    BackHandler { onBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(NightBg)
            .systemBarsPadding()
    ) {
        ScreenHeader(title = stringResource(R.string.guide_title), onBack = onBack)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            ConfigCard {
                // 本行文案待并入 strings.xml：现有 string 只有页面标题，没有区块标题
                SectionTitle(text = "权限清单")

                PermissionRow(
                    title = stringResource(R.string.guide_accessibility),
                    granted = accessibilityOn,
                    onGrant = {
                        launchSystemPage(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                    }
                )
                PermissionRow(
                    title = stringResource(R.string.guide_notification),
                    granted = notificationOn,
                    onGrant = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        launchSystemPage(context, intent)
                    }
                )
                PermissionRow(
                    title = stringResource(R.string.guide_admin),
                    granted = adminOn,
                    onGrant = {
                        launchSystemPage(context, LockAdminReceiver.adminIntent(context))
                    }
                )
            }

            ConfigCard {
                SectionTitle(text = stringResource(R.string.guide_rom_title))
                Text(
                    text = stringResource(R.string.guide_rom_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                )
                // 本行文案待并入 strings.xml：现有 string 无「应用详情页」入口文案
                EntryButton(text = "应用详情页") {
                    val intent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    )
                    launchSystemPage(context, intent)
                }
                // 本行文案待并入 strings.xml：现有 string 无「电池优化设置」入口文案
                EntryButton(text = "电池优化设置") {
                    launchSystemPage(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
                }
            }

            Text(
                text = stringResource(R.string.guide_lock_blocked),
                style = MaterialTheme.typography.bodySmall,
                color = TextTertiary,
                modifier = Modifier.padding(horizontal = 4.dp)
            )

            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun PermissionRow(title: String, granted: Boolean, onGrant: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            Text(
                text = if (granted) {
                    stringResource(R.string.guide_granted)
                } else {
                    stringResource(R.string.guide_not_granted)
                },
                style = MaterialTheme.typography.bodySmall,
                color = if (granted) GrowthGreen else TextTertiary
            )
        }
        TextButton(onClick = onGrant) {
            Text(stringResource(R.string.guide_grant), color = GrowthGreen)
        }
    }
}

@Composable
private fun EntryButton(text: String, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        modifier = Modifier.padding(start = 8.dp, end = 8.dp, bottom = 4.dp)
    ) {
        Text(text = text, color = GrowthGreen)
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

/**
 * 回到页面时执行一次回调。
 *
 * 三项状态都由系统侧持有，不刷新就会一直显示旧值。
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
 * 通知权限是否已授予。
 *
 * POST_NOTIFICATIONS 自 API 33 才有，之前的系统上这个权限根本不存在，
 * 一律按已开启处理，否则老机型会一直显示「未开启」。
 */
private fun notificationGranted(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
    return ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.POST_NOTIFICATIONS
    ) == PackageManager.PERMISSION_GRANTED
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
