package com.binbin.seedtime.domain.update

/**
 * 版本号比较规则（纯 Kotlin，零 Android 依赖，JVM 可测）。
 *
 * 只认 `X.Y.Z`，可带 `v` 前缀与 `-suffix`：
 * - GitHub Release 的 tag 形如 `v1.0.1`
 * - 应用内 versionName 形如 `1.0.1`（或本地验证用的 `1.0.1-beta`）
 *
 * 数字按**数值**比较（`10.0.0 > 9.9.9`），不是字典序。数字段限长 9 位，避免 toInt 溢出。
 */
object VersionRules {

    private val PATTERN = Regex("""^[vV]?(\d{1,9})\.(\d{1,9})\.(\d{1,9})(?:[-+]([0-9A-Za-z.\-]+))?$""")

    data class Version(
        val major: Int,
        val minor: Int,
        val patch: Int,
        val suffix: String? = null
    ) {
        /** 与 app/build.gradle.kts 里 versionCode 的算法保持一致 */
        val code: Int get() = major * 10000 + minor * 100 + patch

        override fun toString(): String =
            "$major.$minor.$patch" + (suffix?.let { "-$it" } ?: "")
    }

    /** 解析失败返回 null，不抛异常——网络来的版本号一律当不可信输入处理 */
    fun parse(raw: String?): Version? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val match = PATTERN.matchEntire(text) ?: return null
        val major = match.groupValues[1].toIntOrNull() ?: return null
        val minor = match.groupValues[2].toIntOrNull() ?: return null
        val patch = match.groupValues[3].toIntOrNull() ?: return null
        return Version(major, minor, patch, match.groupValues[4].takeIf { it.isNotEmpty() })
    }

    /** 返回 -1 / 0 / 1；任一侧不可解析返回 null */
    fun compare(left: String?, right: String?): Int? {
        val a = parse(left) ?: return null
        val b = parse(right) ?: return null
        return compare(a, b)
    }

    fun compare(a: Version, b: Version): Int {
        if (a.major != b.major) return a.major.compareTo(b.major)
        if (a.minor != b.minor) return a.minor.compareTo(b.minor)
        if (a.patch != b.patch) return a.patch.compareTo(b.patch)
        // 数字段相同：正式版 > 预发布版（1.0.1 > 1.0.1-beta），同为空或同有后缀则按字典序
        return when {
            a.suffix == null && b.suffix == null -> 0
            a.suffix == null -> 1
            b.suffix == null -> -1
            else -> a.suffix.compareTo(b.suffix)
        }
    }

    /**
     * 远端最新版本是否比当前安装的更新。
     * 任一版本号不可解析时返回 false——宁可漏报，也不给用户一个「点了又什么都没有」的假更新。
     */
    fun isNewer(latest: String?, current: String?): Boolean = (compare(latest, current) ?: 0) > 0
}
