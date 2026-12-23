package com.xiaoyuezhu.app.data.db

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * DB v2 → v3 迁移（保留旧成绩数据，不做破坏性重建）。
 *
 * `grades` 表新增三列：
 * - `student_name TEXT NOT NULL DEFAULT ''`：批改时姓名快照；旧成绩为空串，UI 展示时回退当前名单/“未知”。
 * - `partial_count INTEGER NOT NULL DEFAULT 0`：半对题数；旧成绩为 0（旧版把半对并入 wrong_count）。
 * - `details_json TEXT NOT NULL DEFAULT ''`：逐题明细 JSON；旧成绩为空串，UI 用当前答案键回退重算（仅兼容旧数据）。
 *
 * 旧成绩的 `score / total_score / correct_count / wrong_count / blank_count` 原样保留；
 * 新成绩一律写快照，不再依赖当前答案键。
 */
val MIGRATION_2_3: Migration = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `grades` ADD COLUMN `student_name` TEXT NOT NULL DEFAULT ''")
        db.execSQL("ALTER TABLE `grades` ADD COLUMN `partial_count` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `grades` ADD COLUMN `details_json` TEXT NOT NULL DEFAULT ''")
    }
}
