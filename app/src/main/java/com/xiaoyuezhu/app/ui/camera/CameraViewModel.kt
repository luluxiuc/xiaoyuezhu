package com.xiaoyuezhu.app.ui.camera

import androidx.camera.core.ImageProxy
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoyuezhu.app.domain.model.AnswerItemJson
import com.xiaoyuezhu.app.domain.model.Grade
import com.xiaoyuezhu.app.domain.model.MasterTemplate
import com.xiaoyuezhu.app.domain.model.Paper
import com.xiaoyuezhu.app.domain.model.TemplateJson
import com.xiaoyuezhu.app.domain.repository.ClassRepository
import com.xiaoyuezhu.app.domain.repository.GradeRepository
import com.xiaoyuezhu.app.domain.repository.GradeSubmission
import com.xiaoyuezhu.app.domain.repository.PaperRepository
import com.xiaoyuezhu.app.domain.repository.SaveGradeResult
import com.xiaoyuezhu.app.grader.AnswerKeyMatcher
import com.xiaoyuezhu.app.grader.AnswerMismatch
import com.xiaoyuezhu.app.grader.GradeEngine
import com.xiaoyuezhu.app.scanner.ScanFrameResult
import com.xiaoyuezhu.app.scanner.ScanProcessor
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import timber.log.Timber
import javax.inject.Inject

enum class ScanStatus { IDLE, SEARCHING, PROCESSING, CALIBRATION_REVIEW, SUCCESS, CALIBRATED, DUPLICATE, ERROR }

/**
 * 校准结果核对数据：当标准卷识别答案与答题卡预设答案不一致时进入
 * [ScanStatus.CALIBRATION_REVIEW]，由老师显式选择处理方式（绝不静默覆盖答案）。
 */
data class CalibrationReview(
    val masterJson: String,
    val detectedAnswerJson: String,
    val detectedAnswers: List<AnswerItemJson>,
    val presetAnswers: List<AnswerItemJson>,
    val mismatches: List<AnswerMismatch>,
    val questionCount: Int,
    val matchedBubbles: Int,
    val totalBubbles: Int
)

data class CameraUiState(
    val status: ScanStatus = ScanStatus.IDLE,
    val classId: String = "",
    val paperId: String = "",
    val isCalibration: Boolean = false,
    val borderFound: Boolean = false,
    val triggerProgress: Int = 0,
    val studentId: String = "",
    val studentName: String = "",
    val score: Double = 0.0,
    val totalScore: Double = 0.0,
    val correctCount: Int = 0,
    val partialCount: Int = 0,
    val wrongCount: Int = 0,
    val blankCount: Int = 0,
    val examId: String = "",
    val errorMessage: String? = null,
    val review: CalibrationReview? = null,
    val duplicateGrade: Grade? = null,
    val pendingSubmission: GradeSubmission? = null,
    val infoMessage: String? = null
)

/**
 * 相机流程 ViewModel：校准（标准卷）与实时批改共用。
 *
 * 关键约定：
 * - 校准只负责定位气泡 + 识别标准卷填涂；预设答案以答题卡编辑页为唯一来源。
 *   识别与预设不一致时进入 [ScanStatus.CALIBRATION_REVIEW]，不保存任何内容，
 *   等待 [applyCalibrationKeepPreset] / [applyCalibrationUseDetected] / [rescanCalibration]。
 * - 扫描时逐帧分析在后台单线程执行（由 CameraScreen 的 analyzer executor 调用 [processFrame]），
 *   所有状态写入都通过 StateFlow 原子更新。
 * - 重复学号进入 [ScanStatus.DUPLICATE]，保留 [pendingSubmission]，由老师选择
 *   [keepExistingAndContinue] 或 [overwriteGrade]。
 */
@HiltViewModel
class CameraViewModel @Inject constructor(
    private val paperRepository: PaperRepository,
    private val classRepository: ClassRepository,
    private val gradeRepository: GradeRepository,
    private val scanProcessor: ScanProcessor
) : ViewModel() {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val _uiState = MutableStateFlow(CameraUiState())
    val uiState: StateFlow<CameraUiState> = _uiState.asStateFlow()

    // init 只执行一次；重试初始化时显式复位。
    private var initDone = false
    private var initFailed = false

    // 写入线程（main）与读取线程（analyzer executor）之间的可见性开关。
    @Volatile
    private var configured = false

    // ── 初始化 ──────────────────────────────────────────────────────────

    /**
     * 加载答题卡并进入校准或扫描模式。幂等：同一 ViewModel 生命周期内只配置一次。
     * @param isCalibration true = 校准标准卷；false = 实时批改
     */
    fun init(classId: String, paperId: String, isCalibration: Boolean = false) {
        if (initDone) return
        initDone = true
        initFailed = false
        configured = false
        _uiState.value = CameraUiState(
            status = ScanStatus.IDLE,
            classId = classId,
            paperId = paperId,
            isCalibration = isCalibration
        )
        viewModelScope.launch { configure() }
    }

    private suspend fun configure() {
        val st = _uiState.value
        val paperId = st.paperId
        val calibrationMode = st.isCalibration
        try {
            val paper = paperRepository.getPaperById(paperId)
            if (paper == null) {
                failInit("答题卡不存在，请返回首页重新选择")
                return
            }
            val template = try {
                json.decodeFromString<TemplateJson>(paper.templateJson)
            } catch (e: Exception) {
                Timber.e(e, "答题卡模板解析失败")
                failInit("答题卡模板数据损坏，请返回首页重新编辑答题卡")
                return
            }
            if (calibrationMode) {
                scanProcessor.setCalibrationMode(template)
                Timber.i("校准模式: ${paper.title}")
            } else {
                if (paper.masterJson.isBlank()) {
                    failInit("该答题卡尚未校准，请先完成校准后再开始批改")
                    return
                }
                val master = try {
                    json.decodeFromString<MasterTemplate>(paper.masterJson)
                } catch (e: Exception) {
                    Timber.e(e, "校准数据解析失败")
                    failInit("校准数据损坏，请重新校准答题卡")
                    return
                }
                if (master.questions.isEmpty() || master.idColumns.isEmpty()) {
                    failInit("校准数据不完整，请重新校准答题卡")
                    return
                }
                scanProcessor.setScanMode(template, master)
                Timber.i("扫描模式: ${paper.title}, master ${master.questions.size}题")
            }
            configured = true
            _uiState.update {
                if (it.paperId == paperId) {
                    it.copy(
                        status = ScanStatus.SEARCHING,
                        errorMessage = null,
                        borderFound = false,
                        triggerProgress = 0
                    )
                } else {
                    it
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "初始化失败")
            failInit("初始化失败：${e.message ?: "未知错误"}")
        }
    }

    private fun failInit(message: String) {
        initFailed = true
        configured = false
        _uiState.update {
            it.copy(
                status = ScanStatus.ERROR,
                errorMessage = message,
                borderFound = false,
                triggerProgress = 0
            )
        }
    }

    // ── 帧处理（由 analyzer 后台线程调用，必须快速返回）──────────────────

    /**
     * 处理一帧相机图像。仅当处于 [ScanStatus.SEARCHING] 时执行识别；
     * 触发校准/扫描后立即切换为 [ScanStatus.PROCESSING]，后续帧被忽略。
     */
    fun processFrame(imageProxy: ImageProxy) {
        if (!configured || _uiState.value.status != ScanStatus.SEARCHING) return
        try {
            when (val result = scanProcessor.processFrame(imageProxy)) {
                is ScanFrameResult.Searching -> {
                    _uiState.update { cur ->
                        if (cur.status == ScanStatus.SEARCHING) {
                            cur.copy(
                                borderFound = result.borderFound,
                                triggerProgress = result.triggerProgress.coerceIn(0, STABILIZE_FRAMES)
                            )
                        } else {
                            cur
                        }
                    }
                }

                is ScanFrameResult.Processing -> Unit

                is ScanFrameResult.Calibrated -> {
                    val prev = _uiState.value
                    if (prev.status != ScanStatus.SEARCHING) return
                    val next = prev.copy(
                        status = ScanStatus.PROCESSING,
                        borderFound = true,
                        triggerProgress = STABILIZE_FRAMES,
                        errorMessage = null
                    )
                    if (_uiState.compareAndSet(prev, next)) {
                        handleCalibrationDetected(
                            masterJson = result.masterJson,
                            detectedAnswerJson = result.detectedAnswerJson,
                            matchedBubbles = result.matchedBubbles,
                            totalBubbles = result.totalBubbles
                        )
                    }
                }

                is ScanFrameResult.Success -> {
                    val prev = _uiState.value
                    if (prev.status != ScanStatus.SEARCHING) return
                    val next = prev.copy(
                        status = ScanStatus.PROCESSING,
                        borderFound = true,
                        triggerProgress = STABILIZE_FRAMES,
                        errorMessage = null
                    )
                    if (_uiState.compareAndSet(prev, next)) {
                        handleScanResult(result.studentId, result.studentAnswerJson)
                    }
                }

                is ScanFrameResult.Error -> {
                    _uiState.update { cur ->
                        if (cur.status == ScanStatus.SEARCHING) {
                            cur.copy(
                                status = ScanStatus.ERROR,
                                errorMessage = result.message.ifBlank { "识别失败，请重试" },
                                borderFound = false,
                                triggerProgress = 0
                            )
                        } else {
                            cur
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Timber.e(e, "处理相机帧失败")
            _uiState.update { cur ->
                if (cur.status == ScanStatus.SEARCHING) {
                    cur.copy(
                        status = ScanStatus.ERROR,
                        errorMessage = "识别出错：${e.message ?: "未知错误"}，请重试",
                        borderFound = false,
                        triggerProgress = 0
                    )
                } else {
                    cur
                }
            }
        }
    }

    // ── 校准：识别 → 比对 → 核对/保存 ────────────────────────────────────

    private fun handleCalibrationDetected(
        masterJson: String,
        detectedAnswerJson: String,
        matchedBubbles: Int,
        totalBubbles: Int
    ) {
        viewModelScope.launch {
            try {
                val st = _uiState.value
                val paper = paperRepository.getPaperById(st.paperId)
                if (paper == null) {
                    failError("答题卡不存在，请返回首页重新进入")
                    return@launch
                }
                val presetAnswers: List<AnswerItemJson> = try {
                    json.decodeFromString(paper.correctAnswerJson)
                } catch (e: Exception) {
                    Timber.e(e, "预设答案解析失败")
                    failError("答题卡预设答案数据损坏，请返回首页重新编辑保存后再校准")
                    return@launch
                }
                // 预设答案为空（旧数据/未编辑）时不允许校准：校准不能凭空生成答案键。
                if (presetAnswers.all { it.selectedOptions.isEmpty() }) {
                    failError("答题卡尚未设置正确答案，请返回首页编辑答题卡并设置答案后再校准")
                    return@launch
                }
                val detectedAnswers: List<AnswerItemJson> = try {
                    json.decodeFromString(detectedAnswerJson)
                } catch (e: Exception) {
                    Timber.e(e, "校准识别结果解析失败")
                    failError("校准识别结果解析失败，请重新校准")
                    return@launch
                }
                val template = try {
                    json.decodeFromString<TemplateJson>(paper.templateJson)
                } catch (e: Exception) {
                    Timber.w(e, "模板解析失败，按答案条目数推断题数")
                    null
                }
                val questionCount = template?.questionCount?.takeIf { it > 0 }
                    ?: maxOf(presetAnswers.size, detectedAnswers.size)
                val mismatches = AnswerKeyMatcher.mismatches(presetAnswers, detectedAnswers, questionCount)

                if (mismatches.isEmpty()) {
                    // 全部一致：只保存 master（气泡位置），保留原预设答案，不改写答案键。
                    saveCalibration(paper, masterJson, paper.correctAnswerJson)
                } else {
                    // 不一致：不保存任何内容，进入核对，等待老师显式选择。
                    _uiState.update {
                        it.copy(
                            status = ScanStatus.CALIBRATION_REVIEW,
                            review = CalibrationReview(
                                masterJson = masterJson,
                                detectedAnswerJson = detectedAnswerJson,
                                detectedAnswers = detectedAnswers,
                                presetAnswers = presetAnswers,
                                mismatches = mismatches,
                                questionCount = questionCount,
                                matchedBubbles = matchedBubbles,
                                totalBubbles = totalBubbles
                            ),
                            errorMessage = null
                        )
                    }
                    Timber.i("校准答案不一致: ${mismatches.size} 题待核对，已暂停保存")
                }
            } catch (e: Exception) {
                Timber.e(e, "处理校准结果失败")
                failError("处理校准结果失败：${e.message ?: "未知错误"}，请重试")
            }
        }
    }

    /** 核对后：保持预设答案（保存本次 master，答案键维持答题卡编辑页的预设值）。 */
    fun applyCalibrationKeepPreset() {
        val st = _uiState.value
        val review = st.review ?: return
        if (st.status != ScanStatus.CALIBRATION_REVIEW) return
        _uiState.update { it.copy(status = ScanStatus.PROCESSING, errorMessage = null) }
        viewModelScope.launch {
            try {
                val paper = paperRepository.getPaperById(st.paperId)
                if (paper == null) {
                    failError("答题卡不存在，请返回首页重新进入")
                    return@launch
                }
                saveCalibration(paper, review.masterJson, paper.correctAnswerJson)
            } catch (e: Exception) {
                Timber.e(e, "保存校准失败（保持预设）")
                failError("保存校准结果失败：${e.message ?: "未知错误"}，请重试")
            }
        }
    }

    /** 核对后：采用识别结果（保存本次 master，并用识别到的填涂覆盖预设答案键）。 */
    fun applyCalibrationUseDetected() {
        val st = _uiState.value
        val review = st.review ?: return
        if (st.status != ScanStatus.CALIBRATION_REVIEW) return
        _uiState.update { it.copy(status = ScanStatus.PROCESSING, errorMessage = null) }
        viewModelScope.launch {
            try {
                val paper = paperRepository.getPaperById(st.paperId)
                if (paper == null) {
                    failError("答题卡不存在，请返回首页重新进入")
                    return@launch
                }
                // 采用识别结果：已识别题目用识别答案；未识别（空）题目保留预设答案，
                // 避免把空答案写进答案键导致该题永远无法得分。补齐缺失题号、去重、忽略越界题号。
                val merged = mergeDetectedWithPreset(
                    detected = review.detectedAnswers,
                    preset = review.presetAnswers,
                    questionCount = review.questionCount
                )
                val firstMissing = merged.indexOfFirst { it.selectedOptions.isEmpty() }
                if (firstMissing >= 0) {
                    failError("第 ${firstMissing + 1} 题未识别且没有预设答案，无法采用识别结果；请重新校准或保持预设答案")
                    return@launch
                }
                val detectedKeyJson = json.encodeToString(merged)
                saveCalibration(paper, review.masterJson, detectedKeyJson)
            } catch (e: Exception) {
                Timber.e(e, "保存校准失败（采用识别）")
                failError("保存校准结果失败：${e.message ?: "未知错误"}，请重试")
            }
        }
    }

    /** 核对后：放弃本次校准结果（不保存），重新对准标准卷扫描。 */
    fun rescanCalibration() {
        if (!configured) {
            if (initFailed) retryInit()
            return
        }
        scanProcessor.reset()
        _uiState.update {
            it.copy(
                status = ScanStatus.SEARCHING,
                review = null,
                borderFound = false,
                triggerProgress = 0,
                errorMessage = null,
                infoMessage = null
            )
        }
    }

    private suspend fun saveCalibration(paper: Paper, masterJson: String, answerKeyJson: String) {
        try {
            paperRepository.savePaper(
                paper.copy(masterJson = masterJson, correctAnswerJson = answerKeyJson)
            )
            Timber.i("校准已保存: ${paper.title}")
            _uiState.update {
                it.copy(
                    status = ScanStatus.CALIBRATED,
                    review = null,
                    errorMessage = null,
                    infoMessage = null
                )
            }
        } catch (e: Exception) {
            Timber.e(e, "保存校准失败")
            failError("保存校准结果失败：${e.message ?: "未知错误"}，请重试")
        }
    }

    /**
     * 合并「采用识别结果」的答案键：逐题 0..questionCount-1，
     * 识别到的选项优先；未识别（空）时回退到该题预设答案；两者都没有则为空（调用方报错）。
     * 同名题号去重，越界题号忽略。
     */
    private fun mergeDetectedWithPreset(
        detected: List<AnswerItemJson>,
        preset: List<AnswerItemJson>,
        questionCount: Int
    ): List<AnswerItemJson> {
        val detectedByIndex = LinkedHashMap<Int, List<String>>()
        detected.forEach { item ->
            if (item.questionIndex in 0 until questionCount) {
                val existing = detectedByIndex[item.questionIndex].orEmpty()
                detectedByIndex[item.questionIndex] = (existing + item.selectedOptions).distinct()
            }
        }
        val presetByIndex = LinkedHashMap<Int, List<String>>()
        preset.forEach { item ->
            if (item.questionIndex in 0 until questionCount) {
                val existing = presetByIndex[item.questionIndex].orEmpty()
                presetByIndex[item.questionIndex] = (existing + item.selectedOptions).distinct()
            }
        }
        return (0 until questionCount).map { qi ->
            val detectedOptions = detectedByIndex[qi].orEmpty()
            val chosen = if (detectedOptions.isNotEmpty()) detectedOptions else presetByIndex[qi].orEmpty()
            AnswerItemJson(qi, chosen)
        }
    }

    // ── 实时批改：学号校验 → 判分 → 保存/重复处理 ────────────────────────

    private fun handleScanResult(studentId: String, studentAnswerJson: String) {
        viewModelScope.launch {
            try {
                val st = _uiState.value
                if (st.classId.isBlank()) {
                    failError("班级信息缺失，请返回重新进入")
                    return@launch
                }
                if (studentId.contains("?")) {
                    failError("学号识别不完整，请重新扫描")
                    return@launch
                }
                val paper = paperRepository.getPaperById(st.paperId)
                if (paper == null) {
                    failError("答题卡不存在，请返回首页重新进入")
                    return@launch
                }
                val template = try {
                    json.decodeFromString<TemplateJson>(paper.templateJson)
                } catch (e: Exception) {
                    Timber.e(e, "答题卡模板解析失败")
                    failError("答题卡模板数据损坏，请返回首页重新编辑答题卡")
                    return@launch
                }
                val expectedDigits = template.studentIdDigits.coerceAtLeast(1)
                if (studentId.length != expectedDigits) {
                    failError("学号识别异常（识别到“$studentId”），请重新扫描")
                    return@launch
                }

                // 学号必须在当前班级名单中；姓名快照取自当前名单。
                val student = classRepository.getStudent(st.classId, studentId)
                if (student == null) {
                    failError("学号 $studentId 不存在于该班级，请核对名单后重新扫描")
                    return@launch
                }

                val totalScore = template.totalScore
                val questionScores = template.questionScores
                val grading = withContext(Dispatchers.Default) {
                    GradeEngine.grade(
                        correctAnswerJson = paper.correctAnswerJson,
                        studentAnswerJson = studentAnswerJson,
                        totalScore = totalScore,
                        questionScores = questionScores
                    )
                }
                if (grading == null) {
                    failError("判分失败：正确答案或作答数据无效，请重新校准或重新扫描")
                    return@launch
                }

                val detailsJson = json.encodeToString(grading.details)
                val submission = GradeSubmission(
                    classId = st.classId,
                    paperId = st.paperId,
                    paperTitle = paper.title,
                    studentId = studentId,
                    studentName = student.name,
                    score = grading.score,
                    totalScore = totalScore,
                    studentAnswerJson = studentAnswerJson,
                    detailsJson = detailsJson,
                    correctCount = grading.correctCount,
                    partialCount = grading.partialCount,
                    wrongCount = grading.wrongCount,
                    blankCount = grading.blankCount
                )

                when (val saveResult = gradeRepository.saveGrade(submission)) {
                    is SaveGradeResult.Success -> {
                        val grade = saveResult.grade
                        _uiState.update {
                            it.copy(
                                status = ScanStatus.SUCCESS,
                                examId = grade.examId,
                                studentId = studentId,
                                studentName = grade.studentName.ifBlank { student.name },
                                score = grade.score,
                                totalScore = grade.totalScore,
                                correctCount = grade.correctCount,
                                partialCount = grade.partialCount,
                                wrongCount = grade.wrongCount,
                                blankCount = grade.blankCount,
                                errorMessage = null,
                                infoMessage = null,
                                review = null,
                                duplicateGrade = null,
                                pendingSubmission = null
                            )
                        }
                        Timber.i("批改完成: 学号=$studentId, 得分=${grade.score}/${grade.totalScore}, examId=${grade.examId}")
                    }

                    is SaveGradeResult.Conflict -> {
                        val existing = saveResult.existingGrade
                        _uiState.update {
                            it.copy(
                                status = ScanStatus.DUPLICATE,
                                examId = existing.examId.ifBlank { it.examId },
                                studentId = studentId,
                                studentName = student.name,
                                score = grading.score,
                                totalScore = totalScore,
                                correctCount = grading.correctCount,
                                partialCount = grading.partialCount,
                                wrongCount = grading.wrongCount,
                                blankCount = grading.blankCount,
                                duplicateGrade = existing,
                                pendingSubmission = submission,
                                errorMessage = null,
                                review = null
                            )
                        }
                        Timber.i("学号 $studentId 已有成绩，等待老师选择保留或覆盖")
                    }

                    is SaveGradeResult.Error -> {
                        failError(saveResult.message.ifBlank { "保存成绩失败，请重试" })
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "处理扫描结果失败")
                failError("处理扫描结果失败：${e.message ?: "未知错误"}，请重试")
            }
        }
    }

    /** 重复学号：用本次成绩覆盖已有成绩（使用 [CameraUiState.pendingSubmission]）。 */
    fun overwriteGrade() {
        val st = _uiState.value
        val submission = st.pendingSubmission ?: return
        if (st.status != ScanStatus.DUPLICATE) return
        val fallbackExamId = st.examId
        _uiState.update { it.copy(status = ScanStatus.PROCESSING, errorMessage = null) }
        viewModelScope.launch {
            try {
                when (val result = gradeRepository.overwriteGrade(submission)) {
                    is SaveGradeResult.Success -> {
                        val grade = result.grade
                        _uiState.update {
                            it.copy(
                                status = ScanStatus.SUCCESS,
                                examId = grade.examId.ifBlank { fallbackExamId },
                                studentId = submission.studentId,
                                studentName = grade.studentName.ifBlank { submission.studentName },
                                score = grade.score,
                                totalScore = grade.totalScore,
                                correctCount = grade.correctCount,
                                partialCount = grade.partialCount,
                                wrongCount = grade.wrongCount,
                                blankCount = grade.blankCount,
                                duplicateGrade = null,
                                pendingSubmission = null,
                                errorMessage = null,
                                infoMessage = null
                            )
                        }
                        Timber.i("成绩已覆盖: 学号=${submission.studentId}, 得分=${grade.score}/${grade.totalScore}")
                    }

                    is SaveGradeResult.Conflict -> {
                        failError("覆盖失败：该学号已有成绩记录，请重试")
                    }

                    is SaveGradeResult.Error -> {
                        failError(result.message.ifBlank { "覆盖成绩失败，请重试" })
                    }
                }
            } catch (e: Exception) {
                Timber.e(e, "覆盖成绩失败")
                failError("覆盖成绩失败：${e.message ?: "未知错误"}，请重试")
            }
        }
    }

    /**
     * 重复学号：保留原成绩并继续扫描下一张。
     * 不调用 onScanComplete，留在相机页；通过 [CameraUiState.infoMessage] 给出反馈。
     */
    fun keepExistingAndContinue() {
        if (_uiState.value.status != ScanStatus.DUPLICATE) return
        resetForNextScan()
        _uiState.update { it.copy(infoMessage = "已保留原成绩，继续扫描下一张") }
    }

    // ── 重置 / 错误处理 ──────────────────────────────────────────────────

    /** 清空本次识别结果并回到取景识别状态（不改变已保存的数据）。 */
    fun resetForNextScan() {
        if (!configured) {
            if (initFailed) retryInit()
            return
        }
        scanProcessor.reset()
        _uiState.update {
            it.copy(
                status = ScanStatus.SEARCHING,
                borderFound = false,
                triggerProgress = 0,
                studentId = "",
                studentName = "",
                score = 0.0,
                totalScore = 0.0,
                correctCount = 0,
                partialCount = 0,
                wrongCount = 0,
                blankCount = 0,
                examId = "",
                errorMessage = null,
                review = null,
                duplicateGrade = null,
                pendingSubmission = null,
                infoMessage = null
            )
        }
    }

    /**
     * 错误对话框的“重试/重新扫描”：
     * 初始化阶段失败时重新加载答题卡，其余错误清空后回到识别状态。
     */
    fun retryAfterError() {
        if (initFailed || !configured) {
            retryInit()
        } else {
            resetForNextScan()
        }
    }

    /** 关闭错误状态：初始化失败则重新尝试，否则回到正常识别。 */
    fun clearError() {
        retryAfterError()
    }

    private fun retryInit() {
        val st = _uiState.value
        val classId = st.classId
        val paperId = st.paperId
        val isCalibration = st.isCalibration
        initDone = false
        init(classId, paperId, isCalibration)
    }

    /** 消费一次性提示文案（如“已保留原成绩，继续扫描下一张”）。 */
    fun consumeInfoMessage() {
        _uiState.update { if (it.infoMessage != null) it.copy(infoMessage = null) else it }
    }

    private fun failError(message: String) {
        _uiState.update {
            it.copy(
                status = ScanStatus.ERROR,
                errorMessage = message,
                borderFound = false,
                triggerProgress = 0
            )
        }
    }
}
