package com.binbin.seedtime

import com.binbin.seedtime.data.db.MigrationPlan
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 结构性护栏：原先写在 AGENTS.md 里、但机器完全能判定的规则，全部落在这里。
 *
 * 每条护栏都配一条反例自检：喂给扫描器一份确定违规的样本，必须被判出来。
 * 少了反例自检，一条写错的正则或一条找不到文件的路径就能让护栏恒真。
 */
class ArchitectureGuardTest {

    // ---- domain 层零 Android 依赖 ----

    @Test
    fun `domain 层不依赖 Android 与 androidx`() {
        val offenders = Guards.androidImports(Repo.sources.filterKeys { it.startsWith("domain/") })
        assertTrue(
            "domain/ 必须保持零 Android 依赖（业务规则要能在 JVM 单测里跑）：" + offenders.joinToString(),
            offenders.isEmpty()
        )
    }

    @Test
    fun `反例自检 - domain 里的 android import 会被判出来`() {
        val offenders = Guards.androidImports(
            mapOf("domain/demo/Demo.kt" to "package demo\n\nimport android.content.Context\n")
        )
        assertTrue("扫描器没有认出 android import，护栏恒真", offenders.isNotEmpty())
    }

    // ---- 禁止模糊 ----

    @Test
    fun `全站没有引入模糊`() {
        val offenders = Guards.blur(Repo.sources)
        assertTrue(
            "minSdk 24 上没有模糊可用，立体感只能靠清透面 + 棱 + 底影：" + offenders.joinToString(),
            offenders.isEmpty()
        )
    }

    @Test
    fun `反例自检 - 模糊调用会被判出来`() {
        val offenders = Guards.blur(
            mapOf(
                "ui/demo/Demo.kt" to "Modifier.blur(8.dp)",
                "ui/demo/Effect.kt" to "val e = RenderEffect.createBlurEffect(1f, 1f, null)"
            )
        )
        assertTrue("扫描器没有认出模糊调用，护栏恒真", offenders.size == 2)
    }

    @Test
    fun `注释里提到模糊不算违规`() {
        val offenders = Guards.blur(
            mapOf("ui/demo/Demo.kt" to "/** 不用 Modifier.blur，minSdk 24 上无效。 */\nval a = 1")
        )
        assertTrue("注释被当成了代码，护栏会误报", offenders.isEmpty())
    }

    // ---- 唯一联网路径 ----

    @Test
    fun `只有检查更新仓库能引网络库`() {
        val sources = Repo.sources
        assertTrue(
            "联网白名单文件不见了（" + Guards.NETWORK_ALLOWLIST + "）：要么它被改名，要么护栏路径写错",
            sources.containsKey(Guards.NETWORK_ALLOWLIST)
        )
        val offenders = Guards.network(sources)
        assertTrue(
            "联网只能发生在 " + Guards.NETWORK_ALLOWLIST + "（一次 GET GitHub Releases API）：" +
                offenders.joinToString(),
            offenders.isEmpty()
        )
    }

    @Test
    fun `反例自检 - 第二条联网路径会被判出来`() {
        val offenders = Guards.network(
            mapOf(
                Guards.NETWORK_ALLOWLIST to "import java.net.URL",
                "data/repo/SyncRepository.kt" to "import okhttp3.OkHttpClient"
            )
        )
        assertTrue(
            "扫描器没有认出第二条联网路径，护栏恒真",
            offenders == listOf("data/repo/SyncRepository.kt")
        )
    }

    // ---- 清单权限 ----

    @Test
    fun `清单没有申请被禁用的权限`() {
        val problems = Guards.manifest(Repo.manifestText)
        assertTrue("清单权限越线：" + problems.joinToString("；"), problems.isEmpty())
    }

    @Test
    fun `反例自检 - 禁用权限与多余 INTERNET 会被判出来`() {
        val problems = Guards.manifest(
            """
            <manifest>
              <uses-permission android:name="android.permission.INTERNET" />
              <uses-permission android:name="android.permission.INTERNET" />
              <uses-permission android:name="android.permission.SYSTEM_ALERT_WINDOW" />
              <uses-permission android:name="android.permission.QUERY_ALL_PACKAGES" />
            </manifest>
            """.trimIndent()
        )
        assertTrue("扫描器没有认出越线权限，护栏恒真", problems.size >= 3)
    }

    // ---- 迁移语句与导出 schema 一致 ----

    @Test
    fun `每一级迁移语句与 Room 导出的 schema 一致`() {
        val problems = MigrationPlan.steps.flatMap { step ->
            Guards.migration(Repo.schema(step.from), Repo.schema(step.to), step.statements)
                .map { problem -> step.from.toString() + "→" + step.to + "：" + problem }
        }
        assertTrue(
            "迁移语句与导出 schema 不一致，装机后会因版本校验失败而崩：" + problems.joinToString("；"),
            problems.isEmpty()
        )
    }

    @Test
    fun `反例自检 - 建表语句写错会被判出来`() {
        val step = MigrationPlan.steps.first { it.from == 1 && it.to == 2 }
        val broken = step.statements.map { sql ->
            if (sql.startsWith("CREATE TABLE IF NOT EXISTS `tasks`")) {
                sql.replace("`title` TEXT NOT NULL", "`title` TEXT")
            } else {
                sql
            }
        }
        val problems = Guards.migration(Repo.schema(1), Repo.schema(2), broken)
        assertTrue("扫描器没有认出写错的建表语句，护栏恒真", problems.isNotEmpty())
    }

    @Test
    fun `反例自检 - 漏掉新增列会被判出来`() {
        val step = MigrationPlan.steps.first { it.from == 1 && it.to == 2 }
        val dropped = step.statements.filterNot { it.contains("ADD COLUMN `note`") }
        val problems = Guards.migration(Repo.schema(1), Repo.schema(2), dropped)
        assertTrue("扫描器没有认出漏掉的列，护栏恒真", problems.isNotEmpty())
    }

    // ---- domain 与 data 不写死界面文案 ----

    @Test
    fun `domain 与 data 没有新增写死的中文文案`() {
        val offenders = Guards.hardcodedText(Repo.sources)
        assertTrue(
            "domain/ 与 data/ 拿不到 stringResource，界面文案必须留在 res/values/strings.xml。" +
                "确需例外就把文件登记进 Guards.TEXT_ALLOWLIST 并写明理由：" + offenders.joinToString(),
            offenders.isEmpty()
        )
    }

    @Test
    fun `反例自检 - 写死的中文文案会被判出来`() {
        val offenders = Guards.hardcodedText(
            mapOf(
                "domain/demo/Demo.kt" to "val label = \"开始专注\"",
                "data/repo/DemoRepository.kt" to "val ok = \"已保存\""
            )
        )
        assertTrue("扫描器没有认出写死的中文文案，护栏恒真", offenders.size == 2)
    }

    // ---- 透彩光只给两块卡 ----

    @Test
    fun `透彩光只出现在首页计时卡与账本主数字卡`() {
        val offenders = Guards.glow(Repo.sources)
        assertTrue(
            "glow = true 只允许首页计时卡与账本主数字卡：" + offenders.joinToString(),
            offenders.isEmpty()
        )
    }

    @Test
    fun `反例自检 - 第三处透彩光会被判出来`() {
        val offenders = Guards.glow(mapOf("ui/settings/SettingsScreen.kt" to "SectionCard(glow = true) {}"))
        assertTrue("扫描器没有认出第三处透彩光，护栏恒真", offenders.isNotEmpty())
    }

    // ---- 依赖坐标统一走版本目录 ----

    @Test
    fun `模块里没有写死的依赖坐标`() {
        val offenders = Guards.inlineCoordinates(Repo.moduleBuildScript)
        assertTrue(
            "依赖必须先在 gradle/libs.versions.toml 声明，模块里只引用 libs.*：" + offenders.joinToString(),
            offenders.isEmpty()
        )
    }

    @Test
    fun `反例自检 - 写死的依赖坐标会被判出来`() {
        val offenders = Guards.inlineCoordinates(
            "dependencies {\n    implementation(\"androidx.core:core-ktx:1.17.0\")\n}"
        )
        assertTrue("扫描器没有认出写死的坐标，护栏恒真", offenders.isNotEmpty())
    }
}

/** 仓库文件定位：单测工作目录可能是模块目录，也可能是仓库根。 */
private object Repo {

    val mainRoot: File = locate("src/main/java/com/binbin/seedtime") { it.isDirectory }
        ?: throw AssertionError("找不到主源码目录，闸门失效")

    val manifestText: String = read(locate("src/main/AndroidManifest.xml") { it.isFile })

    val moduleBuildScript: String = read(
        locate("build.gradle.kts") { it.isFile && it.parentFile?.name == "app" }
    )

    /** 主源码，键是相对主源码根的路径（用 / 分隔）。 */
    val sources: Map<String, String> by lazy {
        mainRoot.walkTopDown()
            .filter { it.isFile && it.extension == "kt" }
            .associate { file ->
                file.relativeTo(mainRoot).invariantSeparatorsPath to file.readText(Charsets.UTF_8)
            }
    }

    private val schemaDir: File =
        locate("schemas/com.binbin.seedtime.data.db.SeedTimeDatabase") { it.isDirectory }
            ?: throw AssertionError("找不到 Room 导出的 schema 目录，闸门失效")

    fun schema(version: Int): Map<String, SchemaTable> {
        val file = schemaDir.resolve(version.toString() + ".json")
        assertTrue("Room 没有导出 " + version + " 版本的 schema：" + file, file.isFile)
        val database = JSONObject(file.readText(Charsets.UTF_8)).getJSONObject("database")
        val entities = database.getJSONArray("entities")
        return buildMap {
            for (i in 0 until entities.length()) {
                val entity = entities.getJSONObject(i)
                val name = entity.getString("tableName")
                val fields = entity.getJSONArray("fields")
                val columns = (0 until fields.length()).map { fields.getJSONObject(it).getString("columnName") }
                val indexArray = entity.optJSONArray("indices")
                val indices = if (indexArray == null) {
                    emptyList()
                } else {
                    (0 until indexArray.length()).map { indexArray.getJSONObject(it).getString("createSql") }
                }
                put(
                    name,
                    SchemaTable(
                        name = name,
                        createSql = entity.getString("createSql").replace(TABLE_PLACEHOLDER, name),
                        indexSqls = indices.map { it.replace(TABLE_PLACEHOLDER, name) },
                        columns = columns
                    )
                )
            }
        }
    }

    private fun read(file: File?): String =
        file?.readText(Charsets.UTF_8) ?: throw AssertionError("找不到清单或模块构建脚本，闸门失效")

    private fun locate(relativePath: String, accept: (File) -> Boolean): File? {
        var dir: File? = File("").absoluteFile
        while (dir != null) {
            listOf(File(dir, relativePath), File(dir, "app/" + relativePath))
                .firstOrNull(accept)
                ?.let { return it }
            dir = dir.parentFile
        }
        return null
    }

    /** Room 导出 schema 里的表名占位符。 */
    private val TABLE_PLACEHOLDER = '$' + "{TABLE_NAME}"
}

/** 一张表在某个 schema 版本里的形状。 */
private data class SchemaTable(
    val name: String,
    val createSql: String,
    val indexSqls: List<String>,
    val columns: List<String>
)

/** 纯函数扫描器：输入源码或清单文本，输出违规列表，测试里可以直接喂反例。 */
private object Guards {

    /** 唯一允许引网络库的文件：检查更新那一次 GET。 */
    const val NETWORK_ALLOWLIST = "data/repo/UpdateRepository.kt"

    /** 允许写死中文的文件，值是理由。新增例外必须写理由，不许默默放过。 */
    val TEXT_ALLOWLIST = mapOf(
        "domain/quote/Quotes.kt" to "励志语语料，不是界面标签",
        "domain/review/WeeklyReviewReport.kt" to "导出的 Markdown 报告格式契约",
        "domain/dday/DdayKind.kt" to "旧中文存储值的兼容别名",
        "domain/stats/SliceColors.kt" to "断言报错文案，不进界面",
        "domain/task/RepeatExpander.kt" to "断言报错文案，不进界面",
        "data/export/DataExporter.kt" to "CSV 表头与状态列是 docs/data-format.md 固定的格式契约",
        "data/repo/SubjectRepository.kt" to "默认科目种子数据",
        "data/db/MigrationPlan.kt" to "迁移步骤描述与断言报错文案",
        "data/db/SeedTimeDatabase.kt" to "断言报错文案，不进界面"
    )

    /** 允许透彩光的两个文件：首页计时卡与账本主数字卡。 */
    val GLOW_ALLOWLIST = setOf("ui/home/HomeScreen.kt", "ui/stats/StatsScreen.kt")

    private val FORBIDDEN_PERMISSIONS = listOf(
        "QUERY_ALL_PACKAGES",
        "SYSTEM_ALERT_WINDOW",
        "REQUEST_INSTALL_PACKAGES"
    )

    private val ANDROID_IMPORT = Regex("""^\s*import\s+(android|androidx|com\.google\.android)\.""", RegexOption.MULTILINE)

    private val BLUR = Regex("""\bblur\s*\(|RenderEffect|BlurEffect|ImageFilter\.Blur""")

    private val NETWORK_IMPORT = Regex(
        """^\s*import\s+(java\.net|javax\.net|okhttp3|retrofit2|io\.ktor|org\.apache\.http|android\.net\.http)\b""",
        RegexOption.MULTILINE
    )

    private val GLOW_ON = Regex("""\bglow\s*=\s*true""")

    private val CJK = Regex("""[\u4e00-\u9fff]""")

    private val INLINE_COORDINATE = Regex(
        """\b(implementation|api|ksp|compileOnly|runtimeOnly|testImplementation|androidTestImplementation|debugImplementation|releaseImplementation)\s*\(\s*["']"""
    )

    private val ADD_COLUMN = Regex("""^ALTER TABLE `(\w+)` ADD COLUMN `(\w+)` (.+)$""")

    fun androidImports(sources: Map<String, String>): List<String> =
        sources.filterValues { ANDROID_IMPORT.containsMatchIn(Scan.of(it).code) }.keys.sorted()

    fun blur(sources: Map<String, String>): List<String> =
        sources.filterValues { BLUR.containsMatchIn(Scan.of(it).code) }.keys.sorted()

    fun network(sources: Map<String, String>): List<String> =
        sources.filter { (path, source) ->
            path != NETWORK_ALLOWLIST && NETWORK_IMPORT.containsMatchIn(Scan.of(source).code)
        }.keys.sorted()

    fun glow(sources: Map<String, String>): List<String> =
        sources.filter { (path, source) ->
            path !in GLOW_ALLOWLIST && GLOW_ON.containsMatchIn(Scan.of(source).code)
        }.keys.sorted()

    fun hardcodedText(sources: Map<String, String>): List<String> =
        sources.filter { (path, source) ->
            (path.startsWith("domain/") || path.startsWith("data/")) &&
                path !in TEXT_ALLOWLIST &&
                Scan.of(source).literals.any { CJK.containsMatchIn(it) }
        }.keys.sorted()

    fun manifest(manifest: String): List<String> {
        val code = manifest.replace(Regex("(?s)<!--.*?-->"), "")
        val problems = mutableListOf<String>()
        FORBIDDEN_PERMISSIONS.forEach { permission ->
            val declared = Regex("uses-permission[^>]*android\\.permission\\." + permission)
            if (declared.containsMatchIn(code)) problems += "申请了禁用的权限 " + permission
        }
        val internet = Regex("<uses-permission[^>]*android\\.permission\\.INTERNET")
            .findAll(code)
            .count()
        if (internet != 1) {
            problems += "INTERNET 应当恰好声明一次（只为检查更新），实际 " + internet + " 次"
        }
        return problems
    }

    fun inlineCoordinates(buildScript: String): List<String> =
        INLINE_COORDINATE.findAll(buildScript).map { it.value.trim() }.toList()

    /** 迁移语句与 schema 的差异清单；空表示一致。 */
    fun migration(
        from: Map<String, SchemaTable>,
        to: Map<String, SchemaTable>,
        statements: List<String>
    ): List<String> {
        val problems = mutableListOf<String>()
        val normalized = statements.map { normalize(it) }
        fun declared(sql: String) = normalized.contains(normalize(sql))

        (to.keys - from.keys).forEach { name ->
            val table = to.getValue(name)
            if (!declared(table.createSql)) problems += "建表语句与 schema 不一致：" + name
            table.indexSqls.forEach { index ->
                if (!declared(index)) problems += "缺少索引语句：" + name + " / " + index
            }
        }

        from.keys.intersect(to.keys).forEach { name ->
            val before = from.getValue(name)
            val after = to.getValue(name)
            after.indexSqls.filterNot { it in before.indexSqls }.forEach { index ->
                if (!declared(index)) problems += "缺少索引语句：" + name + " / " + index
            }
            val added = after.columns - before.columns
            val alters = normalized.mapNotNull { ADD_COLUMN.find(it) }
                .filter { it.groupValues[1] == name }
            added.forEach { column ->
                val alter = alters.firstOrNull { it.groupValues[2] == column }
                if (alter == null) {
                    problems += "schema 新增了列 " + name + "." + column + "，迁移里没有对应的 ADD COLUMN"
                } else if (alter.groupValues[3].contains("NOT NULL", ignoreCase = true) &&
                    !alter.groupValues[3].contains("DEFAULT", ignoreCase = true)
                ) {
                    problems += "列 " + name + "." + column + " 声明 NOT NULL 却没有 DEFAULT，老行补不上"
                }
            }
            alters.forEach { alter ->
                val column = alter.groupValues[2]
                if (column !in after.columns) {
                    problems += "迁移给 " + name + " 加了 schema 里不存在的列 " + column
                }
            }
        }
        return problems
    }

    private fun normalize(sql: String) = sql.trim().replace(Regex("\\s+"), " ")
}

/** 去掉注释后的代码，以及其中的字符串字面量。 */
private class Scan(val code: String, val literals: List<String>) {

    companion object {
        fun of(source: String): Scan {
            val code = StringBuilder()
            val literals = mutableListOf<String>()
            var i = 0
            while (i < source.length) {
                when {
                    source.startsWith("/*", i) -> {
                        val end = source.indexOf("*/", i + 2)
                        i = if (end < 0) source.length else end + 2
                    }
                    source.startsWith("//", i) -> {
                        val end = source.indexOf('\n', i)
                        i = if (end < 0) source.length else end
                    }
                    source.startsWith(TRIPLE_QUOTE, i) -> {
                        val end = source.indexOf(TRIPLE_QUOTE, i + 3)
                        val stop = if (end < 0) source.length else end + 3
                        val raw = source.substring(i, stop)
                        code.append(raw).append('\n')
                        literals += raw
                        i = stop
                    }
                    source[i] == '"' -> {
                        val literal = readQuoted(source, i, '"')
                        code.append(literal)
                        literals += literal
                        i += literal.length
                    }
                    source[i] == '\'' -> {
                        val literal = readQuoted(source, i, '\'')
                        code.append(literal)
                        i += literal.length
                    }
                    else -> {
                        code.append(source[i])
                        i++
                    }
                }
            }
            return Scan(code.toString(), literals)
        }

        private const val TRIPLE_QUOTE = "\"\"\""

        private fun readQuoted(source: String, start: Int, quote: Char): String {
            val sb = StringBuilder().append(quote)
            var j = start + 1
            while (j < source.length) {
                val c = source[j]
                sb.append(c)
                if (c == '\\' && j + 1 < source.length) {
                    sb.append(source[j + 1])
                    j += 2
                    continue
                }
                if (c == quote || c == '\n') {
                    j++
                    break
                }
                j++
            }
            return sb.toString()
        }
    }
}
