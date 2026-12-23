package com.xiaoyuezhu.app.domain.model

import kotlinx.serialization.Serializable

/**
 * 逐题判分快照（批改时写入 `grades.details_json`，之后改答案/分值/重新校准都不影响历史成绩）。
 *
 * - [index] 与 [com.xiaoyuezhu.app.grader.GradeEngine] 的逐题结果、`AnswerItemJson.questionIndex` 一致，为 0 基题号。
 * - 四类状态互斥：全对（[isCorrect]）、半对（[isPartial]）、未答（[isBlank]）、严格错误（[isWrong]）。
 * - 半对得分为该题满分的一半（`maxScore / 2`），由 GradeEngine 计算后写入 [earnedScore]。
 */
@Serializable
data class GradedQuestion(
    val index: Int,
    val correctAnswer: List<String>,
    val studentAnswer: List<String>,
    val isCorrect: Boolean,
    val isPartial: Boolean,
    val isBlank: Boolean,
    val earnedScore: Double,
    val maxScore: Double
) {
    /** 严格错误：非全对、非半对、非未答（例如单选涂多、多选含错项）。 */
    val isWrong: Boolean get() = !isCorrect && !isPartial && !isBlank
}
