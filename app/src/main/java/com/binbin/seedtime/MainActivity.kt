package com.binbin.seedtime

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.lifecycleScope
import com.binbin.seedtime.data.repo.ThemePrefs
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.service.achievement.AchievementSync
import com.binbin.seedtime.service.reminder.ReminderScheduler
import com.binbin.seedtime.ui.nav.SeedTimeNavHost
import com.binbin.seedtime.ui.theme.SeedPalettes
import com.binbin.seedtime.ui.theme.SeedTimeThemeFromSettings
import com.binbin.seedtime.ui.theme.isDark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 唯一的 Activity 入口。
 *
 * 首次启动要做的三件「一次性」事情放在这里而不是 Composable 里：
 * 1. 补齐预置科目（否则新用户看到空列表）；
 * 2. 排一次提醒周期任务（KEEP 策略，重启不会重置周期）；
 * 3. 刷新一次成就进度（导入数据或重装后进度要对上账本）。
 */
class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { /* 拒绝即静默降级 */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        applyWindowBackground()

        setContent {
            SeedTimeThemeFromSettings {
                SeedTimeNavHost()
            }
        }

        bootstrap()
        requestNotificationPermissionIfNeeded()
    }

    /**
     * 首帧之前把窗口底色设成当前主题的底色。
     *
     * 窗口背景在 Compose 之外（`enableEdgeToEdge` 之后系统栏仍是透明层），
     * 不设的话冷启动会先看到 `Theme.Material.Light` 的白底再被页面盖住。
     * 同步读启动缓存（[ThemePrefs]），所以这里不需要等 DataStore。
     */
    private fun applyWindowBackground() {
        val pref = ThemePrefs.read(this)
        val palette = SeedPalettes.of(pref.themeId, pref.mode.isDark(this))
        window.setBackgroundDrawable(palette.bg.toInt().toDrawable())
    }

    private fun bootstrap() {
        lifecycleScope.launch {
            val app = applicationContext
            withContext(Dispatchers.IO) {
                runCatching { ServiceLocator.subjects(app).ensureBuiltins() }
                ReminderScheduler.schedule(app)
                runCatching { AchievementSync.sync(app) }
            }
        }
    }

    /**
     * Android 13+ 通知权限。提醒与成就通知都依赖它；被拒绝时功能静默跳过，
     * 不阻断任何核心流程（计时与锁机不依赖通知）。
     */
    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this, Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) {
            runCatching { notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS) }
        }
    }
}
