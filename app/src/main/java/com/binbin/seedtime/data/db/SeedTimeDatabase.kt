package com.binbin.seedtime.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration

@Database(
    entities = [
        SessionEntity::class,
        SubjectEntity::class,
        PomodoroCycleEntity::class,
        DdayEntity::class,
        ViolationEntity::class,
        AchievementEntity::class,
        ProjectEntity::class,
        TaskEntity::class,
        SubtaskEntity::class,
        InboxItemEntity::class,
        WeeklyReviewEntity::class
    ],
    version = 2,
    exportSchema = true
)
abstract class SeedTimeDatabase : RoomDatabase() {

    abstract fun sessionDao(): SessionDao
    abstract fun subjectDao(): SubjectDao
    abstract fun pomodoroDao(): PomodoroDao
    abstract fun ddayDao(): DdayDao
    abstract fun violationDao(): ViolationDao
    abstract fun achievementDao(): AchievementDao
    abstract fun projectDao(): ProjectDao
    abstract fun taskDao(): TaskDao
    abstract fun subtaskDao(): SubtaskDao
    abstract fun inboxDao(): InboxDao
    abstract fun weeklyReviewDao(): WeeklyReviewDao

    companion object {
        @Volatile
        private var instance: SeedTimeDatabase? = null

        fun get(context: Context): SeedTimeDatabase =
            instance ?: synchronized(this) {
                instance ?: build(context.applicationContext).also { instance = it }
            }

        /**
         * 构建数据库：只登记 [MigrationPlan] 里写下的真实迁移，没有兜底分支。
         *
         * 缺迁移时 Room 会在打开数据库时抛异常，这是刻意保留的行为——
         * 报错可以修，静默清空用户账本修不回来。
         */
        private fun build(appContext: Context): SeedTimeDatabase {
            check(!MigrationPlan.DESTRUCTIVE_FALLBACK_ENABLED) {
                "破坏性回退开关被打开：缺迁移时数据库必须打开失败，不得重建并清空账本"
            }
            return Room.databaseBuilder(
                appContext,
                SeedTimeDatabase::class.java,
                "seedtime.db"
            )
                .addMigrations(*roomMigrations())
                .build()
        }
    }
}

/**
 * 把迁移计划翻译成 Room 的迁移对象。
 *
 * 计划里登记几步就注册几步，没登记的版本区间一律不注册——
 * 宁可让数据库打不开，也不要静默重建清空账本。
 */
private fun roomMigrations(): Array<Migration> =
    MigrationPlan.steps.map { step ->
        Migration(step.from, step.to) { db ->
            step.statements.forEach { sql -> db.execSQL(sql) }
        }
    }.toTypedArray()
