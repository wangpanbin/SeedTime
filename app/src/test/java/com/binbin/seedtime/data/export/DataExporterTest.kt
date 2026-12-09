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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 导出 / 导入往返（无 Android 依赖：只测纯 JSON 层）。
 *
 * 依赖 testImplementation("org.json:json")——JVM 单测里 org.json 默认只是
 * android.jar 的空壳，不引真实实现这组用例根本跑不起来。
 */
class DataExporterTest {

    private fun session(id: Long, subjectId: Long? = 1L, actualMillis: Long = 25 * 60_000L) =
        SessionEntity(
            id = id,
            subjectId = subjectId,
            plannedMinutes = 25,
            startedAt = 1_700_000_000_000L + id * 1000,
            endedAt = 1_700_000_000_000L + id * 1000 + actualMillis,
            actualMillis = actualMillis,
            status = "COMPLETED",
            violationCount = 1,
            plannedBreakMinutes = 5,
            prevHash = "GENESIS",
            hash = "deadbeef$id"
        )

    private val subjects = listOf(
        SubjectEntity(id = 1L, name = "数学", colorHex = "#3FBF7F", builtin = true, sortOrder = 0)
    )

    private val ddays = listOf(
        DdayEntity(id = 1L, title = "考研初试", date = 1_800_000_000_000L, kind = "考研", createdAt = 1L)
    )

    private val achievements = listOf(
        AchievementEntity(code = "streak_7", unlockedAt = 1_700_000_000_000L, progress = 7, target = 7)
    )

    private val violations = listOf(
        ViolationEntity(id = 1L, sessionId = 1L, at = 1_700_000_100_000L, packageName = "com.tencent.mm")
    )

    @Test
    fun `导出再解析字段一致`() {
        val json = DataExporter.toJson(
            sessions = listOf(session(1L), session(2L)),
            subjects = subjects,
            ddays = ddays,
            achievements = achievements,
            settings = mapOf("focus_minutes" to "30", "lock_enabled" to "true"),
            violations = violations
        )

        val parsed = DataExporter.parseJson(json)
        assertNotNull(parsed)
        requireNotNull(parsed)

        assertEquals(2, parsed.sessions.size)
        assertEquals(1L, parsed.sessions[0].id)
        assertEquals("COMPLETED", parsed.sessions[0].status)
        assertEquals(1, parsed.sessions[0].violationCount)
        assertEquals("deadbeef1", parsed.sessions[0].hash)

        assertEquals("数学", parsed.subjects.single().name)
        assertEquals("考研", parsed.ddays.single().kind)
        assertEquals("streak_7", parsed.achievements.single().code)

        // 违规流水必须一起导出，否则导入会丢「切出白名单」的历史
        assertEquals(1, parsed.violations.size)
        assertEquals("com.tencent.mm", parsed.violations.single().packageName)
        assertEquals(1L, parsed.violations.single().sessionId)

        assertEquals("30", parsed.settings["focus_minutes"])
        assertEquals("true", parsed.settings["lock_enabled"])
    }

    @Test
    fun `未分类科目的 subjectId 往返后仍为 null`() {
        val json = DataExporter.toJson(
            sessions = listOf(session(1L, subjectId = null)),
            subjects = subjects,
            ddays = emptyList(),
            achievements = emptyList(),
            settings = emptyMap()
        )
        val parsed = DataExporter.parseJson(json)
        assertNotNull(parsed)
        assertNull(requireNotNull(parsed).sessions.single().subjectId)
    }

    @Test
    fun `旧版本文件没有 violations 字段也能读`() {
        val json = DataExporter.toJson(
            sessions = listOf(session(1L)),
            subjects = subjects,
            ddays = emptyList(),
            achievements = emptyList(),
            settings = emptyMap()
        ).replace("\"violations\": []", "\"legacy\": true")

        val parsed = DataExporter.parseJson(json)
        assertNotNull(parsed)
        assertTrue(requireNotNull(parsed).violations.isEmpty())
    }

    @Test
    fun `格式不对返回 null`() {
        assertNull(DataExporter.parseJson("{}"))
        assertNull(DataExporter.parseJson("not json at all"))
        assertNull(DataExporter.parseJson("{\"format\":\"something-else\"}"))
    }

    @Test
    fun `CSV 表头与行数正确`() {
        val csv = DataExporter.toCsv(
            sessions = listOf(session(1L), session(2L)),
            subjectNames = mapOf(1L to "数学")
        )
        val lines = csv.trim().lines()
        assertEquals(3, lines.size)
        assertTrue(lines[0].startsWith("日期,科目"))
        assertTrue(lines[1].contains("数学"))
    }

    @Test
    fun `CSV 里的逗号会被转义`() {
        val weird = listOf(
            SubjectEntity(id = 1L, name = "数学,政治", colorHex = "#000000", builtin = false, sortOrder = 1)
        )
        val csv = DataExporter.toCsv(
            sessions = listOf(session(1L)),
            subjectNames = weird.associate { it.id to it.name }
        )
        assertTrue(csv.contains("\"数学,政治\""))
    }

    @Test
    fun `空库导出也能解析`() {
        val json = DataExporter.toJson(
            sessions = emptyList(),
            subjects = emptyList(),
            ddays = emptyList(),
            achievements = emptyList(),
            settings = emptyMap()
        )
        val parsed = DataExporter.parseJson(json)
        assertNotNull(parsed)
        requireNotNull(parsed)
        assertTrue(parsed.sessions.isEmpty())
        assertTrue(parsed.settings.isEmpty())
    }

    // ---- v2：新数组、source 字段、版本兼容 ----

    @Test
    fun `v2 格式版本号与新增五个数组往返`() {
        val json = DataExporter.toJson(
            sessions = listOf(session(1L).copy(source = SessionEntity.SOURCE_BACKFILL, pauseCount = 2)),
            subjects = subjects,
            ddays = emptyList(),
            achievements = emptyList(),
            settings = emptyMap(),
            projects = listOf(
                ProjectEntity(id = 3L, name = "毕业论文", status = "ACTIVE", createdAt = 1_700_000_000_000L)
            ),
            tasks = listOf(
                TaskEntity(
                    id = 5L,
                    title = "写第三章",
                    projectId = 3L,
                    subjectId = 1L,
                    plannedPomodoros = 3,
                    repeatRule = "DAILY",
                    isTemplate = true,
                    createdAt = 1_700_000_000_000L
                )
            ),
            subtasks = listOf(
                SubtaskEntity(id = 9L, taskId = 5L, title = "列提纲", done = true, createdAt = 2L)
            ),
            inboxItems = listOf(InboxItemEntity(id = 11L, title = "买笔记本", createdAt = 3L)),
            weeklyReviews = listOf(
                WeeklyReviewEntity(id = 13L, weekStart = 1_700_000_000_000L, wins = "推进了", createdAt = 4L)
            )
        )

        assertTrue(json.contains("\"version\": 2"))
        val parsed = DataExporter.parseJson(json)
        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals(SessionEntity.SOURCE_BACKFILL, parsed.sessions.single().source)
        assertEquals(2, parsed.sessions.single().pauseCount)
        assertEquals("毕业论文", parsed.projects.single().name)
        assertEquals(3, parsed.tasks.single().plannedPomodoros)
        assertEquals("DAILY", parsed.tasks.single().repeatRule)
        assertTrue(parsed.tasks.single().isTemplate)
        assertEquals("列提纲", parsed.subtasks.single().title)
        assertEquals("买笔记本", parsed.inboxItems.single().title)
        assertEquals("推进了", parsed.weeklyReviews.single().wins)
    }

    @Test
    fun `v1 旧文件缺 source 时按实时处理`() {
        val json = DataExporter.toJson(
            sessions = listOf(session(1L)),
            subjects = emptyList(),
            ddays = emptyList(),
            achievements = emptyList(),
            settings = emptyMap()
        )
            .replace("\"version\": 2", "\"version\": 1")
            .replace(",\n      \"source\": \"LIVE\"", "")
            .replace("\"pauseCount\": 0, \"note\": null", "\"note\": null")

        val parsed = DataExporter.parseJson(json)
        assertNotNull(parsed)
        requireNotNull(parsed)
        assertEquals(SessionEntity.SOURCE_LIVE, parsed.sessions.single().source)
        assertTrue(parsed.tasks.isEmpty())
        assertTrue(parsed.weeklyReviews.isEmpty())
    }

    @Test
    fun `CSV 新增来源列`() {
        val csv = DataExporter.toCsv(
            sessions = listOf(
                session(1L),
                session(2L).copy(source = SessionEntity.SOURCE_BACKFILL)
            ),
            subjectNames = mapOf(1L to "数学")
        )
        val lines = csv.trim().lines()
        assertTrue(lines[0].contains("来源"))
        assertTrue(lines[1].contains("实时"))
        assertTrue(lines[2].contains("补录"))
    }
}
