package com.binbin.seedtime.data.db

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 迁移计划护栏。
 *
 * 三条断言挡的是同一件事：数据库版本往上抬的时候，账本不能被静默清空。
 * 覆盖完整——从基础版本到当前版本的每一级都登记了迁移，缺一级就红；
 * 没有破坏性步骤——迁移计划里不允许出现会丢表的语句；
 * 兜底关闭——构建路径上的破坏性回退开关是关的，代码里也没有兜底调用。
 */
class MigrationPlanTest {

    /** 数据库构建源码相对模块目录的位置。 */
    private val buildSourcePath = "src/main/java/com/binbin/seedtime/data/db/SeedTimeDatabase.kt"

    /** Room 导出 schema 的目录名（数据库类全名）。 */
    private val schemaDirPath = "schemas/com.binbin.seedtime.data.db.SeedTimeDatabase"

    /**
     * 当前 schema 版本。
     *
     * Room 的 @Database 注解是 BINARY retention，运行时反射读不到，
     * 所以这里读源码里声明的版本号，再与 Room 自己导出的 schema 文件交叉核对——
     * 版本改了却没导出 schema，同样是问题。
     */
    private val currentVersion: Int
        get() {
            val declared = declaredVersion()
            val exported = exportedSchemaFile(declared)
            assertTrue(
                "Room 没有导出 $declared 版本的 schema：$exported",
                exported.isFile
            )
            return declared
        }

    @Test
    fun `迁移计划覆盖从基础版本到当前版本的每一级`() {
        val missing = MigrationPlan.missingRanges(currentVersion)
        assertTrue(
            "缺少 ${missing.joinToString { it.toString() }} 的迁移：" +
                "版本抬到 $currentVersion 之前，先在 MigrationPlan 里登记对应步骤",
            missing.isEmpty()
        )
    }

    @Test
    fun `计划里不存在破坏性回退项`() {
        val destructive = MigrationPlan.destructiveSteps()
        assertTrue(
            "迁移计划里有破坏性步骤：" +
                destructive.joinToString { "${it.from}→${it.to} ${it.description}" },
            destructive.isEmpty()
        )
    }

    @Test
    fun `构建路径上的破坏性回退开关处于关闭状态`() {
        assertFalse(
            "破坏性回退开关必须保持关闭：缺迁移时数据库要失败，不能重建清空账本",
            MigrationPlan.DESTRUCTIVE_FALLBACK_ENABLED
        )
    }

    @Test
    fun `构建路径不调用破坏性回退`() {
        val source = readBuildSource()
        assertFalse(
            "数据库构建路径里出现了破坏性回退调用，缺迁移时会静默清空账本",
            source.contains("fallbackToDestructiveMigration")
        )
        assertTrue(
            "数据库构建路径没有登记迁移计划里的迁移",
            source.contains("addMigrations")
        )
    }

    @Test
    fun `计划里的每一步只跨一级`() {
        MigrationPlan.steps.forEach { step ->
            assertEquals(
                "迁移步骤 ${step.from}→${step.to} 跨了多级，出问题没法定位到具体哪一级",
                step.from + 1,
                step.to
            )
        }
    }

    @Test
    fun `计划里没有超出当前版本的步骤`() {
        val version = currentVersion
        MigrationPlan.steps.forEach { step ->
            assertTrue(
                "迁移步骤 ${step.from}→${step.to} 超出了当前版本 $version",
                step.to <= version
            )
        }
    }

    @Test
    fun `基础版本与计划起点一致`() {
        assertEquals(
            "迁移计划的起点必须等于基础版本",
            1,
            MigrationPlan.BASE_VERSION
        )
    }

    @Test
    fun `缺少一级迁移时护栏会判为失败`() {
        // 这就是「漏写迁移」的抓取方式：声明一个比现有计划更远的版本，
        // 未登记的那一级必须出现在缺失列表里。
        val missing = MigrationPlan.missingRanges(currentVersion + 1)
        assertEquals(1, missing.size)
        assertEquals(currentVersion, missing.single().from)
        assertEquals(currentVersion + 1, missing.single().to)
        assertFalse(MigrationPlan.coversAllVersions(currentVersion + 1))
    }

    @Test
    fun `真实迁移会把新列与新表加上`() {
        val step = MigrationPlan.steps.first { it.from == 1 && it.to == 2 }
        val statements = step.statements.joinToString("\n")
        // 会话新增的三个列（source / pauseCount / note）必须写进迁移
        assertTrue(statements.contains("ADD COLUMN `source`"))
        assertTrue(statements.contains("ADD COLUMN `pauseCount`"))
        assertTrue(statements.contains("ADD COLUMN `note`"))
        // 五张新表都要建出来
        listOf("projects", "tasks", "subtasks", "inbox_items", "weekly_reviews").forEach { table ->
            assertTrue("迁移里缺少表 $table", statements.contains("CREATE TABLE IF NOT EXISTS `$table`"))
        }
    }

    /** 读数据库构建源码里声明的 schema 版本号。 */
    private fun declaredVersion(): Int {
        val source = readBuildSource()
        val versions = Regex("""version\s*=\s*(\d+)""")
            .findAll(source)
            .map { it.groupValues[1].toInt() }
            .toList()
        assertEquals(
            "数据库构建源码里应当只有一个版本号声明，实际是 $versions",
            1,
            versions.size
        )
        return versions.first()
    }

    /** Room 导出的该版本 schema 文件。 */
    private fun exportedSchemaFile(version: Int): File =
        locateDir(schemaDirPath)
            ?.resolve("$version.json")
            ?: throw AssertionError("找不到 Room 导出的 schema 目录 $schemaDirPath，闸门失效")

    /**
     * 读数据库构建源码。
     *
     * 单元测试的工作目录一般是模块目录（app/），从仓库根跑时可能不是，
     * 所以两种位置都试；找不到就判定闸门失效，不允许悄悄放过。
     */
    private fun readBuildSource(): String {
        val file = locateFile(buildSourcePath)
            ?: throw AssertionError("找不到数据库构建源码 $buildSourcePath，闸门失效")
        return file.readText(Charsets.UTF_8)
    }

    private fun locateFile(relativePath: String): File? = locate(relativePath) { it.isFile }

    private fun locateDir(relativePath: String): File? = locate(relativePath) { it.isDirectory }

    private fun locate(relativePath: String, accept: (File) -> Boolean): File? {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            val candidates = listOf(
                File(dir, relativePath),
                File(dir, "app/$relativePath")
            )
            candidates.firstOrNull(accept)?.let { return it }
            dir = dir.parentFile
        }
        return null
    }
}
