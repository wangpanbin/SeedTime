package com.binbin.seedtime.ui.theme

/**
 * 主题色表。**刻意不依赖 Compose / Android**：纯 Kotlin 数据，
 * 目的是让两类非 Compose 场景直接复用同一份色值——
 * 1. 无障碍服务的锁机遮罩（`LockAccessibilityService` 里是原生 TextView）；
 * 2. JVM 单测（`ThemePaletteTest` 直接算 WCAG 对比度，不需要 Android 运行时）。
 *
 * 色值用 `Long` 存 0xAARRGGBB，Compose 侧统一 `Color(value)` 转换。
 * 改色值只改这一个文件；新增主题要同时把 [ThemePaletteTest] 的覆盖跑绿。
 */

/** 主题色相。key 是持久化到 DataStore / 导出文件里的字符串，不要随意改名。 */
enum class ThemeId(val key: String) {
    GROWTH("growth"),
    OCEAN("ocean"),
    BLOSSOM("blossom"),
    VIOLET("violet");

    companion object {
        val DEFAULT = GROWTH

        fun from(key: String?): ThemeId = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/** 明暗三态。SYSTEM = 跟随系统。 */
enum class ThemeMode(val key: String) {
    SYSTEM("system"),
    LIGHT("light"),
    DARK("dark");

    companion object {
        val DEFAULT = SYSTEM

        fun from(key: String?): ThemeMode = entries.firstOrNull { it.key == key } ?: DEFAULT
    }
}

/**
 * 一套完整配色（某个主题 + 某种明暗）。
 *
 * 语义固定为「越往后越弱」：bg 是页面底、surface 是卡片、surfaceHigh 是卡片内的次级面；
 * 文本三级递弱；accent 一族只有明暗各一套，不与其他主题混用。
 */
data class Palette(
    val themeId: ThemeId,
    val dark: Boolean,
    val bg: Long,
    val surface: Long,
    val surfaceHigh: Long,
    val outline: Long,
    val textPrimary: Long,
    val textSecondary: Long,
    val textTertiary: Long,
    val accent: Long,
    val accentDim: Long,
    val accentBright: Long,
    val accentInk: Long,
    val danger: Long,
    val warn: Long,
    val info: Long
)

/**
 * 图表色板：科目占比环（`ui/stats/SubjectDonut.kt`）的扇区色。
 *
 * 与 [Palette] 刻意分开，理由有两条：
 * 1. **主题无关**。同一科目在 4 个主题下必须是同一色，否则「颜色 → 科目」这层记忆
 *    每换一次主题就作废；所以这里只有明暗两套，不随 accent 色相走。
 * 2. **口径不同**。正文按 4.5:1 / 7:1 要求，扇区是「非文本图形」，WCAG 门槛是 3:1；
 *    混进 [Palette] 会被正文口径带着压成灰。
 *
 * 色相在环上均匀铺开（相邻至少隔 30°，见 [ThemePaletteTest]），避免两个相邻扇区糊在一起。
 * 深浅两套各自与卡片底达成 ≥3:1，实测约 4.5:1（浅色）/ 6:1（深色），留了余量。
 */
object ChartPalettes {

    /** 色板容量。超过这个科目数由 `domain/stats/SliceColors.kt` 做线性探测避让。 */
    const val SIZE: Int = 8

    /** 浅色：红 / 琥珀 / 橄榄 / 绿 / 青 / 蓝 / 紫 / 洋红，全部对 `#FFFFFF` ≥ 4.5:1 */
    val LIGHT: List<Long> = listOf(
        0xFFDB3A32L,
        0xFF96711AL,
        0xFF518417L,
        0xFF188850L,
        0xFF1B8296L,
        0xFF4371DEL,
        0xFF9654E1L,
        0xFFD8269DL
    )

    /** 深色：同色相族提亮一档，对四套主题的卡片底均 ≥ 6:1 */
    val DARK: List<Long> = listOf(
        0xFFE47872L,
        0xFFBF9024L,
        0xFF69A820L,
        0xFF21AD67L,
        0xFF24A5BFL,
        0xFF7496E4L,
        0xFFB182E7L,
        0xFFE36EBCL
    )

    fun of(dark: Boolean): List<Long> = if (dark) DARK else LIGHT
}

object SeedPalettes {

    // ---- 语义色：不随主题色相变，只分明暗两套 ----
    // 红色永远是红色——换成樱粉主题后「错误」不该变成玫红。
    private const val DANGER_DARK = 0xFFE5645CL
    private const val DANGER_LIGHT = 0xFFC0322AL
    private const val WARN_DARK = 0xFFE0A93BL
    private const val WARN_LIGHT = 0xFF96650BL
    private const val INFO_DARK = 0xFF5B9BD5L
    private const val INFO_LIGHT = 0xFF2A6BA8L

    // ---- 浅色模式：四套主题共用中性近白底，风格差异只在 accent 一族 ----
    private const val LIGHT_BG = 0xFFFAFBFCL
    private const val LIGHT_SURFACE = 0xFFFFFFFFL
    private const val LIGHT_SURFACE_HIGH = 0xFFF2F4F5L
    private const val LIGHT_OUTLINE = 0xFFECEFFEL
    private const val LIGHT_TEXT_PRIMARY = 0xFF171A19L
    private const val LIGHT_TEXT_SECONDARY = 0xFF5C6560L
    private const val LIGHT_TEXT_TERTIARY = 0xFF7C857FL
    private const val LIGHT_ACCENT_INK = 0xFFFFFFFFL

    // ---- 深色模式：每套主题的背景带极淡的同色相染色（~5%），强调色保持高饱和 ----
    private val DARK_GROWTH = darkPalette(
        themeId = ThemeId.GROWTH,
        bg = 0xFF0E1210L, surface = 0xFF161B18L, surfaceHigh = 0xFF1E2521L, outline = 0xFF2C3530L,
        textPrimary = 0xFFE8EDE9L, textSecondary = 0xFF9AA79FL, textTertiary = 0xFF6B7870L,
        accent = 0xFF3FBF7FL, accentDim = 0xFF2E8F5BL, accentBright = 0xFF5FD69AL, accentInk = 0xFF07130CL
    )

    private val DARK_OCEAN = darkPalette(
        themeId = ThemeId.OCEAN,
        bg = 0xFF0D1016L, surface = 0xFF141922L, surfaceHigh = 0xFF1C222CL, outline = 0xFF2A313CL,
        textPrimary = 0xFFE6EBF2L, textSecondary = 0xFF96A1B0L, textTertiary = 0xFF69737FL,
        accent = 0xFF4A9EE0L, accentDim = 0xFF2C6E9EL, accentBright = 0xFF71B8EEL, accentInk = 0xFF06121BL
    )

    private val DARK_BLOSSOM = darkPalette(
        themeId = ThemeId.BLOSSOM,
        bg = 0xFF141014L, surface = 0xFF1D171CL, surfaceHigh = 0xFF261F25L, outline = 0xFF332A31L,
        textPrimary = 0xFFF0E8EBL, textSecondary = 0xFFAC9DA4L, textTertiary = 0xFF7A6C73L,
        accent = 0xFFE87BA0L, accentDim = 0xFFA9536FL, accentBright = 0xFFF2A0BCL, accentInk = 0xFF1B0710L
    )

    private val DARK_VIOLET = darkPalette(
        themeId = ThemeId.VIOLET,
        bg = 0xFF120F18L, surface = 0xFF1A1622L, surfaceHigh = 0xFF221D2CL, outline = 0xFF2E2839L,
        textPrimary = 0xFFEAE7F2L, textSecondary = 0xFFA29AB3L, textTertiary = 0xFF716A7CL,
        accent = 0xFFA98BE8L, accentDim = 0xFF7458AEL, accentBright = 0xFFC1ABF0L, accentInk = 0xFF100A1BL
    )

    private val DARK_TABLE = mapOf(
        ThemeId.GROWTH to DARK_GROWTH,
        ThemeId.OCEAN to DARK_OCEAN,
        ThemeId.BLOSSOM to DARK_BLOSSOM,
        ThemeId.VIOLET to DARK_VIOLET
    )

    /** 取指定主题 + 明暗的配色 */
    fun of(id: ThemeId, dark: Boolean): Palette =
        if (dark) DARK_TABLE.getValue(id) else lightPalette(id)

    /** 锁机全屏页与无障碍遮罩固定用深色（见 ADR：浅色锁机会失去「阻断感」） */
    fun darkOf(id: ThemeId): Palette = DARK_TABLE.getValue(id)

    private fun darkPalette(
        themeId: ThemeId,
        bg: Long, surface: Long, surfaceHigh: Long, outline: Long,
        textPrimary: Long, textSecondary: Long, textTertiary: Long,
        accent: Long, accentDim: Long, accentBright: Long, accentInk: Long
    ) = Palette(
        themeId = themeId, dark = true,
        bg = bg, surface = surface, surfaceHigh = surfaceHigh, outline = outline,
        textPrimary = textPrimary, textSecondary = textSecondary, textTertiary = textTertiary,
        accent = accent, accentDim = accentDim, accentBright = accentBright, accentInk = accentInk,
        danger = DANGER_DARK, warn = WARN_DARK, info = INFO_DARK
    )

    private fun lightPalette(id: ThemeId): Palette {
        val (accent, accentDim, accentBright) = when (id) {
            ThemeId.GROWTH -> Triple(0xFF12855AL, 0xFF0D6B48L, 0xFF17A06EL)
            ThemeId.OCEAN -> Triple(0xFF1F6FAFL, 0xFF17547FL, 0xFF2B8EDCL)
            ThemeId.BLOSSOM -> Triple(0xFFB8436BL, 0xFF93304FL, 0xFFD66389L)
            ThemeId.VIOLET -> Triple(0xFF6E4FC0L, 0xFF573CA0L, 0xFF8B6FD8L)
        }
        return Palette(
            themeId = id, dark = false,
            bg = LIGHT_BG, surface = LIGHT_SURFACE, surfaceHigh = LIGHT_SURFACE_HIGH, outline = LIGHT_OUTLINE,
            textPrimary = LIGHT_TEXT_PRIMARY, textSecondary = LIGHT_TEXT_SECONDARY,
            textTertiary = LIGHT_TEXT_TERTIARY,
            accent = accent, accentDim = accentDim, accentBright = accentBright, accentInk = LIGHT_ACCENT_INK,
            danger = DANGER_LIGHT, warn = WARN_LIGHT, info = INFO_LIGHT
        )
    }
}
