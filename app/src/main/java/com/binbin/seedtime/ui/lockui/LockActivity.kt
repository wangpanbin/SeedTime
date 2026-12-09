package com.binbin.seedtime.ui.lockui

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toDrawable
import java.lang.ref.WeakReference
import java.util.Locale
import com.binbin.seedtime.R
import com.binbin.seedtime.data.repo.ThemePrefs
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.quote.Quotes
import com.binbin.seedtime.domain.timer.TimerState
import com.binbin.seedtime.service.FocusTimerService
import com.binbin.seedtime.service.LockAccessibilityService
import com.binbin.seedtime.service.LockAdminReceiver
import com.binbin.seedtime.ui.lock.EscapeDialog
import com.binbin.seedtime.ui.theme.SeedPalettes
import com.binbin.seedtime.ui.theme.SeedTimeThemeFromSettings
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.Bg
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary

/**
 * 锁机全屏界面。
 *
 * targetSdk 36 的连带要求（已核实）：
 * - 预测性返回默认开启，onBackPressed 不再被调用——返回键必须用 BackHandler 拦截，不能退出锁机。
 * - 无边框显示不可关闭（windowOptOutEdgeToEdgeEnforcement 被弃用禁用），
 *   所以用 systemBarsPadding() 自行处理 inset。
 * - 大屏方向与缩放限制失效，不能假定固定竖屏。
 */
class LockActivity : ComponentActivity() {

    companion object {
        /**
         * 当前存活的锁机界面（弱引用）。
         *
         * 紧急退出可能从首页触发，此时触发方的 context 是 MainActivity，
         * 拿不到另一个任务里的 LockActivity。解除锁定后必须显式把它收起，
         * 否则会留下一个覆盖全屏、无人可操作的界面。
         */
        private var currentRef: WeakReference<LockActivity>? = null

        /** 收起当前锁机界面；没有存活实例时什么也不做 */
        fun finishCurrent() {
            currentRef?.get()?.finish()
            currentRef = null
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        currentRef = WeakReference(this)
        // 锁机时屏幕常亮
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        applyWindowBackground()

        setContent {
            // 锁机页固定深色（只跟随强调色）：浅色锁机会失去「阻断感」，
            // 且锁机常发生在夜里，整屏白底刺眼。见 docs/adr/0001-theme-and-appearance.md。
            SeedTimeThemeFromSettings(forceDark = true) {
                LockScreen(onFinished = { finish() })
            }
        }
    }

    /** 与 MainActivity 同理，但强制取该主题的深色底 */
    private fun applyWindowBackground() {
        val pref = ThemePrefs.read(this)
        val palette = SeedPalettes.darkOf(pref.themeId)
        window.setBackgroundDrawable(palette.bg.toInt().toDrawable())
    }

    override fun onDestroy() {
        // 只清理自己：finishCurrent 可能已经清过，另一个实例也可能已接管
        if (currentRef?.get() === this) currentRef = null
        super.onDestroy()
    }
}

@Composable
private fun LockScreen(onFinished: () -> Unit) {
    val context = LocalContext.current
    val timer by FocusTimerService.state.collectAsState()
    val settings = remember { ServiceLocator.settings(context) }
    val quoteEnabled by settings.quoteEnabled.collectAsState(initial = true)
    val quote = remember { Quotes.random() }

    // 预测性返回：锁机期间吞掉返回键，不允许退出锁机界面
    BackHandler { }

    // 计时结束（自然到点或紧急退出）时自动收起界面
    LaunchedEffect(timer.running) {
        if (!timer.running) onFinished()
    }

    val serviceAlive = remember { LockAccessibilityService.available }
    val adminActive = remember { LockAdminReceiver.isActive(context) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .systemBarsPadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                text = formatRemaining(timer.remainingMillis),
                color = Accent,
                fontSize = 72.sp,
                style = MaterialTheme.typography.displayLarge
            )
            Spacer(Modifier.height(12.dp))
            Text(
                text = timer.subjectName ?: stringResource(R.string.lock_title),
                color = TextPrimary,
                fontSize = 18.sp
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.lock_remaining),
                color = TextSecondary,
                fontSize = 14.sp
            )

            if (quoteEnabled) {
                Spacer(Modifier.height(28.dp))
                Text(
                    text = quote,
                    color = TextSecondary,
                    fontSize = 13.sp,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(28.dp))

            // 约束等级如实标注（Plan 决策 9）
            Text(
                text = stringResource(R.string.lock_constraint_best_effort),
                color = TextSecondary,
                fontSize = 12.sp,
                textAlign = TextAlign.Center
            )
            if (adminActive) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.lock_constraint_system),
                    color = TextSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }
            if (!serviceAlive) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.lock_service_unavailable),
                    color = TextSecondary,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(32.dp))
            EscapeButton()
        }
    }
}

/** 紧急退出：需 6 位 PIN + 每日配额 */
@Composable
private fun EscapeButton() {
    val context = LocalContext.current
    val timer by FocusTimerService.state.collectAsState()
    val settings = remember { ServiceLocator.settings(context) }
    var remaining by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val limit = settings.currentEscapeLimit()
        val used = settings.readEscapeUsage(todayKey())
        remaining = (limit - used).coerceAtLeast(0)
    }

    TextButton(onClick = { EscapeDialog.show(context) }) {
        Text(
            text = stringResource(R.string.lock_escape) + "（" + stringResource(R.string.escape_remaining, remaining) + "）",
            color = TextSecondary,
            fontSize = 14.sp
        )
    }
}

private fun formatRemaining(millis: Long): String {
    val totalSeconds = (millis / 1000L).coerceAtLeast(0L)
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.CHINA, "%02d:%02d", minutes, seconds)
}

private fun todayKey(): String {
    val cal = java.util.Calendar.getInstance()
    return String.format(
        Locale.CHINA,
        "%04d-%02d-%02d",
        cal.get(java.util.Calendar.YEAR),
        cal.get(java.util.Calendar.MONTH) + 1,
        cal.get(java.util.Calendar.DAY_OF_MONTH)
    )
}
