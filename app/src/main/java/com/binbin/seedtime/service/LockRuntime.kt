package com.binbin.seedtime.service

/**
 * 锁机运行时状态：计时服务与无障碍服务之间的唯一共享状态。
 *
 * 为什么要这个对象：两个服务分属各自的绑定生命周期，谁先启动都不一定——
 * 无障碍服务可能被系统杀掉后重建，也可能在用户刚授予权限时还没连上。
 * 如果只在「计时开始那一刻」把状态推给无障碍服务实例，实例尚未连接就会丢锁。
 * 因此把状态放在进程级单例里，无障碍服务每次处理事件时直接读，天然自愈。
 *
 * 进程被杀后状态归零：此时计时服务也会从持久化的锁机会话恢复，并重新置位。
 */
object LockRuntime {

    /** 当前是否处于锁定状态（专注进行中且设置里启用了锁机） */
    @Volatile
    var active: Boolean = false
        private set

    /** 白名单包名集合 */
    @Volatile
    var whitelist: Set<String> = emptySet()
        private set

    /** 无障碍服务是否已连接（用于 UI 如实提示「拦截服务未开启」） */
    @Volatile
    var accessibilityConnected: Boolean = false

    fun setActive(value: Boolean) {
        active = value
    }

    fun setWhitelist(packages: Set<String>) {
        whitelist = packages
    }

    fun onServiceConnected() {
        accessibilityConnected = true
    }

    fun onServiceDisconnected() {
        accessibilityConnected = false
        active = false
    }
}
