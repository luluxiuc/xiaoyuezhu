package com.xiaoyuezhu.app.domain.model

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GradedQuestion / Grade 快照模型测试：isWrong 真值表、@Serializable JSON 兼容（camera-flow 编码 ↔ ui-exam 解码）。
 */
class GradeDetailTest {

    private val json = Json { ignoreUnknownKeys = true }

    private fun question(
        index: Int = 0,
        correct: Boolean = false,
        partial: Boolean = false,
        blank: Boolean = false
    ) = GradedQuestion(
        index = index,
        correctAnswer = listOf("A", "B"),
        studentAnswer = if (blank) emptyList() else listOf("A"),
        isCorrect = correct,
        isPartial = partial,
        isBlank = blank,
        earnedScore = if (correct) 10.0 else if (partial) 5.0 else 0.0,
        maxScore = 10.0
    )

    // ── isWrong 真值表 ────────────────────────────────────────────────────────

    @Test
    fun `isWrong is true only for strict wrong answers`() {
        assertTrue(question().isWrong) // 非对、非半对、非空 → 严格错误
        assertFalse(question(correct = true).isWrong)
        assertFalse(question(partial = true).isWrong)
        assertFalse(question(blank = true).isWrong)
    }

    @Test
    fun `four states are mutually exclusive in a normal graded question`() {
        // 对/半对/错/未答 四种状态各只有一个标志为 true，四类计数之和 = 题数
        val list = listOf(
            question(0, correct = true),
            question(1, partial = true),
            question(2),
            question(3, blank = true)
        )
        val correctCount = list.count { it.isCorrect }
        val partialCount = list.count { it.isPartial }
        val wrongCount = list.count { it.isWrong }
        val blankCount = list.count { it.isBlank }
        assertEquals(1, correctCount)
        assertEquals(1, partialCount)
        assertEquals(1, wrongCount)
        assertEquals(1, blankCount)
        assertEquals(list.size, correctCount + partialCount + wrongCount + blankCount)
    }

    // ── JSON 序列化兼容 ───────────────────────────────────────────────────────

    @Test
    fun `details encode and decode round trip with default Json`() {
        val details = listOf(
            question(0, correct = true),
            question(1, partial = true),
            question(2),
            question(3, blank = true)
        )
        val encoded = Json.encodeToString(details)

        // 计算属性 isWrong 不参与序列化
        assertFalse(encoded.contains("isWrong"))
        // 字段名与契约一致（camera-flow 用默认 Json 编码、ui-exam 用 ignoreUnknownKeys 解码）
        assertTrue(encoded.contains("\"index\":0"))
        assertTrue(encoded.contains("\"correctAnswer\":[\"A\",\"B\"]"))
        assertTrue(encoded.contains("\"studentAnswer\":[\"A\"]"))
        assertTrue(encoded.contains("\"isCorrect\":true"))
        assertTrue(encoded.contains("\"isPartial\":true"))
        assertTrue(encoded.contains("\"isBlank\":false"))
        assertTrue(encoded.contains("\"earnedScore\":5.0"))
        assertTrue(encoded.contains("\"maxScore\":10.0"))

        val decoded = json.decodeFromString<List<GradedQuestion>>(encoded)
        assertEquals(details, decoded)
        assertEquals(4, decoded.size)
        assertEquals(1, decoded.count { it.isWrong })
    }

    @Test
    fun `decodes details json produced with extra unknown fields`() {
        // 容忍未来字段（ignoreUnknownKeys），不因新增字段影响历史成绩读取。
        val raw = """
            [
              {"index":0,"correctAnswer":["A"],"studentAnswer":[],"isCorrect":false,"isPartial":false,
               "isBlank":true,"earnedScore":0.0,"maxScore":5.0,"futureField":"ignored"},
              {"index":1,"correctAnswer":["A","C"],"studentAnswer":["A"],"isCorrect":false,"isPartial":true,
               "isBlank":false,"earnedScore":2.5,"maxScore":5.0}
            ]
        """.trimIndent()
        val decoded = json.decodeFromString<List<GradedQuestion>>(raw)
        assertEquals(2, decoded.size)
        assertTrue(decoded[0].isBlank)
        assertFalse(decoded[0].isWrong)
        assertTrue(decoded[1].isPartial)
        assertEquals(2.5, decoded[1].earnedScore, 0.0)
        assertEquals(5.0, decoded[1].maxScore, 0.0)
        assertFalse(decoded[1].isWrong)
        assertEquals(listOf("A", "C"), decoded[1].correctAnswer)
        assertEquals(listOf("A"), decoded[1].studentAnswer)
    }

    @Test
    fun `empty array decodes to empty details`() {
        assertEquals(emptyList<GradedQuestion>(), json.decodeFromString<List<GradedQuestion>>("[]"))
    }

    // ── Grade 默认值与快照字段 ────────────────────────────────────────────────

    @Test
    fun `grade defaults match contract`() {
        val grade = Grade()
        assertEquals("", grade.examId)
        assertEquals("", grade.studentId)
        assertEquals("", grade.studentName)
        assertEquals(0.0, grade.score, 0.0)
        assertEquals(0.0, grade.totalScore, 0.0)
        assertEquals("[]", grade.studentAnswerJson)
        assertEquals("[]", grade.detailsJson)
        assertEquals(0, grade.correctCount)
        assertEquals(0, grade.partialCount)
        assertEquals(0, grade.wrongCount)
        assertEquals(0, grade.blankCount)
        assertTrue(grade.id.isNotBlank())
        assertTrue(grade.createdAt > 0L)
    }

    @Test
    fun `grade carries snapshot fields and copies them`() {
        val detailsJson = Json.encodeToString(listOf(question(0, correct = true)))
        val grade = Grade(
            id = "g1",
            examId = "e1",
            studentId = "01",
            studentName = "张三",
            score = 10.0,
            totalScore = 10.0,
            studentAnswerJson = "{\"studentId\":\"01\",\"answers\":[]}",
            detailsJson = detailsJson,
            correctCount = 1,
            partialCount = 0,
            wrongCount = 0,
            blankCount = 0,
            createdAt = 123L
        )
        assertEquals("张三", grade.studentName)
        assertEquals(detailsJson, grade.detailsJson)
        assertEquals(1, grade.correctCount)

        // ExamViewModel 展示时用 copy 替换展示名，不改变原成绩
        val displayCopy = grade.copy(studentName = "张三丰")
        assertEquals("张三丰", displayCopy.studentName)
        assertEquals("张三", grade.studentName)
        assertEquals(grade.id, displayCopy.id)
    }

    @Test
    fun `grade is serializable`() {
        val grade = Grade(id = "g1", examId = "e1", studentId = "01", studentName = "张三")
        val encoded = Json.encodeToString(grade)
        val decoded = json.decodeFromString<Grade>(encoded)
        assertEquals(grade, decoded)
    }
}
