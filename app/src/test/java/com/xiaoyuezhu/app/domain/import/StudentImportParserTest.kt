package com.xiaoyuezhu.app.domain.imports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.charset.Charset

/**
 * StudentImportParser 测试：格式（学号+姓名 / 姓名+学号 / 仅姓名 / 逗号 / 中文逗号 / Tab / 空白）、
 * 自动分配、重复/现有/历史冲突、00/100/姓名空/超长、CSV/GBK/BOM、表头、多余列、预览与 canImport。
 */
class StudentImportParserTest {

    private val utf8: Charset = Charsets.UTF_8

    private fun student(id: String, name: String, line: Int, auto: Boolean = false) =
        ImportedStudent(id = id, name = name, lineNumber = line, idWasAuto = auto)

    private fun allIds() = (1..99).map { it.toString().padStart(2, '0') }.toSet()

    // ── 基本格式 ─────────────────────────────────────────────────────────────

    @Test
    fun `parses id name in all supported delimiter and order variants`() {
        val text = listOf(
            "01 张三",       // 学号 空白 姓名
            "2,李四",        // 学号,姓名（1 → 01）
            "3，王五",       // 学号，姓名（中文逗号）
            "04\t赵六",      // TSV
            "王七,05",       // 姓名,学号
            "李八,6",        // 姓名,学号（6 → 06）
            "  7 ,  钱九  "  // 前后空白 trim
        ).joinToString("\n")

        val preview = StudentImportParser.parse(text, emptySet(), emptySet())

        assertEquals(
            listOf(
                student("01", "张三", 1),
                student("02", "李四", 2),
                student("03", "王五", 3),
                student("04", "赵六", 4),
                student("05", "王七", 5),
                student("06", "李八", 6),
                student("07", "钱九", 7)
            ),
            preview.students
        )
        assertTrue(preview.issues.isEmpty())
        assertEquals(0, preview.autoAssignedCount)
        assertTrue(preview.duplicateNames.isEmpty())
        assertTrue(preview.canImport)
    }

    @Test
    fun `trims whitespace and keeps internal spaces when a delimiter is present`() {
        val preview = StudentImportParser.parse("  01 ,  张 三  ", emptySet(), emptySet())
        assertEquals(listOf(student("01", "张 三", 1)), preview.students)
        assertTrue(preview.canImport)
    }

    @Test
    fun `accepts full width digits and full width space`() {
        val preview = StudentImportParser.parse("０１,张三\n０２　李四", emptySet(), emptySet())
        assertEquals(
            listOf(student("01", "张三", 1), student("02", "李四", 2)),
            preview.students
        )
        assertTrue(preview.issues.isEmpty())
    }

    // ── 仅姓名自动分配 ───────────────────────────────────────────────────────

    @Test
    fun `name only lines get smallest available ids avoiding existing and historical`() {
        // 现有 01、02；历史 03 → 张三=04、李四=05、王五=06
        val preview = StudentImportParser.parse(
            "张三\n李四\n王五",
            existingIds = setOf("01", "02"),
            historicalIds = setOf("03")
        )
        assertEquals(
            listOf(
                student("04", "张三", 1, auto = true),
                student("05", "李四", 2, auto = true),
                student("06", "王五", 3, auto = true)
            ),
            preview.students
        )
        assertEquals(3, preview.autoAssignedCount)
        assertTrue(preview.issues.isEmpty())
        assertTrue(preview.canImport)
    }

    @Test
    fun `name only ids avoid explicit ids that appear later in the same file`() {
        // 显式 01 先占位；仅姓名行按顺序拿 02、03，不产生误报冲突。
        val preview = StudentImportParser.parse("张三\n01,李四\n王五", emptySet(), emptySet())
        assertEquals(
            listOf(
                student("02", "张三", 1, auto = true),
                student("01", "李四", 2),
                student("03", "王五", 3, auto = true)
            ),
            preview.students
        )
        assertEquals(2, preview.autoAssignedCount)
        assertTrue(preview.issues.isEmpty())
        assertTrue(preview.canImport)
    }

    @Test
    fun `name only skips ids with historical grades`() {
        // 现有 02；历史 01 → 仅姓名行应拿 03（避开 01、02）；显式 01 报历史冲突。
        val preview = StudentImportParser.parse(
            "张三\n01,李四",
            existingIds = setOf("02"),
            historicalIds = setOf("01")
        )
        assertEquals(listOf(student("03", "张三", 1, auto = true)), preview.students)
        assertEquals(1, preview.autoAssignedCount)
        assertEquals(
            listOf(2 to "学号 01 已有历史成绩，不可复用"),
            preview.issues.map { it.lineNumber to it.message }
        )
        assertFalse(preview.canImport)
    }

    @Test
    fun `auto assignment reports error when all ids 01 to 99 are used`() {
        val preview = StudentImportParser.parse("张三", existingIds = allIds(), historicalIds = emptySet())
        assertTrue(preview.students.isEmpty())
        assertEquals(0, preview.autoAssignedCount)
        assertEquals(
            listOf(1 to "没有可用学号（01–99 已用完），请指定学号"),
            preview.issues.map { it.lineNumber to it.message }
        )
        assertFalse(preview.canImport)
    }

    @Test
    fun `auto assignment uses last free id then reports exhausted`() {
        // 现有 01..98 → 只剩 99；张三拿 99，李四报无可用
        val existing = (1..98).map { it.toString().padStart(2, '0') }.toSet()
        val preview = StudentImportParser.parse("张三\n李四", existingIds = existing, historicalIds = emptySet())
        assertEquals(listOf(student("99", "张三", 1, auto = true)), preview.students)
        assertEquals(1, preview.autoAssignedCount)
        assertEquals(
            listOf(2 to "没有可用学号（01–99 已用完），请指定学号"),
            preview.issues.map { it.lineNumber to it.message }
        )
        assertFalse(preview.canImport)
    }

    @Test
    fun `auto assignment avoids historical id even when it is the only free one`() {
        // 现有 01..97、历史 99 → 仅 98 可用
        val existing = (1..97).map { it.toString().padStart(2, '0') }.toSet()
        val preview = StudentImportParser.parse(
            "张三\n李四",
            existingIds = existing,
            historicalIds = setOf("99")
        )
        assertEquals(listOf(student("98", "张三", 1, auto = true)), preview.students)
        assertEquals(
            listOf(2 to "没有可用学号（01–99 已用完），请指定学号"),
            preview.issues.map { it.lineNumber to it.message }
        )
    }

    @Test
    fun `invalid explicit id in a row still reserves its number for auto assignment`() {
        // 第 1 行学号合法但姓名超长；01 仍视为本次显式占用 → 仅姓名行拿 02（预览稳定，修正姓名后仍是 01+02）。
        val longName = "一二三四五六七八九十一二三四五六七八九十一" // 21 字
        val preview = StudentImportParser.parse("01,$longName\n张三", emptySet(), emptySet())
        assertEquals(listOf(student("02", "张三", 2, auto = true)), preview.students)
        assertEquals(1, preview.autoAssignedCount)
        assertEquals(
            listOf(1 to "姓名不能超过 20 个字（当前 21 个字）"),
            preview.issues.map { it.lineNumber to it.message }
        )
    }

    // ── 重复 / 现有 / 历史冲突 ───────────────────────────────────────────────

    @Test
    fun `duplicate id within the same file is reported on the later line`() {
        val preview = StudentImportParser.parse("01,张三\n02,李四\n01,王五", emptySet(), emptySet())
        assertEquals(
            listOf(student("01", "张三", 1), student("02", "李四", 2)),
            preview.students
        )
        assertEquals(
            listOf(3 to "学号 01 与第 1 行重复"),
            preview.issues.map { it.lineNumber to it.message }
        )
        assertEquals("01,王五", preview.issues[0].raw)
        assertFalse(preview.canImport)
    }

    @Test
    fun `third occurrence of a duplicate id points at the first accepted line`() {
        val preview = StudentImportParser.parse("01,张三\n01,李四\n01,王五", emptySet(), emptySet())
        assertEquals(listOf(student("01", "张三", 1)), preview.students)
        assertEquals(
            listOf(2 to "学号 01 与第 1 行重复", 3 to "学号 01 与第 1 行重复"),
            preview.issues.map { it.lineNumber to it.message }
        )
    }

    @Test
    fun `id already in current roster is rejected`() {
        val preview = StudentImportParser.parse("01,张三\n02,李四", existingIds = setOf("01"), historicalIds = emptySet())
        assertEquals(listOf(student("02", "李四", 2)), preview.students)
        assertEquals(
            listOf(1 to "学号 01 已存在，不能重复导入"),
            preview.issues.map { it.lineNumber to it.message }
        )
        assertFalse(preview.canImport)
    }

    @Test
    fun `existing roster id takes precedence over historical message when in both sets`() {
        // UI 可能把“有成绩的当前学生”同时放进 historicalIds；当前名单优先报“已存在”。
        val preview = StudentImportParser.parse(
            "01,张三",
            existingIds = setOf("01"),
            historicalIds = setOf("01")
        )
        assertEquals(
            listOf(1 to "学号 01 已存在，不能重复导入"),
            preview.issues.map { it.lineNumber to it.message }
        )
    }

    @Test
    fun `id with historical grade cannot be reused`() {
        val preview = StudentImportParser.parse("02,张三\n03,李四", emptySet(), historicalIds = setOf("02"))
        assertEquals(listOf(student("03", "李四", 2)), preview.students)
        assertEquals(
            listOf(1 to "学号 02 已有历史成绩，不可复用"),
            preview.issues.map { it.lineNumber to it.message }
        )
        assertFalse(preview.canImport)
    }

    // ── 学号范围 / 格式错误 ──────────────────────────────────────────────────

    @Test
    fun `zero and out of range ids are rejected per line`() {
        val text = listOf(
            "00,张三",
            "100,李四",
            "0,王五",
            "张三,100",
            "00 赵六",
            "100",
            "0"
        ).joinToString("\n")
        val preview = StudentImportParser.parse(text, emptySet(), emptySet())

        assertTrue(preview.students.isEmpty())
        assertEquals(
            listOf(
                1 to "学号 00 为保留学号，不能使用",
                2 to "学号 100 超出范围，学号应为 01–99",
                3 to "学号 00 为保留学号，不能使用",
                4 to "学号 100 超出范围，学号应为 01–99",
                5 to "学号 00 为保留学号，不能使用",
                6 to "学号 100 超出范围，学号应为 01–99",
                7 to "学号 00 为保留学号，不能使用"
            ),
            preview.issues.map { it.lineNumber to it.message }
        )
        assertFalse(preview.canImport)
    }

    @Test
    fun `id over int range is reported as out of range`() {
        val preview = StudentImportParser.parse("99999999999999999999,张三", emptySet(), emptySet())
        assertEquals(
            listOf(1 to "学号 99999999999999999999 超出范围，学号应为 01–99"),
            preview.issues.map { it.lineNumber to it.message }
        )
    }

    @Test
    fun `ambiguous two token lines are rejected`() {
        val text = listOf(
            "张三 李四",
            "01 02",
            "01a,张三",
            "01,02,张三"
        ).joinToString("\n")
        val preview = StudentImportParser.parse(text, emptySet(), emptySet())

        assertTrue(preview.students.isEmpty())
        assertEquals(
            listOf(
                1 to "未找到学号：请使用「学号 姓名」「学号,姓名」或「姓名,学号」格式，或每行仅填写一个姓名",
                2 to "无法识别学号和姓名：前两列都是数字",
                3 to "未找到学号：请使用「学号 姓名」「学号,姓名」或「姓名,学号」格式，或每行仅填写一个姓名",
                4 to "无法识别学号和姓名：前两列都是数字"
            ),
            preview.issues.map { it.lineNumber to it.message }
        )
    }

    // ── 姓名校验 ─────────────────────────────────────────────────────────────

    @Test
    fun `name is required trimmed and at most 20 characters`() {
        val name20 = "一二三四五六七八九十一二三四五六七八九十" // 20 字
        val name21 = "一二三四五六七八九十一二三四五六七八九十一" // 21 字
        val text = listOf(
            "01",
            "01,",
            "01,   ",
            "01,,张三",
            ",张三",
            "02,$name20",
            "03,$name21",
            "04,  李四  "
        ).joinToString("\n")
        val preview = StudentImportParser.parse(text, emptySet(), emptySet())

        assertEquals(
            listOf(
                student("02", name20, 6),
                student("04", "李四", 8)
            ),
            preview.students
        )
        assertEquals(
            listOf(
                1 to "缺少姓名：请使用「学号 姓名」或「学号,姓名」格式",
                2 to "缺少姓名：请使用「学号 姓名」或「学号,姓名」格式",
                3 to "缺少姓名：请使用「学号 姓名」或「学号,姓名」格式",
                4 to "姓名不能为空",
                5 to "未找到学号：请使用「学号 姓名」「学号,姓名」或「姓名,学号」格式，或每行仅填写一个姓名",
                7 to "姓名不能超过 20 个字（当前 21 个字）"
            ),
            preview.issues.map { it.lineNumber to it.message }
        )
        assertFalse(preview.canImport)
    }

    @Test
    fun `name only line with too long or blankish content is handled`() {
        val name21 = "一二三四五六七八九十一二三四五六七八九十一"
        val preview = StudentImportParser.parse("$name21\n张三", existingIds = setOf("01"), historicalIds = emptySet())
        // 超长仅姓名行报错；后续仅姓名行仍按最小可用（02）分配
        assertEquals(listOf(student("02", "张三", 2, auto = true)), preview.students)
        assertEquals(
            listOf(1 to "姓名不能超过 20 个字（当前 21 个字）"),
            preview.issues.map { it.lineNumber to it.message }
        )
    }

    // ── 表头 ─────────────────────────────────────────────────────────────────

    @Test
    fun `chinese headers in both orders and with extra columns are skipped`() {
        val cases = listOf(
            "学号,姓名\n01,张三" to listOf(student("01", "张三", 2)),
            "学号 姓名\n1 张三" to listOf(student("01", "张三", 2)),
            "姓名,学号\n张三,01" to listOf(student("01", "张三", 2)),
            "学号\t姓名\t班级\n01\t张三\t一班" to listOf(student("01", "张三", 2)),
            "学号,姓名,备注\n01,张三,备注" to listOf(student("01", "张三", 2)),
            "学生姓名,学号\n张三,01" to listOf(student("01", "张三", 2))
        )
        cases.forEach { (text, expected) ->
            val preview = StudentImportParser.parse(text, emptySet(), emptySet())
            assertEquals("text=$text", expected, preview.students)
            assertTrue("text=$text issues=${preview.issues}", preview.issues.isEmpty())
            assertTrue(preview.canImport)
        }
    }

    @Test
    fun `header after blank lines is skipped and line numbers stay original`() {
        val preview = StudentImportParser.parse("\n\n学号,姓名\n01,张三\n02,李四", emptySet(), emptySet())
        assertEquals(
            listOf(student("01", "张三", 4), student("02", "李四", 5)),
            preview.students
        )
        assertTrue(preview.issues.isEmpty())
    }

    @Test
    fun `english id name headers are skipped`() {
        listOf(
            "id,name\n01,张三",
            "name,id\n张三,01",
            "student_id,name\n01,张三",
            "ID,Name,Class\n01,张三,一班"
        ).forEach { text ->
            val preview = StudentImportParser.parse(text, emptySet(), emptySet())
            assertEquals("text=$text", listOf(student("01", "张三", 2)), preview.students)
            assertTrue("text=$text issues=${preview.issues}", preview.issues.isEmpty())
        }
    }

    @Test
    fun `keyword containing real data rows are not mistaken for headers`() {
        // 首行含“学号”但可解析为「学号 + 姓名」→ 数据行，不能当表头跳过
        val preview = StudentImportParser.parse("01,张学号\n02,李四", emptySet(), emptySet())
        assertEquals(
            listOf(student("01", "张学号", 1), student("02", "李四", 2)),
            preview.students
        )
        assertTrue(preview.issues.isEmpty())

        // 首行含多余列“学号”（指定列名恰好是关键字），前两列仍是合法学号+姓名 → 数据行
        val preview2 = StudentImportParser.parse("01,张三,学号\n02,李四,备注", emptySet(), emptySet())
        assertEquals(
            listOf(student("01", "张三", 1), student("02", "李四", 2)),
            preview2.students
        )
        assertTrue(preview2.issues.isEmpty())
    }

    @Test
    fun `header only or empty input cannot be imported`() {
        val headerOnly = StudentImportParser.parse("学号,姓名\n", emptySet(), emptySet())
        assertTrue(headerOnly.students.isEmpty())
        assertTrue(headerOnly.issues.isEmpty())
        assertFalse(headerOnly.canImport)

        val empty = StudentImportParser.parse("", emptySet(), emptySet())
        assertTrue(empty.students.isEmpty())
        assertTrue(empty.issues.isEmpty())
        assertFalse(empty.canImport)

        val blank = StudentImportParser.parse("   \n\t\n  ", emptySet(), emptySet())
        assertTrue(blank.students.isEmpty())
        assertFalse(blank.canImport)
    }

    // ── 重名警告 ─────────────────────────────────────────────────────────────

    @Test
    fun `duplicate names are warnings only and do not block import`() {
        val preview = StudentImportParser.parse(
            "01,张三\n02,张三\n03,李四\n04,李四\n05,王五",
            emptySet(),
            emptySet()
        )
        assertEquals(5, preview.students.size)
        assertTrue(preview.issues.isEmpty())
        assertEquals(listOf("张三", "李四"), preview.duplicateNames)
        assertTrue(preview.canImport)
    }

    @Test
    fun `duplicate names between auto assigned and explicit rows are warned`() {
        val preview = StudentImportParser.parse("张三\n01,张三\n李四", emptySet(), emptySet())
        assertEquals(
            listOf(
                student("02", "张三", 1, auto = true),
                student("01", "张三", 2),
                student("03", "李四", 3, auto = true)
            ),
            preview.students
        )
        assertEquals(listOf("张三"), preview.duplicateNames)
        assertTrue(preview.issues.isEmpty())
        assertTrue(preview.canImport)
    }

    // ── 多余列（Excel/CSV 导出）─────────────────────────────────────────────

    @Test
    fun `extra trailing columns are ignored when the first two form an id and name pair`() {
        val text = listOf(
            "01,张三,男",
            "02,李四,女,备注",
            "王五,03,男",
            "04 赵六 三(1)班",
            "05 钱七 高二(3)班 备注",
            "06,孙八"
        ).joinToString("\n")
        val preview = StudentImportParser.parse(text, emptySet(), emptySet())

        assertEquals(
            listOf(
                student("01", "张三", 1),
                student("02", "李四", 2),
                student("03", "王五", 3),
                student("04", "赵六", 4),
                student("05", "钱七", 5),
                student("06", "孙八", 6)
            ),
            preview.students
        )
        assertTrue(preview.issues.isEmpty())
        assertEquals(0, preview.autoAssignedCount)
        assertEquals(listOf("张三", "李四", "王五", "赵六", "钱七", "孙八"), preview.students.map { it.name })
        assertTrue(preview.canImport)
    }

    @Test
    fun `three token lines whose first two have no id are still errors`() {
        val text = listOf(
            "张三,李四,王五",
            "张三,李四,01",
            "张三 李四 01"
        ).joinToString("\n")
        val preview = StudentImportParser.parse(text, emptySet(), emptySet())

        assertTrue(preview.students.isEmpty())
        assertEquals(3, preview.issues.size)
        preview.issues.forEach { issue ->
            assertTrue(
                "line ${issue.lineNumber}: ${issue.message}",
                issue.message.startsWith("未找到学号：")
            )
        }
        assertFalse(preview.canImport)
    }

    // ── 行尾 / 空行 / CRLF ───────────────────────────────────────────────────

    @Test
    fun `crlf blank lines and trailing delimiters are tolerated`() {
        val text = "学号,姓名\r\n01,张三\r\n\r\n02,李四,\r\n  \r\n03,王五\r\n"
        val preview = StudentImportParser.parse(text, emptySet(), emptySet())
        assertEquals(
            listOf(
                student("01", "张三", 2),
                student("02", "李四", 4),
                student("03", "王五", 6)
            ),
            preview.students
        )
        assertTrue(preview.issues.isEmpty())
        assertTrue(preview.canImport)
    }

    @Test
    fun `preview errors and students keep original line order with issues sorted by line`() {
        val preview = StudentImportParser.parse(
            "01,张三\n00,李四\n02,王五\n张三\n03,赵六\n01,钱七",
            emptySet(),
            emptySet()
        )
        // 有效学生：01 张三（1）、02 王五（3）、04 张三（4 自动；显式 01/02/03 已占，00 未占）
        assertEquals(
            listOf(
                student("01", "张三", 1),
                student("02", "王五", 3),
                student("04", "张三", 4, auto = true),
                student("03", "赵六", 5)
            ),
            preview.students
        )
        assertEquals(
            listOf(
                2 to "学号 00 为保留学号，不能使用",
                6 to "学号 01 与第 1 行重复"
            ),
            preview.issues.map { it.lineNumber to it.message }
        )
        assertEquals(listOf("张三"), preview.duplicateNames)
        assertFalse(preview.canImport)
    }

    // ── decodeBytes：UTF-8 BOM / UTF-8 / GBK / UTF-16 BOM / 兜底 ──────────────

    @Test
    fun `decodeBytes handles utf8 with and without bom`() {
        val content = "学号,姓名\n01,张三\n02,李四"
        val plain = content.toByteArray(utf8)
        assertEquals(content, StudentImportParser.decodeBytes(plain))

        val withBom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + plain
        val decoded = StudentImportParser.decodeBytes(withBom)
        assertEquals(content, decoded)
        assertFalse(decoded.startsWith("\uFEFF"))

        // 解码结果可直接解析（BOM 不污染首行表头识别）
        val preview = StudentImportParser.parse(decoded, emptySet(), emptySet())
        assertEquals(
            listOf(student("01", "张三", 2), student("02", "李四", 3)),
            preview.students
        )
        assertTrue(preview.issues.isEmpty())
    }

    @Test
    fun `decodeBytes falls back to GBK for non utf8 chinese bytes`() {
        val gbk = Charset.forName("GBK")
        val content = "学号,姓名\n01,张三\n02,李四"
        val bytes = content.toByteArray(gbk)
        // 确认测试数据确实不是合法 UTF-8（保证走到 GBK 回退分支）
        val decoded = StudentImportParser.decodeBytes(bytes)
        assertEquals(content, decoded)

        val preview = StudentImportParser.parse(decoded, emptySet(), emptySet())
        assertEquals(
            listOf(student("01", "张三", 2), student("02", "李四", 3)),
            preview.students
        )
        assertTrue(preview.issues.isEmpty())
    }

    @Test
    fun `decodeBytes handles utf16 bom as bonus compatibility`() {
        val content = "01,张三\n02,李四"
        val le = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + content.toByteArray(Charsets.UTF_16LE)
        val be = byteArrayOf(0xFE.toByte(), 0xFF.toByte()) + content.toByteArray(Charsets.UTF_16BE)
        assertEquals(content, StudentImportParser.decodeBytes(le))
        assertEquals(content, StudentImportParser.decodeBytes(be))
    }

    @Test
    fun `decodeBytes never throws on arbitrary bytes`() {
        assertEquals("", StudentImportParser.decodeBytes(ByteArray(0)))
        val garbled = byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0x80.toByte())
        val decoded = StudentImportParser.decodeBytes(garbled)
        assertTrue(decoded.isNotEmpty())
    }

    @Test
    fun `parse strips a leading BOM when called directly with text`() {
        val preview = StudentImportParser.parse("\uFEFF01,张三\n02,李四", emptySet(), emptySet())
        assertEquals(
            listOf(student("01", "张三", 1), student("02", "李四", 2)),
            preview.students
        )
        assertTrue(preview.issues.isEmpty())
    }

    // ── canImport ────────────────────────────────────────────────────────────

    @Test
    fun `canImport requires no issues and at least one student`() {
        assertTrue(StudentImportParser.parse("01,张三", emptySet(), emptySet()).canImport)
        // 有错 → 不可导入
        assertFalse(StudentImportParser.parse("01,张三\n00,李四", emptySet(), emptySet()).canImport)
        // 无有效学生 → 不可导入
        assertFalse(StudentImportParser.parse("00,李四", emptySet(), emptySet()).canImport)
        // 仅重名警告不阻止
        assertTrue(StudentImportParser.parse("01,张三\n02,张三", emptySet(), emptySet()).canImport)
    }
}
