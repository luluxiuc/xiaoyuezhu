package com.xiaoyuezhu.app.domain.imports

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** 导入预览中的一条有效学生记录。 */
data class ImportedStudent(
    val id: String,
    val name: String,
    val lineNumber: Int,
    /** true 表示该行只有姓名，学号由解析器按最小可用规则自动分配。 */
    val idWasAuto: Boolean
)

/** 导入预览中的一条行级错误（阻止导入）。 */
data class ImportIssue(
    val lineNumber: Int,
    val raw: String,
    val message: String
)

/** 学生导入解析结果；UI 必须先展示预览并由用户确认，再把 [students] 交给仓库（仓库会再次校验）。 */
data class StudentImportPreview(
    val students: List<ImportedStudent>,
    val issues: List<ImportIssue>,
    val duplicateNames: List<String>,
    val autoAssignedCount: Int
) {
    val canImport: Boolean get() = issues.isEmpty() && students.isNotEmpty()
}

/**
 * 学生名单文本解析器（纯 Kotlin，可单测）。
 *
 * 支持：
 * - `学号 姓名`、`学号,姓名`、`学号<TAB>姓名`、`姓名,学号`、仅姓名（每行一个）；
 * - 分隔符：Tab、英文逗号、中文逗号、空白（含全角空格）；首行表头（含“学号/姓名”或 `id,name` 等）自动跳过；
 * - 学号 `1..99` 规范化为两位（`1` → `01`），`00` 保留、`100` 等越界报错；
 * - 多余列（如 Excel/CSV 导出的 `01,张三,男`、`01 张三 三(1)班`）：只要**前两列**构成「学号+姓名」（顺序任意）就忽略第 3 列起的内容；
 *   前两列无法构成「学号+姓名」（如两个数字、两个姓名）时仍报错，不做猜测；
 * - 重复（与本次已接受行 / 当前名单 / 历史成绩）逐行报错；姓名必填、trim、≤ 20 字；
 * - 仅姓名行按出现顺序分配最小可用学号（避开当前名单 + 历史成绩 + 本次已显式出现的合法学号 + 已自动分配）；
 * - 重名只进入 [StudentImportPreview.duplicateNames] 警告，不阻止导入。
 *
 * 多行错误一次性全部返回（按行号升序），方便 UI 逐行提示；只要存在 issue 或没有有效学生，[StudentImportPreview.canImport] 即为 false。
 */
object StudentImportParser {

    private val UTF8: Charset = Charsets.UTF_8
    private val GBK: Charset? by lazy { runCatching { Charset.forName("GBK") }.getOrNull() }

    private val WHITESPACE = Regex("[\\s\\u3000\\u00A0]+")

    // 首行英文表头识别（如 id,name / student_id,name / name,id），仅用于跳过表头，不参与数据解析。
    private val HEADER_ID_TOKENS = setOf("id", "no", "number", "studentid", "学号")
    private val HEADER_NAME_TOKENS = setOf("name", "fullname", "studentname", "姓名")

    private data class SourceLine(val lineNumber: Int, val text: String)

    private sealed interface ParsedLine {
        val lineNumber: Int
        val raw: String

        data class Explicit(
            override val lineNumber: Int,
            override val raw: String,
            val rawId: String,
            val name: String
        ) : ParsedLine

        data class NameOnly(
            override val lineNumber: Int,
            override val raw: String,
            val name: String
        ) : ParsedLine

        data class Invalid(
            override val lineNumber: Int,
            override val raw: String,
            val message: String
        ) : ParsedLine
    }

    /**
     * 解析名单文本并生成预览（不写库）。
     *
     * @param text 原始文本（可带 UTF-8 BOM）
     * @param existingIds 当前班级名单学号
     * @param historicalIds 有历史成绩的学号（含已删除学生；可包含当前名单学号，会先按“已存在”报错）
     */
    fun parse(
        text: String,
        existingIds: Set<String>,
        historicalIds: Set<String>
    ): StudentImportPreview {
        val cleaned = text.removePrefix("\uFEFF")
        val nonEmptyLines = cleaned.lines().mapIndexedNotNull { index, line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty()) null else SourceLine(index + 1, trimmed)
        }
        if (nonEmptyLines.isEmpty()) {
            return StudentImportPreview(emptyList(), emptyList(), emptyList(), 0)
        }

        // 表头只可能出现在首个非空行；只有“含学号/姓名关键字（或英文 id/name 表头）且不能解析为数据行”时才跳过。
        val first = nonEmptyLines.first()
        val firstIsHeader = isHeaderLine(first.text) || isEnglishHeaderLine(first.text)
        val dataLines = if (firstIsHeader) nonEmptyLines.drop(1) else nonEmptyLines

        val existing = StudentRosterRules.normalizeIdSet(existingIds)
        val historical = StudentRosterRules.normalizeIdSet(historicalIds)

        val parsedLines = dataLines.map { parseLine(it.lineNumber, it.text) }
        val issues = mutableListOf<ImportIssue>()

        // 本次文件里显式出现且学号合法的值（即使该行姓名待修正也先占位，保证自动分配结果稳定）。
        val reservedIds = mutableSetOf<String>()
        // 已接受的显式学号 → 行号（用于重复检测）。
        val seenExplicit = mutableMapOf<String, Int>()
        // 行号 → (规范学号, 规范姓名)。
        val explicitStudents = mutableMapOf<Int, Pair<String, String>>()
        val nameOnlyLines = mutableListOf<ParsedLine.NameOnly>()

        // 第一轮：处理显式学号行（校验学号/姓名/冲突），并记录显式占用的学号。
        for (parsed in parsedLines) {
            when (parsed) {
                is ParsedLine.Invalid -> issues += ImportIssue(parsed.lineNumber, parsed.raw, parsed.message)
                is ParsedLine.NameOnly -> nameOnlyLines += parsed
                is ParsedLine.Explicit -> {
                    val idResult = runCatching { StudentRosterRules.validateStudentId(parsed.rawId) }
                    val id = idResult.getOrNull()
                    if (id != null) reservedIds += id

                    if (idResult.isFailure) {
                        issues += ImportIssue(
                            parsed.lineNumber, parsed.raw,
                            idResult.exceptionOrNull()?.message ?: "学号格式不正确，应为 01–99 的两位数字"
                        )
                    } else {
                        val nameResult = runCatching { StudentRosterRules.validateName(parsed.name) }
                        val name = nameResult.getOrNull()
                        if (nameResult.isFailure) {
                            issues += ImportIssue(
                                parsed.lineNumber, parsed.raw,
                                nameResult.exceptionOrNull()?.message ?: "姓名不合法"
                            )
                        } else {
                            val validId = id!!
                            val validName = name!!
                            when {
                                validId in existing -> issues += ImportIssue(
                                    parsed.lineNumber, parsed.raw,
                                    "学号 $validId 已存在，不能重复导入"
                                )
                                validId in historical -> issues += ImportIssue(
                                    parsed.lineNumber, parsed.raw,
                                    "学号 $validId 已有历史成绩，不可复用"
                                )
                                seenExplicit.containsKey(validId) -> issues += ImportIssue(
                                    parsed.lineNumber, parsed.raw,
                                    "学号 $validId 与第 ${seenExplicit[validId]} 行重复"
                                )
                                else -> {
                                    seenExplicit[validId] = parsed.lineNumber
                                    explicitStudents[parsed.lineNumber] = validId to validName
                                }
                            }
                        }
                    }
                }
            }
        }

        // 第二轮：仅姓名行按顺序分配最小可用学号；避开当前名单、历史成绩、本次显式学号与已自动分配的学号。
        val usedIds = mutableSetOf<String>()
        usedIds += existing
        usedIds += historical
        usedIds += reservedIds
        val autoStudents = mutableMapOf<Int, Pair<String, String>>()
        for (parsed in nameOnlyLines) {
            val nameResult = runCatching { StudentRosterRules.validateName(parsed.name) }
            val name = nameResult.getOrNull()
            if (nameResult.isFailure || name == null) {
                issues += ImportIssue(
                    parsed.lineNumber, parsed.raw,
                    nameResult.exceptionOrNull()?.message ?: "姓名不合法"
                )
                continue
            }
            val id = StudentRosterRules.minAvailableStudentId(usedIds)
            if (id == null) {
                issues += ImportIssue(
                    parsed.lineNumber, parsed.raw,
                    "没有可用学号（01–99 已用完），请指定学号"
                )
                continue
            }
            usedIds += id
            autoStudents[parsed.lineNumber] = id to name
        }

        // 按原始行序生成有效学生列表。
        val students = mutableListOf<ImportedStudent>()
        for (parsed in parsedLines) {
            when (parsed) {
                is ParsedLine.Explicit -> explicitStudents[parsed.lineNumber]?.let { (id, name) ->
                    students += ImportedStudent(
                        id = id,
                        name = name,
                        lineNumber = parsed.lineNumber,
                        idWasAuto = false
                    )
                }
                is ParsedLine.NameOnly -> autoStudents[parsed.lineNumber]?.let { (id, name) ->
                    students += ImportedStudent(
                        id = id,
                        name = name,
                        lineNumber = parsed.lineNumber,
                        idWasAuto = true
                    )
                }
                is ParsedLine.Invalid -> Unit
            }
        }

        // 重名仅警告：按首次出现顺序列出在有效学生中出现超过一次的姓名。
        val duplicateNames = students
            .groupBy { it.name }
            .filterValues { it.size > 1 }
            .keys
            .toList()

        return StudentImportPreview(
            students = students,
            issues = issues.sortedBy { it.lineNumber },
            duplicateNames = duplicateNames,
            autoAssignedCount = autoStudents.size
        )
    }

    /**
     * 智能解码导入文件字节：
     * 1. UTF-8 BOM → UTF-8（去 BOM）；
     * 2. UTF-16LE/BE BOM（Excel“Unicode 文本”）→ 对应编码（兼容增强）；
     * 3. 严格 UTF-8 解码成功 → UTF-8；
     * 4. GBK 回退（严格解码）；
     * 5. 最后兜底：UTF-8 宽松解码（非法字节替换为 U+FFFD），保证不抛异常。
     *
     * 纯 JVM/Android 标准库，无 Android 依赖，可在 IO 线程直接调用。
     */
    fun decodeBytes(bytes: ByteArray): String {
        if (bytes.isEmpty()) return ""
        // UTF-8 BOM
        if (bytes.size >= 3 &&
            bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        ) {
            return String(bytes, 3, bytes.size - 3, UTF8).removePrefix("\uFEFF")
        }
        // UTF-16 BOM（仅作兼容增强；GBK 文件不会以 FF FE / FE FF 开头）
        if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE).removePrefix("\uFEFF")
        }
        if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
            return String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE).removePrefix("\uFEFF")
        }
        decodeStrict(bytes, UTF8)?.let { return it.removePrefix("\uFEFF") }
        decodeStrict(bytes, GBK)?.let { return it.removePrefix("\uFEFF") }
        return String(bytes, UTF8).removePrefix("\uFEFF")
    }

    // ── 解码辅助 ─────────────────────────────────────────────────────────────

    private fun decodeStrict(bytes: ByteArray, charset: Charset?): String? {
        if (charset == null) return null
        return try {
            charset.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
                .decode(ByteBuffer.wrap(bytes))
                .toString()
        } catch (_: CharacterCodingException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    // ── 行解析 ───────────────────────────────────────────────────────────────

    private fun parseLine(lineNumber: Int, raw: String): ParsedLine {
        val tokens = splitTokens(raw)
        if (tokens.isEmpty()) {
            return ParsedLine.Invalid(lineNumber, raw, "内容为空")
        }
        val first = tokens[0]
        if (tokens.size == 1) {
            return if (StudentRosterRules.isIdLike(first)) {
                val idResult = runCatching { StudentRosterRules.validateStudentId(first) }
                if (idResult.isFailure) {
                    ParsedLine.Invalid(
                        lineNumber, raw,
                        idResult.exceptionOrNull()?.message ?: "学号格式不正确，应为 01–99 的两位数字"
                    )
                } else {
                    ParsedLine.Invalid(
                        lineNumber, raw,
                        "缺少姓名：请使用「学号 姓名」或「学号,姓名」格式"
                    )
                }
            } else {
                ParsedLine.NameOnly(lineNumber, raw, first)
            }
        }
        // 两列及以上：只看前两列是否构成「学号 + 姓名」；第 3 列起视为导出时的附加列（性别/班级等）并忽略。
        val second = tokens[1]
        val firstIsId = StudentRosterRules.isIdLike(first)
        val secondIsId = StudentRosterRules.isIdLike(second)
        return when {
            firstIsId && secondIsId -> ParsedLine.Invalid(
                lineNumber, raw,
                "无法识别学号和姓名：前两列都是数字"
            )
            firstIsId -> ParsedLine.Explicit(lineNumber, raw, rawId = first, name = second)
            secondIsId -> ParsedLine.Explicit(lineNumber, raw, rawId = second, name = first)
            else -> ParsedLine.Invalid(
                lineNumber, raw,
                if (tokens.size == 2) {
                    "未找到学号：请使用「学号 姓名」「学号,姓名」或「姓名,学号」格式，或每行仅填写一个姓名"
                } else {
                    "未找到学号：请把学号与姓名放在每行前两列（第 3 列起会被忽略），或每行仅填写一个姓名"
                }
            )
        }
    }

    /**
     * 切分一行：
     * - 含 Tab / 英文逗号 / 中文逗号时按这些显式分隔符切分（保留字段内空格，如 `01,张 三`）；
     * - 否则按空白切分（含全角空格、NBSP）；
     * - 各字段 trim，仅丢弃末尾空字段（容忍行尾分隔符），保留行首/中间空字段以便报错。
     */
    private fun splitTokens(line: String): List<String> {
        val hasExplicitDelimiter = line.any { it == ',' || it == '，' || it == '\t' }
        val rawTokens = if (hasExplicitDelimiter) {
            line.split(',', '，', '\t')
        } else {
            line.trim().split(WHITESPACE)
        }
        val trimmed = rawTokens.map { it.trim() }
        var end = trimmed.size
        while (end > 0 && trimmed[end - 1].isEmpty()) end--
        return if (end == 0) emptyList() else trimmed.subList(0, end)
    }

    // ── 表头识别 ─────────────────────────────────────────────────────────────

    /**
     * 首行含“学号/姓名”且不能解析为合法的「学号+姓名」数据行 → 视为表头。
     * 例如 `学号,姓名`、`学号 姓名`、`学号,姓名,班级`、`姓名,学号` 均跳过；
     * 而 `01,张学号` 能被解析为数据行，不会被误判为表头。
     */
    private fun isHeaderLine(line: String): Boolean {
        if (!line.contains("学号") && !line.contains("姓名")) return false
        return !isParsableDataRow(line)
    }

    /** 首行英文表头（`id,name`、`student_id,name`、`name,id` 等）识别，仅跳过表头。 */
    private fun isEnglishHeaderLine(line: String): Boolean {
        val tokens = splitTokens(line)
        if (tokens.size < 2) return false
        val first = normalizeHeaderToken(tokens[0])
        val second = normalizeHeaderToken(tokens[1])
        val idThenName = first in HEADER_ID_TOKENS && second in HEADER_NAME_TOKENS
        val nameThenId = first in HEADER_NAME_TOKENS && second in HEADER_ID_TOKENS
        return idThenName || nameThenId
    }

    private fun normalizeHeaderToken(token: String): String =
        token.lowercase().replace(" ", "").replace("_", "")

    /**
     * 该行是否能解析成合法的「学号 + 姓名」数据行（与 [parseLine] 的前两列规则一致，第 3 列起忽略）。
     * 仅当前两列之一为合法学号、另一列为非空且非纯关键字（姓名/学号）时返回 true，用于避免把表头误判为数据。
     */
    private fun isParsableDataRow(line: String): Boolean {
        val tokens = splitTokens(line)
        if (tokens.size < 2) return false
        val aIsId = StudentRosterRules.isIdLike(tokens[0]) && StudentRosterRules.normalizeStudentId(tokens[0]) != null
        val bIsId = StudentRosterRules.isIdLike(tokens[1]) && StudentRosterRules.normalizeStudentId(tokens[1]) != null
        if (aIsId == bIsId) return false
        val nameToken = if (aIsId) tokens[1] else tokens[0]
        return nameToken.isNotBlank() && nameToken != "姓名" && nameToken != "学号"
    }
}
