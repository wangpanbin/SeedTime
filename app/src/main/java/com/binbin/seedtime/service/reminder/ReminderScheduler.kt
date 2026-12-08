package com.binbin.seedtime.service.reminder

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.util.concurrent.TimeUnit

/**
 * 提醒调度（Plan V3：全部走 WorkManager 周期任务）。
 *
 * 用 enqueueUniquePeriodicWork + KEEP：
 * 每次 App 启动都调用 schedule() 也不会重置周期，避免「一开 App 就把提醒往后推」。
 */
object ReminderScheduler {

    private const val WORK_NAME = "seedtime_reminder"

    /** 30 分钟一轮。WorkManager 周期任务的下限是 15 分钟，30 分钟既能及时提醒又不耗电。 */
    private const val INTERVAL_MINUTES = 30L

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<ReminderWorker>(INTERVAL_MINUTES, TimeUnit.MINUTES)
            // 首次延迟 1 分钟：App 冷启动时不要立刻弹提醒
            .setInitialDelay(1, TimeUnit.MINUTES)
            .setBackoffCriteria(BackoffPolicy.LINEAR, 10, TimeUnit.MINUTES)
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
