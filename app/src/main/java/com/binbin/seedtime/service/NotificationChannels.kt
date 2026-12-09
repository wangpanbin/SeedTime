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

    /** 版本更新。只在用户打开「每天自动检查」后才会有通知落到这个渠道 */
    const val UPDATE = "update"

    fun ensure(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return

        val timer = NotificationChannel(
            TIMER,
            "计时中",
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = "专注计时进行中的常驻通知"
            setShowBadge(false)
        }

        val reminder = NotificationChannel(
            REMINDER,
            "学习提醒",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "习惯学习、久坐护眼、遗忘回归与 D-Day 提醒"
        }

        manager.createNotificationChannel(timer)
        manager.createNotificationChannel(reminder)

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