package com.binbin.seedtime.ui.theme

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * 液态玻璃外观的**纯 Kotlin** 数据层与数学层。
 *
 * 为什么这一层不能碰 Compose / Android：与 [Palette] 当初的理由逐条相同——
 * 1. 无障碍服务的锁机遮罩是原生 `TextView`，只能拿到纯色 Long；
 * 2. `GlassContrastTest` 要在没有 Android 运行时的 JVM 上把对比度算出来。
 *
 * ## 这里解决的核心问题
 *
 * 玻璃一旦「半透明」，`ThemePaletteTest` 里 `textPrimary/surface ≥ 7:1` 这类断言就变成空话：
 * 真实像素是「柔光场 + 玻璃」的合成结果，而断言对象只是一个 token。
 * 本文件的解法是：**运行时绘制与单测断言共用同一份合成结果**——
 * 卡片最终画出来的不透明色，就是 [LiquidPalettes] 在这里用 [composite] 算好的那个值。
 * 于是断言指向真实像素，而不是指向一个「看起来像」的常量。
 *
 * ## 需要一起读的几条不变量
 *
 * - [GlassLimits] 里的上限是**可断言**的阈值，不是注释里的口头约定；
 * - 「最坏合成点」的定义写死在 [LiquidPalettes] 的 `bodyOf` 里，改动即等于改断言口径；
 * - 装饰层（棱 / 焦散影）不承载文字，所以它们不参与文本对比度断言。
 */
object GlassLimits {

    /** 单团柔光的 alpha 上限。超过就不再是「低饱和柔光」，而是彩色斑块。 */
    const val BLOB_ALPHA_MAX = 0.24f

    /** 玻璃从底部柔光「透」进来的颜色 alpha 上限。80% 清透靠的就是它足够小。 */
    const val TINT_ALPHA_MAX = 0.10f

    /** 顶左镜面棱的高光 alpha 上限。再高就会在深色底上炸成白线。 */
    const val RIM_ALPHA_MAX = 0.55f

    /**
     * 装饰色的 HSL 饱和度上限。
     *
     * 提示词禁的是「`#7C3AED` / `#EC4899` 那种高饱和紫粉**渐变**」——
     * 落成可断言的规则就是：**装饰层**（柔光、棱、焦散影）饱和度一律 ≤ 0.55。
     * 功能色（[Palette.accent]、语义色）不在此列：它们要被 WCAG 护栏管，也被用户记忆锁着，
     * 强行压饱和度只会让按钮变灰、让「红=错误」失效。
     */
    const val DECOR_SATURATION_MAX = 0.55f
}

// ---------------------------------------------------------------------------
// ARGB 数学（纯函数，测试与运行时共用）
// ---------------------------------------------------------------------------

/** 取 alpha，返回 0..1 */
fun alphaOf(argb: Long): Double = ((argb ushr 24) and 0xFF).toDouble() / 255.0

/** 取某个通道（16=R / 8=G / 0=B） */
fun channelOf(argb: Long, shift: Int): Int = ((argb ushr shift) and 0xFF).toInt()

/** 拼一个 ARGB Long */
fun argbOf(a: Int, r: Int, g: Int, b: Int): Long =
    ((a.toLong() and 0xFF) shl 24) or
        ((r.toLong() and 0xFF) shl 16) or
        ((g.toLong() and 0xFF) shl 8) or
        (b.toLong() and 0xFF)

/** 只换 alpha，不动 RGB */
fun withAlpha(color: Long, alpha: Float): Long =
    (color and 0x00FFFFFFL) or
        ((alpha.coerceIn(0f, 1f) * 255f).roundToInt().toLong() shl 24)

/**
 * HSL → 不透明 ARGB。
 *
 * 装饰色全部由它生成，而不是手写十六进制：这样「饱和度 ≤ [GlassLimits.DECOR_SATURATION_MAX]」
 * 是构造出来的性质，而不是靠人肉挑色时碰巧满足。色相仍是人定的（见 [RawStops.blobHues]）。
 */
fun hslOf(hue: Float, saturation: Float, lightness: Float): Long {
    val h = ((hue % 360f) + 360f) % 360f
    val s = saturation.coerceIn(0f, 1f)
    val l = lightness.coerceIn(0f, 1f)
    val c = (1f - abs(2f * l - 1f)) * s
    val x = c * (1f - abs((h / 60f) % 2f - 1f))
    val m = l - c / 2f
    val (r, g, b) = when {
        h < 60f -> Triple(c, x, 0f)
        h < 120f -> Triple(x, c, 0f)
        h < 180f -> Triple(0f, c, x)
        h < 240f -> Triple(0f, x, c)
        h < 300f -> Triple(x, 0f, c)
        else -> Triple(c, 0f, x)
    }
    fun ch(v: Float) = ((v + m) * 255f).roundToInt().coerceIn(0, 255)
    return argbOf(0xFF, ch(r), ch(g), ch(b))
}

/**
 * alpha 合成：`overlay` 压在 `base` 上，结果不透明。
 *
 * 前提：[base] 不透明。柔光场与卡片底都满足这个前提，函数不做防御性分支——
 * 半透明的 base 会让「算出来的色」与「画出来的色」不再一致，那正是本文件要避免的事。
 */
fun composite(base: Long, overlay: Long): Long {
    val a = alphaOf(overlay)
    if (a >= 1.0) return overlay
    fun mix(shift: Int): Int {
        val under = channelOf(base, shift)
        val over = channelOf(overlay, shift)
        return (over * a + under * (1.0 - a)).roundToInt().coerceIn(0, 255)
    }
    return argbOf(255, mix(16), mix(8), mix(0))
}

/** WCAG 2.1 相对亮度 */
fun luminanceOf(argb: Long): Double {
    fun channel(shift: Int): Double {
        val raw = channelOf(argb, shift) / 255.0
        return if (raw <= 0.03928) raw / 12.92 else Math.pow((raw + 0.055) / 1.055, 2.4)
    }
    return 0.2126 * channel(16) + 0.7152 * channel(8) + 0.0722 * channel(0)
}

/** WCAG 2.1 对比度，返回 1.0..21.0 */
fun contrastOf(a: Long, b: Long): Double {
    val la = luminanceOf(a)
    val lb = luminanceOf(b)
    val hi = maxOf(la, lb)
    val lo = minOf(la, lb)
    return (hi + 0.05) / (lo + 0.05)
}

/** HSL 饱和度（与 [hslOf] 同一套定义） */
fun saturationOf(argb: Long): Double {
    val r = channelOf(argb, 16) / 255.0
    val g = channelOf(argb, 8) / 255.0
    val b = channelOf(argb, 0) / 255.0
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val lightness = (max + min) / 2.0
    val delta = max - min
    if (delta == 0.0) return 0.0
    return if (lightness <= 0.5) delta / (max + min) else delta / (2.0 - max - min)
}

/** 色相角（0..360），只用于让测试能谈「四个色组是不是真的分得开」 */
fun hueOf(argb: Long): Double {
    val r = channelOf(argb, 16) / 255.0
    val g = channelOf(argb, 8) / 255.0
    val b = channelOf(argb, 0) / 255.0
    val max = maxOf(r, g, b)
    val min = minOf(r, g, b)
    val delta = max - min
    if (delta == 0.0) return 0.0
    val hue = when (max) {
        r -> 60.0 * (((g - b) / delta) % 6.0)
        g -> 60.0 * (((b - r) / delta) + 2.0)
        else -> 60.0 * (((r - g) / delta) + 4.0)
    }
    return (hue + 360.0) % 360.0
}

// ---------------------------------------------------------------------------
// 光场与玻璃 token
// ---------------------------------------------------------------------------

/**
 * 数学同心圆角：`R_inner = max(0, R_outer - padding)`。
 *
 * 提示词点名的一条硬规则，所以放在纯 Kotlin 层（与色表同层）且可被 JVM 单测直接断言。
 * 内外圆角不相等时，两条弧线不同心，眼睛会在卡片四个角上看到一条多余的弧。
 */
fun concentricInnerRadius(outerDp: Float, paddingDp: Float): Float =
    (outerDp - paddingDp).coerceAtLeast(0f)


/**
 * 一团柔光。坐标与半径都是相对值（`cx` / `cy` / `radius` 相对屏幕短边），
 * 于是同一份数据在任意尺寸的屏幕上按比例还原，单测也能拿同一份数据算「最坏点」。
 */
data class LightBlob(
    val cx: Float,
    val cy: Float,
    val radius: Float,
    /** 已含 alpha（≤ [GlassLimits.BLOB_ALPHA_MAX]） */
    val color: Long
)

/** 一整页底下的柔光场：一个基色 + 3~4 团低饱和柔光 */
data class LightField(val base: Long, val blobs: List<LightBlob>) {

    /**
     * 光场上真实可能出现的像素色（粗采样 + 关键点）。
     *
     * 为什么是采样而不是「把四团全叠起来」：四个圆心分散在四极，任何一点都不可能同时拿到
     * 四团的最大 alpha。旧写法把「全部叠加」当最坏情形，凭空造出一个比现实暗得多的底，
     * 结果逼着语义色（警告黄）压到发黑才算达标——那不是护栏，是用一个不存在的像素罚人。
     *
     * 为什么网格之外还要把**柔光中心**单列：径向衰减的极值就发生在圆心（falloff = 1），
     * 而 16×16 网格的格心不一定落到圆心上。只在网格上采样会系统性漏掉最暗/最亮的那一个像素，
     * 于是断言的“最坏点”比现实乐观一点。`GlassGeometryTest` 里有一条用例专门盯这个误差。
     *
     * 采样按真实径向衰减算（线性衰减到半径外为 0，与 `Brush.radialGradient` 的默认插值同向）。
     * 结果缓存在实例上：8 套外观一次算完，测试直接复用。
     */
    val backdropCandidates: List<Long> by lazy {
        val grid = 16
        val out = ArrayList<Long>(grid * grid + blobs.size + 1)
        out += base
        // 关键点：每团自己的圆心（falloff 最大处）
        blobs.forEach { out += composite(base, it.color) }
        for (iy in 0 until grid) {
            for (ix in 0 until grid) {
                val x = (ix + 0.5f) / grid
                val y = (iy + 0.5f) / grid
                var acc = base
                blobs.forEach { blob ->
                    val dx = x - blob.cx
                    val dy = y - blob.cy
                    val distance = kotlin.math.sqrt(dx * dx + dy * dy)
                    val falloff = (1f - distance / blob.radius).coerceIn(0f, 1f)
                    if (falloff > 0f) {
                        acc = composite(acc, withAlpha(blob.color, (alphaOf(blob.color) * falloff).toFloat()))
                    }
                }
                out += acc
            }
        }
        out
    }
}

/**
 * 玻璃卡的绘制参数。
 *
 * [body] / [bodyHigh] / [bodyGlow] 是**已合成好的不透明色**：`GlassContainer` 直接填它们，
 * 不再在 Compose 里叠一层半透明——这正是让 `GlassContrastTest` 的断言指向真实像素的前提。
 * [rimStrong] / [rimWeak] / [caustic] 是装饰（棱与焦散影），不承载文字，可以带 alpha。
 */
data class GlassTokens(
    /** 卡体基色（未叠柔光）：留给单测复算合成过程，也被 UI 当「最坏情形底」用 */
    val cardBase: Long,
    /** 常规卡面（不透明） */
    val body: Long,
    /** 卡内次级面（不透明） */
    val bodyHigh: Long,
    /** 主角卡：带一点点该色组的彩光（不透明） */
    val bodyGlow: Long,
    /** 顶左镜面棱的强段 */
    val rimStrong: Long,
    /** 棱远离光源那一侧的衰减段 */
    val rimWeak: Long,
    /** 同色系焦散底影 */
    val caustic: Long,
    /** 从柔光透进卡面的 alpha（仅用于追溯与断言） */
    val tintAlpha: Float,
    /** 主角卡额外叠的彩光（已含 alpha，仅用于追溯与断言） */
    val glowTint: Long
)

/** 一套完整外观：色表 + 光场 + 玻璃参数。三者必须同源，否则「透」会穿帮。 */
data class LiquidLook(
    val palette: Palette,
    val field: LightField,
    val glass: GlassTokens
)

/**
 * 4 个柔光色组 × 明暗 = 8 套外观。
 *
 * 键仍是 [ThemeId] 的四个旧 key（`growth` / `ocean` / `blossom` / `violet`），语义从
 * 「主题」改成「柔光色组」：落库的 key 一个都没变，所以 DataStore、导出文件、
 * `ThemeId.from()` 的向后兼容全部不需要迁移（见 ADR-0003 决策 1）。
 *
 * 8 套在类初始化时一次算完并存表：颜色推导里有浮点运算与对比度计算，绝不能放进组合期逐帧重算。
 */
object LiquidPalettes {

    // 浅色卡片本体比纯白低一档（#FBFCFD → #F2F6F8）：
    // 真机验收时发现「顶左亮棱」在白卡上是白描白——立体感全丢。
    // 白卡与白棱只能留一个，所以把卡体压下去，让白棱有地方显出来。
    private const val CARD_LIGHT = 0xFFF2F6F8L
    private const val CARD_LIGHT_HIGH = 0xFFEBF1F4L

    // 深色是云母（mica）而不是纯黑：纯黑纸上放玻璃会丢掉所有层次（提示词的硬要求）。
    private const val CARD_DARK = 0xFF16191DL
    private const val CARD_DARK_HIGH = 0xFF1C2126L

    /** 柔光透进卡面的比例：浅色稍收敛，深色略放开（深色底本来就暗，需要一点彩） */
    private const val TINT_LIGHT = 0.07f
    private const val TINT_DARK = 0.10f

    /**
     * 主角卡额外带的那一点点彩光。
     *
     * 取 0.098 而不是 0.100：`withAlpha` 把 0.10×255=25.5 四舍五入成 26，
     * 反算回来就是 0.1019，直接顶破 `TINT_ALPHA_MAX`。量化误差也算误差。
     */
    private const val GLOW_ALPHA = 0.098f

    /** 柔光位置：左上 / 右上 / 左下 / 右下，半径略错开，避免看起来像公式化对称 */
    private val ANCHORS = listOf(
        Triple(0.18f, 0.14f, 0.62f),
        Triple(0.88f, 0.26f, 0.54f),
        Triple(0.10f, 0.82f, 0.58f),
        Triple(0.72f, 0.94f, 0.50f)
    )

    private val TABLE: Map<ThemeId, Pair<LiquidLook, LiquidLook>> = buildMap {
        ThemeId.entries.forEach { id ->
            put(id, build(id, dark = false) to build(id, dark = true))
        }
    }

    fun of(themeId: ThemeId, dark: Boolean): LiquidLook {
        val (light, darkLook) = TABLE.getValue(themeId)
        return if (dark) darkLook else light
    }

    /** 全部 8 套，供单测遍历（顺序稳定：先 4 个浅色，再 4 个深色） */
    fun all(): List<LiquidLook> =
        ThemeId.entries.map { of(it, dark = false) } + ThemeId.entries.map { of(it, dark = true) }

    private fun build(id: ThemeId, dark: Boolean): LiquidLook {
        val raw = RawStops.of(id, dark)

        // ---- 1. 柔光场 ----
        val blobLightness = if (dark) 0.42f else 0.64f
        val alphas = if (dark) {
            listOf(0.18f, 0.15f, 0.12f, 0.10f)
        } else {
            listOf(0.20f, 0.17f, 0.14f, 0.11f)
        }
        val blobs = raw.blobHues.mapIndexed { index, hue ->
            val (cx, cy, radius) = ANCHORS[index]
            LightBlob(
                cx = cx,
                cy = cy,
                radius = radius,
                color = withAlpha(
                    hslOf(hue, GlassLimits.DECOR_SATURATION_MAX * 0.8f, blobLightness),
                    alphas[index]
                )
            )
        }
        val field = LightField(base = raw.pageBase, blobs = blobs)

        // ---- 2. 卡面：中性卡体 + 最多 TINT 的柔光透进来 ----
        val candidates = field.backdropCandidates
        val tintAlpha = if (dark) TINT_DARK else TINT_LIGHT
        val cardBase = if (dark) CARD_DARK else CARD_LIGHT
        val cardBaseHigh = if (dark) CARD_DARK_HIGH else CARD_LIGHT_HIGH

        // 主角卡的彩光用**强调色的色相 + 浅色**来混：
        // 直接混强讬色会把白卡抹暗，反而把卡上的文字对比度拉下 3:1（第一版就是这么错的）。
        // 物理上也对：光不是把玻璃抹脏，是给玻璃上一层颜色。
        val glowTint = withAlpha(
            hslOf(
                hueOf(raw.accent).toFloat(),
                GlassLimits.DECOR_SATURATION_MAX * 0.8f,
                if (dark) 0.58f else 0.82f
            ),
            GLOW_ALPHA
        )

        val body = bodyOf(raw.textPrimary, cardBase, candidates, tintAlpha)
        val bodyHigh = bodyOf(raw.textPrimary, cardBaseHigh, candidates, tintAlpha)
        val bodyGlow = bodyOf(raw.textPrimary, cardBase, candidates, tintAlpha, extra = glowTint)

        // 棱与焦散影同样只取强调色的色相，不走功能色本身：它们是装饰层，受
        // GlassLimits.DECOR_SATURATION_MAX 管束（强讬色写进去就是 0.75，直接破线）。
        val accentHue = hueOf(raw.accent).toFloat()
        val decorOfAccent = hslOf(
            accentHue,
            GlassLimits.DECOR_SATURATION_MAX * 0.8f,
            if (dark) 0.62f else 0.52f
        )
        val causticOfAccent = hslOf(
            accentHue,
            GlassLimits.DECOR_SATURATION_MAX * 0.8f,
            if (dark) 0.40f else 0.42f
        )

        val glass = GlassTokens(
            cardBase = cardBase,
            body = body,
            bodyHigh = bodyHigh,
            bodyGlow = bodyGlow,
            rimStrong = withAlpha(0xFFFFFFFFL, if (dark) 0.28f else 0.55f),
            rimWeak = withAlpha(decorOfAccent, if (dark) 0.20f else 0.16f),
            // 焦散影 alpha 无上限（它不承载文字），但太淡等于没有：
            // 真机上 0.16 在浅色柔光场上几乎看不见，拉到 0.34 才读得出「这影子带颜色」。
            caustic = withAlpha(causticOfAccent, if (dark) 0.30f else 0.34f),
            tintAlpha = tintAlpha,
            glowTint = glowTint
        )

        // ---- 3. 色表：文本/强调/语义沿用既有值（已被 WCAG 管着），面与描边来自合成结果 ----
        val palette = Palette(
            themeId = id,
            dark = dark,
            bg = field.base,
            surface = body,
            surfaceHigh = bodyHigh,
            outline = composite(body, withAlpha(raw.textPrimary, 0.12f)),
            textPrimary = raw.textPrimary,
            textSecondary = raw.textSecondary,
            textTertiary = raw.textTertiary,
            accent = raw.accent,
            accentDim = raw.accentDim,
            accentBright = raw.accentBright,
            accentInk = raw.accentInk,
            danger = raw.danger,
            warn = raw.warn,
            info = raw.info
        )
        return LiquidLook(palette = palette, field = field, glass = glass)
    }

    /**
     * 「最坏合成点」的定义就在这里，改动等于改断言口径，所以写清楚：
     *
     * 在光场的全部底色备选里，把 [tintAlpha] 的柔光叠到卡体基色上，取与 [text] 对比度**最低**的那个。
     * 浅色模式文本是深色 → 最低对比出现在最暗的底；深色模式文本是浅色 → 出现在最亮的底。
     * 取 min 一并覆盖两个方向，不必分情况写。
     */
    private fun bodyOf(
        text: Long,
        cardBase: Long,
        candidates: List<Long>,
        tintAlpha: Float,
        extra: Long? = null
    ): Long = candidates
        .map { backdrop ->
            val tinted = composite(cardBase, withAlpha(backdrop, tintAlpha))
            if (extra == null) tinted else composite(tinted, extra)
        }
        .minByOrNull { contrastOf(text, it) }
        ?: cardBase
}

/**
 * 锁屏专注页的底色（ADR-0004）。
 *
 * 为什么不直接用 [LiquidPalettes] 的柔光场：专注页会长时间常亮（「专注时保持屏幕常亮」默认开），
 * 页面底越亮，耗电与 OLED 烧屏风险越高。所以这里把底色压到近黑，圆团柔光只留 α ≈ 6%，
 * 既保住「玻璃压在一层带色相的底上」这条外观规则，又不至于在黑底上变成四块彩色斑。
 *
 * 与其余色表同层（纯 Kotlin、不碰 Compose）的理由只有一个：
 * **绘制用的数据必须就是单测断言的那份数据**，否则 [contrastOf] 算出来的数字又变成空话。
 */
object LockScreenField {

    /** 近黑（带一点绿相）。刻意不是 `#000000`：纯黑纸会让玻璃棱与焦散影一齐消失。 */
    const val BASE = 0xFF050806L

    /** 锁屏页柔光的 alpha 上限。这里比正常页面（0.24）低一个数量级，是省电/防烧屏的代价。 */
    const val BLOB_ALPHA = 0.06f

    private val TABLE: Map<ThemeId, LightField> = buildMap {
        ThemeId.entries.forEach { id ->
            // 只借用色组的**色相**（取自深色光场），alpha 一律重写成 0.06
            val source = LiquidPalettes.of(id, dark = true).field
            put(
                id,
                LightField(
                    base = BASE,
                    blobs = source.blobs.map { it.copy(color = withAlpha(it.color, BLOB_ALPHA)) }
                )
            )
        }
    }

    fun of(themeId: ThemeId): LightField = TABLE.getValue(themeId)

    /** 4 套（锁屏页固定深色，不分明暗），供单测遍历 */
    fun all(): List<LightField> = ThemeId.entries.map { of(it) }
}
