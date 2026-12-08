package com.binbin.seedtime.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * 系统时间变更广播接收器（Plan：防改系统时间——尽力而为的风控提示，不是安全边界）。
 *
 * 已核实的绕过路径：改完改回、先杀进程再改、关机状态改、卸载重装。
 * 因此本接收器只负责**标记降级并计数**，绝不承诺「不可绕过」。
 */
class TimeChangeReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action != Intent.ACTION_TIME_CHANGED && action != Intent.ACTION_TIMEZONE_CHANGED) return
        android.util.Log.w("SeedTime", "检测到系统时间/时区变更：$action")
        FocusTimerService.current()?.let { service ->
            service.registerViolation("__time_changed__")
        }
    }
}