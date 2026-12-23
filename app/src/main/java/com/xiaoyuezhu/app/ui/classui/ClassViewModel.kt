package com.xiaoyuezhu.app.ui.classui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoyuezhu.app.domain.imports.StudentRosterRules
import com.xiaoyuezhu.app.domain.model.Exam
import com.xiaoyuezhu.app.domain.model.Student
import com.xiaoyuezhu.app.domain.repository.ClassRepository
import com.xiaoyuezhu.app.domain.repository.GradeRepository
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

/** 添加学生对话框的表单状态。 */
data class AddStudentForm(
    val id: String = "",
    val name: String = "",
    val error: String? = null,
    val saving: Boolean = false,
    /** 用户是否手动改过学号；用于避免仓库返回的“下一个可用学号”覆盖手动输入。 */
    val idEdited: Boolean = false,
)

/** 编辑学生对话框的表单状态。 */
data class EditStudentForm(
    val oldId: String = "",
    val id: String = "",
    val name: String = "",
    /** 该学生已有历史成绩时，学号锁定不可修改。 */
    val idLocked: Boolean = false,
    val error: String? = null,
    val saving: Boolean = false,
)

data class ClassDetailUiState(
    val classId: String = "",
    val className: String = "",
    val createdAt: Long? = null,
    val students: List<Student> = emptyList(),
    val exams: List<Exam> = emptyList(),
    /** 班级中存在历史成绩的学号（含已删除学生）。 */
    val historicalIds: Set<String> = emptySet(),
    val loading: Boolean = true,
    val notFound: Boolean = false,
    val loadError: String? = null,
    val selectedTab: Int = 0,
    val addForm: AddStudentForm? = null,
    val editForm: EditStudentForm? = null,
    val deleteTarget: Student? = null,
    val deletingStudent: Boolean = false,
    val deleteError: String? = null,
    val showDeleteClass: Boolean = false,
    val deletingClass: Boolean = false,
    val classDeleteError: String? = null,
    /** 一次性提示（Snackbar）；展示后调用 consumeMessage()。 */
    val message: String? = null,
    val messageIsError: Boolean = false,
    /** 班级删除成功后置位，由界面消费并返回上一页。 */
    val classDeleted: Boolean = false,
)

@HiltViewModel
class ClassDetailViewModel @Inject constructor(
    private val classRepository: ClassRepository,
    private val gradeRepository: GradeRepository,
) : ViewModel() {

    private val _uiState = MutableStateFlow(ClassDetailUiState())
    val uiState: StateFlow<ClassDetailUiState> = _uiState.asStateFlow()

    private var classId: String = ""
    private var loadJob: Job? = null

    // ── 加载 ──────────────────────────────────────────────────────────────

    fun loadClass(id: String) {
        if (classId == id && loadJob?.isActive == true) return
        classId = id
        loadJob?.cancel()
        _uiState.value = ClassDetailUiState(classId = id, loading = true)
        loadJob = viewModelScope.launch {
            try {
                val cls = classRepository.getClassById(id)
                if (cls == null) {
                    _uiState.update { it.copy(loading = false, notFound = true) }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        className = cls.name,
                        createdAt = cls.createdAt,
                        loading = false,
                        notFound = false,
                        loadError = null,
                    )
                }
                coroutineScope {
                    launch {
                        classRepository.getStudentsByClassFlow(id).collect { students ->
                            _uiState.update { it.copy(students = students.sortedForDisplay()) }
                        }
                    }
                    launch {
                        gradeRepository.getExamsByClass(id).collect { exams ->
                            _uiState.update { it.copy(exams = exams) }
                        }
                    }
                    launch {
                        classRepository.getStudentIdsWithGradesFlow(id).collect { ids ->
                            _uiState.update { it.copy(historicalIds = ids) }
                        }
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _uiState.update {
                    it.copy(
                        loading = false,
                        loadError = e.message?.takeIf { msg -> msg.isNotBlank() } ?: "加载班级失败，请重试",
                    )
                }
            }
        }
    }

    fun retryLoad() {
        if (classId.isNotBlank()) loadClass(classId)
    }

    fun selectTab(index: Int) {
        _uiState.update { it.copy(selectedTab = index.coerceIn(0, 1)) }
    }

    fun consumeMessage() {
        _uiState.update { it.copy(message = null, messageIsError = false) }
    }

    fun consumeClassDeleted() {
        _uiState.update { it.copy(classDeleted = false) }
    }

    // ── 添加学生 ──────────────────────────────────────────────────────────

    fun showAddStudent() {
        val snapshot = _uiState.value
        if (snapshot.addForm != null || snapshot.loading) return
        val existingIds = snapshot.students.map { it.id }.toSet()
        val localNext = nextAvailableId(existingIds, snapshot.historicalIds)
        _uiState.update {
            it.copy(
                addForm = AddStudentForm(
                    id = localNext,
                    error = if (localNext.isEmpty()) "学号 01–99 均已占用或存在历史成绩，暂无可用学号" else null,
                )
            )
        }
        // 以仓库的“最小可用学号”为准（会同时避开当前名单与历史成绩学号）。
        viewModelScope.launch {
            val repoNext = runCatching { classRepository.getNextStudentId(classId) }.getOrNull() ?: return@launch
            _uiState.update { state ->
                val form = state.addForm
                if (form != null && !form.idEdited && !form.saving && form.id == localNext) {
                    state.copy(addForm = form.copy(id = repoNext, error = null))
                } else {
                    state
                }
            }
        }
    }

    fun updateAddId(value: String) {
        _uiState.update { state ->
            val form = state.addForm ?: return@update state
            state.copy(
                addForm = form.copy(
                    id = value.take(3),
                    idEdited = true,
                    error = null,
                )
            )
        }
    }

    fun updateAddName(value: String) {
        _uiState.update { state ->
            val form = state.addForm ?: return@update state
            state.copy(addForm = form.copy(name = value, error = null))
        }
    }

    fun cancelAddStudent() {
        if (_uiState.value.addForm?.saving == true) return
        _uiState.update { it.copy(addForm = null) }
    }

    fun saveAddStudent() {
        val state = _uiState.value
        val form = state.addForm ?: return
        if (form.saving || state.deletingStudent || state.deletingClass) return

        val name = form.name.trim()
        val nameLength = name.codePointCount(0, name.length)
        val (normalizedId, idError) = normalizeStudentId(form.id)
        val existingIds = state.students.map { it.id }.toSet()
        val error = when {
            idError != null -> idError
            name.isEmpty() -> "请输入学生姓名"
            nameLength > MAX_NAME_LENGTH -> "姓名不能超过 $MAX_NAME_LENGTH 个字（当前 $nameLength 个）"
            normalizedId != null && normalizedId in existingIds -> "学号 $normalizedId 已被占用，请更换学号"
            normalizedId != null && normalizedId in state.historicalIds -> "学号 $normalizedId 已有历史成绩，不可复用"
            else -> null
        }
        if (error != null || normalizedId == null) {
            _uiState.update { it.copy(addForm = form.copy(error = error ?: "学号无效，请检查后重试")) }
            return
        }

        _uiState.update { it.copy(addForm = form.copy(saving = true, error = null)) }
        viewModelScope.launch {
            try {
                classRepository.addStudent(
                    classId,
                    Student(id = normalizedId, name = name, classId = classId),
                )
                _uiState.update { current ->
                    current.copy(
                        addForm = null,
                        message = "已添加学生 $normalizedId $name",
                        messageIsError = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = errorMessage(e, "添加学生失败，请重试")
                _uiState.update { current ->
                    current.copy(addForm = current.addForm?.copy(saving = false, error = msg))
                }
            }
        }
    }

    // ── 编辑学生 ──────────────────────────────────────────────────────────

    fun startEditStudent(student: Student) {
        val state = _uiState.value
        if (state.editForm != null || state.deletingStudent) return
        val locked = student.id in state.historicalIds
        _uiState.update {
            it.copy(
                editForm = EditStudentForm(
                    oldId = student.id,
                    id = student.id,
                    name = student.name,
                    idLocked = locked,
                )
            )
        }
    }

    fun updateEditId(value: String) {
        _uiState.update { state ->
            val form = state.editForm ?: return@update state
            if (form.idLocked) return@update state
            state.copy(editForm = form.copy(id = value.take(3), error = null))
        }
    }

    fun updateEditName(value: String) {
        _uiState.update { state ->
            val form = state.editForm ?: return@update state
            state.copy(editForm = form.copy(name = value, error = null))
        }
    }

    fun cancelEditStudent() {
        if (_uiState.value.editForm?.saving == true) return
        _uiState.update { it.copy(editForm = null) }
    }

    fun saveEditStudent() {
        val state = _uiState.value
        val form = state.editForm ?: return
        if (form.saving || state.deletingStudent || state.deletingClass) return

        val name = form.name.trim()
        val nameLength = name.codePointCount(0, name.length)
        var newId = form.oldId
        var error: String? = null
        if (name.isEmpty()) {
            error = "请输入学生姓名"
        } else if (nameLength > MAX_NAME_LENGTH) {
            error = "姓名不能超过 $MAX_NAME_LENGTH 个字（当前 $nameLength 个）"
        }
        if (error == null && !form.idLocked) {
            val (normalizedId, idError) = normalizeStudentId(form.id)
            if (idError != null || normalizedId == null) {
                error = idError ?: "学号无效，请检查后重试"
            } else {
                newId = normalizedId
                if (newId != form.oldId) {
                    val occupiedByOther = state.students.any { it.id == newId && it.id != form.oldId }
                    when {
                        occupiedByOther -> error = "学号 $newId 已被占用，请更换学号"
                        newId in state.historicalIds -> error = "学号 $newId 已有历史成绩，不可复用"
                    }
                }
            }
        }
        if (error != null) {
            _uiState.update { it.copy(editForm = form.copy(error = error)) }
            return
        }

        val targetId = newId
        _uiState.update { it.copy(editForm = form.copy(saving = true, error = null)) }
        viewModelScope.launch {
            try {
                classRepository.updateStudent(classId, form.oldId, targetId, name)
                val msg = if (targetId != form.oldId) {
                    "已更新学生：学号 ${form.oldId} → $targetId"
                } else {
                    "已保存学生信息"
                }
                _uiState.update { current ->
                    current.copy(
                        editForm = null,
                        message = msg,
                        messageIsError = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = errorMessage(e, "保存学生信息失败，请重试")
                _uiState.update { current ->
                    current.copy(editForm = current.editForm?.copy(saving = false, error = msg))
                }
            }
        }
    }

    // ── 删除学生 ──────────────────────────────────────────────────────────

    fun requestDeleteStudent(student: Student) {
        val state = _uiState.value
        if (state.deleteTarget != null || state.deletingStudent) return
        _uiState.update { it.copy(deleteTarget = student, deleteError = null) }
    }

    fun cancelDeleteStudent() {
        if (_uiState.value.deletingStudent) return
        _uiState.update { it.copy(deleteTarget = null, deleteError = null) }
    }

    fun confirmDeleteStudent() {
        val state = _uiState.value
        val target = state.deleteTarget ?: return
        if (state.deletingStudent) return
        val hadGrades = target.id in state.historicalIds
        _uiState.update { it.copy(deletingStudent = true, deleteError = null) }
        viewModelScope.launch {
            try {
                classRepository.deleteStudent(classId, target.id)
                val msg = if (hadGrades) {
                    "已删除学生 ${target.id} ${target.name}，历史成绩已保留"
                } else {
                    "已删除学生 ${target.id} ${target.name}"
                }
                _uiState.update {
                    it.copy(
                        deleteTarget = null,
                        deletingStudent = false,
                        deleteError = null,
                        message = msg,
                        messageIsError = false,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = errorMessage(e, "删除学生失败，请重试")
                _uiState.update {
                    it.copy(deletingStudent = false, deleteError = msg)
                }
            }
        }
    }

    // ── 删除班级 ──────────────────────────────────────────────────────────

    fun requestDeleteClass() {
        if (_uiState.value.showDeleteClass || _uiState.value.deletingClass) return
        _uiState.update { it.copy(showDeleteClass = true, classDeleteError = null) }
    }

    fun cancelDeleteClass() {
        if (_uiState.value.deletingClass) return
        _uiState.update { it.copy(showDeleteClass = false, classDeleteError = null) }
    }

    fun confirmDeleteClass() {
        val state = _uiState.value
        if (state.deletingClass || state.classDeleted) return
        if (state.deleteTarget != null) return
        _uiState.update { it.copy(deletingClass = true, classDeleteError = null) }
        viewModelScope.launch {
            try {
                classRepository.deleteClass(classId)
                _uiState.update {
                    it.copy(
                        deletingClass = false,
                        showDeleteClass = false,
                        classDeleteError = null,
                        classDeleted = true,
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                val msg = errorMessage(e, "删除班级失败，请重试")
                _uiState.update {
                    it.copy(deletingClass = false, classDeleteError = msg)
                }
            }
        }
    }
}

// ── 纯逻辑辅助（可单测）──────────────────────────────────────────────────

internal const val MAX_NAME_LENGTH = 20

/**
 * 学号输入规范化：允许 `1`、`01`、`001`、全角数字等写法，规范为两位 `01..99`；
 * 非法（空 / 00 / 越界 / 非数字）时返回中文错误。规则与导入解析、仓库校验共用
 * [StudentRosterRules]，保证“对话框提示 = 仓库报错”一致。
 */
internal fun normalizeStudentId(raw: String): Pair<String?, String?> =
    try {
        StudentRosterRules.validateStudentId(raw) to null
    } catch (e: IllegalArgumentException) {
        null to (e.message?.takeIf { it.isNotBlank() } ?: "学号无效，请使用 01–99 的两位数字")
    }

/** 01..99 中最小可用学号：避开当前名单与历史成绩学号；无可用时返回空串。 */
internal fun nextAvailableId(existingIds: Set<String>, historicalIds: Set<String>): String =
    StudentRosterRules.minAvailableStudentId(existingIds + historicalIds) ?: ""

internal fun List<Student>.sortedForDisplay(): List<Student> =
    sortedWith(compareBy<Student>({ it.id.toIntOrNull() ?: Int.MAX_VALUE }, { it.id }))

private fun errorMessage(e: Exception, fallback: String): String =
    (e as? IllegalArgumentException)?.message?.takeIf { it.isNotBlank() } ?: fallback
