package com.binbin.seedtime.ui.theme

import android.app.Activity
import androidx.core.graphics.drawable.toDrawable
import com.binbin.seedtime.data.repo.ThemePrefs

/**
 * 首帧之前把窗口底色设成当前外观的页面底色。
 *
 * 为什么必须在这里做、而且必须**同步**读：
 * 1. 窗口背景活在 Compose 之外（`enableEdgeToEdge()` 之后系统栏仍是透明层；
 *    位于进程 `onCreate` 之前的 starting window 更是 App 管不着的），
 *    不设的话冷启动会先看到 `Theme.Material.Light` 的白底再被页面盖住；
 * 2. 异步读 DataStore 必然先渲染一帧默认色，那就等于承认闪一帧。
 *    `ThemePrefs` 是同步镜像缓存，正是为此存在。
 *
 * 抽成一个函数而不是在 `MainActivity` / `LockActivity` 各写一遍：
 * 两处原本是逐字重复的五行代码，而「窗口底色必须等于页面底」这条不变量
 * 一旦在某一处漂移，就会出现「主界面是柔光底、锁机页是另一种深色」的分裂。
 *
 * @param forceDark 锁机页传 `true`：它固定深色，只跟随强调色（ADR-0001 决策 4）
 */
fun Activity.applyWindowTint(forceDark: Boolean = false) {
    val pref = ThemePrefs.read(this)
    val palette = if (forceDark) {
        SeedPalettes.darkOf(pref.themeId)
    } else {
        SeedPalettes.of(pref.themeId, pref.mode.isDark(this))
    }
    window?.setBackgroundDrawable(palette.bg.toInt().toDrawable())
}
