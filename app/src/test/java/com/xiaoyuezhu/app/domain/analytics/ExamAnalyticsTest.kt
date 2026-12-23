package com.xiaoyuezhu.app.domain.analytics

import com.xiaoyuezhu.app.domain.model.Grade
import com.xiaoyuezhu.app.domain.model.GradedQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ExamAnalytics 口径测试：平均/最高/最低/及格率/5 段分布/易错题（半对+错误、未答排除、排序、并列、Top5）。
 */
class ExamAnalyticsTest {

    // ── 测试夹具 ─────────────────────────────────────────────────────────────

    private fun grade(
        id: String,
        score: Double,
        total: Double = 100.0,
        studentId: String = id,
        studentName: String = ""
    ): Grade = Grade(
        id = id,
        examId = "exam-1",
        studentId = studentId,
        studentName = studentName,
        score = score,
        totalScore = total
    )

    private fun correct(index: Int, max: Double = 10.0): GradedQuestion = GradedQuestion(
        index = index,
        correctAnswer = listOf("A", "B"),
        studentAnswer = listOf("A", "B"),
        isCorrect = true,
        isPartial = false,
        isBlank = false,
        earnedScore = max,
        maxScore = max
    )

    private fun partial(index: Int, max: Double = 10.0): GradedQuestion = GradedQuestion(
        index = index,
        correctAnswer = listOf("A", "B"),
        studentAnswer = listOf("A"),
        isCorrect = false,
        isPartial = true,
        isBlank = false,
        earnedScore = max / 2.0,
        maxScore = max
    )

    private fun wrong(index: Int, max: Double = 10.0): GradedQuestion = GradedQuestion(
        index = index,
        correctAnswer = listOf("A"),
        studentAnswer = listOf("B"),
        isCorrect = false,
        isPartial = false,
        isBlank = false,
        earnedScore = 0.0,
        maxScore = max
    )

    private fun blank(index: Int, max: Double = 10.0): GradedQuestion = GradedQuestion(
        index = index,
        correctAnswer = listOf("A"),
        studentAnswer = emptyList(),
        isCorrect = false,
        isPartial = false,
        isBlank = true,
        earnedScore = 0.0,
        maxScore = max
    )

    private fun labels(stats: ExamStats): List<String> = stats.distribution.map { it.label }
    private fun counts(stats: ExamStats): List<Int> = stats.distribution.map { it.count }

    // ── 空数据 ───────────────────────────────────────────────────────────────

    @Test
    fun `empty grades produce zero stats and five empty buckets`() {
        val stats = ExamAnalytics.analyze(emptyList(), emptyMap())

        assertEquals(0, stats.gradedCount)
        assertEquals(0.0, stats.averageScore, 1e-9)
        assertEquals(0.0, stats.highestScore, 1e-9)
        assertEquals(0.0, stats.lowestScore, 1e-9)
        assertEquals(0.0, stats.passRate, 1e-9)
        assertEquals(5, stats.distribution.size)
        assertTrue(stats.distribution.all { it.count == 0 })
        assertTrue(stats.mostMissedQuestions.isEmpty())
    }

    // ── 基础统计 + 100 分制 5 段分布 ─────────────────────────────────────────

    @Test
    fun `basic stats use stored scores`() {
        val grades = listOf(
            grade("g1", 80.0),
            grade("g2", 59.0),
            grade("g3", 60.0),
            grade("g4", 0.0),
            grade("g5", 80.5)
        )
        val stats = ExamAnalytics.analyze(grades, emptyMap())

        assertEquals(5, stats.gradedCount)
        // (80 + 59 + 60 + 0 + 80.5) / 5 = 279.5 / 5 = 55.9
        assertEquals(55.9, stats.averageScore, 1e-9)
        assertEquals(80.5, stats.highestScore, 1e-9)
        assertEquals(0.0, stats.lowestScore, 1e-9)
        // 及格：80、60（0.6 边界）、80.5；59 与 0 不及格 → 3/5
        assertEquals(0.6, stats.passRate, 1e-9)
    }

    @Test
    fun `100 point distribution labels and counts high to low`() {
        val grades = listOf(
            grade("g1", 80.0),
            grade("g2", 59.0),
            grade("g3", 60.0),
            grade("g4", 0.0),
            grade("g5", 80.5)
        )
        val stats = ExamAnalytics.analyze(grades, emptyMap())

        assertEquals(listOf("80-100", "60-79", "40-59", "20-39", "0-19"), labels(stats))
        // 80→80-100；59→40-59；60→60-79；0→0-19；80.5（floor=80）→80-100
        assertEquals(listOf(2, 1, 1, 0, 1), counts(stats))
        assertEquals(5, stats.distribution.sumOf { it.count })
    }

    @Test
    fun `every integer score 0 to 100 lands in exactly one bucket`() {
        val grades = (0..100).map { score ->
            grade("g$score", score.toDouble(), total = 100.0, studentId = score.toString().padStart(2, '0'))
        }
        val stats = ExamAnalytics.analyze(grades, emptyMap())

        assertEquals(101, stats.gradedCount)
        assertEquals(50.0, stats.averageScore, 1e-9)
        assertEquals(100.0, stats.highestScore, 1e-9)
        assertEquals(0.0, stats.lowestScore, 1e-9)
        assertEquals(listOf("80-100", "60-79", "40-59", "20-39", "0-19"), labels(stats))
        // 80..100 共 21 人；60..79 / 40..59 / 20..39 / 0..19 各 20 人
        assertEquals(listOf(21, 20, 20, 20, 20), counts(stats))
        assertEquals(101, stats.distribution.sumOf { it.count })
        // 及格：60..100 共 41 人
        assertEquals(41.0 / 101.0, stats.passRate, 1e-9)
    }

    // ── 及格边界 ─────────────────────────────────────────────────────────────

    @Test
    fun `60 out of 100 passes and 59_99 does not`() {
        val pass = ExamAnalytics.analyze(listOf(grade("a", 60.0)), emptyMap())
        assertEquals(1.0, pass.passRate, 1e-9)
        assertEquals(listOf("80-100", "60-79", "40-59", "20-39", "0-19"), labels(pass))
        // 60 落 60-79
        assertEquals(1, pass.distribution.first { it.label == "60-79" }.count)

        val fail = ExamAnalytics.analyze(listOf(grade("b", 59.99)), emptyMap())
        assertEquals(0.0, fail.passRate, 1e-9)
        // floor(59.99) = 59 → 40-59
        assertEquals(1, fail.distribution.first { it.label == "40-59" }.count)
    }

    @Test
    fun `half credit can still pass when score over total reaches ratio`() {
        // 多选半对得一半分：60 分满分 100，得 60（例如 3 题各 20 分，1 题全对 + 1 题半对 + 1 题全对…）
        val stats = ExamAnalytics.analyze(listOf(grade("a", 60.0, total = 100.0)), emptyMap())
        assertEquals(1.0, stats.passRate, 1e-9)
    }

    @Test
    fun `total score zero never passes`() {
        val grades = listOf(
            grade("a", 0.0, total = 0.0),
            grade("b", 10.0, total = 0.0)
        )
        val stats = ExamAnalytics.analyze(grades, emptyMap())
        assertEquals(0.0, stats.passRate, 1e-9)
        assertEquals(2, stats.gradedCount)
    }

    @Test
    fun `custom pass ratio is honoured`() {
        val grades = listOf(
            grade("g1", 80.0),
            grade("g2", 79.0),
            grade("g3", 100.0),
            grade("g4", 50.0)
        )
        val stats = ExamAnalytics.analyze(grades, emptyMap(), passRatio = 0.8)
        // 80/100 = 0.8 ✓；79 ✗；100 ✓；50 ✗ → 2/4
        assertEquals(0.5, stats.passRate, 1e-9)

        val strict = ExamAnalytics.analyze(grades, emptyMap(), passRatio = 0.95)
        // 仅 100 分及格
        assertEquals(0.25, strict.passRate, 1e-9)
    }

    // ── 动态满分 ─────────────────────────────────────────────────────────────

    @Test
    fun `dynamic total 60 segments`() {
        // 满分 60：seg = ceil(60/5) = 12 → 0-11, 12-23, 24-35, 36-47, 48-60
        val grades = listOf(
            grade("g1", 60.0, total = 60.0),
            grade("g2", 48.0, total = 60.0),
            grade("g3", 47.0, total = 60.0),
            grade("g4", 36.0, total = 60.0),
            grade("g5", 35.9, total = 60.0),
            grade("g6", 12.0, total = 60.0),
            grade("g7", 11.9, total = 60.0),
            grade("g8", 0.0, total = 60.0)
        )
        val stats = ExamAnalytics.analyze(grades, emptyMap())

        assertEquals(listOf("48-60", "36-47", "24-35", "12-23", "0-11"), labels(stats))
        // 48-60: 60,48；36-47: 47,36；24-35: 35.9(floor 35)；12-23: 12；0-11: 11.9(floor 11), 0
        assertEquals(listOf(2, 2, 1, 1, 2), counts(stats))
        assertEquals(8, stats.distribution.sumOf { it.count })
        // 及格：60、48、47、36（36/60 = 0.6）；35.9 不足 0.6 → 4/8
        assertEquals(0.5, stats.passRate, 1e-9)
        assertEquals(31.35, stats.averageScore, 1e-9)
        assertEquals(60.0, stats.highestScore, 1e-9)
        assertEquals(0.0, stats.lowestScore, 1e-9)
    }

    @Test
    fun `dynamic total 150 segments`() {
        // 满分 150：seg = 30 → 0-29, 30-59, 60-89, 90-119, 120-150
        val scores = listOf(150.0, 120.0, 119.0, 90.0, 89.0, 60.0, 59.0, 30.0, 29.0, 0.0)
        val grades = scores.mapIndexed { i, s -> grade("g$i", s, total = 150.0) }
        val stats = ExamAnalytics.analyze(grades, emptyMap())

        assertEquals(listOf("120-150", "90-119", "60-89", "30-59", "0-29"), labels(stats))
        assertEquals(listOf(2, 2, 2, 2, 2), counts(stats))
        // 130? no；及格：150、120、119、90（90/150=0.6）→ 4/10
        assertEquals(0.4, stats.passRate, 1e-9)
        assertEquals(150.0, stats.highestScore, 1e-9)
        assertEquals(0.0, stats.lowestScore, 1e-9)
    }

    @Test
    fun `small odd totals still cover every score without overlap`() {
        // 满分 7：seg=2，4*seg=8 > 7，走连续切点回退 → 0-1, 2-3, 4-5, 6-6, 7-7
        val total7 = (0..7).map { grade("g$it", it.toDouble(), total = 7.0) }
        val stats7 = ExamAnalytics.analyze(total7, emptyMap())
        assertEquals(listOf("7-7", "6-6", "4-5", "2-3", "0-1"), labels(stats7))
        assertEquals(listOf(1, 1, 2, 2, 2), counts(stats7))
        assertEquals(8, stats7.distribution.sumOf { it.count })
        assertEquals(1, stats7.distribution.first().count) // 满分 7 落最高段
        assertEquals(2, stats7.distribution.last().count) // 0、1 分落最低段 0-1

        // 满分 11：seg=3，4*seg=12 > 11 → 0-2, 3-5, 6-8, 9-10, 11-11
        val total11 = (0..11).map { grade("g$it", it.toDouble(), total = 11.0) }
        val stats11 = ExamAnalytics.analyze(total11, emptyMap())
        assertEquals(listOf("11-11", "9-10", "6-8", "3-5", "0-2"), labels(stats11))
        assertEquals(listOf(1, 2, 3, 3, 3), counts(stats11))
        assertEquals(12, stats11.distribution.sumOf { it.count })
        assertEquals(1, stats11.distribution.first().count)

        // 满分 6：seg=2，4*seg=8 > 6 → 0-1, 2-3, 4-4, 5-5, 6-6
        val total6 = (0..6).map { grade("g$it", it.toDouble(), total = 6.0) }
        val stats6 = ExamAnalytics.analyze(total6, emptyMap())
        assertEquals(listOf("6-6", "5-5", "4-4", "2-3", "0-1"), labels(stats6))
        assertEquals(listOf(1, 1, 1, 2, 2), counts(stats6))
        assertEquals(7, stats6.distribution.sumOf { it.count })
        assertEquals(1, stats6.distribution.first().count)
    }

    @Test
    fun `distribution clamps out of range scores so counts always sum to graded count`() {
        val grades = listOf(
            grade("g1", -5.0, total = 100.0),
            grade("g2", 120.0, total = 100.0),
            grade("g3", 50.0, total = 100.0)
        )
        val stats = ExamAnalytics.analyze(grades, emptyMap())
        assertEquals(3, stats.gradedCount)
        assertEquals(3, stats.distribution.sumOf { it.count })
        // -5 夹到 0 → 0-19；120 夹到 100 → 80-100；50 → 40-59
        assertEquals(listOf("80-100", "60-79", "40-59", "20-39", "0-19"), labels(stats))
        assertEquals(listOf(1, 0, 1, 0, 1), counts(stats))
    }

    // ── 易错题 ───────────────────────────────────────────────────────────────

    @Test
    fun `most missed counts partial and wrong but excludes correct and blank`() {
        val grades = listOf(
            grade("g1", 100.0),
            grade("g2", 80.0),
            grade("g3", 60.0),
            grade("g4", 0.0)
        )
        val details = mapOf(
            // q0 全对；q1：对/半对/错/未答；q2：错/错/错/对；q3：未答/未答/对/对
            "g1" to listOf(correct(0), correct(1), wrong(2), blank(3)),
            "g2" to listOf(correct(0), partial(1), wrong(2), blank(3)),
            "g3" to listOf(correct(0), wrong(1), wrong(2), correct(3)),
            "g4" to listOf(correct(0), blank(1), correct(2), correct(3))
        )
        val stats = ExamAnalytics.analyze(grades, details)

        // q2: 3 人未全对（全为错误）→ 3/4；q1: 半对 1 + 错误 1 = 2 人 → 2/4；q0/q3 全对/未答不计 → 不列出
        assertEquals(2, stats.mostMissedQuestions.size)
        val q2 = stats.mostMissedQuestions[0]
        assertEquals(2, q2.questionIndex)
        assertEquals(3, q2.missedCount)
        assertEquals(4, q2.totalAnswers)
        assertEquals(0.75, q2.missRate, 1e-9)

        val q1 = stats.mostMissedQuestions[1]
        assertEquals(1, q1.questionIndex)
        assertEquals(2, q1.missedCount)
        assertEquals(4, q1.totalAnswers)
        assertEquals(0.5, q1.missRate, 1e-9)

        assertFalse(stats.mostMissedQuestions.any { it.questionIndex == 0 })
        assertFalse(stats.mostMissedQuestions.any { it.questionIndex == 3 })
    }

    @Test
    fun `most missed sorts by count desc then index asc and keeps top five`() {
        // 5 人、7 题；期望未全对人数：q0=1, q1=2, q2=3, q3=4, q4=5, q5=2, q6=1
        val missed = listOf(1, 2, 3, 4, 5, 2, 1)
        val grades = (0 until 5).map { i -> grade("g$i", 100.0 - i * 10.0) }
        val details = (0 until 5).associate { gi ->
            "g$gi" to (0 until 7).map { qi ->
                if (gi < missed[qi]) wrong(qi) else correct(qi)
            }
        }
        val stats = ExamAnalytics.analyze(grades, details)

        // 排序：q4(5), q3(4), q2(3), q1(2), q5(2) —— q1 与 q5 并列，题号升序；仅取前 5
        assertEquals(listOf(4, 3, 2, 1, 5), stats.mostMissedQuestions.map { it.questionIndex })
        assertEquals(listOf(5, 4, 3, 2, 2), stats.mostMissedQuestions.map { it.missedCount })
        assertEquals(listOf(1.0, 0.8, 0.6, 0.4, 0.4), stats.mostMissedQuestions.map { it.missRate })
        assertTrue(stats.mostMissedQuestions.all { it.totalAnswers == 5 })
        // q0、q6 被 Top5 截断
        assertFalse(stats.mostMissedQuestions.any { it.questionIndex == 0 })
        assertFalse(stats.mostMissedQuestions.any { it.questionIndex == 6 })
    }

    @Test
    fun `most missed tie breaks by question index ascending`() {
        // q5 与 q2 都是 2 人未全对 → q2 在前
        val grades = listOf(grade("g1", 50.0), grade("g2", 60.0), grade("g3", 70.0))
        val details = mapOf(
            "g1" to listOf(wrong(5), wrong(2)),
            "g2" to listOf(wrong(5), wrong(2)),
            "g3" to listOf(correct(5), correct(2))
        )
        val stats = ExamAnalytics.analyze(grades, details)
        assertEquals(listOf(2, 5), stats.mostMissedQuestions.map { it.questionIndex })
        assertEquals(listOf(2, 2), stats.mostMissedQuestions.map { it.missedCount })
        // 分母 = 有成绩人数 3，而不是仅有明细的人数
        assertEquals(listOf(3, 3), stats.mostMissedQuestions.map { it.totalAnswers })
        assertEquals(2.0 / 3.0, stats.mostMissedQuestions[0].missRate, 1e-9)
    }

    @Test
    fun `most missed denominator is graded count even when some details are missing`() {
        val grades = listOf(grade("g1", 60.0), grade("g2", 70.0), grade("g3", 80.0))
        val details = mapOf(
            "g1" to listOf(wrong(0)),
            "g2" to listOf(correct(0))
            // g3 无明细（旧数据回退失败等场景）：不计未全对，但仍在分母里
        )
        val stats = ExamAnalytics.analyze(grades, details)
        assertEquals(1, stats.mostMissedQuestions.size)
        val q0 = stats.mostMissedQuestions[0]
        assertEquals(0, q0.questionIndex)
        assertEquals(1, q0.missedCount)
        assertEquals(3, q0.totalAnswers)
        assertEquals(1.0 / 3.0, q0.missRate, 1e-9)
    }

    @Test
    fun `most missed ignores details for grades not in the list`() {
        val grades = listOf(grade("g1", 60.0), grade("g2", 70.0))
        val details = mapOf(
            "g1" to listOf(wrong(0)),
            "g2" to listOf(correct(0)),
            "ghost" to listOf(wrong(0), wrong(9))
        )
        val stats = ExamAnalytics.analyze(grades, details)
        assertEquals(1, stats.mostMissedQuestions.size)
        val q0 = stats.mostMissedQuestions[0]
        assertEquals(0, q0.questionIndex)
        assertEquals(1, q0.missedCount)
        assertEquals(2, q0.totalAnswers)
        assertFalse(stats.mostMissedQuestions.any { it.questionIndex == 9 })
    }

    @Test
    fun `most missed is empty when details are absent`() {
        val grades = listOf(grade("g1", 80.0), grade("g2", 90.0))
        val stats = ExamAnalytics.analyze(grades, emptyMap())
        assertTrue(stats.mostMissedQuestions.isEmpty())
        // 分数统计仍正常
        assertEquals(2, stats.gradedCount)
        assertEquals(85.0, stats.averageScore, 1e-9)
    }

    @Test
    fun `most missed ignores all-correct and all-blank questions`() {
        val grades = listOf(grade("g1", 100.0), grade("g2", 100.0))
        val details = mapOf(
            "g1" to listOf(correct(0), blank(1)),
            "g2" to listOf(correct(0), blank(1))
        )
        val stats = ExamAnalytics.analyze(grades, details)
        assertTrue(stats.mostMissedQuestions.isEmpty())
    }

    // ── 存储分数优先，不用明细重算 ──────────────────────────────────────────

    @Test
    fun `stored score is authoritative even when details disagree`() {
        // 明细显示满分，但存储 score 只有 12.5：平均/及格/分布必须用存储 score。
        val grades = listOf(grade("g1", 12.5, total = 100.0), grade("g2", 87.5, total = 100.0))
        val details = mapOf(
            "g1" to listOf(correct(0, max = 100.0)),
            "g2" to listOf(partial(0, max = 100.0))
        )
        val stats = ExamAnalytics.analyze(grades, details)
        assertEquals(50.0, stats.averageScore, 1e-9)
        assertEquals(87.5, stats.highestScore, 1e-9)
        assertEquals(12.5, stats.lowestScore, 1e-9)
        // 12.5 不及格；87.5 及格 → 1/2
        assertEquals(0.5, stats.passRate, 1e-9)
    }
}
