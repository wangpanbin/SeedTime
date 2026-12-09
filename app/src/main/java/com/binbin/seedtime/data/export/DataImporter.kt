package com.binbin.seedtime.data.export

import android.content.Context
import com.binbin.seedtime.data.db.HashChain
import com.binbin.seedtime.data.db.SessionEntity
import com.binbin.seedtime.data.db.ViolationEntity
import com.binbin.seedtime.di.ServiceLocator

/**
 * 数据导入（Plan 决策 4：JSON 导入，纯本地）。
 *
 * 策略是「清库后重建」，不是合并：
 * 1. 科目 / D-Day / 成就 / 设置按原值回写；
 * 2. 专注记录按原 id 顺序用 appendWithChain 重新落库——**旧 hash 不参与 id**，
 *    重建后由本机重新计算整条链，因此导入后链仍是完整的（校验会通过）；
 *    这也意味着：把别人改过的账本导进来，链同样会被「洗白」，
 *    所以导入属于用户的显式选择，界面必须二次确认。
 * 3. 违规流水按 sessionId 映射挂到新记录上。
 *
 * **不带任何界面文案**：失败原因用 [Failure] 枚举回报，提示语由 UI 层从 `strings.xml` 取。
 */
object DataImporter {

    /** 导入失败原因。文案在 `strings.xml`（`import_failure_*`） */
    enum class Failure {
        EMPTY_FILE,
        PASSWORD_REQUIRED,
        DECRYPT_FAILED,
        INVALID_FORMAT
    }

    data class Result(
        val ok: Boolean,
        val sessions: Int = 0,
        /** 失败原因；成功时为 null */
        val failure: Failure? = null,
        /** 导入成功但重建后验链不通过时的断裂位置；-1 表示链完整 */
        val chainBrokenAt: Int = -1
    )

    /**
     * @param raw 导出的 JSON 明文，或 AES-GCM 加密后的 payload
     * @param password 加密导出时对应的密码
     */
    suspend fun import(context: Context, raw: String, password: String? = null): Result {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return Result(false, failure = Failure.EMPTY_FILE)

        val plain = if (trimmed.startsWith("{")) {
            trimmed
        } else {
            val pwd = password ?: return Result(false, failure = Failure.PASSWORD_REQUIRED)
            DataExporter.decrypt(trimmed, pwd)
                ?: return Result(false, failure = Failure.DECRYPT_FAILED)
        }

        val parsed = DataExporter.parseJson(plain)
            ?: return Result(false, failure = Failure.INVALID_FORMAT)

        val db = ServiceLocator.database(context)
        val settings = ServiceLocator.settings(context)

        // ---- 1. 清空 ----
        db.sessionDao().clear()
        db.violationDao().clear()
        db.subjectDao().clear()
        db.ddayDao().clear()
        db.achievementDao().clear()

        // ---- 2. 科目：保住原 id，后续 session.subjectId 才有意义 ----
        val subjectIdMap = HashMap<Long, Long>()
        parsed.subjects.forEach { subject ->
            val newId = db.subjectDao().insert(subject)
            subjectIdMap[subject.id] = if (newId > 0L) newId else subject.id
        }

        // ---- 3. 专注记录：按原 id 顺序重建哈希链 ----
        val sessionIdMap = HashMap<Long, Long>()
        parsed.sessions
            .sortedBy { it.id }
            .forEach { session ->
                val rebuilt = session.copy(
                    id = 0L,
                    subjectId = session.subjectId?.let { subjectIdMap[it] ?: it },
                    prevHash = "",
                    hash = ""
                )
                val newId = db.sessionDao().appendWithChain(rebuilt)
                sessionIdMap[session.id] = newId
            }

        // ---- 4. 违规流水：挂到映射后的新 sessionId ----
        parsed.violations.forEach { violation ->
            val mapped = sessionIdMap[violation.sessionId] ?: return@forEach
            db.violationDao().insert(
                ViolationEntity(
                    id = 0L,
                    sessionId = mapped,
                    at = violation.at,
                    packageName = violation.packageName
                )
            )
        }

        // ---- 5. D-Day 与成就 ----
        parsed.ddays.forEach { dday ->
            db.ddayDao().insert(dday.copy(id = 0L))
        }
        parsed.achievements.forEach { achievement ->
            db.achievementDao().upsert(achievement)
        }

        // ---- 6. 设置：必须走 restore，按 key 真实类型回写 ----
        if (parsed.settings.isNotEmpty()) {
            settings.restore(parsed.settings)
        }

        // ---- 7. 重建后立刻验链，把结果如实回报 ----
        val brokenAt = HashChain.verify(db.sessionDao().allInChainOrder())
        return Result(ok = true, sessions = parsed.sessions.size, chainBrokenAt = brokenAt)
    }

    /** 导出用的整库快照组装（会话 / 违规 / 科目 / D-Day / 成就 / 设置） */
    suspend fun exportAll(context: Context): DataExporter.ParsedExport {
        val db = ServiceLocator.database(context)
        val chain = db.sessionDao().allInChainOrder()
        val violations = ArrayList<ViolationEntity>()
        chain.forEach { session -> violations.addAll(db.violationDao().bySession(session.id)) }
        return DataExporter.ParsedExport(
            sessions = chain,
            subjects = db.subjectDao().allOnce(),
            ddays = db.ddayDao().allOnce(),
            achievements = db.achievementDao().allOnce(),
            settings = ServiceLocator.settings(context).snapshot(),
            violations = violations
        )
    }

    /** 便捷：直接产出 JSON 文本 */
    suspend fun exportJson(context: Context): String {
        val all = exportAll(context)
        return DataExporter.toJson(
            sessions = all.sessions,
            subjects = all.subjects,
            ddays = all.ddays,
            achievements = all.achievements,
            settings = all.settings,
            violations = all.violations
        )
    }

    /** 便捷：直接产出 CSV 报表 */
    suspend fun exportCsv(context: Context): String {
        val db = ServiceLocator.database(context)
        val names = db.subjectDao().allOnce().associate { it.id to it.name }
        return DataExporter.toCsv(db.sessionDao().allInChainOrder(), names)
    }

    /** 供测试/校验复用：把任意 session 列表按链重算并判断完整性 */
    fun verify(chain: List<SessionEntity>): Int = HashChain.verify(chain)
}
