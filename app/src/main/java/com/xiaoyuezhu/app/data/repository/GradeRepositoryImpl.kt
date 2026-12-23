package com.xiaoyuezhu.app.data.repository

import androidx.room.withTransaction
import com.xiaoyuezhu.app.data.db.AppDatabase
import com.xiaoyuezhu.app.data.db.dao.ClassDao
import com.xiaoyuezhu.app.data.db.dao.ExamDao
import com.xiaoyuezhu.app.data.db.dao.GradeDao
import com.xiaoyuezhu.app.data.db.dao.PaperDao
import com.xiaoyuezhu.app.data.db.dao.StudentDao
import com.xiaoyuezhu.app.data.db.entity.ExamEntity
import com.xiaoyuezhu.app.data.db.entity.GradeEntity
import com.xiaoyuezhu.app.data.db.entity.PaperEntity
import com.xiaoyuezhu.app.domain.analytics.ExamProgress
import com.xiaoyuezhu.app.domain.imports.StudentRosterRules
import com.xiaoyuezhu.app.domain.model.Exam
import com.xiaoyuezhu.app.domain.model.Grade
import com.xiaoyuezhu.app.domain.repository.GradeRepository
import com.xiaoyuezhu.app.domain.repository.GradeSubmission
import com.xiaoyuezhu.app.domain.repository.SaveGradeResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import timber.log.Timber
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

/** 事务内解析出的落库目标；校验失败带中文错误消息。 */
private sealed interface ResolvedTarget {
    data class Ready(
        val paper: PaperEntity,
        val exam: ExamEntity,
        val studentId: String,
        val studentName: String
    ) : ResolvedTarget

    data class Invalid(val message: String) : ResolvedTarget
}

/**
 * 成绩仓库实现（DB v3）。
 *
 * 关键不变量：
 * - `saveGrade` / `overwriteGrade` 全程在 `AppDatabase.withTransaction` 内：校验 → （必要时）自动建考试 → 写成绩 → 更新进度，原子提交；
 * - 考试按 (classId, paperId) 唯一自动创建，`totalStudents` 初始为当前名单人数；
 * - 成绩写入 `studentName`（当前名单 `Student.name` 快照）与 `detailsJson`（逐题快照），此后改答案/分值/名单不影响历史成绩；
 * - `grade.studentId` 使用数据库当前学生的 id（通常是两位学号），`grade.examId` 为真实考试 ID；
 * - 分数/计数按传入的 [GradeSubmission] 原样落库（判分口径由 GradeEngine 负责）；
 * - 进度：`gradedCount = 该考试成绩条数`，`status = if (gradedCount >= totalStudents) COMPLETED else SCANNING`；
 * - 旧版 v2 数据经 MIGRATION_2_3 保留（`student_name=''`、`partial_count=0`、`details_json=''`）。
 */
@Singleton
class GradeRepositoryImpl @Inject constructor(
    private val db: AppDatabase,
    private val examDao: ExamDao,
    private val gradeDao: GradeDao,
    private val classDao: ClassDao,
    private val paperDao: PaperDao,
    private val studentDao: StudentDao
) : GradeRepository {

    override suspend fun saveGrade(submission: GradeSubmission): SaveGradeResult {
        return try {
            db.withTransaction {
                when (val target = resolveTarget(submission)) {
                    is ResolvedTarget.Invalid -> {
                        Timber.w("成绩保存校验失败: ${target.message}")
                        SaveGradeResult.Error(target.message)
                    }
                    is ResolvedTarget.Ready -> {
                        val existing = gradeDao.getGrade(target.exam.id, target.studentId)
                        if (existing != null) {
                            Timber.w("学号${target.studentId} 已有成绩记录，examId=${target.exam.id}")
                            SaveGradeResult.Conflict(existing.toDomain())
                        } else {
                            val entity = buildGradeEntity(target, submission)
                            gradeDao.insert(entity)
                            refreshExamProgress(target.exam, target.paper.title)
                            Timber.i(
                                "成绩已保存: examId=${target.exam.id}, studentId=${target.studentId}, " +
                                    "score=${submission.score}/${submission.totalScore}, " +
                                    "correct=${submission.correctCount}, partial=${submission.partialCount}, " +
                                    "wrong=${submission.wrongCount}, blank=${submission.blankCount}"
                            )
                            SaveGradeResult.Success(entity.toDomain())
                        }
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "成绩保存失败: classId=${submission.classId}, studentId=${submission.studentId}")
            SaveGradeResult.Error(e.message ?: "未知错误")
        }
    }

    override suspend fun overwriteGrade(submission: GradeSubmission): SaveGradeResult {
        return try {
            db.withTransaction {
                when (val target = resolveTarget(submission)) {
                    is ResolvedTarget.Invalid -> {
                        Timber.w("成绩覆盖校验失败: ${target.message}")
                        SaveGradeResult.Error(target.message)
                    }
                    is ResolvedTarget.Ready -> {
                        // 先删后插，同一事务内原子完成；新成绩使用新的 id/createdAt，并刷新姓名快照。
                        gradeDao.deleteByExamAndStudent(target.exam.id, target.studentId)
                        val entity = buildGradeEntity(target, submission)
                        gradeDao.insert(entity)
                        refreshExamProgress(target.exam, target.paper.title)
                        Timber.i(
                            "成绩已覆盖: examId=${target.exam.id}, studentId=${target.studentId}, " +
                                "score=${submission.score}/${submission.totalScore}"
                        )
                        SaveGradeResult.Success(entity.toDomain())
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "成绩覆盖失败: classId=${submission.classId}, studentId=${submission.studentId}")
            SaveGradeResult.Error(e.message ?: "未知错误")
        }
    }

    override fun getExamsByClass(classId: String): Flow<List<Exam>> =
        examDao.getExamsByClass(classId).map { entities -> entities.map { it.toDomain() } }

    override fun getGradesByExam(examId: String): Flow<List<Grade>> =
        gradeDao.getGradesByExam(examId).map { entities -> entities.map { it.toDomain() } }

    override suspend fun getGrade(examId: String, studentId: String): Grade? {
        gradeDao.getGrade(examId, studentId)?.let { return it.toDomain() }
        // 容忍调用方传入未补零的学号（如 "1"）；数据库内通常是两位学号。
        val normalized = StudentRosterRules.normalizeStudentId(studentId) ?: return null
        if (normalized == studentId) return null
        return gradeDao.getGrade(examId, normalized)?.toDomain()
    }

    override suspend fun getExamById(examId: String): Exam? =
        examDao.getExamById(examId)?.toDomain()

    override suspend fun checkIntegrity() {
        try {
            val orphans = gradeDao.findOrphans()
            if (orphans.isNotEmpty()) {
                db.withTransaction { gradeDao.deleteAll(orphans) }
                Timber.w("发现${orphans.size}条孤儿成绩记录，已自动清理")
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Timber.e(e, "数据完整性检查失败")
        }
    }

    // ── 事务内辅助 ───────────────────────────────────────────────────────────

    /**
     * 校验并解析落库目标（必须在事务内调用）：
     * 班级存在 → 答题卡存在 → 学生（当前名单）存在 → 查找/自动创建考试。
     */
    private suspend fun resolveTarget(submission: GradeSubmission): ResolvedTarget {
        val classId = submission.classId
        classDao.getClassById(classId)
            ?: return ResolvedTarget.Invalid("班级不存在")

        val paper = paperDao.getPaperById(submission.paperId)
            ?: return ResolvedTarget.Invalid("答题卡不存在")

        val rawStudentId = submission.studentId.trim()
        if (rawStudentId.isEmpty()) return ResolvedTarget.Invalid("学号不能为空")
        val normalizedStudentId = StudentRosterRules.normalizeStudentId(rawStudentId) ?: rawStudentId
        // 先按原值查（兼容旧库未补零学号），再按规范化两位学号查。
        val student = studentDao.getStudent(classId, rawStudentId)
            ?: studentDao.getStudent(classId, normalizedStudentId)
            ?: return ResolvedTarget.Invalid("学号 $normalizedStudentId 不存在于该班级")

        var exam = examDao.findByClassAndPaper(classId, submission.paperId)
        if (exam == null) {
            val totalStudents = studentDao.getCountByClass(classId)
            exam = ExamEntity(
                id = UUID.randomUUID().toString(),
                classId = classId,
                paperId = submission.paperId,
                paperTitle = paper.title,
                status = ExamProgress.statusName(gradedCount = 0, totalStudents = totalStudents),
                gradedCount = 0,
                totalStudents = totalStudents,
                createdAt = System.currentTimeMillis()
            )
            examDao.insert(exam)
            Timber.i("自动创建考试记录: classId=$classId, paperId=${submission.paperId}, totalStudents=$totalStudents")
        } else if (exam.paperTitle != paper.title) {
            // 考试标题以当前答题卡标题为准。
            exam = exam.copy(paperTitle = paper.title)
            examDao.update(exam)
        }

        // 姓名快照以当前名单为准；姓名被清空的极端旧数据回退到提交值。
        val snapshotName = student.name.trim().ifEmpty { submission.studentName.trim() }
        return ResolvedTarget.Ready(
            paper = paper,
            exam = exam,
            studentId = student.id,
            studentName = snapshotName
        )
    }

    private fun buildGradeEntity(target: ResolvedTarget.Ready, submission: GradeSubmission): GradeEntity =
        GradeEntity(
            id = UUID.randomUUID().toString(),
            examId = target.exam.id,
            studentId = target.studentId,
            studentName = target.studentName,
            score = submission.score,
            totalScore = submission.totalScore,
            studentAnswerJson = submission.studentAnswerJson,
            detailsJson = submission.detailsJson,
            correctCount = submission.correctCount,
            partialCount = submission.partialCount,
            wrongCount = submission.wrongCount,
            blankCount = submission.blankCount,
            createdAt = System.currentTimeMillis()
        )

    /** 按该考试当前成绩条数重算 gradedCount/status（并同步当前答题卡标题）。 */
    private suspend fun refreshExamProgress(exam: ExamEntity, paperTitle: String) {
        val gradedCount = gradeDao.getCountByExam(exam.id)
        val status = ExamProgress.statusName(gradedCount, exam.totalStudents)
        examDao.update(
            exam.copy(
                paperTitle = paperTitle,
                gradedCount = gradedCount,
                status = status
            )
        )
    }
}
