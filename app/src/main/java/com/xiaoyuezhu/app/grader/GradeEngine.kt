package com.xiaoyuezhu.app.grader

import com.xiaoyuezhu.app.domain.model.AnswerItemJson
import com.xiaoyuezhu.app.domain.model.GradedQuestion
import com.xiaoyuezhu.app.domain.model.StudentAnswerJson
import kotlinx.serialization.json.Json

/**
 * Pure grading engine (no Android/OpenCV/Timber dependencies so it can be unit
 * tested on the JVM).
 *
 * The correct answer comes from the paper's preset answer key (the answer card
 * editor is the single source of truth). Per question:
 *
 *  - **blank**: the student selected nothing → 0, `blankCount++`.
 *  - **correct (full)**: selected set == correct set (order-insensitive) → max
 *    score, `correctCount++`.
 *  - **partial**: non-empty, not full, no wrong option, at least one correct
 *    option (only possible for multi-select / correct set > 1) → max/2,
 *    `partialCount++`.
 *  - **wrong**: everything else (including overfilling a single-select question
 *    and any selection containing a wrong option) → 0, `wrongCount++`.
 *
 * `correctCount + partialCount + wrongCount + blankCount == question count`.
 * Partial credit is NOT counted as wrong.
 *
 * `studentName` is not part of grading; the caller snapshots it separately.
 */
object GradeEngine {

    private val json = Json { ignoreUnknownKeys = true }

    data class GradingResult(
        val score: Double,
        val correctCount: Int,
        val partialCount: Int,
        val wrongCount: Int,
        val blankCount: Int,
        /** Per-question snapshot, serialized into `Grade.detailsJson` by the caller. */
        val details: List<GradedQuestion>
    )

    /**
     * Grade a student's answers against the preset correct answers.
     *
     * @param correctAnswerJson JSON array of `AnswerItemJson` (preset key)
     * @param studentAnswerJson JSON `StudentAnswerJson` (scan output)
     * @param totalScore fallback total; used when [questionScores] does not have
     *        exactly one entry per question (equal split, legacy behavior)
     * @param questionScores per-question max scores, indexed like the key
     * @return grading result, or null when the key is empty or either JSON
     *         payload cannot be decoded
     */
    fun grade(
        correctAnswerJson: String,
        studentAnswerJson: String,
        totalScore: Double,
        questionScores: List<Double> = emptyList()
    ): GradingResult? {
        return try {
            val correctAnswers: List<AnswerItemJson> = json.decodeFromString(correctAnswerJson)
            val studentAnswer: StudentAnswerJson = json.decodeFromString(studentAnswerJson)

            val totalQuestions = correctAnswers.size
            if (totalQuestions == 0) return null

            // Per-question scores: exact per-question list when its length
            // matches the key, otherwise equal split of totalScore (legacy).
            val perQuestionScores = if (questionScores.size == totalQuestions) {
                questionScores
            } else {
                List(totalQuestions) { totalScore / totalQuestions }
            }

            var totalEarned = 0.0
            var correctCount = 0
            var partialCount = 0
            var wrongCount = 0
            var blankCount = 0
            val details = ArrayList<GradedQuestion>(totalQuestions)

            for (correctItem in correctAnswers) {
                val qi = correctItem.questionIndex
                val studentItem = studentAnswer.answers.firstOrNull { it.questionIndex == qi }
                val correctList = correctItem.selectedOptions.distinct()
                val studentList = (studentItem?.selectedOptions ?: emptyList()).distinct()
                val correctSet = correctList.toSet()
                val studentSet = studentList.toSet()
                val maxScore = perQuestionScores.getOrElse(qi) { totalScore / totalQuestions }

                // Four mutually exclusive states; blank takes precedence so an
                // empty preset key + empty answer is blank, not "full".
                val isBlank = studentSet.isEmpty()
                val isFullCorrect = !isBlank && studentSet == correctSet
                val hasWrong = studentSet.any { it !in correctSet }
                val hasCorrect = studentSet.any { it in correctSet }
                val isPartial = !isBlank && !isFullCorrect && !hasWrong && hasCorrect

                val earnedScore = when {
                    isFullCorrect -> maxScore
                    isPartial -> maxScore / 2.0
                    else -> 0.0
                }
                totalEarned += earnedScore

                when {
                    isBlank -> blankCount++
                    isFullCorrect -> correctCount++
                    isPartial -> partialCount++
                    else -> wrongCount++
                }

                details.add(
                    GradedQuestion(
                        index = qi,
                        correctAnswer = correctList,
                        studentAnswer = studentList,
                        isCorrect = isFullCorrect,
                        isPartial = isPartial,
                        isBlank = isBlank,
                        earnedScore = earnedScore,
                        maxScore = maxScore
                    )
                )
            }

            GradingResult(
                score = totalEarned,
                correctCount = correctCount,
                partialCount = partialCount,
                wrongCount = wrongCount,
                blankCount = blankCount,
                details = details
            )
        } catch (e: Exception) {
            null
        }
    }
}
