package com.xiaoyuezhu.app.domain.analytics

import com.xiaoyuezhu.app.domain.model.ExamStatus

/**
 * 考试进度/状态纯逻辑（仓库层与单测共用）。
 *
 * 进度口径（契约 §0.5 / §1.3）：
 * - `totalStudents` = 当前名单人数 + 在该考试有历史成绩的已删除学生数；
 * - 新增学生：`totalStudents += 新增人数`（含已完成的考试，重算后可能回到 SCANNING）；
 * - 删除学生：该生在该考试有成绩 → 保留 `totalStudents`（历史成绩仍计入进度）；否则 `totalStudents = max(0, totalStudents - 1)`；
 * - `status = if (gradedCount >= totalStudents) COMPLETED else SCANNING`。
 *
 * 注意：`gradedCount >= totalStudents` 在二者均为 0 时按契约字面得到 COMPLETED。
 */
object ExamProgress {

    fun status(gradedCount: Int, totalStudents: Int): ExamStatus =
        if (gradedCount >= totalStudents) ExamStatus.COMPLETED else ExamStatus.SCANNING

    /** 供 `ExamEntity.status`（字符串）使用。 */
    fun statusName(gradedCount: Int, totalStudents: Int): String = status(gradedCount, totalStudents).name

    /** 新增学生后的 `totalStudents`。 */
    fun totalAfterAdd(currentTotal: Int, addedCount: Int): Int =
        currentTotal.coerceAtLeast(0) + addedCount.coerceAtLeast(0)

    /** 删除学生后的 `totalStudents`：有成绩保留原值，无成绩减 1（不低于 0）。 */
    fun totalAfterDelete(currentTotal: Int, studentHasGradeInExam: Boolean): Int =
        if (studentHasGradeInExam) currentTotal.coerceAtLeast(0)
        else (currentTotal - 1).coerceAtLeast(0)
}
