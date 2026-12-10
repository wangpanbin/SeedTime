package com.binbin.seedtime.ui.lockui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.binbin.seedtime.R
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.quote.EncourageStage
import com.binbin.seedtime.domain.quote.EncouragementRules
import com.binbin.seedtime.domain.quote.Quotes
import com.binbin.seedtime.domain.timer.TimerPhase
import com.binbin.seedtime.domain.timer.TimerState
import com.binbin.seedtime.service.LockAccessibilityService
import com.binbin.seedtime.service.LockAdminReceiver
import com.binbin.seedtime.ui.components.glass.FocusedNumber
import com.binbin.seedtime.ui.components.glass.GlassContainer
import com.binbin.seedtime.ui.components.glass.lockScreenBackdrop
import com.binbin.seedtime.ui.lock.EscapeDialog
import com.binbin.seedtime.ui.motion.MotionSpec
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.Outline
import com.binbin.seedtime.ui.theme.Surface
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import com.binbin.seedtime.ui.theme.WarnAmber
import com.binbin.seedtime.util.formatCountdown
import com.binbin.seedtime.util.formatMinuteOfDay
import com.binbin.seedtime.util.todayKey
import kotlinx.coroutines.delay
import java.util.Calendar
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

/** 拖动多少像素算一次「收起」。太小会误触，太大像失灵。 */
private const val DISMISS_DRAG_THRESHOLD_PX = 12f

/**
 * 锁屏专注页（原型：大时钟 / 进度环 / 鼓励语气泡 / 状态胶囊）。
 *
 * 同一个界面服务两种模式（见 ADR-0004）：
 * - **锁机模式**（`lockMode = true`）：阻断期间的唯一界面，保留约束等级标注与 PIN 紧急退出，
 *   返回键被吞掉——这是现有锁机语义，不能因为换皮而放松；
 * - **展示模式**（`lockMode = false`）：只在专注期间展示进度，不阻断任何人。
 *   返回键 / 上滑 / 解锁都会收起它（解锁收起由 [LockActivity] 监听）。
 *
 * 视觉上的两条硬约束：
 * 1. 底色走 [lockScreenBackdrop]（近黑 + α0.06 柔光），不用页面柔光场——这个页面会长时间常亮；
 * 2. 不用任何模糊，立体感靠 alpha、描边与水滴定端（ADR-0003 决策 4）。
 *
 * @param timer 计时状态（服务是唯一事实源，这里只读）
 * @param lockMode 是否锁机模式
 * @param quoteEnabled 是否显示鼓励语（复用设置里原有的「显示励志语」开关）
 * @param scheduledEngaged 定时锁机是否生效（无计时时的锁机来源）
 * @param scheduledWindow 定时锁机窗口（起始分钟, 结束分钟），锁机无计时时显示
 * @param onDismiss 展示模式下的收起回调（锁机模式不使用）
 */
@Composable
fun FocusLockScreen(
    timer: TimerState,
    lockMode: Boolean,
    quoteEnabled: Boolean,
    scheduledEngaged: Boolean,
    scheduledWindow: Pair<Int, Int>,
    onDismiss: () -> Unit
) {
    val clock = rememberClockText()
    val quoteSeed = remember { Random.nextInt() }
    val stage = EncouragementRules.stageOf(
        phase = timer.phase,
        elapsedFraction = timer.progress,
        remainingMillis = timer.remainingMillis
    )

    // 防烧屏：常亮时让内容按整分钟离散位移一两像素（幅度小于一个笔画宽，看不出来）。
    val drift = burnInDriftDp(timer.elapsedMillis)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .lockScreenBackdrop()
            .systemBarsPadding()
            .then(
                // 展示模式：上滑或下拉都能收起（计划决策 3），锁机模式不挂手势，退出只能走 PIN。
                if (lockMode) Modifier
                else Modifier.pointerInput(Unit) {
                    detectVerticalDragGestures { _, dragAmount ->
                        // 取绝对值：上下两个方向都算收起，但都不能一碰就关
                        if (abs(dragAmount) > DISMISS_DRAG_THRESHOLD_PX) onDismiss()
                    }
                }
            )
            .padding(horizontal = 24.dp)
            .padding(top = 16.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        ClockBlock(
            clock = clock,
            timer = timer,
            scheduledEngaged = scheduledEngaged,
            scheduledWindow = scheduledWindow,
            drift = drift
        )

        Spacer(Modifier.weight(1f))

        FocusRing(
            remainingMillis = timer.remainingMillis,
            plannedMillis = timer.plannedMillis,
            modifier = Modifier
                .fillMaxWidth(0.72f)
                .widthIn(max = 280.dp)
                .aspectRatio(1f)
                .offset(y = drift)
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Icon(
                    painter = painterResource(R.drawable.ic_stat_seed),
                    contentDescription = null,
                    tint = Accent,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.height(10.dp))
                FocusedNumber(
                    text = formatCountdown(timer.remainingMillis),
                    style = MaterialTheme.typography.displayLarge,
                    color = TextPrimary
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(R.string.lock_remaining),
                    color = TextSecondary,
                    fontSize = 13.sp
                )
            }
        }

        Spacer(Modifier.height(22.dp))

        if (quoteEnabled) {
            EncouragementBubble(stage = stage, seed = quoteSeed)
        }

        if (timer.degraded) {
            Spacer(Modifier.height(12.dp))
            // 降级提示：检测到系统时间被修改时，本次专注的时长不可信（用户故事 8/9）
            Text(
                text = stringResource(R.string.lock_degraded),
                color = WarnAmber,
                fontSize = 13.sp,
                textAlign = TextAlign.Center
            )
        }

        Spacer(Modifier.weight(1f))

        StatusPill(lockMode = lockMode, timer = timer)

        if (lockMode) {
            LockSafetyFooter()
        } else {
            Spacer(Modifier.height(10.dp))
            Text(
                text = stringResource(R.string.lock_screen_swipe_dismiss),
                color = TextTertiary,
                fontSize = 12.sp
            )
        }
    }
}

/**
 * 鼓励语气泡：一句强调 + 一句承接，按专注阶段换词。
 *
 * 切换是「先淡出、再淡入」两段（0–60ms 旧字消失、100–200ms 新字浮现），
 * 不做交叉淡入淡出——重叠会留下重影（ADR-0003 的零重影时序）。
 * 卡面本身不参与动画，只有文字换，所以气泡不会忽大忽小。
 */
@Composable
private fun EncouragementBubble(stage: EncourageStage, seed: Int) {
    GlassContainer(
        modifier = Modifier.fillMaxWidth(),
        glow = false,
        radius = 28.dp
    ) {
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                (
                    fadeIn(
                        tween(
                            durationMillis = MotionSpec.NEW_CONTENT_IN_END_MS -
                                MotionSpec.NEW_CONTENT_IN_START_MS,
                            delayMillis = MotionSpec.NEW_CONTENT_IN_START_MS
                        )
                    ) togetherWith fadeOut(
                        // 旧字必须在 OLD_TEXT_HIDE_END_MS 内彻底隐去，否则与新字同帧抖动
                        tween(durationMillis = MotionSpec.OLD_TEXT_HIDE_END_MS)
                    )
                    ).using(SizeTransform(clip = false))
            },
            label = "encourage"
        ) { current ->
            val quote = Quotes.of(current, seed)
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = quote.main,
                    color = TextPrimary,
                    fontSize = 16.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = quote.sub,
                    color = TextSecondary,
                    fontSize = 15.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }
}

/** 顶部：自绘大时钟 + 一行状态副行。原型顶部那个 2:08 是 OEM keyguard 时钟，我们只能自己画。 */
@Composable
private fun ClockBlock(
    clock: String,
    timer: TimerState,
    scheduledEngaged: Boolean,
    scheduledWindow: Pair<Int, Int>,
    drift: Dp
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.offset(y = drift)
    ) {
        Text(
            text = clock,
            color = TextPrimary,
            fontSize = 52.sp,
            // 等宽数字：否则分钟跳变时整行会左右微晃
            style = MaterialTheme.typography.displayMedium.copy(
                fontFeatureSettings = "tnum"
            )
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                timer.paused -> stringResource(R.string.lock_paused)
                timer.phase == TimerPhase.BREAKING -> stringResource(R.string.lock_screen_resting)
                timer.subjectName != null ->
                    timer.subjectName ?: stringResource(R.string.lock_screen_focusing)
                timer.running -> stringResource(R.string.lock_screen_focusing)
                scheduledEngaged -> stringResource(R.string.scheduled_lock_title)
                else -> stringResource(R.string.lock_title)
            },
            color = TextSecondary,
            fontSize = 14.sp
        )
        // 定时锁机且无计时时，把窗口写清楚：否则用户只知道「被锁了」，不知道到几点
        if (scheduledEngaged && !timer.running) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = stringResource(
                    R.string.scheduled_lock_window,
                    formatMinuteOfDay(scheduledWindow.first),
                    formatMinuteOfDay(scheduledWindow.second)
                ),
                color = TextTertiary,
                fontSize = 12.sp
            )
        }
    }
}

/** 底部状态胶囊：不点亮屏幕也能读到当前状态的那一行。 */
@Composable
private fun StatusPill(lockMode: Boolean, timer: TimerState) {
    // 三种状态各一句话：暂停时还写「专注进行中」就是在骗人（真机验收 N16 盯的就是这条）
    val label = when {
        timer.paused -> R.string.lock_screen_paused_dnd
        timer.phase == TimerPhase.BREAKING -> R.string.lock_screen_break_dnd
        else -> R.string.lock_screen_dnd
    }
    // 颜色必须在组合期取：drawBehind 与 background 的 lambda 都不是 @Composable
    val dotColor = Accent
    val pillColor = Surface
    val pillOutline = Outline
    // 用不透明卡面色而不是玻璃皮：ADR-0003 决策 5 规定了玻璃只给页面级容器卡，
    // 胶囊是个 chip，不该再叠一层棱与焦散影。
    Row(
        modifier = Modifier
            .background(pillColor, RoundedCornerShape(100.dp))
            .border(1.dp, pillOutline, RoundedCornerShape(100.dp))
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // 锁机模式用锁形；展示模式用一颗小圆点——后者没有「被锁住」的含义，别误导
        if (lockMode) {
            LockGlyph(color = TextSecondary, size = 13.dp)
        } else {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .drawBehind { drawCircle(color = dotColor) }
            )
        }
        Text(
            text = stringResource(label),
            color = TextSecondary,
            fontSize = 13.sp
        )
    }
}

/** 极小锁形（不引图标库，纯 Canvas 画）。 */
@Composable
private fun LockGlyph(color: Color, size: Dp) {
    Canvas(modifier = Modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        drawRoundRect(
            color = color,
            topLeft = Offset(w * 0.12f, h * 0.46f),
            size = Size(w * 0.76f, h * 0.5f),
            cornerRadius = CornerRadius(w * 0.16f, w * 0.16f)
        )
        drawArc(
            color = color,
            startAngle = 180f,
            sweepAngle = 180f,
            useCenter = false,
            topLeft = Offset(w * 0.26f, h * 0.10f),
            size = Size(w * 0.48f, h * 0.56f),
            style = Stroke(width = w * 0.16f, cap = StrokeCap.Round)
        )
    }
}

/**
 * 锁机模式必须如实标注的三行约束与紧急退出口。
 *
 * 这不是装饰：`docs/locking-capability.md` 承诺「约束等级如实标注」。
 * 展示模式没有拦截行为，所以那里一律不显示（计划决策 13）。
 */
@Composable
private fun LockSafetyFooter() {
    val context = LocalContext.current
    val serviceAlive by LockAccessibilityService.availableFlow.collectAsState()
    val adminActive = remember { LockAdminReceiver.isActive(context) }

    Spacer(Modifier.height(8.dp))
    Text(
        text = stringResource(R.string.lock_constraint_best_effort),
        color = TextTertiary,
        fontSize = 12.sp,
        textAlign = TextAlign.Center
    )
    if (adminActive) {
        Text(
            text = stringResource(R.string.lock_constraint_system),
            color = TextTertiary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
    }
    if (!serviceAlive) {
        Text(
            text = stringResource(R.string.lock_service_unavailable),
            color = TextTertiary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
    }

    Spacer(Modifier.height(10.dp))
    EscapeButton()
}

/** 紧急退出：需 6 位 PIN + 每日配额。 */
@Composable
private fun EscapeButton() {
    val context = LocalContext.current
    val settings = remember { ServiceLocator.settings(context) }
    var remaining by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        val limit = settings.currentEscapeLimit()
        val used = settings.readEscapeUsage(todayKey())
        remaining = (limit - used).coerceAtLeast(0)
    }

    TextButton(onClick = { EscapeDialog.show(context) }) {
        Text(
            text = stringResource(R.string.lock_escape) +
                "（" + stringResource(R.string.escape_remaining, remaining) + "）",
            color = TextSecondary,
            fontSize = 14.sp
        )
    }
}

// ---------------------------------------------------------------------------
// 纯函数与小工具
// ---------------------------------------------------------------------------

/** 当前时间 HH:mm，每分钟对齐刷新一次（不在组合期读时钟）。 */
@Composable
private fun rememberClockText(): String {
    var text by remember { mutableStateOf(formatClock()) }
    LaunchedEffect(Unit) {
        while (true) {
            val now = System.currentTimeMillis()
            // 对齐到下一个整分钟：不这样做会与系统时钟差半分钟
            delay(60_000L - (now % 60_000L))
            text = formatClock()
        }
    }
    return text
}

private fun formatClock(): String {
    val cal = Calendar.getInstance()
    return String.format(
        Locale.CHINA,
        "%02d:%02d",
        cal.get(Calendar.HOUR_OF_DAY),
        cal.get(Calendar.MINUTE)
    )
}

/**
 * 防烧屏的极小位移：按整分钟在 0–3dp 内取 4 档。
 * 幅度刻意小于一个笔画宽——用户看不出在动，但长期常亮时像素不会一直烧同一个点。
 */
private fun burnInDriftDp(elapsedMillis: Long): Dp {
    val minutes = (elapsedMillis / 60_000L).toInt()
    return when (abs(minutes) % 4) {
        1 -> 2.dp
        2 -> 3.dp
        3 -> 1.dp
        else -> 0.dp
    }
}
