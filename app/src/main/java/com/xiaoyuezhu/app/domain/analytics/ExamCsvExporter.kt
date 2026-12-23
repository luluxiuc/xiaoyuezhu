package com.xiaoyuezhu.app.domain.analytics

import com.xiaoyuezhu.app.domain.model.Grade
import com.xiaoyuezhu.app.domain.model.GradedQuestion
import java.math.BigDecimal
import java.math.RoundingMode

/**
 * 成绩 CSV 导出（纯 Kotlin，可单测）。
 *
 * 结构（`\n` 换行，**不写 BOM**；写文件时由调用方补 `\uFEFF`）：
 * ```
 * 学号,姓名,得分,总分,正确,半对,错误,未答,第1题,第2题,...        ← 表头
 * 01,张三,80,100,4,1,0,0,对,对,半对,错,...                     ← 数据行（顺序 = 传入 grades 顺序）
 * ...
 *                                                              ← 空行
 * 统计
 * 已批人数,3
 * 平均分,80
 * 最高分,90
 * 最低分,70
 * 及格率,66.7%
 *
 * 分数分布
 * 80-100,1
 * 60-79,1
 * ...
 *
 * 易错题
 * 第2题,2/3 人未全对,66.7%
 * ```
 *
 * 口径：
 * - 题号列取所有传入成绩逐题明细的并集（0 基 index 升序 → `第{index+1}题`），某成绩缺少该题明细时该格留空；
 * - 逐题状态：全对 `对`、半对 `半对`、严格错误 `错`、未答 `未答`；
 * - 正确/半对/错误/未答计数用成绩存储的快照字段；得分/总分用存储的 score/totalScore；
 * - 所有字段做 CSV 转义（逗号、双引号、CR/LF 加引号，内部引号翻倍）；
 * - 学号/姓名以 `= + - @` 开头（忽略前导空白）时前面加 `'` 防公式注入；
 * - 统计数据使用传入的 [ExamStats]（由 [ExamAnalytics.analyze] 计算）。
 */
object ExamCsvExporter {

    private const val FORMULA_PREFIXES = "=+-@"
    private const val MAX_DECIMALS = 2
    private const val PERCENT_DECIMALS = 1

    private const val CELL_CORRECT = "对"
    private const val CELL_PARTIAL = "半对"
    private const val CELL_WRONG = "错"
    private const val CELL_BLANK = "未答"

    fun build(
        grades: List<Grade>,
        detailsByGradeId: Map<String, List<GradedQuestion>>,
        stats: ExamStats
    ): String {
        val detailsByGrade: Map<String, List<GradedQuestion>> = grades.associate { grade ->
            grade.id to detailsByGradeId[grade.id].orEmpty()
        }
        // 题号列：所有成绩逐题明细的并集，升序；不假设题号连续。
        val questionIndices = detailsByGrade.values
            .asSequence()
            .flatten()
            .map { it.index }
            .filter { it >= 0 }
            .distinct()
            .sorted()
            .toList()

        val out = StringBuilder()
        val header = mutableListOf("学号", "姓名", "得分", "总分", "正确", "半对", "错误", "未答")
        questionIndices.forEach { header += "第${it + 1}题" }
        out.append(header.joinToString(",") { csvField(it) }).append('\n')

        for (grade in grades) {
            val detailsByIndex = detailsByGrade[grade.id].orEmpty().associateBy { it.index }
            val row = mutableListOf(
                formulaSafe(grade.studentId),
                formulaSafe(grade.studentName),
                formatNumber(grade.score),
                formatNumber(grade.totalScore),
                grade.correctCount.toString(),
                grade.partialCount.toString(),
                grade.wrongCount.toString(),
                grade.blankCount.toString()
            )
            questionIndices.forEach { index ->
                row += cellFor(detailsByIndex[index])
            }
            out.append(row.joinToString(",") { csvField(it) }).append('\n')
        }

        // ── 末尾统计与易错题 ────────────────────────────────────────────────
        out.append('\n')
        out.append("统计\n")
        appendRow(out, "已批人数", stats.gradedCount.toString())
        appendRow(out, "平均分", formatNumber(stats.averageScore))
        appendRow(out, "最高分", formatNumber(stats.highestScore))
        appendRow(out, "最低分", formatNumber(stats.lowestScore))
        appendRow(out, "及格率", formatPercent(stats.passRate))

        out.append('\n')
        out.append("分数分布\n")
        if (stats.distribution.isEmpty()) {
            out.append("无\n")
        } else {
            stats.distribution.forEach { bucket ->
                appendRow(out, bucket.label, bucket.count.toString())
            }
        }

        out.append('\n')
        out.append("易错题\n")
        if (stats.mostMissedQuestions.isEmpty()) {
            out.append("无\n")
        } else {
            stats.mostMissedQuestions.forEach { stat ->
                appendRow(
                    out,
                    "第${stat.questionIndex + 1}题",
                    "${stat.missedCount}/${stat.totalAnswers} 人未全对",
                    formatPercent(stat.missRate)
                )
            }
        }
        return out.toString()
    }

    // ── 单元格 / 转义 ────────────────────────────────────────────────────────

    private fun cellFor(question: GradedQuestion?): String = when {
        question == null -> ""
        question.isCorrect -> CELL_CORRECT
        question.isPartial -> CELL_PARTIAL
        question.isBlank -> CELL_BLANK
        else -> CELL_WRONG
    }

    /** 公式注入防护：学号/姓名以 `= + - @` 开头（忽略前导空白）时加 `'` 前缀。 */
    private fun formulaSafe(raw: String): String {
        val firstNonSpace = raw.firstOrNull { !it.isWhitespace() } ?: return raw
        return if (firstNonSpace in FORMULA_PREFIXES) "'$raw" else raw
    }

    /** RFC 4180 风格转义：含逗号、双引号、CR/LF 时整体加双引号，内部双引号翻倍。 */
    private fun csvField(raw: String): String {
        val needsQuote = raw.any { it == ',' || it == '"' || it == '\n' || it == '\r' }
        return if (needsQuote) "\"" + raw.replace("\"", "\"\"") + "\"" else raw
    }

    private fun appendRow(out: StringBuilder, vararg fields: String) {
        out.append(fields.joinToString(",") { csvField(it) }).append('\n')
    }

    // ── 数字格式化 ───────────────────────────────────────────────────────────

    /** 得分/总分/平均分等：最多 2 位小数，去掉无意义的尾随 0（80.0 → `80`，80.5 → `80.5`，66.666 → `66.67`）。 */
    private fun formatNumber(value: Double, maxDecimals: Int = MAX_DECIMALS): String {
        if (value.isNaN()) return "0"
        if (value.isInfinite()) return value.toString()
        val rounded = BigDecimal.valueOf(value)
            .setScale(maxDecimals, RoundingMode.HALF_UP)
            .stripTrailingZeros()
        return if (rounded.scale() < 0) rounded.setScale(0).toPlainString() else rounded.toPlainString()
    }

    /** 比率（0..1）→ 百分比文本（`66.666…` → `66.7%`，`1.0` → `100%`）。 */
    private fun formatPercent(rate: Double, maxDecimals: Int = PERCENT_DECIMALS): String {
        if (!rate.isFinite()) return "0%"
        return formatNumber(rate * 100.0, maxDecimals) + "%"
    }
}
