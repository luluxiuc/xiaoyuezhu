package com.xiaoyuezhu.app.ui.exam

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoyuezhu.app.domain.analytics.ExamAnalytics
import com.xiaoyuezhu.app.domain.analytics.ExamCsvExporter
import com.xiaoyuezhu.app.domain.analytics.ExamStats
import com.xiaoyuezhu.app.domain.model.Exam
import com.xiaoyuezhu.app.domain.model.Grade
import com.xiaoyuezhu.app.domain.model.GradedQuestion
import com.xiaoyuezhu.app.domain.model.Paper
import com.xiaoyuezhu.app.domain.repository.ClassRepository
import com.xiaoyuezhu.app.domain.repository.GradeRepository
import com.xiaoyuezhu.app.domain.repository.PaperRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.inject.Inject

/** 一条成绩 + 解析后的逐题明细 + 展示用姓名（当前名单优先，其次批改快照）。 */
data class GradeWithDetails(
    val grade: Grade,
    val questionResults: List<GradedQuestion>,
    val studentName: String
)

data class ExamDetailUiState(
    val exam: Exam? = null,
    val className: String = "",
    val grades: List<GradeWithDetails> = emptyList(),
    val stats: ExamStats = emptyExamStats(),
    val exportCsvPath: String? = null,
    val isLoading: Boolean = true,
    val isExporting: Boolean = false,
    val errorMessage: String? = null,
    val exportError: String? = null,
    /** 旧成绩缺少逐题快照、按当前答案键回退重算的条数（仅用于提示）。 */
    val legacyFallbackCount: Int = 0
)

private fun emptyExamStats(): ExamStats = ExamStats(
    gradedCount = 0,
    averageScore = 0.0,
    highestScore = 0.0,
    lowestScore = 0.0,
    passRate = 0.0,
    distribution = emptyList(),
    mostMissedQuestions = emptyList()
)

@HiltViewModel
class ExamViewModel @Inject constructor(
    private val gradeRepository: GradeRepository,
    private val classRepository: ClassRepository,
    private val paperRepository: PaperRepository,
    @ApplicationContext private val appContext: Context
) : ViewModel() {

    private val _uiState = MutableStateFlow(ExamDetailUiState())
    val uiState: StateFlow<ExamDetailUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    /**
     * 加载考试、班级名、当前名单与成绩流。
     * 成绩始终使用批改时快照（分数、计数、逐题 detailsJson）；仅旧数据缺少逐题明细时，
     * 才用当前答题卡答案键回退重算逐题圆点，分数与统计仍用 stored score。
     */
    fun loadExam(examId: String) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update {
                it.copy(isLoading = true, errorMessage = null, exportError = null)
            }
            try {
                val exam = gradeRepository.getExamById(examId)
                if (exam == null) {
                    _uiState.update {
                        it.copy(isLoading = false, errorMessage = "考试不存在或已删除")
                    }
                    return@launch
                }

                val className = classRepository.getClassById(exam.classId)
                    ?.name
                    ?.takeIf { it.isNotBlank() }
                    ?: "未知班级"
                // 当前名单：展示名优先用当前姓名；已删除学生回退到成绩里的姓名快照。
                val currentStudents = classRepository.getStudentsByClass(exam.classId)
                val currentNameById = currentStudents.associate { it.id to it.name }
                // 旧数据回退重算需要当前答题卡答案键；新成绩不会用到它。
                val paper: Paper? = paperRepository.getPaperById(exam.paperId)

                _uiState.update {
                    it.copy(exam = exam, className = className)
                }

                gradeRepository.getGradesByExam(examId).collect { grades ->
                    var legacyFallbackCount = 0
                    val resolved = grades.map { grade ->
                        val details = GradeDetailsSupport.resolve(grade, paper)
                        if (details.usedLegacyFallback) legacyFallbackCount++
                        GradeWithDetails(
                            grade = grade,
                            questionResults = details.questions,
                            studentName = currentNameById[grade.studentId]
                                ?: grade.studentName.takeIf { it.isNotBlank() }
                                ?: "未知"
                        )
                    }

                    // 按得分降序；并列按学号升序。
                    val sorted = resolved.sortedWith(
                        compareByDescending<GradeWithDetails> { it.grade.score }
                            .thenBy { it.grade.studentId }
                    )
                    val detailsByGradeId: Map<String, List<GradedQuestion>> =
                        sorted.associate { it.grade.id to it.questionResults }
                    // 统计口径统一交给 data-core 的 ExamAnalytics；分数一律用 stored score。
                    val stats = ExamAnalytics.analyze(
                        grades = grades,
                        detailsByGradeId = detailsByGradeId
                    )

                    _uiState.update {
                        it.copy(
                            grades = sorted,
                            stats = stats,
                            legacyFallbackCount = legacyFallbackCount,
                            isLoading = false,
                            errorMessage = null
                        )
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "加载考试成绩失败: ${e.message}")
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = "加载失败：${e.message ?: "未知错误"}"
                    )
                }
            }
        }
    }

    /**
     * 导出 CSV 到 cacheDir（带 UTF-8 BOM、清理过的文件名）。
     * 文件名：`grades_${sanitizedTitle}_${yyyyMMdd_HHmm}.csv`；成功后通过 exportCsvPath 交给界面分享。
     */
    fun exportCsv() {
        val snapshot = _uiState.value
        if (snapshot.isExporting) return
        if (snapshot.grades.isEmpty()) {
            _uiState.update { it.copy(exportError = "暂无可导出的成绩") }
            return
        }
        viewModelScope.launch {
            _uiState.update { it.copy(isExporting = true, exportError = null) }
            try {
                // 展示名以当前名单优先（已删除学生保留快照名）；CSV 的姓名列与界面一致。
                val gradesForCsv = snapshot.grades.map { gd ->
                    gd.grade.copy(studentName = gd.studentName)
                }
                val detailsByGradeId = snapshot.grades.associate { it.grade.id to it.questionResults }
                val csv = ExamCsvExporter.build(
                    grades = gradesForCsv,
                    detailsByGradeId = detailsByGradeId,
                    stats = snapshot.stats
                )
                val path = withContext(Dispatchers.IO) {
                    val safeTitle = sanitizeFileName(
                        snapshot.exam?.paperTitle?.takeIf { it.isNotBlank() } ?: "考试"
                    )
                    val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.CHINA).format(Date())
                    val file = File(appContext.cacheDir, "grades_${safeTitle}_${stamp}.csv")
                    // 契约：CSV 文本本身不带 BOM，写文件时补 UTF-8 BOM，便于 Excel 识别中文。
                    file.writeText("\uFEFF$csv", Charsets.UTF_8)
                    file.absolutePath
                }
                _uiState.update { it.copy(isExporting = false, exportCsvPath = path) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "导出 CSV 失败: ${e.message}")
                _uiState.update {
                    it.copy(
                        isExporting = false,
                        exportError = "导出失败：${e.message ?: "未知错误"}"
                    )
                }
            }
        }
    }

    /** 界面已发起分享（或分享失败）后清空一次性路径。 */
    fun clearExport() {
        _uiState.update { it.copy(exportCsvPath = null, isExporting = false) }
    }

    /** 分享 Intent 无法启动时回传错误（例如设备没有可用的分享目标）。 */
    fun onExportFailed(message: String) {
        _uiState.update {
            it.copy(isExporting = false, exportCsvPath = null, exportError = message)
        }
    }

    fun clearExportError() {
        _uiState.update { it.copy(exportError = null) }
    }

    /** 清理文件名中的保留字符与空白，保留中文/字母/数字，长度受限。 */
    private fun sanitizeFileName(raw: String): String {
        val cleaned = buildString {
            raw.trim().forEach { ch ->
                when {
                    ch.isLetterOrDigit() || ch == '-' || ch == '_' -> append(ch)
                    else -> append('_')
                }
            }
        }.trim('_').take(24)
        return cleaned.ifBlank { "考试" }
    }
}
