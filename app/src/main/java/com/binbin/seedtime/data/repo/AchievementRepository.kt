package com.binbin.seedtime.data.repo

import com.binbin.seedtime.data.db.AchievementDao
import com.binbin.seedtime.data.db.AchievementEntity
import com.binbin.seedtime.domain.achieve.AchievementRule
import com.binbin.seedtime.domain.achieve.AchievementRules
import kotlinx.coroutines.flow.Flow

/** 成就仓库。 */
class AchievementRepository(private val dao: AchievementDao) {

    val achievements: Flow<List<AchievementEntity>> = dao.all()

    suspend fun allOnce(): List<AchievementEntity> = dao.allOnce()

    /** 已解锁的成就代码集合 */
    suspend fun unlockedCodes(): Set<String> =
        dao.allOnce().filter { it.unlockedAt != null }.map { it.code }.toSet()

    /**
     * 依据当前数据解锁新成就。
     * @return 本次新解锁的成就
     */
    suspend fun evaluate(input: com.binbin.seedtime.domain.achieve.AchievementInput): List<AchievementRule> {
        val already = unlockedCodes()
        val newly = AchievementRules.evaluate(input, already)
        newly.forEach { rule ->
            dao.upsert(
                AchievementEntity(
                    code = rule.code,
                    unlockedAt = System.currentTimeMillis(),
                    progress = rule.target,
                    target = rule.target
                )
            )
        }
        return newly
    }

    /** 刷新进度（未解锁的成就也记录进度，便于 UI 展示） */
    suspend fun syncProgress(input: com.binbin.seedtime.domain.achieve.AchievementInput) {
        val unlocked = unlockedCodes()
        AchievementRules.ALL.forEach { rule ->
            val progress = AchievementRules.progress(rule, input)
            val existing = dao.byCode(rule.code)
            if (existing == null) {
                dao.upsert(
                    AchievementEntity(
                        code = rule.code,
                        unlockedAt = null,
                        progress = progress.coerceAtMost(rule.target),
                        target = rule.target
                    )
                )
            } else if (existing.unlockedAt == null && progress != existing.progress) {
                dao.upsert(existing.copy(progress = progress.coerceAtMost(rule.target)))
            }
        }
    }

    suspend fun byCode(code: String): AchievementEntity? = dao.byCode(code)

    suspend fun clear() = dao.clear()
}