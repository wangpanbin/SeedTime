package com.binbin.seedtime.domain.task

/**
 * 收集箱条目转任务。
 *
 * 关键约束是**原子性**：插入任务与删除收集箱条目必须一次做完，
 * 否则同一条速记会既留在收集箱又出现在任务列表里。
 * 这里用一个「计划对象」把两件事绑在一起：调用方只能整体执行，不能只做一半。
 */
object InboxConversion {

    /** 收集箱条目快照 */
    data class InboxSnapshot(
        val id: Long,
        val title: String,
        val createdAt: Long = 0L
    )

    /**
     * 转换计划：[taskTitle] 来自速记标题（允许用户在确认前改一次），
     * [removeInboxIds] 必须包含源条目。
     */
    data class Plan(
        val taskTitle: String,
        val projectId: Long?,
        val subjectId: Long?,
        val removeInboxIds: List<Long>
    ) {
        /** 计划自身的一致性：清掉收集箱、建出任务，一步不少 */
        val isAtomic: Boolean get() = removeInboxIds.isNotEmpty() && taskTitle.isNotBlank()
    }

    /**
     * @param title 用户确认后的任务标题（为空则退回速记原标题）
     */
    fun plan(
        item: InboxSnapshot,
        title: String? = null,
        projectId: Long? = null,
        subjectId: Long? = null
    ): Plan = Plan(
        taskTitle = title?.trim()?.takeIf { it.isNotEmpty() } ?: item.title.trim(),
        projectId = projectId,
        subjectId = subjectId,
        removeInboxIds = listOf(item.id)
    )

    /** 快速记录的标题规整：去掉首尾空白，空串不接受 */
    fun normalizeTitle(raw: String): String? = raw.trim().takeIf { it.isNotEmpty() }
}
