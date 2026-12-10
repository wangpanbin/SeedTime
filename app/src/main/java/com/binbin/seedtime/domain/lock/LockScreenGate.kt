package com.binbin.seedtime.domain.lock

/**
 * 锁屏专注页的「这是锁机模式还是展示模式」判定。
 *
 * 为什么值得单独一个函数：屏幕上是否吞掉返回键、解锁要不要收起页面、服务要不要拉起，
 * 全看这一个布尔。以前它在页面渲染、Activity 的解锁广播、服务拉起三处各推导一次，
 * 漏掉其中一项（实际就漏过「定时锁机」）就会出现「页面在渲染锁机 UI，却能一键脱身」。
 *
 * 三个来源缺一不可：
 * - [lockActive]：计时状态里的锁机标记；
 * - [runtimeLocked]：进程级运行时标记（无障碍服务与计时服务的就位顺序不确定）；
 * - [scheduledEngaged]：定时锁机窗口是否生效（它没有计时也会上锁）。
 *
 * 纯函数，JVM 可测；判定源由调用方提供，所以 domain 不需要认识 `LockRuntime` 或 DataStore。
 */
fun isLockMode(
    lockActive: Boolean,
    runtimeLocked: Boolean,
    scheduledEngaged: Boolean
): Boolean = lockActive || runtimeLocked || scheduledEngaged
