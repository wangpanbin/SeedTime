package com.binbin.seedtime

import android.app.Application
import com.binbin.seedtime.data.repo.ThemePrefs
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.task.RepeatExpander
import com.binbin.seedtime.service.NotificationChannels
import com.binbin.seedtime.service.lock.ScheduledLockScheduler
import com.binbin.seedtime.service.reminder.ReminderScheduler
import com.binbin.seedtime.service.update.UpdateCheckScheduler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class SeedTimeApp : Application() {

    override fun onCreate() {
        super.onCreate()

        // 主题默认值的「一次性」决定：镜像为空时（首次安装 / 从旧版本升级后第一次启动）
        // 读一次 DataStore，判断该落「深色」（老用户，画面零变化）还是「跟随系统」（新安装）。
        //
        // 这里刻意 runBlocking：窗口底色必须在第一帧之前确定，否则会看到一帧默认色跳到用户色。
        // 代价是首次启动主线程上一次很小的 IO；needsBootstrap 是纯 SharedPreferences 读，
        // 之后的每次启动都走快速路径，不会再进 runBlocking。取舍见 docs/adr/0001-theme-and-appearance.md。
        if (ThemePrefs.needsBootstrap(this)) {
            runBlocking(Dispatchers.IO) {
                ServiceLocator.settings(this@SeedTimeApp).bootstrapTheme()
            }
        }

        NotificationChannels.ensure(this)
        // 与 MainActivity 重复调用是安全的：KEEP 策略下不会重置周期
        ReminderScheduler.schedule(this)

        // 检查更新默认关闭，只有用户打开过开关才注册周期任务。
        // 读设置要 IO，所以丢到后台；WorkManager 在任意线程调用都安全。
        appScope.launch {
            runCatching {
                val settings = ServiceLocator.settings(this@SeedTimeApp)
                if (settings.currentUpdateAutoCheck()) {
                    UpdateCheckScheduler.schedule(this@SeedTimeApp)
                }
                // 定时锁机：开关开着就注册周期检查（KEEP 策略，重复注册无害）
                if (settings.currentScheduledLockEnabled()) {
                    ScheduledLockScheduler.schedule(this@SeedTimeApp)
                }
                // 重复任务：启动时把到期的模板展开成今天的实例（幂等）
                ServiceLocator.tasks(this@SeedTimeApp)
                    .expandRepeatingTasks(RepeatExpander.startOfDay(System.currentTimeMillis()))
            }
        }
    }

    private companion object {
        /** 启动期一次性任务用的轻量作用域，不持有 Activity/String 引用 */
        val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    }
}
