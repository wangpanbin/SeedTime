package com.binbin.seedtime.service

import android.app.admin.DeviceAdminReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

/**
 * 设备管理员接收器（Plan 极限档）。
 *
 * 已核实：
 * - 激活后系统**强制要求先在设置里停用管理员才能卸载**——这是消费级 Android 上唯一
 *   真正「系统强制」的锁机保障，UI 标注为「系统强制」。
 * - lockNow() 消费级可用且未弃用；wipeData() 也可用但本 App 不使用（风险过高）。
 * - resetPassword() 自 Android 11 起对 targetSdk≥24 抛 SecurityException，不可用。
 */
class LockAdminReceiver : DeviceAdminReceiver() {

    override fun onEnabled(context: Context, intent: Intent) = Unit

    override fun onDisabled(context: Context, intent: Intent) {
        // 管理员被停用：锁机强制保障解除，记录日志
        android.util.Log.w("SeedTime", "设备管理员已停用，防卸载保障解除")
    }

    companion object {
        /** 设备管理员是否已激活 */
        fun isActive(context: Context): Boolean {
            val manager = context.getSystemService(android.app.admin.DevicePolicyManager::class.java)
                ?: return false
            val admins = manager.activeAdmins ?: return false
            return admins.any { it.packageName == context.packageName }
        }

        /** 强制锁屏。消费级可用。 */
        fun lockNow(context: Context): Boolean {
            val manager = context.getSystemService(android.app.admin.DevicePolicyManager::class.java)
                ?: return false
            return runCatching { manager.lockNow() }.isSuccess
        }

        /** 打开设备管理员激活页 */
        fun adminIntent(context: Context): Intent = Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
            putExtra(android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN, LockAdminReceiver::class.java)
        }

        /** 打开设备管理员管理页（系统「停用」入口所在处） */
        fun deactivateIntent(context: Context): Intent =
            Intent(android.app.admin.DevicePolicyManager.ACTION_ADD_DEVICE_ADMIN).apply {
                putExtra(
                    android.app.admin.DevicePolicyManager.EXTRA_DEVICE_ADMIN,
                    LockAdminReceiver::class.java
                )
            }
    }
}