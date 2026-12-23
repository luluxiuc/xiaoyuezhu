package com.xiaoyuezhu.app.scanner

import androidx.camera.core.ImageProxy
import com.xiaoyuezhu.app.domain.model.AnswerItemJson
import com.xiaoyuezhu.app.domain.model.MasterTemplate
import com.xiaoyuezhu.app.domain.model.StudentAnswerJson
import com.xiaoyuezhu.app.domain.model.TemplateJson
import com.xiaoyuezhu.app.engine.LayoutEngine
import com.xiaoyuezhu.app.engine.PaperSpec
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.opencv.core.Core
import org.opencv.core.Mat
import org.opencv.core.Point
import timber.log.Timber
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Sealed result types — public API used by the camera flow.
 */
sealed class ScanFrameResult {
    data class Searching(val borderFound: Boolean, val triggerProgress: Int) : ScanFrameResult()

    /** A student sheet was read: [studentAnswerJson] is a `StudentAnswerJson` JSON payload. */
    data class Success(val studentId: String, val studentAnswerJson: String) : ScanFrameResult()

    /**
     * The calibration sheet was located and measured.
     *
     * @param masterJson version-3 `MasterTemplate` JSON
     * @param detectedAnswerJson `List<AnswerItemJson>` JSON — answers detected
     *        on the calibration sheet, to be compared with the preset key
     * @param matchedBubbles expected bubbles resolved from detected centers
     * @param totalBubbles total expected bubbles (ID columns + question options)
     */
    data class Calibrated(
        val masterJson: String,
        val detectedAnswerJson: String,
        val matchedBubbles: Int = 0,
        val totalBubbles: Int = 0
    ) : ScanFrameResult()

    data class Error(val message: String) : ScanFrameResult()
    object Processing : ScanFrameResult()
}

/**
 * Central orchestrator for answer sheet scanning.
 *
 * Two modes:
 * - **Calibration**: scan a filled master sheet → template-prior localization
 *   ([CalibrationProcessor]) → version-3 `MasterTemplate` + detected answers.
 *   The preset answer key is NOT touched here; the camera flow compares the
 *   detected answers with the paper's preset key.
 * - **Scanning**: scan a student sheet → use the master's bubble positions →
 *   per-question thresholds → collect ALL filled options uniformly → return
 *   `StudentAnswerJson`. Grading (and the correct answer key) is owned by
 *   `GradeEngine`/`CameraViewModel`; this class never reads the answer key and
 *   never decides single vs multi-select.
 */
@Singleton
class ScanProcessor @Inject constructor() {

    /** `encodeDefaults = true` keeps `MasterTemplate.version = 3` explicit in masterJson. */
    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    // ── Mode state ──
    private var isCalibrationMode = false
    private var isProcessing = false
    private var frameCount = 0
    private var cooldownFrames = 0   // prevent immediate re-trigger after scan

    // ── Template state ──
    private var templateJson: TemplateJson? = null
    private var masterTemplate: MasterTemplate? = null

    // ── Pipeline components ──
    private val stabilizer = FrameStabilizer(requiredFrames = 8, positionTolerancePx = 25.0)
    private var targetAR = 1.414  // A4 ratio default

    // ── Public API ──

    /** Enter calibration mode. The template provides the expected bubble layout. */
    fun setCalibrationMode(template: TemplateJson) {
        this.templateJson = template
        this.isCalibrationMode = true
        this.masterTemplate = null
        targetAR = templateAspectRatio(template)
        reset()
        Timber.i(
            "校准模式: ${template.canvasWidth}x${template.canvasHeight}, " +
                "${template.questionCount}题/${template.optionCount}选项"
        )
    }

    /** Enter scan mode with a calibrated master template. */
    fun setScanMode(template: TemplateJson, master: MasterTemplate) {
        this.templateJson = template
        this.masterTemplate = master
        this.isCalibrationMode = false
        targetAR = if (master.warpWidth > 0 && master.warpHeight > 0) {
            master.warpWidth.toDouble() / master.warpHeight.toDouble()
        } else {
            templateAspectRatio(template)
        }
        reset()
        Timber.i("扫描模式: master ${master.questions.size}题, warp=${master.warpWidth}x${master.warpHeight}")
    }

    /** Process one camera frame. Non-blocking — returns quickly if already processing. */
    fun processFrame(imageProxy: ImageProxy): ScanFrameResult {
        if (isProcessing) return ScanFrameResult.Processing
        // Cooldown after each scan to prevent immediate re-triggering
        if (cooldownFrames > 0) {
            cooldownFrames--
            return ScanFrameResult.Searching(false, 0)
        }
        frameCount++

        // Convert frame to grayscale
        val gray = ScanFrameConverter.toGray(imageProxy) ?: run {
            return ScanFrameResult.Searching(false, stabilizer.progress())
        }

        try {
            // Find page border
            val quad = PageFinder.find(gray, targetAR)

            // Check stability
            val state = stabilizer.evaluate(quad)

            // Log progress periodically
            if (frameCount % 15 == 0 && quad.found) {
                Timber.d("帧#$frameCount: 边框=✓ 稳定=${stabilizer.progress()}/8")
            }

            if (state == FrameStabilizer.State.TRIGGERED && templateJson != null) {
                isProcessing = true
                Timber.i("触发! 稳定${stabilizer.progress()}帧")

                val result = try {
                    if (isCalibrationMode) {
                        runCalibration(gray, quad)
                    } else {
                        runScan(gray, quad)
                    }
                } catch (e: CalibrationException) {
                    Timber.e("校准失败: ${e.message}")
                    isProcessing = false
                    ScanFrameResult.Error(e.message ?: "校准失败，请重新校准")
                } catch (e: Exception) {
                    Timber.e(e, "处理失败")
                    ScanFrameResult.Error(e.message ?: "处理异常")
                }
                return result
            }

            return ScanFrameResult.Searching(quad.found, stabilizer.progress())
        } finally {
            gray.release()
        }
    }

    /** Reset for next scan cycle. */
    fun reset() {
        isProcessing = false
        frameCount = 0
        cooldownFrames = 30   // ~1s cooldown at 30fps
        stabilizer.reset()
    }

    // ── Calibration pipeline ──

    private fun runCalibration(gray: Mat, quad: PageFinder.QuadResult): ScanFrameResult {
        val t = templateJson ?: return ScanFrameResult.Error("未加载答题卡模板，请重新校准")

        // Warp to the template's normalized size.
        val warpResult = PerspectiveTransformer.warp(gray, quad, targetAR)
        val warped = warpResult.warped

        try {
            val calOutput = try {
                CalibrationProcessor.calibrate(
                    warped = warped,
                    template = t,
                    warpWidth = warpResult.dstWidth,
                    warpHeight = warpResult.dstHeight
                )
            } catch (e: CalibrationException) {
                Timber.e("校准失败: ${e.message}")
                isProcessing = false
                return ScanFrameResult.Error(e.message ?: "校准失败，请重新校准")
            }

            val masterJsonStr = json.encodeToString(calOutput.master)
            val detectedJsonStr = json.encodeToString(calOutput.correctAnswers)

            Timber.i(
                "校准成功: %d题, %d个学号列, 匹配 %d/%d, 全局阈值=%.1f",
                calOutput.master.questions.size,
                calOutput.master.idColumns.size,
                calOutput.matchedBubbles,
                calOutput.totalBubbles,
                calOutput.master.globalThreshold
            )

            return ScanFrameResult.Calibrated(
                masterJson = masterJsonStr,
                detectedAnswerJson = detectedJsonStr,
                matchedBubbles = calOutput.matchedBubbles,
                totalBubbles = calOutput.totalBubbles
            )
        } finally {
            warped.release()
        }
    }

    // ── Scan pipeline ──

    /**
     * Debug/self-test hook: run the real scan pipeline on an already-warped
     * grayscale Mat (full-image identity quad, target size from the master).
     * Not used by production callers.
     */
    internal fun scanWarpedForTest(warped: Mat): ScanFrameResult {
        val m = masterTemplate ?: return ScanFrameResult.Error("未加载母版模板，请先校准")
        if (m.warpWidth <= 0 || m.warpHeight <= 0) {
            return ScanFrameResult.Error("母版缺少 warp 尺寸，请重新校准")
        }
        val w = (warped.cols() - 1).coerceAtLeast(1).toDouble()
        val h = (warped.rows() - 1).coerceAtLeast(1).toDouble()
        val quad = PageFinder.QuadResult(
            found = true,
            tl = Point(0.0, 0.0),
            tr = Point(w, 0.0),
            bl = Point(0.0, h),
            br = Point(w, h),
            aspectRatio = (w / h),
            confidence = 1.0
        )
        return runScan(warped, quad)
    }

    private fun runScan(gray: Mat, quad: PageFinder.QuadResult): ScanFrameResult {
        val m = masterTemplate
            ?: return ScanFrameResult.Error("未加载母版模板，请先校准")
        if (m.idColumns.isEmpty() || m.questions.isEmpty()) {
            return ScanFrameResult.Error("母版数据不完整，请重新校准")
        }

        // Warp to EXACT same dimensions as calibration.
        val warped = if (m.warpWidth > 0 && m.warpHeight > 0) {
            PerspectiveTransformer.warpToSize(gray, quad, m.warpWidth, m.warpHeight)
        } else {
            PerspectiveTransformer.warp(gray, quad, targetAR).warped
        }

        try {
            // Measure each bubble at master positions (inverted gray: dark=filled=high).
            val idMeasurements = ArrayList<List<Double>>(m.idColumns.size)
            val answerMeasurements = ArrayList<List<Double>>(m.questions.size)
            val inverted = Mat()
            try {
                Core.bitwise_not(warped, inverted)
                for (col in m.idColumns) {
                    idMeasurements.add(
                        col.circles.map { c ->
                            FillAnalyzer.circleMean(inverted, c.cx, c.cy, (c.r * 0.7f).coerceAtLeast(3f))
                        }
                    )
                }
                for (q in m.questions) {
                    answerMeasurements.add(
                        q.options.map { c ->
                            FillAnalyzer.circleMean(inverted, c.cx, c.cy, (c.r * 0.7f).coerceAtLeast(3f))
                        }
                    )
                }
            } finally {
                inverted.release()
            }

            // ── Student ID: per column max + largest-gap / relative fallback,
            //    requiring one clearly unique filled digit per column ──
            val studentId = readStudentId(idMeasurements)
            val expectedIdDigits = if (m.studentIdDigits > 0) m.studentIdDigits else m.idColumns.size
            if (studentId.isEmpty() || studentId.any { it == '?' }) {
                return ScanFrameResult.Error(
                    "学号识别不完整（识别到“${studentId.ifEmpty { "空" }}”），请重新扫描"
                )
            }
            if (studentId.length != expectedIdDigits) {
                return ScanFrameResult.Error(
                    "学号识别失败：识别到 ${studentId.length} 位学号（“$studentId”），预期 $expectedIdDigits 位，请重新校准"
                )
            }

            // Classify with per-question thresholds; legacy masters fall back to rowThresholds.
            val questionThresholds = m.questionThresholds.ifEmpty { m.rowThresholds }
            val answerFills = FillAnalyzer.classify(
                measurements = answerMeasurements,
                questionThresholds = questionThresholds,
                globalThreshold = m.globalThreshold,
                rederivePerSheet = true
            )

            // Collect ALL filled options for every question uniformly. Single vs
            // multi-select is decided by GradeEngine against the paper's preset
            // key; overfilling a single-select question is naturally wrong and
            // is never blanked here. `correctOptions` on the master is ignored.
            val answers = answerFills.mapIndexed { qi, fills ->
                val selected = fills.indices
                    .filter { fills[it] }
                    .map { optionIndex ->
                        m.optionLabels.getOrElse(optionIndex) { ('A' + optionIndex).toString() }
                    }
                AnswerItemJson(questionIndex = qi, selectedOptions = selected)
            }

            Timber.i(
                "扫描完成: 学号=%s, 已答=%d/%d",
                studentId, answers.count { it.selectedOptions.isNotEmpty() }, answers.size
            )

            return ScanFrameResult.Success(
                studentId = studentId,
                studentAnswerJson = json.encodeToString(StudentAnswerJson(studentId, answers))
            )
        } finally {
            warped.release()
        }
    }

    /**
     * Read student ID from measured column intensities.
     *
     * For each digit column: find the darkest bubble; require a clear largest
     * gap OR a relative fallback (max > 1.3 * mean and max > 15). In addition,
     * the column must have a clearly unique mark: with a clear gap, exactly one
     * bubble may exceed the gap threshold; without one, the maximum must lead
     * the runner-up by at least 10. Otherwise the digit is `?` (rejected by the
     * caller / ViewModel) instead of guessing.
     */
    private fun readStudentId(measurements: List<List<Double>>): String {
        val sb = StringBuilder()
        for (colValues in measurements) {
            if (colValues.isEmpty()) {
                sb.append('?')
                continue
            }
            val maxIdx = colValues.indices.maxByOrNull { colValues[it] } ?: 0
            val maxVal = colValues[maxIdx]
            val gapResult = FillAnalyzer.findLargestGap(colValues.toDoubleArray())

            if (gapResult.hadClearSeparation) {
                val threshold = gapResult.threshold
                if (maxVal <= threshold) {
                    sb.append('?')
                    continue
                }
                val aboveThreshold = colValues.count { it > threshold }
                if (aboveThreshold != 1) {
                    // Two or more dark bubbles: ambiguous digit (two marks or smudge).
                    sb.append('?')
                    continue
                }
                sb.append(maxIdx)
            } else {
                // No clear gap — relative fallback with a uniqueness margin.
                val avg = colValues.average()
                val secondMax = colValues.indices
                    .filter { it != maxIdx }
                    .maxOfOrNull { colValues[it] } ?: 0.0
                if (maxVal > avg * 1.3 && maxVal > 15.0 && maxVal - secondMax >= 10.0) {
                    sb.append(maxIdx)
                } else {
                    sb.append('?')
                }
            }
        }
        return sb.toString()
    }

    /**
     * Aspect ratio (width / height) of the template canvas. `TemplateJson.canvasHeight`
     * is optional (0 for some hand-made/legacy templates), so derive it from
     * [LayoutEngine] when missing — never divide by zero.
     */
    private fun templateAspectRatio(template: TemplateJson): Double {
        val cw = template.canvasWidth.takeIf { it > 0 } ?: LayoutEngine.CANVAS_WIDTH
        val ch = template.canvasHeight.takeIf { it > 0 } ?: run {
            val questionCount = template.questionCount.coerceAtLeast(1)
            val spec = PaperSpec(
                title = "",
                questionCount = questionCount,
                optionCounts = List(questionCount) { template.optionCountFor(it) },
                studentIdDigits = template.studentIdDigits.coerceAtLeast(1)
            )
            LayoutEngine().calculate(spec).canvasHeight
        }
        return if (cw > 0 && ch > 0) cw.toDouble() / ch.toDouble() else 1.414
    }
}
