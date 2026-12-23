package com.xiaoyuezhu.app.domain.repository

import com.xiaoyuezhu.app.domain.model.Class
import com.xiaoyuezhu.app.domain.model.Student
import kotlinx.coroutines.flow.Flow

/**
 * 班级 / 学生名单仓库。
 *
 * 学号规则（契约 §0.5 / §1.3）：学号固定两位 `01..99`，`00` 保留；已有历史成绩的学号不得复用；
 * 删除学生不重排其他学号；编辑已有成绩的学生时不允许改学号（姓名可改）。
 *
 * 校验失败时，下列写操作统一抛 [IllegalArgumentException]（中文消息，可直接展示），且事务回滚：
 * [addStudents]、[addStudent]、[updateStudent]、[deleteStudent]（班级不存在时）、[getNextStudentId]（学号耗尽）。
 */
interface ClassRepository {
    fun getAllClasses(): Flow<List<Class>>
    suspend fun getClassById(id: String): Class?
    suspend fun saveClass(cls: Class): String
    suspend fun deleteClass(id: String)

    suspend fun getStudentsByClass(classId: String): List<Student>
    fun getStudentsByClassFlow(classId: String): Flow<List<Student>>

    /** 读取单个学生；不存在返回 null。学号 "1" 会回退尝试 "01"。 */
    suspend fun getStudent(classId: String, studentId: String): Student?

    /**
     * 批量导入学生（事务内）：校验学号 01..99、批内不重复、不在当前名单/历史成绩中、姓名非空且 ≤ 20 字；
     * 插入（ABORT，不覆盖）后对班级所有考试 `totalStudents += 新增人数` 并重算 status。
     * 空列表为无操作（仍校验班级存在）。
     */
    suspend fun addStudents(classId: String, students: List<Student>)

    /** 添加单个学生：校验同 [addStudents]；对班级所有考试 `totalStudents += 1` 并重算 status。 */
    suspend fun addStudent(classId: String, student: Student)

    /**
     * 更新学生（事务内）：
     * - oldId == newId（规范化后）→ 仅改姓名（保留数据库原学号写法）；
     * - 改学号：旧学号有历史成绩 → 抛异常；新学号不得与班里其他学生或历史成绩冲突；
     * - 姓名必填、trim、≤ 20 字；学号规范化为两位。
     */
    suspend fun updateStudent(classId: String, oldId: String, newId: String, name: String)

    /**
     * 删除学生（事务内）：删除名单记录，历史成绩保留；遍历班级考试：
     * 该生在该考试有成绩 → 保留 totalStudents；否则 `max(0, totalStudents - 1)`；重算 status。
     * 学生不存在时为无操作。
     */
    suspend fun deleteStudent(classId: String, studentId: String)

    suspend fun getStudentCount(classId: String): Int

    /** `01..99` 中最小可用学号（不在当前名单、不在历史成绩中）；无可用抛 [IllegalArgumentException]。 */
    suspend fun getNextStudentId(classId: String): String

    /** 某班级出现过成绩的学号集合（含已删除学生的历史成绩学号；DAO 原始值）。 */
    suspend fun getStudentIdsWithGrades(classId: String): Set<String>

    /** 同 [getStudentIdsWithGrades] 的 Flow 版本。 */
    fun getStudentIdsWithGradesFlow(classId: String): Flow<Set<String>>
}
