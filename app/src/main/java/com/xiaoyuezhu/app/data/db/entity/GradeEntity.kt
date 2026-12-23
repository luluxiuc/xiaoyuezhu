package com.xiaoyuezhu.app.data.db.entity

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import com.xiaoyuezhu.app.domain.model.Grade

/**
 * 成绩表（DB v3）。
 *
 * v3 新增三列（见 [com.xiaoyuezhu.app.data.db.MIGRATION_2_3]）：
 * - `student_name`：批改时的学生姓名快照（旧数据默认 `''`，展示时回退当前名单/“未知”）；
 * - `partial_count`：半对题数（旧数据默认 0）；
 * - `details_json`：逐题判分明细 JSON（旧数据默认 `''`，UI 用当前答案键回退重算）。
 */
@Entity(
    tableName = "grades",
    foreignKeys = [
        ForeignKey(
            entity = ExamEntity::class,
            parentColumns = ["id"],
            childColumns = ["exam_id"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index("exam_id"), Index(value = ["exam_id", "student_id"], unique = true)]
)
data class GradeEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "exam_id") val examId: String,
    @ColumnInfo(name = "student_id") val studentId: String,
    @ColumnInfo(name = "student_name") val studentName: String,
    @ColumnInfo(name = "score") val score: Double,
    @ColumnInfo(name = "total_score") val totalScore: Double,
    @ColumnInfo(name = "student_answer_json") val studentAnswerJson: String,
    @ColumnInfo(name = "details_json") val detailsJson: String,
    @ColumnInfo(name = "correct_count") val correctCount: Int,
    @ColumnInfo(name = "partial_count") val partialCount: Int,
    @ColumnInfo(name = "wrong_count") val wrongCount: Int,
    @ColumnInfo(name = "blank_count") val blankCount: Int,
    @ColumnInfo(name = "created_at") val createdAt: Long
) {
    fun toDomain(): Grade = Grade(
        id = id,
        examId = examId,
        studentId = studentId,
        studentName = studentName,
        score = score,
        totalScore = totalScore,
        studentAnswerJson = studentAnswerJson,
        detailsJson = detailsJson,
        correctCount = correctCount,
        partialCount = partialCount,
        wrongCount = wrongCount,
        blankCount = blankCount,
        createdAt = createdAt
    )

    companion object {
        fun fromDomain(grade: Grade): GradeEntity = GradeEntity(
            id = grade.id,
            examId = grade.examId,
            studentId = grade.studentId,
            studentName = grade.studentName,
            score = grade.score,
            totalScore = grade.totalScore,
            studentAnswerJson = grade.studentAnswerJson,
            detailsJson = grade.detailsJson,
            correctCount = grade.correctCount,
            partialCount = grade.partialCount,
            wrongCount = grade.wrongCount,
            blankCount = grade.blankCount,
            createdAt = grade.createdAt
        )
    }
}
