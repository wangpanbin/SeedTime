package com.binbin.seedtime.service.lock

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.binbin.seedtime.R
import com.binbin.seedtime.domain.lock.ScheduledLockWindow
import com.binbin.seedtime.service.NotificationChannels
import com.binbin.seedtime.ui.lockui.LockActivity
import java.util.concurrent.TimeUnit

/** 定时锁机的周期任务注册。用 KEEP 策略，重复调用不会重置周期。 */
object ScheduledLockScheduler {

    private const val WORK_NAME = "seedtime_scheduled_lock"

    fun schedule(context: Context) {
        val request = PeriodicWorkRequestBuilder<ScheduledLockWorker>(
            ScheduledLockWindow.CHECK_PERIOD_MINUTES.toLong(),
            TimeUnit.MINUTES
        ).build()
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    fun cancel(context: Context) {
        WorkManager.getInstance(context.applicationContext).cancelUniqueWork(WORK_NAME)
    }
}

/**
 * 定时锁机的常驻通知。
 *
 * 为什么不直接拉 Activity：Android 10+ 后台启动界面受限，拉不起来也不能让锁机失效——
 * 拦截本身在无障碍覆盖层，通知只是「回到锁机界面」的入口。
 */
object ScheduledLockNotifier {

    private const val NOTIFICATION_ID = 1002

    // 通知权限可能被拒（或未授予）；锁机本身不依赖它，所以失败就静默放过
    @android.annotation.SuppressLint("MissingPermission")
    fun show(context: Context, window: ScheduledLockWindow.Window) {
        val open = PendingIntent.getActivity(
            context,
            1,
            Intent(context, LockActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, NotificationChannels.TIMER)
            .setSmallIcon(R.drawable.ic_stat_seed)
            .setContentTitle(context.getString(R.string.scheduled_lock_notification_title))
            .setContentText(
                context.getString(
                    R.string.scheduled_lock_notification_text,
                    formatMinute(window.startMinute),
                    formatMinute(window.endMinute)
                )
            )
            .setOngoing(true)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .build()
        // 通知权限被拒时不能崩：锁机本身仍然生效
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        }
        // 尽力把锁机界面拉到前台（后台启动可能被系统拒绝，失败不影响锁机）
        runCatching {
            context.startActivity(
                Intent(context, LockActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            )
        }
        // 通知栏点不到时至少还有锁机界面；两者都失败就只剩无障碍拦截
    }

    fun cancel(context: Context) {
        runCatching {
            NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
        }
    }

    private fun formatMinute(minute: Int): String =
        String.format(java.util.Locale.CHINA, "%02d:%02d", minute / 60, minute % 60)
}
