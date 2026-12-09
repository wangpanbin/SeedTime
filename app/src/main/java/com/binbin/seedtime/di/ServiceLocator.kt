package com.binbin.seedtime.di

import android.content.Context
import com.binbin.seedtime.data.db.SeedTimeDatabase
import com.binbin.seedtime.data.repo.AchievementRepository
import com.binbin.seedtime.data.repo.DdayRepository
import com.binbin.seedtime.data.repo.ReviewRepository
import com.binbin.seedtime.data.repo.SessionRepository
import com.binbin.seedtime.data.repo.SettingsRepository
import com.binbin.seedtime.data.repo.SubjectRepository
import com.binbin.seedtime.data.repo.TaskRepository
import com.binbin.seedtime.data.repo.UpdateRepository

/**
 * 手写依赖容器（不引 Hilt/Koin，依赖最小化、构建风险最低）。
 * 全部单例，进程内共享。
 */
object ServiceLocator {

    @Volatile
    private var database: SeedTimeDatabase? = null

    @Volatile
    private var settingsRepository: SettingsRepository? = null

    @Volatile
    private var sessionRepository: SessionRepository? = null

    @Volatile
    private var subjectRepository: SubjectRepository? = null

    @Volatile
    private var ddayRepository: DdayRepository? = null

    @Volatile
    private var achievementRepository: AchievementRepository? = null

    @Volatile
    private var updateRepository: UpdateRepository? = null

    @Volatile
    private var taskRepository: TaskRepository? = null

    @Volatile
    private var reviewRepository: ReviewRepository? = null

    fun database(context: Context): SeedTimeDatabase =
        database ?: synchronized(this) {
            database ?: SeedTimeDatabase.get(context).also { database = it }
        }

    fun settings(context: Context): SettingsRepository =
        settingsRepository ?: synchronized(this) {
            settingsRepository ?: SettingsRepository(context).also { settingsRepository = it }
        }

    fun sessions(context: Context): SessionRepository =
        sessionRepository ?: synchronized(this) {
            sessionRepository ?: SessionRepository(
                database(context).sessionDao(),
                database(context).violationDao()
            ).also { sessionRepository = it }
        }

    fun subjects(context: Context): SubjectRepository =
        subjectRepository ?: synchronized(this) {
            subjectRepository ?: SubjectRepository(database(context).subjectDao())
                .also { subjectRepository = it }
        }

    fun ddays(context: Context): DdayRepository =
        ddayRepository ?: synchronized(this) {
            ddayRepository ?: DdayRepository(database(context).ddayDao())
                .also { ddayRepository = it }
        }

    fun achievements(context: Context): AchievementRepository =
        achievementRepository ?: synchronized(this) {
            achievementRepository ?: AchievementRepository(database(context).achievementDao())
                .also { achievementRepository = it }
        }

    /** 任务体系：任务、子任务、项目、收集箱、重复任务展开 */
    fun tasks(context: Context): TaskRepository =
        taskRepository ?: synchronized(this) {
            taskRepository ?: TaskRepository(database(context))
                .also { taskRepository = it }
        }

    /** 每周回顾 */
    fun reviews(context: Context): ReviewRepository =
        reviewRepository ?: synchronized(this) {
            reviewRepository ?: ReviewRepository(database(context))
                .also { reviewRepository = it }
        }

    /** 检查更新：版本号在构造时读一次（进程随安装包更新而重启，无需热更） */
    fun update(context: Context): UpdateRepository =
        updateRepository ?: synchronized(this) {
            updateRepository ?: UpdateRepository(UpdateRepository.currentVersionName(context))
                .also { updateRepository = it }
        }
}
