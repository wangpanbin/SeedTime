package com.binbin.seedtime.data.repo

import com.binbin.seedtime.data.db.DdayDao
import com.binbin.seedtime.data.db.DdayEntity
import com.binbin.seedtime.domain.dday.DdayKind
import kotlinx.coroutines.flow.Flow

/** D-Day 仓库。最多 3 个事件（Plan 默认项）。 */
class DdayRepository(private val dao: DdayDao) {

    val ddays: Flow<List<DdayEntity>> = dao.all()

    suspend fun allOnce(): List<DdayEntity> = dao.allOnce()

    /**
     * 新增 D-Day。超过上限时返回 false（不静默丢弃）。
     * 落库的是 [DdayKind.key]，不是展示名。
     */
    suspend fun add(title: String, date: Long, kind: DdayKind): Boolean {
        if (dao.allOnce().size >= MAX_EVENTS) return false
        dao.insert(
            DdayEntity(title = title, date = date, kind = kind.key, createdAt = System.currentTimeMillis())
        )
        return true
    }

    suspend fun update(dday: DdayEntity) = dao.update(dday)

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun clear() = dao.clear()

    companion object {
        const val MAX_EVENTS = 3
    }
}