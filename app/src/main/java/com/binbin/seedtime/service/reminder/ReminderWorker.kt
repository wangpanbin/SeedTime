package com.binbin.seedtime.service.reminder

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.binbin.seedtime.MainActivity
import com.binbin.seedtime.R
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.remind.ReminderDecision
import com.binbin.seedtime.domain.remind.ReminderInput
import com.binbin.seedtime.domain.remind.ReminderRules
import com.binbin.seedtime.domain.remind.ReminderType
import com.binbin.seedtime.domain.stats.StatsAggregator
import com.binbin.seedtime.domain.timer.TimerPhase
import com.binbin.seedtime.service.FocusTimerService
import com.binbin.seedtime.service.NotificationChannels
import kotlinx.coroutines.flow.first
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 周期提醒（Plan V3）。
 *
 * 每 30 分钟评估一次四类提醒，同一类每天最多一条——用 SharedPreferences 记「日期 + 类型」，
 * 不落 Room（这是纯粹的「今天推没推过」，丢了也只是可能多推一条，不值得进账本）。
 *
 * 不申请精确闹钟：契合「大概那个时段提醒你」的产品定位，也避开 Android 12+ 的精确闹钟权限。
 */
class ReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return try {
            val built = buildInput(context)
            val input = built.input
            val settings = ServiceLocator.settings(context)
            val decisions = ReminderRules.evaluate(
                input = input,
                habitEnabled = settings.remindHabit.first(),
                breakEnabled = settings.remindBreak.first(),
                regressionEnabled = settings.remindRegression.first(),
                ddayEnabled = settings.remindDday.first()
            )
            decisions.forEach { deliver(context, it, input, built.ddayTitle) }
            Result.success()
        } catch (e: Exception) {
            // 提醒是附加值：单次失败不值得让 WorkManager 反复重试、写一堆日志
            android.util.Log.w("SeedTime", "提醒评估失败: " + e.message)
            Result.success()
        }
    }

    /** 评估输入 + 最近 D-Day 标题（通知文案要用） */
    private data class Built(val input: ReminderInput, val ddayTitle: String?)

    private suspend fun buildInput(context: Context): Built {
        val now = System.currentTimeMillis()
        val settings = ServiceLocator.settings(context)
        val today = StatsAggregator.startOfDay(now)

        val records = ServiceLocator.sessions(context).allRecords()
        val threshold = settings.currentCheckinThreshold() * 60_000L
        val todayMillis = records
            .filter { it.status == StatsAggregator.STATUS_COMPLETED && it.startedAt >= today }
            .sumOf { it.actualMillis }

        val lastCompletedAt = ServiceLocator.sessions(context).lastCompletedAt()
        val daysSince = lastCompletedAt?.let {
            // 按民用日期天数差算，跨夏令时切换日才不会少算一天、断签提醒晚一天触发
            StatsAggregator.daysBetween(StatsAggregator.startOfDay(it), today).toInt().coerceAtLeast(0)
        }

        val timer = FocusTimerService.state.value
        val continuous = if (timer.running && timer.phase == TimerPhase.FOCUSING) {
            (timer.elapsedMillis / 60_000L).toInt()
        } else {
            0
        }

        // 只取未来的最近一个 D-Day
        val dday = ServiceLocator.ddays(context).allOnce()
            .filter { it.date >= today }
            .minByOrNull { it.date }
        val daysToDday = dday?.let {
            // 同上：按民用日期天数差算，避免夏令时切换日少算一天导致提醒分档偏差
            StatsAggregator.daysBetween(today, StatsAggregator.startOfDay(it.date)).toInt()
        }

        return Built(
            input = ReminderInput(
                minuteOfDay = ReminderRules.minuteOfDay(now),
                checkedInToday = todayMillis >= threshold && threshold > 0,
                daysSinceLastSession = daysSince,
                continuousFocusMinutes = continuous,
                daysToDday = daysToDday,
                habitWindowStart = settings.habitWindowStart.first(),
                habitWindowEnd = settings.habitWindowEnd.first(),
                quietEnabled = settings.quietEnabled.first(),
                quietStart = settings.quietStartMinute.first(),
                quietEnd = settings.quietEndMinute.first()
            ),
            ddayTitle = dday?.title
        )
    }
    /**
     * 同类当天只推一次，然后发通知（通知权限没给就静默跳过）。
     *
     * @SuppressLint：权限在 notificationsAllowed 里已显式检查（含 POST_NOTIFICATIONS），
     * lint 无法跟踪这层关联。
     */
    @android.annotation.SuppressLint("MissingPermission")
    private fun deliver(
        context: Context,
        decision: ReminderDecision,
        input: ReminderInput,
        ddayTitle: String?
    ) {
        val state = context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.CHINA).format(Date())
        val key = "fired_" + decision.type.key
        if (state.getString(key, null) == today) return

        if (!notificationsAllowed(context)) return

        val (title, text) = buildContent(context, decision, input, ddayTitle)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, NotificationChannels.REMINDER)
            .setSmallIcon(R.drawable.ic_stat_seed)
            .setContentTitle(title)
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setAutoCancel(true)
            .setContentIntent(open)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()

        val ok = runCatching {
            NotificationManagerCompat.from(context)
                .notify(NOTIFICATION_BASE_ID + decision.type.ordinal, notification)
        }.isSuccess
        if (ok) {
            state.edit().putString(key, today).apply()
        }
    }

    /**
     * 通知文案优先走 string resource（界面与通知同源），
     * 规则层的 decision.title/body 作为兜底。
     */
    private fun buildContent(
        context: Context,
        decision: ReminderDecision,
        input: ReminderInput,
        ddayTitle: String?
    ): Pair<String, String> = when (decision.type) {
        ReminderType.HABIT ->
            context.getString(R.string.notification_reminder_habit) to decision.body

        ReminderType.BREAK ->
            context.getString(R.string.notification_reminder_break) to decision.body

        ReminderType.REGRESSION ->
            (context.getString(R.string.notification_reminder_regression, input.daysSinceLastSession ?: 0)
                to decision.body)

        ReminderType.DDAY ->
            (context.getString(
                R.string.notification_reminder_dday,
                ddayTitle ?: "D-Day",
                input.daysToDday ?: 0
            ) to decision.body)
    }

    private fun notificationsAllowed(context: Context): Boolean = runCatching {
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        val manager = context.getSystemService(NotificationManager::class.java)
        granted && manager != null && manager.areNotificationsEnabled()
    }.getOrDefault(false)

    companion object {
        private const val STATE_PREFS = "seedtime_reminder_state"
        private const val NOTIFICATION_BASE_ID = 4001
    }
}
