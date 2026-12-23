package com.xiaoyuezhu.app.domain.analytics

import com.xiaoyuezhu.app.domain.model.ExamStatus
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 考试进度/状态纯逻辑测试（与 ClassRepositoryImpl / GradeRepositoryImpl 共用）。
 */
class ExamProgressTest {

    @Test
    fun `status is COMPLETED when graded reaches totalStudents`() {
        assertEquals(ExamStatus.SCANNING, ExamProgress.status(gradedCount = 0, totalStudents = 1))
        assertEquals(ExamStatus.SCANNING, ExamProgress.status(gradedCount = 2, totalStudents = 3))
        assertEquals(ExamStatus.COMPLETED, ExamProgress.status(gradedCount = 1, totalStudents = 1))
        assertEquals(ExamStatus.COMPLETED, ExamProgress.status(gradedCount = 3, totalStudents = 2))
        // 契约字面：0 >= 0 → COMPLETED（例如唯一未批学生被删除后 total=0）
        assertEquals(ExamStatus.COMPLETED, ExamProgress.status(gradedCount = 0, totalStudents = 0))
    }

    @Test
    fun `statusName matches ExamEntity status strings`() {
        assertEquals("SCANNING", ExamProgress.statusName(gradedCount = 0, totalStudents = 1))
        assertEquals("SCANNING", ExamProgress.statusName(gradedCount = 2, totalStudents = 5))
        assertEquals("COMPLETED", ExamProgress.statusName(gradedCount = 3, totalStudents = 3))
        assertEquals("COMPLETED", ExamProgress.statusName(gradedCount = 4, totalStudents = 3))
    }

    @Test
    fun `totalAfterAdd adds new students and clamps negative input`() {
        assertEquals(7, ExamProgress.totalAfterAdd(currentTotal = 5, addedCount = 2))
        assertEquals(3, ExamProgress.totalAfterAdd(currentTotal = 0, addedCount = 3))
        assertEquals(5, ExamProgress.totalAfterAdd(currentTotal = 5, addedCount = 0))
        assertEquals(5, ExamProgress.totalAfterAdd(currentTotal = 5, addedCount = -1))
        assertEquals(3, ExamProgress.totalAfterAdd(currentTotal = -2, addedCount = 3))
    }

    @Test
    fun `totalAfterDelete keeps total when student has grade in exam`() {
        assertEquals(5, ExamProgress.totalAfterDelete(currentTotal = 5, studentHasGradeInExam = true))
        assertEquals(2, ExamProgress.totalAfterDelete(currentTotal = 2, studentHasGradeInExam = true))
        assertEquals(0, ExamProgress.totalAfterDelete(currentTotal = 0, studentHasGradeInExam = true))
    }

    @Test
    fun `totalAfterDelete decrements when student has no grade in exam`() {
        assertEquals(4, ExamProgress.totalAfterDelete(currentTotal = 5, studentHasGradeInExam = false))
        assertEquals(1, ExamProgress.totalAfterDelete(currentTotal = 2, studentHasGradeInExam = false))
        // 不低于 0
        assertEquals(0, ExamProgress.totalAfterDelete(currentTotal = 1, studentHasGradeInExam = false))
        assertEquals(0, ExamProgress.totalAfterDelete(currentTotal = 0, studentHasGradeInExam = false))
        assertEquals(0, ExamProgress.totalAfterDelete(currentTotal = -3, studentHasGradeInExam = false))
    }

    @Test
    fun `add then delete round trip restores total when added student has no grade`() {
        val afterAdd = ExamProgress.totalAfterAdd(currentTotal = 3, addedCount = 2)
        assertEquals(5, afterAdd)
        assertEquals(4, ExamProgress.totalAfterDelete(currentTotal = afterAdd, studentHasGradeInExam = false))
        assertEquals(3, ExamProgress.totalAfterDelete(currentTotal = 4, studentHasGradeInExam = false))
    }
}
