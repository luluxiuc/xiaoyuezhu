package com.xiaoyuezhu.app.ui.exam

import com.xiaoyuezhu.app.domain.model.AnswerItemJson
import com.xiaoyuezhu.app.domain.model.Grade
import com.xiaoyuezhu.app.domain.model.GradedQuestion
import com.xiaoyuezhu.app.domain.model.Paper
import com.xiaoyuezhu.app.domain.model.StudentAnswerJson
import com.xiaoyuezhu.app.domain.model.TemplateJson
import kotlinx.serialization.json.Json

/**
 * 成绩逐题明细的解码与旧数据回退。
 *
 * - 新成绩：`Grade.detailsJson` 是批改时的逐题快照，直接解码使用；
 * - 旧成绩（v2 升级而来，`detailsJson` 为空或无法解码）：按当前答题卡答案键重算，
 *   仅用于兼容旧数据，不回写数据库、不影响分数统计（分数始终用 stored score）。
 */
internal object GradeDetailsSupport {

    private val json = Json { ignoreUnknownKeys = true }

    data class ResolvedDetails(
        val questions: List<GradedQuestion>,
        /** 是否因快照缺失而按当前答案键回退重算（仅旧数据）。 */
        val usedLegacyFallback: Boolean
    )

    fun resolve(grade: Grade, paper: Paper?): ResolvedDetails {
        val snapshot = decodeDetails(grade.detailsJson)
        if (snapshot.isNotEmpty()) {
            return ResolvedDetails(snapshot.sortedBy { it.index }, usedLegacyFallback = false)
        }
        val fallback = fallbackDetails(grade, paper).sortedBy { it.index }
        return ResolvedDetails(fallback, usedLegacyFallback = fallback.isNotEmpty())
    }

    fun decodeDetails(detailsJson: String): List<GradedQuestion> {
        if (detailsJson.isBlank()) return emptyList()
        return try {
            json.decodeFromString<List<GradedQuestion>>(detailsJson)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun decodeCorrectAnswers(paper: Paper?): List<AnswerItemJson> {
        val raw = paper?.correctAnswerJson ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return try {
            json.decodeFromString<List<AnswerItemJson>>(raw)
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun decodeTemplate(paper: Paper?): TemplateJson? {
        val raw = paper?.templateJson ?: return null
        if (raw.isBlank()) return null
        return try {
            json.decodeFromString<TemplateJson>(raw)
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeStudentAnswers(grade: Grade): List<AnswerItemJson> {
        val raw = grade.studentAnswerJson
        if (raw.isBlank()) return emptyList()
        return try {
            json.decodeFromString<StudentAnswerJson>(raw).answers
        } catch (_: Exception) {
            emptyList()
        }
    }

    /**
     * 旧数据兼容：用当前答题卡答案键与学生作答快照重算逐题明细。
     * 口径与 GradeEngine 一致：全对得满分，半对（非空、无错项、有正确项、非全对）得一半，其余 0 分；
     * 未答单独归类。每道题满分优先取模板逐题分值，长度不符时均分回退。
     */
    private fun fallbackDetails(grade: Grade, paper: Paper?): List<GradedQuestion> {
        val correctAnswers = decodeCorrectAnswers(paper)
            .filter { it.questionIndex >= 0 }
            .sortedBy { it.questionIndex }
        if (correctAnswers.isEmpty()) return emptyList()

        val template = decodeTemplate(paper)
        val studentAnswers = decodeStudentAnswers(grade)
        val studentByQuestion = studentAnswers.associateBy { it.questionIndex }

        val count = correctAnswers.size
        val configuredTotal = template?.totalScore?.takeIf { it > 0.0 } ?: 100.0
        val perQuestionScores: List<Double> = when {
            template != null && template.questionScores.size == count -> template.questionScores
            else -> List(count) { configuredTotal / count }
        }

        return correctAnswers.mapIndexed { position, correct ->
            val qi = correct.questionIndex
            val studentSelected = studentByQuestion[qi]?.selectedOptions ?: emptyList()
            val correctSet = correct.selectedOptions.toSet()
            val studentSet = studentSelected.toSet()

            val isBlank = studentSelected.isEmpty()
            val isCorrect = !isBlank && studentSet == correctSet
            val hasWrong = studentSet.any { it !in correctSet }
            val hasCorrect = studentSet.any { it in correctSet }
            val isPartial = !isBlank && !isCorrect && !hasWrong && hasCorrect

            val maxScore = perQuestionScores.getOrElse(position) { configuredTotal / count }
            val earnedScore = when {
                isCorrect -> maxScore
                isPartial -> maxScore / 2.0
                else -> 0.0
            }

            GradedQuestion(
                index = qi,
                correctAnswer = correct.selectedOptions,
                studentAnswer = studentSelected,
                isCorrect = isCorrect,
                isPartial = isPartial,
                isBlank = isBlank,
                earnedScore = earnedScore,
                maxScore = maxScore
            )
        }
    }
}
