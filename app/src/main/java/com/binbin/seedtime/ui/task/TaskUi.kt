package com.binbin.seedtime.ui.task

import android.content.Context
import android.content.Intent
import androidx.core.content.ContextCompat
import com.binbin.seedtime.R
import com.binbin.seedtime.data.db.TaskEntity
import com.binbin.seedtime.di.ServiceLocator
import com.binbin.seedtime.domain.stats.StatsAggregator
import com.binbin.seedtime.domain.task.RepeatExpander
import com.binbin.seedtime.service.FocusTimerService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 任务页的共用小工具：发起专注、日期与时长文案。
 *
 * 从任务发起专注时把任务携带的科目一起交给计时服务——
 * 计时服务仍是计时状态的唯一事实源，界面不直接写库。
 */
object TaskUi {

    /**
     * 从任务开始一次专注。锁机开关与首页共用同一份设置，不在两处各配一遍。
     */
    suspend fun startFocusForTask(context: Context, task: TaskEntity, subjectName: String?) {
        val settings = ServiceLocator.settings(context)
        val minutes = settings.currentFocusMinutes()
        val lock = settings.currentLockEnabled()
        val intent = Intent(context, FocusTimerService::class.java).apply {
            action = FocusTimerService.ACTION_START
            putExtra(FocusTimerService.EXTRA_MINUTES, minutes)
            putExtra(FocusTimerService.EXTRA_LOCK, lock)
            task.subjectId?.let { id ->
                putExtra(FocusTimerService.EXTRA_SUBJECT_ID, id)
                if (subjectName != null) putExtra(FocusTimerService.EXTRA_SUBJECT_NAME, subjectName)
            }
        }
        ContextCompat.startForegroundService(context, intent)
    }

    /** 截止日文案：今天 / 明天 / 几月几日；没有截止日返回 null */
    fun dueLabel(context: Context, dueAt: Long?): String? {
        if (dueAt == null) return null
        val today = StatsAggregator.startOfDay(System.currentTimeMillis())
        val due = StatsAggregator.startOfDay(dueAt)
        val days = StatsAggregator.daysBetween(today, due)
        return when (days) {
            0L -> context.getString(R.string.task_due_today)
            1L -> context.getString(R.string.task_due_tomorrow)
            -1L -> context.getString(R.string.task_due_yesterday)
            else -> SimpleDateFormat("M月d日", Locale.CHINA).format(Date(due))
        }
    }

    /** 今天的零点（重复任务展开用） */
    fun todayStart(): Long = RepeatExpander.startOfDay(System.currentTimeMillis())

    /**
     * 任务行的副标题：项目 / 科目 / 番茄数 / 截止 / 子任务进度，只留必要的几项。
     */
    fun subtitle(
        context: Context,
        task: TaskEntity,
        projectName: String?,
        subjectName: String?,
        progress: String?
    ): String? {
        val parts = buildList {
            projectName?.let { add(it) }
            subjectName?.let { add(it) }
            if (task.plannedPomodoros > 1) add(context.getString(R.string.task_pomodoros, task.plannedPomodoros))
            dueLabel(context, task.dueAt)?.let { add(it) }
            progress?.let { add(it) }
        }
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }
}
