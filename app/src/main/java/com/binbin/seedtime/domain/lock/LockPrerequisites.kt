package com.binbin.seedtime.domain.lock

/**
 * 锁机开启的前置条件。
 *
 * 存在意义：没有紧急退出 PIN 就打开锁机，用户会被自己的锁机永久关在里面
 * ——这是一次真实发生过的损失，规则必须写在领域层并被单测卡住，
 * 而不能只靠界面记得去掉一个开关。
 */
object LockPrerequisites {

    /** 紧急退出每日配额的下限。允许设成 0 等于彻底关掉退出通道，所以下限是 1。 */
    const val ESCAPE_LIMIT_MIN = 1

    const val ESCAPE_LIMIT_MAX = 10

    /** 设置页与锁机配置页共用这一个量程，两处看到的数字不会打架 */
    val ESCAPE_LIMIT_RANGE: IntRange = ESCAPE_LIMIT_MIN..ESCAPE_LIMIT_MAX

    /** 是否允许打开锁机 */
    enum class Gate {
        ALLOWED,

        /** 还没设置紧急退出 PIN */
        PIN_REQUIRED,

        /** 每日配额不在合法区间 */
        QUOTA_INVALID
    }

    /**
     * @param pinConfigured 是否已经设置了紧急退出 PIN（只存哈希，判空即可）
     * @param escapeLimitPerDay 当前每日配额
     */
    fun evaluate(pinConfigured: Boolean, escapeLimitPerDay: Int): Gate = when {
        !pinConfigured -> Gate.PIN_REQUIRED
        escapeLimitPerDay !in ESCAPE_LIMIT_RANGE -> Gate.QUOTA_INVALID
        else -> Gate.ALLOWED
    }

    fun canEnableLock(pinConfigured: Boolean, escapeLimitPerDay: Int): Boolean =
        evaluate(pinConfigured, escapeLimitPerDay) == Gate.ALLOWED

    /** 把任意输入夹进合法区间（读老设置时用，0 会被抬到 1） */
    fun normalizeQuota(value: Int): Int = value.coerceIn(ESCAPE_LIMIT_MIN, ESCAPE_LIMIT_MAX)
}
