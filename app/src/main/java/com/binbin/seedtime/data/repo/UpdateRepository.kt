package com.binbin.seedtime.data.repo

import android.content.Context
import com.binbin.seedtime.domain.update.ReleaseParser
import com.binbin.seedtime.domain.update.ReleasePayload
import com.binbin.seedtime.domain.update.VersionRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** 检查更新的结果。失败原因用枚举，文案在 ui 层映射，数据层不写中文。 */
sealed interface UpdateResult {
    /** 已是最新；[latest] 为远端版本号 */
    data class UpToDate(val latest: String) : UpdateResult

    /** 有新版本 */
    data class Available(val current: String, val payload: ReleasePayload) : UpdateResult

    /** 检查失败 */
    data class Failed(val reason: UpdateFailure) : UpdateResult
}

enum class UpdateFailure {
    /** 连不上：无网络、超时、DNS 失败（国内常见） */
    NETWORK,

    /** 连上了但响应不可用：非 200、JSON 坏、没有 tag、tag 不可解析 */
    RESPONSE,

    /** 本地版本号不可解析（理论上不该发生） */
    LOCAL_VERSION
}

/**
 * 检查更新。**这是本应用唯一的联网行为**：一次 GET，不携带任何用户数据。
 *
 * 用 [HttpURLConnection] 而不是 OkHttp/Retrofit：只为一个 GET 引入网络库不值得，
 * 依赖最小化是本项目的既有取向（见 AGENTS.md）。
 *
 * 任何异常都会收敛成 [UpdateResult.Failed]，绝不向上抛——检查更新失败不是错误，
 * 只是一条「现在查不到」的状态。
 */
class UpdateRepository(
    private val currentVersion: String,
    private val connectTimeoutMillis: Int = 8_000,
    private val readTimeoutMillis: Int = 8_000
) {

    suspend fun check(): UpdateResult = withContext(Dispatchers.IO) {
        val json = runCatching { fetch() }.getOrElse { error ->
            // 区分「连不上」（网络/DNS/超时）与「连上了但响应不可用」（非 200），
            // 否则 404（仓库私有 / 还没发版）会被错报成「连不上 GitHub」，排查会走错方向。
            val reason = when (error) {
                is HttpStatusException -> UpdateFailure.RESPONSE
                is IOException -> UpdateFailure.NETWORK
                else -> UpdateFailure.RESPONSE
            }
            return@withContext UpdateResult.Failed(reason)
        }

        val payload = ReleaseParser.parse(json)
            ?: return@withContext UpdateResult.Failed(UpdateFailure.RESPONSE)
        val latest = VersionRules.parse(payload.version)
            ?: return@withContext UpdateResult.Failed(UpdateFailure.RESPONSE)
        val current = VersionRules.parse(currentVersion)
            ?: return@withContext UpdateResult.Failed(UpdateFailure.LOCAL_VERSION)

        if (VersionRules.compare(latest, current) > 0) {
            UpdateResult.Available(currentVersion, payload)
        } else {
            UpdateResult.UpToDate(payload.version)
        }
    }

    private fun fetch(): String {
        val connection = (URL(ReleaseParser.LATEST_RELEASE_API).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = connectTimeoutMillis
            readTimeout = readTimeoutMillis
            // GitHub API 强制要求 User-Agent，缺了会返回 403
            setRequestProperty("User-Agent", "SeedTime-Android")
            setRequestProperty("Accept", "application/vnd.github+json")
        }
        try {
            val code = connection.responseCode
            if (code != HttpURLConnection.HTTP_OK) throw HttpStatusException(code)
            return connection.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            connection.disconnect()
        }
    }

    /** 非 200：不抛 IOException，免得被误归为「连不上」 */
    private class HttpStatusException(val code: Int) : java.io.IOException("HTTP $code")

    companion object {
        /** 当前安装版本。进程随安装包更新而重启，所以缓存到 ServiceLocator 里是安全的。 */
        fun currentVersionName(context: Context): String = runCatching {
            context.packageManager.getPackageInfo(context.packageName, 0).versionName
        }.getOrNull()?.takeIf { it.isNotBlank() } ?: "0.0.0"
    }
}
