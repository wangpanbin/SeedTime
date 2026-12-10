package com.binbin.seedtime.domain.task

import java.util.Calendar
import java.util.TimeZone

/**
 * 重复规则。存储用稳定 key；目前只支持每天，够用且不引入日历规律的复杂度。
 *
 * 模板与实例分开存：模板永远保持未完成，实例是「今天这一份」。
 */
enum class RepeatRule(val key: String) {
    NONE("NONE"),
    DAILY("DAILY");

    companion object {
        fun from(key: String?): RepeatRule =
            entries.firstOrNull { it.key == key } ?: NONE
    }
}

/** 展开出来的当天实例（尚未落库，id 为 0） */
data class TaskInstanceDraft(
    val title: String,
    val templateId: Long,
    val instanceDay: Long,
    val projectId: Long?,
    val subjectId: Long?,
    val plannedPomodoros: Int
)

/**
 * 重复任务展开规则（纯函数，时间一律注入，不读系统时钟）。
 *
 * 展开语义：
 * - 只有模板参与展开，模板本身永远不进今天的清单；
 * - 当天已有实例（同一模板同一天）不再重复生成，展开是幂等的；
 * - 模板的截止日早于今天时，不再往今天展开（模板已过期）；
 * - 「今天」由调用方注入，跨时区/跨月边界都只是不同的注入值。
 */
object RepeatExpander {

    /**
     * @param templates 所有模板任务（[TaskSnapshot.isTemplate] 为真）
     * @param existing 已经落库的实例（用 templateId + instanceDay 判重）
     * @param today 今天的时刻（任意时刻均可，内部归一到本地零点）
     * @param visibleProjectIds 还活跃的项目 id；null 表示不按项目过滤。
     *        项目完成或归档后，它的重复模板也不再展开（用户故事 19）。
     * @return 需要插入的实例草稿，按模板原来的顺序
     */
    fun draftsFor(
        templates: List<TaskSnapshot>,
        existing: List<TaskSnapshot>,
        today: Long,
        zone: TimeZone = TimeZone.getDefault(),
        visibleProjectIds: Set<Long>? = null
    ): List<TaskInstanceDraft> {
        val todayStart = startOfDay(today, zone)
        val existingKeys = existing
            .mapNotNull { task -> task.templateId?.let { it to task.instanceDay } }
            .toSet()

        return templates
            .filter { it.isTemplate && it.repeatRule == RepeatRule.DAILY }
            .filter { visibleProjectIds == null || it.projectId == null || it.projectId in visibleProjectIds }
            .filter { dueOn(it, todayStart, zone) }
            .filterNot { (it.id to todayStart) in existingKeys }
            .map { template ->
                TaskInstanceDraft(
                    title = template.title,
                    templateId = template.id,
                    instanceDay = todayStart,
                    projectId = template.projectId,
                    subjectId = template.subjectId,
                    plannedPomodoros = template.plannedPomodoros
                )
            }
    }

    /**
     * 模板今天是否该展开。
     * 截止日为空的模板天天展开；有截止日的模板只在截止日之前（含当天）展开。
     */
    fun dueOn(template: TaskSnapshot, today: Long, zone: TimeZone = TimeZone.getDefault()): Boolean {
        if (!template.isTemplate) return false
        val due = template.dueAt ?: return true
        return startOfDay(due, zone) >= startOfDay(today, zone)
    }

    /**
     * 实例完成不回写模板：模板状态永远保持 OPEN。
     * 这条用函数表达出来，避免以后被「顺手同步」改坏。
     */
    fun templateStatusAfterInstanceDone(template: TaskSnapshot): TaskStatus {
        // 模板只有 OPEN 一种状态；这里保留参数是为了把语义写在签名上
        require(template.isTemplate) { "只有模板才适用这条规则" }
        return TaskStatus.OPEN
    }

    /** 本地零点。跨夏令时安全（按日历字段清零，不做固定 24h 运算）。 */
    fun startOfDay(timestamp: Long, zone: TimeZone = TimeZone.getDefault()): Long {
        val cal = Calendar.getInstance(zone)
        cal.timeInMillis = timestamp
        cal.set(Calendar.HOUR_OF_DAY, 0)
        cal.set(Calendar.MINUTE, 0)
        cal.set(Calendar.SECOND, 0)
        cal.set(Calendar.MILLISECOND, 0)
        return cal.timeInMillis
    }
}
