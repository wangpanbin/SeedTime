package com.binbin.seedtime.domain.dday

/**
 * D-Day 类型。
 *
 * `key` 是**落库与导出用的稳定标识**，展示名在 `strings.xml`（`dday_kind_*`）——
 * 领域层不写中文，界面文案不落库。改动前 D-Day 直接用中文当存储值，
 * 导致「换个说法就要迁移整库」。
 *
 * 兼容：旧版本已经把「考研 / 四六级 / 期末」写进了数据库与导出文件，
 * [from] 两种都认，所以升级后老数据照样显示正确，**不需要数据迁移**。
 * 新写入一律用 [key]。
 */
enum class DdayKind(val key: String) {
    POSTGRAD("postgrad"),
    CET("cet"),
    FINAL("final");

    companion object {
        val DEFAULT = POSTGRAD

        /** 旧版本直接存中文，这里作为迁移别名保留 */
        private const val LEGACY_POSTGRAD = "考研"
        private const val LEGACY_CET = "四六级"
        private const val LEGACY_FINAL = "期末"

        /** 把库里的值（新 key 或旧中文）解析成枚举；认不出时落到 [DEFAULT]，不崩也不丢行 */
        fun from(stored: String?): DdayKind = when (stored) {
            POSTGRAD.key, LEGACY_POSTGRAD -> POSTGRAD
            CET.key, LEGACY_CET -> CET
            FINAL.key, LEGACY_FINAL -> FINAL
            else -> DEFAULT
        }
    }
}
