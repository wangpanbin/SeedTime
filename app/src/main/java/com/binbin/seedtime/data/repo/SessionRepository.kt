package com.binbin.seedtime.data.repo

import com.binbin.seedtime.data.db.SessionDao
import com.binbin.seedtime.data.db.SessionEntity
import com.binbin.seedtime.data.db.ViolationEntity
import com.binbin.seedtime.domain.stats.FocusRecord
import com.binbin.seedtime.domain.stats.StatsAggregator
import kotlinx.coroutines.flow.Flow

/** 专注记录仓库。负责账本读写与哈希链完整性校验。 */
class SessionRepository(private val sessionDao: SessionDao, private val violationDao: com.binbin.seedtime.data.db.ViolationDao) {

    fun recent(limit: Int): Flow<List<SessionEntity>> = sessionDao.recent(limit)

    suspend fun allRecords(): List<FocusRecord> = sessionDao.allInChainOrder().map {
        FocusRecord(
            id = it.id,
            subjectId = it.subjectId,
            startedAt = it.startedAt,
            actualMillis = it.actualMillis,
            status = it.status,
            source = it.source
        )
    }

    /** 按时间范围取记录（账本页的时段分布、目标达成都用它） */
    suspend fun recordsBetween(from: Long, until: Long): List<FocusRecord> =
        sessionDao.allBetween(from, until).map {
            FocusRecord(
                id = it.id,
                subjectId = it.subjectId,
                startedAt = it.startedAt,
                actualMillis = it.actualMillis,
                status = it.status,
                source = it.source
            )
        }

    /** 最近记录（含补录与作废），用于时间轴回看 */
    fun recentEntities(limit: Int): Flow<List<SessionEntity>> = sessionDao.recent(limit)

    /** 改一条记录的名字（用户故事 51）；改名字不动哈希链以外的字段，不重算链 */
    suspend fun renameRecord(id: Long, note: String?) = sessionDao.updateNote(id, note?.trim()?.takeIf { it.isNotEmpty() })

    /**
     * 补录一段过去的专注。
     *
     * 语义：以插入顺序进入哈希链的链尾，但业务时间（startedAt）在过去。
     * 链保证插入序，不保证时间序——所以补录后链仍然校验通过。
     */
    suspend fun recordBackfill(
        subjectId: Long?,
        startedAt: Long,
        actualMillis: Long,
        note: String? = null
    ): Long {
        val plannedMinutes = (actualMillis / 60_000L).coerceAtLeast(1L).toInt()
        return sessionDao.appendWithChain(
            SessionEntity(
                subjectId = subjectId,
                plannedMinutes = plannedMinutes,
                startedAt = startedAt,
                endedAt = startedAt + actualMillis,
                actualMillis = actualMillis,
                status = com.binbin.seedtime.domain.lock.ViolationPolicy.STATUS_COMPLETED,
                violationCount = 0,
                plannedBreakMinutes = 0,
                prevHash = "",
                hash = "",
                source = SessionEntity.SOURCE_BACKFILL,
                pauseCount = 0,
                note = note?.trim()?.takeIf { it.isNotEmpty() }
            )
        )
    }

    suspend fun allEntities(): List<SessionEntity> = sessionDao.allInChainOrder()

    suspend fun violationsOf(sessionId: Long): List<ViolationEntity> = violationDao.bySession(sessionId)

    suspend fun recordViolation(violation: ViolationEntity) = violationDao.insert(violation)

    suspend fun lastCompletedAt(): Long? = sessionDao.lastCompletedAt()

    suspend fun completedCount(): Int = sessionDao.completedCount()

    suspend fun totalCount(): Int = sessionDao.totalCount()

    /**
     * 校验账本哈希链。
     * @return 断裂位置（-1 表示完整）；有断裂时账本可能被直接改库篡改。
     */
    suspend fun verifyChain(): Int = com.binbin.seedtime.data.db.HashChain.verify(sessionDao.allInChainOrder())

    suspend fun clear() {
        sessionDao.clear()
        violationDao.clear()
    }
}

/** 把哈希链校验逻辑接到 DAO 层，避免仓库层重复实现 */
object HashChainBridge {
    fun verify(chain: List<SessionEntity>): Int = com.binbin.seedtime.data.db.HashChain.verify(chain)
}