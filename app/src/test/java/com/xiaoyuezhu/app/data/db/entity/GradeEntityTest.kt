package com.xiaoyuezhu.app.data.db.entity

import com.xiaoyuezhu.app.domain.model.Grade
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/**
 * GradeEntity ↔ Grade 映射测试（DB v3 新增快照字段：studentName / partialCount / detailsJson）。
 * 纯数据类映射，不需要 Android/Room 运行时。
 */
class GradeEntityTest {

    @Test
    fun `round trips all v3 snapshot fields`() {
        val grade = Grade(
            id = "g1",
            examId = "exam-1",
            studentId = "01",
            studentName = "张三",
            score = 62.5,
            totalScore = 100.0,
            studentAnswerJson = "{\"studentId\":\"01\",\"answers\":[]}",
            detailsJson = "[{\"index\":0}]",
            correctCount = 2,
            partialCount = 1,
            wrongCount = 0,
            blankCount = 1,
            createdAt = 1_700_000_000_000L
        )
        val entity = GradeEntity.fromDomain(grade)

        assertEquals("张三", entity.studentName)
        assertEquals(1, entity.partialCount)
        assertEquals("[{\"index\":0}]", entity.detailsJson)
        assertEquals(62.5, entity.score, 0.0)
        assertEquals(100.0, entity.totalScore, 0.0)
        assertEquals(2, entity.correctCount)
        assertEquals(0, entity.wrongCount)
        assertEquals(1, entity.blankCount)
        assertEquals(1_700_000_000_000L, entity.createdAt)

        assertEquals(grade, entity.toDomain())
    }

    @Test
    fun `legacy v2 rows map to empty snapshot defaults`() {
        // MIGRATION_2_3 给旧成绩的默认值：student_name=''、partial_count=0、details_json=''
        val entity = GradeEntity(
            id = "legacy",
            examId = "exam-1",
            studentId = "02",
            studentName = "",
            score = 40.0,
            totalScore = 100.0,
            studentAnswerJson = "[]",
            detailsJson = "",
            correctCount = 1,
            partialCount = 0,
            wrongCount = 2,
            blankCount = 1,
            createdAt = 1L
        )
        val domain = entity.toDomain()
        assertEquals("", domain.studentName)
        assertEquals("", domain.detailsJson)
        assertEquals(0, domain.partialCount)
        // 旧成绩的分数/计数原样保留（partial 在旧版并入 wrong_count）
        assertEquals(40.0, domain.score, 0.0)
        assertEquals(2, domain.wrongCount)
    }

    @Test
    fun `fromDomain keeps distinct scores and snapshot name`() {
        val a = Grade(id = "a", examId = "e", studentId = "01", studentName = "张三", score = 60.0, totalScore = 100.0)
        val b = Grade(id = "b", examId = "e", studentId = "02", studentName = "李四", score = 60.0, totalScore = 100.0)
        val ea = GradeEntity.fromDomain(a)
        val eb = GradeEntity.fromDomain(b)
        assertNotEquals(ea.studentId, eb.studentId)
        assertNotEquals(ea.studentName, eb.studentName)
        assertEquals(a, ea.toDomain())
        assertEquals(b, eb.toDomain())
    }
}
