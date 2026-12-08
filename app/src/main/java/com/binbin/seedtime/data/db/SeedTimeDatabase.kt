package com.binbin.seedtime.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase

@Database(
    entities = [
        SessionEntity::class,
        SubjectEntity::class,
        PomodoroCycleEntity::class,
        DdayEntity::class,
        ViolationEntity::class,
        AchievementEntity::class
    ],
    version = 1,
    exportSchema = true
)
abstract class SeedTimeDatabase : RoomDatabase() {

    abstract fun sessionDao(): SessionDao
    abstract fun subjectDao(): SubjectDao
    abstract fun pomodoroDao(): PomodoroDao
    abstract fun ddayDao(): DdayDao
    abstract fun violationDao(): ViolationDao
    abstract fun achievementDao(): AchievementDao

    companion object {
        @Volatile
        private var instance: SeedTimeDatabase? = null

        fun get(context: Context): SeedTimeDatabase =
            instance ?: synchronized(this) {
                instance ?: Room.databaseBuilder(
                    context.applicationContext,
                    SeedTimeDatabase::class.java,
                    "seedtime.db"
                )
                    .fallbackToDestructiveMigration()
                    .build()
                    .also { instance = it }
            }
    }
}
