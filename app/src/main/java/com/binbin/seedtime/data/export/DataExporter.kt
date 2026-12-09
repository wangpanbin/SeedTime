package com.binbin.seedtime.data.export

import com.binbin.seedtime.data.db.AchievementEntity
import com.binbin.seedtime.data.db.DdayEntity
import com.binbin.seedtime.data.db.InboxItemEntity
import com.binbin.seedtime.data.db.ProjectEntity
import com.binbin.seedtime.data.db.SessionEntity
import com.binbin.seedtime.data.db.SubjectEntity
import com.binbin.seedtime.data.db.SubtaskEntity
import com.binbin.seedtime.data.db.TaskEntity
import com.binbin.seedtime.data.db.ViolationEntity
import com.binbin.seedtime.data.db.WeeklyReviewEntity
import com.binbin.seedtime.domain.task.ProjectStatus
import com.binbin.seedtime.domain.task.RepeatRule
import com.binbin.seedtime.domain.task.TaskStatus
import com.binbin.seedtime.util.Pbkdf2
import org.json.JSONArray
import org.json.JSONObject
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * 数据导出（Plan 决策 4：JSON 为主 + CSV 报表，加密可选）。
 *
 * 零网络权限——导出文件由用户自己保管，App 不上传任何数据。
 *
 * JSON 里含完整哈希链，导入时先验链，链断裂会提示用户。
 */
object DataExporter {

    /**
     * 导出格式版本。
     * v1：会话 / 科目 / D-Day / 成就 / 设置 / 违规流水。
     * v2：新增项目 / 任务 / 子任务 / 收集箱 / 每周回顾五个数组，会话新增 source / pauseCount / note。
     * 导入端同时接受 v1 与 v2（旧文件缺的数组按空处理）。
     */
    const val FORMAT_VERSION = 2

    private const val ALGORITHM = "AES/GCM/NoPadding"
    private const val KEY_LENGTH = 256
    private const val IV_LENGTH = 12
    private const val TAG_BITS = 128

    /** 导出全部数据为 JSON（含哈希链与违规流水） */
    fun toJson(
        sessions: List<SessionEntity>,
        subjects: List<SubjectEntity>,
        ddays: List<DdayEntity>,
        achievements: List<AchievementEntity>,
        settings: Map<String, String>,
        violations: List<ViolationEntity> = emptyList(),
        projects: List<ProjectEntity> = emptyList(),
        tasks: List<TaskEntity> = emptyList(),
        subtasks: List<SubtaskEntity> = emptyList(),
        inboxItems: List<InboxItemEntity> = emptyList(),
        weeklyReviews: List<WeeklyReviewEntity> = emptyList()
    ): String {
        val root = JSONObject()
        root.put("format", "seedtime-export")
        root.put("version", FORMAT_VERSION)
        root.put("exportedAt", System.currentTimeMillis())

        root.put("sessions", JSONArray().apply {
            sessions.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("subjectId", s.subjectId ?: JSONObject.NULL)
                    put("plannedMinutes", s.plannedMinutes)
                    put("startedAt", s.startedAt)
                    put("endedAt", s.endedAt ?: JSONObject.NULL)
                    put("actualMillis", s.actualMillis)
                    put("status", s.status)
                    put("violationCount", s.violationCount)
                    put("plannedBreakMinutes", s.plannedBreakMinutes)
                    put("prevHash", s.prevHash)
                    put("hash", s.hash)
                    put("source", s.source)
                    put("pauseCount", s.pauseCount)
                    put("note", s.note ?: JSONObject.NULL)
                })
            }
        })

        root.put("subjects", JSONArray().apply {
            subjects.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("name", s.name)
                    put("colorHex", s.colorHex)
                    put("builtin", s.builtin)
                    put("sortOrder", s.sortOrder)
                })
            }
        })

        root.put("ddays", JSONArray().apply {
            ddays.forEach { d ->
                put(JSONObject().apply {
                    put("id", d.id)
                    put("title", d.title)
                    put("date", d.date)
                    put("kind", d.kind)
                    put("createdAt", d.createdAt)
                })
            }
        })

        root.put("achievements", JSONArray().apply {
            achievements.forEach { a ->
                put(JSONObject().apply {
                    put("code", a.code)
                    put("unlockedAt", a.unlockedAt ?: JSONObject.NULL)
                    put("progress", a.progress)
                    put("target", a.target)
                })
            }
        })

        root.put("settings", JSONObject().apply {
            settings.forEach { (k, v) -> put(k, v) }
        })

        // 违规流水：不带它会丢「切出白名单」的历史，导出就不是无损恢复
        root.put("violations", JSONArray().apply {
            violations.forEach { v ->
                put(JSONObject().apply {
                    put("id", v.id)
                    put("sessionId", v.sessionId)
                    put("at", v.at)
                    put("packageName", v.packageName)
                })
            }
        })

        // ---- v2 新增的五个数组 ----
        root.put("projects", JSONArray().apply {
            projects.forEach { p ->
                put(JSONObject().apply {
                    put("id", p.id)
                    put("name", p.name)
                    put("note", p.note)
                    put("status", p.status)
                    put("createdAt", p.createdAt)
                    put("completedAt", p.completedAt ?: JSONObject.NULL)
                    put("sortOrder", p.sortOrder)
                })
            }
        })

        root.put("tasks", JSONArray().apply {
            tasks.forEach { t ->
                put(JSONObject().apply {
                    put("id", t.id)
                    put("title", t.title)
                    put("note", t.note)
                    put("projectId", t.projectId ?: JSONObject.NULL)
                    put("subjectId", t.subjectId ?: JSONObject.NULL)
                    put("status", t.status)
                    put("plannedPomodoros", t.plannedPomodoros)
                    put("dueAt", t.dueAt ?: JSONObject.NULL)
                    put("repeatRule", t.repeatRule)
                    put("isTemplate", t.isTemplate)
                    put("templateId", t.templateId ?: JSONObject.NULL)
                    put("instanceDay", t.instanceDay ?: JSONObject.NULL)
                    put("createdAt", t.createdAt)
                    put("completedAt", t.completedAt ?: JSONObject.NULL)
                    put("sortOrder", t.sortOrder)
                })
            }
        })

        root.put("subtasks", JSONArray().apply {
            subtasks.forEach { s ->
                put(JSONObject().apply {
                    put("id", s.id)
                    put("taskId", s.taskId)
                    put("title", s.title)
                    put("done", s.done)
                    put("createdAt", s.createdAt)
                    put("completedAt", s.completedAt ?: JSONObject.NULL)
                    put("sortOrder", s.sortOrder)
                })
            }
        })

        root.put("inboxItems", JSONArray().apply {
            inboxItems.forEach { i ->
                put(JSONObject().apply {
                    put("id", i.id)
                    put("title", i.title)
                    put("createdAt", i.createdAt)
                })
            }
        })

        root.put("weeklyReviews", JSONArray().apply {
            weeklyReviews.forEach { r ->
                put(JSONObject().apply {
                    put("id", r.id)
                    put("weekStart", r.weekStart)
                    put("wins", r.wins)
                    put("blockers", r.blockers)
                    put("nextSteps", r.nextSteps)
                    put("note", r.note)
                    put("createdAt", r.createdAt)
                })
            }
        })

        return root.toString(2)
    }

    /** 解析导出的 JSON。格式不符返回 null。版本 1 的文件与版本 2 都接受。 */
    fun parseJson(raw: String): ParsedExport? {
        return try {
            val root = JSONObject(raw)
            if (root.optString("format") != "seedtime-export") return null
            ParsedExport(
                sessions = root.optJSONArray("sessions").toSessions(),
                subjects = root.optJSONArray("subjects").toSubjects(),
                ddays = root.optJSONArray("ddays").toDdays(),
                achievements = root.optJSONArray("achievements").toAchievements(),
                settings = root.optJSONObject("settings").toSettings(),
                violations = root.optJSONArray("violations").toViolations(),
                projects = root.optJSONArray("projects").toProjects(),
                tasks = root.optJSONArray("tasks").toTasks(),
                subtasks = root.optJSONArray("subtasks").toSubtasks(),
                inboxItems = root.optJSONArray("inboxItems").toInboxItems(),
                weeklyReviews = root.optJSONArray("weeklyReviews").toWeeklyReviews()
            )
        } catch (e: Exception) {
            null
        }
    }

    data class ParsedExport(
        val sessions: List<SessionEntity>,
        val subjects: List<SubjectEntity>,
        val ddays: List<DdayEntity>,
        val achievements: List<AchievementEntity>,
        val settings: Map<String, String>,
        val violations: List<ViolationEntity> = emptyList(),
        val projects: List<ProjectEntity> = emptyList(),
        val tasks: List<TaskEntity> = emptyList(),
        val subtasks: List<SubtaskEntity> = emptyList(),
        val inboxItems: List<InboxItemEntity> = emptyList(),
        val weeklyReviews: List<WeeklyReviewEntity> = emptyList()
    )

    /** 统计报表 CSV：每行一条专注记录，便于导 Excel 看曲线 */
    fun toCsv(sessions: List<SessionEntity>, subjectNames: Map<Long, String>): String {
        val sb = StringBuilder()
        sb.append("日期,科目,计划分钟,实际分钟,状态,违规次数,来源\n")
        sessions.forEach { s ->
            val date = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINA)
                .format(java.util.Date(s.startedAt))
            val name = s.subjectId?.let { subjectNames[it] } ?: "未分类"
            sb.append(csvEscape(date)).append(",")
            sb.append(csvEscape(name)).append(",")
            sb.append(s.plannedMinutes).append(",")
            sb.append(s.actualMillis / 60000).append(",")
            sb.append(csvEscape(statusLabel(s.status))).append(",")
            sb.append(s.violationCount).append(",")
            sb.append(csvEscape(sourceLabel(s.source))).append("\n")
        }
        return sb.toString()
    }

    private fun sourceLabel(source: String): String = when (source) {
        SessionEntity.SOURCE_BACKFILL -> "补录"
        else -> "实时"
    }

    private fun statusLabel(status: String): String = when (status) {
        "COMPLETED" -> "已完成"
        "ABORTED" -> "已作废"
        else -> status
    }

    private fun csvEscape(value: String): String =
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            "\"" + value.replace("\"", "\"\"") + "\""
        } else value

    // ---- 可选加密：AES-GCM，密码派生同 PinHasher ----

    /** 加密导出内容。返回可直接落盘的自包含格式（salt+iv+cipher 的 base64）。 */
    fun encrypt(plain: String, password: String): String {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        val iv = ByteArray(IV_LENGTH).also { SecureRandom().nextBytes(it) }
        val key = deriveKey(password, salt)
        val cipher = Cipher.getInstance(ALGORITHM)
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
        val cipherText = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        return listOf(
            Pbkdf2.toHex(salt),
            Pbkdf2.toHex(iv),
            Pbkdf2.toHex(cipherText)
        ).joinToString(":")
    }

    /** 解密。密码错误或数据损坏返回 null。 */
    fun decrypt(payload: String, password: String): String? {
        return try {
            val parts = payload.split(":")
            if (parts.size != 3) return null
            val salt = hexToBytes(parts[0])
            val iv = hexToBytes(parts[1])
            val cipherText = hexToBytes(parts[2])
            val key = deriveKey(password, salt)
            val cipher = Cipher.getInstance(ALGORITHM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_BITS, iv))
            String(cipher.doFinal(cipherText), Charsets.UTF_8)
        } catch (e: Exception) {
            null
        }
    }

    private fun deriveKey(password: String, salt: ByteArray): SecretKeySpec {
        val key = Pbkdf2.derive(password, salt, keyLengthBytes = KEY_LENGTH / 8)
        return SecretKeySpec(key, "AES")
    }

    private fun hexToBytes(hex: String): ByteArray = Pbkdf2.hexToBytes(hex)

    // ---- JSON 数组解析辅助 ----

    private fun JSONArray?.toSessions(): List<SessionEntity> {
        if (this == null) return emptyList()
        val out = ArrayList<SessionEntity>(length())
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            out.add(
                SessionEntity(
                    id = o.optLong("id"),
                    subjectId = if (o.isNull("subjectId")) null else o.optLong("subjectId"),
                    plannedMinutes = o.optInt("plannedMinutes"),
                    startedAt = o.optLong("startedAt"),
                    endedAt = if (o.isNull("endedAt")) null else o.optLong("endedAt"),
                    actualMillis = o.optLong("actualMillis"),
                    status = o.optString("status", "COMPLETED"),
                    violationCount = o.optInt("violationCount"),
                    plannedBreakMinutes = o.optInt("plannedBreakMinutes"),
                    prevHash = o.optString("prevHash"),
                    hash = o.optString("hash"),
                    // v1 文件没有这几个字段：缺 source 按实时、缺其余按默认值
                    source = o.optString("source").takeIf { it.isNotEmpty() }
                        ?: SessionEntity.SOURCE_LIVE,
                    pauseCount = o.optInt("pauseCount"),
                    note = if (o.isNull("note")) null else o.optString("note").takeIf { it.isNotEmpty() }
                )
            )
        }
        return out
    }

    private fun JSONArray?.toSubjects(): List<SubjectEntity> {
        if (this == null) return emptyList()
        val out = ArrayList<SubjectEntity>(length())
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            out.add(
                SubjectEntity(
                    id = o.optLong("id"),
                    name = o.optString("name"),
                    colorHex = o.optString("colorHex"),
                    builtin = o.optBoolean("builtin"),
                    sortOrder = o.optInt("sortOrder")
                )
            )
        }
        return out
    }

    private fun JSONArray?.toDdays(): List<DdayEntity> {
        if (this == null) return emptyList()
        val out = ArrayList<DdayEntity>(length())
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            out.add(
                DdayEntity(
                    id = o.optLong("id"),
                    title = o.optString("title"),
                    date = o.optLong("date"),
                    kind = o.optString("kind"),
                    createdAt = o.optLong("createdAt")
                )
            )
        }
        return out
    }

    private fun JSONArray?.toAchievements(): List<AchievementEntity> {
        if (this == null) return emptyList()
        val out = ArrayList<AchievementEntity>(length())
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            out.add(
                AchievementEntity(
                    code = o.optString("code"),
                    unlockedAt = if (o.isNull("unlockedAt")) null else o.optLong("unlockedAt"),
                    progress = o.optInt("progress"),
                    target = o.optInt("target", 1)
                )
            )
        }
        return out
    }

    private fun JSONArray?.toViolations(): List<ViolationEntity> {
        if (this == null) return emptyList()
        val out = ArrayList<ViolationEntity>(length())
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            out.add(
                ViolationEntity(
                    id = o.optLong("id"),
                    sessionId = o.optLong("sessionId"),
                    at = o.optLong("at"),
                    packageName = o.optString("packageName")
                )
            )
        }
        return out
    }

    private fun JSONObject?.toSettings(): Map<String, String> {
        if (this == null) return emptyMap()
        val out = HashMap<String, String>()
        keys().forEach { key -> out[key] = optString(key) }
        return out
    }

    // ---- v2 新增数组的解析（v1 文件里没有这些数组，按空处理） ----

    private fun JSONArray?.toProjects(): List<ProjectEntity> {
        if (this == null) return emptyList()
        val out = ArrayList<ProjectEntity>(length())
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            out.add(
                ProjectEntity(
                    id = o.optLong("id"),
                    name = o.optString("name"),
                    note = o.optString("note"),
                    status = o.optString("status", ProjectStatus.ACTIVE.key),
                    createdAt = o.optLong("createdAt"),
                    completedAt = if (o.isNull("completedAt")) null else o.optLong("completedAt"),
                    sortOrder = o.optInt("sortOrder")
                )
            )
        }
        return out
    }

    private fun JSONArray?.toTasks(): List<TaskEntity> {
        if (this == null) return emptyList()
        val out = ArrayList<TaskEntity>(length())
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            out.add(
                TaskEntity(
                    id = o.optLong("id"),
                    title = o.optString("title"),
                    note = o.optString("note"),
                    projectId = if (o.isNull("projectId")) null else o.optLong("projectId"),
                    subjectId = if (o.isNull("subjectId")) null else o.optLong("subjectId"),
                    status = o.optString("status", TaskStatus.OPEN.key),
                    plannedPomodoros = o.optInt("plannedPomodoros", 1),
                    dueAt = if (o.isNull("dueAt")) null else o.optLong("dueAt"),
                    repeatRule = o.optString("repeatRule", RepeatRule.NONE.key),
                    isTemplate = o.optBoolean("isTemplate"),
                    templateId = if (o.isNull("templateId")) null else o.optLong("templateId"),
                    instanceDay = if (o.isNull("instanceDay")) null else o.optLong("instanceDay"),
                    createdAt = o.optLong("createdAt"),
                    completedAt = if (o.isNull("completedAt")) null else o.optLong("completedAt"),
                    sortOrder = o.optInt("sortOrder")
                )
            )
        }
        return out
    }

    private fun JSONArray?.toSubtasks(): List<SubtaskEntity> {
        if (this == null) return emptyList()
        val out = ArrayList<SubtaskEntity>(length())
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            out.add(
                SubtaskEntity(
                    id = o.optLong("id"),
                    taskId = o.optLong("taskId"),
                    title = o.optString("title"),
                    done = o.optBoolean("done"),
                    createdAt = o.optLong("createdAt"),
                    completedAt = if (o.isNull("completedAt")) null else o.optLong("completedAt"),
                    sortOrder = o.optInt("sortOrder")
                )
            )
        }
        return out
    }

    private fun JSONArray?.toInboxItems(): List<InboxItemEntity> {
        if (this == null) return emptyList()
        val out = ArrayList<InboxItemEntity>(length())
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            out.add(
                InboxItemEntity(
                    id = o.optLong("id"),
                    title = o.optString("title"),
                    createdAt = o.optLong("createdAt")
                )
            )
        }
        return out
    }

    private fun JSONArray?.toWeeklyReviews(): List<WeeklyReviewEntity> {
        if (this == null) return emptyList()
        val out = ArrayList<WeeklyReviewEntity>(length())
        for (i in 0 until length()) {
            val o = optJSONObject(i) ?: continue
            out.add(
                WeeklyReviewEntity(
                    id = o.optLong("id"),
                    weekStart = o.optLong("weekStart"),
                    wins = o.optString("wins"),
                    blockers = o.optString("blockers"),
                    nextSteps = o.optString("nextSteps"),
                    note = o.optString("note"),
                    createdAt = o.optLong("createdAt")
                )
            )
        }
        return out
    }
}