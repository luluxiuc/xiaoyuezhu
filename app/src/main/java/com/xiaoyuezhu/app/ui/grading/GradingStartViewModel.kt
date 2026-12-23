package com.xiaoyuezhu.app.ui.grading

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoyuezhu.app.domain.repository.ClassRepository
import com.xiaoyuezhu.app.domain.repository.GradeRepository
import com.xiaoyuezhu.app.domain.repository.PaperRepository
import com.xiaoyuezhu.app.ui.home.toSummary
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

/** “开始批改”页的班级选项（只读展示，不在此处做班级 CRUD）。 */
data class GradingClassItem(
    val id: String,
    val name: String,
    val examCount: Int,
    val createdAt: Long
)

/** “开始批改”页的答题卡选项。仅 isCalibrated 为 true 的答题卡可被选中。 */
data class GradingPaperItem(
    val id: String,
    val title: String,
    val questionCount: Int,
    val totalScore: Double,
    val multiSelectCount: Int,
    val isCalibrated: Boolean,
    val createdAt: Long
)

data class GradingStartUiState(
    val classes: List<GradingClassItem> = emptyList(),
    val papers: List<GradingPaperItem> = emptyList(),
    val selectedClassId: String? = null,
    val selectedPaperId: String? = null,
    val isLoading: Boolean = true,
    val errorMessage: String? = null
) {
    val selectedClass: GradingClassItem?
        get() = classes.firstOrNull { it.id == selectedClassId }

    val selectedPaper: GradingPaperItem?
        get() = papers.firstOrNull { it.id == selectedPaperId }

    val calibratedPaperCount: Int
        get() = papers.count { it.isCalibrated }

    val uncalibratedPaperCount: Int
        get() = papers.count { !it.isCalibrated }

    val canStart: Boolean
        get() = selectedClass != null && selectedPaper?.isCalibrated == true
}

/**
 * 开始批改页：只负责选班级 + 选已校准答题卡 + 开始实时批改。
 * 班级的新建 / 删除 / 学生管理统一在首页“班级”Tab 的班级详情中完成。
 */
@HiltViewModel
class GradingStartViewModel @Inject constructor(
    private val paperRepository: PaperRepository,
    private val classRepository: ClassRepository,
    private val gradeRepository: GradeRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(GradingStartUiState())
    val uiState: StateFlow<GradingStartUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                classRepository.getAllClasses(),
                paperRepository.getAllPapers(),
                examCountsFlow()
            ) { classes, papers, examCounts -> Triple(classes, papers, examCounts) }
                .catch { e ->
                    Timber.e(e, "加载批改页数据失败")
                    _uiState.update {
                        it.copy(
                            isLoading = false,
                            errorMessage = "加载班级与答题卡失败，请返回首页后重试"
                        )
                    }
                }
                .collect { (classes, papers, examCounts) ->
                    _uiState.update { current ->
                        val classItems = classes.map { cls ->
                            GradingClassItem(
                                id = cls.id,
                                name = cls.name,
                                examCount = examCounts[cls.id] ?: 0,
                                createdAt = cls.createdAt
                            )
                        }
                        val paperItems = papers.map { paper ->
                            val summary = paper.toSummary()
                            GradingPaperItem(
                                id = paper.id,
                                title = paper.title,
                                questionCount = summary.questionCount,
                                totalScore = summary.totalScore,
                                multiSelectCount = summary.multiSelectCount,
                                isCalibrated = paper.masterJson.isNotBlank(),
                                createdAt = paper.createdAt
                            )
                        }.sortedByDescending { it.isCalibrated }

                        // 保持用户选择；若失效（被删除 / 取消校准 / 首次进入）则回退到第一个可用项
                        val selectedClassId = current.selectedClassId
                            ?.takeIf { id -> classItems.any { it.id == id } }
                            ?: classItems.firstOrNull()?.id
                        val selectedPaperId = current.selectedPaperId
                            ?.takeIf { id -> paperItems.any { it.id == id && it.isCalibrated } }
                            ?: paperItems.firstOrNull { it.isCalibrated }?.id

                        current.copy(
                            classes = classItems,
                            papers = paperItems,
                            selectedClassId = selectedClassId,
                            selectedPaperId = selectedPaperId,
                            isLoading = false,
                            errorMessage = null
                        )
                    }
                }
        }
    }

    /** 每个班级已有的考试场数；班级变化时自动重新订阅。 */
    @OptIn(ExperimentalCoroutinesApi::class)
    private fun examCountsFlow(): Flow<Map<String, Int>> =
        classRepository.getAllClasses().flatMapLatest { classes ->
            if (classes.isEmpty()) {
                flowOf<Map<String, Int>>(emptyMap())
            } else {
                val flows: List<Flow<Pair<String, Int>>> = classes.map { cls ->
                    gradeRepository.getExamsByClass(cls.id).map { exams -> cls.id to exams.size }
                }
                combine(flows) { pairs -> pairs.toMap() }
            }
        }

    fun selectClass(classId: String) {
        if (_uiState.value.classes.none { it.id == classId }) return
        _uiState.update { it.copy(selectedClassId = classId) }
    }

    fun selectPaper(paperId: String) {
        val paper = _uiState.value.papers.firstOrNull { it.id == paperId } ?: return
        // 未校准的答题卡不可选；界面上已禁用，这里再做一次兜底
        if (!paper.isCalibrated) return
        _uiState.update { it.copy(selectedPaperId = paperId) }
    }
}
