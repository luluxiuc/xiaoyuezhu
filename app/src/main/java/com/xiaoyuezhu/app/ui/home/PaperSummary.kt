package com.xiaoyuezhu.app.ui.home

import com.xiaoyuezhu.app.domain.model.AnswerItemJson
import com.xiaoyuezhu.app.domain.model.Paper
import com.xiaoyuezhu.app.domain.model.TemplateJson
import kotlinx.serialization.decodeFromString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 首页 / 开始批改页展示答题卡时用到的轻量摘要。
 * 只做展示（题数、总分、选项概览、多选数量），不参与判分；判分仍以 Paper 中的 JSON 为准。
 */
data class PaperSummary(
    val questionCount: Int = 0,
    val totalScore: Double = 100.0,
    val optionCounts: List<Int> = emptyList(),
    val multiSelectCount: Int = 0
) {
    /** 例如「每题 4 个选项」「每题 2–4 个选项」「选项数未设置」 */
    val optionSummary: String
        get() {
            val counts = optionCounts.filter { it > 0 }.distinct().sorted()
            return when {
                counts.isEmpty() -> "选项数未设置"
                counts.size == 1 -> "每题 ${counts.first()} 个选项"
                else -> "每题 ${counts.first()}–${counts.last()} 个选项"
            }
        }

    /** 例如「含 2 道多选」；没有多选时为 null */
    val multiSelectSummary: String?
        get() = if (multiSelectCount > 0) "含 $multiSelectCount 道多选" else null

    /** 例如「共 20 题 · 总分 100 分」 */
    val metaLine: String
        get() = if (questionCount > 0) {
            "共 $questionCount 题 · 总分 ${formatScoreText(totalScore)} 分"
        } else {
            "题数未设置 · 总分 ${formatScoreText(totalScore)} 分"
        }

    /** 例如「每题 4 个选项 · 含 2 道多选」 */
    val optionLine: String
        get() = listOfNotNull(optionSummary, multiSelectSummary).joinToString(" · ")
}

private val summaryJson = Json {
    ignoreUnknownKeys = true
    isLenient = true
    coerceInputValues = true
}

/**
 * 解析答题卡模板与预设答案，得到展示摘要。
 * 解析失败时回退到安全默认值，绝不因为旧数据/脏数据让首页崩溃。
 */
fun Paper.toSummary(): PaperSummary {
    val answers: List<AnswerItemJson> = runCatching {
        summaryJson.decodeFromString<List<AnswerItemJson>>(correctAnswerJson)
    }.getOrDefault(emptyList())

    val template: TemplateJson? = runCatching {
        summaryJson.decodeFromString<TemplateJson>(templateJson)
    }.getOrNull()
    val templateRoot: JsonObject? = runCatching {
        summaryJson.parseToJsonElement(templateJson).jsonObject
    }.getOrNull()
    val hasExplicitQuestionCount = templateRoot?.containsKey("questionCount") == true

    val questionCount = if (hasExplicitQuestionCount) {
        (template?.questionCount ?: 0).coerceAtLeast(0)
    } else {
        answers.size
    }
    val optionCounts = when {
        template == null -> emptyList()
        template.optionCounts.isNotEmpty() -> template.optionCounts
        hasExplicitQuestionCount && template.questionCount > 0 ->
            List(template.questionCount) { template.optionCount }
        else -> emptyList()
    }
    val totalScore = template?.totalScore ?: 100.0
    val multiSelectCount = answers.count { it.selectedOptions.size > 1 }

    return PaperSummary(
        questionCount = questionCount,
        totalScore = totalScore,
        optionCounts = optionCounts,
        multiSelectCount = multiSelectCount
    )
}

/** 分数展示：整数不带小数点，小数最多保留两位（100 → "100"，62.5 → "62.5"）。 */
fun formatScoreText(value: Double): String {
    if (value == value.toLong().toDouble()) return value.toLong().toString()
    return String.format(Locale.US, "%.2f", value).trimEnd('0').trimEnd('.')
}

/** 创建日期展示：yyyy-MM-dd。 */
fun formatDateText(timestamp: Long): String =
    SimpleDateFormat("yyyy-MM-dd", Locale.getDefault()).format(Date(timestamp))
