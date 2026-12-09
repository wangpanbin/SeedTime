package com.binbin.seedtime.service.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * 「每天自动检查」的调度。
 *
 * 默认是关的：只有用户在设置里打开开关才会注册这个周期任务，
 * 关掉立即取消——所以「不点就不联网」这件事是结构上成立的，不靠自觉。
 *
 * 与 [com.binbin.seedtime.service.reminder.ReminderScheduler] 同款：
 * enqueueUniquePeriodicWork + KEEP，冷启动重复调用不会重置周期。
 */
object UpdateCheckScheduler {

    private const val WORK_NAME = "seedtime_update_check"

    /** 一天一次。版本更新不需要更频繁，WorkManager 周期下限是 15 分钟。 */
    private const val INTERVAL_HOURS = 24L

    fun setEnabled(context: Context, enabled: Boolean) {
        if (enabled) schedule(context) else cancel(context)
    }

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(INTERVAL_HOURS, TimeUnit.HOURS)
            // 首次延迟 1 小时：别让用户刚打开开关就立刻产生一次请求
            .setInitialDelay(1, TimeUnit.HOURS)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.MINUTES)
            .build()

        runCatching {
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
        }
    }

    fun cancel(context: Context) {
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
