# 彩色主题 + 明暗切换

> 状态：19 个决策已确认，可执行。推翻「深色唯一形态 / 单一主色」的既有决策（AGENTS.md「代码风格」外观条目）。

## Context

项目目前只有一套深色色表：`ui/theme/Theme.kt` 一个 `darkColorScheme`，主色单一
`#3FBF7F`，其余为深色中性灰阶，且被写进 AGENTS.md 当硬约束。用户反馈「太阴暗」，
希望有多个彩色主题并支持明暗切换。

这是一次**推翻既有设计决策**的改动，除代码外还要同步 AGENTS.md、真机验收脚本，
并新增一条 ADR 记录「为什么不再深色唯一」。

## 已核实的代码事实

| 事实 | 位置 |
| --- | --- |
| 只有一套 dark scheme，无 light、无主题参数 | `ui/theme/Theme.kt`（40 行） |
| 颜色是 top-level `val` 硬编码，共 14 个 | `ui/theme/Color.kt` |
| UI 代码直接引用颜色常量，**286 处 / 12 个 UI 文件** | LockConfig 36、Dday 31、Home 26、Settings 26、SubjectManage 24、PermissionGuide 19、Stats 19、Common 18、Achievement 15、WhitelistPicker 15、LockActivity 13、NavHost 11 |
| 唯一的 Canvas（底部导航图标）在 lambda **外**取色，不受影响 | `ui/components/Common.kt:116` |
| 唯一的**非组合函数**读主题色：`kindColor(kind)` | `ui/dday/DdayScreen.kt:391` |
| 两个 Activity 各包一层 `SeedTimeTheme` | `MainActivity.kt:44`、`ui/lockui/LockActivity.kt:105` |
| 无障碍锁机遮罩硬编码 `0xFF0E1210` / `0xFFE8EDE9`（非 Compose） | `service/LockAccessibilityService.kt:168,171` |
| 窗口主题是 `android:Theme.Material.Light.NoActionBar`（本来就有启动白帧） | `res/values/themes.xml` |
| 设置走 DataStore；导出 `snapshot()` 全量、导入 `restore()` 按**类型白名单**回写 | `SettingsRepository.kt:17,224-283`、`DataImporter.kt:101` |
| `enableEdgeToEdge()` 只在 MainActivity；状态栏图标明暗未处理 | `MainActivity.kt:38` |
| 文档把「深色底 + 单一绿强调」写成验收项 | `AGENTS.md「代码风格」外观条目`、`docs/manual-acceptance.md:21,44` |
| 单测 9 个全在 `domain/`，无 UI/主题测试；`docs/adr/` 为空 | `app/src/test/`、`docs/adr/.gitkeep` |

## 已确认的决策

| # | 决策 |
| --- | --- |
| Q1 | 主题 = 强调色 **+ 带色相的中性底**（深色底染 ~5% 同色相） |
| Q2 | 4 套：生长绿 / 海蓝 / 樱粉 / 紫罗兰 |
| Q3 | 明暗三态：跟随系统 / 浅色 / 深色 |
| Q4 | 锁机全屏页**固定深色**，只跟随强调色 |
| Q5 | 手写完整色表，集中一处；不引新依赖 |
| Q6 | 保留常量名 → 改成 `@Composable` 只读属性（调用点尽量少动） |
| Q7 | 老用户一次性迁移为「深色」，新安装默认「跟随系统」 |
| Q8 | 设置页顶部新增「外观」SectionCard（色卡 + 三态 chips） |
| Q9 | 主题镜像到 SharedPreferences，`onCreate` 同步读，零闪变 |
| Q10 | 语义色固定，只分明暗两套，不随主题色相变 |
| Q11 | 同步 AGENTS.md + 验收脚本 + 新增 ADR |
| Q12 | 新增 WCAG 对比度单测，覆盖 8 套色表 |
| Q13 | 生长绿·深色 = **精确保持现状 14 个色值** |
| Q14 | 浅色：近白底 `#FAFBFC` + 纯白卡片 `#FFFFFF` |
| Q15 | 无障碍遮罩跟随主题的深色底（色表做成不依赖 Compose 的纯 Kotlin） |
| Q16 | 高饱和强调色，底只染极淡 |
| Q17 | 浅色底四套主题共用中性近白（风格差异只在强调色） |
| Q18 | 常量重命名成明暗中立名（`NightBg`→`Bg`、`GrowthGreen`→`Accent` …） |
| Q19 | 明暗三态用三个 `FilterChip`（与白噪音预设同款交互） |

## 色表（112 个值，全部落在 `ui/theme/Palette.kt`）

### 深色（生长绿这一列必须与现状逐像素一致）

| token | 生长绿 | 海蓝 | 樱粉 | 紫罗兰 |
| --- | --- | --- | --- | --- |
| Bg | `#0E1210` | `#0D1016` | `#141014` | `#120F18` |
| Surface | `#161B18` | `#141922` | `#1D171C` | `#1A1622` |
| SurfaceHigh | `#1E2521` | `#1C222C` | `#261F25` | `#221D2C` |
| Outline | `#2C3530` | `#2A313C` | `#332A31` | `#2E2839` |
| TextPrimary | `#E8EDE9` | `#E6EBF2` | `#F0E8EB` | `#EAE7F2` |
| TextSecondary | `#9AA79F` | `#96A1B0` | `#AC9DA4` | `#A29AB3` |
| TextTertiary | `#6B7870` | `#69737F` | `#7A6C73` | `#716A7C` |
| Accent | `#3FBF7F` | `#4A9EE0` | `#E87BA0` | `#A98BE8` |
| AccentDim | `#2E8F5B` | `#2C6E9E` | `#A9536F` | `#7458AE` |
| AccentBright | `#5FD69A` | `#71B8EE` | `#F2A0BC` | `#C1ABF0` |
| AccentInk | `#07130C` | `#06121B` | `#1B0710` | `#100A1B` |

### 浅色（四套共用中性底，只有 Accent 一族不同）

| token | 值 |
| --- | --- |
| Bg | `#FAFBFC` |
| Surface | `#FFFFFF` |
| SurfaceHigh | `#F2F4F5` |
| Outline | `#ECEFEE` |
| TextPrimary / Secondary / Tertiary | `#171A19` / `#5C6560` / `#7C857F` |

| token | 生长绿 | 海蓝 | 樱粉 | 紫罗兰 |
| --- | --- | --- | --- | --- |
| Accent | `#12855A` | `#1F6FAF` | `#B8436B` | `#6E4FC0` |
| AccentDim | `#0D6B48` | `#17547F` | `#93304F` | `#573CA0` |
| AccentBright | `#17A06E` | `#2B8EDC` | `#D66389` | `#8B6FD8` |
| AccentInk | `#FFFFFF` | `#FFFFFF` | `#FFFFFF` | `#FFFFFF` |

### 语义色（不随主题变，只分明暗）

| token | 深色 | 浅色 |
| --- | --- | --- |
| DangerRed | `#E5645C` | `#C0322A` |
| WarnAmber | `#E0A93B` | `#96650B` |
| InfoBlue | `#5B9BD5` | `#2A6BA8` |

> 上表浅色值是先按 WCAG 估算的初稿，第 2 步的对比度单测若不过就调值直到全绿。

## Approach

### 1. 两层结构：纯 Kotlin 色表 + Compose 包装

`ui/theme/Palette.kt`（**不 import Compose / Android**，纯 Kotlin，`Long` 存 ARGB）：

```kotlin
enum class ThemeId(val key: String) { GROWTH, OCEAN, BLOSSOM, VIOLET; companion object { fun from(key: String?) } }
enum class ThemeMode(val key: String) { SYSTEM, LIGHT, DARK; companion object { fun from(key: String?) } }

data class Palette(
    val themeId: ThemeId, val dark: Boolean,
    val bg: Long, val surface: Long, val surfaceHigh: Long, val outline: Long,
    val textPrimary: Long, val textSecondary: Long, val textTertiary: Long,
    val accent: Long, val accentDim: Long, val accentBright: Long, val accentInk: Long,
    val danger: Long, val warn: Long, val info: Long
)

object SeedPalettes {
    fun of(id: ThemeId, dark: Boolean): Palette
    fun darkOf(id: ThemeId): Palette = of(id, true)   // 锁机页 / 无障碍遮罩用
}
```

好处：`LockAccessibilityService` 不需要 Compose 就能取到深色底色（Q15），
WCAG 单测也不需要 Android 运行时（纯 JVM）。

### 2. `ui/theme/Color.kt`：14 个组合期只读属性

```kotlin
val Bg: Color @Composable @ReadOnlyComposable get() = LocalPalette.current.bg.toColor()
```

调用点写法不变（Q6），非组合期误用会在编译期报错（已核实只有
`DdayScreen.kt:391 kindColor` 一处需要改成 `@Composable`）。
重命名映射（Q18，一次 sed 完成）：

| 旧名 | 新名 |
| --- | --- |
| `NightBg` / `NightSurface` / `NightSurfaceHigh` / `NightOutline` | `Bg` / `Surface` / `SurfaceHigh` / `Outline` |
| `GrowthGreen` / `GrowthGreenDim` / `GrowthGreenBright` / `GrowthGreenInk` | `Accent` / `AccentDim` / `AccentBright` / `AccentInk` |
| `TextPrimary` / `TextSecondary` / `TextTertiary` / `DangerRed` / `WarnAmber` / `InfoBlue` | 不变 |

### 3. `ui/theme/Theme.kt`：主题入口

```kotlin
@Composable
fun SeedTimeTheme(
    themeId: ThemeId = ThemeId.GROWTH,
    mode: ThemeMode = ThemeMode.SYSTEM,
    forceDark: Boolean? = null,      // 锁机页传 true（Q4）
    content: @Composable () -> Unit
)
```

- `dark = forceDark ?: when (mode) { SYSTEM -> isSystemInDarkTheme(); LIGHT -> false; DARK -> true }`
- `palette = SeedPalettes.of(themeId, dark)` → 映射成 `darkColorScheme` / `lightColorScheme`
  （`primary=accent, onPrimary=accentInk, primaryContainer=accentDim, background=bg,
  onBackground=textPrimary, surface=surface, onSurface=textPrimary, surfaceVariant=surfaceHigh,
  onSurfaceVariant=textSecondary, outline=outline, error=danger, tertiary=info`）
- `CompositionLocalProvider(LocalPalette provides palette)`
- `SideEffect` 里设 `WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = !dark`
  （导航栏同样处理）——否则浅色下白底白图标。

### 4. 主题持久化 + 零闪变

- `data/repo/ThemePrefs.kt`（新增）：SharedPreferences `seedtime_theme`
  存 `theme_id` / `theme_mode`，提供**同步** `read(context)`、`write(context, …)`、`needsBootstrap(context)`。
  DataStore 仍是事实源，这里只是启动缓存（Q9）。
- `SettingsRepository`：新增 `Keys.THEME_ID` / `Keys.THEME_MODE`（`stringPreferencesKey`）、
  `themeId: Flow<String>` / `themeMode: Flow<String>`、`setThemeId()` / `setThemeMode()`；
  setter 里**同时**写 DataStore 与 `ThemePrefs`（双写保持镜像一致）；
  两个 key 加进 `stringKeys`，否则导入后主题丢失。
- 迁移（Q7）：`ThemePrefs.bootstrap(context)` —— 镜像无值时读一次 DataStore：
  已有任何旧键（如 `focus_minutes`）→ 落 `DARK`（老用户画面不变）；无旧键 → 落 `SYSTEM`（新安装）。
  在 `SeedTimeApp.onCreate` 里仅当 `needsBootstrap()` 为真时 `runBlocking(Dispatchers.IO)` 执行一次
  —— 为换取确定性的零闪变，接受这一处一次性同步 IO，并写注释说明理由。

### 5. UI 与 Activity 接线

- `MainActivity`：`setContent` 之前按镜像同步设 `window.setBackgroundDrawable(ColorDrawable(palette.bg))`
  （顺带修掉现在深色 UI 启动闪白的老问题），再把 `themeId/mode` 传给 `SeedTimeTheme`。
- `LockActivity`：同样先设窗口底色，然后 `SeedTimeTheme(forceDark = true)`；倒计时用该主题深色 Accent。
- `LockAccessibilityService`：遮罩背景/文字色改成 `SeedPalettes.darkOf(当前主题)`。
- `SettingsScreen`：顶部新增「外观」`SectionCard`：
  - 一行 4 个圆形色卡（`FilterChip` + 圆形色点，选中态用 `Accent`），点击即 `setThemeId()`
  - 一行三个 `FilterChip`：跟随系统 / 浅色 / 深色，点击即 `setThemeMode()`
  - 不加确认按钮、不加说明文字（沿用「少字」约定）

## Files to modify

**新增**
- `app/src/main/java/com/binbin/seedtime/ui/theme/Palette.kt`
- `app/src/main/java/com/binbin/seedtime/data/repo/ThemePrefs.kt`
- `app/src/test/java/com/binbin/seedtime/ui/theme/ThemePaletteTest.kt`
- `docs/adr/0001-theme-and-appearance.md`

**重写 / 改动**
- `app/src/main/java/com/binbin/seedtime/ui/theme/Color.kt`（重写：只留 14 个组合期属性）
- `app/src/main/java/com/binbin/seedtime/ui/theme/Theme.kt`（重写：4 主题 × 明暗 + LocalPalette + 系统栏）
- `app/src/main/java/com/binbin/seedtime/data/repo/SettingsRepository.kt`（2 个 key、flow、setter 双写、`stringKeys`）
- `app/src/main/java/com/binbin/seedtime/SeedTimeApp.kt`（bootstrap 迁移）
- `app/src/main/java/com/binbin/seedtime/MainActivity.kt`（窗口底色 + 传主题）
- `app/src/main/java/com/binbin/seedtime/ui/lockui/LockActivity.kt`（forceDark + 窗口底色）
- `app/src/main/java/com/binbin/seedtime/service/LockAccessibilityService.kt`（去掉硬编码色）
- `app/src/main/java/com/binbin/seedtime/ui/settings/SettingsScreen.kt`（「外观」分区）
- 剩余 9 个 UI 文件：仅做 sed 重命名（`Common.kt`、`SeedTimeNavHost.kt`、`HomeScreen.kt`、`StatsScreen.kt`、`AchievementScreen.kt`、`DdayScreen.kt`(+`kindColor` 改 `@Composable`)、`SubjectManageScreen.kt`、`LockConfigScreen.kt`、`WhitelistPickerScreen.kt`、`PermissionGuideScreen.kt`）
- `app/src/main/res/values/strings.xml`（主题名 4 条、明暗 3 条、分区标题 1 条）
- `AGENTS.md`（「代码风格」外观条目改主题矩阵说明）
- `docs/manual-acceptance.md`（A1「深色底 + 单一绿强调」改成主题可切换的判定；C5 遮罩描述）
- `docs/architecture.md`（若含主题章节则补一节）

## Reuse

- `ui/components/Common.kt` 的 `SettingRow` / `SectionCard` / `PageHeader`：外观分区直接复用
- `SettingsScreen.kt` 白噪音预设的 `FilterChip` + `FilterChipDefaults.filterChipColors` 写法：色卡与三态控件照抄
- `SettingsRepository` 的 `Flow + setXxx()` 范式、`LockTier.from(name)` 的 `enum + from()` 范式 → `ThemeId` / `ThemeMode`
- `ui/theme/Type.kt` 不动
- 不新增任何 Gradle 依赖（Q5）

## Steps

- [x] 1. 写 `ui/theme/Palette.kt`：`ThemeId` / `ThemeMode` / `Palette` / `SeedPalettes`（8 套色表 + 2 套语义色）
- [x] 2. 写 `ThemePaletteTest`：纯 JVM 算 WCAG 对比度，断言 8 套全部达标
      （textPrimary/bg ≥ 7:1、textSecondary/bg ≥ 4.5:1、textTertiary/bg ≥ 3:1、
      accentInk/accent ≥ 4.5:1、accent/bg ≥ 3:1、danger/warn/info vs bg ≥ 4.5:1）；
      不达标就回改第 1 步色值，直到 `testDebugUnitTest` 全绿
- [x] 3. 重写 `Color.kt`：14 个 `@Composable @ReadOnlyComposable` 属性（中性命名）+ `Color(Long)` 转换
- [x] 4. 重写 `Theme.kt`：`SeedTimeTheme(themeId, mode, forceDark)` + `LocalPalette` + 明暗 ColorScheme 映射 + 系统栏图标
- [x] 5. sed 重命名 8 个常量到 12 个 UI 文件；修 `DdayScreen.kindColor` 为 `@Composable`
- [x] 6. 先编译验证重命名：`.\gradlew.bat compileDebugKotlin` 确认 286 处引用全部通过（尤其查漏非组合期误用）
- [x] 7. 写 `ThemePrefs.kt` + 扩 `SettingsRepository`（key / flow / setter 双写 / `stringKeys` 注册）
- [x] 8. `SeedTimeApp.onCreate` 加 bootstrap 迁移（老用户 → DARK，新装 → SYSTEM）
- [x] 9. `MainActivity` / `LockActivity`：同步设窗口底色 + 传主题（锁机页 `forceDark = true`）
- [x] 10. `LockAccessibilityService` 遮罩改用 `SeedPalettes.darkOf()`，删掉两处硬编码
- [x] 11. `SettingsScreen` 新增「外观」分区（4 色卡 + 3 明暗 chips），`strings.xml` 补文案
- [x] 12. 文档：`AGENTS.md「代码风格」外观条目`、`docs/manual-acceptance.md`、新增 `docs/adr/0001-theme-and-appearance.md`
- [x] 13. 全量验证：`assembleDebug` + `testDebugUnitTest` + `lintDebug`
- [x] 14. 真机：8 组合逐页扫 + 冷启动零闪变 + 导出导入还原主题

## Verification

**构建与测试**
```bat
.\gradlew.bat assembleDebug
.\gradlew.bat testDebugUnitTest      REM 含新增 ThemePaletteTest（对比度 8 套）
.\gradlew.bat lintDebug              REM 目标仍是 0 error
```

**真机手测（写进 docs/manual-acceptance.md）**
1. 设置 →「外观」：4 个色卡逐个点，强调色、卡片底色、底部导航、进度环即时变化，不需要重启
2. 明暗三态逐个点：跟随系统 / 浅色 / 深色；「跟随系统」时切系统深色开关，App 实时跟随
3. 浅色模式下检查：状态栏与导航栏图标是深色（不是白底白图标）
4. 冷启动零闪变：设成「紫罗兰 + 深色」→ 杀进程 → 桌面图标冷启动，首帧就是紫罗兰深色
5. 锁机页：任何主题/明暗组合下都保持深色底，只有倒计时数字跟随主题强调色
6. 无障碍遮罩：切到粉主题后触发白名单外拦截，遮罩底色应是该主题的深色底（不是旧的中性黑）
7. 老用户迁移：把 `theme_id`/`theme_mode` 键删掉、保留其他键 → 重启 App 应落在「深色」
8. 导出 JSON → 清空 → 导入 → 主题与明暗设置还原
9. 浅色 + 每个页面扫一遍：首页 / 账本 / 成就 / 设置 / 科目管理 / 倒计时 / 锁机配置 / 权限引导 / 白名单选择

**已知取舍（写进 ADR）**
- 为换取零闪变，`SeedTimeApp.onCreate` 在一次性的迁移路径上用了一次同步 IO
- `Kotlin` 的 `@Composable` 只读属性让「颜色随主题变」在调用点不可见，靠编译期错误兜住非组合期误用
- 生长绿·深色与旧版本逐像素一致，其余 3 个主题的深色底只染 ~5% 色相，避免「换个主题像换了 App」
