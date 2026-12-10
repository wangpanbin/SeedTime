package com.binbin.seedtime.ui.nav

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import com.binbin.seedtime.ui.motion.EmphasisEasing
import com.binbin.seedtime.ui.motion.MotionSpec

/**
 * 共享元素转场的作用域传递。
 *
 * `SharedTransitionLayout` 必须包在 `NavHost` **外面**（它是跨目的地共享的容器），
 * 而具体到某一行的 `sharedBounds` 又必须在目的地内部调用——两头隔着好几层。
 * 所以用两个 CompositionLocal 把它递下去，而不是把 scope 当参数一路手工往下传：
 * 后者会让 `TasksScreen` / `TaskDetailScreen` 的签名里多出两个只有转场在用的参数。
 *
 * 两个 local 都可能是 null（单测、Preview、任何没包 `SharedTransitionLayout` 的场景），
 * 此时 [sharedCard] 退化成不加任何 modifier —— 页面照常渲染，只是没有转场。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
val LocalSharedTransitionScope = staticCompositionLocalOf<SharedTransitionScope?> { null }

/** 目的地自己的可见性作用域。`sharedBounds` 需要它来知道「什么时候算进入/离开」 */
val LocalSharedVisibilityScope = staticCompositionLocalOf<AnimatedVisibilityScope?> { null }

/**
 * 把一个可组合标成共享卡面。
 *
 * 只包**卡面骨架**，不包文字——文字一旦进了共享层，新旧两层文字会在转场中途同时半透明，
 * 那正是提示词点名禁止的「重影发花」。文字的显隐由调用点按
 * [MotionSpec.OLD_TEXT_HIDE_END_MS] / [MotionSpec.NEW_CONTENT_IN_START_MS] 自己排期。
 *
 * 时长与曲线严格用 [MotionSpec.EMPHASIS_DURATION_MS] / [EmphasisEasing]：
 * 默认的 `spring()` 会拖到 400ms 以上，超了提示词的 0.35s 红线。
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun Modifier.sharedCard(key: String): Modifier {
    val sharedScope = LocalSharedTransitionScope.current ?: return this
    val visibilityScope = LocalSharedVisibilityScope.current ?: return this
    return with(sharedScope) {
        this@sharedCard.sharedBounds(
            sharedContentState = rememberSharedContentState(key = key),
            animatedVisibilityScope = visibilityScope,
            boundsTransform = { _, _ ->
                tween(durationMillis = MotionSpec.EMPHASIS_DURATION_MS, easing = EmphasisEasing)
            }
        )
    }
}
