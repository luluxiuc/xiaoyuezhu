package com.xiaoyuezhu.app.ui.home

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoyuezhu.app.domain.model.Class
import com.xiaoyuezhu.app.domain.model.Paper
import com.xiaoyuezhu.app.domain.repository.ClassRepository
import com.xiaoyuezhu.app.domain.repository.PaperRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import timber.log.Timber
import javax.inject.Inject

data class HomeUiState(
    val papers: List<Paper> = emptyList(),
    val classes: List<Class> = emptyList(),
    val paperCount: Int = 0,
    val classCount: Int = 0,
    val calibratedCount: Int = 0,
    val isLoading: Boolean = true,
    // 新建班级对话框
    val showCreateClassDialog: Boolean = false,
    val newClassName: String = "",
    val createError: String? = null,
    val isCreatingClass: Boolean = false,
    // 单张答题卡删除确认
    val pendingDeletePaper: Paper? = null,
    val isDeletingPaper: Boolean = false,
    // 一次性提示（Snackbar）
    val message: String? = null
)

@HiltViewModel
class HomeViewModel @Inject constructor(
    private val paperRepository: PaperRepository,
    private val classRepository: ClassRepository
) : ViewModel() {

    private val _uiState = MutableStateFlow(HomeUiState())
    val uiState: StateFlow<HomeUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            combine(
                paperRepository.getAllPapers(),
                classRepository.getAllClasses()
            ) { papers, classes -> papers to classes }
                .catch { e ->
                    Timber.e(e, "加载首页数据失败")
                    _uiState.update {
                        it.copy(isLoading = false, message = "加载数据失败，请稍后重试")
                    }
                }
                .collect { (papers, classes) ->
                    _uiState.update { current ->
                        current.copy(
                            papers = papers,
                            classes = classes,
                            paperCount = papers.size,
                            classCount = classes.size,
                            calibratedCount = papers.count { it.masterJson.isNotBlank() },
                            isLoading = false,
                            // 若待删除的答题卡已不存在（例如在别处被删除），自动收起确认框
                            pendingDeletePaper = current.pendingDeletePaper?.let { pending ->
                                papers.firstOrNull { it.id == pending.id }
                            }
                        )
                    }
                }
        }
    }

    // ── 新建班级 ──────────────────────────────────────────────────────────

    fun showCreateClassDialog() {
        _uiState.update {
            it.copy(showCreateClassDialog = true, newClassName = "", createError = null)
        }
    }

    fun hideCreateClassDialog() {
        if (_uiState.value.isCreatingClass) return
        _uiState.update {
            it.copy(showCreateClassDialog = false, newClassName = "", createError = null)
        }
    }

    fun updateNewClassName(name: String) {
        _uiState.update { current ->
            current.copy(
                newClassName = name,
                createError = liveClassNameError(name, current.classes)
            )
        }
    }

    fun createClass() {
        val current = _uiState.value
        if (current.isCreatingClass) return
        val name = current.newClassName.trim()
        val error = classNameError(name, current.classes)
        if (error != null) {
            _uiState.update { it.copy(createError = error) }
            return
        }
        _uiState.update { it.copy(isCreatingClass = true, createError = null) }
        viewModelScope.launch {
            try {
                classRepository.saveClass(Class(name = name))
                Timber.i("创建班级: $name")
                _uiState.update {
                    it.copy(
                        showCreateClassDialog = false,
                        newClassName = "",
                        createError = null,
                        isCreatingClass = false,
                        message = "已创建班级「$name」"
                    )
                }
            } catch (e: Exception) {
                Timber.e(e, "创建班级失败")
                _uiState.update {
                    it.copy(
                        isCreatingClass = false,
                        createError = "创建失败，请稍后重试"
                    )
                }
            }
        }
    }

    /** 输入时的即时校验：空输入不报错（提交时再提示），超长 / 重名立即提示。 */
    private fun liveClassNameError(raw: String, classes: List<Class>): String? {
        val name = raw.trim()
        if (name.isEmpty()) return null
        if (name.length > MAX_CLASS_NAME_LENGTH) return "班级名称不能超过 $MAX_CLASS_NAME_LENGTH 个字"
        if (classes.any { it.name.trim() == name }) return "已存在同名班级，请换一个名称"
        return null
    }

    /** 提交时的完整校验。 */
    private fun classNameError(name: String, classes: List<Class>): String? = when {
        name.isEmpty() -> "请输入班级名称"
        name.length > MAX_CLASS_NAME_LENGTH -> "班级名称不能超过 $MAX_CLASS_NAME_LENGTH 个字"
        classes.any { it.name.trim() == name } -> "已存在同名班级，请换一个名称"
        else -> null
    }

    // ── 删除答题卡（逐张确认） ────────────────────────────────────────────

    fun requestDeletePaper(paper: Paper) {
        _uiState.update { it.copy(pendingDeletePaper = paper) }
    }

    fun cancelDeletePaper() {
        if (_uiState.value.isDeletingPaper) return
        _uiState.update { it.copy(pendingDeletePaper = null) }
    }

    fun confirmDeletePaper() {
        val current = _uiState.value
        val target = current.pendingDeletePaper ?: return
        if (current.isDeletingPaper) return
        _uiState.update { it.copy(isDeletingPaper = true) }
        viewModelScope.launch {
            try {
                paperRepository.deletePaper(target.id)
                Timber.i("答题卡已删除: ${target.id}")
                _uiState.update {
                    it.copy(
                        pendingDeletePaper = null,
                        isDeletingPaper = false,
                        message = "已删除答题卡「${target.title.ifBlank { "未命名答题卡" }}」"
                    )
                }
            } catch (e: Exception) {
                Timber.e(e, "删除答题卡失败")
                _uiState.update {
                    it.copy(
                        pendingDeletePaper = null,
                        isDeletingPaper = false,
                        message = "删除失败，请稍后重试"
                    )
                }
            }
        }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null) }
    }

    private companion object {
        const val MAX_CLASS_NAME_LENGTH = 20
    }
}
