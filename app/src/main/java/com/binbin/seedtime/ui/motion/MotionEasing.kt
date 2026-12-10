package com.binbin.seedtime.ui.motion

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween

/**
 * 动效的曲线与弹簧对象（Compose 侧）。
 *
 * 所有数字都来自 [MotionSpec]，这里只负责把它们包成 Compose 类型——
 * 于是「时序是多少」只有一个事实源，单测只断言数字，不需要 Android 运行时。
 */

/**
 * 强调态缓动。
 *
 * `cubicBezier(0.22, 1, 0.36, 1)`：起步快、收尾长，是「原生物理感」的来源。
 * 换成 `LinearEasing` 会立刻变成「网页弹窗」的味道。
 */
val EmphasisEasing: Easing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/** 强调态补间 */
fun <T> emphasisTween(durationMillis: Int = MotionSpec.EMPHASIS_DURATION_MS): TweenSpec<T> =
    tween(durationMillis = durationMillis, easing = EmphasisEasing)

/**
 * 水滴指示器的弹簧。
 *
 * `dampingRatio = 0.4` 是刻意偏欠阻尼的：撞到目标刻度时会有一次可见的回弹。
 * 换成 `DampingRatioNoBouncy` 会「准但死」——用手感换准确率是这里要的取舍。
 */
fun dropSpring(): SpringSpec<Float> = spring(
    dampingRatio = MotionSpec.SPRING_DAMPING,
    stiffness = MotionSpec.SPRING_STIFFNESS
)

/** 完成仪式粒子：一次到位的补间，不需要回弹（回弹会让星花「抖」，像 bug） */
val CeremonyEasing: Easing = CubicBezierEasing(0.16f, 0.84f, 0.44f, 1f)
