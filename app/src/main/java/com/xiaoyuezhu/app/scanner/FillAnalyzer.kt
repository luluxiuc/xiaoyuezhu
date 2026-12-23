package com.xiaoyuezhu.app.scanner

import com.xiaoyuezhu.app.domain.model.CirclePos
import org.opencv.core.Core
import org.opencv.core.Mat
import timber.log.Timber
import kotlin.math.sqrt

/**
 * OMRChecker-style "First Large Gap" adaptive thresholding.
 *
 * Completely data-driven: no fixed thresholds. Works by sorting bubble
 * intensities and finding the biggest jump — the natural separation between
 * filled and empty.
 *
 * Two tiers:
 *  - **Global threshold** across every measured bubble (used as the fallback).
 *  - **Per-row threshold**: during calibration a "row" is one logical row
 *    (one ID digit column, or one question's options); during scanning it is
 *    one question. The local threshold is only trusted when the gap is clear
 *    (>= [MIN_GAP] + [CONFIDENT_SURPLUS] = 30), otherwise the calibrated
 *    per-question threshold (or the global threshold) is used.
 *
 * Calibration measures only expected bubble positions (ID columns + per-question
 * rows), so title/text noise never enters the threshold computation.
 */
object FillAnalyzer {

    /** Minimum gap magnitude to consider a valid separation (out of 255). */
    const val MIN_GAP = 20.0

    /** Minimum confidence surplus beyond MIN_GAP for a local threshold to be trusted. */
    const val CONFIDENT_SURPLUS = 10.0

    /** Local gap must be at least this large to override the calibrated threshold. */
    const val MIN_LOCAL_GAP = MIN_GAP + CONFIDENT_SURPLUS

    // ── Result types ──

    data class ThresholdResult(
        val threshold: Double,       // midpoint of the largest gap
        val gapMagnitude: Double,    // size of the gap (0..255)
        val confidence: Double,      // gap / totalRange, 0=none 1=perfect
        val values: DoubleArray,     // sorted descending
        val hadClearSeparation: Boolean
    )

    data class FillResult(
        val globalThreshold: Double,
        /** One threshold per input row (ID columns first, then one per question). */
        val rowThresholds: List<Double>,
        val rows: List<RowFillResult>
    )

    data class RowFillResult(
        val rowIndex: Int,
        val bubbles: List<BubbleFill>,
        val localThreshold: Double,
        val usedGlobalFallback: Boolean
    )

    data class BubbleFill(
        val cx: Float, val cy: Float, val r: Float,
        val meanIntensity: Double,   // 0=white(empty) .. 255=black(filled), measured from INVERTED gray
        val isFilled: Boolean,
        val label: String = ""
    )

    // ── Public API ──

    /**
     * Full analysis for calibration: measure all bubbles in [rows], compute a
     * global threshold from all measurements, then a local threshold per row.
     *
     * Each element of [rows] is one logical row, **not** a physical paper row:
     * the first `studentIdDigits` entries are the ID digit columns (10 bubbles
     * each, digits 0..9), and every following entry is one question's option
     * bubbles. [FillResult.rowThresholds] is aligned with [rows], so callers
     * derive per-question thresholds with `rowThresholds.drop(idColumnCount)`.
     */
    fun analyze(gray: Mat, rows: List<List<CirclePos>>): FillResult {
        val inverted = Mat()
        val allMeasurements = ArrayList<Double>()
        val measuredRows = ArrayList<Pair<Int, List<BubbleFill>>>()
        try {
            Core.bitwise_not(gray, inverted)
            for ((ri, row) in rows.withIndex()) {
                val fills = row.map { pos ->
                    val intensity = circleMean(inverted, pos.cx, pos.cy, (pos.r * 0.7f).coerceAtLeast(3f))
                    BubbleFill(pos.cx, pos.cy, pos.r, intensity, false)
                }
                measuredRows.add(ri to fills)
                for (f in fills) allMeasurements.add(f.meanIntensity)
            }
        } finally {
            inverted.release()
        }

        // Global threshold from all bubbles.
        val globalResult = findLargestGap(allMeasurements.toDoubleArray(), MIN_GAP)
        val globalThreshold = globalResult.threshold

        if (globalResult.hadClearSeparation) {
            Timber.i(
                "FillAnalyzer 全局阈值: %.1f (gap=%.1f, conf=%.2f)",
                globalThreshold, globalResult.gapMagnitude, globalResult.confidence
            )
        } else {
            Timber.w(
                "FillAnalyzer 全局间隙弱 (%.1f), 使用中位阈值 %.1f",
                globalResult.gapMagnitude, globalThreshold
            )
        }

        // Local threshold per logical row.
        val rowThresholds = ArrayList<Double>(measuredRows.size)
        val rowResults = ArrayList<RowFillResult>(measuredRows.size)

        for ((ri, fills) in measuredRows) {
            val rowValues = fills.map { it.meanIntensity }.toDoubleArray()
            val localResult = findLargestGap(rowValues, MIN_GAP)
            val useLocal = localResult.hadClearSeparation &&
                localResult.gapMagnitude >= MIN_LOCAL_GAP
            val effectiveThreshold = if (useLocal) localResult.threshold else globalThreshold
            rowThresholds.add(effectiveThreshold)

            val classifiedFills = fills.map { f ->
                f.copy(isFilled = f.meanIntensity > effectiveThreshold)
            }
            rowResults.add(RowFillResult(ri, classifiedFills, effectiveThreshold, !useLocal))

            if (ri < 5 || useLocal) {
                Timber.d(
                    "  Row$ri thr=%.1f local=%s gap=%.1f: %s",
                    effectiveThreshold, if (useLocal) "Y" else "GLOBAL",
                    localResult.gapMagnitude,
                    classifiedFills.joinToString(" ") {
                        "${"%.0f".format(it.meanIntensity)}${if (it.isFilled) "✓" else "○"}"
                    }
                )
            }
        }

        return FillResult(globalThreshold, rowThresholds, rowResults)
    }

    /**
     * Scan-time classification using calibrated thresholds.
     *
     * @param measurements one list of bubble intensities per question (all
     *        filled options are collected; no single/multi-select logic here).
     * @param questionThresholds per-question thresholds from the master
     *        (`MasterTemplate.questionThresholds`, or legacy `rowThresholds` as
     *        fallback). Indexed by question, **not** by physical row.
     * @param globalThreshold fallback when a question has no calibrated threshold.
     * @param rederivePerSheet when true, re-derive a local threshold for each
     *        question on this sheet; the local gap must be >= 30 to be used,
     *        otherwise fall back to `questionThresholds[qi] ?: globalThreshold`.
     * @return per-question, per-option filled flags.
     */
    fun classify(
        measurements: List<List<Double>>,
        questionThresholds: List<Double>,
        globalThreshold: Double,
        rederivePerSheet: Boolean = true
    ): List<List<Boolean>> {
        return measurements.mapIndexed { qi, rowValues ->
            val effectiveThreshold = if (rederivePerSheet) {
                // Re-derive for this specific question on this sheet (handles
                // lighting changes). Only a clear local gap (>= 30) is trusted.
                val local = findLargestGap(rowValues.toDoubleArray(), MIN_GAP)
                if (local.hadClearSeparation && local.gapMagnitude >= MIN_LOCAL_GAP) {
                    local.threshold
                } else {
                    questionThresholds.getOrElse(qi) { globalThreshold }
                }
            } else {
                questionThresholds.getOrElse(qi) { globalThreshold }
            }
            rowValues.map { it > effectiveThreshold }
        }
    }

    // ── Core algorithm: Find Largest Gap ──

    /**
     * Sort values descending and find the biggest jump between consecutive values.
     * The threshold is the midpoint of that jump.
     *
     * This is OMRChecker's key innovation: instead of a fixed threshold like "50% dark",
     * it finds the natural separation point in the data.
     */
    fun findLargestGap(values: DoubleArray, minGap: Double = MIN_GAP): ThresholdResult {
        if (values.isEmpty()) {
            return ThresholdResult(128.0, 0.0, 0.0, values, false)
        }
        if (values.size == 1) {
            return ThresholdResult(values[0] / 2.0, 0.0, 0.0, values, false)
        }

        val sorted = values.sortedArrayDescending()
        val totalRange = sorted.first() - sorted.last()

        var maxGap = 0.0
        var threshold = sorted.first() / 2.0

        for (i in 0 until sorted.size - 1) {
            val gap = sorted[i] - sorted[i + 1]
            if (gap > maxGap) {
                maxGap = gap
                threshold = (sorted[i] + sorted[i + 1]) / 2.0
            }
        }

        val confidence = if (totalRange > 0) maxGap / totalRange else 0.0
        val hadClearSeparation = maxGap >= minGap

        return ThresholdResult(threshold, maxGap, confidence, sorted, hadClearSeparation)
    }

    // ── Intensity measurement ──

    /**
     * Measure mean pixel intensity within a circular window.
     * Uses 70% of the circle radius to avoid edge artifacts.
     *
     * The center is clamped to the image (not shifted inwards), and the window
     * is clipped at image borders, so bubbles near the page edge are still
     * measured around their real center.
     *
     * @param gray INVERTED grayscale (dark=high=filled) for fill measurement.
     */
    fun circleMean(gray: Mat, cx: Float, cy: Float, radius: Float): Double {
        if (gray.empty()) return 0.0
        val cols = gray.cols()
        val rows = gray.rows()
        if (cols <= 0 || rows <= 0) return 0.0
        val r = radius.toInt().coerceAtLeast(1)
        val channels = gray.channels()
        val xi = (if (cx.isFinite()) cx else 0f).toInt().coerceIn(0, cols - 1)
        val yi = (if (cy.isFinite()) cy else 0f).toInt().coerceIn(0, rows - 1)

        var sum = 0L
        var count = 0L
        val r2 = r * r

        val yStart = (yi - r).coerceAtLeast(0)
        val yEnd = (yi + r).coerceAtMost(rows - 1)
        for (row in yStart..yEnd) {
            val dy = row - yi
            val dxMax = sqrt((r2 - dy * dy).toDouble()).toInt()
            val colStart = (xi - dxMax).coerceAtLeast(0)
            val colEnd = (xi + dxMax).coerceAtMost(cols - 1)
            if (colStart > colEnd) continue

            val buf = ByteArray((colEnd - colStart + 1) * channels)
            gray.get(row, colStart, buf)
            for (i in buf.indices step channels) {
                sum += buf[i].toLong() and 0xFF
                count++
            }
        }

        return if (count > 0) sum.toDouble() / count else 0.0
    }
}
