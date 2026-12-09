package com.binbin.seedtime.service.lock

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.lock.ScheduledLockWindow
import com.binbin.seedtime.service.LockAccessibilityService
import com.binbin.seedtime.service.LockRuntime
import java.util.Calendar

/**
 * 定时锁机检查（周期性后台任务）。
 *
 * 刻意**不申请精确闹钟权限**，与现有提醒同一哲学：
 * 每 [ScheduledLockWindow.CHECK_PERIOD_MINUTES] 分钟看一次当前是否落在每日窗口内，
 * 落在窗口内就拉起既有锁机流程（白名单 + 无障碍拦截 + 锁机界面 + 通知）。
 *
 * 误差：窗口起点与实际生效时刻之间最多差一个检查周期，界面上如实标注，
 * 不能让人以为锁机会精确到分。
 */
class ScheduledLockWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val settings = ServiceLocator.settings(applicationContext)
        if (!settings.currentScheduledLockEnabled()) {
            releaseScheduledLock(settings)
            return Result.success()
        }
        if (!settings.isEscapePinConfigured()) {
            // 没有紧急退出 PIN 就不开锁机：否则用户会被自己的锁机关住（与手动开关同一规则）
            releaseScheduledLock(settings)
            return Result.success()
        }

        val (start, end) = settings.currentScheduledLockWindow()
        val window = ScheduledLockWindow.Window(start, end)
        val minuteOfDay = currentMinuteOfDay()
        if (ScheduledLockWindow.isWithin(window, minuteOfDay)) {
            engageScheduledLock(settings, window)
        } else {
            releaseScheduledLock(settings)
        }
        return Result.success()
    }

    /** 进入窗口：打开锁机并尽量把锁机界面拉到前台 */
    private suspend fun engageScheduledLock(
        settings: com.binbin.seedtime.data.repo.SettingsRepository,
        window: ScheduledLockWindow.Window
    ) {
        // 已在专注中就交给计时服务管，别把状态抢过来
        if (LockRuntime.active) {
            settings.setScheduledLockEngaged(true)
            return
        }
        val whitelist = settings.currentWhitelist()
        LockRuntime.setWhitelist(whitelist)
        LockRuntime.setActive(true)
        LockAccessibilityService.instance?.updateWhitelist(whitelist)
        LockAccessibilityService.instance?.setLockActive(true)
        settings.setScheduledLockEngaged(true)
        ScheduledLockNotifier.show(applicationContext, window)
    }

    /**
     * 离开窗口：只解除「定时锁机」自己开启的锁。
     * 计时服务开的锁由计时服务自己收，不能在这里抢着解。
     */
    private suspend fun releaseScheduledLock(settings: com.binbin.seedtime.data.repo.SettingsRepository) {
        if (!settings.isScheduledLockEngaged()) return
        settings.setScheduledLockEngaged(false)
        if (!com.binbin.seedtime.service.FocusTimerService.state.value.running) {
            LockRuntime.setActive(false)
            LockAccessibilityService.instance?.setLockActive(false)
            ScheduledLockNotifier.cancel(applicationContext)
        }
    }

    private fun currentMinuteOfDay(): Int {
        val cal = Calendar.getInstance()
        return ScheduledLockWindow.minuteOfDay(
            cal.get(Calendar.HOUR_OF_DAY),
            cal.get(Calendar.MINUTE)
        )
    }
}
