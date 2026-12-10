package com.binbin.seedtime.ui.home

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import java.util.Locale
import com.binbin.seedtime.R
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.stats.StatsAggregator
import com.binbin.seedtime.domain.timer.TimerPhase
import com.binbin.seedtime.service.FocusTimerService
import com.binbin.seedtime.service.LockAccessibilityService
import com.binbin.seedtime.service.LockRuntime
import com.binbin.seedtime.ui.components.SectionCard
import com.binbin.seedtime.ui.components.SettingRow
import com.binbin.seedtime.ui.components.glass.FocusedNumber
import com.binbin.seedtime.ui.components.glass.GlassContainer
import com.binbin.seedtime.ui.components.glass.LiquidMinuteScale
import com.binbin.seedtime.ui.motion.dropletLayer
import com.binbin.seedtime.ui.motion.rememberDropletController
import com.binbin.seedtime.ui.lock.EscapeDialog
import com.binbin.seedtime.ui.lockui.LockActivity
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.AccentInk
import com.binbin.seedtime.ui.theme.SurfaceHigh
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import com.binbin.seedtime.ui.theme.WarnAmber
import com.binbin.seedtime.util.formatCountdown
import kotlinx.coroutines.launch

/**
 * 首页：一键开始专注。
 *
 * 布局顺序按「一眼能用」排：目标倒计时常驻在最上，
 * 计时区最大，一键时长与科目标签紧挨着开始按钮。
 */
@Composable
fun HomeScreen(
    onOpenSubjects: () -> Unit,
    onOpenDdays: () -> Unit,
    onOpenLockConfig: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { ServiceLocator.settings(context) }
    val timer by FocusTimerService.state.collectAsState()
    val oneTap by settings.oneTapMinutes.collectAsState(initial = listOf(25, 45, 60))
    val lockEnabled by settings.lockEnabled.collectAsState(initial = false)
    val lockScreenFocus by settings.lockScreenFocus.collectAsState(initial = false)
    val subjects by ServiceLocator.subjects(context).subjects
        .collectAsState(initial = emptyList())
    val ddays by ServiceLocator.ddays(context).ddays.collectAsState(initial = emptyList())

    var selectedMinutes by remember { mutableIntStateOf(25) }
    var selectedSubjectId by remember { mutableStateOf<Long?>(null) }
    var pinConfigured by remember { mutableStateOf(false) }

    // 飞珠：开始按铃 → 计时卡。两个位置都按**窗口坐标**记录，绘制时统一减去本层原点。
    val droplets = rememberDropletController()
    var timerCardBounds by remember { mutableStateOf<Rect?>(null) }
    var startButtonBounds by remember { mutableStateOf<Rect?>(null) }

    // 锁机开关的前置条件只能读一次快照（PIN 只存哈希，没有可观察的 flow）
    LaunchedEffect(Unit) {
        pinConfigured = settings.isEscapePinConfigured()
    }

    // 一键时长被改动后，当前选择若已失效则回到第一个
    LaunchedEffect(oneTap) {
        if (oneTap.isNotEmpty() && selectedMinutes !in oneTap) {
            selectedMinutes = oneTap.first()
        }
    }

    val running = timer.phase != TimerPhase.IDLE
    // 锁机进行中：计时状态与运行时状态任一为真都算锁定
    // （无障碍服务与计时服务的就位顺序不确定，不能只看其中一个）
    val lockEngaged = running && (timer.lockActive || LockRuntime.active)
    // 锁屏专注页的入口：锁机中叫「返回锁机」，仅展示模式下叫「锁屏专注」。
    // 展示模式下用户可能已经把它收起了（解锁 / 上滑），这里是唯一找回来的路。
    val canOpenLockScreen = lockEngaged || (running && lockScreenFocus)
    val selectedSubject = subjects.firstOrNull { it.id == selectedSubjectId }
    // 订阅服务可用状态：用户在系统设置里开关无障碍服务后，界面立刻跟着变
    val serviceAlive by LockAccessibilityService.availableFlow.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .dropletLayer(droplets, Accent)
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 32.dp)
    ) {
        DdayBanner(ddays = ddays, onClick = onOpenDdays)

        Spacer(Modifier.height(20.dp))

        // 计时区：运行时显示倒计时，空闲时显示选中的时长。
        //
        // 全站两块「主角卡」之一（二八法则的 20%）：它允许透出本组色相的彩光。
        // 卡体仍是不透明合成色（见 GlassTokens.bodyGlow），所以大字对比度依然可断言。
        GlassContainer(
            modifier = Modifier
                .fillMaxWidth()
                .onGloballyPositioned { timerCardBounds = it.boundsInWindow() },
            glow = true,
            contentPadding = PaddingValues(vertical = 28.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                contentAlignment = Alignment.Center
            ) {
                // 等宽数字（tnum）+ 变化时合焦：倒数跳秒时整行不会左右微晃
                FocusedNumber(
                    text = if (running) formatCountdown(timer.remainingMillis) else formatMinutes(selectedMinutes),
                    style = MaterialTheme.typography.displayLarge,
                    color = Accent
                )
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = when {
                running && timer.paused -> stringResource(R.string.home_paused)
                running && timer.phase == TimerPhase.FOCUSING ->
                    timer.subjectName ?: stringResource(R.string.home_running)
                running && timer.pauseCount > 0 ->
                    stringResource(R.string.home_break_with_pauses, timer.pauseCount)
                running -> stringResource(R.string.home_running)
                else -> stringResource(R.string.home_one_tap_title)
            },
            color = TextSecondary,
            fontSize = 13.sp,
            modifier = Modifier.fillMaxWidth(),
            textAlign = TextAlign.Center
        )

        // 降级提示：系统时间被改过时，本次专注的时长不可信（用户故事 8/9）
        if (running && timer.degraded) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.lock_degraded),
                color = WarnAmber,
                fontSize = 12.sp,
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center
            )
        }

        Spacer(Modifier.height(20.dp))

        // 一键时长：液态刻度尺（水滴指示器）。点一下就能选，不增加任何确认步骤。
        LiquidMinuteScale(
            options = oneTap,
            selected = selectedMinutes,
            enabled = !running,
            onSelect = { selectedMinutes = it }
        )

        Spacer(Modifier.height(14.dp))

        // 科目标签
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            subjects.forEach { subject ->
                FilterChip(
                    selected = selectedSubjectId == subject.id,
                    onClick = {
                        selectedSubjectId =
                            if (selectedSubjectId == subject.id) null else subject.id
                    },
                    label = { Text(subject.name) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Accent,
                        selectedLabelColor = AccentInk,
                        labelColor = TextSecondary
                    )
                )
            }
        }

        Spacer(Modifier.height(20.dp))

        if (running) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // 暂停 / 继续：暂停不解除锁机、不作废本次专注，暂停时长不计入账本
                if (timer.phase == TimerPhase.FOCUSING || timer.paused) {
                    OutlinedButton(
                        onClick = {
                            context.startService(
                                Intent(context, FocusTimerService::class.java).apply {
                                    action = if (timer.paused) FocusTimerService.ACTION_RESUME
                                    else FocusTimerService.ACTION_PAUSE
                                }
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(
                                if (timer.paused) R.string.home_resume else R.string.home_pause
                            ),
                            color = TextSecondary
                        )
                    }
                }
                OutlinedButton(
                    onClick = {
                        if (lockEngaged) {
                            // 锁机中结束专注 = 紧急退出：必须过 6 位 PIN 与每日配额，
                            // 不能直连 ACTION_STOP 绕过受控路径
                            EscapeDialog.show(context)
                        } else {
                            context.startService(
                                Intent(context, FocusTimerService::class.java).apply {
                                    action = FocusTimerService.ACTION_STOP
                                }
                            )
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.home_stop), color = TextSecondary)
                }
                if (canOpenLockScreen) {
                    OutlinedButton(
                        onClick = {
                            context.startActivity(
                                Intent(context, LockActivity::class.java).apply {
                                    // 已有锁屏专注页就复用它，避免叠出第二个全屏覆盖层
                                    addFlags(
                                        Intent.FLAG_ACTIVITY_NEW_TASK or
                                            Intent.FLAG_ACTIVITY_SINGLE_TOP or
                                            Intent.FLAG_ACTIVITY_CLEAR_TOP
                                    )
                                }
                            )
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(
                            text = stringResource(
                                if (lockEngaged) R.string.home_back_to_lock
                                else R.string.home_open_lock_screen
                            ),
                            color = TextSecondary
                        )
                    }
                }
            }
        } else {
            Button(
                onClick = {
                    // 先发珠子再起服务：状态变化是即时的（不能为了动画推迟计时），
                    // 飞珠提供的是“因果指标”，而不是阻塞条件。
                    val from = startButtonBounds?.center
                    val to = timerCardBounds?.center
                    if (from != null && to != null) droplets.launch(from, to)

                    val intent = Intent(context, FocusTimerService::class.java).apply {
                        action = FocusTimerService.ACTION_START
                        putExtra(FocusTimerService.EXTRA_MINUTES, selectedMinutes)
                        putExtra(FocusTimerService.EXTRA_LOCK, lockEnabled)
                        selectedSubject?.let {
                            putExtra(FocusTimerService.EXTRA_SUBJECT_ID, it.id)
                            putExtra(FocusTimerService.EXTRA_SUBJECT_NAME, it.name)
                        }
                    }
                    ContextCompat.startForegroundService(context, intent)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .onGloballyPositioned { startButtonBounds = it.boundsInWindow() },
                colors = ButtonDefaults.buttonColors(
                    containerColor = Accent,
                    contentColor = AccentInk
                )
            ) {
                Text(stringResource(R.string.home_start))
            }
        }

        Spacer(Modifier.height(24.dp))

        SectionCard(title = stringResource(R.string.settings_lock)) {
            SettingRow(
                title = stringResource(R.string.settings_lock_enabled),
                subtitle = if (lockEnabled && !serviceAlive) {
                    stringResource(R.string.home_lock_unavailable)
                } else {
                    null
                },
                trailing = {
                    Switch(
                        checked = lockEnabled,
                        // 未设置紧急退出 PIN 时不允许打开锁机
                        enabled = lockEnabled || pinConfigured,
                        onCheckedChange = { value ->
                            scope.launch {
                                settings.setLockEnabled(value)
                                pinConfigured = settings.isEscapePinConfigured()
                            }
                        }
                    )
                }
            )
            SettingRow(
                title = stringResource(R.string.settings_whitelist),
                subtitle = if (!pinConfigured) stringResource(R.string.lock_need_pin)
                else stringResource(R.string.settings_lock_tier),
                onClick = onOpenLockConfig
            )
        }

        Spacer(Modifier.height(14.dp))

        SectionCard(title = stringResource(R.string.home_subject_manage)) {
            SettingRow(
                title = stringResource(R.string.home_subject_manage),
                onClick = onOpenSubjects
            )
            SettingRow(
                title = stringResource(R.string.home_dday_manage),
                onClick = onOpenDdays
            )
        }
    }
}

/** 目标倒计时常驻条：主界面必须一直看得到最近的那个 */
@Composable
private fun DdayBanner(
    ddays: List<com.binbin.seedtime.data.db.DdayEntity>,
    onClick: () -> Unit
) {
    val today = StatsAggregator.startOfDay(System.currentTimeMillis())
    val nearest = ddays.filter { it.date >= today }.minByOrNull { it.date }
    // 剩余天数按民用日期算，跨夏令时切换日不会少算一天（固定 24h 算术会把「明天」算成「今天」）
    val daysLeft = nearest?.let { StatsAggregator.daysBetween(today, it.date) }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(SurfaceHigh, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = nearest?.title ?: stringResource(R.string.home_dday_none),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
            if (nearest != null && daysLeft != null) {
                Text(
                    text = if (daysLeft == 0L) {
                        stringResource(R.string.home_dday_today)
                    } else {
                        stringResource(R.string.home_dday_left, daysLeft)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = Accent
                )
            }
        }
        Text(
            text = stringResource(R.string.home_dday_manage),
            style = MaterialTheme.typography.labelLarge,
            color = TextTertiary,
            modifier = Modifier.clickable { onClick() }
        )
    }
}

private fun formatMinutes(minutes: Int): String = String.format(Locale.CHINA, "%02d:00", minutes)
