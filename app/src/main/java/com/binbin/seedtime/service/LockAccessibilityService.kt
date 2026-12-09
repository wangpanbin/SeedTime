package com.binbin.seedtime.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import com.binbin.seedtime.data.repo.ThemePrefs
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.lock.WhitelistPolicy
import com.binbin.seedtime.ui.theme.SeedPalettes
import java.lang.ref.WeakReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 无障碍拦截服务（Plan 决策 2：路线 A——无障碍实时检测 + 悬浮窗覆盖 + performGlobalAction 顶回）。
 *
 * 关键约束（已核实）：
 * - Android 10+ 后台启动 Activity（BAL）官方例外清单**不含**无障碍服务，
 *   所以「拉 Activity 顶回」不可靠；本服务以**悬浮窗覆盖**为主，
 *   performGlobalAction(GLOBAL_ACTION_HOME) 作为顶回手段（官方文档确认随时可执行）。
 * - 消费级 Device Admin 无 setPackagesSuspended 等系统级禁用他 App 的权限，
 *   因此本方案是**高摩擦软锁**，UI 必须标注为「尽力而为」。
 */
class LockAccessibilityService : AccessibilityService() {

    companion object {
        // 静态字段直接持有服务实例会经 服务→overlay View 链住 Context，lint 报 StaticFieldLeak 内存泄漏；
        // 改用弱引用持有。系统绑定期间无障碍服务不会被回收，不影响调用时机。
        @Volatile
        private var instanceRef: WeakReference<LockAccessibilityService>? = null

        /** 服务实例（弱引用持有，避免静态字段泄漏 Context） */
        val instance: LockAccessibilityService?
            get() = instanceRef?.get()

        // 服务可用状态：唯一事实源是这条 StateFlow。
        // 界面订阅它，而不是在组合期读一次快照——用户在系统设置里开关无障碍服务后
        // 回到应用，界面要立刻跟着变，否则会出现「服务已绑定却仍显示拦截服务未开启」。
        private val _available = MutableStateFlow(false)

        /** 服务是否处于可用状态（可观察）——被系统杀后回调中断，此处用于降级提示 */
        val availableFlow: StateFlow<Boolean> = _available.asStateFlow()

        /** 同步读取点：与 [availableFlow] 同源，不是第二个事实源 */
        val available: Boolean
            get() = _available.value
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var overlay: View? = null
    private var lastPackage: String? = null

    /** 桌面（HOME）类包名：顶回后的落点，不应被判为违规目标 */
    private val homePackages: Set<String> by lazy { resolveHomePackages() }

    override fun onServiceConnected() {
        instanceRef = WeakReference(this)
        _available.value = true
        LockRuntime.onServiceConnected()
        scope.launch {
            val stored = ServiceLocator.settings(this@LockAccessibilityService).lockWhitelist.first()
            // 若计时服务已先行推送过白名单，以运行时值为准（那是本次专注真正生效的集合）
            if (LockRuntime.whitelist.isEmpty()) LockRuntime.setWhitelist(stored)
        }
    }

    override fun onAccessibilityEvent(event: android.view.accessibility.AccessibilityEvent?) {
        if (event?.eventType != android.view.accessibility.AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString() ?: return
        if (pkg == lastPackage) return
        lastPackage = pkg

        // 只在锁机生效时才拦截。状态直接读进程级单例：
        // 无障碍服务可能在计时开始之后才连接，推模式会丢锁，读模式不会。
        if (!LockRuntime.active) {
            hideOverlay()
            return
        }

        // 自身与桌面永远放行，否则顶回之后会把自己拦死
        if (pkg == packageName || pkg in homePackages) {
            hideOverlay()
            return
        }

        val decision = WhitelistPolicy.evaluate(pkg, LockRuntime.whitelist)
        if (!decision.blocked) {
            hideOverlay()
            return
        }

        android.util.Log.i("SeedTime", "拦截切出: " + pkg)
        // 1) 悬浮窗覆盖（不依赖 BAL 例外，最稳）
        showOverlay()
        // 2) 顶回：performGlobalAction 官方声明随时可执行
        performGlobalAction(AccessibilityService.GLOBAL_ACTION_HOME)
        // 3) 记违规并作废本次专注
        FocusTimerService.current()?.registerViolation(pkg)
    }

    override fun onInterrupt() = Unit

    override fun onDestroy() {
        _available.value = false
        instanceRef = null
        LockRuntime.onServiceDisconnected()
        hideOverlay()
        super.onDestroy()
    }

    /** 由计时服务在锁机生效时调用 */
    fun setLockActive(active: Boolean) {
        LockRuntime.setActive(active)
        if (!active) hideOverlay()
    }

    /** 由计时服务在白名单变更时调用 */
    fun updateWhitelist(packages: Set<String>) {
        LockRuntime.setWhitelist(packages)
    }

    private fun resolveHomePackages(): Set<String> {
        val out = HashSet<String>()
        out.add("com.android.launcher")
        out.add("com.android.launcher3")
        out.add("com.google.android.apps.nexuslauncher")
        try {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.queryIntentActivities(
                    intent,
                    PackageManager.ResolveInfoFlags.of(0L)
                )
            } else {
                @Suppress("DEPRECATION")
                packageManager.queryIntentActivities(intent, 0)
            }
            list.forEach { out.add(it.activityInfo.packageName) }
        } catch (_: Throwable) {
            // 取不到桌面包名时保留内置兜底值，不阻断服务
        }
        return out
    }

    /**
     * 悬浮窗覆盖。TYPE_ACCESSIBILITY_OVERLAY 由无障碍服务自身提供，
     * 不需要 SYSTEM_ALERT_WINDOW 权限，也就不受 BAL 限制。
     *
     * 覆盖层设为 NOT_TOUCHABLE：只做视觉遮挡，不吞掉系统手势，
     * 避免某些 ROM 上把用户彻底困死（与「尽力而为」的标注一致）。
     */
    private fun showOverlay() {
        if (overlay != null) return
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
        }

        // 颜色取当前主题的**深色**表：遮罩与锁机全屏页保持同一个底色（见 ADR-0001）。
        // 这里是原生 View，不能用 Compose 的 @Composable 取色，所以统一走纯 Kotlin 的 SeedPalettes。
        val palette = SeedPalettes.darkOf(ThemePrefs.read(this).themeId)
        val view = TextView(this).apply {
            setBackgroundColor(palette.bg.toInt())
            text = getString(com.binbin.seedtime.R.string.lock_overlay_text)
            textSize = 16f
            setTextColor(palette.textPrimary.toInt())
            gravity = Gravity.CENTER
        }

        runCatching {
            windowManager.addView(view, params)
            overlay = view
        }
    }

    private fun hideOverlay() {
        val view = overlay ?: return
        overlay = null
        runCatching { windowManager.removeView(view) }
    }

    private val windowManager: WindowManager
        get() = getSystemService(Context.WINDOW_SERVICE) as WindowManager
}
