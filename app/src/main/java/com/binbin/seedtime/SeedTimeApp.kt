package com.binbin.seedtime

import android.app.Application
import com.binbin.seedtime.service.NotificationChannels
import com.binbin.seedtime.service.reminder.ReminderScheduler

class SeedTimeApp : Application() {

    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensure(this)
        // 与 MainActivity 重复调用是安全的：KEEP 策略下不会重置周期
        ReminderScheduler.schedule(this)
    }
}
