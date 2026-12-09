package com.binbin.seedtime.service.update

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.binbin.seedtime.R
import com.binbin.seedtime.data.repo.UpdateResult
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.update.ReleaseParser
import com.binbin.seedtime.service.NotificationChannels

/**
 * 每日检查更新（仅在用户打开「每天自动检查」后才存在）。
 *
 * 永远返回 success：检查更新失败不是「任务失败」，不需要 WorkManager 反复重试轰炸网络与电量。
 * 关掉开关后可能还有一次已排队的执行，这里再读一次设置，关着就直接取消任务。
 */
class UpdateCheckWorker(
    context: Context,
    params: WorkerParameters
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val settings = ServiceLocator.settings(context)

        if (!settings.currentUpdateAutoCheck()) {
            UpdateCheckScheduler.cancel(context)
            return Result.success()
        }

        val result = ServiceLocator.update(context).check()
        settings.setLastUpdateCheckAt(System.currentTimeMillis())
        if (result is UpdateResult.Available) notify(context, result)
        return Result.success()
    }

    /**
     * 有新版本就发通知，点通知直接进浏览器下载页。
     *
     * @SuppressLint：权限在 [notificationsAllowed] 里已显式检查（含 POST_NOTIFICATIONS），
     * lint 无法跟踪这层关联，与 ReminderWorker / AchievementSync 同款处理。
     */
    @android.annotation.SuppressLint("MissingPermission")
    private fun notify(context: Context, available: UpdateResult.Available) {
        if (!notificationsAllowed(context)) return

        val url = available.payload.apkUrl
            ?: available.payload.htmlUrl
            ?: ReleaseParser.RELEASES_PAGE
        val open = PendingIntent.getActivity(
            context,
            NOTIFICATION_ID,
            Intent(Intent.ACTION_VIEW, Uri.parse(url)),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        NotificationChannels.ensure(context)
        val text = context.getString(R.string.notification_update_text, available.payload.version)
        val notification = NotificationCompat.Builder(context, NotificationChannels.UPDATE)
            .setSmallIcon(R.drawable.ic_stat_seed)
            .setContentTitle(context.getString(R.string.notification_update_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        // 固定 id：同一天多次检查只覆盖同一条通知，不会刷屏
        runCatching { NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification) }
    }

    private fun notificationsAllowed(context: Context): Boolean = runCatching {
        // Android 13+ 需要 POST_NOTIFICATIONS；未授予时静默跳过，不报异常
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        val manager = context.getSystemService(NotificationManager::class.java)
        granted && manager != null && manager.areNotificationsEnabled()
    }.getOrDefault(false)

    companion object {
        private const val NOTIFICATION_ID = 5001
    }
}
