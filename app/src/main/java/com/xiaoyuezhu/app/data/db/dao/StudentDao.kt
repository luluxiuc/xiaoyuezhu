package com.xiaoyuezhu.app.data.db.dao

import androidx.room.*
import com.xiaoyuezhu.app.data.db.entity.StudentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface StudentDao {
    @Query("SELECT * FROM students WHERE class_id = :classId ORDER BY id ASC")
    fun getStudentsByClass(classId: String): Flow<List<StudentEntity>>

    @Query("SELECT * FROM students WHERE class_id = :classId ORDER BY id ASC")
    suspend fun getStudentsByClassOnce(classId: String): List<StudentEntity>

    @Query("SELECT * FROM students WHERE class_id = :classId AND id = :studentId")
    suspend fun getStudent(classId: String, studentId: String): StudentEntity?

    /**
     * 批量插入学生。
     * 使用 ABORT：任何主键/唯一冲突都抛异常并回滚事务，绝不静默 REPLACE 覆盖已有学生。
     */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertAll(students: List<StudentEntity>)

    /** 插入单个学生；ABORT 语义同上。 */
    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(student: StudentEntity)

    @Update
    suspend fun update(student: StudentEntity)

    /** 修改学号/姓名（学号变更的历史成绩保护由仓库层在事务内校验）。 */
    @Query("UPDATE students SET id = :newId, name = :name WHERE class_id = :classId AND id = :oldId")
    suspend fun updateStudent(classId: String, oldId: String, newId: String, name: String)

    @Query("DELETE FROM students WHERE class_id = :classId AND id = :studentId")
    suspend fun deleteStudent(classId: String, studentId: String)

    @Query("DELETE FROM students WHERE class_id = :classId")
    suspend fun deleteAllByClass(classId: String)

    @Query("SELECT COUNT(*) FROM students WHERE class_id = :classId")
    suspend fun getCountByClass(classId: String): Int
}
