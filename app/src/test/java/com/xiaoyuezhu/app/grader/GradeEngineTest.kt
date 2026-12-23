package com.xiaoyuezhu.app.grader

import com.xiaoyuezhu.app.domain.model.GradedQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Pure JVM tests for [GradeEngine] (contract §2.1 / §6).
 *
 * Correct answer = preset key; student answer = scan output. Strict counts:
 * correct + partial + wrong + blank == question count; partial is never wrong.
 */
class GradeEngineTest {

    // ── JSON helpers (explicit payloads, same format the app writes) ──

    private fun answerArray(items: List<Pair<Int, List<String>>>): String =
        items.joinToString(prefix = "[", postfix = "]") { (q, opts) ->
            val options = opts.joinToString(prefix = "[", postfix = "]") { "\"$it\"" }
            """{"questionIndex":$q,"selectedOptions":$options}"""
        }

    private fun key(vararg items: Pair<Int, List<String>>): String = answerArray(items.toList())

    private fun student(vararg items: Pair<Int, List<String>>, studentId: String = "01"): String =
        """{"studentId":"$studentId","answers":${answerArray(items.toList())}}"""

    private fun detailsByIndex(details: List<GradedQuestion>): Map<Int, GradedQuestion> =
        details.associateBy { it.index }

    private fun assertCountsSum(result: GradeEngine.GradingResult, questionCount: Int) {
        assertEquals(
            "correct + partial + wrong + blank must equal question count",
            questionCount,
            result.correctCount + result.partialCount + result.wrongCount + result.blankCount
        )
        assertEquals(questionCount, result.details.size)
    }

    // ── Single-select ──

    @Test
    fun singleSelect_allCorrect_fullScore_andDetails() {
        val correctKey = key(
            0 to listOf("A"),
            1 to listOf("B"),
            2 to listOf("C"),
            3 to listOf("D")
        )
        val studentAnswers = student(
            0 to listOf("A"),
            1 to listOf("B"),
            2 to listOf("C"),
            3 to listOf("D")
        )
        val result = GradeEngine.grade(
            correctKey, studentAnswers,
            totalScore = 100.0,
            questionScores = listOf(10.0, 20.0, 30.0, 40.0)
        )
        assertNotNull(result)
        result!!
        assertEquals(100.0, result.score, 1e-9)
        assertEquals(4, result.correctCount)
        assertEquals(0, result.partialCount)
        assertEquals(0, result.wrongCount)
        assertEquals(0, result.blankCount)
        assertCountsSum(result, 4)

        val d = detailsByIndex(result.details)
        assertEquals(listOf(10.0, 20.0, 30.0, 40.0), result.details.map { it.maxScore })
        assertEquals(listOf(10.0, 20.0, 30.0, 40.0), result.details.map { it.earnedScore })
        for (i in 0..3) {
            val q = d.getValue(i)
            assertTrue("Q$i isCorrect", q.isCorrect)
            assertFalse("Q$i !isPartial", q.isPartial)
            assertFalse("Q$i !isBlank", q.isBlank)
            assertFalse("Q$i !isWrong", q.isWrong)
            assertEquals(q.maxScore, q.earnedScore, 1e-9)
        }
        assertEquals(listOf("A"), d.getValue(0).correctAnswer)
        assertEquals(listOf("A"), d.getValue(0).studentAnswer)
        assertEquals(listOf("D"), d.getValue(3).correctAnswer)
    }

    @Test
    fun singleSelect_correct_wrong_blank_overfill() {
        val correctKey = key(
            0 to listOf("A"),
            1 to listOf("B"),
            2 to listOf("C"),
            3 to listOf("D")
        )
        val studentAnswers = student(
            0 to listOf("A"),        // full
            1 to listOf("C"),        // wrong option
            2 to listOf(),           // blank
            3 to listOf("A", "D")    // overfilled single-select: D correct + A wrong => wrong
        )
        val result = GradeEngine.grade(
            correctKey, studentAnswers,
            totalScore = 100.0,
            questionScores = listOf(25.0, 25.0, 25.0, 25.0)
        )
        assertNotNull(result)
        result!!
        assertEquals(25.0, result.score, 1e-9)
        assertEquals(1, result.correctCount)
        assertEquals(0, result.partialCount)
        assertEquals(2, result.wrongCount)
        assertEquals(1, result.blankCount)
        assertCountsSum(result, 4)

        val d = detailsByIndex(result.details)
        assertTrue(d.getValue(0).isCorrect)
        assertTrue(d.getValue(1).isWrong)
        assertEquals(listOf("C"), d.getValue(1).studentAnswer)
        assertEquals(0.0, d.getValue(1).earnedScore, 1e-9)
        assertTrue(d.getValue(2).isBlank)
        assertEquals(0.0, d.getValue(2).earnedScore, 1e-9)
        // Overfilling a single-select question is wrong; it must NOT be blanked
        // by the scanner nor treated as partial.
        val q3 = d.getValue(3)
        assertFalse(q3.isBlank)
        assertFalse(q3.isPartial)
        assertFalse(q3.isCorrect)
        assertTrue(q3.isWrong)
        assertEquals(listOf("A", "D"), q3.studentAnswer)
        assertEquals(0.0, q3.earnedScore, 1e-9)
    }

    @Test
    fun singleSelect_selectingOnlyWrongOption_isWrong() {
        val result = GradeEngine.grade(
            key(0 to listOf("A")),
            student(0 to listOf("B")),
            totalScore = 10.0,
            questionScores = listOf(10.0)
        )!!
        assertEquals(0.0, result.score, 1e-9)
        assertEquals(0, result.correctCount)
        assertEquals(0, result.partialCount)
        assertEquals(1, result.wrongCount)
        assertEquals(0, result.blankCount)
        assertTrue(result.details.single().isWrong)
    }

    // ── Multi-select ──

    @Test
    fun multiSelect_full_partial_wrong_blank_counts() {
        val correctKey = key(
            0 to listOf("A", "B"),
            1 to listOf("A", "B"),
            2 to listOf("A", "B"),
            3 to listOf("A", "B"),
            4 to listOf("A", "B"),
            5 to listOf("A", "B")
        )
        val studentAnswers = student(
            0 to listOf("A", "B"),        // full
            1 to listOf("B", "A"),        // full (order-insensitive)
            2 to listOf("A"),             // partial: correct subset, no wrong
            3 to listOf("A", "C"),        // wrong: contains wrong option
            4 to listOf(),                // blank
            5 to listOf("A", "B", "C")    // wrong: correct set + extra wrong option
        )
        val result = GradeEngine.grade(
            correctKey, studentAnswers,
            totalScore = 60.0,
            questionScores = List(6) { 10.0 }
        )
        assertNotNull(result)
        result!!
        // full 10+10, partial 5, wrong 0, blank 0
        assertEquals(25.0, result.score, 1e-9)
        assertEquals(2, result.correctCount)
        assertEquals(1, result.partialCount)
        assertEquals(2, result.wrongCount)
        assertEquals(1, result.blankCount)
        assertCountsSum(result, 6)

        val d = detailsByIndex(result.details)
        assertTrue(d.getValue(0).isCorrect)
        assertTrue(d.getValue(1).isCorrect)
        val partial = d.getValue(2)
        assertTrue(partial.isPartial)
        assertFalse(partial.isCorrect)
        assertFalse(partial.isBlank)
        assertFalse("partial must not count as wrong", partial.isWrong)
        assertEquals(5.0, partial.earnedScore, 1e-9)
        assertEquals(listOf("A"), partial.studentAnswer)
        assertEquals(listOf("A", "B"), partial.correctAnswer)
        assertTrue(d.getValue(3).isWrong)
        assertEquals(listOf("A", "C"), d.getValue(3).studentAnswer)
        assertTrue(d.getValue(4).isBlank)
        assertTrue(d.getValue(5).isWrong)
        assertEquals(0.0, d.getValue(5).earnedScore, 1e-9)
    }

    @Test
    fun multiSelect_partialEarnedHalf_withFractionalScores() {
        val correctKey = key(
            0 to listOf("A", "C"),
            1 to listOf("B", "D"),
            2 to listOf("A", "B", "C")
        )
        val studentAnswers = student(
            0 to listOf("A"),          // partial -> 10.5 / 2 = 5.25
            1 to listOf("B", "D"),     // full -> 20.25
            2 to listOf("A", "B")      // partial -> 30.25 / 2 = 15.125
        )
        val result = GradeEngine.grade(
            correctKey, studentAnswers,
            totalScore = 61.0,
            questionScores = listOf(10.5, 20.25, 30.25)
        )!!
        assertEquals(40.625, result.score, 1e-9)
        assertEquals(1, result.correctCount)
        assertEquals(2, result.partialCount)
        assertEquals(0, result.wrongCount)
        assertEquals(0, result.blankCount)
        assertCountsSum(result, 3)

        val d = detailsByIndex(result.details)
        assertEquals(5.25, d.getValue(0).earnedScore, 1e-9)
        assertEquals(10.5, d.getValue(0).maxScore, 1e-9)
        assertEquals(20.25, d.getValue(1).earnedScore, 1e-9)
        assertEquals(15.125, d.getValue(2).earnedScore, 1e-9)
        assertEquals(30.25, d.getValue(2).maxScore, 1e-9)
        assertTrue(d.getValue(0).isPartial)
        assertTrue(d.getValue(2).isPartial)
        assertFalse(d.getValue(0).isWrong)
        assertFalse(d.getValue(2).isWrong)
    }

    @Test
    fun singleCorrectOption_cannotBePartial() {
        // Correct set has one option: selecting any additional option is wrong,
        // never partial.
        val result = GradeEngine.grade(
            key(0 to listOf("A"), 1 to listOf("A")),
            student(0 to listOf("A", "B"), 1 to listOf("A", "A")),
            totalScore = 20.0,
            questionScores = listOf(10.0, 10.0)
        )!!
        val d = detailsByIndex(result.details)
        assertTrue(d.getValue(0).isWrong)
        assertFalse(d.getValue(0).isPartial)
        assertEquals(0.0, d.getValue(0).earnedScore, 1e-9)
        // Duplicate selections collapse to a set: {A} == {A} => full.
        assertTrue(d.getValue(1).isCorrect)
        assertEquals(10.0, d.getValue(1).earnedScore, 1e-9)
        assertEquals(1, result.correctCount)
        assertEquals(0, result.partialCount)
        assertEquals(1, result.wrongCount)
        assertEquals(0, result.blankCount)
    }

    // ── Missing / empty / fallback / invalid input ──

    @Test
    fun missingStudentEntries_areBlank() {
        val result = GradeEngine.grade(
            key(0 to listOf("A"), 1 to listOf("B"), 2 to listOf("C")),
            student(1 to listOf("B")),
            totalScore = 60.0,
            questionScores = listOf(10.0, 20.0, 30.0)
        )!!
        assertEquals(20.0, result.score, 1e-9)
        assertEquals(1, result.correctCount)
        assertEquals(0, result.partialCount)
        assertEquals(0, result.wrongCount)
        assertEquals(2, result.blankCount)
        assertCountsSum(result, 3)
        val d = detailsByIndex(result.details)
        assertTrue(d.getValue(0).isBlank)
        assertTrue(d.getValue(1).isCorrect)
        assertTrue(d.getValue(2).isBlank)
    }

    @Test
    fun emptyStudentAnswers_allBlank() {
        val result = GradeEngine.grade(
            key(0 to listOf("A"), 1 to listOf("B", "C")),
            """{"studentId":"01","answers":[]}""",
            totalScore = 100.0,
            questionScores = listOf(40.0, 60.0)
        )!!
        assertEquals(0.0, result.score, 1e-9)
        assertEquals(0, result.correctCount)
        assertEquals(0, result.partialCount)
        assertEquals(0, result.wrongCount)
        assertEquals(2, result.blankCount)
        assertTrue(result.details.all { it.isBlank && it.earnedScore == 0.0 && !it.isWrong })
    }

    @Test
    fun extraStudentQuestionIndices_areIgnored() {
        val result = GradeEngine.grade(
            key(0 to listOf("A"), 1 to listOf("B")),
            student(0 to listOf("A"), 1 to listOf("B"), 7 to listOf("A", "B", "C")),
            totalScore = 20.0,
            questionScores = listOf(10.0, 10.0)
        )!!
        assertEquals(20.0, result.score, 1e-9)
        assertEquals(2, result.correctCount)
        assertEquals(2, result.details.size)
        assertEquals(listOf(0, 1), result.details.map { it.index })
    }

    @Test
    fun questionScoresLengthMismatch_fallsBackToEqualSplit() {
        // 4 questions, but only 2 scores supplied -> equal split of totalScore.
        val result = GradeEngine.grade(
            key(0 to listOf("A"), 1 to listOf("B"), 2 to listOf("C"), 3 to listOf("D")),
            student(0 to listOf("A"), 1 to listOf("B"), 2 to listOf("A")),
            totalScore = 100.0,
            questionScores = listOf(10.0, 20.0)
        )!!
        assertEquals(listOf(25.0, 25.0, 25.0, 25.0), result.details.map { it.maxScore })
        assertEquals(50.0, result.score, 1e-9)
        assertEquals(2, result.correctCount)
        assertEquals(1, result.wrongCount)
        assertEquals(1, result.blankCount)
        assertCountsSum(result, 4)
    }

    @Test
    fun emptyQuestionScores_usesTotalScoreSplit() {
        val result = GradeEngine.grade(
            key(0 to listOf("A"), 1 to listOf("B"), 2 to listOf("C")),
            student(0 to listOf("A"), 1 to listOf("A"), 2 to listOf("C")),
            totalScore = 90.0
        )!!
        assertEquals(listOf(30.0, 30.0, 30.0), result.details.map { it.maxScore })
        assertEquals(60.0, result.score, 1e-9)
        assertEquals(2, result.correctCount)
        assertEquals(1, result.wrongCount)
        assertEquals(0, result.partialCount)
        assertEquals(0, result.blankCount)
    }

    @Test
    fun emptyKey_orMalformedJson_returnsNull() {
        assertNull(GradeEngine.grade("[]", student(0 to listOf("A")), 100.0))
        assertNull(GradeEngine.grade("not-json", student(0 to listOf("A")), 100.0))
        assertNull(GradeEngine.grade(key(0 to listOf("A")), "{broken", 100.0))
        // Valid StudentAnswerJson with no answers is a legitimate blank sheet, not malformed.
        val blankSheet = GradeEngine.grade(key(0 to listOf("A")), """{"studentId":"01"}""", 100.0)!!
        assertEquals(1, blankSheet.blankCount)
        assertEquals(1, blankSheet.details.size)
        assertEquals(true, blankSheet.details.first().isBlank)
    }

    @Test
    fun detailsAreOrderedByKeyQuestionIndex() {
        val result = GradeEngine.grade(
            key(0 to listOf("A"), 1 to listOf("B"), 2 to listOf("C")),
            student(2 to listOf("C"), 0 to listOf("A"), 1 to listOf("B")),
            totalScore = 30.0,
            questionScores = listOf(5.0, 10.0, 15.0)
        )!!
        assertEquals(listOf(0, 1, 2), result.details.map { it.index })
        assertEquals(listOf(5.0, 10.0, 15.0), result.details.map { it.earnedScore })
        assertEquals(30.0, result.score, 1e-9)
    }
}
