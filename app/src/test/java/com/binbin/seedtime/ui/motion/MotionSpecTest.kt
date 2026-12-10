package com.binbin.seedtime.ui.motion

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 动效时序的内存护栏（纯 JVM）。
 *
 * 本仓没有 UI 测试、也没有截图基线（这是 Q17 明确接受的取舍），所以**没有任何东西**
 * 能自动拦住「有人把展开时长从 200ms 调到 400ms」。这个文件就是补上那一块：
 * 断言的不是某一个数字，而是数字之间的**关系**——关系才是那段动效成立的充要条件。
 *
 * 如果哪天你为了让某个过渡「更舒服」而改了 [MotionSpec]，这里红了，正确的做法是想清楚
 * 后连断言一起改，并且**在提交信息里说明为什么**；而不是把断言调松。
 */
class MotionSpecTest {

    @Test
    fun `强调态时长落在 180-240ms 之间`() {
        assertTrue(
            "展开时长 ${MotionSpec.EMPHASIS_DURATION_MS}ms 不在 180~240ms 的「干脆」区间",
            MotionSpec.EMPHASIS_DURATION_MS in 180..240
        )
    }

    @Test
    fun `所有转场时长都不得超过硬上限`() {
        // 硬上限的意义在于「管住所有转场」。只拿 EMPHASIS_DURATION_MS 跟它比是自证的：
        // 上一条用例已把展开时长锁在 180~240，那句断言永远是绿的。
        // 所以把整族转场时长都过一遍——以后新增一个 400ms 的转场会在这里红。
        val transitions = mapOf(
            "EMPHASIS_DURATION_MS" to MotionSpec.EMPHASIS_DURATION_MS,
            "OLD_TEXT_HIDE_END_MS" to MotionSpec.OLD_TEXT_HIDE_END_MS,
            "NEW_CONTENT_IN_START_MS" to MotionSpec.NEW_CONTENT_IN_START_MS,
            "NEW_CONTENT_IN_END_MS" to MotionSpec.NEW_CONTENT_IN_END_MS,
            "NUMBER_FOCUS_MS" to MotionSpec.NUMBER_FOCUS_MS,
            "DROPLET_FLIGHT_MS" to MotionSpec.DROPLET_FLIGHT_MS
        )
        transitions.forEach { (name, millis) ->
            assertTrue(
                "$name=${millis}ms 超过转场硬上限 ${MotionSpec.EMPHASIS_HARD_CAP_MS}ms",
                millis <= MotionSpec.EMPHASIS_HARD_CAP_MS
            )
        }
        assertTrue(
            "硬上限本身必须低于提示词的 0.35s 红线",
            MotionSpec.EMPHASIS_HARD_CAP_MS < 350
        )
        // 效果类（完成仪式 460ms / 棱镜开屏 850ms）故意不在这道闸里：
        // 它们不是「等它结束才能操作」的转场，各自的预算由下面的用例盯着。
    }

    @Test
    fun `零重影的三段时序必须严丝合缝`() {
        assertTrue(
            "旧文字隐去（${MotionSpec.OLD_TEXT_HIDE_END_MS}ms）必须早于新内容浮现" +
                "（${MotionSpec.NEW_CONTENT_IN_START_MS}ms），否则新旧两层文字会同时半透明叠在一起发花",
            MotionSpec.OLD_TEXT_HIDE_END_MS < MotionSpec.NEW_CONTENT_IN_START_MS
        )
        assertTrue(
            "旧文字隐去不能超过 60ms（提示词的「0–60ms 先彻底隐去」）",
            MotionSpec.OLD_TEXT_HIDE_END_MS <= 60
        )
        assertTrue(
            "新内容浮现必须从 100ms 之后开始（提示词的「100–200ms 再清晰浮出」）",
            MotionSpec.NEW_CONTENT_IN_START_MS >= 100
        )
        assertTrue(
            "新内容浮现结束（${MotionSpec.NEW_CONTENT_IN_END_MS}ms）不能早于开始",
            MotionSpec.NEW_CONTENT_IN_END_MS > MotionSpec.NEW_CONTENT_IN_START_MS
        )
        assertTrue(
            "新内容浮现结束不能晚于整体时长 ${MotionSpec.EMPHASIS_DURATION_MS}ms",
            MotionSpec.NEW_CONTENT_IN_END_MS <= MotionSpec.EMPHASIS_DURATION_MS
        )
    }

    @Test
    fun `水滴弹簧是欠阻尼的，会回弹两下`() {
        assertTrue(
            "阻尼比 ${MotionSpec.SPRING_DAMPING} 必须小于 1（欠阻尼）：等于 1 就没有回弹，" +
                "手感会从「水滴」变成「滑杆」",
            MotionSpec.SPRING_DAMPING in 0.2f..0.6f
        )
    }

    @Test
    fun `水滴的拉伸与挤压互为反比`() {
        assertTrue(
            "拉伸上限 ${MotionSpec.DROP_MAX_STRETCH} 必须大于 1",
            MotionSpec.DROP_MAX_STRETCH > 1f
        )
        assertTrue(
            "挤压上限 ${MotionSpec.DROP_MAX_SQUASH} 必须小于 1",
            MotionSpec.DROP_MAX_SQUASH < 1f
        )
        // 体积近似守恒：拉伸多少，横向就压多少。差得太多会像「被拉长的橡皮糖」。
        val volumeDrift = MotionSpec.DROP_MAX_STRETCH * MotionSpec.DROP_MAX_SQUASH
        assertTrue(
            "拉伸×挤压 = ${"%.3f".format(volumeDrift)}，偏离 1 太多就失去液体的体积感",
            volumeDrift in 0.95f..1.15f
        )
    }

    @Test
    fun `完成仪式只用少量粒子`() {
        assertTrue(
            "粒子数 ${MotionSpec.CEREMONY_PARTICLES} 超出 6~10 颗：再多就是提示词明确反对的「密集粒子特效」",
            MotionSpec.CEREMONY_PARTICLES in 6..10
        )
        assertTrue(
            "仪式时长 ${MotionSpec.CEREMONY_MS}ms 要短到不打断下一步操作",
            MotionSpec.CEREMONY_MS in 300..700
        )
    }

    @Test
    fun `已完成标题的透明度是柔和退后而不是消失`() {
        assertTrue(
            "已完成标题 alpha=${MotionSpec.COMPLETED_TITLE_ALPHA}，要在 0.5~0.7 之间：" +
                "低于 0.5 会显得像禁用项，高于 0.7 就退不下去",
            MotionSpec.COMPLETED_TITLE_ALPHA in 0.5f..0.7f
        )
    }

    @Test
    fun `飞珠与开屏的时长各就各位`() {
        assertTrue(
            "飞珠飞行 ${MotionSpec.DROPLET_FLIGHT_MS}ms 要短到「看起来是因果」",
            MotionSpec.DROPLET_FLIGHT_MS in 240..400
        )
        assertTrue(
            "棱镜开屏 ${MotionSpec.PRISM_REVEAL_MS}ms 必须小于 1 秒（提示词的「< 1 秒仪式感」）",
            MotionSpec.PRISM_REVEAL_MS < 1000
        )
    }

    @Test
    fun `大数字合焦比页面转场更短`() {
        assertTrue(
            "合焦 ${MotionSpec.NUMBER_FOCUS_MS}ms 应短于页面转场 ${MotionSpec.EMPHASIS_DURATION_MS}ms：" +
                "数字变化是「就地」的微动，抢戏会让人以为整块内容在重排",
            MotionSpec.NUMBER_FOCUS_MS < MotionSpec.EMPHASIS_DURATION_MS
        )
    }
}
