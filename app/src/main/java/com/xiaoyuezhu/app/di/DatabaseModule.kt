package com.xiaoyuezhu.app.di

import android.content.Context
import androidx.room.Room
import com.xiaoyuezhu.app.data.db.AppDatabase
import com.xiaoyuezhu.app.data.db.MIGRATION_2_3
import com.xiaoyuezhu.app.data.db.dao.*
import dagger.Module
import dagger.Provides
import dagger.hilt.InstallIn
import dagger.hilt.android.qualifiers.ApplicationContext
import dagger.hilt.components.SingletonComponent
import javax.inject.Singleton

@Module
@InstallIn(SingletonComponent::class)
object DatabaseModule {

    @Provides
    @Singleton
    fun provideDatabase(@ApplicationContext context: Context): AppDatabase {
        return Room.databaseBuilder(
            context,
            AppDatabase::class.java,
            "xiaoyuezhu.db"
        )
            // 保留 v2 旧成绩数据：显式迁移 v2 → v3，禁止破坏性重建（不再使用 fallbackToDestructiveMigration）。
            .addMigrations(MIGRATION_2_3)
            .build()
    }

    @Provides fun providePaperDao(db: AppDatabase): PaperDao = db.paperDao()
    @Provides fun provideClassDao(db: AppDatabase): ClassDao = db.classDao()
    @Provides fun provideStudentDao(db: AppDatabase): StudentDao = db.studentDao()
    @Provides fun provideExamDao(db: AppDatabase): ExamDao = db.examDao()
    @Provides fun provideGradeDao(db: AppDatabase): GradeDao = db.gradeDao()
}
