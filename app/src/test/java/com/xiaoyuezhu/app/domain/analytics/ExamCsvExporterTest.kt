package com.xiaoyuezhu.app.domain.analytics

import com.xiaoyuezhu.app.domain.model.Grade
import com.xiaoyuezhu.app.domain.model.GradedQuestion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ExamCsvExporter 测试：CSV 转义、公式注入防护、逐题 对/半对/错/未答、列数、统计与易错题、无 BOM。
 */
class ExamCsvExporterTest {

    // ── 测试夹具 / CSV 解析辅助 ──────────────────────────────────────────────

    private fun grade(
        id: String,
        studentId: String,
        studentName: String,
        score: Double,
        totalScore: Double = 100.0,
        correct: Int = 0,
        partial: Int = 0,
        wrong: Int = 0,
        blank: Int = 0
    ): Grade = Grade(
        id = id,
        examId = "exam-1",
        studentId = studentId,
        studentName = studentName,
        score = score,
        totalScore = totalScore,
        correctCount = correct,
        partialCount = partial,
        wrongCount = wrong,
        blankCount = blank
    )

    private fun q(
        index: Int,
        correct: Boolean = false,
        partial: Boolean = false,
        blank: Boolean = false
    ): GradedQuestion = GradedQuestion(
        index = index,
        correctAnswer = listOf("A", "B"),
        studentAnswer = when {
            blank -> emptyList()
            partial -> listOf("A")
            correct -> listOf("A", "B")
            else -> listOf("C")
        },
        isCorrect = correct,
        isPartial = partial,
        isBlank = blank,
        earnedScore = if (correct) 25.0 else if (partial) 12.5 else 0.0,
        maxScore = 25.0
    )

    /**
     * 测试用最小 CSV 记录解析器：支持引号、双引号转义、字段内逗号/换行；空行解析为单空字段记录 `[""]`。
     * 用于验证导出的转义结果与列数（与导出实现相互独立）。
     */
    private fun parseCsv(csv: String): List<List<String>> {
        val records = mutableListOf<List<String>>()
        var record = mutableListOf<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < csv.length) {
            val c = csv[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < csv.length && csv[i + 1] == '"') {
                        field.append('"')
                        i++
                    } else {
                        inQuotes = false
                    }
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        record.add(field.toString())
                        field.setLength(0)
                    }
                    '\n' -> {
                        record.add(field.toString())
                        field.setLength(0)
                        records.add(record)
                        record = mutableListOf()
                    }
                    '\r' -> Unit // 容忍 CRLF
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || record.isNotEmpty()) {
            record.add(field.toString())
            records.add(record)
        }
        return records
    }

    private fun dataBlock(csv: String): List<List<String>> {
        val records = parseCsv(csv)
        // 第一条空行之前 = 表头 + 数据行
        val blankIndex = records.indexOfFirst { it.size == 1 && it[0].isEmpty() }
        return if (blankIndex >= 0) records.subList(0, blankIndex) else records
    }

    // ── 主流程：表头、数据行、统计、易错题（完整文本） ────────────────────────

    @Test
    fun `exports header rows stats and most missed exactly`() {
        // 4 题 × 25 分；score 与逐题明细保持自洽。
        val g1 = grade(
            id = "g1", studentId = "01", studentName = "张三",
            score = 62.5, correct = 2, partial = 1, wrong = 0, blank = 1
        )
        val g2 = grade(
            id = "g2", studentId = "02", studentName = "李四",
            score = 25.0, correct = 1, partial = 0, wrong = 2, blank = 1
        )
        val g3 = grade(
            id = "g3", studentId = "03", studentName = "王五",
            score = 100.0, correct = 4, partial = 0, wrong = 0, blank = 0
        )
        val grades = listOf(g1, g2, g3)
        val details = mapOf(
            "g1" to listOf(q(0, correct = true), q(1, correct = true), q(2, partial = true), q(3, blank = true)),
            "g2" to listOf(q(0, correct = true), q(1), q(2), q(3, blank = true)),
            "g3" to listOf(q(0, correct = true), q(1, correct = true), q(2, correct = true), q(3, correct = true))
        )
        val stats = ExamAnalytics.analyze(grades, details)
        val csv = ExamCsvExporter.build(grades, details, stats)

        val expected = """
            学号,姓名,得分,总分,正确,半对,错误,未答,第1题,第2题,第3题,第4题
            01,张三,62.5,100,2,1,0,1,对,对,半对,未答
            02,李四,25,100,1,0,2,1,对,错,错,未答
            03,王五,100,100,4,0,0,0,对,对,对,对

            统计
            已批人数,3
            平均分,62.5
            最高分,100
            最低分,25
            及格率,66.7%

            分数分布
            80-100,1
            60-79,1
            40-59,0
            20-39,1
            0-19,0

            易错题
            第3题,2/3 人未全对,66.7%
            第2题,1/3 人未全对,33.3%
        """.trimIndent() + "\n"

        assertEquals(expected, csv)
        // 不写 BOM（写文件时由调用方补 \uFEFF）
        assertFalse(csv.startsWith("\uFEFF"))
        assertFalse(csv.contains("\r"))
        assertTrue(csv.endsWith("\n"))
    }

    @Test
    fun `header and every data row have the same column count`() {
        val g1 = grade("g1", "01", "张三", 62.5, correct = 2, partial = 1, wrong = 0, blank = 1)
        val g2 = grade("g2", "02", "李四", 25.0, correct = 1, partial = 0, wrong = 2, blank = 1)
        val grades = listOf(g1, g2)
        val details = mapOf(
            "g1" to listOf(q(0, correct = true), q(1, correct = true), q(2, partial = true), q(3, blank = true)),
            "g2" to listOf(q(0, correct = true), q(1), q(2), q(3, blank = true))
        )
        val csv = ExamCsvExporter.build(grades, details, ExamAnalytics.analyze(grades, details))
        val rows = dataBlock(csv)

        assertEquals(3, rows.size) // 表头 + 2 数据行
        val header = rows[0]
        assertEquals(12, header.size) // 8 固定列 + 4 题
        assertEquals(
            listOf("学号", "姓名", "得分", "总分", "正确", "半对", "错误", "未答", "第1题", "第2题", "第3题", "第4题"),
            header
        )
        rows.drop(1).forEach { row -> assertEquals(header.size, row.size) }
    }

    // ── CSV 转义 ─────────────────────────────────────────────────────────────

    @Test
    fun `escapes commas quotes and newlines in names`() {
        val names = listOf("张,三", "李\"四", "王\n五", "赵\r六")
        val grades = names.mapIndexed { i, name ->
            grade(
                id = "g$i", studentId = (i + 1).toString().padStart(2, '0'), studentName = name,
                score = 100.0, correct = 1
            )
        }
        val details = grades.associate { it.id to listOf(q(0, correct = true)) }
        val csv = ExamCsvExporter.build(grades, details, ExamAnalytics.analyze(grades, details))

        // 原始文本中必须出现引号包裹与双引号翻倍
        assertTrue(csv.contains("\"张,三\""))
        assertTrue(csv.contains("\"李\"\"四\""))
        assertTrue(csv.contains("\"王\n五\""))
        assertTrue(csv.contains("\"赵\r六\""))

        // 解析后字段值还原为原始姓名，且列数仍与表头一致
        val rows = dataBlock(csv)
        val header = rows[0]
        assertEquals(9, header.size) // 8 + 第1题
        assertEquals(5, rows.size)
        rows.drop(1).forEachIndexed { index, row ->
            assertEquals(header.size, row.size)
            assertEquals(names[index], row[1])
        }
        // 转义后的逗号/换行不会把一行拆成多列/多行
        assertEquals("张,三", rows[1][1])
        assertEquals("李\"四", rows[2][1])
        assertEquals("王\n五", rows[3][1])
        assertEquals("赵\r六", rows[4][1])
    }

    @Test
    fun `two question columns occupy indices 8 and 9 and rows keep column count`() {
        val g = grade("g1", "01", "张三", 100.0, correct = 2)
        val details = mapOf("g1" to listOf(q(0, correct = true), q(1, correct = true)))
        val csv = ExamCsvExporter.build(listOf(g), details, ExamAnalytics.analyze(listOf(g), details))
        val rows = dataBlock(csv)
        // 8 固定列 + 2 题 = 10 列
        assertEquals(10, rows[0].size)
        assertEquals(10, rows[1].size)
        assertEquals("对", rows[1][8])
        assertEquals("对", rows[1][9])
    }

    // ── 公式注入防护 ─────────────────────────────────────────────────────────

    @Test
    fun `formula injection guard prefixes single quote for name and student id`() {
        val grades = listOf(
            grade("g1", "=1+1", "张三", 100.0, correct = 1),
            grade("g2", "02", "=SUM(A1:A2)", 100.0, correct = 1),
            grade("g3", "03", "+cmd|' /C calc'!A0", 100.0, correct = 1),
            grade("g4", "04", "-2+3", 100.0, correct = 1),
            grade("g5", "05", "@SUM(1+1)", 100.0, correct = 1),
            grade("g6", "06", "=1,2", 100.0, correct = 1),
            grade("g7", "07", "张=三", 100.0, correct = 1),
            grade("g8", "-08", "赵六", 100.0, correct = 1)
        )
        val details = grades.associate { it.id to listOf(q(0, correct = true)) }
        val csv = ExamCsvExporter.build(grades, details, ExamAnalytics.analyze(grades, details))

        // 原始文本：触发前缀的字段前有单引号
        assertTrue(csv.contains("'=1+1"))
        assertTrue(csv.contains("'=SUM(A1:A2)"))
        assertTrue(csv.contains("'+cmd|' /C calc'!A0"))
        assertTrue(csv.contains("'-2+3"))
        assertTrue(csv.contains("'@SUM(1+1)"))
        // 公式防护 + CSV 转义叠加：=1,2 → 字段值 '=1,2（含逗号需加引号）
        assertTrue(csv.contains("\"'=1,2\""))

        val rows = dataBlock(csv)
        val headerSize = rows[0].size
        val byId = rows.drop(1).associateBy { it[0] }
        rows.drop(1).forEach { assertEquals(headerSize, it.size) }

        assertEquals("'=1+1", byId["'=1+1"]!![0])
        assertEquals("张三", byId["'=1+1"]!![1])
        assertEquals("'=SUM(A1:A2)", byId["02"]!![1])
        assertEquals("'+cmd|' /C calc'!A0", byId["03"]!![1])
        assertEquals("'-2+3", byId["04"]!![1])
        assertEquals("'@SUM(1+1)", byId["05"]!![1])
        assertEquals("'=1,2", byId["06"]!![1])
        // 非开头位置的 = 不加前缀
        assertEquals("张=三", byId["07"]!![1])
        assertEquals("'-08", byId["'-08"]!![0])
        assertEquals("赵六", byId["'-08"]!![1])
    }

    // ── 逐题列：并集、排序、缺失明细留空 ──────────────────────────────────────

    @Test
    fun `question columns are the sorted union of detail indices and missing cells stay empty`() {
        val g1 = grade("g1", "01", "张三", 100.0, totalScore = 100.0, correct = 1, wrong = 1)
        val g2 = grade("g2", "02", "李四", 100.0, totalScore = 100.0, partial = 1)
        val grades = listOf(g1, g2)
        val details = mapOf(
            // g1 的明细乱序且题号不连续：2, 0；g2 只有题 1
            "g1" to listOf(q(2), q(0, correct = true)),
            "g2" to listOf(q(1, partial = true))
        )
        val csv = ExamCsvExporter.build(grades, details, ExamAnalytics.analyze(grades, details))
        val rows = dataBlock(csv)

        // 并集 {0,1,2} 升序 → 第1题、第2题、第3题
        assertEquals(
            listOf("学号", "姓名", "得分", "总分", "正确", "半对", "错误", "未答", "第1题", "第2题", "第3题"),
            rows[0]
        )
        // g1：q0 对，q1 缺失 → 空，q2 错
        assertEquals(listOf("01", "张三", "100", "100", "1", "0", "1", "0", "对", "", "错"), rows[1])
        // g2：q0 缺失 → 空，q1 半对，q2 缺失 → 空
        assertEquals(listOf("02", "李四", "100", "100", "0", "1", "0", "0", "", "半对", ""), rows[2])
    }

    @Test
    fun `no details yields eight column rows and no missed section rows`() {
        val g = grade("g1", "01", "张三", 70.0, correct = 2, partial = 1, wrong = 1, blank = 0)
        val grades = listOf(g)
        val details = emptyMap<String, List<GradedQuestion>>()
        val stats = ExamAnalytics.analyze(grades, details)
        val csv = ExamCsvExporter.build(grades, details, stats)

        val rows = dataBlock(csv)
        assertEquals(2, rows.size)
        assertEquals(listOf("学号", "姓名", "得分", "总分", "正确", "半对", "错误", "未答"), rows[0])
        assertEquals(listOf("01", "张三", "70", "100", "2", "1", "1", "0"), rows[1])
        // 无逐题明细 → 易错题为空 → 输出“无”
        assertTrue(csv.contains("易错题\n无\n"))
        // 无明细不影响统计（分布仍输出 5 段）
        assertTrue(csv.contains("已批人数,1"))
        assertTrue(csv.contains("分数分布\n80-100,0\n60-79,1\n40-59,0\n20-39,0\n0-19,0\n"))
    }

    // ── 空成绩 / 空分布 ──────────────────────────────────────────────────────

    @Test
    fun `empty grades produce header and zero stats without crashing`() {
        val stats = ExamAnalytics.analyze(emptyList(), emptyMap())
        val csv = ExamCsvExporter.build(emptyList(), emptyMap(), stats)

        val rows = dataBlock(csv)
        assertEquals(1, rows.size)
        assertEquals(listOf("学号", "姓名", "得分", "总分", "正确", "半对", "错误", "未答"), rows[0])
        assertTrue(csv.contains("已批人数,0"))
        assertTrue(csv.contains("平均分,0"))
        assertTrue(csv.contains("及格率,0%"))
        assertTrue(csv.contains("易错题\n无\n"))
    }

    @Test
    fun `empty distribution and empty missed lists render fallback rows`() {
        val stats = ExamStats(
            gradedCount = 1,
            averageScore = 80.0,
            highestScore = 80.0,
            lowestScore = 80.0,
            passRate = 1.0,
            distribution = emptyList(),
            mostMissedQuestions = emptyList()
        )
        val g = grade("g1", "01", "张三", 80.0, correct = 1)
        val details = mapOf("g1" to listOf(q(0, correct = true)))
        val csv = ExamCsvExporter.build(listOf(g), details, stats)
        assertTrue(csv.contains("分数分布\n无\n"))
        assertTrue(csv.contains("易错题\n无\n"))
    }

    // ── 数字格式 ─────────────────────────────────────────────────────────────

    @Test
    fun `scores are formatted without trailing zeros and percentages with one decimal`() {
        val grades = listOf(
            grade("g1", "01", "张三", 33.333, totalScore = 100.0, correct = 1),
            grade("g2", "02", "李四", 100.0, totalScore = 100.0, correct = 1),
            grade("g3", "03", "王五", 0.0, totalScore = 100.0)
        )
        val details = mapOf(
            "g1" to listOf(q(0, correct = true)),
            "g2" to listOf(q(0, correct = true)),
            "g3" to listOf(q(0, blank = true))
        )
        val stats = ExamAnalytics.analyze(grades, details)
        val csv = ExamCsvExporter.build(grades, details, stats)
        val rows = dataBlock(csv)
        assertEquals("33.33", rows[1][2])
        assertEquals("100", rows[1][3])
        assertEquals("100", rows[2][2])
        assertEquals("0", rows[3][2])
        // 平均分 = (33.333 + 100 + 0) / 3 = 44.444… → 44.44
        assertTrue(csv.contains("平均分,44.44"))
        // 及格：仅 100 分及格（33.333 与 0 均不足 0.6）→ 1/3 = 33.3%
        assertTrue(csv.contains("及格率,33.3%"))
    }
}
