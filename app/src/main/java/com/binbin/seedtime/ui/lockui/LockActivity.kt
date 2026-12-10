package com.binbin.seedtime.ui.lockui

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.lifecycleScope
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.lock.isLockMode
import com.binbin.seedtime.domain.timer.TimerState
import com.binbin.seedtime.service.FocusTimerService
import com.binbin.seedtime.service.LockRuntime
import com.binbin.seedtime.ui.theme.LockScreenField
import com.binbin.seedtime.ui.theme.SeedTimeThemeFromSettings
import com.binbin.seedtime.ui.theme.applyWindowTint
import kotlinx.coroutines.launch
import java.lang.ref.WeakReference

/**
 * 锁屏专注页（一个 Activity，两种模式）。
 *
 * 两种模式由**计时状态推导**，不靠 Intent extra——多一个入参就多一种「传错了」的可能：
 * - 锁机模式：`timer.lockActive || LockRuntime.active || 定时锁机生效`。
 *   吞返回键、保留约束标注与 PIN 紧急退出，退出只能走紧急退出；
 * - 展示模式：其余情况。返回键 / 上下滑动 / **解锁**都会收起它，绝不阻断用户用手机。
 *
 * 本页只负责「画」与「窗口」。「拉不拉起」「解锁要不要收起」都是
 * `FocusTimerService` 的职责：熄屏时本页先 `onStop`、`SCREEN_OFF` 才到，在这里注册接收器
 * 永远慢一拍（真机实测确认过），而服务在整个专注期间都活着。
 *
 * targetSdk 36 的连带要求（已核实）：
 * - 预测性返回默认开启，onBackPressed 不再被调用——返回键必须用 BackHandler 拦截；
 * - 无边框显示不可关闭，所以用 systemBarsPadding() 自行处理 inset。
 *
 * 关于「熄屏后仍可见」的实话（见 docs/locking-capability.md）：真正的 AOD 由 OEM 独占渲染，
 * 第三方画不进去。我们能做的是三件事：① 屏幕常亮时一直显示；② 亮屏时尽力把本页拉到锁屏之上；
 * ③ 把进度做进通知（Android 16 起可被提升为 Live Update，在锁屏/AOD 上整条展开）。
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

        /** 当前是否已有存活实例（服务侧据此避免重复拉起） */
        fun isShowing(): Boolean = currentRef?.get() != null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        currentRef = WeakReference(this)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        applyWindowTint(forceDark = true)
        // 窗口底色必须等于页面底（WindowTint 的不变量），而这个页面画的是近黑底而不是
        // 常规深色页面底，所以要把启动帧那一层再盖成同一个色。
        window?.setBackgroundDrawable(LockScreenField.BASE.toInt().toDrawable())

        // 常亮开关（默认开，与旧版行为一致）。读设置要等 DataStore，所以走协程后补 flag。
        lifecycleScope.launch {
            val keepOn = ServiceLocator.settings(this@LockActivity).currentKeepScreenOnFocus()
            if (keepOn) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        setContent {
            // 锁屏页固定深色（只跟随柔光色组）：浅色锁机会失去阻断感，
            // 且锁机常发生在夜里，整屏白底刺眼。见 docs/adr/0001-theme-and-appearance.md。
            SeedTimeThemeFromSettings(forceDark = true) {
                LockScreenRoute(onFinished = { finish() })
            }
        }
    }

    override fun onDestroy() {
        // 只清理自己：finishCurrent 可能已经清过，另一个实例也可能已接管
        if (currentRef?.get() === this) currentRef = null
        super.onDestroy()
    }
}

/**
 * 锁机模式的唯一定义见 `domain/lock/LockScreenGate.kt`。
 * 这里只把 UI 侧能拿到的两个来源（计时状态 + 进程级标记）与设置流拼起来——
 * 页面渲染与返回键判定用的是同一份语义，服务侧也调同一个函数。
 */
internal fun isLockScreenMode(state: TimerState, scheduledEngaged: Boolean): Boolean =
    isLockMode(
        lockActive = state.lockActive,
        runtimeLocked = LockRuntime.active,
        scheduledEngaged = scheduledEngaged
    )

/** 页面路由：把状态订阅与导航决策从 Activity 里分出来，Activity 只剩窗口与生命周期。 */
@Composable
private fun LockScreenRoute(onFinished: () -> Unit) {
    val context = LocalContext.current
    val timer by FocusTimerService.state.collectAsState()
    val settings = remember { ServiceLocator.settings(context) }
    val quoteEnabled by settings.quoteEnabled.collectAsState(initial = true)
    val scheduledEngaged by settings.scheduledLockEngaged.collectAsState(initial = false)
    val scheduledStart by settings.scheduledLockStart.collectAsState(initial = 23 * 60)
    val scheduledEnd by settings.scheduledLockEnd.collectAsState(initial = 7 * 60)
    val lockMode = isLockScreenMode(timer, scheduledEngaged)

    // 锁机模式：预测性返回必须吞掉，不允许退出锁机界面。
    // 展示模式：返回键就是「收起」，不给它任何别的含义。
    BackHandler(enabled = true) {
        if (!lockMode) onFinished()
    }

    // 计时结束（自然到点或紧急退出）时自动收起。
    // 定时锁机期间没有计时，不能因为「没在跑」就自己关掉。
    LaunchedEffect(timer.running, scheduledEngaged) {
        if (!timer.running && !scheduledEngaged) onFinished()
    }

    FocusLockScreen(
        timer = timer,
        lockMode = lockMode,
        quoteEnabled = quoteEnabled,
        scheduledEngaged = scheduledEngaged,
        scheduledWindow = scheduledStart to scheduledEnd,
        onDismiss = onFinished
    )
}
