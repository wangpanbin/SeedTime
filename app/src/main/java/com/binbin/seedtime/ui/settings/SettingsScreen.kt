package com.binbin.seedtime.ui.settings

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.binbin.seedtime.R
import com.binbin.seedtime.audio.WhiteNoisePlayer
import androidx.annotation.StringRes
import com.binbin.seedtime.data.export.DataExporter
import com.binbin.seedtime.data.export.DataImporter
import com.binbin.seedtime.data.repo.LockTier
import com.binbin.seedtime.data.repo.ThemePrefs
import com.binbin.seedtime.data.repo.UpdateFailure
import com.binbin.seedtime.data.repo.UpdateRepository
import com.binbin.seedtime.data.repo.UpdateResult
import com.binbin.seedtime.domain.update.ReleaseParser
import com.binbin.seedtime.domain.update.ReleasePayload
import com.binbin.seedtime.domain.lock.LockPrerequisites
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.service.achievement.AchievementSync
import com.binbin.seedtime.service.lock.ScheduledLockScheduler
import com.binbin.seedtime.service.reminder.ReminderScheduler
import com.binbin.seedtime.service.update.UpdateCheckScheduler
import com.binbin.seedtime.ui.components.NumberStepper
import com.binbin.seedtime.ui.prism.PrismRuntime
import com.binbin.seedtime.ui.components.PageHeader
import com.binbin.seedtime.ui.components.SectionCard
import com.binbin.seedtime.ui.components.SettingRow
import com.binbin.seedtime.ui.theme.Accent
import com.binbin.seedtime.ui.theme.AccentInk
import com.binbin.seedtime.ui.theme.LocalPalette
import com.binbin.seedtime.ui.theme.Outline
import com.binbin.seedtime.ui.theme.SeedPalettes
import com.binbin.seedtime.ui.theme.Surface
import com.binbin.seedtime.ui.theme.TextPrimary
import com.binbin.seedtime.ui.theme.TextSecondary
import com.binbin.seedtime.ui.theme.TextTertiary
import com.binbin.seedtime.ui.theme.ThemeId
import com.binbin.seedtime.ui.theme.ThemeMode
import com.binbin.seedtime.ui.theme.WarnAmber
import com.binbin.seedtime.util.PinHasher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 设置页。
 *
 * 布局顺序 = 使用频率：番茄 → 锁机 → 提醒 → 白噪音 → 数据。
 * 界面只留开关与结论，解释性文字一律放 docs/。
 *
 * 导出 / 导入都走 SAF（CreateDocument / OpenDocument）+ contentResolver，
 * 不申请任何存储权限——这也是「零网络、纯本地」的一部分。
 *
 * @SuppressLint：这里全部 getString 调用都发生在事件回调 / 协程里（不在组合期读资源），
 * Compose 的 LocalContextGetResourceValueCall 无法区分这两种时机，故统一抑制。
 */
@android.annotation.SuppressLint("LocalContextGetResourceValueCall")
@Composable
fun SettingsScreen(
    onOpenLockConfig: () -> Unit,
    onOpenWhitelist: () -> Unit,
    onOpenGuide: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings = remember { ServiceLocator.settings(context) }

    val focusMinutes by settings.focusMinutes.collectAsState(initial = 25)
    val shortBreak by settings.shortBreakMinutes.collectAsState(initial = 5)
    val longBreak by settings.longBreakMinutes.collectAsState(initial = 15)
    val longBreakEvery by settings.longBreakEvery.collectAsState(initial = 4)
    val oneTap by settings.oneTapMinutes.collectAsState(initial = listOf(25, 45, 60))
    val checkinThreshold by settings.checkinThresholdMinutes.collectAsState(initial = 25)

    val lockEnabled by settings.lockEnabled.collectAsState(initial = false)
    val tierName by settings.lockTier.collectAsState(initial = LockTier.STANDARD.name)
    val escapeLimit by settings.escapeLimitPerDay.collectAsState(initial = 3)
    val quoteEnabled by settings.quoteEnabled.collectAsState(initial = true)
    val lockScreenFocus by settings.lockScreenFocus.collectAsState(initial = false)
    val keepScreenOnFocus by settings.keepScreenOnFocus.collectAsState(initial = true)
    val whitelist by settings.lockWhitelist.collectAsState(initial = emptySet())
    val scheduledLockEnabled by settings.scheduledLockEnabled.collectAsState(initial = false)
    val scheduledLockStart by settings.scheduledLockStart.collectAsState(initial = 23 * 60)
    val scheduledLockEnd by settings.scheduledLockEnd.collectAsState(initial = 7 * 60)

    val goalDay by settings.goalDayMinutes.collectAsState(initial = 0)
    val goalWeek by settings.goalWeekMinutes.collectAsState(initial = 0)
    val goalMonth by settings.goalMonthMinutes.collectAsState(initial = 0)

    val remindHabit by settings.remindHabit.collectAsState(initial = true)
    val remindBreak by settings.remindBreak.collectAsState(initial = true)
    val remindRegression by settings.remindRegression.collectAsState(initial = true)
    val remindDday by settings.remindDday.collectAsState(initial = true)
    val remindReview by settings.remindWeeklyReview.collectAsState(initial = true)
    val habitStart by settings.habitWindowStart.collectAsState(initial = 19 * 60)
    val habitEnd by settings.habitWindowEnd.collectAsState(initial = 22 * 60)
    val quietEnabled by settings.quietEnabled.collectAsState(initial = false)
    val quietStart by settings.quietStartMinute.collectAsState(initial = 23 * 60)
    val quietEnd by settings.quietEndMinute.collectAsState(initial = 7 * 60)
    val exportEncrypt by settings.exportEncrypt.collectAsState(initial = false)
    val autoUpdate by settings.updateAutoCheck.collectAsState(initial = false)

    // 外观：初值取启动缓存，避免设置页自己先闪一下默认色
    val themeCache = remember { ThemePrefs.read(context) }
    val themeIdKey by settings.themeId.collectAsState(initial = themeCache.themeId.key)
    val themeModeKey by settings.themeMode.collectAsState(initial = themeCache.mode.key)
    val currentTheme = ThemeId.from(themeIdKey)
    val currentMode = ThemeMode.from(themeModeKey)

    var pinConfigured by remember { mutableStateOf(false) }
    var showTierDialog by remember { mutableStateOf(false) }
    var showPinDialog by remember { mutableStateOf(false) }
    var showOneTapDialog by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var showExportPasswordDialog by remember { mutableStateOf(false) }
    var showImportPasswordDialog by remember { mutableStateOf(false) }
    var showImportConfirm by remember { mutableStateOf(false) }

    var pendingImport by remember { mutableStateOf<String?>(null) }
    var pendingImportPassword by remember { mutableStateOf<String?>(null) }
    var importCounts by remember { mutableStateOf<DataImporter.PendingCounts?>(null) }
    var pendingExportPassword by remember { mutableStateOf<String?>(null) }
    var noisePlaying by remember { mutableStateOf(WhiteNoisePlayer.isPlaying()) }
    var noisePreset by remember { mutableStateOf(WhiteNoisePlayer.current ?: WhiteNoisePlayer.Preset.RAIN) }
    var updateState by remember { mutableStateOf<UpdateUiState>(UpdateUiState.Idle) }
    var showUpdateDialog by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current

    LaunchedEffect(Unit) {
        val (_, hash) = settings.currentEscapePin()
        pinConfigured = hash.isNotEmpty()
    }

    fun toast(message: String) {
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    // ---- 检查更新（本应用唯一联网行为：一次 GET，不携带任何用户数据）----

    fun openUrl(url: String) {
        runCatching { uriHandler.openUri(url) }
            .onFailure { toast(context.getString(R.string.settings_update_open_failed)) }
    }

    fun runUpdateCheck() {
        if (updateState is UpdateUiState.Checking) return
        updateState = UpdateUiState.Checking
        scope.launch {
            updateState = when (val result = ServiceLocator.update(context).check()) {
                is UpdateResult.UpToDate -> UpdateUiState.UpToDate(result.latest)
                is UpdateResult.Available -> UpdateUiState.Available(result.current, result.payload)
                is UpdateResult.Failed -> UpdateUiState.Failed(result.reason)
            }
            settings.setLastUpdateCheckAt(System.currentTimeMillis())
            // 只有「有新版本」与「检查失败」值得打断用户；已是最新就只改副标题
            showUpdateDialog = updateState is UpdateUiState.Available || updateState is UpdateUiState.Failed
        }
    }

    // ---- 导出 / 导入 ----

    val exportJsonLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        val password = pendingExportPassword
        pendingExportPassword = null
        scope.launch {
            val json = DataImporter.exportJson(context)
            val payload = if (password.isNullOrEmpty()) json else DataExporter.encrypt(json, password)
            val ok = writeText(context, uri, payload)
            toast(
                if (ok) context.getString(R.string.settings_export_done, fileName("json"))
                else context.getString(R.string.settings_import_failed, context.getString(R.string.import_failure_write))
            )
        }
    }

    val exportCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv")
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val csv = DataImporter.exportCsv(context)
            val ok = writeText(context, uri, csv)
            toast(
                if (ok) context.getString(R.string.settings_export_done, fileName("csv"))
                else context.getString(R.string.settings_import_failed, context.getString(R.string.import_failure_write))
            )
        }
    }

    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val raw = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                }.getOrNull()
            }
            if (raw == null) {
                toast(
                    context.getString(
                        R.string.settings_import_failed,
                        context.getString(R.string.import_failure_read)
                    )
                )
                return@launch
            }
            if (raw.trimStart().startsWith("{")) {
                pendingImport = raw
                pendingImportPassword = null
            } else {
                // 加密文件：先要密码，密码轮询通过后同样要过一次确认
                pendingImport = raw
                showImportPasswordDialog = true
            }
        }
    }

    fun runImport(raw: String, password: String?) {
        scope.launch {
            val result = DataImporter.import(context, raw, password)
            if (result.ok) {
                AchievementSync.sync(context)
                // 链没断就不画蛇添足；断了如实说出来，不静默吞掉
                val suffix = if (result.chainBrokenAt >= 0) {
                    " · " + context.getString(R.string.import_chain_broken, result.chainBrokenAt + 1)
                } else {
                    ""
                }
                toast(context.getString(R.string.settings_import_done, result.sessions) + suffix)
            } else {
                val reason = context.getString(result.failure.messageRes())
                toast(context.getString(R.string.settings_import_failed, reason))
            }
        }
    }

    // 明文与加密文件走同一个二次确认：导入是清库重建，必须先告知影响面。
    // 以前明文文件读完就直接导入，一次误选就会把现有账本清掉。
    LaunchedEffect(pendingImport) {
        if (pendingImport != null && !showImportPasswordDialog) {
            importCounts = DataImporter.pendingCounts(context)
            showImportConfirm = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(bottom = 28.dp)
    ) {
        PageHeader(title = stringResource(R.string.settings_title), onBack = { })

        // ---- 外观 ----
        SectionCard(title = stringResource(R.string.settings_appearance)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                ThemeId.entries.forEach { id ->
                    ThemeSwatch(
                        themeId = id,
                        selected = id == currentTheme,
                        onClick = { scope.launch { settings.setThemeId(id) } }
                    )
                }
            }
            Row(
                modifier = Modifier.padding(top = 14.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                ThemeMode.entries.forEach { mode ->
                    FilterChip(
                        selected = mode == currentMode,
                        onClick = { scope.launch { settings.setThemeMode(mode) } },
                        label = { Text(themeModeLabel(mode)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent,
                            selectedLabelColor = AccentInk,
                            labelColor = TextSecondary
                        )
                    )
                }
            }
            // 开屏的「重播」：开屏是一次性体验，但用户可能想再看一眼
            SettingRow(
                title = stringResource(R.string.settings_replay_prism),
                subtitle = stringResource(R.string.settings_replay_prism_hint),
                onClick = { PrismRuntime.replay() }
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---- 番茄 ----
        SectionCard(title = stringResource(R.string.settings_pomodoro)) {
            NumberStepper(
                label = stringResource(R.string.settings_focus_minutes),
                value = focusMinutes,
                range = 5..120,
                onChange = { scope.launch { settings.setFocusMinutes(it) } }
            )
            NumberStepper(
                label = stringResource(R.string.settings_short_break),
                value = shortBreak,
                range = 1..30,
                onChange = { scope.launch { settings.setShortBreakMinutes(it) } }
            )
            NumberStepper(
                label = stringResource(R.string.settings_long_break),
                value = longBreak,
                range = 5..60,
                onChange = { scope.launch { settings.setLongBreakMinutes(it) } }
            )
            NumberStepper(
                label = stringResource(R.string.settings_long_break_every, longBreakEvery),
                value = longBreakEvery,
                range = 2..8,
                onChange = { scope.launch { settings.setLongBreakEvery(it) } }
            )
            NumberStepper(
                label = stringResource(R.string.settings_checkin_threshold),
                value = checkinThreshold,
                range = 5..180,
                onChange = { scope.launch { settings.setCheckinThresholdMinutes(it) } }
            )
            SettingRow(
                title = stringResource(R.string.home_one_tap_title),
                subtitle = oneTap.joinToString(" / "),
                onClick = { showOneTapDialog = true }
            )
            // 锁屏专注页的两个开关放在「番茄」而不是「锁机」：它们不依赖锁机，
            // 不开锁机也能在锁屏上看到倒计时。
            SettingRow(
                title = stringResource(R.string.settings_lock_screen_focus),
                subtitle = stringResource(R.string.settings_lock_screen_focus_desc),
                trailing = {
                    Switch(
                        checked = lockScreenFocus,
                        onCheckedChange = { value -> scope.launch { settings.setLockScreenFocus(value) } }
                    )
                }
            )
            SettingRow(
                title = stringResource(R.string.settings_keep_screen_on_focus),
                subtitle = stringResource(R.string.settings_keep_screen_on_focus_desc),
                trailing = {
                    Switch(
                        checked = keepScreenOnFocus,
                        onCheckedChange = { value -> scope.launch { settings.setKeepScreenOnFocus(value) } }
                    )
                }
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---- 锁机 ----
        SectionCard(title = stringResource(R.string.settings_lock)) {
            SettingRow(
                title = stringResource(R.string.settings_lock_enabled),
                subtitle = when {
                    !pinConfigured -> stringResource(R.string.lock_need_pin)
                    lockEnabled -> stringResource(R.string.home_lock_on)
                    else -> stringResource(R.string.home_lock_off)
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
                title = stringResource(R.string.settings_lock_tier),
                subtitle = if (tierName == LockTier.EXTREME.name) {
                    stringResource(R.string.settings_tier_extreme)
                } else {
                    stringResource(R.string.settings_tier_standard)
                },
                onClick = { showTierDialog = true }
            )
            SettingRow(
                title = stringResource(R.string.settings_escape_pin),
                subtitle = if (pinConfigured) stringResource(R.string.settings_escape_pin_set)
                else stringResource(R.string.settings_escape_pin_unset),
                onClick = { showPinDialog = true }
            )
            NumberStepper(
                label = stringResource(R.string.settings_escape_limit),
                value = escapeLimit,
                // 与锁机配置页共用同一个量程，下限是 1
                range = LockPrerequisites.ESCAPE_LIMIT_RANGE,
                onChange = { scope.launch { settings.setEscapeLimitPerDay(it) } }
            )

            // ---- 定时锁机（每日窗口，支持跨零点）----
            SettingRow(
                title = stringResource(R.string.scheduled_lock_enabled),
                subtitle = stringResource(
                    R.string.scheduled_lock_window,
                    formatHour(scheduledLockStart),
                    formatHour(scheduledLockEnd)
                ),
                trailing = {
                    Switch(
                        checked = scheduledLockEnabled,
                        enabled = scheduledLockEnabled || pinConfigured,
                        onCheckedChange = { value ->
                            scope.launch {
                                settings.setScheduledLockEnabled(value)
                                if (value) {
                                    ScheduledLockScheduler.schedule(context)
                                } else {
                                    settings.setScheduledLockEngaged(false)
                                    ScheduledLockScheduler.cancel(context)
                                }
                            }
                        }
                    )
                }
            )
            if (scheduledLockEnabled) {
                NumberStepper(
                    label = stringResource(R.string.scheduled_lock_start),
                    value = scheduledLockStart / 60,
                    range = 0..23,
                    onChange = { hour ->
                        scope.launch { settings.setScheduledLockWindow(hour * 60, scheduledLockEnd) }
                    }
                )
                NumberStepper(
                    label = stringResource(R.string.scheduled_lock_end),
                    value = scheduledLockEnd / 60,
                    range = 0..23,
                    onChange = { hour ->
                        scope.launch { settings.setScheduledLockWindow(scheduledLockStart, hour * 60) }
                    }
                )
                Text(
                    text = stringResource(R.string.scheduled_lock_deviation),
                    style = MaterialTheme.typography.bodySmall,
                    color = TextTertiary
                )
            }
            SettingRow(
                title = stringResource(R.string.settings_quote_enabled),
                trailing = {
                    Switch(
                        checked = quoteEnabled,
                        onCheckedChange = { value -> scope.launch { settings.setQuoteEnabled(value) } }
                    )
                }
            )
            SettingRow(
                title = stringResource(R.string.settings_whitelist),
                subtitle = stringResource(R.string.settings_whitelist_count, whitelist.size),
                onClick = onOpenWhitelist
            )
            SettingRow(
                title = stringResource(R.string.lock_config_title),
                onClick = onOpenLockConfig
            )
            SettingRow(
                title = stringResource(R.string.settings_permission_guide),
                onClick = onOpenGuide
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---- 时长目标 ----
        SectionCard(title = stringResource(R.string.settings_goals)) {
            NumberStepper(
                label = stringResource(R.string.stats_goal_day),
                value = goalDay,
                range = 0..600,
                onChange = { scope.launch { settings.setGoals(it, goalWeek, goalMonth) } }
            )
            NumberStepper(
                label = stringResource(R.string.stats_goal_week),
                value = goalWeek,
                range = 0..4200,
                onChange = { scope.launch { settings.setGoals(goalDay, it, goalMonth) } }
            )
            NumberStepper(
                label = stringResource(R.string.stats_goal_month),
                value = goalMonth,
                range = 0..18000,
                onChange = { scope.launch { settings.setGoals(goalDay, goalWeek, it) } }
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---- 提醒 ----
        SectionCard(title = stringResource(R.string.settings_reminders)) {
            SettingRow(
                title = stringResource(R.string.settings_remind_habit),
                trailing = {
                    Switch(
                        checked = remindHabit,
                        onCheckedChange = { value ->
                            scope.launch {
                                settings.setRemindHabit(value)
                                ReminderScheduler.schedule(context)
                            }
                        }
                    )
                }
            )
            SettingRow(
                title = stringResource(R.string.settings_remind_break),
                trailing = {
                    Switch(
                        checked = remindBreak,
                        onCheckedChange = { value -> scope.launch { settings.setRemindBreak(value) } }
                    )
                }
            )
            SettingRow(
                title = stringResource(R.string.settings_remind_regression),
                trailing = {
                    Switch(
                        checked = remindRegression,
                        onCheckedChange = { value -> scope.launch { settings.setRemindRegression(value) } }
                    )
                }
            )
            SettingRow(
                title = stringResource(R.string.settings_remind_dday),
                trailing = {
                    Switch(
                        checked = remindDday,
                        onCheckedChange = { value -> scope.launch { settings.setRemindDday(value) } }
                    )
                }
            )
            SettingRow(
                title = stringResource(R.string.settings_remind_review),
                trailing = {
                    Switch(
                        checked = remindReview,
                        onCheckedChange = { value ->
                            scope.launch {
                                settings.setRemindWeeklyReview(value)
                                ReminderScheduler.schedule(context)
                            }
                        }
                    )
                }
            )
            NumberStepper(
                label = stringResource(R.string.settings_habit_start),
                value = habitStart / 60,
                range = 0..23,
                onChange = { hour -> scope.launch { settings.setHabitWindow(hour * 60, habitEnd) } }
            )
            NumberStepper(
                label = stringResource(R.string.settings_habit_end),
                value = habitEnd / 60,
                range = 0..23,
                onChange = { hour -> scope.launch { settings.setHabitWindow(habitStart, hour * 60) } }
            )
            SettingRow(
                title = stringResource(R.string.settings_quiet_enabled),
                subtitle = stringResource(
                    R.string.settings_quiet_window,
                    formatHour(quietStart),
                    formatHour(quietEnd)
                ),
                trailing = {
                    Switch(
                        checked = quietEnabled,
                        onCheckedChange = { value -> scope.launch { settings.setQuietEnabled(value) } }
                    )
                }
            )
            if (quietEnabled) {
                NumberStepper(
                    label = stringResource(R.string.settings_quiet_start),
                    value = quietStart / 60,
                    range = 0..23,
                    onChange = { hour -> scope.launch { settings.setQuietWindow(hour * 60, quietEnd) } }
                )
                NumberStepper(
                    label = stringResource(R.string.settings_quiet_end),
                    value = quietEnd / 60,
                    range = 0..23,
                    onChange = { hour -> scope.launch { settings.setQuietWindow(quietStart, hour * 60) } }
                )
            }
        }

        Spacer(Modifier.height(14.dp))

        // ---- 白噪音 ----
        SectionCard(title = stringResource(R.string.settings_noise)) {
            SettingRow(
                title = stringResource(R.string.noise_title),
                subtitle = if (noisePlaying) noisePresetLabel(noisePreset) else stringResource(R.string.noise_off),
                trailing = {
                    Switch(
                        checked = noisePlaying,
                        onCheckedChange = { value ->
                            if (value) WhiteNoisePlayer.play(context, noisePreset) else WhiteNoisePlayer.stop()
                            noisePlaying = WhiteNoisePlayer.isPlaying()
                        }
                    )
                }
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                WhiteNoisePlayer.Preset.entries.forEach { preset ->
                    FilterChip(
                        selected = noisePreset == preset,
                        onClick = {
                            noisePreset = preset
                            if (noisePlaying) WhiteNoisePlayer.play(context, preset)
                            noisePlaying = WhiteNoisePlayer.isPlaying()
                        },
                        label = { Text(noisePresetLabel(preset)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = Accent,
                            selectedLabelColor = AccentInk,
                            labelColor = TextSecondary
                        )
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // ---- 数据 ----
        SectionCard(title = stringResource(R.string.settings_data)) {
            SettingRow(
                title = stringResource(R.string.settings_export_json),
                onClick = {
                    if (exportEncrypt) showExportPasswordDialog = true
                    else exportJsonLauncher.launch(fileName("json"))
                }
            )
            SettingRow(
                title = stringResource(R.string.settings_export_csv),
                onClick = { exportCsvLauncher.launch(fileName("csv")) }
            )
            SettingRow(
                title = stringResource(R.string.settings_export_encrypt),
                trailing = {
                    Switch(
                        checked = exportEncrypt,
                        onCheckedChange = { value -> scope.launch { settings.setExportEncrypt(value) } }
                    )
                }
            )
            SettingRow(
                title = stringResource(R.string.settings_import),
                onClick = {
                    importLauncher.launch(
                        arrayOf("application/json", "text/plain", "application/octet-stream")
                    )
                }
            )
            SettingRow(
                title = stringResource(R.string.settings_verify_chain),
                onClick = {
                    scope.launch {
                        val brokenAt = ServiceLocator.sessions(context).verifyChain()
                        toast(
                            if (brokenAt < 0) {
                                context.getString(R.string.stats_chain_ok)
                            } else {
                                context.getString(R.string.stats_chain_broken, brokenAt + 1)
                            }
                        )
                    }
                }
            )
            SettingRow(
                title = stringResource(R.string.settings_clear),
                onClick = { showClearDialog = true }
            )
        }

        Spacer(Modifier.height(14.dp))

        // ---- 版本 ----
        SectionCard(title = stringResource(R.string.settings_version_section)) {
            SettingRow(
                title = stringResource(R.string.settings_check_update),
                subtitle = updateSubtitle(updateState),
                onClick = { runUpdateCheck() }
            )
            SettingRow(
                title = stringResource(R.string.settings_update_auto),
                subtitle = stringResource(R.string.settings_update_auto_hint),
                trailing = {
                    Switch(
                        checked = autoUpdate,
                        onCheckedChange = { value ->
                            scope.launch {
                                settings.setUpdateAutoCheck(value)
                                UpdateCheckScheduler.setEnabled(context, value)
                            }
                        }
                    )
                }
            )
        }

        Spacer(Modifier.height(20.dp))

        Text(
            text = stringResource(R.string.settings_no_network),
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.settings_version, versionName(context)),
            style = MaterialTheme.typography.bodySmall,
            color = TextTertiary,
            modifier = Modifier.fillMaxWidth()
        )
    }

    // ---- 对话框 ----

    if (showTierDialog) {
        TierDialog(
            current = LockTier.from(tierName),
            onDismiss = { showTierDialog = false },
            onConfirm = { tier ->
                scope.launch { settings.setLockTier(tier.name) }
                showTierDialog = false
            }
        )
    }

    if (showPinDialog) {
        PinSettingDialog(
            onDismiss = { showPinDialog = false },
            onSave = { pin ->
                scope.launch {
                    val salt = PinHasher.newSalt()
                    settings.setEscapePin(PinHasher.hash(pin, salt), salt)
                    pinConfigured = true
                }
                showPinDialog = false
            }
        )
    }

    if (showOneTapDialog) {
        OneTapDialog(
            current = oneTap,
            onDismiss = { showOneTapDialog = false },
            onSave = { minutes ->
                scope.launch { settings.setOneTapMinutes(minutes) }
                showOneTapDialog = false
            }
        )
    }

    if (showExportPasswordDialog) {
        PasswordDialog(
            onDismiss = { showExportPasswordDialog = false },
            onConfirm = { password ->
                showExportPasswordDialog = false
                pendingExportPassword = password
                exportJsonLauncher.launch(fileName("json"))
            }
        )
    }

    if (showImportPasswordDialog) {
        PasswordDialog(
            onDismiss = {
                showImportPasswordDialog = false
                pendingImport = null
            },
            onConfirm = { password ->
                showImportPasswordDialog = false
                pendingImportPassword = password
                showImportConfirm = true
            }
        )
    }

    // 导入前的二次确认：列出将被清空的表与条数，并说明导入不能当审计证据
    if (showImportConfirm) {
        val counts = importCounts
        AlertDialog(
            onDismissRequest = {
                showImportConfirm = false
                pendingImport = null
                pendingImportPassword = null
            },
            containerColor = Surface,
            title = {
                Text(
                    text = stringResource(R.string.import_confirm_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            },
            text = {
                Column {
                    Text(
                        text = stringResource(R.string.import_confirm_message),
                        style = MaterialTheme.typography.bodyMedium,
                        color = TextPrimary
                    )
                    if (counts != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = context.getString(
                                R.string.import_confirm_counts,
                                counts.sessions,
                                counts.tasks,
                                counts.projects,
                                counts.subtasks,
                                counts.inboxItems,
                                counts.weeklyReviews,
                                counts.subjects,
                                counts.ddays,
                                counts.achievements
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = TextSecondary
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.import_confirm_chain_note),
                        style = MaterialTheme.typography.bodySmall,
                        color = WarnAmber
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val raw = pendingImport
                    val password = pendingImportPassword
                    showImportConfirm = false
                    pendingImport = null
                    pendingImportPassword = null
                    if (raw != null) runImport(raw, password)
                }) {
                    Text(stringResource(R.string.import_confirm_yes))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showImportConfirm = false
                    pendingImport = null
                    pendingImportPassword = null
                }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = Surface,
            title = {
                Text(
                    text = stringResource(R.string.settings_clear_confirm),
                    style = MaterialTheme.typography.titleMedium,
                    color = TextPrimary
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        scope.launch {
                            ServiceLocator.sessions(context).clear()
                            ServiceLocator.achievements(context).clear()
                            toast(context.getString(R.string.settings_clear_done))
                        }
                    }
                ) {
                    Text(stringResource(R.string.action_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.action_cancel))
                }
            }
        )
    }

    if (showUpdateDialog) {
        val state = updateState
        if (state is UpdateUiState.Available) {
            UpdateAvailableDialog(
                current = state.current,
                payload = state.payload,
                onDismiss = { showUpdateDialog = false },
                onOpen = { url ->
                    showUpdateDialog = false
                    openUrl(url)
                }
            )
        } else if (state is UpdateUiState.Failed) {
            UpdateFailedDialog(
                reason = state.reason,
                onDismiss = { showUpdateDialog = false },
                onOpenPage = {
                    showUpdateDialog = false
                    openUrl(ReleaseParser.RELEASES_PAGE)
                }
            )
        }
    }
}

// ---- 对话框实现 ----

@Composable
private fun TierDialog(
    current: LockTier,
    onDismiss: () -> Unit,
    onConfirm: (LockTier) -> Unit
) {
    var selected by remember { mutableStateOf(current) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface,
        title = {
            Text(
                text = stringResource(R.string.settings_lock_tier),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        },
        text = {
            Column {
                TierOption(
                    label = stringResource(R.string.settings_tier_standard),
                    selected = selected == LockTier.STANDARD,
                    onClick = { selected = LockTier.STANDARD }
                )
                TierOption(
                    label = stringResource(R.string.settings_tier_extreme),
                    selected = selected == LockTier.EXTREME,
                    onClick = { selected = LockTier.EXTREME }
                )
                if (selected == LockTier.EXTREME) {
                    Spacer(Modifier.height(8.dp))
                    // 二次确认的说明放在这里，避免切档后才发现多申请了设备管理员
                    Text(
                        text = stringResource(R.string.settings_tier_extreme_confirm),
                        style = MaterialTheme.typography.bodySmall,
                        color = WarnAmber
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(selected) }) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun TierOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = TextPrimary,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}

@Composable
private fun PinSettingDialog(onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var pin by remember { mutableStateOf("") }
    val valid = pin.length == 6 && pin.all { it.isDigit() }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface,
        title = {
            Text(
                text = stringResource(R.string.settings_escape_pin_dialog),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        },
        text = {
            OutlinedTextField(
                value = pin,
                onValueChange = { input ->
                    pin = input.filter { it.isDigit() }.take(6)
                },
                singleLine = true,
                label = { Text(stringResource(R.string.escape_pin_hint)) },
                visualTransformation = PasswordVisualTransformation(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword)
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(pin) }, enabled = valid) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun OneTapDialog(
    current: List<Int>,
    onDismiss: () -> Unit,
    onSave: (List<Int>) -> Unit
) {
    var text by remember { mutableStateOf(current.joinToString(",")) }
    val parsed = text.split(',', '，')
        .mapNotNull { it.trim().toIntOrNull() }
        .filter { it in 1..240 }
    val valid = parsed.isNotEmpty()

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface,
        title = {
            Text(
                text = stringResource(R.string.home_one_tap_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        },
        text = {
            OutlinedTextField(
                value = text,
                onValueChange = { text = it },
                singleLine = true,
                label = { Text(stringResource(R.string.settings_one_tap)) },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(parsed.distinct()) }, enabled = valid) {
                Text(stringResource(R.string.action_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

@Composable
private fun PasswordDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var password by remember { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface,
        title = {
            Text(
                text = stringResource(R.string.settings_password),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        },
        text = {
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                singleLine = true,
                label = { Text(stringResource(R.string.settings_password)) },
                visualTransformation = PasswordVisualTransformation()
            )
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(password) }, enabled = password.isNotEmpty()) {
                Text(stringResource(R.string.action_confirm))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.action_cancel))
            }
        }
    )
}

// ---- 工具函数 ----

/**
 * 主题色卡：一个圆点，点一下即生效。
 *
 * 不用 FilterChip 承载色点：选中态的容器色就是强调色，和色点撞色后看不出来，
 * 所以改成「圆点 + 描边」表达选中。色点取的是**当前明暗**下该主题的强调色，所见即所选。
 */
@Composable
private fun ThemeSwatch(themeId: ThemeId, selected: Boolean, onClick: () -> Unit) {
    val dark = LocalPalette.current.dark
    val color = Color(SeedPalettes.of(themeId, dark).accent)
    val name = themeName(themeId)
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(color)
            .border(
                width = if (selected) 3.dp else 1.dp,
                color = if (selected) TextPrimary else Outline,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = name }
    )
}

@Composable
private fun themeName(id: ThemeId): String = stringResource(
    when (id) {
        ThemeId.GROWTH -> R.string.theme_growth
        ThemeId.OCEAN -> R.string.theme_ocean
        ThemeId.BLOSSOM -> R.string.theme_blossom
        ThemeId.VIOLET -> R.string.theme_violet
    }
)

@Composable
private fun themeModeLabel(mode: ThemeMode): String = stringResource(
    when (mode) {
        ThemeMode.SYSTEM -> R.string.theme_mode_system
        ThemeMode.LIGHT -> R.string.theme_mode_light
        ThemeMode.DARK -> R.string.theme_mode_dark
    }
)

@Composable
private fun noisePresetLabel(preset: WhiteNoisePlayer.Preset): String = when (preset) {
    WhiteNoisePlayer.Preset.RAIN -> stringResource(R.string.noise_rain)
    WhiteNoisePlayer.Preset.LIBRARY -> stringResource(R.string.noise_library)
    WhiteNoisePlayer.Preset.AMBIENT -> stringResource(R.string.noise_ambient)
}

/** 分钟数转「H:00」，静音时段显示用 */
private fun formatHour(minuteOfDay: Int): String {
    val hour = (minuteOfDay / 60).coerceIn(0, 23)
    return String.format(Locale.CHINA, "%02d:00", hour)
}

private fun fileName(extension: String): String {
    val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.CHINA).format(Date())
    return "seedtime-$stamp.$extension"
}

private fun versionName(context: Context): String = UpdateRepository.currentVersionName(context)

/**
 * 导入失败原因 → 文案。`DataImporter` 只回报 [DataImporter.Failure] 枚举，
 * 中文提示留在 UI 层——数据层不该知道界面怎么说。
 */
@StringRes
private fun DataImporter.Failure?.messageRes(): Int = when (this) {
    DataImporter.Failure.EMPTY_FILE -> R.string.import_failure_empty
    DataImporter.Failure.PASSWORD_REQUIRED -> R.string.import_failure_password_required
    DataImporter.Failure.DECRYPT_FAILED -> R.string.import_failure_decrypt
    DataImporter.Failure.INVALID_FORMAT -> R.string.import_failure_format
    null -> R.string.import_failure_unknown
}

private fun writeText(context: Context, uri: Uri, text: String): Boolean =
    runCatching {
        context.contentResolver.openOutputStream(uri)?.use { out ->
            out.write(text.toByteArray(Charsets.UTF_8))
        } != null
    }.getOrDefault(false)

// ---- 检查更新：状态与对话框 ----

private sealed interface UpdateUiState {
    data object Idle : UpdateUiState
    data object Checking : UpdateUiState
    data class UpToDate(val latest: String) : UpdateUiState
    data class Available(val current: String, val payload: ReleasePayload) : UpdateUiState
    data class Failed(val reason: UpdateFailure) : UpdateUiState
}

@Composable
private fun updateSubtitle(state: UpdateUiState): String = when (state) {
    is UpdateUiState.Idle -> stringResource(R.string.settings_update_idle)
    is UpdateUiState.Checking -> stringResource(R.string.settings_update_checking)
    is UpdateUiState.UpToDate -> stringResource(R.string.settings_update_latest, state.latest)
    is UpdateUiState.Available -> stringResource(R.string.settings_update_available, state.payload.version)
    is UpdateUiState.Failed -> failureText(state.reason)
}

@Composable
private fun failureText(reason: UpdateFailure): String = when (reason) {
    UpdateFailure.NETWORK -> stringResource(R.string.settings_update_failed_network)
    UpdateFailure.RESPONSE -> stringResource(R.string.settings_update_failed_response)
    UpdateFailure.LOCAL_VERSION -> stringResource(R.string.settings_update_failed_local)
}

/** 有新版本：只给版本号、一句说明和「去下载」，下载与安装交给系统浏览器 */
@Composable
private fun UpdateAvailableDialog(
    current: String,
    payload: ReleasePayload,
    onDismiss: () -> Unit,
    onOpen: (String) -> Unit
) {
    val url = payload.apkUrl ?: payload.htmlUrl ?: ReleaseParser.RELEASES_PAGE
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface,
        title = {
            Text(
                text = stringResource(R.string.settings_update_dialog_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        },
        text = {
            Column {
                Text(
                    text = stringResource(R.string.settings_update_from_to, current, payload.version),
                    style = MaterialTheme.typography.bodyLarge,
                    color = TextPrimary
                )
                val notes = payload.notes
                if (!notes.isNullOrBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = notes.take(200),
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onOpen(url) }) {
                Text(stringResource(R.string.settings_update_go_download))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_update_later))
            }
        }
    )
}

/** 检查失败：说明原因，并给一条「用自己的浏览器去打开」的兜底路 */
@Composable
private fun UpdateFailedDialog(
    reason: UpdateFailure,
    onDismiss: () -> Unit,
    onOpenPage: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = Surface,
        title = {
            Text(
                text = stringResource(R.string.settings_update_dialog_title),
                style = MaterialTheme.typography.titleMedium,
                color = TextPrimary
            )
        },
        text = {
            Text(
                text = failureText(reason),
                style = MaterialTheme.typography.bodyLarge,
                color = TextPrimary
            )
        },
        confirmButton = {
            TextButton(onClick = onOpenPage) {
                Text(stringResource(R.string.settings_update_open_page))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.settings_update_later))
            }
        }
    )
}
