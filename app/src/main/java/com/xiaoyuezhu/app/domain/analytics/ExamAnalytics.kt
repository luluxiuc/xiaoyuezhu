package com.xiaoyuezhu.app.domain.analytics

import com.xiaoyuezhu.app.domain.model.Grade
import com.xiaoyuezhu.app.domain.model.GradedQuestion
import java.math.BigDecimal
import kotlin.math.ceil
import kotlin.math.floor

/** 易错题统计：某题“未全对”（半对 + 严格错误）的人数与占比。 */
data class QuestionMissStat(
    /** 0 基题号（与 [GradedQuestion.index] 一致；展示时 +1）。 */
    val questionIndex: Int,
    val missedCount: Int,
    /** 分母：有成绩人数（[ExamStats.gradedCount]）。 */
    val totalAnswers: Int,
    val missRate: Double
)

/** 分数分布段（高到低展示；[label] 形如 `80-100`）。 */
data class ScoreBucket(val label: String, val count: Int)

/** 一场考试的成绩统计快照（全部基于批改时存储的 score / details，不回看当前答案键）。 */
data class ExamStats(
    val gradedCount: Int,
    val averageScore: Double,
    val highestScore: Double,
    val lowestScore: Double,
    val passRate: Double,
    val distribution: List<ScoreBucket>,
    val mostMissedQuestions: List<QuestionMissStat>
)

/**
 * 成绩分析纯逻辑（无 Android 依赖，可单测）。
 *
 * 统计口径：
 * - 平均分/最高分/最低分一律用存储的 `Grade.score`；无成绩时均为 0.0。
 * - 及格：`totalScore > 0 && score / totalScore >= passRatio`；`passRate = 及格人数 / gradedCount`（0..1，空成绩为 0.0）。
 * - 分数分布：固定 5 段、按 `max(totalScore)` 动态分段、**高到低**输出、含空段、用 `floor(score).toInt()` 落桶。
 *   满分 100 时按契约算法得到 `0-19, 20-39, 40-59, 60-79, 80-100`（输出顺序 `80-100` → `0-19`）；
 *   60 分落 `60-79` 且及格；80.5 分（floor=80）落 `80-100`。
 *   当满分过小或非 5 的倍数导致契约公式出现反向/重叠区间（如满分 6、7、11、10.5）时，
 *   使用同一 `seg` 思路的连续切点回退，保证 5 段连续、不重叠、覆盖 `0..total`，且所有成绩都能落桶（桶计数之和 = gradedCount）。
 * - 易错题：`!isCorrect && !isBlank`（半对 + 严格错误）计为“未全对”；分母 = 有成绩人数；
 *   按 missedCount 降序、题号升序取前 5；全对/未答不列出；无逐题明细时为空。
 */
object ExamAnalytics {

    const val DEFAULT_PASS_RATIO = 0.6

    private const val BUCKET_COUNT = 5
    private const val MAX_MISSED_QUESTIONS = 5

    fun analyze(
        grades: List<Grade>,
        detailsByGradeId: Map<String, List<GradedQuestion>>,
        passRatio: Double = DEFAULT_PASS_RATIO
    ): ExamStats {
        val gradedCount = grades.size
        val averageScore = if (gradedCount == 0) {
            0.0
        } else {
            grades.sumOf { it.score } / gradedCount
        }
        val highestScore = grades.maxOfOrNull { it.score } ?: 0.0
        val lowestScore = grades.minOfOrNull { it.score } ?: 0.0
        val passCount = grades.count { grade ->
            grade.totalScore > 0.0 && grade.score / grade.totalScore >= passRatio
        }
        val passRate = if (gradedCount == 0) 0.0 else passCount.toDouble() / gradedCount

        return ExamStats(
            gradedCount = gradedCount,
            averageScore = averageScore,
            highestScore = highestScore,
            lowestScore = lowestScore,
            passRate = passRate,
            distribution = buildDistribution(grades),
            mostMissedQuestions = buildMostMissedQuestions(grades, detailsByGradeId, gradedCount)
        )
    }

    // ── 分数分布 ─────────────────────────────────────────────────────────────

    /**
     * 计算 5 个分段（低 → 高）：`low` 为整数下限，`high` 为上限（最高段为满分，可能是小数）。
     * 正常满分（如 100、120、50）完全遵循契约公式；极小/异常满分走回退，保证区间合法。
     */
    private fun computeRanges(rawTotal: Double): List<Pair<Int, Double>> {
        val total = if (rawTotal.isFinite() && rawTotal > 0.0) rawTotal else 0.0
        // 满分 < 4 时无法用整数分点切成 5 个非空区间：退化为 0-0、1-1、2-2、3-3、4-4（含空段）。
        if (total < 4.0) {
            return (0 until BUCKET_COUNT).map { it to it.toDouble() }
        }
        val seg = ceil(total / BUCKET_COUNT.toDouble()).toInt().coerceAtLeast(1)
        if (4 * seg <= total) {
            // 契约算法：low = i*seg；high = if (i==4) total else min(total, (i+1)*seg - 1)
            return (0 until BUCKET_COUNT).map { i ->
                val low = i * seg
                val high = if (i == BUCKET_COUNT - 1) total else minOf(total, ((i + 1) * seg - 1).toDouble())
                low to high
            }
        }
        // 回退（仅当 4*seg > total，例如满分 6、7、11、10.5）：
        // 以 i*seg 为期望切点，保证切点严格递增且为后续每段至少留 1 个整数值，
        // 最终 5 段连续、不重叠、覆盖 0..total。
        val end = floor(total).toInt() + 1
        val cuts = IntArray(BUCKET_COUNT)
        cuts[0] = 0
        for (i in 1 until BUCKET_COUNT) {
            val desired = i * seg
            val maxAllowed = end - (BUCKET_COUNT - i)
            cuts[i] = minOf(maxOf(cuts[i - 1] + 1, desired), maxAllowed)
        }
        return (0 until BUCKET_COUNT).map { i ->
            val low = cuts[i]
            val high = if (i == BUCKET_COUNT - 1) total else (cuts[i + 1] - 1).toDouble()
            low to high
        }
    }

    private fun buildDistribution(grades: List<Grade>): List<ScoreBucket> {
        val rawTotal = grades.maxOfOrNull { it.totalScore } ?: 0.0
        val total = if (rawTotal.isFinite() && rawTotal > 0.0) rawTotal else 0.0
        val ranges = computeRanges(total)
        val counts = IntArray(BUCKET_COUNT)
        val maxBucketValue = floor(total).toInt().coerceAtLeast(0)
        for (grade in grades) {
            // 用 floor(score) 落桶；异常数据（负分/超过满分）夹到 [0, floor(total)]，保证桶计数之和 = gradedCount。
            val value = floor(grade.score).toInt().coerceIn(0, maxBucketValue)
            val index = ranges.indexOfFirst { value >= it.first && value <= it.second }
            if (index >= 0) counts[index]++
        }
        // 高到低输出（80-100 在最前）。
        return (BUCKET_COUNT - 1 downTo 0).map { i ->
            val (low, high) = ranges[i]
            ScoreBucket(label = "$low-${formatBound(high)}", count = counts[i])
        }
    }

    private fun formatBound(value: Double): String {
        if (!value.isFinite()) return "0"
        if (value == floor(value)) return value.toLong().toString()
        return BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
    }

    // ── 易错题 ───────────────────────────────────────────────────────────────

    private fun buildMostMissedQuestions(
        grades: List<Grade>,
        detailsByGradeId: Map<String, List<GradedQuestion>>,
        gradedCount: Int
    ): List<QuestionMissStat> {
        if (grades.isEmpty()) return emptyList()
        val detailsByGrade: List<List<GradedQuestion>> = grades.map { grade ->
            detailsByGradeId[grade.id].orEmpty()
        }
        // 题号取所有成绩逐题明细的并集（0 基，升序），不假设题号一定连续。
        val questionIndices = sortedSetOf<Int>()
        detailsByGrade.forEach { details ->
            details.forEach { question -> if (question.index >= 0) questionIndices += question.index }
        }
        if (questionIndices.isEmpty()) return emptyList()

        val stats = mutableListOf<QuestionMissStat>()
        for (questionIndex in questionIndices) {
            var missedCount = 0
            for (details in detailsByGrade) {
                val question = details.firstOrNull { it.index == questionIndex } ?: continue
                // 半对 + 严格错误 = 未全对；未答不计入；全对不计入。
                if (!question.isCorrect && !question.isBlank) missedCount++
            }
            if (missedCount == 0) continue
            stats += QuestionMissStat(
                questionIndex = questionIndex,
                missedCount = missedCount,
                totalAnswers = gradedCount,
                missRate = if (gradedCount == 0) 0.0 else missedCount.toDouble() / gradedCount
            )
        }
        return stats
            .sortedWith(
                compareByDescending<QuestionMissStat> { it.missedCount }
                    .thenBy { it.questionIndex }
            )
            .take(MAX_MISSED_QUESTIONS)
    }
}
