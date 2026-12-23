package com.xiaoyuezhu.app.scanner

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/**
 * A 2D point. Deliberately independent of OpenCV so [LayoutMatcher] and its
 * unit tests run on a plain JVM.
 */
data class Pt(val x: Float, val y: Float)

/**
 * Axis-aligned affine transform used to map template coordinates to warped
 * image coordinates: `x' = ax * x + bx`, `y' = ay * y + by`.
 */
data class Affine(
    val ax: Float = 1f,
    val bx: Float = 0f,
    val ay: Float = 1f,
    val by: Float = 0f
) {
    fun map(p: Pt): Pt = Pt(ax * p.x + bx, ay * p.y + by)
}

/**
 * Result of matching the expected (template) bubble layout against detected
 * bubble candidates.
 *
 * [centers] is always the same length as the expected input: entries that were
 * matched use the detected circle center, entries that were not matched fall
 * back to the fitted transform applied to the expected position (the caller
 * clamps them to the image bounds).
 */
data class MatchResult(
    val centers: List<Pt>,
    val matchedCount: Int,
    val medianResidual: Float,
    val transform: Affine
)

/**
 * Detailed match outcome. [result] is non-null only when the acceptance
 * thresholds were met; the remaining fields carry diagnostics for clear error
 * messages (e.g. "仅定位到 32/100 个气泡").
 */
data class MatchOutcome(
    val result: MatchResult?,
    val matchedCount: Int,
    val expectedCount: Int,
    val detectedCount: Int,
    val medianResidual: Float,
    val failureReason: String? = null
) {
    val matched: Boolean get() = result != null
}

/**
 * Pure-Kotlin localizer for calibration.
 *
 * The template already knows where every bubble should be (ID columns + one
 * row per question). Calibration therefore only has to recover a small x/y
 * independent affine (`x' = ax*x + bx`, `y' = ay*y + by`) that maps template
 * coordinates onto the warp image, plus per-bubble refinement:
 *
 * 1. **Hypotheses** (handles anisotropic scale, offsets and title/noise
 *    candidates without relying on a single fragile initial guess):
 *    - 1D Hough-style alignment per axis: for every scale in
 *      [0.55, 1.35] and every candidate offset derived from expected/detected
 *      axis clusters, score how many expected bubbles land on a detected axis
 *      cluster. Keep the best few x and y transforms and cross them.
 *    - Quantile/median starts (5%/95% spread, 0.9/1.0/1.1 scale factors), as a
 *      fallback when the detected set is incomplete.
 *    - ID-column anchor: vertical clusters that look like the ID digit columns
 *      give an independent x fit (column spacing) and y fit (digit row spacing).
 * 2. **Quick 2D evaluation** of every hypothesis (greedy nearest-neighbour
 *    matching with a 1.3 * radius gate); keep the best few.
 * 3. **ICP refinement** (4-7 iterations): assign each expected bubble to its
 *    nearest detected candidate (greedy one-to-one, gate tightening from
 *    1.3 * radius to 1.1 * radius), fit x/y least-squares affine on matched
 *    pairs, drop large-residual outliers and refit.
 * 4. **Selection** among refined candidates: `tightInliers(0.9 * radius) -
 *    0.08 * medianResidual` (lead prototype's tight-inlier score; prefers the
 *    hypothesis whose inliers are actually on-bubble over one that only
 *    matches loose neighbours).
 * 5. **Acceptance**: matchedCount (at 1.1 * radius) must be at least
 *    `max(20, 55% of expected)` (capped at expected for tiny templates) and
 *    median residual at most `0.8 * bubbleRadius`.
 * 6. Unmatched expected bubbles fall back to the fitted transform position.
 *
 * No OpenCV/Android dependencies.
 */
object LayoutMatcher {

    /** Absolute minimum number of matched expected bubbles for acceptance. */
    const val MIN_MATCHED_ABS = 20

    /**
     * Minimum fraction of expected bubbles that must be matched for acceptance.
     * (Lead's prototype used 55%; contract §2.3 states `max(20, 50% expected)`.
     * 55% is stricter and safer against false calibration; the absolute floor
     * of 20 still applies.)
     */
    const val MIN_MATCHED_RATIO = 0.55f

    /** Maximum accepted median residual as a fraction of the bubble radius. */
    const val MAX_MEDIAN_RESIDUAL_RATIO = 0.8f

    /** Final nearest-neighbour gate as a fraction of the bubble radius. */
    const val MATCH_GATE_RATIO = 1.1f

    private const val MIN_PAIRS_TO_FIT = 8
    private const val MAX_ITERATIONS = 7
    private const val REFINE_TOP_N = 10
    private const val TOP_AXIS_CANDIDATES = 10
    private const val QUICK_GATE_RATIO = 1.3f

    /** Tight inlier gate used only to rank refined candidates (not acceptance). */
    private const val TIGHT_GATE_RATIO = 0.9f

    /**
     * A matched detected center is trusted as the real bubble center only when
     * its residual under the fitted affine is within `max(0.6 * radius,
     * 2.5 * medianResidual)`. Isolated noise candidates that happen to fall
     * near a missing bubble are outside the gate and fall back to the affine
     * prediction instead of pulling the master center to a false candidate.
     */
    private const val CENTER_TRUST_RATIO = 0.6f

    /** Penalty weight of the median residual in the refined-candidate selection score. */
    private const val MEDIAN_RESIDUAL_PENALTY = 0.08f

    private const val SCALE_MIN = 0.55f
    private const val SCALE_MAX = 1.35f
    private const val SCALE_STEP = 0.01f
    private const val AXIS_MATCH_TOL_RATIO = 0.55f
    private const val DETECTED_AXIS_CLUSTER_TOL_RATIO = 0.35f
    private const val EXPECTED_AXIS_CLUSTER_TOL = 2f

    /** Quantization of axis offset proposals; ~4 px at the usual 30 px bubble radius. */
    private const val AXIS_OFFSET_BIN_RATIO = 0.13f

    /** Gate schedule used during ICP; the last iterations use the final 1.1 * radius gate. */
    private val ICP_GATES = floatArrayOf(1.3f, 1.2f, 1.15f, 1.1f, 1.1f, 1.1f, 1.1f)

    // ── Public API ──

    /**
     * Match [expected] against [detected]. Returns null when the match does not
     * meet the acceptance thresholds; use [matchDetailed] for diagnostics.
     */
    fun match(expected: List<Pt>, detected: List<Pt>, bubbleRadius: Float): MatchResult? =
        matchDetailed(expected, detected, bubbleRadius).result

    /**
     * Match [expected] against [detected] and return the full outcome, including
     * diagnostics on failure.
     */
    fun matchDetailed(expected: List<Pt>, detected: List<Pt>, bubbleRadius: Float): MatchOutcome {
        val r = if (bubbleRadius.isFinite() && bubbleRadius > 0f) bubbleRadius else 30f
        val det = detected.filter { it.x.isFinite() && it.y.isFinite() }

        if (expected.isEmpty()) {
            return MatchOutcome(null, 0, 0, det.size, Float.NaN, "EXPECTED_EMPTY")
        }
        if (det.isEmpty()) {
            return MatchOutcome(null, 0, expected.size, 0, Float.NaN, "NO_DETECTED")
        }
        if (expected.size < MIN_PAIRS_TO_FIT || det.size < MIN_PAIRS_TO_FIT) {
            return MatchOutcome(null, 0, expected.size, det.size, Float.NaN, "TOO_FEW_POINTS")
        }

        // Stage 1: hypotheses (1D axis alignment, quantile starts, ID anchor).
        val hypotheses = buildHypotheses(expected, det, r)
        if (hypotheses.isEmpty()) {
            return MatchOutcome(null, 0, expected.size, det.size, Float.NaN, "NO_HYPOTHESIS")
        }

        // Stage 2: quick 2D evaluation; keep the most promising hypotheses.
        val quick = ArrayList<QuickEval>(hypotheses.size)
        for (h in hypotheses) {
            val t = Affine(h.ax, h.bx, h.ay, h.by)
            val match = assignNearest(expected, det, t, QUICK_GATE_RATIO * r)
            val stats = residualStats(expected, det, t, match)
            if (stats.count > 0) quick.add(QuickEval(h, stats.count, stats.median, stats.mean))
        }
        if (quick.isEmpty()) {
            return MatchOutcome(null, 0, expected.size, det.size, Float.NaN, "NO_QUICK_MATCH")
        }
        quick.sortWith(
            compareByDescending<QuickEval> { it.matched }
                .thenBy { it.median }
                .thenBy { it.mean }
        )

        // Stage 3: ICP refinement of the best hypotheses.
        val refined = ArrayList<Candidate>()
        for (q in quick.take(REFINE_TOP_N)) {
            val start = Affine(q.hypothesis.ax, q.hypothesis.bx, q.hypothesis.ay, q.hypothesis.by)
            refineIcp(expected, det, start, r)?.let { refined.add(it) }
        }
        if (refined.isEmpty()) {
            val q = quick.first()
            return MatchOutcome(null, q.matched, expected.size, det.size, q.median, "REFINE_FAILED")
        }

        // Stage 4: acceptance, then tight-inlier selection among accepted candidates.
        val minRequired = minOf(
            expected.size,
            maxOf(MIN_MATCHED_ABS, ceil(expected.size * MIN_MATCHED_RATIO).toInt())
        )
        val maxMedian = MAX_MEDIAN_RESIDUAL_RATIO * r
        val passing = refined.filter { it.matchedCount >= minRequired && it.medianResidual <= maxMedian }
        if (passing.isEmpty()) {
            // Diagnostics: report the best refined attempt and why it failed.
            val bestFailed = refined.maxWithOrNull(
                compareBy<Candidate> { it.matchedCount }
                    .thenBy { -it.medianResidual }
                    .thenBy { -it.tightMatched }
            ) ?: refined.first()
            val reason = if (bestFailed.matchedCount < minRequired) "LOW_MATCH" else "HIGH_RESIDUAL"
            return MatchOutcome(
                null, bestFailed.matchedCount, expected.size, det.size,
                bestFailed.medianResidual, reason
            )
        }
        // Selection score from the lead prototype: tight inliers at 0.9*r minus
        // a small median-residual penalty. Prefers the hypothesis whose inliers
        // sit on-bubble over one that merely matched loose neighbours.
        val selectionOrder = compareBy<Candidate> {
            it.tightMatched - MEDIAN_RESIDUAL_PENALTY * it.medianResidual
        }.thenBy { it.matchedCount }.thenBy { -it.medianResidual }
        val best = passing.maxWithOrNull(selectionOrder) ?: passing.first()

        // Stage 5: trusted matched centres + fallback positions from the fitted
        // transform. A match whose residual is far beyond the median (e.g. a
        // noise candidate that happened to sit near a missing bubble) is not
        // trusted as a center; the affine prediction is used instead.
        val centers = ArrayList<Pt>(expected.size)
        for (i in expected.indices) {
            val j = best.match[i]
            val useDetected = j >= 0 && best.trusted[i]
            centers.add(if (useDetected) det[j] else best.transform.map(expected[i]))
        }
        val result = MatchResult(
            centers = centers,
            matchedCount = best.matchedCount,
            medianResidual = best.medianResidual,
            transform = best.transform
        )
        return MatchOutcome(result, best.matchedCount, expected.size, det.size, best.medianResidual, null)
    }

    /**
     * Actual bubble radius in the warped image, derived from the fitted content
     * scale. If the page/content is inset or scaled by the warp, template
     * bubbles shrink/grow by roughly the mean fitted scale; sampling at the
     * nominal radius would include whitespace.
     */
    fun fittedBubbleRadius(expectedRadius: Float, transform: Affine): Float {
        val scale = ((abs(transform.ax) + abs(transform.ay)) / 2f).coerceIn(0.6f, 1.5f)
        return expectedRadius * scale
    }

    // ── Hypothesis generation ──

    private class Hypothesis(val ax: Float, val bx: Float, val ay: Float, val by: Float) {
        fun isFinite(): Boolean =
            ax.isFinite() && bx.isFinite() && ay.isFinite() && by.isFinite() &&
                ax > 0.05f && ax < 10f && ay > 0.05f && ay < 10f
    }

    private fun buildHypotheses(expected: List<Pt>, detected: List<Pt>, r: Float): List<Hypothesis> {
        val raw = ArrayList<Hypothesis>()

        // 1) 1D Hough-style axis alignment, crossed per axis (x and y independent).
        val expX = expected.map { it.x }
        val expY = expected.map { it.y }
        val detX = detected.map { it.x }
        val detY = detected.map { it.y }
        val xFits = axisCandidates(expX, detX, r, TOP_AXIS_CANDIDATES)
        val yFits = axisCandidates(expY, detY, r, TOP_AXIS_CANDIDATES)
        for (xf in xFits) {
            for (yf in yFits) {
                raw.add(Hypothesis(xf.scale, xf.offset, yf.scale, yf.offset))
            }
        }

        // 2) Quantile/median starts (contract fallback).
        raw.addAll(quantileHypotheses(expected, detected))

        // 3) ID-column anchor (leftmost vertical digit columns / rows).
        raw.addAll(idAnchorHypotheses(expected, detected, r))

        // Deduplicate near-identical hypotheses (keeps quick evaluation cheap).
        val unique = ArrayList<Hypothesis>(raw.size)
        for (h in raw) {
            if (!h.isFinite()) continue
            val duplicate = unique.any {
                abs(it.ax - h.ax) < 0.01f && abs(it.bx - h.bx) < 3f &&
                    abs(it.ay - h.ay) < 0.01f && abs(it.by - h.by) < 3f
            }
            if (!duplicate) unique.add(h)
        }
        return unique
    }

    private data class AxisCluster(val center: Float, val weight: Int)

    private data class AxisFit(val scale: Float, val offset: Float, val score: Float)

    /**
     * 1D alignment search for one axis. Expected axis values are clustered
     * (exactly aligned template columns/rows), detected values are clustered
     * with a noise tolerance. For every candidate scale, offsets are proposed
     * by aligning each expected cluster with each detected cluster; the offset
     * score is the total expected weight that lands within ~0.55*radius of a
     * detected cluster.
     */
    private fun axisCandidates(
        expectedValues: List<Float>,
        detectedValues: List<Float>,
        r: Float,
        topK: Int
    ): List<AxisFit> {
        val expClusters = clusterAxis(expectedValues, EXPECTED_AXIS_CLUSTER_TOL)
        val detClusters = clusterAxis(detectedValues, DETECTED_AXIS_CLUSTER_TOL_RATIO * r)
        if (expClusters.isEmpty() || detClusters.isEmpty()) return emptyList()

        val detCenters = detClusters.map { it.center }.sorted()
        val matchTol = AXIS_MATCH_TOL_RATIO * r
        val binSize = max(2f, AXIS_OFFSET_BIN_RATIO * r)

        val scored = ArrayList<AxisFit>()
        var scale = SCALE_MIN
        while (scale <= SCALE_MAX + 1e-4f) {
            // Candidate offsets: align an expected cluster with a detected cluster,
            // quantized into small bins so equivalent proposals are scored once.
            val bins = sortedMapOf<Int, Float>()
            for (ec in expClusters) {
                val base = scale * ec.center
                for (dc in detCenters) {
                    val offset = dc - base
                    // Math.round(Float) returns Int; bin index is an Int key.
                    val key = Math.round(offset / binSize)
                    if (!bins.containsKey(key)) bins[key] = offset
                }
            }
            for (offset in bins.values) {
                var score = 0f
                for (ec in expClusters) {
                    val mapped = scale * ec.center + offset
                    if (nearestDistance(detCenters, mapped) <= matchTol) score += ec.weight
                }
                scored.add(AxisFit(scale, offset, score))
            }
            scale += SCALE_STEP
        }

        if (scored.isEmpty()) return emptyList()
        scored.sortWith(
            compareByDescending<AxisFit> { it.score }
                .thenBy { abs(it.scale - 1f) }
                .thenBy { abs(it.offset) }
        )

        val picked = ArrayList<AxisFit>(topK)
        // Pass 1: the best candidate for each distinct scale (maximises scale
        // diversity, which matters when x and y scales differ).
        for (cand in scored) {
            if (picked.size >= topK) break
            if (picked.none { abs(it.scale - cand.scale) < 0.02f }) picked.add(cand)
        }
        // Pass 2: fill remaining slots with offset-diverse candidates.
        val offsetDedupe = max(4f, matchTol * 0.3f)
        for (cand in scored) {
            if (picked.size >= topK) break
            val duplicate = picked.any {
                abs(it.scale - cand.scale) < 0.02f && abs(it.offset - cand.offset) < offsetDedupe
            }
            if (!duplicate) picked.add(cand)
        }
        return picked
    }

    private fun clusterAxis(values: List<Float>, tolerance: Float): List<AxisCluster> {
        if (values.isEmpty()) return emptyList()
        val sorted = values.sorted()
        val clusters = ArrayList<AxisCluster>()
        var start = 0
        while (start < sorted.size) {
            var end = start
            while (end + 1 < sorted.size && sorted[end + 1] - sorted[end] <= tolerance) end++
            var sum = 0.0
            for (k in start..end) sum += sorted[k]
            clusters.add(AxisCluster((sum / (end - start + 1)).toFloat(), end - start + 1))
            start = end + 1
        }
        return clusters
    }

    private fun nearestDistance(sorted: List<Float>, target: Float): Float {
        if (sorted.isEmpty()) return Float.MAX_VALUE
        var lo = 0
        var hi = sorted.size - 1
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid] < target) lo = mid + 1 else hi = mid
        }
        var best = abs(sorted[lo] - target)
        if (lo > 0) best = min(best, abs(sorted[lo - 1] - target))
        return best
    }

    /** Quantile/median starts: 5%/95% spread estimate + 0.9/1.0/1.1 scale factors. */
    private fun quantileHypotheses(expected: List<Pt>, detected: List<Pt>): List<Hypothesis> {
        val expX = expected.map { it.x }
        val expY = expected.map { it.y }
        val detX = detected.map { it.x }
        val detY = detected.map { it.y }

        val expQ05X = quantile(expX, 0.05f)
        val expQ95X = quantile(expX, 0.95f)
        val expQ05Y = quantile(expY, 0.05f)
        val expQ95Y = quantile(expY, 0.95f)
        val detQ05X = quantile(detX, 0.05f)
        val detQ95X = quantile(detX, 0.95f)
        val detQ05Y = quantile(detY, 0.05f)
        val detQ95Y = quantile(detY, 0.95f)
        val expMedX = quantile(expX, 0.5f)
        val expMedY = quantile(expY, 0.5f)
        val detMedX = quantile(detX, 0.5f)
        val detMedY = quantile(detY, 0.5f)

        val expSpreadX = expQ95X - expQ05X
        val expSpreadY = expQ95Y - expQ05Y
        if (expSpreadX < 1f || expSpreadY < 1f) return emptyList()

        val baseAx = ((detQ95X - detQ05X) / expSpreadX).coerceIn(0.5f, 2f)
        val baseAy = ((detQ95Y - detQ05Y) / expSpreadY).coerceIn(0.5f, 2f)

        // Anchor modes: trimmed mid-range and median.
        val anchors = arrayOf(
            floatArrayOf(
                (expQ05X + expQ95X) / 2f, (detQ05X + detQ95X) / 2f,
                (expQ05Y + expQ95Y) / 2f, (detQ05Y + detQ95Y) / 2f
            ),
            floatArrayOf(expMedX, detMedX, expMedY, detMedY)
        )
        val factors = floatArrayOf(1f, 0.9f, 1.1f)
        val out = ArrayList<Hypothesis>()
        for (a in anchors) {
            for (factor in factors) {
                val ax = baseAx * factor
                val ay = baseAy * factor
                out.add(Hypothesis(ax, a[1] - ax * a[0], ay, a[3] - ay * a[2]))
            }
        }
        return out
    }

    /** ID-column anchor hypothesis. */
    private fun idAnchorHypotheses(expected: List<Pt>, detected: List<Pt>, r: Float): List<Hypothesis> {
        val expCols = idLikeColumns(expected, r, detected = false)
        if (expCols.size < 2) return emptyList()
        val detCols = idLikeColumns(detected, r, detected = true)
        if (detCols.size < 2) return emptyList()

        // x fit from the leftmost ID column centers, y fit from ID digit rows.
        val pairCount = min(expCols.size, detCols.size)
        val xPairs = ArrayList<Pair<Float, Float>>(pairCount)
        for (i in 0 until pairCount) xPairs.add(expCols[i].centerX to detCols[i].centerX)
        val xFit = fitAxis(xPairs) ?: return emptyList()

        val expYs = expCols.first().ys
        val detYs = detCols.first().ys
        if (expYs.size < 4 || detYs.size < 4) return emptyList()
        val yPairs = ArrayList<Pair<Float, Float>>()
        for (dy in detYs) {
            val ey = expYs.minByOrNull { abs(it - dy) } ?: continue
            if (abs(ey - dy) <= 1.2f * r) yPairs.add(ey to dy)
        }
        val yFit = fitAxisWithTrim(yPairs, r) ?: return emptyList()
        return listOf(Hypothesis(xFit.first, xFit.second, yFit.first, yFit.second))
    }

    private data class VerticalCluster(val centerX: Float, val ys: List<Float>)

    /**
     * Vertical clusters that look like ID digit columns: 5-14 bubbles with
     * x within a cluster tolerance, evenly spaced in y with the ~2.33*radius ID
     * row pitch (LayoutEngine ID_V_GAP: 105 canvas px vs 45 canvas radius).
     * Answer option columns repeat only once per answer row and their pitch is
     * ~3.7*radius, so they are excluded.
     */
    private fun idLikeColumns(points: List<Pt>, r: Float, detected: Boolean): List<VerticalCluster> {
        if (points.isEmpty()) return emptyList()
        val xTol = if (detected) 0.55f * r else 2f
        val minCount = if (detected) 5 else 6
        val sorted = points.sortedWith(compareBy<Pt> { it.x }.thenBy { it.y })
        val result = ArrayList<VerticalCluster>()
        var i = 0
        while (i < sorted.size) {
            var j = i
            while (j + 1 < sorted.size && sorted[j + 1].x - sorted[j].x <= xTol) j++
            val count = j - i + 1
            if (count in minCount..14) {
                val ys = ArrayList<Float>(count)
                var sumX = 0.0
                for (k in i..j) {
                    ys.add(sorted[k].y)
                    sumX += sorted[k].x
                }
                ys.sort()
                val avgGap = (ys.last() - ys.first()) / (count - 1)
                if (avgGap >= 1.8f * r && avgGap <= 2.9f * r) {
                    result.add(VerticalCluster((sumX / count).toFloat(), ys))
                }
            }
            i = j + 1
        }
        return result.sortedBy { it.centerX }
    }

    // ── ICP refinement ──

    private class Candidate(
        val transform: Affine,
        /** Final 1.1 * radius assignment (-1 = unmatched). */
        val match: IntArray,
        /** Which matched assignments are trusted as real bubble centers. */
        val trusted: BooleanArray,
        /** Number of trusted matches (used for acceptance and `matchedCount`). */
        val matchedCount: Int,
        /** Matched bubbles whose residual is within 0.9 * radius (tight inliers). */
        val tightMatched: Int,
        val medianResidual: Float,
        val meanResidual: Float
    )

    private class QuickEval(
        val hypothesis: Hypothesis,
        val matched: Int,
        val median: Float,
        val mean: Float
    )

    /**
     * Iterative closest point refinement for one hypothesis. Returns null when
     * fewer than [MIN_PAIRS_TO_FIT] pairs remain.
     */
    private fun refineIcp(expected: List<Pt>, detected: List<Pt>, start: Affine, r: Float): Candidate? {
        var t = start
        var fittedOnce = false

        for (iter in 0 until MAX_ITERATIONS) {
            val gate = ICP_GATES[iter] * r
            val match = assignNearest(expected, detected, t, gate)
            if (match.count { it >= 0 } < MIN_PAIRS_TO_FIT) break

            var fitted = fitAffine(expected, detected, match) ?: break
            fittedOnce = true

            // Outlier trimming: pairs whose residual under the fitted transform is
            // far beyond the median (or clearly off-bubble) are excluded and the
            // transform is refit on the inliers.
            val residuals = FloatArray(expected.size) { Float.MAX_VALUE }
            for (i in expected.indices) {
                val j = match[i]
                if (j >= 0) residuals[i] = distance(fitted.map(expected[i]), detected[j])
            }
            val inlierResiduals = ArrayList<Float>(expected.size)
            for (i in expected.indices) if (match[i] >= 0) inlierResiduals.add(residuals[i])
            val med = median(inlierResiduals.toFloatArray())
            val trimThreshold = max(2.5f * med, 0.6f * r)
            val inlierMatch = IntArray(expected.size) { i ->
                val j = match[i]
                if (j >= 0 && residuals[i] <= trimThreshold) j else -1
            }
            if (inlierMatch.count { it >= 0 } >= MIN_PAIRS_TO_FIT) {
                fitAffine(expected, detected, inlierMatch)?.let { fitted = it }
            }
            t = fitted
        }

        if (!fittedOnce) return null

        // Final assignment at the acceptance gate.
        val finalMatch = assignNearest(expected, detected, t, MATCH_GATE_RATIO * r)
        val residuals = FloatArray(expected.size) { Float.MAX_VALUE }
        val rawResiduals = ArrayList<Float>(expected.size)
        for (i in expected.indices) {
            val j = finalMatch[i]
            if (j >= 0) {
                val d = distance(t.map(expected[i]), detected[j])
                residuals[i] = d
                rawResiduals.add(d)
            }
        }
        if (rawResiduals.size < MIN_PAIRS_TO_FIT) return null
        val med = median(rawResiduals.toFloatArray())

        // Trusted centers: close to the affine prediction. Isolated noise
        // candidates far from the prediction are not trusted; they are later
        // replaced by the fallback position.
        val trustGate = max(CENTER_TRUST_RATIO * r, 2.5f * med)
        val trusted = BooleanArray(expected.size)
        var trustedCount = 0
        var tightCount = 0
        for (i in expected.indices) {
            if (finalMatch[i] < 0) continue
            val d = residuals[i]
            if (d <= trustGate) {
                trusted[i] = true
                trustedCount++
            }
            if (d <= TIGHT_GATE_RATIO * r) tightCount++
        }
        if (trustedCount < MIN_PAIRS_TO_FIT) return null

        var sum = 0.0
        for (d in rawResiduals) sum += d
        return Candidate(
            transform = t,
            match = finalMatch,
            trusted = trusted,
            matchedCount = trustedCount,
            tightMatched = tightCount,
            medianResidual = med,
            meanResidual = (sum / rawResiduals.size).toFloat()
        )
    }

    /** Greedy one-to-one nearest assignment within [gate]; tie-break deterministic. */
    private fun assignNearest(expected: List<Pt>, detected: List<Pt>, t: Affine, gate: Float): IntArray {
        val result = IntArray(expected.size) { -1 }
        val gate2 = gate * gate
        val cands = ArrayList<PairCand>()
        for (i in expected.indices) {
            val p = t.map(expected[i])
            for (j in detected.indices) {
                val dx = detected[j].x - p.x
                val dy = detected[j].y - p.y
                val d2 = dx * dx + dy * dy
                if (d2 <= gate2) cands.add(PairCand(i, j, d2))
            }
        }
        cands.sortWith(compareBy<PairCand> { it.dist2 }.thenBy { it.ei }.thenBy { it.di })
        val used = BooleanArray(detected.size)
        for (c in cands) {
            if (result[c.ei] < 0 && !used[c.di]) {
                result[c.ei] = c.di
                used[c.di] = true
            }
        }
        return result
    }

    private class PairCand(val ei: Int, val di: Int, val dist2: Float)

    /** Least-squares fit of x' = ax*x + bx and y' = ay*y + by over matched pairs. */
    private fun fitAffine(expected: List<Pt>, detected: List<Pt>, match: IntArray): Affine? {
        var n = 0
        var sumEx = 0.0
        var sumEx2 = 0.0
        var sumDx = 0.0
        var sumExDx = 0.0
        var sumEy = 0.0
        var sumEy2 = 0.0
        var sumDy = 0.0
        var sumEyDy = 0.0
        for (i in expected.indices) {
            val j = match[i]
            if (j < 0) continue
            val e = expected[i]
            val d = detected[j]
            n++
            sumEx += e.x
            sumEx2 += e.x.toDouble() * e.x
            sumDx += d.x
            sumExDx += e.x.toDouble() * d.x
            sumEy += e.y
            sumEy2 += e.y.toDouble() * e.y
            sumDy += d.y
            sumEyDy += e.y.toDouble() * d.y
        }
        if (n < MIN_PAIRS_TO_FIT) return null

        val meanEx = sumEx / n
        val meanDx = sumDx / n
        val meanEy = sumEy / n
        val meanDy = sumDy / n
        val varEx = sumEx2 / n - meanEx * meanEx
        val varEy = sumEy2 / n - meanEy * meanEy
        val covX = sumExDx / n - meanEx * meanDx
        val covY = sumEyDy / n - meanEy * meanDy

        // If one axis has no spread in the template (e.g. a single physical row),
        // keep that axis' scale at 1 and only fit the offset around the mean.
        val ax = if (varEx > 1e-4) (covX / varEx) else 1.0
        val ay = if (varEy > 1e-4) (covY / varEy) else 1.0
        val bx = meanDx - ax * meanEx
        val by = meanDy - ay * meanEy

        if (!ax.isFinite() || !bx.isFinite() || !ay.isFinite() || !by.isFinite()) return null
        if (ax <= 0.05 || ax > 10.0 || ay <= 0.05 || ay > 10.0) return null
        return Affine(ax.toFloat(), bx.toFloat(), ay.toFloat(), by.toFloat())
    }

    private class ResidualStats(val count: Int, val tightCount: Int, val median: Float, val mean: Float)

    private fun residualStats(
        expected: List<Pt>,
        detected: List<Pt>,
        t: Affine,
        match: IntArray,
        tightGate: Float = Float.MAX_VALUE
    ): ResidualStats {
        val residuals = ArrayList<Float>()
        var sum = 0.0
        var tight = 0
        for (i in expected.indices) {
            val j = match[i]
            if (j < 0) continue
            val d = distance(t.map(expected[i]), detected[j])
            residuals.add(d)
            sum += d
            if (d <= tightGate) tight++
        }
        if (residuals.isEmpty()) return ResidualStats(0, 0, Float.NaN, Float.NaN)
        return ResidualStats(
            residuals.size, tight,
            median(residuals.toFloatArray()),
            (sum / residuals.size).toFloat()
        )
    }

    private fun distance(a: Pt, b: Pt): Float {
        val dx = a.x - b.x
        val dy = a.y - b.y
        return sqrt(dx * dx + dy * dy)
    }

    // ── Small numeric helpers ──

    private fun median(values: FloatArray): Float {
        if (values.isEmpty()) return Float.NaN
        val sorted = values.sortedArray()
        val mid = sorted.size / 2
        return if (sorted.size % 2 == 1) sorted[mid] else (sorted[mid - 1] + sorted[mid]) / 2f
    }

    /** Linear interpolation quantile; [values] need not be sorted. */
    private fun quantile(values: List<Float>, q: Float): Float {
        if (values.isEmpty()) return 0f
        val sorted = values.sorted()
        if (sorted.size == 1) return sorted[0]
        val pos = (sorted.size - 1) * q.coerceIn(0f, 1f)
        val lo = pos.toInt()
        val hi = min(lo + 1, sorted.size - 1)
        val frac = pos - lo
        return sorted[lo] * (1f - frac) + sorted[hi] * frac
    }

    /** Least-squares 1D fit: detected = a * expected + b. Needs >= 2 pairs with spread. */
    private fun fitAxis(pairs: List<Pair<Float, Float>>): Pair<Float, Float>? {
        if (pairs.size < 2) return null
        var n = 0
        var sumE = 0.0
        var sumE2 = 0.0
        var sumD = 0.0
        var sumED = 0.0
        for ((e, d) in pairs) {
            n++
            sumE += e
            sumE2 += e.toDouble() * e
            sumD += d
            sumED += e.toDouble() * d
        }
        val meanE = sumE / n
        val meanD = sumD / n
        val varE = sumE2 / n - meanE * meanE
        if (varE < 1e-4) return null
        val a = (sumED / n - meanE * meanD) / varE
        if (!a.isFinite() || a <= 0.1 || a > 5.0) return null
        val b = meanD - a * meanE
        if (!b.isFinite()) return null
        return a.toFloat() to b.toFloat()
    }

    /** [fitAxis] with one outlier-trimming refit pass. */
    private fun fitAxisWithTrim(pairs: List<Pair<Float, Float>>, r: Float): Pair<Float, Float>? {
        var fit = fitAxis(pairs) ?: return null
        val residuals = FloatArray(pairs.size) { i ->
            val (e, d) = pairs[i]
            abs(fit.first * e + fit.second - d)
        }
        val med = median(residuals)
        val threshold = max(2.5f * med, 0.5f * r)
        val inliers = ArrayList<Pair<Float, Float>>(pairs.size)
        for (i in pairs.indices) if (residuals[i] <= threshold) inliers.add(pairs[i])
        if (inliers.size >= 2) {
            fitAxis(inliers)?.let { fit = it }
        }
        return fit
    }
}
