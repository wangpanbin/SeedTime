package com.binbin.seedtime.data.repo

import com.binbin.seedtime.data.db.DdayDao
import com.binbin.seedtime.data.db.DdayEntity
import kotlinx.coroutines.flow.Flow

/** D-Day 仓库。最多 3 个事件（Plan 默认项）。 */
class DdayRepository(private val dao: DdayDao) {

    val ddays: Flow<List<DdayEntity>> = dao.all()

    suspend fun allOnce(): List<DdayEntity> = dao.allOnce()

    /**
     * 新增 D-Day。超过上限时返回 false（不静默丢弃）。
     */
    suspend fun add(title: String, date: Long, kind: String): Boolean {
        if (dao.allOnce().size >= MAX_EVENTS) return false
        dao.insert(DdayEntity(title = title, date = date, kind = kind, createdAt = System.currentTimeMillis()))
        return true
    }

    suspend fun update(dday: DdayEntity) = dao.update(dday)

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun clear() = dao.clear()

    companion object {
        const val MAX_EVENTS = 3

        /** D-Day 类型 */
        const val KIND_POSTGRAD = "考研"
        const val KIND_CET = "四六级"
        const val KIND_FINAL = "期末"

        val KINDS = listOf(KIND_POSTGRAD, KIND_CET, KIND_FINAL)
    }
}