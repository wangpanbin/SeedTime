package com.binbin.seedtime.data.repo

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.binbin.seedtime.domain.lock.LockPrerequisites
import com.binbin.seedtime.ui.theme.ThemeId
import com.binbin.seedtime.ui.theme.ThemeMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "seedtime_settings")

/**
 * 全部偏好设置。走 DataStore 而非 Room——设置是键值对，不需要查询聚合。
 */
class SettingsRepository(context: Context) {

    private val appContext = context.applicationContext
    private val store = appContext.dataStore

    // ---- 番茄与时长 ----
    object Keys {
        val FOCUS_MINUTES = intPreferencesKey("focus_minutes")
        val SHORT_BREAK_MINUTES = intPreferencesKey("short_break_minutes")
        val LONG_BREAK_MINUTES = intPreferencesKey("long_break_minutes")
        val LONG_BREAK_EVERY = intPreferencesKey("long_break_every")
        val ONE_TAP_MINUTES = stringPreferencesKey("one_tap_minutes")

        // ---- 锁机 ----
        val LOCK_ENABLED = booleanPreferencesKey("lock_enabled")
        val LOCK_TIER = stringPreferencesKey("lock_tier")
        val LOCK_WHITELIST = stringSetPreferencesKey("lock_whitelist")
        val ESCAPE_PIN_HASH = stringPreferencesKey("escape_pin_hash")
        val ESCAPE_PIN_SALT = stringPreferencesKey("escape_pin_salt")
        val ESCAPE_LIMIT_PER_DAY = intPreferencesKey("escape_limit_per_day")
        val ESCAPE_USED_DATE = stringPreferencesKey("escape_used_date")
        val ESCAPE_USED_COUNT = intPreferencesKey("escape_used_count")
        val QUOTE_ENABLED = booleanPreferencesKey("quote_enabled")

        // ---- 锁屏专注页 ----
        /** 展示模式：锁机未开启时，专注期间是否把专注页盖到锁屏上（默认关） */
        val LOCK_SCREEN_FOCUS = booleanPreferencesKey("lock_screen_focus")
        /** 专注期间是否保持屏幕常亮（默认开，与旧版锁机行为一致） */
        val KEEP_SCREEN_ON_FOCUS = booleanPreferencesKey("keep_screen_on_focus")

        // ---- 锁机会话（用于重启后恢复锁定状态）----
        val LOCK_SESSION_STARTED_AT = longPreferencesKey("lock_session_started_at")
        val LOCK_SESSION_PLANNED_MILLIS = longPreferencesKey("lock_session_planned_millis")
        val LOCK_SESSION_SUBJECT = stringPreferencesKey("lock_session_subject")

        // ---- 定时锁机（每日窗口，支持跨零点）----
        val SCHEDULED_LOCK_ENABLED = booleanPreferencesKey("scheduled_lock_enabled")
        val SCHEDULED_LOCK_START = intPreferencesKey("scheduled_lock_start")
        val SCHEDULED_LOCK_END = intPreferencesKey("scheduled_lock_end")
        val SCHEDULED_LOCK_ENGAGED = booleanPreferencesKey("scheduled_lock_engaged")

        // ---- 时长目标（日 / 周 / 月，单位分钟；0 表示未设目标）----
        val GOAL_DAY_MINUTES = intPreferencesKey("goal_day_minutes")
        val GOAL_WEEK_MINUTES = intPreferencesKey("goal_week_minutes")
        val GOAL_MONTH_MINUTES = intPreferencesKey("goal_month_minutes")

        // ---- 打卡与提醒 ----
        val CHECKIN_THRESHOLD_MINUTES = intPreferencesKey("checkin_threshold_minutes")
        val REMIND_HABIT = booleanPreferencesKey("remind_habit")
        val REMIND_BREAK = booleanPreferencesKey("remind_break")
        val REMIND_REGRESSION = booleanPreferencesKey("remind_regression")
        val REMIND_DDAY = booleanPreferencesKey("remind_dday")
        val REMIND_WEEKLY_REVIEW = booleanPreferencesKey("remind_weekly_review")
        val QUIET_START_MINUTE = intPreferencesKey("quiet_start_minute")
        val QUIET_END_MINUTE = intPreferencesKey("quiet_end_minute")
        val QUIET_ENABLED = booleanPreferencesKey("quiet_enabled")
        val HABIT_WINDOW_START = intPreferencesKey("habit_window_start")
        val HABIT_WINDOW_END = intPreferencesKey("habit_window_end")

        // ---- 隐私与数据 ----
        val EXPORT_ENCRYPT = booleanPreferencesKey("export_encrypt")

        // ---- 检查更新（本应用唯一联网行为）----
        val UPDATE_AUTO_CHECK = booleanPreferencesKey("update_auto_check")
        val LAST_UPDATE_CHECK_AT = longPreferencesKey("last_update_check_at")

        // ---- 外观 ----
        val THEME_ID = stringPreferencesKey("theme_id")
        val THEME_MODE = stringPreferencesKey("theme_mode")
    }

    // ---- 番茄与时长 ----
    val focusMinutes: Flow<Int> = store.data.map { it[Keys.FOCUS_MINUTES] ?: 25 }
    val shortBreakMinutes: Flow<Int> = store.data.map { it[Keys.SHORT_BREAK_MINUTES] ?: 5 }
    val longBreakMinutes: Flow<Int> = store.data.map { it[Keys.LONG_BREAK_MINUTES] ?: 15 }
    val longBreakEvery: Flow<Int> = store.data.map { it[Keys.LONG_BREAK_EVERY] ?: 4 }
    val oneTapMinutes: Flow<List<Int>> = store.data.map { prefs ->
        (prefs[Keys.ONE_TAP_MINUTES] ?: "25,45,60")
            .split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it > 0 }
            .ifEmpty { listOf(25, 45, 60) }
    }

    // ---- 锁机 ----
    val lockEnabled: Flow<Boolean> = store.data.map { it[Keys.LOCK_ENABLED] ?: false }
    val lockTier: Flow<String> = store.data.map { it[Keys.LOCK_TIER] ?: LockTier.STANDARD.name }
    val lockWhitelist: Flow<Set<String>> = store.data.map { it[Keys.LOCK_WHITELIST] ?: emptySet() }
    val escapeLimitPerDay: Flow<Int> = store.data.map {
        // 老版本可能存过 0（等于关掉退出通道），读出来一律抬到下限
        LockPrerequisites.normalizeQuota(it[Keys.ESCAPE_LIMIT_PER_DAY] ?: 3)
    }
    val quoteEnabled: Flow<Boolean> = store.data.map { it[Keys.QUOTE_ENABLED] ?: true }

    // ---- 锁屏专注页 ----
    val lockScreenFocus: Flow<Boolean> = store.data.map { it[Keys.LOCK_SCREEN_FOCUS] ?: false }
    val keepScreenOnFocus: Flow<Boolean> = store.data.map { it[Keys.KEEP_SCREEN_ON_FOCUS] ?: true }

    // ---- 定时锁机 ----
    val scheduledLockEnabled: Flow<Boolean> = store.data.map { it[Keys.SCHEDULED_LOCK_ENABLED] ?: false }
    val scheduledLockStart: Flow<Int> = store.data.map { it[Keys.SCHEDULED_LOCK_START] ?: (23 * 60) }
    val scheduledLockEnd: Flow<Int> = store.data.map { it[Keys.SCHEDULED_LOCK_END] ?: (7 * 60) }
    /** 定时锁机当前是否已经生效（跨进程重启后仍能读到） */
    val scheduledLockEngaged: Flow<Boolean> = store.data.map { it[Keys.SCHEDULED_LOCK_ENGAGED] ?: false }

    // ---- 时长目标 ----
    val goalDayMinutes: Flow<Int> = store.data.map { it[Keys.GOAL_DAY_MINUTES] ?: 0 }
    val goalWeekMinutes: Flow<Int> = store.data.map { it[Keys.GOAL_WEEK_MINUTES] ?: 0 }
    val goalMonthMinutes: Flow<Int> = store.data.map { it[Keys.GOAL_MONTH_MINUTES] ?: 0 }

    // ---- 打卡与提醒 ----
    val checkinThresholdMinutes: Flow<Int> = store.data.map { it[Keys.CHECKIN_THRESHOLD_MINUTES] ?: 25 }
    val remindHabit: Flow<Boolean> = store.data.map { it[Keys.REMIND_HABIT] ?: true }
    val remindBreak: Flow<Boolean> = store.data.map { it[Keys.REMIND_BREAK] ?: true }
    val remindRegression: Flow<Boolean> = store.data.map { it[Keys.REMIND_REGRESSION] ?: true }
    val remindDday: Flow<Boolean> = store.data.map { it[Keys.REMIND_DDAY] ?: true }
    val remindWeeklyReview: Flow<Boolean> = store.data.map { it[Keys.REMIND_WEEKLY_REVIEW] ?: true }
    val quietEnabled: Flow<Boolean> = store.data.map { it[Keys.QUIET_ENABLED] ?: false }
    val quietStartMinute: Flow<Int> = store.data.map { it[Keys.QUIET_START_MINUTE] ?: (23 * 60) }
    val quietEndMinute: Flow<Int> = store.data.map { it[Keys.QUIET_END_MINUTE] ?: (7 * 60) }
    val habitWindowStart: Flow<Int> = store.data.map { it[Keys.HABIT_WINDOW_START] ?: (19 * 60) }
    val habitWindowEnd: Flow<Int> = store.data.map { it[Keys.HABIT_WINDOW_END] ?: (22 * 60) }

    // ---- 隐私与数据 ----
    val exportEncrypt: Flow<Boolean> = store.data.map { it[Keys.EXPORT_ENCRYPT] ?: false }

    // ---- 检查更新 ----
    val updateAutoCheck: Flow<Boolean> = store.data.map { it[Keys.UPDATE_AUTO_CHECK] ?: false }
    val lastUpdateCheckAt: Flow<Long> = store.data.map { it[Keys.LAST_UPDATE_CHECK_AT] ?: 0L }

    // ---- 外观 ----
    val themeId: Flow<String> =
        store.data.map { it[Keys.THEME_ID] ?: ThemeId.DEFAULT.key }
    val themeMode: Flow<String> =
        store.data.map { it[Keys.THEME_MODE] ?: ThemeMode.DEFAULT.key }

    // ---- 挂起读取：供 Service / Worker 等非 Compose 场景使用 ----
    suspend fun currentEscapeLimit(): Int =
        LockPrerequisites.normalizeQuota(store.data.first()[Keys.ESCAPE_LIMIT_PER_DAY] ?: 3)

    /** 是否已设置紧急退出 PIN（只存哈希，判空即可） */
    suspend fun isEscapePinConfigured(): Boolean =
        !store.data.first()[Keys.ESCAPE_PIN_HASH].isNullOrEmpty()

    // ---- 定时锁机 ----
    suspend fun currentScheduledLockEnabled(): Boolean =
        store.data.first()[Keys.SCHEDULED_LOCK_ENABLED] ?: false

    suspend fun currentScheduledLockWindow(): Pair<Int, Int> {
        val prefs = store.data.first()
        return (prefs[Keys.SCHEDULED_LOCK_START] ?: (23 * 60)) to
            (prefs[Keys.SCHEDULED_LOCK_END] ?: (7 * 60))
    }

    suspend fun isScheduledLockEngaged(): Boolean =
        store.data.first()[Keys.SCHEDULED_LOCK_ENGAGED] ?: false

    suspend fun setScheduledLockEngaged(engaged: Boolean) = store.edit {
        it[Keys.SCHEDULED_LOCK_ENGAGED] = engaged
    }

    // ---- 时长目标 ----
    suspend fun currentGoals(): Triple<Int, Int, Int> {
        val prefs = store.data.first()
        return Triple(
            prefs[Keys.GOAL_DAY_MINUTES] ?: 0,
            prefs[Keys.GOAL_WEEK_MINUTES] ?: 0,
            prefs[Keys.GOAL_MONTH_MINUTES] ?: 0
        )
    }

    suspend fun currentEscapePin(): Pair<String, String> {
        val prefs = store.data.first()
        return (prefs[Keys.ESCAPE_PIN_SALT] ?: "") to (prefs[Keys.ESCAPE_PIN_HASH] ?: "")
    }

    suspend fun currentLockEnabled(): Boolean =
        store.data.first()[Keys.LOCK_ENABLED] ?: false

    suspend fun currentLockTier(): LockTier =
        LockTier.from(store.data.first()[Keys.LOCK_TIER])

    suspend fun currentWhitelist(): Set<String> =
        store.data.first()[Keys.LOCK_WHITELIST] ?: emptySet()

    suspend fun currentFocusMinutes(): Int =
        store.data.first()[Keys.FOCUS_MINUTES] ?: 25

    suspend fun currentShortBreakMinutes(): Int =
        store.data.first()[Keys.SHORT_BREAK_MINUTES] ?: 5

    suspend fun currentLongBreakMinutes(): Int =
        store.data.first()[Keys.LONG_BREAK_MINUTES] ?: 15

    suspend fun currentLongBreakEvery(): Int =
        store.data.first()[Keys.LONG_BREAK_EVERY] ?: 4

    suspend fun currentCheckinThreshold(): Int =
        store.data.first()[Keys.CHECKIN_THRESHOLD_MINUTES] ?: 25

    suspend fun currentQuoteEnabled(): Boolean =
        store.data.first()[Keys.QUOTE_ENABLED] ?: true

    // ---- 锁屏专注页 ----
    suspend fun currentLockScreenFocus(): Boolean =
        store.data.first()[Keys.LOCK_SCREEN_FOCUS] ?: false

    suspend fun currentKeepScreenOnFocus(): Boolean =
        store.data.first()[Keys.KEEP_SCREEN_ON_FOCUS] ?: true

    suspend fun currentUpdateAutoCheck(): Boolean =
        store.data.first()[Keys.UPDATE_AUTO_CHECK] ?: false

    suspend fun currentOneTapMinutes(): List<Int> =
        (store.data.first()[Keys.ONE_TAP_MINUTES] ?: "25,45,60")
            .split(',')
            .mapNotNull { it.trim().toIntOrNull() }
            .filter { it > 0 }
            .ifEmpty { listOf(25, 45, 60) }

    // ---- 锁机会话（重启后恢复锁定状态）----
    data class LockSession(val startedAt: Long, val plannedMillis: Long, val subjectName: String?)

    suspend fun saveLockSession(startedAt: Long, plannedMillis: Long, subjectName: String?) {
        store.edit { prefs ->
            prefs[Keys.LOCK_SESSION_STARTED_AT] = startedAt
            prefs[Keys.LOCK_SESSION_PLANNED_MILLIS] = plannedMillis
            if (subjectName == null) prefs.remove(Keys.LOCK_SESSION_SUBJECT)
            else prefs[Keys.LOCK_SESSION_SUBJECT] = subjectName
        }
    }

    suspend fun readLockSession(): LockSession? {
        val prefs = store.data.first()
        val startedAt = prefs[Keys.LOCK_SESSION_STARTED_AT] ?: return null
        val planned = prefs[Keys.LOCK_SESSION_PLANNED_MILLIS] ?: return null
        if (planned <= 0L) return null
        return LockSession(startedAt, planned, prefs[Keys.LOCK_SESSION_SUBJECT])
    }

    suspend fun clearLockSession() {
        store.edit { prefs ->
            prefs.remove(Keys.LOCK_SESSION_STARTED_AT)
            prefs.remove(Keys.LOCK_SESSION_PLANNED_MILLIS)
            prefs.remove(Keys.LOCK_SESSION_SUBJECT)
        }
    }

    suspend fun setFocusMinutes(v: Int) = store.edit { it[Keys.FOCUS_MINUTES] = v }
    suspend fun setShortBreakMinutes(v: Int) = store.edit { it[Keys.SHORT_BREAK_MINUTES] = v }
    suspend fun setLongBreakMinutes(v: Int) = store.edit { it[Keys.LONG_BREAK_MINUTES] = v }
    suspend fun setLongBreakEvery(v: Int) = store.edit { it[Keys.LONG_BREAK_EVERY] = v }
    suspend fun setOneTapMinutes(v: List<Int>) = store.edit { it[Keys.ONE_TAP_MINUTES] = v.joinToString(",") }

    suspend fun setLockEnabled(v: Boolean) {
        if (v) {
            // 未设置紧急退出 PIN 时不得开启锁机——否则用户会被自己的锁机关在里面
            val prefs = store.data.first()
            val quota = LockPrerequisites.normalizeQuota(prefs[Keys.ESCAPE_LIMIT_PER_DAY] ?: 3)
            val gate = LockPrerequisites.evaluate(
                pinConfigured = !prefs[Keys.ESCAPE_PIN_HASH].isNullOrEmpty(),
                escapeLimitPerDay = quota
            )
            if (gate != LockPrerequisites.Gate.ALLOWED) {
                // 顺手把越界的旧配额抬回合法区间，避免下次仍然被拦
                if (quota != prefs[Keys.ESCAPE_LIMIT_PER_DAY]) {
                    store.edit { it[Keys.ESCAPE_LIMIT_PER_DAY] = quota }
                }
                return
            }
        }
        store.edit { it[Keys.LOCK_ENABLED] = v }
    }

    suspend fun setScheduledLockEnabled(v: Boolean) = store.edit { it[Keys.SCHEDULED_LOCK_ENABLED] = v }

    suspend fun setScheduledLockWindow(start: Int, end: Int) = store.edit {
        it[Keys.SCHEDULED_LOCK_START] = start
        it[Keys.SCHEDULED_LOCK_END] = end
    }

    suspend fun setGoals(dayMinutes: Int, weekMinutes: Int, monthMinutes: Int) = store.edit {
        it[Keys.GOAL_DAY_MINUTES] = dayMinutes.coerceAtLeast(0)
        it[Keys.GOAL_WEEK_MINUTES] = weekMinutes.coerceAtLeast(0)
        it[Keys.GOAL_MONTH_MINUTES] = monthMinutes.coerceAtLeast(0)
    }
    suspend fun setLockTier(v: String) = store.edit { it[Keys.LOCK_TIER] = v }
    suspend fun setLockWhitelist(v: Set<String>) = store.edit { it[Keys.LOCK_WHITELIST] = v }
    suspend fun setEscapePin(hash: String, salt: String) = store.edit {
        it[Keys.ESCAPE_PIN_HASH] = hash
        it[Keys.ESCAPE_PIN_SALT] = salt
    }
    suspend fun setEscapeLimitPerDay(v: Int) = store.edit { it[Keys.ESCAPE_LIMIT_PER_DAY] = v }
    suspend fun setQuoteEnabled(v: Boolean) = store.edit { it[Keys.QUOTE_ENABLED] = v }

    // ---- 锁屏专注页 ----
    suspend fun setLockScreenFocus(v: Boolean) = store.edit { it[Keys.LOCK_SCREEN_FOCUS] = v }
    suspend fun setKeepScreenOnFocus(v: Boolean) = store.edit { it[Keys.KEEP_SCREEN_ON_FOCUS] = v }

    suspend fun setCheckinThresholdMinutes(v: Int) = store.edit { it[Keys.CHECKIN_THRESHOLD_MINUTES] = v }
    suspend fun setRemindHabit(v: Boolean) = store.edit { it[Keys.REMIND_HABIT] = v }
    suspend fun setRemindBreak(v: Boolean) = store.edit { it[Keys.REMIND_BREAK] = v }
    suspend fun setRemindRegression(v: Boolean) = store.edit { it[Keys.REMIND_REGRESSION] = v }
    suspend fun setRemindDday(v: Boolean) = store.edit { it[Keys.REMIND_DDAY] = v }
    suspend fun setRemindWeeklyReview(v: Boolean) = store.edit { it[Keys.REMIND_WEEKLY_REVIEW] = v }
    suspend fun setQuietEnabled(v: Boolean) = store.edit { it[Keys.QUIET_ENABLED] = v }
    suspend fun setQuietWindow(start: Int, end: Int) = store.edit {
        it[Keys.QUIET_START_MINUTE] = start
        it[Keys.QUIET_END_MINUTE] = end
    }
    suspend fun setHabitWindow(start: Int, end: Int) = store.edit {
        it[Keys.HABIT_WINDOW_START] = start
        it[Keys.HABIT_WINDOW_END] = end
    }
    suspend fun setExportEncrypt(v: Boolean) = store.edit { it[Keys.EXPORT_ENCRYPT] = v }

    // ---- 检查更新 ----
    suspend fun setUpdateAutoCheck(v: Boolean) = store.edit { it[Keys.UPDATE_AUTO_CHECK] = v }
    suspend fun setLastUpdateCheckAt(v: Long) = store.edit { it[Keys.LAST_UPDATE_CHECK_AT] = v }

    // ---- 外观 ----
    /**
     * 写主题时**双写**：DataStore 是事实源，[ThemePrefs] 是启动缓存。
     * 只改一处会让「切了主题但下次冷启动还是旧色」这件事以最难查的形式出现。
     */
    suspend fun setThemeId(id: ThemeId) {
        store.edit { it[Keys.THEME_ID] = id.key }
        ThemePrefs.writeThemeId(appContext, id)
    }

    suspend fun setThemeMode(mode: ThemeMode) {
        store.edit { it[Keys.THEME_MODE] = mode.key }
        ThemePrefs.writeMode(appContext, mode)
    }

    /**
     * 首次启动 / 从旧版本升级后的一次性默认值决定：
     * - DataStore 里已经有任何旧键 → 老用户，落「深色」，画面与升级前一致；
     * - 干净的 DataStore → 新安装，落「跟随系统」。
     *
     * 只在 [ThemePrefs.needsBootstrap] 为真时被调用（见 SeedTimeApp）。
     */
    suspend fun bootstrapTheme() {
        val prefs = store.data.first()
        val storedId = prefs[Keys.THEME_ID]?.let { ThemeId.from(it) }
        val storedMode = prefs[Keys.THEME_MODE]?.let { ThemeMode.from(it) }
        val hasLegacyKeys = prefs.asMap().isNotEmpty()
        val mode = storedMode ?: if (hasLegacyKeys) ThemeMode.DARK else ThemeMode.SYSTEM
        val id = storedId ?: ThemeId.DEFAULT

        store.edit {
            it[Keys.THEME_ID] = id.key
            it[Keys.THEME_MODE] = mode.key
        }
        ThemePrefs.writeThemeId(appContext, id)
        ThemePrefs.writeMode(appContext, mode)
    }

    // ---- 紧急退出配额（跨自然日重置）----
    /**
     * 读取今日已用次数。若记录的日期不是今天，按 0 计（跨自然日重置）。
     * @return 已用次数
     */
    suspend fun readEscapeUsage(today: String): Int {
        val prefs = store.data.first()
        val date = prefs[Keys.ESCAPE_USED_DATE] ?: ""
        return if (date == today) (prefs[Keys.ESCAPE_USED_COUNT] ?: 0) else 0
    }

    suspend fun consumeEscape(today: String): Int {
        var count = 0
        store.edit { prefs ->
            val date = prefs[Keys.ESCAPE_USED_DATE] ?: ""
            count = if (date == today) (prefs[Keys.ESCAPE_USED_COUNT] ?: 0) else 0
            count += 1
            prefs[Keys.ESCAPE_USED_DATE] = today
            prefs[Keys.ESCAPE_USED_COUNT] = count
        }
        return count
    }

    /** 导出用快照：值统一转成字符串，集合用逗号连接 */
    suspend fun snapshot(): Map<String, String> {
        val out = HashMap<String, String>()
        store.data.first().asMap().forEach { (k, v) ->
            out[k.name] = when (v) {
                is Set<*> -> v.joinToString(",") { it?.toString() ?: "" }
                else -> v.toString()
            }
        }
        return out
    }

    /**
     * 按各 key 的真实类型回写。
     * 不能一律写成 stringPreferencesKey——否则导入后 int / boolean / set
     * 类型的读取会拿到错误值或抛类型异常。
     */
    suspend fun restore(values: Map<String, String>) {
        store.edit { prefs ->
            values.forEach { (name, raw) ->
                when (name) {
                    in intKeys -> raw.toIntOrNull()?.let { prefs[intKeys.getValue(name)] = it }
                    in longKeys -> raw.toLongOrNull()?.let { prefs[longKeys.getValue(name)] = it }
                    in boolKeys -> raw.toBooleanStrictOrNull()?.let { prefs[boolKeys.getValue(name)] = it }
                    in stringKeys -> prefs[stringKeys.getValue(name)] = raw
                    in setKeys -> prefs[setKeys.getValue(name)] =
                        raw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.toSet()
                }
            }
        }
        // 导入会把主题一起写进 DataStore；镜下不动就会出现「导入成功但主题没变」
        val restored = store.data.first()
        ThemePrefs.writeThemeId(appContext, ThemeId.from(restored[Keys.THEME_ID]))
        ThemePrefs.writeMode(appContext, ThemeMode.from(restored[Keys.THEME_MODE]))
    }

    private fun <T> keysOf(vararg ks: Preferences.Key<T>): Map<String, Preferences.Key<T>> =
        ks.associateBy { it.name }

    private val intKeys = keysOf(
        Keys.FOCUS_MINUTES, Keys.SHORT_BREAK_MINUTES, Keys.LONG_BREAK_MINUTES,
        Keys.LONG_BREAK_EVERY, Keys.ESCAPE_LIMIT_PER_DAY, Keys.ESCAPE_USED_COUNT,
        Keys.CHECKIN_THRESHOLD_MINUTES, Keys.QUIET_START_MINUTE, Keys.QUIET_END_MINUTE,
        Keys.HABIT_WINDOW_START, Keys.HABIT_WINDOW_END,
        Keys.SCHEDULED_LOCK_START, Keys.SCHEDULED_LOCK_END,
        Keys.GOAL_DAY_MINUTES, Keys.GOAL_WEEK_MINUTES, Keys.GOAL_MONTH_MINUTES
    )

    private val longKeys = keysOf(
        Keys.LOCK_SESSION_STARTED_AT, Keys.LOCK_SESSION_PLANNED_MILLIS,
        // 检查更新时间戳也要跟着导出/导入走，否则换机后「上次检查」会诡异地重置
        Keys.LAST_UPDATE_CHECK_AT
    )

    private val boolKeys = keysOf(
        Keys.LOCK_ENABLED, Keys.QUOTE_ENABLED, Keys.REMIND_HABIT, Keys.REMIND_BREAK,
        Keys.REMIND_REGRESSION, Keys.REMIND_DDAY, Keys.REMIND_WEEKLY_REVIEW, Keys.QUIET_ENABLED,
        Keys.EXPORT_ENCRYPT, Keys.UPDATE_AUTO_CHECK, Keys.SCHEDULED_LOCK_ENABLED,
        // 锁屏专注页的两个开关：必须在这里登记，否则导出 / 导入会静默丢值
        Keys.LOCK_SCREEN_FOCUS, Keys.KEEP_SCREEN_ON_FOCUS
    )

    private val stringKeys = keysOf(
        Keys.LOCK_TIER, Keys.ESCAPE_PIN_HASH, Keys.ESCAPE_PIN_SALT, Keys.ESCAPE_USED_DATE,
        Keys.ONE_TAP_MINUTES, Keys.LOCK_SESSION_SUBJECT, Keys.THEME_ID, Keys.THEME_MODE
    )

    private val setKeys = keysOf(Keys.LOCK_WHITELIST)
}

/** 锁机档位 */
enum class LockTier {
    /** 标准档：白名单拦截 + 紧急退出密码 + 每日限额 */
    STANDARD,

    /** 极限档：额外叠加 Device Admin 防卸载、强制锁屏、改时间检测、重启仍锁 */
    EXTREME;

    companion object {
        fun from(name: String?): LockTier =
            entries.firstOrNull { it.name == name } ?: STANDARD
    }
}
