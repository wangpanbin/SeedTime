package com.binbin.seedtime

import com.binbin.seedtime.data.db.MigrationPlan
import org.json.JSONObject
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 结构性护栏：原先写在 AGENTS.md 里、但机器完全能判定的规则，全部落在这里。
 *
 * 每条判定分支都配一条反例自检：喂给扫描器一份确定违规的样本，必须被判出来。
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
                offenders.joinToString() + "。import、全限定名、WebView、连接调用都在检查范围内",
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

    @Test
    fun `反例自检 - 不写 import 的联网写法会被判出来`() {
        val offenders = Guards.network(
            mapOf(
                Guards.NETWORK_ALLOWLIST to "import java.net.URL",
                "data/repo/SyncRepository.kt" to "val c = java.net.URL(\"https://example.com\").openConnection()",
                "ui/settings/SettingsScreen.kt" to "webView.loadUrl(\"https://example.com\")"
            )
        )
        assertTrue(
            "扫描器只认 import 行，绕开 import 的联网写法被判漏了，护栏恒真",
            offenders == listOf("data/repo/SyncRepository.kt", "ui/settings/SettingsScreen.kt")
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

    @Test
    fun `反例自检 - 缺少索引语句会被判出来`() {
        val step = MigrationPlan.steps.first { it.from == 1 && it.to == 2 }
        val dropped = step.statements.filterNot { it.contains("index_tasks_projectId") }
        val problems = Guards.migration(Repo.schema(1), Repo.schema(2), dropped)
        assertTrue("扫描器没有认出缺少的索引语句，护栏恒真", problems.isNotEmpty())
    }

    @Test
    fun `反例自检 - ADD COLUMN 的列定义与 schema 不一致会被判出来`() {
        val step = MigrationPlan.steps.first { it.from == 1 && it.to == 2 }
        val broken = step.statements.map { sql ->
            if (sql.contains("ADD COLUMN `source`")) sql.replace("NOT NULL DEFAULT 'LIVE'", "NOT NULL") else sql
        }
        val problems = Guards.migration(Repo.schema(1), Repo.schema(2), broken)
        assertTrue("扫描器没有认出列定义漂移（NOT NULL 却没有 DEFAULT），护栏恒真", problems.isNotEmpty())
    }

    @Test
    fun `反例自检 - 迁移加了 schema 里不存在的列会被判出来`() {
        val step = MigrationPlan.steps.first { it.from == 1 && it.to == 2 }
        val extra = step.statements + "ALTER TABLE `sessions` ADD COLUMN `ghost` TEXT"
        val problems = Guards.migration(Repo.schema(1), Repo.schema(2), extra)
        assertTrue("扫描器没有认出 schema 里不存在的列，护栏恒真", problems.isNotEmpty())
    }

    @Test
    fun `反例自检 - 已有列定义漂移却没有重建表会被判出来`() {
        val step = MigrationPlan.steps.first { it.from == 1 && it.to == 2 }
        val problems = Guards.migration(Repo.schema(1), driftedSchema(), step.statements)
        assertTrue("扫描器没有认出已有列的类型漂移（SQLite 只能重建表），护栏恒真", problems.isNotEmpty())
    }

    @Test
    fun `反例自检 - 重建表的建表语句写错会被判出来`() {
        val step = MigrationPlan.steps.first { it.from == 1 && it.to == 2 }
        val broken = step.statements +
            "CREATE TABLE IF NOT EXISTS `sessions` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL)"
        val problems = Guards.migration(Repo.schema(1), driftedSchema(), broken)
        assertTrue("重建表的建表语句不在校验范围里，护栏恒真", problems.isNotEmpty())
    }

    @Test
    fun `反例自检 - 已有表缺少新增索引会被判出来`() {
        val step = MigrationPlan.steps.first { it.from == 1 && it.to == 2 }
        val to = Repo.schema(2).mapValues { (name, table) ->
            if (name != "sessions") {
                table
            } else {
                table.copy(
                    indexSqls = table.indexSqls +
                        "CREATE INDEX IF NOT EXISTS `index_sessions_endedAt` ON `sessions` (`endedAt`)"
                )
            }
        }
        val problems = Guards.migration(Repo.schema(1), to, step.statements)
        assertTrue("扫描器没有认出已有表缺少的新增索引，护栏恒真", problems.isNotEmpty())
    }

    @Test
    fun `反例自检 - 删列却没有重建表会被判出来`() {
        val step = MigrationPlan.steps.first { it.from == 1 && it.to == 2 }
        // violationCount 在 1、2 两版都有，迁移里也没有它的 ADD COLUMN：删掉它只能靠重建表
        val to = Repo.schema(2).mapValues { (name, table) ->
            if (name != "sessions") {
                table
            } else {
                table.copy(columns = table.columns.filterNot { it.name == "violationCount" })
            }
        }
        val problems = Guards.migration(Repo.schema(1), to, step.statements)
        assertTrue("扫描器没有认出删列（SQLite 只能重建表），护栏恒真", problems.isNotEmpty())
    }

    /** 把 2 版 schema 里 sessions.status 的类型改掉，模拟「改了实体列定义却忘了重建表」。 */
    private fun driftedSchema(): Map<String, SchemaTable> = Repo.schema(2).mapValues { (name, table) ->
        if (name != "sessions") {
            table
        } else {
            table.copy(
                columns = table.columns.map { column ->
                    if (column.name == "status") column.copy(affinity = "INTEGER") else column
                }
            )
        }
    }

    // ---- domain 与 data 不写死界面文案 ----

    @Test
    fun `主源码没有写死的中文界面文案`() {
        val offenders = Guards.hardcodedText(Repo.sources)
        assertTrue(
            "界面文案必须留在 res/values/strings.xml（domain/ 与 data/ 拿不到 stringResource，ui/ 与 service/ 也不许写死）。" +
                "确需例外就把文件登记进 Guards.TEXT_ALLOWLIST 并写明理由：" + offenders.joinToString(),
            offenders.isEmpty()
        )
    }

    @Test
    fun `反例自检 - 日志里的中文不算界面文案，同文件的界面文案仍会被判出来`() {
        val logOnly = Guards.hardcodedText(
            mapOf("service/demo/DemoService.kt" to "android.util.Log.i(\"SeedTime\", \"拦截切出: \" + pkg)")
        )
        assertTrue("日志文案被当成了界面文案，护栏会误报", logOnly.isEmpty())
        val withUi = Guards.hardcodedText(
            mapOf(
                "service/demo/DemoService.kt" to
                    "android.util.Log.i(\"SeedTime\", \"拦截切出\")\nval title = \"该休息了\""
            )
        )
        assertTrue("同一文件里的界面文案被日志豁免一起放过了，护栏恒真", withUi.isNotEmpty())
    }

    @Test
    fun `反例自检 - 字符串里的 Log 字样不会吞掉后面的界面文案`() {
        val offenders = Guards.hardcodedText(
            mapOf("service/demo/DemoService.kt" to "val hint = \"call Log.i(x\"\nval ui = \"该休息了\"")
        )
        assertTrue("字符串里的 Log 字样让括号配对失准，后面的界面文案被整段吞掉，护栏恒真", offenders.isNotEmpty())
    }

    @Test
    fun `反例自检 - 日志实参里的字符字面量不会让掩码提前结束`() {
        val offenders = Guards.hardcodedText(
            mapOf("service/demo/DemoService.kt" to "android.util.Log.i(\"SeedTime\", ')' + \"拦截切出\")")
        )
        assertTrue("字符字面量里的右括号让掩码提前结束，日志文案被误报成界面文案", offenders.isEmpty())
    }

    @Test
    fun `反例自检 - 写死的中文文案会被判出来`() {
        val offenders = Guards.hardcodedText(
            mapOf(
                "domain/demo/Demo.kt" to "val label = \"开始专注\"",
                "data/repo/DemoRepository.kt" to "val ok = \"已保存\"",
                "ui/demo/DemoScreen.kt" to "Text(\"今日目标\")",
                "service/demo/DemoWorker.kt" to "val title = \"该休息了\""
            )
        )
        assertTrue("扫描器没有认出写死的中文文案，护栏恒真", offenders.size == 4)
    }

    // ---- 透彩光只给两块卡 ----

    @Test
    fun `透彩光只出现在首页计时卡与账本主数字卡`() {
        val problems = Guards.glow(Repo.sources)
        assertTrue(
            "glow = true 只允许首页计时卡与账本主数字卡，各一块：" + problems.joinToString("；"),
            problems.isEmpty()
        )
    }

    @Test
    fun `反例自检 - 第三处透彩光会被判出来`() {
        val problems = Guards.glow(mapOf("ui/settings/SettingsScreen.kt" to "SectionCard(glow = true) {}"))
        assertTrue("扫描器没有认出第三处透彩光，护栏恒真", problems.isNotEmpty())
    }

    @Test
    fun `反例自检 - 透彩光出现在白名单外的文件会被判出来`() {
        val problems = Guards.glow(
            mapOf(
                "ui/settings/SettingsScreen.kt" to "SectionCard(glow = true) {}",
                "ui/home/HomeScreen.kt" to "SectionCard(glow = true) {}"
            )
        )
        assertTrue(
            "白名单外的文件没被判出来（总数恰好等于预算时预算分支不会报），护栏恒真",
            problems == listOf("文件不在透彩光白名单里：ui/settings/SettingsScreen.kt")
        )
    }

    @Test
    fun `反例自检 - 白名单文件里加第二处透彩光会被判出来`() {
        val problems = Guards.glow(
            mapOf(
                "ui/home/HomeScreen.kt" to "SectionCard(glow = true) {}\nSectionCard(glow = true) {}",
                "ui/stats/StatsScreen.kt" to "SectionCard(glow = true) {}"
            )
        )
        assertTrue("按文件放行就拦不住白名单文件里的第二处透彩光，护栏恒真", problems.isNotEmpty())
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
            "dependencies {\n" +
                "    implementation(\"androidx.core:core-ktx:1.17.0\")\n" +
                "    implementation(platform(\"androidx.compose:compose-bom:2026.02.01\"))\n" +
                "}"
        )
        assertTrue("扫描器没有认出写死的坐标（含 platform 嵌套写法），护栏恒真", offenders.size == 2)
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
                val columns = (0 until fields.length()).map { index ->
                    val field = fields.getJSONObject(index)
                    SchemaColumn(
                        name = field.getString("columnName"),
                        affinity = field.getString("affinity"),
                        notNull = field.optBoolean("notNull", false),
                        defaultValue = if (field.has("defaultValue") && !field.isNull("defaultValue")) {
                            field.getString("defaultValue")
                        } else {
                            null
                        }
                    )
                }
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
    val columns: List<SchemaColumn>
) {
    val columnNames: List<String> get() = columns.map { it.name }

    fun column(name: String): SchemaColumn? = columns.firstOrNull { it.name == name }
}

/**
 * 一列在某个 schema 版本里的定义。
 *
 * Room 打开数据库时就是按 affinity / notNull / defaultValue 这三项校验的，
 * 只比列名等于什么都没校验：改了类型、可空性或默认值而迁移没跟上，装机即崩。
 */
private data class SchemaColumn(
    val name: String,
    val affinity: String,
    val notNull: Boolean,
    val defaultValue: String?
) {
    /** 写成 SQL 片段，便于和迁移里的 ADD COLUMN 定义逐字对照。 */
    val definition: String
        get() = buildString {
            append(affinity)
            if (notNull) append(" NOT NULL")
            if (defaultValue != null) append(" DEFAULT ").append(defaultValue)
        }
}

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
        "data/repo/SubjectRepository.kt" to "预置科目种子值：写入数据库后即用户数据，ensureBuiltins 按名字去重，不能随语言变化",
        "data/db/MigrationPlan.kt" to "迁移步骤描述与断言报错文案",
        "data/db/SeedTimeDatabase.kt" to "断言报错文案，不进界面"
    )

    /** 允许透彩光的两个文件：首页计时卡与账本主数字卡。 */
    val GLOW_ALLOWLIST = setOf("ui/home/HomeScreen.kt", "ui/stats/StatsScreen.kt")

    /** 全站允许的透彩光块数：首页计时卡 + 账本主数字卡，各一块。 */
    const val GLOW_BUDGET = 2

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

    /** 不写 import 也能联网：全限定名、WebView、连接调用。只查 import 行等于给绕法留门。 */
    private val NETWORK_USAGE = Regex(
        """\b(java\.net|javax\.net|okhttp3|retrofit2|io\.ktor|org\.apache\.http)\.[A-Za-z]""" +
            """|\bWebView\b|\bloadUrl\s*\(|\bopenConnection\s*\(|\bHttpURLConnection\b|\bSocket\s*\("""
    )

    private val GLOW_ON = Regex("""\bglow\s*=\s*true""")

    private val CJK = Regex("""[\u4e00-\u9fff]""")

    private val INLINE_COORDINATE = Regex(
        """\b(implementation|api|ksp|compileOnly|runtimeOnly|testImplementation|androidTestImplementation|debugImplementation|releaseImplementation|platform|enforcedPlatform)\s*\(\s*["']"""
    )

    private val ADD_COLUMN = Regex("""^ALTER TABLE `(\w+)` ADD COLUMN `(\w+)` (.+)$""")

    private val CREATE_TABLE = Regex("""^CREATE TABLE(?: IF NOT EXISTS)? `(\w+)`""")

    fun androidImports(sources: Map<String, String>): List<String> =
        sources.filterValues { ANDROID_IMPORT.containsMatchIn(Scan.of(it).code) }.keys.sorted()

    fun blur(sources: Map<String, String>): List<String> =
        sources.filterValues { BLUR.containsMatchIn(Scan.of(it).code) }.keys.sorted()

    fun network(sources: Map<String, String>): List<String> =
        sources.filter { (path, source) ->
            if (path == NETWORK_ALLOWLIST) {
                false
            } else {
                val code = Scan.of(source).code
                NETWORK_IMPORT.containsMatchIn(code) || NETWORK_USAGE.containsMatchIn(code)
            }
        }.keys.sorted()

    /**
     * 透彩光违规清单。
     *
     * 既看文件是不是白名单里的，也看全站总数：按文件放行的话，
     * 在首页或账本页再加一块 glow 就直接过了，等于这条规则没人守。
     */
    fun glow(sources: Map<String, String>): List<String> {
        val hits = sources
            .mapValues { (_, source) -> GLOW_ON.findAll(Scan.of(source).code).count() }
            .filterValues { it > 0 }
        val problems = mutableListOf<String>()
        hits.keys.filterNot { it in GLOW_ALLOWLIST }.sorted().forEach { path ->
            problems += "文件不在透彩光白名单里：" + path
        }
        val total = hits.values.sum()
        if (total != GLOW_BUDGET) {
            problems += "全站 glow = true 应当恰好 " + GLOW_BUDGET + " 处（首页计时卡 + 账本主数字卡），实际 " + total + " 处"
        }
        return problems
    }

    fun hardcodedText(sources: Map<String, String>): List<String> =
        sources.filter { (path, source) ->
            path !in TEXT_ALLOWLIST && Scan.literalsOutsideLogs(source).any { CJK.containsMatchIn(it) }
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
        val creates = normalized.mapNotNull { CREATE_TABLE.find(it) }
        val alters = normalized.mapNotNull { ADD_COLUMN.find(it) }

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

            // 已有列的定义漂移或删列：SQLite 不能就地改列，只能重建表
            val drifted = after.columns.filter { column -> before.column(column.name)?.let { it != column } == true }
            val removed = before.columnNames.filterNot { it in after.columnNames }
            val tableCreates = creates.filter { it.groupValues[1] == name }
            if (drifted.isNotEmpty() || removed.isNotEmpty()) {
                val detail = (drifted.map { "改了 " + it.name } + removed.map { "删了 " + it }).joinToString("、")
                if (tableCreates.isEmpty()) {
                    problems += "表 " + name + " 的列定义变了（" + detail +
                        "）：SQLite 不能就地改列，只能重建表，而重建必带 DROP TABLE，" +
                        "会被 MigrationPlan 的破坏性步骤护栏拦下——先确认这个改动是否必要，确需改就得同时改破坏性回退规则并走评审"
                }
            }
            if (tableCreates.isNotEmpty() && !declared(after.createSql)) {
                problems += "重建表 " + name + " 的建表语句与 schema 不一致"
            }

            val tableAlters = alters.filter { it.groupValues[1] == name }
            (after.columnNames - before.columnNames).forEach { columnName ->
                val alter = tableAlters.firstOrNull { it.groupValues[2] == columnName }
                val expected = after.column(columnName)
                when {
                    alter == null ->
                        problems += "schema 新增了列 " + name + "." + columnName + "，迁移里没有对应的 ADD COLUMN"
                    expected != null && alter.groupValues[3] != expected.definition ->
                        problems += "列 " + name + "." + columnName + " 的 ADD COLUMN 定义与 schema 不一致：迁移写的是「" +
                            alter.groupValues[3] + "」，schema 要的是「" + expected.definition + "」"
                }
            }
            tableAlters.forEach { alter ->
                val column = alter.groupValues[2]
                if (after.column(column) == null) {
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

        /**
         * 去掉注释与 `Log.*(...)` 实参之后的字符串字面量。
         *
         * 日志是诊断信息，不进界面；把日志文案算成界面文案，护栏会在 service/ 里满屏误报，
         * 逼着人把整个文件塞进白名单——那等于把规则废掉。
         *
         * 单趟扫描：只在「不在字面量里」的位置认 `Log.*(`，跳过实参时也按字面量与注释边界走。
         * 反过来做（先整体匹配 `Log.` 再数括号）会被字符串里的 `Log.i(` 和字符字面量里的 `)` 带偏：
         * 前者会让括号永远配不平、后面的界面文案被整段吞掉，后者会让掩码提前结束、把日志文案误报成界面文案。
         */
        fun literalsOutsideLogs(source: String): List<String> {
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
                        literals += source.substring(i, stop)
                        i = stop
                    }
                    source[i] == '"' -> {
                        val literal = readQuoted(source, i, '"')
                        literals += literal
                        i += literal.length
                    }
                    source[i] == '\'' -> i += readQuoted(source, i, '\'').length
                    (source[i] == 'L' || source[i] == 'a') && LOG_CALL.find(source, i)?.range?.first == i ->
                        i = skipCall(source, i)
                    else -> i++
                }
            }
            return literals
        }

        private val LOG_CALL = Regex("""\b(?:android\.util\.)?Log\.(?:d|i|v|w|e|wtf)\s*\(""")

        /** 从 `Log.` 起始处跳过整条调用，返回右括号之后的下标；实参里的字面量与注释按边界跳过。 */
        private fun skipCall(source: String, start: Int): Int {
            val open = source.indexOf('(', start)
            if (open < 0) return source.length
            var i = open + 1
            var depth = 1
            while (i < source.length && depth > 0) {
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
                        i = if (end < 0) source.length else end + 3
                    }
                    source[i] == '"' -> i += readQuoted(source, i, '"').length
                    source[i] == '\'' -> i += readQuoted(source, i, '\'').length
                    source[i] == '(' -> {
                        depth++
                        i++
                    }
                    source[i] == ')' -> {
                        depth--
                        i++
                    }
                    else -> i++
                }
            }
            return i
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
