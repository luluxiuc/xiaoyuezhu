package com.xiaoyuezhu.app.scanner

import com.xiaoyuezhu.app.domain.model.AnswerItemJson
import com.xiaoyuezhu.app.domain.model.CirclePos
import com.xiaoyuezhu.app.domain.model.IdColumn
import com.xiaoyuezhu.app.domain.model.MasterTemplate
import com.xiaoyuezhu.app.domain.model.QuestionMaster
import com.xiaoyuezhu.app.domain.model.TemplateJson
import com.xiaoyuezhu.app.engine.LayoutEngine
import com.xiaoyuezhu.app.engine.PaperSpec
import com.xiaoyuezhu.app.engine.toExpectedLayout
import org.opencv.core.Mat
import timber.log.Timber

/**
 * Calibration pipeline (v6): template-prior localization.
 *
 * The template already defines the complete bubble layout. Calibration:
 *  1. computes the expected bubble positions from [LayoutEngine] + template
 *     canvas → warp scaling;
 *  2. detects raw candidate centers with [BubbleDetector.detectCandidates]
 *     (layout-agnostic: Canny/Otsu/Hough + merge, no row/question logic);
 *  3. matches expected positions to candidates with [LayoutMatcher]
 *     (x/y affine + ICP, tolerant of missing/extra/noise bubbles);
 *  4. builds ID columns (10 per column) and per-question options from the
 *     matched positions, validates exact counts;
 *  5. measures fill levels with [FillAnalyzer.analyze] where every logical row
 *     is one ID column or one question → per-question thresholds +
 *     `correctOptions` = filled options only (empty stays empty, no fallback);
 *  6. returns a version-3 [MasterTemplate] (with `questionThresholds`) and the
 *     detected answers for the calibration key comparison.
 *
 * Structure/location failures throw [CalibrationException] with concrete
 * Chinese messages; a partial master is never returned.
 */
object CalibrationProcessor {

    /** MasterTemplate schema written by this pipeline. */
    const val MASTER_VERSION = 3

    /** ID digits 0..9 per student-ID column. */
    const val ID_DIGITS_PER_COLUMN = 10

    private const val MIN_OPTION_COUNT = 2
    private const val MAX_OPTION_COUNT = 26

    private val OPTION_LABELS: List<String> = ('A'..'Z').map { it.toString() }

    data class CalibrationOutput(
        val master: MasterTemplate,
        /** Answers detected from the filled calibration sheet (`List<AnswerItemJson>` payload). */
        val correctAnswers: List<AnswerItemJson>,
        /** Number of expected bubbles resolved from detected centers (rest are affine fallbacks). */
        val matchedBubbles: Int,
        /** Total number of expected bubbles (ID columns + question options). */
        val totalBubbles: Int
    )

    /**
     * Run full calibration on a warped calibration sheet.
     *
     * @param warped grayscale Mat, already perspective-corrected, size [warpWidth] x [warpHeight]
     * @param template template generated with the answer card (expected question/option layout)
     * @param warpWidth width of the warped image (stored for scan consistency)
     * @param warpHeight height of the warped image
     * @return [CalibrationOutput] with the version-3 master, detected answers and match counts
     * @throws CalibrationException when the bubbles cannot be located or the
     *         structure does not match the template; the message is user-facing.
     */
    fun calibrate(
        warped: Mat,
        template: TemplateJson,
        warpWidth: Int,
        warpHeight: Int
    ): CalibrationOutput {
        // ── Input validation ──
        if (warped.empty()) {
            throw CalibrationException("校准图像为空，请重新校准")
        }
        if (warpWidth <= 0 || warpHeight <= 0) {
            throw CalibrationException("校准图像尺寸无效（${warpWidth}x${warpHeight}），请重新校准")
        }
        if (warped.cols() != warpWidth || warped.rows() != warpHeight) {
            throw CalibrationException(
                "校准图像尺寸不一致（图像 ${warped.cols()}x${warped.rows()}，预期 ${warpWidth}x${warpHeight}），请重新校准"
            )
        }
        if (template.questionCount <= 0) {
            throw CalibrationException("答题卡题数无效（${template.questionCount} 题），请重新编辑答题卡")
        }
        if (template.studentIdDigits <= 0 || template.studentIdDigits > 9) {
            throw CalibrationException(
                "学号位数配置无效（${template.studentIdDigits} 位），请重新编辑答题卡"
            )
        }
        if (template.canvasWidth <= 0) {
            throw CalibrationException(
                "答题卡模板画布宽度无效（${template.canvasWidth}），请重新生成答题卡"
            )
        }

        val optionCounts = List(template.questionCount) { template.optionCountFor(it) }
        for (qi in optionCounts.indices) {
            val oc = optionCounts[qi]
            if (oc < MIN_OPTION_COUNT || oc > MAX_OPTION_COUNT) {
                throw CalibrationException(
                    "答题卡第 ${qi + 1} 题选项数无效（$oc 个，需 $MIN_OPTION_COUNT–$MAX_OPTION_COUNT 个），请重新编辑答题卡"
                )
            }
        }

        // ── Step 1: expected layout from the template ──
        val spec = PaperSpec(
            title = "",
            questionCount = template.questionCount,
            optionCounts = optionCounts,
            studentIdDigits = template.studentIdDigits
        )
        val layout = LayoutEngine().calculate(spec)
        val expected = layout.toExpectedLayout(spec)
        val canvasHeight = template.canvasHeight.takeIf { it > 0 } ?: layout.canvasHeight
        if (canvasHeight <= 0) {
            throw CalibrationException("答题卡模板画布高度无效，请重新生成答题卡")
        }
        val scaleX = warpWidth.toFloat() / template.canvasWidth.toFloat()
        val scaleY = warpHeight.toFloat() / canvasHeight.toFloat()
        if (!scaleX.isFinite() || !scaleY.isFinite() || scaleX <= 0f || scaleY <= 0f) {
            throw CalibrationException("答题卡模板尺寸无效，请重新生成答题卡")
        }
        // Nominal bubble radius in warped pixels (45 canvas px scaled by the mean axis scale).
        val expectedRadius = LayoutEngine.CIRCLE_R * (scaleX + scaleY) / 2f
        if (expected.bubbles.isEmpty()) {
            throw CalibrationException("答题卡模板未定义任何气泡，请重新校准")
        }
        val expectedPts = expected.bubbles.map { Pt(it.x * scaleX, it.y * scaleY) }

        // ── Step 2: layout-agnostic candidate detection ──
        val detected = BubbleDetector.detectCandidates(
            warped = warped,
            expectedRadius = expectedRadius,
            minExpectedCandidates = expectedPts.size
        )

        // ── Step 3: match expected positions against candidates ──
        val outcome = LayoutMatcher.matchDetailed(expectedPts, detected, expectedRadius)
        val match = outcome.result ?: throw CalibrationException(locationFailureMessage(outcome, expectedPts.size, detected.size))

        // Actual content scale from the fitted affine: if the paper/content is
        // inset or scaled by the warp, bubbles are smaller/larger than nominal.
        val fittedRadius = LayoutMatcher.fittedBubbleRadius(expectedRadius, match.transform)
        val measureRadius = fittedRadius.coerceAtLeast(8f)
        Timber.i(
            "校准定位: 匹配 %d/%d, 中位残差=%.2fpx, 变换=(ax=%.3f, bx=%.1f, ay=%.3f, by=%.1f), 测量半径=%.1f",
            match.matchedCount, expectedPts.size, match.medianResidual,
            match.transform.ax, match.transform.bx, match.transform.ay, match.transform.by,
            measureRadius
        )

        // Clamp every center into the warp image (matched centers are already
        // inside; fallback positions from the affine may fall outside).
        if (match.centers.size != expectedPts.size) {
            throw CalibrationException("校准内部状态异常：定位结果数量不符（${match.centers.size}/${expectedPts.size}），请重新校准")
        }
        val maxX = (warpWidth - 1).coerceAtLeast(0).toFloat()
        val maxY = (warpHeight - 1).coerceAtLeast(0).toFloat()
        val centers = match.centers.map { Pt(it.x.coerceIn(0f, maxX), it.y.coerceIn(0f, maxY)) }

        // ── Step 4: build logical rows for fill analysis ──
        // Row order: ID columns first, then one row per question. The expected
        // layout's flatten order (ID columns → questions → options) is exactly
        // the order of `centers`, so mapping is positional and lossless.
        val idRows = ArrayList<List<CirclePos>>(expected.idColumns.size)
        val questionRows = ArrayList<List<CirclePos>>(expected.questions.size)
        var cursor = 0
        for (col in expected.idColumns) {
            val circles = ArrayList<CirclePos>(col.size)
            for (i in col.indices) {
                val p = centers[cursor + i]
                circles.add(CirclePos(cx = p.x, cy = p.y, r = measureRadius, intensity = 0.0))
            }
            cursor += col.size
            idRows.add(circles)
        }
        for (q in expected.questions) {
            val circles = ArrayList<CirclePos>(q.size)
            for (i in q.indices) {
                val p = centers[cursor + i]
                circles.add(CirclePos(cx = p.x, cy = p.y, r = measureRadius, intensity = 0.0))
            }
            cursor += q.size
            questionRows.add(circles)
        }
        if (cursor != centers.size) {
            throw CalibrationException("校准内部状态异常：气泡映射数量不符（${cursor}/${centers.size}），请重新校准")
        }

        val allRows = ArrayList<List<CirclePos>>(idRows.size + questionRows.size)
        allRows.addAll(idRows)
        allRows.addAll(questionRows)

        // ── Step 5: fill analysis (per logical row = per ID column / per question) ──
        val fillResult = FillAnalyzer.analyze(warped, allRows)
        if (fillResult.rows.size != allRows.size || fillResult.rowThresholds.size != allRows.size) {
            throw CalibrationException(
                "校准内部状态异常：填涂分析行数不符（${fillResult.rows.size}/${allRows.size}），请重新校准"
            )
        }

        // ID columns with measured intensities.
        val idColumns = ArrayList<IdColumn>(idRows.size)
        for (rowIdx in idRows.indices) {
            val bubbles = fillResult.rows[rowIdx].bubbles
            idColumns.add(
                IdColumn(
                    circles = bubbles.map {
                        CirclePos(cx = it.cx, cy = it.cy, r = it.r, intensity = it.meanIntensity)
                    }
                )
            )
        }

        // Questions with measured intensities; correctOptions = filled only
        // (empty stays empty — no "darkest bubble" fallback).
        val questions = ArrayList<QuestionMaster>(questionRows.size)
        val correctAnswers = ArrayList<AnswerItemJson>(questionRows.size)
        val questionThresholds = fillResult.rowThresholds.drop(idRows.size).toList()
        for (qi in questionRows.indices) {
            val bubbles = fillResult.rows[idRows.size + qi].bubbles
            val options = bubbles.map {
                CirclePos(cx = it.cx, cy = it.cy, r = it.r, intensity = it.meanIntensity)
            }
            val filledIndices = bubbles.indices.filter { bubbles[it].isFilled }
            questions.add(
                QuestionMaster(
                    index = qi,
                    options = options,
                    correctOptions = filledIndices
                )
            )
            correctAnswers.add(
                AnswerItemJson(
                    questionIndex = qi,
                    selectedOptions = filledIndices.map { optionLabel(it) }
                )
            )
        }

        // ── Step 6: structure validation (specific counts, never save partial) ──
        validateStructure(
            idColumns = idColumns,
            questions = questions,
            questionThresholds = questionThresholds,
            template = template,
            optionCounts = optionCounts
        )

        // ── Step 7: build the version-3 master ──
        val master = MasterTemplate(
            version = MASTER_VERSION,
            canvasWidth = warpWidth,
            canvasHeight = warpHeight,
            studentIdDigits = template.studentIdDigits,
            idColumns = idColumns,
            questions = questions,
            optionLabels = OPTION_LABELS,
            globalThreshold = fillResult.globalThreshold,
            rowThresholds = emptyList(),
            questionThresholds = questionThresholds,
            warpWidth = warpWidth,
            warpHeight = warpHeight
        )

        Timber.i(
            "校准完成: %d 题, %d 学号列, 匹配 %d/%d, 全局阈值=%.1f",
            questions.size, idColumns.size, match.matchedCount, expectedPts.size,
            fillResult.globalThreshold
        )

        return CalibrationOutput(
            master = master,
            correctAnswers = correctAnswers,
            matchedBubbles = match.matchedCount,
            totalBubbles = expectedPts.size
        )
    }

    /** Build the user-facing location failure message with concrete counts. */
    private fun locationFailureMessage(outcome: MatchOutcome, expectedCount: Int, detectedCount: Int): String {
        val matched = outcome.matchedCount
        return if (outcome.failureReason == "HIGH_RESIDUAL" && outcome.medianResidual.isFinite()) {
            "气泡位置与模板布局偏差过大（仅 $matched/$expectedCount 个气泡吻合，中位偏差 ${
                "%.1f".format(outcome.medianResidual)
            } px，检测到 $detectedCount 个候选），请重新校准"
        } else {
            "仅定位到 $matched/$expectedCount 个气泡（检测到 $detectedCount 个候选），请重新校准"
        }
    }

    /**
     * Validate the built structure against the template:
     * - exactly `studentIdDigits` ID columns, each with exactly 10 circles;
     * - exactly `questionCount` questions;
     * - each question has exactly the template's option count;
     * - exactly one threshold per question.
     */
    private fun validateStructure(
        idColumns: List<IdColumn>,
        questions: List<QuestionMaster>,
        questionThresholds: List<Double>,
        template: TemplateJson,
        optionCounts: List<Int>
    ) {
        if (idColumns.size != template.studentIdDigits) {
            throw CalibrationException(
                "学号列数不符：识别到 ${idColumns.size} 列，预期 ${template.studentIdDigits} 列，请重新校准"
            )
        }
        for ((colIdx, col) in idColumns.withIndex()) {
            if (col.circles.size != ID_DIGITS_PER_COLUMN) {
                throw CalibrationException(
                    "学号第 ${colIdx + 1} 列识别到 ${col.circles.size} 个气泡，预期 $ID_DIGITS_PER_COLUMN 个，请重新校准"
                )
            }
        }
        if (questions.size != template.questionCount) {
            throw CalibrationException(
                "检测到 ${questions.size}/${template.questionCount} 题，请重新校准"
            )
        }
        for (qi in 0 until minOf(questions.size, optionCounts.size)) {
            val actual = questions[qi].options.size
            val expectedOc = optionCounts[qi]
            if (actual != expectedOc) {
                throw CalibrationException(
                    "第 ${qi + 1} 题识别到 $actual 个选项，预期 $expectedOc 个，请重新校准"
                )
            }
        }
        if (questionThresholds.size != questions.size) {
            throw CalibrationException(
                "每题阈值数量不符：识别到 ${questionThresholds.size} 个，预期 ${questions.size} 个，请重新校准"
            )
        }
    }

    private fun optionLabel(index: Int): String =
        OPTION_LABELS.getOrElse(index) { ('A' + index).toString() }
}
