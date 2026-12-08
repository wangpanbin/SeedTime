package com.binbin.seedtime.data.db

import com.binbin.seedtime.data.db.SessionEntity
import java.security.MessageDigest

/**
 * 账本哈希链（Plan 决策 15）。
 *
 * 每条 session 记录含 prevHash 与 hash = SHA256(规范字段串 + prevHash)。
 * 链首 prevHash = GENESIS。App 启动时顺序校验整条链：任一行不匹配即判定账本被改库篡改。
 *
 * 注意：这是「检测」而非「阻止」——本地数据库终究可被有 root 的工具改写。
 * 其价值在于：作弊会留下痕迹，且无法在不重算全链的情况下悄无声息地改一条记录。
 */
object HashChain {

    const val GENESIS = "GENESIS"

    /**
     * 规范字段串。字段顺序固定、只取参与哈希的字段，
     * 保证同一条记录在任何设备、任何时刻算出同一个 hash。
     */
    private fun canonical(session: SessionEntity): String = listOf(
        session.subjectId?.toString() ?: "-",
        session.plannedMinutes.toString(),
        session.startedAt.toString(),
        session.endedAt?.toString() ?: "-",
        session.actualMillis.toString(),
        session.status,
        session.violationCount.toString(),
        session.plannedBreakMinutes.toString()
    ).joinToString("|")

    fun compute(session: SessionEntity): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val payload = canonical(session) + "|" + session.prevHash
        return digest.digest(payload.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    /** 校验整条链，返回第一处断裂的位置（-1 表示完整）。 */
    fun verify(chain: List<SessionEntity>): Int {
        var expectedPrev = GENESIS
        chain.forEachIndexed { index, row ->
            if (row.prevHash != expectedPrev) return index
            if (compute(row) != row.hash) return index
            expectedPrev = row.hash
        }
        return -1
    }

    fun isIntact(chain: List<SessionEntity>): Boolean = verify(chain) == -1
}
