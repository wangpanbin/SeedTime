package com.binbin.seedtime.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.binbin.seedtime.data.repo.ThemePrefs
import com.binbin.seedtime.di.ServiceLocator

/**
 * 把「用户选的主题」接到 [SeedTimeTheme] 上。
 *
 * 初值取启动缓存（SharedPreferences，同步），所以第一帧就是用户色；
 * 之后由 DataStore 的 Flow 接管——在设置页改主题能立刻重组，不需要重启。
 *
 * @param forceDark 锁机全屏页传 `true`：固定深色，只跟随强调色
 */
@Composable
fun SeedTimeThemeFromSettings(
    forceDark: Boolean? = null,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val settings = remember { ServiceLocator.settings(context) }
    val cached = remember { ThemePrefs.read(context) }
    val idKey by settings.themeId.collectAsState(initial = cached.themeId.key)
    val modeKey by settings.themeMode.collectAsState(initial = cached.mode.key)

    SeedTimeTheme(
        themeId = ThemeId.from(idKey),
        mode = ThemeMode.from(modeKey),
        forceDark = forceDark,
        content = content
    )
}
