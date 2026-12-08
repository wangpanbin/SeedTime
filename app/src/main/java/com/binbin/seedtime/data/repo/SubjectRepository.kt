package com.binbin.seedtime.data.repo

import com.binbin.seedtime.data.db.SubjectDao
import com.binbin.seedtime.data.db.SubjectEntity
import kotlinx.coroutines.flow.Flow

/** 科目仓库。首次启动预置考研常见科目。 */
class SubjectRepository(private val dao: SubjectDao) {

    val subjects: Flow<List<SubjectEntity>> = dao.all()

    suspend fun allOnce(): List<SubjectEntity> = dao.allOnce()

    suspend fun ensureBuiltins() {
        val existing = dao.allOnce().map { it.name }.toSet()
        BUILT_INS.forEachIndexed { index, (name, color) ->
            if (name !in existing) {
                dao.insert(
                    SubjectEntity(
                        name = name,
                        colorHex = color,
                        builtin = true,
                        sortOrder = index
                    )
                )
            }
        }
    }

    suspend fun add(name: String, colorHex: String): Long =
        dao.insert(SubjectEntity(name = name, colorHex = colorHex, builtin = false, sortOrder = 99))

    suspend fun update(subject: SubjectEntity) = dao.update(subject)

    suspend fun delete(id: Long) = dao.delete(id)

    suspend fun clear() = dao.clear()

    companion object {
        /** 预置科目（Plan 默认项：数学 / 英语 / 政治 / 专业课） */
        val BUILT_INS = listOf(
            "数学" to "#3FBF7F",
            "英语" to "#5B9BD5",
            "政治" to "#E0A93B",
            "专业课" to "#B07CCF"
        )
    }
}