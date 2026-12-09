package com.binbin.seedtime.domain.stats

/**
 * 科目占比环的配色下标分配。
 *
 * 产品语义是「每个部分颜色不同，由系统随机生成」：用户不该去挑颜色，系统给一套看起来随机的配色。
 * 但「真随机」会让同一科目今天绿、明天紫，颜色也就失去了「指认科目」的作用。所以这里取的是
 * **确定性随机**：颜色由 subjectId 哈希出来，同一批科目在任何一个统计周期里都拿到同一套色。
 *
 * 三条约束，缺一不可：
 * 1. **确定性** —— 只由 subjectId 集合决定，与输入顺序、时长排序无关；
 * 2. **不撞色** —— 同一张图里两个科目不能同色（色板够用时），撞了线往后退一格找空位；
 * 3. **不碰色值** —— 这里只产出色板下标，色值在 `ui/theme/Palette.kt` 的 `ChartPalettes`；
 *    领域层因此保持零 Android / 零 Compose 依赖，可以纯 JVM 单测。
 */
object SliceColors {

    /**
     * 「未分类」（subjectId == null）的返回值。
     * 它不是科目，不占色板预算，UI 侧用中性灰渲染 —— 给一个抢眼的彩色反而会误导。
     */
    const val UNASSIGNED: Int = -1

    /**
     * 给一组科目分配色板下标。
     *
     * 遍历顺序与避让顺序都按 subjectId 升序（**不是**按时长降序），这样「今天哪几个科目有记录」
     * 才决定配色，时长排序变化不会让颜色互换。
     *
     * @param ids 出现的科目 id（可含 null、可重复、可乱序）
     * @param paletteSize 色板容量，须为正数（由调用方传，避免领域层反向依赖 UI 色板）
     * @return 科目 id → 色板下标；null 恒映射到 [UNASSIGNED]（仅当输入里出现过 null）
     */
    fun assign(ids: List<Long?>, paletteSize: Int): Map<Long?, Int> {
        require(paletteSize > 0) { "paletteSize 必须为正数，实际 $paletteSize" }

        val result = LinkedHashMap<Long?, Int>()
        if (ids.any { it == null }) result[null] = UNASSIGNED

        val used = BooleanArray(paletteSize)
        ids.filterNotNull().distinct().sorted().forEach { id ->
            var slot = initialSlot(id, paletteSize)
            var steps = 0
            while (used[slot] && steps < paletteSize) {
                slot = (slot + 1) % paletteSize
                steps++
            }
            // 色板被占满（科目数 > 色板容量）：回退到初始位，允许重复——
            // 此时「不撞色」已不可满足，优先保证同一科目仍然恒同色
            if (steps < paletteSize) used[slot] = true else slot = initialSlot(id, paletteSize)
            result[id] = slot
        }
        return result
    }

    /**
     * 初始色板位：subjectId 先乘黄金比例常数，再过一遍 splitmix64 式的 64 位混合，
     * 取中段位做取模。自增主键（1、2、3…）经过这样一轮也会散开，不会出现「相邻 id 相邻色」。
     */
    private fun initialSlot(id: Long, paletteSize: Int): Int {
        var x = id * GOLDEN + GOLDEN
        x = (x xor (x ushr 30)) * MIX_A
        x = (x xor (x ushr 27)) * MIX_B
        x = x xor (x ushr 31)
        return ((x ushr 3) % paletteSize).toInt()
    }

    // 0x9E3779B97F4A7C15（黄金比例）、0xBF58476D1CE4E5B9 / 0x94D049BB133111EB（splitmix64）
    // 都超过 Long.MAX_VALUE，用无符号字面量再按位重解释，避免手写补码负数字面量
    private val GOLDEN: Long = 0x9E3779B97F4A7C15uL.toLong()
    private val MIX_A: Long = 0xBF58476D1CE4E5B9uL.toLong()
    private val MIX_B: Long = 0x94D049BB133111EBuL.toLong()
}
