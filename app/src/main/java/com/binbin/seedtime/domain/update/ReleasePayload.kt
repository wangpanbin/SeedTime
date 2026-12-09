package com.binbin.seedtime.domain.update

import org.json.JSONObject

/**
 * GitHub「最新 Release」载荷——只保留应用真正要用的字段。
 *
 * `org.json` 是 Android 运行时自带的，JVM 单测里由 `testImplementation(libs.json)` 提供真实实现，
 * 与 [com.binbin.seedtime.data.export.DataExporter] 的 JSON 处理方式一致，不引入任何网络/序列化库。
 */
data class ReleasePayload(
    val tag: String,
    val title: String?,
    val notes: String?,
    /** 直接下载 APK 的链接；没有 apk 资产时为 null */
    val apkUrl: String?,
    /** Release 网页地址，作为下载兜底 */
    val htmlUrl: String?
) {
    /** 去掉 `v` 前缀后的版本号，交给 [VersionRules] 比较 */
    val version: String get() = tag.removePrefix("v").removePrefix("V")
}

object ReleaseParser {

    /** 唯一联网行为：GET 这一个地址（匿名配额 60 次/小时） */
    const val LATEST_RELEASE_API = "https://api.github.com/repos/wangpanbin/SeedTime/releases/latest"

    /** 网络不可达时的兜底：让用户用自己的浏览器/代理去打开 */
    const val RELEASES_PAGE = "https://github.com/wangpanbin/SeedTime/releases/latest"

    /** 解析失败一律返回 null，由调用方归到「检查失败」，不抛异常 */
    fun parse(json: String?): ReleasePayload? {
        if (json.isNullOrBlank()) return null
        val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
        val tag = root.optString("tag_name").trim().takeIf { it.isNotEmpty() } ?: return null

        return ReleasePayload(
            tag = tag,
            title = root.optString("name").trim().takeIf { it.isNotEmpty() },
            notes = root.optString("body").trim().takeIf { it.isNotEmpty() },
            apkUrl = pickApkUrl(root),
            htmlUrl = root.optString("html_url").trim().takeIf { it.isNotEmpty() }
        )
    }

    private fun pickApkUrl(root: JSONObject): String? {
        val assets = root.optJSONArray("assets") ?: return null
        for (i in 0 until assets.length()) {
            val asset = assets.optJSONObject(i) ?: continue
            val name = asset.optString("name")
            if (!name.endsWith(".apk", ignoreCase = true)) continue
            val url = asset.optString("browser_download_url").trim()
            if (url.isNotEmpty()) return url
        }
        return null
    }
}
