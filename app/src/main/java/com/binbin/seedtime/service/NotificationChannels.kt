package com.binbin.seedtime.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build
import com.binbin.seedtime.R

/** 通知渠道。分类清晰，用户可各自关闭（Plan 决策 14：每类提醒独立开关）。 */
object NotificationChannels {

    const val TIMER = "timer"
    const val REMINDER = "reminder"

    /** 一次专注自然到点时的提示音与震动。渠道独立，用户可在系统里单独关掉 */
    const val FOCUS_DONE = "focus_done"

    /** 版本更新。只在用户打开「每天自动检查」后才会有通知落到这个渠道 */
    const val UPDATE = "update"

    fun ensure(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val timer = NotificationChannel(
            TIMER,
            context.getString(R.string.notification_channel_timer),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = context.getString(R.string.notification_channel_timer_desc)
            setShowBadge(false)
        }

        val reminder = NotificationChannel(
            REMINDER,
            context.getString(R.string.notification_channel_reminder),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notification_channel_reminder_desc)
        }

        manager.createNotificationChannel(timer)
        manager.createNotificationChannel(reminder)

        val focusDone = NotificationChannel(
            FOCUS_DONE,
            context.getString(R.string.notification_channel_focus_done),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notification_channel_focus_done_desc)
            enableVibration(true)
        }
        manager.createNotificationChannel(focusDone)

        val update = NotificationChannel(
            UPDATE,
            context.getString(R.string.notification_channel_update),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = context.getString(R.string.notification_channel_update_desc)
        }
        manager.createNotificationChannel(update)
    }
}