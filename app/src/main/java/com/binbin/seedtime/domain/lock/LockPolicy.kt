package com.binbin.seedtime.domain.lock

/**
 * 约束等级——UI 用不同徽章如实标注（Plan 决策 9）。
 * 落文案到 UI 层：领域层只给枚举，展示名由 `strings.xml` 提供。
 */
enum class ConstraintLevel {
    /** 系统强制：Device Admin 未停用前系统阻止卸载 */
    SYSTEM_ENFORCED,

    /** 尽力而为：检测 + 遮挡 + 顶回，可被绕过 */
    BEST_EFFORT
}

/** 拦截判定原因。只作诊断信息，文案不属于领域层 */
enum class BlockReason {
    /** 拿不到前台包名（如无障碍事件缺字段） */
    UNKNOWN_FOREGROUND,

    /** 本 App / 系统 UI / 输入法这类必需应用 */
    SYSTEM_APP,

    /** 命中用户白名单 */
    WHITELISTED,

    /** 已离开白名单，因此拦截 */
    LEFT_WHITELIST
}

/** 拦截判定结果 */
data class BlockDecision(
    val blocked: Boolean,
    val level: ConstraintLevel,
    val reason: BlockReason
)

/**
 * 白名单判定。
 *
 * 拦截是「高摩擦软锁」——检测到切出后遮挡并顶回，但消费级 Android 无系统级禁用他 App 的 API
 * （setPackagesSuspended 等需 device owner）。UI 必须如实标注为「尽力而为」。
 */
object WhitelistPolicy {

    /**
     * 永远允许的包：本 App 自身、系统 UI、输入法、锁屏。
     * 注意：不包含设置页——锁机期间打开设置就能强停本应用，等于绕过锁机。
     * 需要在专注时用设置的用户，必须在白名单里显式勾选。
     */
    private val ALWAYS_ALLOWED = setOf(
        "com.binbin.seedtime",
        "com.android.systemui",
        "com.android.inputmethod.latin",
        "com.android.inputmethod"
    )

    fun isAlwaysAllowed(packageName: String): Boolean =
        packageName in ALWAYS_ALLOWED || packageName.startsWith("com.android.inputmethod.")

    /**
     * @param foregroundPackage 当前前台 App 包名
     * @param whitelist 用户白名单
     */
    fun evaluate(foregroundPackage: String?, whitelist: Set<String>): BlockDecision {
        if (foregroundPackage == null) {
            return BlockDecision(false, ConstraintLevel.BEST_EFFORT, BlockReason.UNKNOWN_FOREGROUND)
        }
        if (isAlwaysAllowed(foregroundPackage)) {
            return BlockDecision(false, ConstraintLevel.BEST_EFFORT, BlockReason.SYSTEM_APP)
        }
        if (foregroundPackage in whitelist) {
            return BlockDecision(false, ConstraintLevel.BEST_EFFORT, BlockReason.WHITELISTED)
        }
        return BlockDecision(
            blocked = true,
            level = ConstraintLevel.BEST_EFFORT,
            reason = BlockReason.LEFT_WHITELIST
        )
    }
}

/**
 * 紧急退出配额（Plan 默认项：每天 3 次，跨自然日重置）。
 * 使用紧急退出同样作废本次专注并中断连击。
 */
class EscapeQuota(private val limitPerDay: Int) {

    data class State(val usedDate: String, val usedCount: Int)

    fun remaining(state: State, today: String): Int {
        val used = if (state.usedDate == today) state.usedCount else 0
        return (limitPerDay - used).coerceAtLeast(0)
    }

    fun canEscape(state: State, today: String): Boolean = remaining(state, today) > 0

    /** 消耗一次配额，返回新的状态 */
    fun consume(state: State, today: String): State {
        val used = if (state.usedDate == today) state.usedCount else 0
        return State(today, used + 1)
    }
}

/**
 * 违规处理（Plan 决策 8）：拦截 + 记违规 + 本次专注作废 + 连击中断。
 * 不做「当日锁死」——那会把用户逼到直接卸载 App。
 */
object ViolationPolicy {

    const val STATUS_ABORTED = "ABORTED"
    const val STATUS_COMPLETED = "COMPLETED"

    /** 本次专注是否因违规而作废 */
    fun shouldAbort(violationCount: Int): Boolean = violationCount > 0

    /** 最终落库状态 */
    fun finalStatus(violationCount: Int): String =
        if (shouldAbort(violationCount)) STATUS_ABORTED else STATUS_COMPLETED

    /** 违规后连击是否中断 */
    fun breaksStreak(violationCount: Int): Boolean = violationCount > 0
}
