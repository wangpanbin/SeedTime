package com.binbin.seedtime.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface SessionDao {

    @Insert
    suspend fun insert(session: SessionEntity): Long

    @Update
    suspend fun update(session: SessionEntity)

    @Query("SELECT * FROM sessions ORDER BY id ASC")
    suspend fun allInChainOrder(): List<SessionEntity>

    @Query("SELECT * FROM sessions ORDER BY id DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<SessionEntity>>

    @Query("SELECT * FROM sessions WHERE status = 'COMPLETED' AND startedAt >= :from AND startedAt < :until")
    suspend fun completedBetween(from: Long, until: Long): List<SessionEntity>

    @Query("SELECT * FROM sessions WHERE startedAt >= :from AND startedAt < :until")
    suspend fun allBetween(from: Long, until: Long): List<SessionEntity>

    @Query("SELECT MAX(startedAt) FROM sessions WHERE status = 'COMPLETED'")
    suspend fun lastCompletedAt(): Long?

    @Query("SELECT COUNT(*) FROM sessions WHERE status = 'COMPLETED'")
    suspend fun completedCount(): Int

    @Query("SELECT COUNT(*) FROM sessions")
    suspend fun totalCount(): Int

    @Query("DELETE FROM sessions")
    suspend fun clear()

    /**
     * 落库与哈希链写入必须在同一事务内完成，否则链会断裂（Plan 状态与并发语义）。
     */
    @Transaction
    suspend fun appendWithChain(session: SessionEntity): Long {
        val last = lastChainRow()
        val prev = last?.hash ?: HashChain.GENESIS
        val sealed = session.copy(prevHash = prev, hash = HashChain.compute(session.copy(prevHash = prev)))
        val id = insert(sealed)
        return id
    }

    @Query("SELECT * FROM sessions ORDER BY id DESC LIMIT 1")
    suspend fun lastChainRow(): SessionEntity?
}

@Dao
interface SubjectDao {
    @Query("SELECT * FROM subjects ORDER BY sortOrder ASC, id ASC")
    fun all(): Flow<List<SubjectEntity>>

    @Query("SELECT * FROM subjects ORDER BY sortOrder ASC, id ASC")
    suspend fun allOnce(): List<SubjectEntity>

    @Query("SELECT * FROM subjects WHERE id = :id")
    suspend fun byId(id: Long): SubjectEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(subject: SubjectEntity): Long

    @Update
    suspend fun update(subject: SubjectEntity)

    @Query("DELETE FROM subjects WHERE id = :id AND builtin = 0")
    suspend fun delete(id: Long)

    @Query("DELETE FROM subjects")
    suspend fun clear()
}

@Dao
interface PomodoroDao {
    @Insert
    suspend fun insert(cycle: PomodoroCycleEntity): Long

    @Query("SELECT * FROM pomodoro_cycles WHERE sessionId = :sessionId ORDER BY cycleIndex ASC")
    suspend fun bySession(sessionId: Long): List<PomodoroCycleEntity>

    @Query("SELECT * FROM pomodoro_cycles ORDER BY id DESC")
    fun all(): Flow<List<PomodoroCycleEntity>>

    @Query("DELETE FROM pomodoro_cycles")
    suspend fun clear()
}

@Dao
interface DdayDao {
    @Query("SELECT * FROM ddays ORDER BY date ASC")
    fun all(): Flow<List<DdayEntity>>

    @Query("SELECT * FROM ddays ORDER BY date ASC")
    suspend fun allOnce(): List<DdayEntity>

    @Insert
    suspend fun insert(dday: DdayEntity): Long

    @Update
    suspend fun update(dday: DdayEntity)

    @Query("DELETE FROM ddays WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM ddays")
    suspend fun clear()
}

@Dao
interface ViolationDao {
    @Insert
    suspend fun insert(violation: ViolationEntity): Long

    @Query("SELECT * FROM violations WHERE sessionId = :sessionId ORDER BY at ASC")
    suspend fun bySession(sessionId: Long): List<ViolationEntity>

    @Query("SELECT * FROM violations ORDER BY at DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<ViolationEntity>>

    @Query("DELETE FROM violations")
    suspend fun clear()
}

@Dao
interface AchievementDao {
    @Query("SELECT * FROM achievements")
    fun all(): Flow<List<AchievementEntity>>

    @Query("SELECT * FROM achievements")
    suspend fun allOnce(): List<AchievementEntity>

    @Query("SELECT * FROM achievements WHERE code = :code")
    suspend fun byCode(code: String): AchievementEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(achievement: AchievementEntity)

    @Query("DELETE FROM achievements")
    suspend fun clear()
}
