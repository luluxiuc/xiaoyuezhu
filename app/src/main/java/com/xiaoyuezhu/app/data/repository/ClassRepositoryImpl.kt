package com.xiaoyuezhu.app.data.repository

import androidx.room.withTransaction
import com.xiaoyuezhu.app.data.db.AppDatabase
import com.xiaoyuezhu.app.data.db.dao.ClassDao
import com.xiaoyuezhu.app.data.db.dao.ExamDao
import com.xiaoyuezhu.app.data.db.dao.GradeDao
import com.xiaoyuezhu.app.data.db.dao.StudentDao
import com.xiaoyuezhu.app.data.db.entity.ClassEntity
import com.xiaoyuezhu.app.data.db.entity.StudentEntity
import com.xiaoyuezhu.app.domain.analytics.ExamProgress
import com.xiaoyuezhu.app.domain.imports.StudentRosterRules
import com.xiaoyuezhu.app.domain.model.Class
import com.xiaoyuezhu.app.domain.model.Student
import com.xiaoyuezhu.app.domain.repository.ClassRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * 班级 / 学生名单仓库实现（DB v3）。
 *
 * 学号与历史成绩规则（全部在事务内校验/写入）：
 * - 学号 `01..99` 两位规范形式，`00` 保留；姓名 trim、非空、≤ 20 字；校验失败抛 `IllegalArgumentException`（中文消息）。
 * - 学生 ID 一旦出现在该班级任何一场考试的成绩中（历史成绩），删除后也不得被新学生复用、不得改给其他学生。
 * - 插入使用 `OnConflictStrategy.ABORT`，绝不 REPLACE 覆盖已有学生。
 * - 新增学生：班级所有考试 `totalStudents += 新增人数`，并按 `gradedCount >= totalStudents` 重算 status。
 * - 删除学生：不重排其他学号、不删除历史成绩；遍历班级考试：该生在该考试有成绩 → 保留 totalStudents，
 *   否则 `totalStudents = max(0, totalStudents - 1)`；重算 status。
 * - 编辑学生：学号不变 → 仅改姓名；改学号 → 旧学号有历史成绩则拒绝；新学号不得与当前名单或历史成绩冲突。
 * - 考试进度口径见 [ExamProgress]。
 */
@Singleton
class ClassRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val classDao: ClassDao,
    private val studentDao: StudentDao,
    private val examDao: ExamDao,
    private val gradeDao: GradeDao
) : ClassRepository {

    // ── 班级 ────────────────────────────────────────────────────────────────

    override fun getAllClasses(): Flow<List<Class>> =
        classDao.getAllClasses().map { entities -> entities.map { it.toDomain() } }

    override suspend fun getClassById(id: String): Class? =
        classDao.getClassById(id)?.toDomain()

    override suspend fun saveClass(cls: Class): String {
        try {
            classDao.insert(ClassEntity.fromDomain(cls))
            Timber.i("班级已保存: ${cls.name}")
            return cls.id
        } catch (e: Exception) {
            Timber.e(e, "班级保存失败")
            throw e
        }
    }

    override suspend fun deleteClass(id: String) {
        try {
            // 外键 CASCADE：班级删除时级联删除学生、考试与成绩。
            classDao.deleteById(id)
            Timber.i("班级已删除: $id")
        } catch (e: Exception) {
            Timber.e(e, "班级删除失败")
            throw e
        }
    }

    // ── 学生读取 ─────────────────────────────────────────────────────────────

    override suspend fun getStudentsByClass(classId: String): List<Student> =
        studentDao.getStudentsByClassOnce(classId).map { it.toDomain() }

    override fun getStudentsByClassFlow(classId: String): Flow<List<Student>> =
        studentDao.getStudentsByClass(classId).map { entities -> entities.map { it.toDomain() } }

    override suspend fun getStudent(classId: String, studentId: String): Student? =
        findStudentEntity(classId, studentId)?.toDomain()

    override suspend fun getStudentCount(classId: String): Int =
        studentDao.getCountByClass(classId)

    override suspend fun getStudentIdsWithGrades(classId: String): Set<String> =
        gradeDao.getStudentIdsWithGradesOnce(classId).toSet()

    override fun getStudentIdsWithGradesFlow(classId: String): Flow<Set<String>> =
        gradeDao.getStudentIdsWithGradesFlow(classId).map { ids -> ids.toSet() }

    // ── 学生写入 ─────────────────────────────────────────────────────────────

    override suspend fun addStudents(classId: String, students: List<Student>) {
        if (students.isEmpty()) {
            // 空批次无操作，但仍校验班级存在，避免静默忽略错误调用。
            requireClass(classId)
            return
        }
        db.withTransaction {
            requireClass(classId)
            val existingIds = StudentRosterRules.normalizeIdSet(
                studentDao.getStudentsByClassOnce(classId).map { it.id }
            )
            val historicalIds = StudentRosterRules.normalizeIdSet(
                gradeDao.getStudentIdsWithGradesOnce(classId)
            )

            val batchIds = mutableSetOf<String>()
            val entities = ArrayList<StudentEntity>(students.size)
            for (student in students) {
                val id = StudentRosterRules.validateStudentId(student.id)
                val name = StudentRosterRules.validateName(student.name)
                if (!batchIds.add(id)) {
                    throw IllegalArgumentException("学号 $id 在本次导入中重复")
                }
                if (id in existingIds) {
                    throw IllegalArgumentException("学号 $id 已存在，不能重复添加")
                }
                if (id in historicalIds) {
                    throw IllegalArgumentException("学号 $id 已有历史成绩，不可复用")
                }
                entities += StudentEntity(id = id, name = name, classId = classId)
            }

            // ABORT 插入；事务内任一失败都会整体回滚。
            studentDao.insertAll(entities)
            syncExamsAfterAdd(classId, entities.size)
            Timber.i("批量导入${entities.size}名学生到班级$classId")
        }
    }

    override suspend fun addStudent(classId: String, student: Student) {
        db.withTransaction {
            requireClass(classId)
            val id = StudentRosterRules.validateStudentId(student.id)
            val name = StudentRosterRules.validateName(student.name)
            val existingIds = StudentRosterRules.normalizeIdSet(
                studentDao.getStudentsByClassOnce(classId).map { it.id }
            )
            if (id in existingIds) {
                throw IllegalArgumentException("学号 $id 已存在，不能重复添加")
            }
            val historicalIds = StudentRosterRules.normalizeIdSet(
                gradeDao.getStudentIdsWithGradesOnce(classId)
            )
            if (id in historicalIds) {
                throw IllegalArgumentException("学号 $id 已有历史成绩，不可复用")
            }
            studentDao.insert(StudentEntity(id = id, name = name, classId = classId))
            syncExamsAfterAdd(classId, 1)
            Timber.i("添加学生: 班级=$classId, 学号=$id, 姓名=$name")
        }
    }

    override suspend fun updateStudent(classId: String, oldId: String, newId: String, name: String) {
        db.withTransaction {
            requireClass(classId)
            val validName = StudentRosterRules.validateName(name)
            val oldStudent = findStudentEntity(classId, oldId)
                ?: throw IllegalArgumentException("学生不存在：学号 ${oldId.trim()}")
            val oldDbId = oldStudent.id
            val oldNormalized = StudentRosterRules.normalizeStudentId(oldDbId) ?: oldDbId
            val targetId = StudentRosterRules.validateStudentId(newId)
            // 规范化后相同视为“未改学号”（旧库未补零学号仅改姓名时保留原写法，避免历史成绩关联断裂）。
            val idChanging = targetId != oldNormalized

            if (idChanging) {
                val historicalIds = StudentRosterRules.normalizeIdSet(
                    gradeDao.getStudentIdsWithGradesOnce(classId)
                )
                val oldHasHistory = oldDbId in historicalIds || oldNormalized in historicalIds
                if (oldHasHistory) {
                    throw IllegalArgumentException("学号 $oldDbId 已有历史成绩，不能修改学号（可修改姓名）")
                }
                val existingIds = StudentRosterRules.normalizeIdSet(
                    studentDao.getStudentsByClassOnce(classId).map { it.id }
                )
                if (targetId in existingIds) {
                    throw IllegalArgumentException("学号 $targetId 已存在，不能重复使用")
                }
                if (targetId in historicalIds) {
                    throw IllegalArgumentException("学号 $targetId 已有历史成绩，不可复用")
                }
            }

            val finalId = if (idChanging) targetId else oldDbId
            studentDao.updateStudent(classId, oldDbId, finalId, validName)
            Timber.i("更新学生: 班级=$classId, 学号 $oldDbId → $finalId, 姓名=$validName")
        }
    }

    override suspend fun deleteStudent(classId: String, studentId: String) {
        db.withTransaction {
            requireClass(classId)
            // 不存在 → 无操作（避免重复删除时把考试进度多减一次）。
            val student = findStudentEntity(classId, studentId) ?: return@withTransaction
            val dbId = student.id

            studentDao.deleteStudent(classId, dbId)
            // 历史成绩保留（不删 grades）；按“该生在该考试是否有成绩”协调各考试的 totalStudents/status。
            for (exam in examDao.getExamsByClassOnce(classId)) {
                val hasGrade = gradeDao.getGrade(exam.id, dbId) != null
                val newTotal = ExamProgress.totalAfterDelete(
                    currentTotal = exam.totalStudents,
                    studentHasGradeInExam = hasGrade
                )
                val newStatus = ExamProgress.statusName(exam.gradedCount, newTotal)
                if (newTotal != exam.totalStudents || newStatus != exam.status) {
                    examDao.update(exam.copy(totalStudents = newTotal, status = newStatus))
                }
            }
            Timber.i("删除学生: 班级=$classId, 学号=$dbId（历史成绩保留）")
        }
    }

    override suspend fun getNextStudentId(classId: String): String {
        requireClass(classId)
        val existing = studentDao.getStudentsByClassOnce(classId).map { it.id }
        val historical = gradeDao.getStudentIdsWithGradesOnce(classId)
        return StudentRosterRules.minAvailableStudentId(existing + historical)
            ?: throw IllegalArgumentException("没有可用学号（01–99 均已被占用或存在历史成绩）")
    }

    // ── 内部辅助 ─────────────────────────────────────────────────────────────

    private suspend fun requireClass(classId: String): ClassEntity =
        classDao.getClassById(classId) ?: throw IllegalArgumentException("班级不存在")

    /** 先按原值查（兼容旧库未补零学号），再按规范化两位学号回退查询。 */
    private suspend fun findStudentEntity(classId: String, studentId: String): StudentEntity? {
        val trimmed = studentId.trim()
        studentDao.getStudent(classId, trimmed)?.let { return it }
        val normalized = StudentRosterRules.normalizeStudentId(trimmed) ?: return null
        if (normalized == trimmed) return null
        return studentDao.getStudent(classId, normalized)
    }

    /** 新增学生后：班级所有考试 `totalStudents += addedCount` 并重算 status。 */
    private suspend fun syncExamsAfterAdd(classId: String, addedCount: Int) {
        if (addedCount <= 0) return
        for (exam in examDao.getExamsByClassOnce(classId)) {
            val newTotal = ExamProgress.totalAfterAdd(exam.totalStudents, addedCount)
            val newStatus = ExamProgress.statusName(exam.gradedCount, newTotal)
            examDao.update(exam.copy(totalStudents = newTotal, status = newStatus))
        }
    }
}
