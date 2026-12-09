package com.binbin.seedtime.service.achievement

import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.binbin.seedtime.MainActivity
import com.binbin.seedtime.R
import com.binbin.seedtime.data.db.AchievementEntity
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.achieve.AchievementInput
import com.binbin.seedtime.domain.achieve.AchievementRule
import com.binbin.seedtime.domain.stats.StatsAggregator
import com.binbin.seedtime.service.NotificationChannels
import com.binbin.seedtime.util.AchievementText

/**
 * 成就同步（Plan V4）。
 *
 * 职责两件：把当前数据换算成 AchievementInput 刷新进度，再把本次新解锁的发一条通知。
 * 计时结束、设置变更、App 启动都会调用；重复调用安全（已解锁不会重复通知）。
 */
object AchievementSync {

    private const val NOTIFICATION_BASE_ID = 3001

    /** 汇总当前成就输入。全部来自本地库，不涉及网络。 */
    suspend fun buildInput(context: Context): AchievementInput {
        val sessions = ServiceLocator.sessions(context)
        val records = sessions.allRecords()
        val now = System.currentTimeMillis()
        val threshold = ServiceLocator.settings(context).currentCheckinThreshold()

        val completed = records.filter { it.status == StatsAggregator.STATUS_COMPLETED }
        val completedMillis = completed.sumOf { it.actualMillis }

        return AchievementInput(
            streakDays = StatsAggregator.streakDays(records, threshold, now),
            totalHours = (completedMillis / 3_600_000L).toInt(),
            totalSessions = sessions.completedCount(),
            // 用过的科目数：去重后的 subjectId，未分类不计
            totalSubjects = completed.mapNotNull { it.subjectId }.distinct().size,
            ddayCount = ServiceLocator.ddays(context).allOnce().size
        )
    }

    /**
     * 同步进度并发放新解锁通知。
     * @return 本次新解锁的成就（可能为空）
     */
    suspend fun sync(context: Context): List<AchievementRule> {
        val repository = ServiceLocator.achievements(context)
        val input = buildInput(context)
        repository.syncProgress(input)
        val newly = repository.evaluate(input)
        if (newly.isNotEmpty()) {
            notifyUnlocked(context, newly)
        }
        return newly
    }

    /** 刷新进度后返回全部成就行（成就页展示用，页面不必自己拼输入） */
    suspend fun snapshot(context: Context): List<AchievementEntity> {
        val repository = ServiceLocator.achievements(context)
        repository.syncProgress(buildInput(context))
        return repository.allOnce()
    }

    /**
     * 发解锁通知。
     *
     * @SuppressLint 是必要的：通知权限在入口处已经显式检查过
     * （notificationsAllowed 里同时看渠道开关与 POST_NOTIFICATIONS），
     * 但 lint 看不到这层关联，会报 MissingPermission。
     */
    @android.annotation.SuppressLint("MissingPermission")
    private fun notifyUnlocked(context: Context, newly: List<AchievementRule>) {
        if (!notificationsAllowed(context)) return
        val manager = NotificationManagerCompat.from(context)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        newly.forEachIndexed { index, rule ->
            val notification = NotificationCompat.Builder(context, NotificationChannels.REMINDER)
                .setSmallIcon(R.drawable.ic_stat_seed)
                .setContentTitle(context.getString(R.string.achievement_unlocked))
                .setContentText(
                    context.getString(
                        R.string.notification_achievement,
                        context.getString(AchievementText.titleRes(rule.code))
                    )
                )
                .setAutoCancel(true)
                .setContentIntent(open)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .build()
            // 固定 id：同一成就重复同步只覆盖，不会刷屏
            runCatching { manager.notify(NOTIFICATION_BASE_ID + index, notification) }
        }
    }

    private fun notificationsAllowed(context: Context): Boolean = runCatching {
        // Android 13+ 需要 POST_NOTIFICATIONS；未授予时静默跳过，不报异常
        val granted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        val manager = context.getSystemService(NotificationManager::class.java)
        granted && manager != null && manager.areNotificationsEnabled()
    }.getOrDefault(false)
}
