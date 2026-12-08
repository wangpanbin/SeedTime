package com.binbin.seedtime.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.binbin.seedtime.di.ServiceLocator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 开机广播接收器（Plan 极限档：重启后仍处于锁定状态）。
 *
 * 已核实：重启后 SystemClock.elapsedRealtime() 归零，无法用原锚点恢复；
 * 可靠做法是持久化「本次专注锚点」，开机时按墙钟算出剩余时长重建会话。
 *
 * 边界（如实说明）：剩余时长按墙钟计算，用户改系统时间可以绕过——
 * 这是「尽力而为」的恢复，不是安全边界。
 */
class BootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_MY_PACKAGE_REPLACED) return

        val pending = goAsync()
        val app = context.applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val settings = ServiceLocator.settings(app)
                val session = settings.readLockSession()
                if (session == null) return@launch

                val elapsed = System.currentTimeMillis() - session.startedAt
                val remaining = session.plannedMillis - elapsed
                if (remaining <= 0L) {
                    // 专注时间已经走完，清理会话即可
                    settings.clearLockSession()
                    return@launch
                }

                // 注意：不能用 apply { action = ... }——外层局部变量 action 会遮蔽
                // Intent 的 action 属性，编详期报 “val cannot be reassigned”。
                val svc = Intent(app, FocusTimerService::class.java)
                    .setAction(FocusTimerService.ACTION_RESTORE)
                    .apply {
                        putExtra(FocusTimerService.EXTRA_REMAINING_MILLIS, remaining)
                        putExtra(FocusTimerService.EXTRA_STARTED_AT, session.startedAt)
                        putExtra(FocusTimerService.EXTRA_SUBJECT_NAME, session.subjectName)
                        putExtra(FocusTimerService.EXTRA_LOCK, true)
                    }
                ContextCompat.startForegroundService(app, svc)
            } catch (e: Exception) {
                android.util.Log.w("SeedTime", "开机恢复锁机失败: " + e.message)
            } finally {
                pending.finish()
            }
        }
    }
}
