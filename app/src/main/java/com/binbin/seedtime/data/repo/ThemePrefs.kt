package com.binbin.seedtime.data.repo

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.binbin.seedtime.ui.theme.ThemeId
import com.binbin.seedtime.ui.theme.ThemeMode

/**
 * 主题的**启动缓存**（SharedPreferences）。
 *
 * 为什么需要它：事实源是 DataStore，但 DataStore 只能异步读——Activity.onCreate 里
 * `setContent` 时拿不到用户选的主题，冷启动就会先渲染一帧默认色再跳到用户色
 * （选了紫罗兰尤其刺眼）。这里把两个键同步镜像一份，`onCreate` 直接同步读，
 * 连窗口底色都能在首帧之前设对。
 *
 * 约定：只允许 [SettingsRepository] 写（它的 setter 里双写 DataStore + 本缓存），
 * 其余地方只读。主题设置不参与导出/导入的语义判断，但会跟着 DataStore 一起进导出文件。
 */
object ThemePrefs {

    private const val FILE = "seedtime_theme"
    private const val KEY_ID = "theme_id"
    private const val KEY_MODE = "theme_mode"

    /** 一次性迁移是否已跑过。老用户升级后靠它区分「从没设过主题」和「已经确认过默认值」 */
    private const val KEY_BOOTSTRAPPED = "bootstrapped"

    data class Snapshot(val themeId: ThemeId, val mode: ThemeMode)

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    /** 迁移还没跑过（首次安装 / 从旧版本升级后的第一次启动） */
    fun needsBootstrap(context: Context): Boolean =
        !prefs(context).getBoolean(KEY_BOOTSTRAPPED, false)

    /** 同步读。缺值回落到默认：生长绿 + 跟随系统 */
    fun read(context: Context): Snapshot {
        val p = prefs(context)
        return Snapshot(
            themeId = ThemeId.from(p.getString(KEY_ID, null)),
            mode = ThemeMode.from(p.getString(KEY_MODE, null))
        )
    }

    fun writeThemeId(context: Context, id: ThemeId) {
        prefs(context).edit {
            putString(KEY_ID, id.key)
            putBoolean(KEY_BOOTSTRAPPED, true)
        }
    }

    fun writeMode(context: Context, mode: ThemeMode) {
        prefs(context).edit {
            putString(KEY_MODE, mode.key)
            putBoolean(KEY_BOOTSTRAPPED, true)
        }
    }

    fun markBootstrapped(context: Context) {
        prefs(context).edit { putBoolean(KEY_BOOTSTRAPPED, true) }
    }
}
