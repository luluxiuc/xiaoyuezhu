package com.xiaoyuezhu.app.ui.paper

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.xiaoyuezhu.app.domain.model.AnswerItemJson
import com.xiaoyuezhu.app.domain.model.Paper
import com.xiaoyuezhu.app.domain.model.TemplateJson
import com.xiaoyuezhu.app.domain.repository.PaperRepository
import com.xiaoyuezhu.app.engine.PaperGenerator
import com.xiaoyuezhu.app.engine.PaperSpec
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import timber.log.Timber
import java.io.File
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.util.Locale
import java.util.UUID
import javax.inject.Inject

// ── 常量（纯逻辑，便于校验与格式化） ─────────────────────────────────────

const val MIN_QUESTION_COUNT = 1
const val MAX_QUESTION_COUNT = 200
const val DEFAULT_QUESTION_COUNT = 20
const val MIN_OPTION_COUNT = 2
const val MAX_OPTION_COUNT = 8
const val DEFAULT_OPTION_COUNT = 4
const val MAX_TITLE_LENGTH = 15
/** 输入框允许的原始上限；超过 15 字会即时标红并阻止保存。 */
const val TITLE_INPUT_LIMIT = 30
const val MAX_SCORE = 999.0
const val DEFAULT_TOTAL_SCORE = 100.0

// ── 状态与 UI 模型 ───────────────────────────────────────────────────────

enum class CalibrationStatus(val label: String) {
    UNCALIBRATED("未校准"),
    CALIBRATED("已校准"),
    NEEDS_RECALIBRATION("需重新校准")
}

data class PaperEditorState(
    val paperId: String = "new",
    val isLoaded: Boolean = false,
    val isLoading: Boolean = false,
    val loadError: String? = null,

    // ── 可编辑内容 ──
    val title: String = "",
    val questionCount: Int = DEFAULT_QUESTION_COUNT,
    val questionCountText: String = DEFAULT_QUESTION_COUNT.toString(),
    /** Per-question option counts (0 until questionCount). */
    val optionCounts: Map<Int, Int> = defaultOptionCounts(DEFAULT_QUESTION_COUNT),
    /** Per-question numeric scores (0 until questionCount). */
    val questionScores: Map<Int, Double> = defaultQuestionScores(DEFAULT_QUESTION_COUNT),
    /** Per-question raw text shown in score inputs (0 until questionCount). */
    val scoreTexts: Map<Int, String> = defaultScoreTexts(DEFAULT_QUESTION_COUNT),
    /** User-set correct answers: question index → selected option labels (A–H, sorted). */
    val correctAnswers: Map<Int, List<String>> = emptyMap(),
    /** Hint shown after a count change when custom scores were preserved. */
    val scoreChangeHint: String? = null,

    // ── 校验结果（每次编辑后重新计算；attemptedSave 控制是否标红） ──
    val titleError: String? = null,
    val countError: String? = null,
    val optionErrors: Map<Int, String> = emptyMap(),
    val scoreErrors: Map<Int, String> = emptyMap(),
    val emptyAnswerQuestions: Set<Int> = emptySet(),
    val totalError: String? = null,
    val validationErrors: List<String> = emptyList(),
    val attemptedSave: Boolean = false,
    val showValidationDialog: Boolean = false,

    // ── 已生成图片（预览 / 导出） ──
    val generatedImagePath: String? = null,
    val generatedTemplateJson: String? = null,
    val generatedCorrectAnswerJson: String? = null,
    /** 上一次持久化的图片路径；保存成功后用于清理旧图。 */
    val originalImagePath: String = "",

    // ── 校准 / master 保留 ──
    /** 已持久化的 masterJson（布局未变时原样保留）。 */
    val masterJson: String = "",
    val masterExists: Boolean = false,
    /** 已持久化布局签名："题数:选项数,选项数,..."。 */
    val originalLayoutSignature: String = layoutSignature(
        DEFAULT_QUESTION_COUNT,
        List(DEFAULT_QUESTION_COUNT) { DEFAULT_OPTION_COUNT }
    ),
    /** 当前编辑布局与已持久化布局是否不同（题数或任一题选项数）。 */
    val layoutChanged: Boolean = false,
    /** 当前 master 是否仍然有效（存在且布局未改）。 */
    val isCalibrated: Boolean = false,
    /** 本次会话中曾因布局变更清空 master（保存后仍提示需重新校准）。 */
    val recalibrationPending: Boolean = false,
    /** 展示用：需重新校准 = 布局已改且 master 尚在，或保存后仍需重新校准。 */
    val needsRecalibration: Boolean = false,
    val showLayoutConfirmDialog: Boolean = false,

    // ── 保存 / 提示 ──
    val isSaving: Boolean = false,
    val isDirty: Boolean = false,
    val isSaved: Boolean = false,
    val savedMessage: String? = null,
    val errorMessage: String? = null,
    val createdAt: Long = 0L,
) {
    /** 当前题目的分值合计（仅统计有效题号）。 */
    val totalScore: Double
        get() = (0 until questionCount).sumOf { questionScores[it] ?: 0.0 }

    val answeredCount: Int
        get() = (0 until questionCount).count { !correctAnswers[it].isNullOrEmpty() }

    /** 输入框已改成合法题数但尚未提交（按“完成”/失焦/任意编辑/保存时提交）。 */
    val isCountPending: Boolean
        get() = questionCountText.trim().toIntOrNull()
            ?.let { it in MIN_QUESTION_COUNT..MAX_QUESTION_COUNT && it != questionCount } == true

    val calibrationStatus: CalibrationStatus
        get() = when {
            needsRecalibration -> CalibrationStatus.NEEDS_RECALIBRATION
            isCalibrated -> CalibrationStatus.CALIBRATED
            else -> CalibrationStatus.UNCALIBRATED
        }

    val saveStatusText: String
        get() = when {
            isLoading -> "加载中…"
            isSaving -> "保存中…"
            isDirty -> "未保存"
            isSaved || paperId != "new" -> "已保存"
            else -> "未保存"
        }

    val hasGeneratedImage: Boolean
        get() = !generatedImagePath.isNullOrBlank()
}

data class PaperValidation(
    val titleError: String? = null,
    val countError: String? = null,
    val optionErrors: Map<Int, String> = emptyMap(),
    val scoreErrors: Map<Int, String> = emptyMap(),
    val emptyAnswerQuestions: Set<Int> = emptySet(),
    val totalError: String? = null,
    val messages: List<String> = emptyList(),
)

// ── 纯逻辑辅助 ───────────────────────────────────────────────────────────

private val SCORE_SYMBOLS = DecimalFormatSymbols(Locale.US)

/** 与 Locale 无关的分值格式化：固定使用 '.' 作小数点，最多两位小数。 */
fun formatScore(value: Double): String {
    if (!value.isFinite()) return "0"
    return DecimalFormat("0.##", SCORE_SYMBOLS).format(value)
}

fun roundScore(value: Double): Double {
    if (!value.isFinite()) return 0.0
    return Math.round(value * 100.0) / 100.0
}

/** A–H 选项标签。 */
fun optionLabels(count: Int): List<String> = List(count.coerceIn(0, 26)) { ('A' + it).toString() }

fun defaultOptionCounts(count: Int): Map<Int, Int> =
    (0 until count).associateWith { DEFAULT_OPTION_COUNT }

fun defaultQuestionScores(count: Int): Map<Int, Double> =
    equalSplitScores(count).mapIndexed { index, value -> index to value }.toMap()

fun defaultScoreTexts(count: Int): Map<Int, String> =
    equalSplitScores(count).mapIndexed { index, value -> index to formatScore(value) }.toMap()

/**
 * 均分 100：前 n-1 题按 100/n 四舍五入到两位小数，末题补齐，保证合计恰为 100。
 */
fun equalSplitScores(count: Int): List<Double> {
    if (count <= 0) return emptyList()
    val base = roundScore(DEFAULT_TOTAL_SCORE / count)
    val last = roundScore(DEFAULT_TOTAL_SCORE - base * (count - 1))
    return List(count) { index -> if (index == count - 1) last else base }
}

/**
 * 判断当前分值是否属于“默认/全相等”，用于题数变化时自动均分 100。
 * - 所有题分值相等（例如默认 5 分/题，或用户手动全部改成同一分值）；
 * - 或恰好等于当前题数的 100 均分结果（末题补齐后可能不完全相等）。
 */
fun isEqualOrDefaultScores(scores: List<Double>, count: Int): Boolean {
    if (scores.isEmpty() || count <= 0) return true
    if (scores.size != count) return false
    val first = scores[0]
    if (scores.all { kotlin.math.abs(it - first) < 0.005 }) return true
    val expected = equalSplitScores(count)
    return scores.zip(expected).all { (actual, wanted) -> kotlin.math.abs(actual - wanted) < 0.005 }
}

fun layoutSignature(questionCount: Int, optionCounts: List<Int>): String =
    "$questionCount:${optionCounts.joinToString(",")}"

/** 清理标题输入：单行、限制原始长度。超过 15 字由校验报错。 */
fun sanitizeTitleInput(raw: String): String =
    raw.replace('\n', ' ').replace('\r', ' ').take(TITLE_INPUT_LIMIT)

/**
 * 清理分值输入。返回 null 表示这次输入应被忽略（例如纯字母）。
 * 允许：最多 3 位整数 + 最多 2 位小数；空字符串保留（交给校验报“请输入分值”）。
 */
fun sanitizeScoreText(raw: String): String? {
    if (raw.isEmpty()) return ""
    val allowed = Regex("^\\d{0,3}(\\.\\d{0,2})?$")
    if (allowed.matches(raw)) return normalizeScoreText(raw)
    val cleaned = raw.filter { it.isDigit() || it == '.' }
    if (cleaned.isEmpty()) return null
    val firstDot = cleaned.indexOf('.')
    val intRaw: String
    val decRaw: String
    if (firstDot < 0) {
        intRaw = cleaned
        decRaw = ""
    } else {
        intRaw = cleaned.substring(0, firstDot)
        decRaw = cleaned.substring(firstDot + 1).filter { it.isDigit() }.take(2)
    }
    val intPart = intRaw.take(3).trimStart('0').ifEmpty { "0" }
    return if (firstDot >= 0) "$intPart.$decRaw" else intPart
}

private fun normalizeScoreText(raw: String): String {
    val dot = raw.indexOf('.')
    val intRaw = if (dot >= 0) raw.substring(0, dot) else raw
    val dec = if (dot >= 0) raw.substring(dot + 1) else ""
    val intPart = intRaw.take(3).trimStart('0').ifEmpty { "0" }
    return if (dot >= 0) "$intPart.$dec" else intPart
}

private fun validateScoreText(raw: String): String? {
    val text = raw.trim()
    if (text.isEmpty()) return "请输入分值"
    val value = text.toDoubleOrNull()
    if (value == null || !value.isFinite()) return "分值格式不正确"
    if (value < 0.0) return "分值不能小于 0"
    if (value > MAX_SCORE) return "分值不能超过 999"
    return null
}

fun validatePaper(state: PaperEditorState): PaperValidation {
    val messages = mutableListOf<String>()

    // 标题
    val trimmedTitle = state.title.trim()
    val titleError = when {
        trimmedTitle.isEmpty() -> "请填写答题卡名称"
        // 以实际保存的 trim 后文本计数（首尾空格不会写入图片标题）。
        trimmedTitle.length > MAX_TITLE_LENGTH ->
            "答题卡名称不能超过 $MAX_TITLE_LENGTH 个字（当前 ${trimmedTitle.length} 字）"
        else -> null
    }
    titleError?.let(messages::add)

    // 题数（以输入框文本为准；合法但尚未提交的值会在保存前自动应用）
    val countText = state.questionCountText.trim()
    val countValue = countText.toIntOrNull()
    val countError = when {
        countText.isEmpty() -> "请填写题目数量（1–200）"
        countValue == null || countValue !in MIN_QUESTION_COUNT..MAX_QUESTION_COUNT ->
            "题目数量需为 1–200 的整数（当前：$countText）"
        state.questionCount !in MIN_QUESTION_COUNT..MAX_QUESTION_COUNT ->
            "题目数量需为 1–200 的整数"
        else -> null
    }
    countError?.let(messages::add)

    val optionErrors = linkedMapOf<Int, String>()
    val scoreErrors = linkedMapOf<Int, String>()
    val emptyAnswers = linkedSetOf<Int>()

    for (q in 0 until state.questionCount) {
        val rawOptionCount = state.optionCounts[q] ?: DEFAULT_OPTION_COUNT
        if (rawOptionCount !in MIN_OPTION_COUNT..MAX_OPTION_COUNT) {
            optionErrors[q] = "选项数需为 2–8 之间的整数"
        }
        val safeOptionCount = rawOptionCount.coerceIn(MIN_OPTION_COUNT, MAX_OPTION_COUNT)
        val validLabels = optionLabels(safeOptionCount)
        val selected = state.correctAnswers[q].orEmpty().filter { it in validLabels }
        if (selected.isEmpty()) emptyAnswers.add(q)

        val scoreText = state.scoreTexts[q] ?: formatScore(state.questionScores[q] ?: 0.0)
        validateScoreText(scoreText)?.let { scoreErrors[q] = it }
    }

    optionErrors.forEach { (q, error) -> messages.add("第 ${q + 1} 题：$error") }

    if (emptyAnswers.isNotEmpty()) {
        val sorted = emptyAnswers.toList().sorted()
        if (sorted.size == 1) {
            messages.add("第 ${sorted[0] + 1} 题还未选择正确答案")
        } else {
            val shown = sorted.take(10).joinToString("、") { (it + 1).toString() }
            val more = if (sorted.size > 10) " 等" else ""
            messages.add("还有 ${sorted.size} 题未选择正确答案（第 $shown 题$more）")
        }
    }

    scoreErrors.forEach { (q, error) -> messages.add("第 ${q + 1} 题：$error") }

    val total = (0 until state.questionCount).sumOf { state.questionScores[it] ?: 0.0 }
    val totalError = if (total <= 0.0) "总分需大于 0，请为题目设置分值" else null
    totalError?.let(messages::add)

    return PaperValidation(
        titleError = titleError,
        countError = countError,
        optionErrors = optionErrors,
        scoreErrors = scoreErrors,
        emptyAnswerQuestions = emptyAnswers,
        totalError = totalError,
        messages = messages,
    )
}

fun recomputeValidation(state: PaperEditorState): PaperEditorState {
    val validation = validatePaper(state)
    return state.copy(
        titleError = validation.titleError,
        countError = validation.countError,
        optionErrors = validation.optionErrors,
        scoreErrors = validation.scoreErrors,
        emptyAnswerQuestions = validation.emptyAnswerQuestions,
        totalError = validation.totalError,
        validationErrors = validation.messages,
    )
}

/** 根据当前布局刷新 layoutChanged / isCalibrated / needsRecalibration。 */
fun refreshLayoutState(state: PaperEditorState): PaperEditorState {
    val currentSignature = layoutSignature(
        state.questionCount,
        (0 until state.questionCount).map { state.optionCounts[it] ?: DEFAULT_OPTION_COUNT }
    )
    val layoutChanged = currentSignature != state.originalLayoutSignature
    val isCalibrated = state.masterExists && !layoutChanged
    val needsRecalibration = (layoutChanged && state.masterExists) || state.recalibrationPending
    return state.copy(
        layoutChanged = layoutChanged,
        isCalibrated = isCalibrated,
        needsRecalibration = needsRecalibration,
    )
}

// ── 纯状态变换（可独立测试） ─────────────────────────────────────────────

/** 将输入框中“合法但尚未提交”的题数应用到列表（非法题数保持原列表）。 */
fun resolvePendingCount(state: PaperEditorState): PaperEditorState {
    val parsed = state.questionCountText.trim().toIntOrNull() ?: return state
    if (parsed !in MIN_QUESTION_COUNT..MAX_QUESTION_COUNT || parsed == state.questionCount) return state
    return applyQuestionCountChange(state, parsed)
}

/**
 * 应用题数变化（纯函数）：
 * - 原分值全相等/默认 → 重新均分 100；
 * - 自定义分值 → 保留已有题分值，新增题 0 分并给出提示；
 * - 答案与选项数：保留已有题配置，移除超出范围的题/选项；新增题默认 4 选项、无答案。
 */
fun applyQuestionCountChange(state: PaperEditorState, newCountRaw: Int): PaperEditorState {
    val newCount = newCountRaw.coerceIn(MIN_QUESTION_COUNT, MAX_QUESTION_COUNT)
    val oldCount = state.questionCount
    if (newCount == oldCount) {
        return if (state.questionCountText == newCount.toString()) state
        else state.copy(questionCountText = newCount.toString())
    }

    val oldScores = (0 until oldCount).map { state.questionScores[it] ?: 0.0 }
    val defaultSplit = isEqualOrDefaultScores(oldScores, oldCount)

    val newScores: Map<Int, Double>
    val newTexts: Map<Int, String>
    val hint: String?
    if (defaultSplit) {
        val split = equalSplitScores(newCount)
        newScores = split.mapIndexed { index, value -> index to value }.toMap()
        newTexts = split.mapIndexed { index, value -> index to formatScore(value) }.toMap()
        hint = null
    } else {
        val scores = (0 until newCount).map { index ->
            if (index < oldCount) (state.questionScores[index] ?: 0.0) else 0.0
        }
        newScores = scores.mapIndexed { index, value -> index to value }.toMap()
        newTexts = scores.mapIndexed { index, value -> index to formatScore(value) }.toMap()
        hint = if (newCount > oldCount) {
            "已保留原有分值，新增的 ${newCount - oldCount} 道题默认 0 分，请调整分值。"
        } else {
            "已保留前 $newCount 题的分值，请确认总分大于 0。"
        }
    }

    val newOptionCounts = (0 until newCount).associateWith { index ->
        val existing = if (index < oldCount) {
            state.optionCounts[index] ?: DEFAULT_OPTION_COUNT
        } else {
            DEFAULT_OPTION_COUNT
        }
        existing.coerceIn(MIN_OPTION_COUNT, MAX_OPTION_COUNT)
    }
    val newAnswers = state.correctAnswers.entries
        .filter { it.key in 0 until newCount }
        .associate { (question, selected) ->
            val validLabels = optionLabels(newOptionCounts[question] ?: DEFAULT_OPTION_COUNT)
            question to selected.filter { it in validLabels }.distinct().sorted()
        }
        .filterValues { it.isNotEmpty() }

    return state.copy(
        questionCount = newCount,
        questionCountText = newCount.toString(),
        optionCounts = newOptionCounts,
        questionScores = newScores,
        scoreTexts = newTexts,
        correctAnswers = newAnswers,
        scoreChangeHint = hint,
        isDirty = true,
        isSaved = false,
    )
}

/** 调整某题选项数并清理失效答案（纯函数）。 */
fun applyOptionCountChange(state: PaperEditorState, questionIndex: Int, count: Int): PaperEditorState {
    if (questionIndex !in 0 until state.questionCount) return state
    val newCount = count.coerceIn(MIN_OPTION_COUNT, MAX_OPTION_COUNT)
    val currentCount = (state.optionCounts[questionIndex] ?: DEFAULT_OPTION_COUNT)
        .coerceIn(MIN_OPTION_COUNT, MAX_OPTION_COUNT)
    if (newCount == currentCount) return state
    val validLabels = optionLabels(newCount)
    val current = state.correctAnswers[questionIndex].orEmpty()
    val cleaned = current.filter { it in validLabels }.distinct().sorted()
    val newAnswers = if (cleaned.isEmpty()) {
        state.correctAnswers - questionIndex
    } else {
        state.correctAnswers + (questionIndex to cleaned)
    }
    return state.copy(
        optionCounts = state.optionCounts + (questionIndex to newCount),
        correctAnswers = newAnswers,
    )
}

/** 切换某个答案选项（纯函数）：未选则加入、已选则移除；保持 A–H 顺序。 */
fun applyAnswerToggle(state: PaperEditorState, questionIndex: Int, option: String): PaperEditorState {
    if (questionIndex !in 0 until state.questionCount) return state
    val optionCount = (state.optionCounts[questionIndex] ?: DEFAULT_OPTION_COUNT)
        .coerceIn(MIN_OPTION_COUNT, MAX_OPTION_COUNT)
    if (option !in optionLabels(optionCount)) return state
    val current = state.correctAnswers[questionIndex].orEmpty()
    val next = if (option in current) {
        current.filter { it != option }
    } else {
        (current + option).sorted()
    }
    val newAnswers = if (next.isEmpty()) {
        state.correctAnswers - questionIndex
    } else {
        state.correctAnswers + (questionIndex to next)
    }
    return if (newAnswers == state.correctAnswers) state else state.copy(correctAnswers = newAnswers)
}

/** 清空某题答案（纯函数）。 */
fun applyClearAnswers(state: PaperEditorState, questionIndex: Int): PaperEditorState =
    if (state.correctAnswers[questionIndex].isNullOrEmpty()) state
    else state.copy(correctAnswers = state.correctAnswers - questionIndex)

/**
 * 保存时的 master 处理方案（纯函数）：
 * - 布局未变：保留 masterJson（标题/分值/答案的修改不影响气泡位置）；
 * - 布局已变且曾校准：清空 master，并在保存后保持“需重新校准”状态；
 * - 从未校准：不保留 master，也不提示重新校准。
 */
data class SaveMasterPlan(
    val clearMaster: Boolean,
    val preservedMasterJson: String,
    val recalibrationPending: Boolean,
    val savedMessage: String,
)

fun planSaveMaster(state: PaperEditorState): SaveMasterPlan {
    val clearMaster = state.masterExists && state.layoutChanged
    val preserved = if (clearMaster) "" else state.masterJson
    val pending = state.recalibrationPending || clearMaster
    val message = when {
        clearMaster -> "答题卡已保存；布局已变更，请重新校准答题卡"
        preserved.isNotBlank() -> "答题卡已保存，已校准状态已保留"
        pending -> "答题卡已保存；请重新校准答题卡"
        else -> "答题卡已保存"
    }
    return SaveMasterPlan(
        clearMaster = clearMaster,
        preservedMasterJson = preserved,
        recalibrationPending = pending,
        savedMessage = message,
    )
}

/** 只有已校准（存在 master）且布局发生变化时，保存前才需要确认“保存后需重新校准”。 */
fun requiresLayoutConfirmation(state: PaperEditorState): Boolean =
    state.layoutChanged && state.masterExists

private val PAPER_JSON = Json { ignoreUnknownKeys = true }

/**
 * 从已持久化的 [Paper] 构建编辑器状态（纯函数；图片是否存在按文件系统检查）。
 * 以 template.questionCount 为准；optionCounts/questionScores 缺失部分回退到
 * template.optionCount / 均分；答案按当前选项数过滤；masterJson 非空即视为已校准。
 */
fun buildEditorStateFromPaper(paper: Paper, fallbackId: String = paper.id): PaperEditorState {
    val template = PAPER_JSON.decodeFromString<TemplateJson>(paper.templateJson)
    val answerItems = runCatching {
        PAPER_JSON.decodeFromString<List<AnswerItemJson>>(paper.correctAnswerJson)
    }.getOrDefault(emptyList())

    // template.questionCount 为准；仅在异常数据时回退到答案数量。
    val count = template.questionCount.takeIf { it in MIN_QUESTION_COUNT..MAX_QUESTION_COUNT }
        ?: answerItems.size.coerceIn(MIN_QUESTION_COUNT, MAX_QUESTION_COUNT)

    val rawScores = template.questionScores
    val fallbackScore = if (rawScores.isNotEmpty() && rawScores.sum() > 0.0) {
        rawScores.sum() / count
    } else {
        DEFAULT_TOTAL_SCORE / count
    }
    val scores = (0 until count).map { index ->
        rawScores.getOrNull(index)
            ?.takeIf { it.isFinite() && it >= 0.0 }
            ?.coerceAtMost(MAX_SCORE)
            ?: roundScore(fallbackScore)
    }

    val optionCountList = (0 until count).map { index ->
        val raw = template.optionCounts.getOrNull(index) ?: template.optionCount
        raw.coerceIn(MIN_OPTION_COUNT, MAX_OPTION_COUNT)
    }
    val optionCountMap = optionCountList.mapIndexed { index, value -> index to value }.toMap()

    val answerMap = answerItems
        .filter { it.questionIndex in 0 until count }
        .associate { item ->
            val validLabels = optionLabels(optionCountList[item.questionIndex])
            item.questionIndex to item.selectedOptions
                .filter { it in validLabels }
                .distinct()
                .sorted()
        }
        .filterValues { it.isNotEmpty() }

    val imageExists = paper.imagePath.isNotBlank() &&
        File(paper.imagePath).let { it.exists() && it.isFile }
    val masterExists = paper.masterJson.isNotBlank()
    val signature = layoutSignature(count, optionCountList)

    val base = PaperEditorState(
        paperId = paper.id.ifBlank { fallbackId },
        isLoaded = true,
        isLoading = false,
        title = paper.title,
        questionCount = count,
        questionCountText = count.toString(),
        optionCounts = optionCountMap,
        questionScores = scores.mapIndexed { index, value -> index to value }.toMap(),
        scoreTexts = scores.mapIndexed { index, value -> index to formatScore(value) }.toMap(),
        correctAnswers = answerMap,
        scoreChangeHint = null,
        generatedImagePath = if (imageExists) paper.imagePath else null,
        generatedTemplateJson = if (imageExists) paper.templateJson else null,
        generatedCorrectAnswerJson = if (imageExists) paper.correctAnswerJson else null,
        originalImagePath = paper.imagePath,
        masterJson = paper.masterJson,
        masterExists = masterExists,
        originalLayoutSignature = signature,
        layoutChanged = false,
        isCalibrated = masterExists,
        recalibrationPending = false,
        needsRecalibration = false,
        isDirty = false,
        isSaved = false,
        createdAt = paper.createdAt,
    )
    return recomputeValidation(refreshLayoutState(base))
}

/**
 * 保存成功后的状态收口（纯函数）：
 * - 按 [planSaveMaster] 保留或清空 master；
 * - 以新布局更新基线（layoutChanged=false），保留 createdAt / paperId；
 * - 更新预览图路径与保存提示；清空保存中/校验/对话框状态。
 */
fun buildSavedState(
    snapshot: PaperEditorState,
    finalPaperId: String,
    createdAt: Long,
    title: String,
    generatedImagePath: String,
    generatedTemplateJson: String,
    generatedCorrectAnswerJson: String,
    optionCounts: List<Int>,
): PaperEditorState {
    val masterPlan = planSaveMaster(snapshot)
    val savedSignature = layoutSignature(snapshot.questionCount, optionCounts)
    val masterStillExists = masterPlan.preservedMasterJson.isNotBlank()
    val updated = snapshot.copy(
        paperId = finalPaperId,
        title = title,
        isLoaded = true,
        isLoading = false,
        loadError = null,
        isSaving = false,
        isDirty = false,
        isSaved = true,
        generatedImagePath = generatedImagePath,
        generatedTemplateJson = generatedTemplateJson,
        generatedCorrectAnswerJson = generatedCorrectAnswerJson,
        originalImagePath = generatedImagePath,
        masterJson = masterPlan.preservedMasterJson,
        masterExists = masterStillExists,
        originalLayoutSignature = savedSignature,
        layoutChanged = false,
        isCalibrated = masterStillExists,
        recalibrationPending = masterPlan.recalibrationPending,
        needsRecalibration = masterPlan.recalibrationPending,
        savedMessage = masterPlan.savedMessage,
        attemptedSave = false,
        showValidationDialog = false,
        showLayoutConfirmDialog = false,
        errorMessage = null,
        createdAt = createdAt,
    )
    return recomputeValidation(updated)
}

// ── ViewModel ────────────────────────────────────────────────────────────

@HiltViewModel
class PaperViewModel @Inject constructor(
    private val paperRepository: PaperRepository,
    private val paperGenerator: PaperGenerator,
    @ApplicationContext private val context: Context,
) : ViewModel() {

    private val _state = MutableStateFlow(recomputeValidation(refreshLayoutState(PaperEditorState())))
    val state: StateFlow<PaperEditorState> = _state.asStateFlow()

    // ── 加载 ──────────────────────────────────────────────────────────

    fun loadPaper(paperId: String) {
        val targetId = paperId.ifBlank { "new" }
        val current = _state.value
        // 避免配置变化/重组重复加载导致未保存编辑丢失：
        // - 正在加载同一张卡 → 等现有协程完成
        // - 已加载同一张卡；或路由仍为 "new" 而新建卡已保存（paperId 已变为 UUID）→ 不重载
        if (current.isLoading && current.paperId == targetId) return
        if (current.isLoaded && (targetId == "new" || current.paperId == targetId)) return

        if (targetId == "new") {
            _state.value = recomputeValidation(
                refreshLayoutState(
                    PaperEditorState(
                        paperId = "new",
                        isLoaded = true,
                        isLoading = false,
                        createdAt = 0L,
                    )
                )
            )
            return
        }

        _state.value = PaperEditorState(
            paperId = targetId,
            isLoaded = false,
            isLoading = true,
        )

        viewModelScope.launch {
            try {
                val paper = withContext(Dispatchers.IO) { paperRepository.getPaperById(targetId) }
                if (paper == null) {
                    _state.update {
                        it.copy(
                            isLoading = false,
                            isLoaded = false,
                            loadError = "未找到该答题卡，可能已被删除或链接失效。",
                        )
                    }
                    return@launch
                }
                val loaded = withContext(Dispatchers.IO) { buildEditorStateFromPaper(paper, targetId) }
                _state.value = loaded
                Timber.i(
                    "答题卡已加载: id=${paper.id}, title=${paper.title}, " +
                        "questions=${loaded.questionCount}, calibrated=${loaded.isCalibrated}"
                )
            } catch (e: Exception) {
                Timber.e(e, "加载答题卡失败")
                _state.update {
                    it.copy(
                        isLoading = false,
                        isLoaded = false,
                        loadError = "加载答题卡失败：${e.message ?: "数据可能已损坏"}",
                    )
                }
            }
        }
    }

    // ── 编辑：统一入口（自动提交待应用题数、标脏、刷新布局与校验） ──

    private fun edit(commitCount: Boolean = true, transform: (PaperEditorState) -> PaperEditorState) {
        if (_state.value.isSaving) return
        _state.update { current ->
            if (current.isSaving) return@update current
            val base = if (commitCount) resolvePendingCount(current) else current
            val transformed = transform(base)
            if (base == current && transformed == base) {
                base
            } else {
                val marked = transformed.copy(isDirty = true, isSaved = false)
                recomputeValidation(refreshLayoutState(marked))
            }
        }
    }

    private fun resolvedCurrent(): PaperEditorState {
        val current = _state.value
        val resolved = resolvePendingCount(current)
        if (resolved == current) return current
        val finalized = recomputeValidation(refreshLayoutState(resolved.copy(isDirty = true, isSaved = false)))
        _state.value = finalized
        return finalized
    }

    // ── 标题 / 题数 ───────────────────────────────────────────────────

    fun updateTitle(title: String) {
        val sanitized = sanitizeTitleInput(title)
        edit { state ->
            if (state.title == sanitized) state else state.copy(title = sanitized)
        }
    }

    /**
     * 题数输入框：只接受数字（最多 3 位）。合法题数会保留为“待应用”状态，
     * 按键盘“完成”、失焦、切换/点击其他编辑项或保存时自动应用；避免逐位输入
     * “10” 时先被截成 1 题而丢失题目配置。
     */
    fun updateQuestionCountText(raw: String) {
        if (_state.value.isSaving) return
        _state.update { current ->
            if (current.isSaving) return@update current
            val digits = raw.filter { it.isDigit() }.take(3)
            val value = digits.toIntOrNull()
            val normalized = if (value != null && value in MIN_QUESTION_COUNT..MAX_QUESTION_COUNT) {
                value.toString()
            } else {
                digits
            }
            if (normalized == current.questionCountText) return@update current
            val dirty = current.isDirty || normalized != current.questionCount.toString()
            val next = current.copy(
                questionCountText = normalized,
                isDirty = dirty,
                isSaved = if (dirty) false else current.isSaved,
            )
            recomputeValidation(refreshLayoutState(next))
        }
    }

    /** 提交输入框中的合法题数（失焦/键盘完成时调用）。 */
    fun commitQuestionCountText() {
        if (_state.value.isSaving) return
        _state.update { current ->
            if (current.isSaving) return@update current
            val resolved = resolvePendingCount(current)
            if (resolved == current) {
                current
            } else {
                recomputeValidation(refreshLayoutState(resolved.copy(isDirty = true, isSaved = false)))
            }
        }
    }

    /** 步进题数：基于输入框当前值（越界按边界）±1，并立即应用。 */
    fun stepQuestionCount(delta: Int) {
        if (_state.value.isSaving) return
        _state.update { current ->
            if (current.isSaving) return@update current
            val parsed = current.questionCountText.trim().toIntOrNull()
            val baseCount = when {
                parsed != null && parsed in MIN_QUESTION_COUNT..MAX_QUESTION_COUNT -> parsed
                parsed != null && parsed > MAX_QUESTION_COUNT -> MAX_QUESTION_COUNT
                parsed != null && parsed < MIN_QUESTION_COUNT -> MIN_QUESTION_COUNT
                else -> current.questionCount
            }
            val target = when {
                // 输入越界时，步进一次直接落到最近边界（如 201 点“−”得到 200）。
                parsed != null && parsed > MAX_QUESTION_COUNT -> MAX_QUESTION_COUNT
                parsed != null && parsed < MIN_QUESTION_COUNT -> MIN_QUESTION_COUNT
                else -> (baseCount + delta).coerceIn(MIN_QUESTION_COUNT, MAX_QUESTION_COUNT)
            }
            val baseState = if (
                parsed != null && parsed in MIN_QUESTION_COUNT..MAX_QUESTION_COUNT &&
                parsed != current.questionCount
            ) {
                resolvePendingCount(current)
            } else {
                current
            }
            val applied = applyQuestionCountChange(baseState, target)
            recomputeValidation(
                refreshLayoutState(applied.copy(isDirty = true, isSaved = false))
            )
        }
    }

    // ── 分值 ──────────────────────────────────────────────────────────

    fun updateQuestionScoreText(questionIndex: Int, raw: String) {
        val sanitized = sanitizeScoreText(raw) ?: return
        edit { state ->
            if (questionIndex !in 0 until state.questionCount) return@edit state
            val previousText = state.scoreTexts[questionIndex] ?: ""
            val previousScore = state.questionScores[questionIndex] ?: 0.0
            val newScore = sanitized.toDoubleOrNull() ?: 0.0
            if (previousText == sanitized && previousScore == newScore) return@edit state
            state.copy(
                scoreTexts = state.scoreTexts + (questionIndex to sanitized),
                questionScores = state.questionScores + (questionIndex to newScore),
                scoreChangeHint = null,
            )
        }
    }

    /** 平均分配总分 100：每题 100/n，末题补齐到 100。 */
    fun equalizeScores() {
        edit { state ->
            val split = equalSplitScores(state.questionCount)
            val newScores = split.mapIndexed { index, value -> index to value }.toMap()
            val newTexts = split.mapIndexed { index, value -> index to formatScore(value) }.toMap()
            if (state.questionScores == newScores && state.scoreTexts == newTexts && state.scoreChangeHint == null) {
                state
            } else {
                state.copy(
                    questionScores = newScores,
                    scoreTexts = newTexts,
                    scoreChangeHint = null,
                )
            }
        }
    }

    // ── 选项数 / 答案 ─────────────────────────────────────────────────

    fun setQuestionOptionCount(questionIndex: Int, count: Int) {
        edit { state -> applyOptionCountChange(state, questionIndex, count) }
    }

    fun toggleAnswer(questionIndex: Int, option: String) {
        edit { state -> applyAnswerToggle(state, questionIndex, option) }
    }

    fun clearQuestionAnswers(questionIndex: Int) {
        edit { state -> applyClearAnswers(state, questionIndex) }
    }

    // ── 保存（master 保留 / 布局变更确认 / 旧图清理） ─────────────────

    /** 保存入口：先校验；若布局已改且存在 master，先弹确认；否则直接保存。 */
    fun requestSave() {
        val current = _state.value
        if (current.isSaving || current.isLoading || current.loadError != null) return

        val st = resolvedCurrent()
        val validation = validatePaper(st)
        if (validation.messages.isNotEmpty()) {
            _state.value = recomputeValidation(
                st.copy(
                    attemptedSave = true,
                    showValidationDialog = true,
                    showLayoutConfirmDialog = false,
                )
            )
            return
        }

        if (requiresLayoutConfirmation(st)) {
            _state.value = recomputeValidation(
                st.copy(
                    attemptedSave = false,
                    showValidationDialog = false,
                    showLayoutConfirmDialog = true,
                )
            )
            return
        }

        performSave()
    }

    /** 用户在“布局已修改，保存后需重新校准”对话框中确认。 */
    fun confirmLayoutChangeAndSave() {
        if (_state.value.isSaving) return
        _state.update { it.copy(showLayoutConfirmDialog = false) }
        performSave()
    }

    private fun performSave() {
        if (_state.value.isSaving) return
        val st = resolvedCurrent()
        val validation = validatePaper(st)
        if (validation.messages.isNotEmpty()) {
            _state.value = recomputeValidation(
                st.copy(
                    attemptedSave = true,
                    showValidationDialog = true,
                    showLayoutConfirmDialog = false,
                )
            )
            return
        }

        // 以当前状态为准计算 master 处理（纯函数，见 planSaveMaster）：
        // - 布局未变：原样保留 master（标题/分值/答案修改不影响气泡位置）；
        // - 布局已变且曾有 master：清空 master，保存后提示需重新校准。
        val masterPlan = planSaveMaster(st)

        _state.value = recomputeValidation(
            st.copy(
                isSaving = true,
                errorMessage = null,
                savedMessage = null,
                attemptedSave = false,
                showValidationDialog = false,
                showLayoutConfirmDialog = false,
            )
        )
        val snapshot = _state.value

        viewModelScope.launch {
            var newlyGeneratedPath: String? = null
            try {
                val optionCounts = (0 until snapshot.questionCount).map { index ->
                    (snapshot.optionCounts[index] ?: DEFAULT_OPTION_COUNT)
                        .coerceIn(MIN_OPTION_COUNT, MAX_OPTION_COUNT)
                }
                val scores = (0 until snapshot.questionCount).map { index ->
                    snapshot.questionScores[index] ?: 0.0
                }
                val correctAnswers = (0 until snapshot.questionCount).map { question ->
                    val validLabels = optionLabels(optionCounts[question])
                    snapshot.correctAnswers[question].orEmpty()
                        .filter { it in validLabels }
                        .distinct()
                        .sorted()
                }
                val spec = PaperSpec(
                    title = snapshot.title.trim(),
                    questionCount = snapshot.questionCount,
                    optionCounts = optionCounts,
                    questionScores = scores,
                )

                val result = withContext(Dispatchers.IO) {
                    paperGenerator.generate(context, spec, correctAnswers)
                }
                newlyGeneratedPath = result.imagePath

                val finalId = if (snapshot.paperId == "new" || snapshot.paperId.isBlank()) {
                    UUID.randomUUID().toString()
                } else {
                    snapshot.paperId
                }
                val createdAt = if (snapshot.createdAt > 0L) snapshot.createdAt else System.currentTimeMillis()
                val savedPaper = Paper(
                    id = finalId,
                    title = spec.title,
                    correctAnswerJson = result.correctAnswerJson,
                    templateJson = result.templateJson,
                    masterJson = masterPlan.preservedMasterJson,
                    imagePath = result.imagePath,
                    createdAt = createdAt,
                )

                withContext(Dispatchers.IO) {
                    paperRepository.savePaper(savedPaper)
                    // 保存成功后再清理旧 PNG；若旧图仍被其他答题卡引用则保留。
                    deleteOldImageIfUnused(snapshot.originalImagePath, result.imagePath)
                }

                // 状态收口（保留/清空 master、更新布局基线、保留 createdAt）由纯函数完成。
                val savedState = buildSavedState(
                    snapshot = snapshot,
                    finalPaperId = finalId,
                    createdAt = createdAt,
                    title = spec.title,
                    generatedImagePath = result.imagePath,
                    generatedTemplateJson = result.templateJson,
                    generatedCorrectAnswerJson = result.correctAnswerJson,
                    optionCounts = optionCounts,
                )
                _state.value = savedState
                Timber.i(
                    "答题卡已保存: id=$finalId, title=${spec.title}, questions=${snapshot.questionCount}, " +
                        "masterPreserved=${savedState.masterJson.isNotBlank()}, " +
                        "recalibrationPending=${savedState.recalibrationPending}"
                )
            } catch (e: OutOfMemoryError) {
                newlyGeneratedPath?.let { cleanupOrphanImage(it, snapshot.originalImagePath) }
                Timber.e("保存答题卡失败：内存不足")
                _state.update {
                    it.copy(
                        isSaving = false,
                        isDirty = true,
                        errorMessage = "保存失败：生成图片时内存不足，请减少题目数量后重试",
                    )
                }
            } catch (e: Exception) {
                newlyGeneratedPath?.let { cleanupOrphanImage(it, snapshot.originalImagePath) }
                Timber.e(e, "保存答题卡失败")
                _state.update {
                    it.copy(
                        isSaving = false,
                        isDirty = true,
                        errorMessage = "保存失败：${e.message?.takeIf { msg -> msg.isNotBlank() } ?: "请稍后重试"}",
                    )
                }
            }
        }
    }

    /**
     * 旧图清理：只在旧路径与新路径不同、且没有任何答题卡再引用旧路径时删除。
     * 查询失败时保守地不删除。任何异常都不影响保存结果。
     */
    private suspend fun deleteOldImageIfUnused(oldPath: String, newPath: String) {
        if (oldPath.isBlank() || oldPath == newPath) return
        runCatching {
            val stillUsed = paperRepository.getAllPapers().first().any { it.imagePath == oldPath }
            if (!stillUsed) {
                val file = File(oldPath)
                if (file.exists() && file.isFile) {
                    val deleted = file.delete()
                    if (!deleted) Timber.w("旧答题卡图片删除失败: $oldPath")
                }
            }
        }.onFailure { Timber.w(it, "检查/清理旧答题卡图片失败") }
    }

    private fun cleanupOrphanImage(path: String, oldPath: String) {
        if (path.isBlank() || path == oldPath) return
        runCatching {
            val file = File(path)
            if (file.exists() && file.isFile) file.delete()
        }.onFailure { Timber.w(it, "清理本次生成失败的图片失败: $path") }
    }

    // ── 对话框 / 消息 ─────────────────────────────────────────────────

    fun dismissValidationDialog() {
        _state.update { it.copy(showValidationDialog = false) }
    }

    fun dismissLayoutConfirmDialog() {
        _state.update { it.copy(showLayoutConfirmDialog = false) }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    fun consumeSavedMessage() {
        _state.update { it.copy(savedMessage = null) }
    }

    fun reportError(message: String) {
        _state.update { it.copy(errorMessage = message) }
    }
}
