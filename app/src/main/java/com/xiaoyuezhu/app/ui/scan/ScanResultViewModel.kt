package com.xiaoyuezhu.app.ui.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoyuezhu.app.domain.model.Exam
import com.xiaoyuezhu.app.domain.model.Grade
import com.xiaoyuezhu.app.domain.model.GradedQuestion
import com.xiaoyuezhu.app.domain.repository.GradeRepository
import com.xiaoyuezhu.app.domain.repository.PaperRepository
import com.xiaoyuezhu.app.ui.exam.GradeDetailsSupport
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/**
 * 批改结果页状态：按路由参数 examId + studentId 读取成绩快照与考试信息。
 * 继续批改所需 classId / paperId 均来自 exam（不额外依赖路由参数）。
 */
data class ScanResultUiState(
    val isLoading: Boolean = true,
    val grade: Grade? = null,
    val exam: Exam? = null,
    val questions: List<GradedQuestion> = emptyList(),
    val studentName: String = "未知",
    val error: String? = null
) {
    /** 继续批改：班级 id（来自考试）。 */
    val classId: String get() = exam?.classId ?: ""

    /** 继续批改：答题卡 id（来自考试）。 */
    val paperId: String get() = exam?.paperId ?: ""
}

@HiltViewModel
class ScanResultViewModel @Inject constructor(
    private val gradeRepository: GradeRepository,
    private val paperRepository: PaperRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(ScanResultUiState())
    val uiState: StateFlow<ScanResultUiState> = _uiState.asStateFlow()

    private var loadJob: Job? = null

    /**
     * 读取成绩（含逐题快照）与考试。
     * 正常路径：批改时写入的 `detailsJson` 快照优先；仅当快照缺失（旧数据/异常）时，
     * 才用当前答题卡答案键回退重算逐题圆点，得分与计数仍用成绩记录中的 stored 值。
     */
    fun load(examId: String, studentId: String) {
        loadJob?.cancel()
        loadJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, error = null) }
            try {
                val grade = gradeRepository.getGrade(examId, studentId)
                if (grade == null) {
                    _uiState.update {
                        it.copy(isLoading = false, error = "未找到该学生的成绩记录")
                    }
                    return@launch
                }
                val exam = gradeRepository.getExamById(examId)
                if (exam == null) {
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            grade = grade,
                            error = "考试不存在或已删除"
                        )
                    }
                    return@launch
                }
                // 新成绩自带逐题快照；paper 只在旧数据回退重算时使用。
                val paper = paperRepository.getPaperById(exam.paperId)
                val details = GradeDetailsSupport.resolve(grade, paper)
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        grade = grade,
                        exam = exam,
                        questions = details.questions,
                        studentName = grade.studentName.takeIf { name -> name.isNotBlank() } ?: "未知",
                        error = null
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Timber.e(e, "加载批改结果失败: ${e.message}")
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        error = "加载失败：${e.message ?: "未知错误"}"
                    )
                }
            }
        }
    }
}
