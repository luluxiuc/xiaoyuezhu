package com.xiaoyuezhu.app.domain.imports

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 学号/姓名规则纯逻辑测试（导入解析与 ClassRepositoryImpl 共用同一套校验）。
 */
class StudentRosterRulesTest {

    private fun iaeMessage(block: () -> Unit): String? =
        assertThrows(IllegalArgumentException::class.java) { block() }.message

    private val name20 = "一二三四五六七八九十一二三四五六七八九十" // 20 字
    private val name21 = "一二三四五六七八九十一二三四五六七八九十一" // 21 字

    // ── normalizeStudentId ───────────────────────────────────────────────────

    @Test
    fun `normalizeStudentId accepts 1 to 99 and pads to two digits`() {
        assertEquals("01", StudentRosterRules.normalizeStudentId("1"))
        assertEquals("01", StudentRosterRules.normalizeStudentId("01"))
        assertEquals("01", StudentRosterRules.normalizeStudentId("001"))
        assertEquals("01", StudentRosterRules.normalizeStudentId(" 1 "))
        assertEquals("07", StudentRosterRules.normalizeStudentId("7"))
        assertEquals("12", StudentRosterRules.normalizeStudentId("１２")) // 全角数字
        assertEquals("10", StudentRosterRules.normalizeStudentId("010"))
        assertEquals("99", StudentRosterRules.normalizeStudentId("99"))
    }

    @Test
    fun `normalizeStudentId rejects reserved zero out of range and garbage`() {
        assertNull(StudentRosterRules.normalizeStudentId("0"))
        assertNull(StudentRosterRules.normalizeStudentId("00"))
        assertNull(StudentRosterRules.normalizeStudentId("000"))
        assertNull(StudentRosterRules.normalizeStudentId("100"))
        assertNull(StudentRosterRules.normalizeStudentId("-1"))
        assertNull(StudentRosterRules.normalizeStudentId("+1"))
        assertNull(StudentRosterRules.normalizeStudentId("1.0"))
        assertNull(StudentRosterRules.normalizeStudentId("abc"))
        assertNull(StudentRosterRules.normalizeStudentId("01a"))
        assertNull(StudentRosterRules.normalizeStudentId("1 2"))
        assertNull(StudentRosterRules.normalizeStudentId(""))
        assertNull(StudentRosterRules.normalizeStudentId("   "))
        assertNull(StudentRosterRules.normalizeStudentId("99999999999999999999"))
    }

    // ── validateStudentId ────────────────────────────────────────────────────

    @Test
    fun `validateStudentId returns normalized id`() {
        assertEquals("01", StudentRosterRules.validateStudentId("1"))
        assertEquals("07", StudentRosterRules.validateStudentId(" 07 "))
        assertEquals("99", StudentRosterRules.validateStudentId("99"))
        assertEquals("12", StudentRosterRules.validateStudentId("１２"))
    }

    @Test
    fun `validateStudentId throws chinese messages`() {
        assertEquals("学号不能为空", iaeMessage { StudentRosterRules.validateStudentId("  ") })
        assertEquals(
            "学号格式不正确，应为 01–99 的两位数字",
            iaeMessage { StudentRosterRules.validateStudentId("abc") }
        )
        assertEquals(
            "学号格式不正确，应为 01–99 的两位数字",
            iaeMessage { StudentRosterRules.validateStudentId("1a") }
        )
        assertEquals("学号 00 为保留学号，不能使用", iaeMessage { StudentRosterRules.validateStudentId("00") })
        assertEquals("学号 00 为保留学号，不能使用", iaeMessage { StudentRosterRules.validateStudentId("0") })
        assertEquals("学号 00 为保留学号，不能使用", iaeMessage { StudentRosterRules.validateStudentId("000") })
        assertEquals(
            "学号 100 超出范围，学号应为 01–99",
            iaeMessage { StudentRosterRules.validateStudentId("100") }
        )
        assertEquals(
            "学号 99999999999999999999 超出范围，学号应为 01–99",
            iaeMessage { StudentRosterRules.validateStudentId("99999999999999999999") }
        )
    }

    // ── validateName ─────────────────────────────────────────────────────────

    @Test
    fun `validateName trims and accepts up to 20 characters`() {
        assertEquals("张三", StudentRosterRules.validateName("  张三  "))
        assertEquals("张 三", StudentRosterRules.validateName("张 三"))
        assertEquals(name20, StudentRosterRules.validateName("  $name20  "))
    }

    @Test
    fun `validateName rejects blank and over 20 characters`() {
        assertEquals("姓名不能为空", iaeMessage { StudentRosterRules.validateName("") })
        assertEquals("姓名不能为空", iaeMessage { StudentRosterRules.validateName("   ") })
        assertEquals("姓名不能为空", iaeMessage { StudentRosterRules.validateName("\t\n") })
        assertEquals(
            "姓名不能超过 20 个字（当前 21 个字）",
            iaeMessage { StudentRosterRules.validateName(name21) }
        )
        // 先 trim 再计数：首尾空白不计入 20 字限制
        assertEquals(
            "姓名不能超过 20 个字（当前 21 个字）",
            iaeMessage { StudentRosterRules.validateName("  $name21  ") }
        )
        assertEquals(name20, StudentRosterRules.validateName("  $name20  "))
    }

    // ── isIdLike ─────────────────────────────────────────────────────────────

    @Test
    fun `isIdLike detects numeric id shaped tokens including full width digits`() {
        assertTrue(StudentRosterRules.isIdLike("01"))
        assertTrue(StudentRosterRules.isIdLike("0"))
        assertTrue(StudentRosterRules.isIdLike("100"))
        assertTrue(StudentRosterRules.isIdLike("１２"))
        assertTrue(StudentRosterRules.isIdLike(" 7 "))

        assertFalse(StudentRosterRules.isIdLike("张三"))
        assertFalse(StudentRosterRules.isIdLike(""))
        assertFalse(StudentRosterRules.isIdLike("   "))
        assertFalse(StudentRosterRules.isIdLike("1a"))
        assertFalse(StudentRosterRules.isIdLike("-1"))
        assertFalse(StudentRosterRules.isIdLike("1 2"))
        assertFalse(StudentRosterRules.isIdLike("1.0"))
    }

    // ── normalizeIdSet / minAvailableStudentId ────────────────────────────────

    @Test
    fun `normalizeIdSet normalizes and drops invalid legacy ids`() {
        assertEquals(
            setOf("01", "02", "99"),
            StudentRosterRules.normalizeIdSet(listOf("1", "01", "02", "x", "100", "00", "", "99"))
        )
        assertEquals(emptySet<String>(), StudentRosterRules.normalizeIdSet(emptyList()))
    }

    @Test
    fun `minAvailableStudentId returns smallest free id`() {
        assertEquals("01", StudentRosterRules.minAvailableStudentId(emptyList()))
        assertEquals("03", StudentRosterRules.minAvailableStudentId(listOf("01", "02")))
        assertEquals("03", StudentRosterRules.minAvailableStudentId(listOf("1", "02"))) // 旧库未补零也生效
        assertEquals("02", StudentRosterRules.minAvailableStudentId(listOf("x", "01", "100")))
        // 中间空号可复用（只要没有历史成绩）
        assertEquals("50", StudentRosterRules.minAvailableStudentId(allExcept("50")))
        // 只剩 99
        assertEquals("99", StudentRosterRules.minAvailableStudentId((1..98).map { it.toString().padStart(2, '0') }))
        // 全部占用 → null
        assertNull(StudentRosterRules.minAvailableStudentId(allIds()))
    }

    @Test
    fun `formatStudentId pads to two digits`() {
        assertEquals("01", StudentRosterRules.formatStudentId(1))
        assertEquals("10", StudentRosterRules.formatStudentId(10))
        assertEquals("99", StudentRosterRules.formatStudentId(99))
    }

    private fun allIds(): Set<String> = (1..99).map { it.toString().padStart(2, '0') }.toSet()
    private fun allExcept(id: String): Set<String> = allIds() - id
}
