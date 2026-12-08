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
            status = it.status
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