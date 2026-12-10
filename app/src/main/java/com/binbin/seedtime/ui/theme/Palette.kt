package com.binbin.seedtime.ui.theme

/**
 * 色表与统一语言。**刻意不依赖 Compose / Android**：纯 Kotlin 数据，
 * 目的是让两类非 Compose 场景直接复用同一份色值——
 * 1. 无障碍服务的锁机遮罩（`LockAccessibilityService` 里是原生 TextView）；
 * 2. JVM 单测（`ThemePaletteTest` / `GlassContrastTest` 直接算 WCAG 对比度，不需要 Android 运行时）。
 *
 * 色值用 `Long` 存 0xAARRGGBB，Compose 侧统一 `Color(value)` 转换。
 *
 * ## 外观体系（ADR-0003 起）
 *
 * 本文件只保留**文本 / 强调 / 语义**这些「功能色」的原始值（[RawStops]）；
 * 「页面底 / 卡面 / 次级面 / 描边」不再手写常量，而是由 [LiquidPalettes] 用柔光场
 * 与玻璃 token **合成**得出——因为卡面画出来是半透明玻璃叠在彩光上的结果，
 * 手写一个近似值会让 `ThemePaletteTest` 的对比度断言指向一个不存在的像素。
 */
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
 * 一套完整配色（某个色组 + 某种明暗）。
 *
 * 语义固定为「越往后越弱」：bg 是页面底、surface 是卡片、surfaceHigh 是卡片内的次级面；
 * 文本三级递弱；accent 一族只有明暗各一套，不与其他色组混用。
 *
 * [bg] 与 [surface] 的取值来自同一份柔光场：[bg] 是柔光场基色，[surface] 是「最坏合成点
 * 叠上玻璃 tint」后的**不透明**结果（见 `LiquidPalettes.bodyOf`）。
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
 * 1. **色组无关**。同一科目在 4 个柔光色组下必须是同一色，否则「颜色 → 科目」这层记忆
 *    每换一次外观就作废；所以这里只有明暗两套，不随 accent 色相走。
 * 2. **口径不同**。正文按 4.5:1 / 7:1 要求，扇区是「非文本图形」，WCAG 门槛是 3:1；
 *    混进 [Palette] 会被正文口径带着压成灰。
 *
 * 色相在环上均匀铺开（相邻至少隔 30°，见 [ThemePaletteTest]），避免两个相邻扇区糊在一起。
 * 深浅两套各自与卡片底达成 ≥3:1，实测约 4.5:1（浅色）/ 6:1（深色），留了余量。
 * 玻璃化之后，3:1 断言改为对**合成后的卡面**计算（见 `ThemePaletteTest`），色值本身不动。
 */
object ChartPalettes {

    /** 色板容量。超过这个科目数由 `domain/stats/SliceColors.kt` 做线性探测避让。 */
    const val SIZE: Int = 8

    /** 浅色：红 / 琥珀 / 橄榄 / 绿 / 青 / 蓝 / 紫 / 洋红，全部对卡面 ≥ 4.5:1 */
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

    /** 深色：同色相族提亮一档，对四套色组的卡面均 ≥ 6:1 */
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

/**
 * 功能色的原始值（不经合成的那一层）。
 *
 * 只有这一层是手写的；页面底 / 卡面 / 描边全部由 [LiquidPalettes] 合成。
 * 想改外观色相，改这里的 `accent` 与 `blobHues`；想改「透多少」，改 `LiquidPalettes` 的 tint。
 */
internal data class RawStops(
    /** 柔光场基色（页面底） */
    val pageBase: Long,
    /** 4 团柔光的色相角，顺序对应左上 / 右上 / 左下 / 右下 */
    val blobHues: List<Float>,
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
) {
    companion object {

        // 语义色：不随色组变，只分明暗两套；红永远是红。
        // 深色值的红提亮一格：柔光圆心补进采样后，最暗的绿底（#162B23）上只有 4.49:1。
        private const val DANGER_DARK = 0xFFEA6B63L
        private const val DANGER_LIGHT = 0xFFA22220L
        private const val WARN_DARK = 0xFFE0A93BL
        private const val WARN_LIGHT = 0xFF7A5208L
        private const val INFO_DARK = 0xFF5B9BD5L
        private const val INFO_LIGHT = 0xFF1F5588L

        // ---- 浅色模式：四套色组共用同一组文本色（对比度护栏只跟卡面走） ----
        private const val LIGHT_TEXT_PRIMARY = 0xFF171A19L
        private const val LIGHT_TEXT_SECONDARY = 0xFF535C57L

        /**
         * 浅色弱化文本从 #7C857F 压暗：
         * 玻璃体系下页面底不再是近白，而是四个仍带彩相的基色（如樱粉 #EFE3E9），
         * 原来的值在紫罗兰底上只算出 3.00:1，刚好卡在阈值上。
         * 后来又压了一格到 #6A746E：采样补上柔光圆心后，最坏点亮了 0.5%，
         * 原来的值降到 2.98。这类「就差 0.02」的地方就是护栏存在的意义。
         */
        private const val LIGHT_TEXT_TERTIARY = 0xFF6A746EL
        private const val LIGHT_ACCENT_INK = 0xFFFFFFFFL

        /**
         * 浅色模式页面底：已褪成「柔光级」的四个基色。
         * 提示词的 #DDE9F7 落在海蓝这一档上，其余三个色组同明度同饱和度、只换色相，
         * 于是切色组时页面亮度不变，只有柔光颜色变。
         */
        private val LIGHT_PAGE = mapOf(
            ThemeId.GROWTH to 0xFFDCEAE4L,
            ThemeId.OCEAN to 0xFFDCE6F4L,
            ThemeId.BLOSSOM to 0xFFEFE3E9L,
            ThemeId.VIOLET to 0xFFE7E2F1L
        )

        private val LIGHT_ACCENT = mapOf(
            ThemeId.GROWTH to Triple(0xFF12855AL, 0xFF0D6B48L, 0xFF159764L),
            ThemeId.OCEAN to Triple(0xFF1F6FAFL, 0xFF17547FL, 0xFF2B8EDCL),
            ThemeId.BLOSSOM to Triple(0xFFB8436BL, 0xFF93304FL, 0xFFD66389L),
            ThemeId.VIOLET to Triple(0xFF6E4FC0L, 0xFF573CA0L, 0xFF8B6FD8L)
        )

        /**
         * 四个柔光色组的色相：每个色组保留自己的色相家族，另外两团固定为
         * 淡薄荷 / 淡天蓝 / 淡暖杏——这条是提示词点名要的三极，四团里的第四团才是色组自己的身份。
         */
        private val BLOB_HUES = mapOf(
            ThemeId.GROWTH to listOf(158f, 205f, 32f, 190f),
            ThemeId.OCEAN to listOf(205f, 190f, 32f, 158f),
            ThemeId.BLOSSOM to listOf(340f, 20f, 205f, 158f),
            ThemeId.VIOLET to listOf(268f, 300f, 32f, 205f)
        )

        private val DARK = mapOf(
            // 深色：每套色组的页面底带极淡的同色相染色（云母感），强调色保持功能饱和度
            ThemeId.GROWTH to RawStops(
                pageBase = 0xFF0E1210L,
                blobHues = BLOB_HUES.getValue(ThemeId.GROWTH),
                textPrimary = 0xFFE8EDE9L, textSecondary = 0xFF9AA79FL, textTertiary = 0xFF6B7870L,
                accent = 0xFF3FBF7FL, accentDim = 0xFF2E8F5BL,
                accentBright = 0xFF5FD69AL, accentInk = 0xFF07130CL,
                danger = DANGER_DARK, warn = WARN_DARK, info = INFO_DARK
            ),
            ThemeId.OCEAN to RawStops(
                pageBase = 0xFF0D1016L,
                blobHues = BLOB_HUES.getValue(ThemeId.OCEAN),
                textPrimary = 0xFFE6EBF2L, textSecondary = 0xFF96A1B0L, textTertiary = 0xFF69737FL,
                accent = 0xFF4A9EE0L, accentDim = 0xFF3579ACL,
                accentBright = 0xFF71B8EEL, accentInk = 0xFF06121BL,
                danger = DANGER_DARK, warn = WARN_DARK, info = INFO_DARK
            ),
            ThemeId.BLOSSOM to RawStops(
                pageBase = 0xFF141014L,
                blobHues = BLOB_HUES.getValue(ThemeId.BLOSSOM),
                textPrimary = 0xFFF0E8EBL, textSecondary = 0xFFAC9DA4L, textTertiary = 0xFF7A6C73L,
                accent = 0xFFE87BA0L, accentDim = 0xFFA9536FL,
                accentBright = 0xFFF2A0BCL, accentInk = 0xFF1B0710L,
                danger = DANGER_DARK, warn = WARN_DARK, info = INFO_DARK
            ),
            ThemeId.VIOLET to RawStops(
                pageBase = 0xFF120F18L,
                blobHues = BLOB_HUES.getValue(ThemeId.VIOLET),
                textPrimary = 0xFFEAE7F2L, textSecondary = 0xFFA29AB3L, textTertiary = 0xFF716A7CL,
                accent = 0xFFA98BE8L, accentDim = 0xFF8266C0L,
                accentBright = 0xFFC1ABF0L, accentInk = 0xFF100A1BL,
                danger = DANGER_DARK, warn = WARN_DARK, info = INFO_DARK
            )
        )

        fun of(id: ThemeId, dark: Boolean): RawStops {
            if (dark) return DARK.getValue(id)
            val (accent, accentDim, accentBright) = LIGHT_ACCENT.getValue(id)
            return RawStops(
                pageBase = LIGHT_PAGE.getValue(id),
                blobHues = BLOB_HUES.getValue(id),
                textPrimary = LIGHT_TEXT_PRIMARY,
                textSecondary = LIGHT_TEXT_SECONDARY,
                textTertiary = LIGHT_TEXT_TERTIARY,
                accent = accent, accentDim = accentDim,
                accentBright = accentBright, accentInk = LIGHT_ACCENT_INK,
                danger = DANGER_LIGHT, warn = WARN_LIGHT, info = INFO_LIGHT
            )
        }
    }
}

/**
 * 色表的对外入口。现在只是 [LiquidPalettes] 的一层薄壳：
 * 历史上 280+ 处调用点写的是 `SeedPalettes.of(...)` / `darkOf(...)`，签名保持不动，
 * 于是「换了一整套外观体系」这件事对调用点不可见。
 */
object SeedPalettes {

    /** 取指定色组 + 明暗的完整外观（色表 / 光场 / 玻璃参数同源） */
    fun look(id: ThemeId, dark: Boolean): LiquidLook = LiquidPalettes.of(id, dark)

    /** 取指定色组 + 明暗的配色 */
    fun of(id: ThemeId, dark: Boolean): Palette = LiquidPalettes.of(id, dark).palette

    /** 锁机全屏页与无障碍遮罩固定用深色（见 ADR：浅色锁机会失去「阻断感」） */
    fun darkOf(id: ThemeId): Palette = LiquidPalettes.of(id, dark = true).palette
}
