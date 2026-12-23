package com.xiaoyuezhu.app.domain.repository

import com.xiaoyuezhu.app.domain.model.Exam
import com.xiaoyuezhu.app.domain.model.Grade
import kotlinx.coroutines.flow.Flow

sealed class SaveGradeResult {
    /** 保存成功；[grade] 为已落库成绩（`grade.examId` 为真实考试 ID）。 */
    data class Success(val grade: Grade) : SaveGradeResult()

    /** 同一考试下该学号已有成绩；[existingGrade] 为已存储的旧成绩。 */
    data class Conflict(val existingGrade: Grade) : SaveGradeResult()

    /** 校验/写入失败；[message] 为可直接展示的中文消息。 */
    data class Error(val message: String) : SaveGradeResult()
}

/**
 * 一次批改的成绩提交（由 CameraViewModel 在批改完成时组装）。
 *
 * - [studentName]：当前名单中的学生姓名（仓库以数据库当前 `Student.name` 为准写入快照）；
 * - [detailsJson]：`List<GradedQuestion>` 的 JSON 快照；
 * - [correctCount]/[partialCount]/[wrongCount]/[blankCount] 四类互斥，之和 = 题数。
 */
data class GradeSubmission(
    val classId: String,
    val paperId: String,
    val paperTitle: String,
    val studentId: String,
    val studentName: String,
    val score: Double,
    val totalScore: Double,
    val studentAnswerJson: String,
    val detailsJson: String,
    val correctCount: Int,
    val partialCount: Int,
    val wrongCount: Int,
    val blankCount: Int
)

interface GradeRepository {
    /**
     * 保存成绩（事务内）：校验班级/答题卡/学生（当前名单）存在 → 自动建考试（class+paper 唯一）→ 查重 →
     * 写成绩（含 studentName 快照、detailsJson）→ 更新考试进度/状态。
     * 已有成绩时返回 [SaveGradeResult.Conflict]，不覆盖。
     */
    suspend fun saveGrade(submission: GradeSubmission): SaveGradeResult

    /**
     * 覆盖成绩（事务内）：校验后 delete + insert + 更新考试进度，原子完成；不要求旧成绩存在。
     */
    suspend fun overwriteGrade(submission: GradeSubmission): SaveGradeResult

    fun getExamsByClass(classId: String): Flow<List<Exam>>

    fun getGradesByExam(examId: String): Flow<List<Grade>>

    /** 读取某场考试中某学号的成绩；不存在返回 null。 */
    suspend fun getGrade(examId: String, studentId: String): Grade?

    suspend fun getExamById(examId: String): Exam?

    /** 清理孤儿成绩（成绩所属考试已不存在；正常由外键级联保证不会出现）。 */
    suspend fun checkIntegrity()
}
