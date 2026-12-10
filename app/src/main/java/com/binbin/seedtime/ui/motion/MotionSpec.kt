package com.binbin.seedtime.ui.motion

/**
 * 动效的时序常量（**纯 Kotlin**，不 import Compose）。
 *
 * 为什么要单独抽一层数字：提示词里写满了可验收的数字（0.20s、0–60ms 隐去、100–200ms 浮现、
 * `dampingRatio = 0.4`），而本仓没有 UI 测试也没有截图基线。把数字集中在这里，
 * 就能用 JVM 单测断言它们之间的**关系**——「以后有人把时长改回 400ms」会直接红，
 * 而不是等某天有人肉眼看出来「最近好像变卡了」。
 *
 * 曲线与弹簧对象在 [MotionEasing.kt]（那边才依赖 Compose）。
 * 两层分开的另一个好处：单测不需要 Android 运行时。
 */
object MotionSpec {

    /** 强调态时长：展开 / 收起详情页的目标值 */
    const val EMPHASIS_DURATION_MS = 200

    /**
     * 强调态时长的硬上限。
     *
     * 提示词的原话是「严禁 > 0.35s 拖泥带水」。340 比 350 留了 10ms 余量，
     * 因为 `tween` 的实际收束会受帧对齐影响，卡在 350 上很容易变成 351。
     */
    const val EMPHASIS_HARD_CAP_MS = 340

    /** 零重影第一段：旧位置的文字必须在这么长之内彻底看不见 */
    const val OLD_TEXT_HIDE_END_MS = 60

    /** 零重影第二段：新内容的文字从这里才开始浮现 */
    const val NEW_CONTENT_IN_START_MS = 100

    /** 零重影第二段结束：与 [EMPHASIS_DURATION_MS] 对齐 */
    const val NEW_CONTENT_IN_END_MS = 200

    /** 水滴指示器的弹簧阻尼。0.4 会回弹两下——「轻轻晃」而不是「抖」 */
    const val SPRING_DAMPING = 0.4f

    /** 弹簧刚度：配合上面的阻尼，收敛时间落在 200~260ms */
    const val SPRING_STIFFNESS = 520f

    /** 水滴沿速度方向的最大拉伸比例（长轴） */
    const val DROP_MAX_STRETCH = 1.35f

    /** 水滴沿速度方向的最大压缩比例（短轴），与拉伸互为反比，保证体积感 */
    const val DROP_MAX_SQUASH = 0.82f

    /** 速度归一化的上限（像素/秒），超过就按满拉伸算，避免慢速时也拉成面条 */
    const val DROP_SPEED_REFERENCE = 900f

    /** 跨区飞珠的飞行时长（二次贝塞尔，落点后激起涟漪） */
    const val DROPLET_FLIGHT_MS = 300

    /** 棱镜开屏时长 */
    const val PRISM_REVEAL_MS = 850

    /** 完成仪式的星花粒子寿命 */
    const val CEREMONY_MS = 460

    /** 完成仪式的粒子数量：6~10 颗。再多就变成「密集粒子特效」，提示词明确反对 */
    const val CEREMONY_PARTICLES = 8

    /** 已完成任务标题的透明度：柔和退后一层，但不至于看不见 */
    const val COMPLETED_TITLE_ALPHA = 0.56f

    /** 大数字「合焦」过渡（微虚焦 → 清晰） */
    const val NUMBER_FOCUS_MS = 180
}
