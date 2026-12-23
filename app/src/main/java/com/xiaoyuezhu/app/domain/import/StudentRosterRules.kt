package com.xiaoyuezhu.app.domain.imports

/**
 * 学生名单的学号/姓名规则（纯 Kotlin，无 Android 依赖）。
 *
 * 由 [StudentImportParser]（导入预览）与 `ClassRepositoryImpl`（仓库层二次校验）共用，
 * 保证“预览通过 = 仓库校验通过”的口径一致。
 *
 * 规则：
 * - 学号固定两位，范围 `01..99`；`00` 保留；接受 `1`、`01`、`001` 等写法并规范化为两位。
 * - 姓名 trim 后非空，长度 ≤ 20 字（按 Unicode 码点计）。
 * - 自动分配学号取 `01..99` 中最小可用（避开当前名单 + 历史成绩学号）。
 */
object StudentRosterRules {

    const val MIN_STUDENT_ID = 1
    const val MAX_STUDENT_ID = 99
    const val MAX_NAME_LENGTH = 20

    private val DIGITS = Regex("^[0-9]+$")

    /** 数值学号 → 两位字符串（`1` → `"01"`）。超出 01..99 时按原值补零（仅内部使用）。 */
    fun formatStudentId(number: Int): String = number.toString().padStart(2, '0')

    /** 是否为“学号形态”的输入（纯数字，含全角数字），不判断范围。用于导入解析区分字段。 */
    fun isIdLike(raw: String): Boolean {
        val text = toHalfWidthDigits(raw.trim())
        return text.isNotEmpty() && DIGITS.matches(text)
    }

    /**
     * 尽力解析学号：纯数字且数值在 `1..99` 内 → 返回两位规范形式；否则返回 null。
     * `00`、`100`、非数字、空串均返回 null。
     */
    fun normalizeStudentId(raw: String): String? {
        val text = toHalfWidthDigits(raw.trim())
        if (text.isEmpty() || !DIGITS.matches(text)) return null
        val value = text.toIntOrNull() ?: return null
        if (value !in MIN_STUDENT_ID..MAX_STUDENT_ID) return null
        return formatStudentId(value)
    }

    /**
     * 校验并规范化学号；失败抛 [IllegalArgumentException]（中文消息，可直接展示）。
     */
    fun validateStudentId(raw: String): String {
        val text = toHalfWidthDigits(raw.trim())
        require(text.isNotEmpty()) { "学号不能为空" }
        require(DIGITS.matches(text)) { "学号格式不正确，应为 01–99 的两位数字" }
        val value = text.toIntOrNull()
        if (value == 0) {
            throw IllegalArgumentException("学号 00 为保留学号，不能使用")
        }
        require(value != null && value in MIN_STUDENT_ID..MAX_STUDENT_ID) {
            "学号 $text 超出范围，学号应为 01–99"
        }
        return formatStudentId(value)
    }

    /**
     * 校验并规范化学生姓名（trim、非空、≤ 20 字）；失败抛 [IllegalArgumentException]（中文消息）。
     */
    fun validateName(raw: String): String {
        val name = raw.trim()
        require(name.isNotEmpty()) { "姓名不能为空" }
        val length = name.codePointCount(0, name.length)
        require(length <= MAX_NAME_LENGTH) {
            "姓名不能超过 $MAX_NAME_LENGTH 个字（当前 $length 个字）"
        }
        return name
    }

    /** 把任意学号集合规范化为 `01..99` 集合；历史遗留的非数字/越界学号被忽略。 */
    fun normalizeIdSet(ids: Iterable<String>): Set<String> =
        ids.mapNotNull { normalizeStudentId(it) }.toSet()

    /** `01..99` 中最小可用学号（不在 [usedIds] 内）；全部被占用时返回 null。 */
    fun minAvailableStudentId(usedIds: Iterable<String>): String? {
        val used = normalizeIdSet(usedIds)
        for (number in MIN_STUDENT_ID..MAX_STUDENT_ID) {
            val id = formatStudentId(number)
            if (id !in used) return id
        }
        return null
    }

    /** 全角数字 `０..９` → 半角 `0..9`（中文输入法/Excel 常见）。 */
    private fun toHalfWidthDigits(text: String): String {
        if (text.none { it in '０'..'９' }) return text
        return buildString(text.length) {
            text.forEach { ch ->
                if (ch in '０'..'９') append('0' + (ch - '０')) else append(ch)
            }
        }
    }
}
