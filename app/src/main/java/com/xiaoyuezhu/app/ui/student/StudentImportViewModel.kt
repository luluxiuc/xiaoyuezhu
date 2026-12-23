package com.xiaoyuezhu.app.ui.student

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoyuezhu.app.domain.imports.StudentImportPreview
import com.xiaoyuezhu.app.domain.imports.StudentImportParser
import com.xiaoyuezhu.app.domain.model.Student
import com.xiaoyuezhu.app.domain.repository.ClassRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import javax.inject.Inject

data class StudentImportUiState(
    val classId: String = "",
    val className: String = "",
    /** 输入框 / 文件解析出的原始文本。 */
    val text: String = "",
    /** 实时解析预览；随 text 或班级名单变化。 */
    val preview: StudentImportPreview = StudentImportPreview(
        students = emptyList(),
        issues = emptyList(),
        duplicateNames = emptyList(),
        autoAssignedCount = 0,
    ),
    /** 当前班级名单人数。 */
    val existingCount: Int = 0,
    /** 当前名单学号（用于解析时判重与自动分配）。 */
    val existingIds: Set<String> = emptySet(),
    /** 已有历史成绩的学号（含已删除学生，不可复用）。 */
    val historicalIds: Set<String> = emptySet(),
    val importing: Boolean = false,
    val error: String? = null,
    val loaded: Boolean = false,
    val classNotFound: Boolean = false,
    val loadError: String? = null,
    val loadingFile: Boolean = false,
    val fileName: String? = null,
    /** 导入成功后置位，由界面消费并回调 onImported()。 */
    val imported: Boolean = false,
    val importedCount: Int = 0,
)

@HiltViewModel
class StudentImportViewModel @Inject constructor(
    private val classRepository: ClassRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(StudentImportUiState())
    val uiState: StateFlow<StudentImportUiState> = _uiState.asStateFlow()

    private var classId: String = ""
    private var loadJob: Job? = null
    private var fileJob: Job? = null

    // ── 加载班级 + 当前名单 + 历史成绩学号 ────────────────────────────────

    fun load(classId: String, force: Boolean = false) {
        if (!force && this.classId == classId && _uiState.value.loaded) return
        this.classId = classId
        loadJob?.cancel()
        fileJob?.cancel()
        _uiState.update {
            it.copy(
                classId = classId,
                loaded = false,
                classNotFound = false,
                loadError = null,
                error = null,
                importing = false,
                loadingFile = false,
                imported = false,
            )
        }
        loadJob = viewModelScope.launch {
            try {
                val cls = classRepository.getClassById(classId)
                if (cls == null) {
                    _uiState.update {
                        it.copy(
                            className = "",
                            loaded = true,
                            classNotFound = true,
                            loadError = null,
                        )
                    }
                    return@launch
                }
                val students = classRepository.getStudentsByClass(classId)
                val historicalIds = classRepository.getStudentIdsWithGrades(classId)
                val existingIds = students.map { it.id }.toSet()
                _uiState.update { state ->
                    state.copy(
                        className = cls.name,
                        existingCount = students.size,
                        existingIds = existingIds,
                        historicalIds = historicalIds,
                        preview = StudentImportParser.parse(state.text, existingIds, historicalIds),
                        loaded = true,
                        classNotFound = false,
                        loadError = null,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loaded = true,
                        loadError = e.message?.takeIf { msg -> msg.isNotBlank() } ?: "加载班级信息失败，请重试",
                    )
                }
            }
        }
    }

    // ── 文本输入 / 文件读取 ───────────────────────────────────────────────

    fun updateText(text: String) {
        if (_uiState.value.importing) return
        _uiState.update { state ->
            state.copy(
                text = text,
                preview = StudentImportParser.parse(text, state.existingIds, state.historicalIds),
                error = null,
                // 手动编辑/粘贴后不再对应原文件，清除“已读取：文件名”提示。
                fileName = null,
            )
        }
    }

    fun clearText() {
        if (_uiState.value.importing) return
        _uiState.update { state ->
            state.copy(
                text = "",
                preview = StudentImportParser.parse("", state.existingIds, state.historicalIds),
                error = null,
                fileName = null,
            )
        }
    }

    /** 选择文件后、读取字节前调用：进入“读取中”状态并清除旧错误。 */
    fun beginFileLoad() {
        val state = _uiState.value
        if (!state.loaded || state.classNotFound || state.importing || state.loadingFile) return
        _uiState.update { it.copy(loadingFile = true, error = null) }
    }

    /**
     * 读取到文件字节后调用：在后台线程用 [StudentImportParser.decodeBytes] 解码
     * （UTF-8 BOM / UTF-8 / GBK 回退），随后整体替换输入框文本并重新解析预览。
     */
    fun loadBytes(bytes: ByteArray, fileName: String? = null) {
        val state = _uiState.value
        if (!state.loaded || state.importing) {
            _uiState.update { it.copy(loadingFile = false) }
            return
        }
        fileJob?.cancel()
        _uiState.update { it.copy(loadingFile = true, error = null, fileName = fileName ?: it.fileName) }
        fileJob = viewModelScope.launch {
            val decoded = try {
                withContext(Dispatchers.Default) { StudentImportParser.decodeBytes(bytes) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loadingFile = false,
                        error = "文件解析失败：${e.message ?: "请确认文件为 CSV 或 TXT 文本"}",
                    )
                }
                return@launch
            }
            _uiState.update { current ->
                current.copy(
                    text = decoded,
                    preview = StudentImportParser.parse(decoded, current.existingIds, current.historicalIds),
                    loadingFile = false,
                    error = null,
                    fileName = fileName ?: current.fileName,
                )
            }
        }
    }

    fun onFileReadError(message: String) {
        _uiState.update { it.copy(loadingFile = false, error = message) }
    }

    // ── 导入 ──────────────────────────────────────────────────────────────

    fun importStudents() {
        val state = _uiState.value
        if (state.importing || !state.loaded || state.classNotFound || state.loadError != null) return
        if (!state.preview.canImport) return
        val students = state.preview.students.map { Student(id = it.id, name = it.name, classId = state.classId) }
        if (students.isEmpty()) return
        val targetClassId = state.classId
        _uiState.update { it.copy(importing = true, error = null) }
        viewModelScope.launch {
            try {
                classRepository.addStudents(targetClassId, students)
                _uiState.update {
                    it.copy(
                        importing = false,
                        error = null,
                        imported = true,
                        importedCount = students.size,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val message = (e as? IllegalArgumentException)?.message?.takeIf { it.isNotBlank() }
                    ?: "导入失败：${e.message?.takeIf { it.isNotBlank() } ?: "请重试"}"
                // 名单可能在页面停留期间发生变化：重新拉取当前名单与历史成绩学号，
                // 刷新预览，使冲突行出现在错误列表中。
                val existingIds = runCatching {
                    classRepository.getStudentsByClass(targetClassId).map { it.id }.toSet()
                }.getOrDefault(state.existingIds)
                val historicalIds = runCatching {
                    classRepository.getStudentIdsWithGrades(targetClassId)
                }.getOrDefault(state.historicalIds)
                _uiState.update { current ->
                    current.copy(
                        importing = false,
                        error = message,
                        existingIds = existingIds,
                        historicalIds = historicalIds,
                        existingCount = existingIds.size,
                        preview = StudentImportParser.parse(current.text, existingIds, historicalIds),
                    )
                }
            }
        }
    }
}
