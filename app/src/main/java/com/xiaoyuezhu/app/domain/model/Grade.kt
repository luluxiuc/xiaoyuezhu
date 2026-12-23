package com.xiaoyuezhu.app.domain.model

import kotlinx.serialization.Serializable
import java.util.UUID

/**
 * 一次批改的成绩记录（批改时快照，历史成绩不随答案键/分值/名单变化）。
 *
 * - [studentName]：批改时当前名单里的学生姓名快照；删除学生后历史成绩仍保留原姓名。
 * - [detailsJson]：`List<GradedQuestion>` 的 JSON 快照；旧版（v2）数据为空串，由 UI 用当前答案键回退重算。
 * - [partialCount]：半对题数；[wrongCount] 为严格错误（非全对、非半对、非未答）。
 */
@Serializable
data class Grade(
    val id: String = UUID.randomUUID().toString(),
    val examId: String = "",
    val studentId: String = "",
    val studentName: String = "",
    val score: Double = 0.0,
    val totalScore: Double = 0.0,
    val studentAnswerJson: String = "[]",
    val detailsJson: String = "[]",
    val correctCount: Int = 0,
    val partialCount: Int = 0,
    val wrongCount: Int = 0,
    val blankCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)
