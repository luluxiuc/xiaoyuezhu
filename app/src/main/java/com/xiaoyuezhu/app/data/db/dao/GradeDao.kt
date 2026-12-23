package com.xiaoyuezhu.app.data.db.dao

import androidx.room.*
import com.xiaoyuezhu.app.data.db.entity.GradeEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GradeDao {
    @Query("SELECT * FROM grades WHERE exam_id = :examId ORDER BY student_id ASC")
    fun getGradesByExam(examId: String): Flow<List<GradeEntity>>

    @Query("SELECT * FROM grades WHERE exam_id = :examId ORDER BY student_id ASC")
    suspend fun getGradesByExamOnce(examId: String): List<GradeEntity>

    /** 按考试 + 学号读取成绩（唯一索引保证至多一条）。 */
    @Query("SELECT * FROM grades WHERE exam_id = :examId AND student_id = :studentId LIMIT 1")
    suspend fun getGrade(examId: String, studentId: String): GradeEntity?

    /** 兼容旧调用：语义同 [getGrade]。 */
    @Query("SELECT * FROM grades WHERE exam_id = :examId AND student_id = :studentId LIMIT 1")
    suspend fun findByExamAndStudent(examId: String, studentId: String): GradeEntity?

    /** 某班级所有考试中出现过的学号（含已删除学生的历史成绩学号），Flow 版本。 */
    @Query(
        "SELECT DISTINCT g.student_id FROM grades g INNER JOIN exams e ON g.exam_id = e.id " +
            "WHERE e.class_id = :classId"
    )
    fun getStudentIdsWithGradesFlow(classId: String): Flow<List<String>>

    /** 某班级所有考试中出现过的学号（含已删除学生的历史成绩学号），一次性读取。 */
    @Query(
        "SELECT DISTINCT g.student_id FROM grades g INNER JOIN exams e ON g.exam_id = e.id " +
            "WHERE e.class_id = :classId"
    )
    suspend fun getStudentIdsWithGradesOnce(classId: String): List<String>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(grade: GradeEntity)

    @Update
    suspend fun update(grade: GradeEntity)

    @Query("DELETE FROM grades WHERE exam_id = :examId AND student_id = :studentId")
    suspend fun deleteByExamAndStudent(examId: String, studentId: String)

    @Query("SELECT COUNT(*) FROM grades WHERE exam_id = :examId")
    suspend fun getCountByExam(examId: String): Int

    @Query("SELECT * FROM grades WHERE exam_id NOT IN (SELECT id FROM exams)")
    suspend fun findOrphans(): List<GradeEntity>

    @Delete
    suspend fun deleteAll(grades: List<GradeEntity>)
}
