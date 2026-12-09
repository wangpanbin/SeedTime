package com.binbin.seedtime.data.db

/**
 * 一条显式迁移步骤：把数据库从 [from] 版本升到 [to] 版本。
 *
 * [statements] 是这一步要执行的 SQL，按书写顺序执行；整条迁移由 Room 包在事务里。
 * 步骤一旦随版本发布出去就不能再改：已经装机的数据库会照着当时写下的 SQL 走。
 */
data class MigrationStep(
    val from: Int,
    val to: Int,
    val description: String,
    val statements: List<String> = emptyList()
)

/**
 * 一个版本区间：从 [from] 升到 [to]。
 */
data class VersionRange(val from: Int, val to: Int) {
    override fun toString(): String = "$from→$to"
}

/**
 * 迁移计划：数据库从 [BASE_VERSION] 升到当前 schema 版本，每一级都要在这里显式登记。
 *
 * 为什么要单独有一份清单：Room 自带的「缺迁移就重建数据库」兜底一旦开着，
 * 下次改实体把版本抬到 2 时，用户几个月的专注账本会在没有任何提示的情况下被清空。
 * 这里把兜底彻底摘掉，换成「升级路径必须写下来」——
 * 少登记一级，数据库就明确打不开；报错能修，账本丢了修不回来。
 */
object MigrationPlan {

    /** 首个已发版的 schema 版本。 */
    const val BASE_VERSION = 1

    /**
     * 破坏性回退开关，含义是「缺少迁移时允许重建数据库并清空全部表」。
     *
     * 本项目不允许，所以它恒为 false，只允许被断言和被构建路径读取。
     * 改成 true 不会打开兜底，只会让构建路径当场报错——这条线是单向的。
     */
    val DESTRUCTIVE_FALLBACK_ENABLED: Boolean = false

    /**
     * 已登记的迁移步骤，按版本升序排列。
     *
     * 1→2（v2）：专注会话加来源 / 暂停次数 / 备注三列，新增任务体系的五张表。
     * 全部是「加表加列」，没有一句会丢数据的语句——账本不可再生。
     */
    val steps: List<MigrationStep> = listOf(
        MigrationStep(
            from = 1,
            to = 2,
            description = "v2：会话增加来源/暂停次数/备注，新增项目、任务、子任务、收集箱、每周回顾",
            statements = listOf(
                // ---- 扩展 sessions：新列必须有默认值，老行才能直接补上 ----
                "ALTER TABLE `sessions` ADD COLUMN `source` TEXT NOT NULL DEFAULT 'LIVE'",
                "ALTER TABLE `sessions` ADD COLUMN `pauseCount` INTEGER NOT NULL DEFAULT 0",
                "ALTER TABLE `sessions` ADD COLUMN `note` TEXT",

                // ---- 新表（语句与 Room 导出的 schema 逐字一致，否则版本校验会失败）----
                "CREATE TABLE IF NOT EXISTS `projects` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`name` TEXT NOT NULL, `note` TEXT NOT NULL, `status` TEXT NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, `completedAt` INTEGER, `sortOrder` INTEGER NOT NULL)",
                "CREATE TABLE IF NOT EXISTS `tasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`title` TEXT NOT NULL, `note` TEXT NOT NULL, `projectId` INTEGER, `subjectId` INTEGER, " +
                    "`status` TEXT NOT NULL, `plannedPomodoros` INTEGER NOT NULL, `dueAt` INTEGER, " +
                    "`repeatRule` TEXT NOT NULL, `isTemplate` INTEGER NOT NULL, `templateId` INTEGER, " +
                    "`instanceDay` INTEGER, `createdAt` INTEGER NOT NULL, `completedAt` INTEGER, " +
                    "`sortOrder` INTEGER NOT NULL)",
                "CREATE TABLE IF NOT EXISTS `subtasks` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`taskId` INTEGER NOT NULL, `title` TEXT NOT NULL, `done` INTEGER NOT NULL, " +
                    "`createdAt` INTEGER NOT NULL, `completedAt` INTEGER, `sortOrder` INTEGER NOT NULL)",
                "CREATE TABLE IF NOT EXISTS `inbox_items` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`title` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",
                "CREATE TABLE IF NOT EXISTS `weekly_reviews` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                    "`weekStart` INTEGER NOT NULL, `wins` TEXT NOT NULL, `blockers` TEXT NOT NULL, " +
                    "`nextSteps` TEXT NOT NULL, `note` TEXT NOT NULL, `createdAt` INTEGER NOT NULL)",

                // ---- 新表索引 ----
                "CREATE INDEX IF NOT EXISTS `index_projects_status` ON `projects` (`status`)",
                "CREATE INDEX IF NOT EXISTS `index_tasks_projectId` ON `tasks` (`projectId`)",
                "CREATE INDEX IF NOT EXISTS `index_tasks_subjectId` ON `tasks` (`subjectId`)",
                "CREATE INDEX IF NOT EXISTS `index_tasks_status` ON `tasks` (`status`)",
                "CREATE INDEX IF NOT EXISTS `index_tasks_dueAt` ON `tasks` (`dueAt`)",
                "CREATE INDEX IF NOT EXISTS `index_tasks_templateId` ON `tasks` (`templateId`)",
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_tasks_templateId_instanceDay` ON `tasks` (`templateId`, `instanceDay`)",
                "CREATE INDEX IF NOT EXISTS `index_subtasks_taskId` ON `subtasks` (`taskId`)",
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_weekly_reviews_weekStart` ON `weekly_reviews` (`weekStart`)"
            )
        )
    )

    /**
     * 从 [BASE_VERSION] 升到 [targetVersion] 必经的每一级区间。
     *
     * 只认一级一级升：跨级迁移（比如 1→3）会被护栏判成缺一级，
     * 因为跳级之后一旦出问题就定位不到是哪一级出的错。
     */
    fun requiredRanges(targetVersion: Int): List<VersionRange> =
        (BASE_VERSION until targetVersion).map { VersionRange(it, it + 1) }

    /** 计划里没登记的版本区间；空列表表示覆盖完整。 */
    fun missingRanges(targetVersion: Int): List<VersionRange> {
        val registered = steps.map { VersionRange(it.from, it.to) }.toSet()
        return requiredRanges(targetVersion).filterNot { it in registered }
    }

    /** 计划是否覆盖了 [BASE_VERSION] → [targetVersion] 的每一级。 */
    fun coversAllVersions(targetVersion: Int): Boolean = missingRanges(targetVersion).isEmpty()

    /**
     * 计划里会丢弃已有数据的步骤。
     *
     * 判据是语句本身：删表、清表、无条件删除都算破坏性。
     * 本项目的账本不可再生（哈希链还锁着历史），迁移只允许「加表加列」；
     * 任何要重建表的方案，都得先改这条护栏并走评审。
     */
    fun destructiveSteps(): List<MigrationStep> =
        steps.filter { step -> step.statements.any(::isDestructive) }

    private fun isDestructive(sql: String): Boolean {
        val normalized = sql.trim().uppercase()
        return DESTRUCTIVE_PATTERNS.any { it.containsMatchIn(normalized) }
    }

    private val DESTRUCTIVE_PATTERNS = listOf(
        Regex("""DROP\s+TABLE\b"""),
        Regex("""TRUNCATE\b"""),
        Regex("""DELETE\s+FROM\s+\w+(\s*;)?$""")
    )
}
