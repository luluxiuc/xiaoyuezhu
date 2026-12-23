package com.xiaoyuezhu.app.scanner

import org.opencv.core.Mat
import org.opencv.core.MatOfPoint
import org.opencv.core.MatOfPoint2f
import org.opencv.core.Point
import org.opencv.core.Size
import org.opencv.imgproc.Imgproc
import timber.log.Timber
import kotlin.math.PI

/**
 * Detects bubble candidate centers on a warped calibration sheet.
 *
 * The detector is deliberately layout-agnostic: it only returns candidate
 * circle centers and never infers ID columns, answer rows or question
 * boundaries. Calibration matches these candidates against the expected
 * template layout (see [LayoutMatcher]).
 *
 * Strategy:
 *  - Canny edges → contours: finds circle outlines, works for empty bubbles.
 *  - Otsu threshold → contours: finds filled bubble interiors.
 *  - Hough circles: fallback when the contour strategies return too few
 *    candidates (e.g. blurry photos, sparse ID circles).
 *  - Merge candidates by proximity and deduplicate.
 */
object BubbleDetector {

    /** Minimum circularity for a contour to be considered a bubble. */
    private const val MIN_CIRCULARITY = 0.55

    /** Without a hint, run Hough when contour strategies find fewer candidates than this. */
    private const val HOUGH_FALLBACK_MIN_CANDIDATES = 40

    private const val MAX_CANDIDATES = 2000
    private const val MIN_RADIUS_SCALE = 0.35f
    private const val MAX_RADIUS_SCALE = 1.9f

    /**
     * Detect all bubble candidate centers on [warped] (grayscale Mat).
     *
     * @param warped grayscale, already perspective-corrected
     * @param expectedRadius nominal bubble radius in warped pixels
     *        (`45 * (scaleX + scaleY) / 2`); used for contour/radius filters
     *        and the Hough fallback range.
     * @param minExpectedCandidates optional expected bubble count hint. When
     *        the contour strategies find fewer than ~60% of it (or fewer than
     *        40 without a hint), Hough circles are used to supplement them.
     *        Defaults to 0, so the 2-argument contract signature still works.
     * @return candidate centers (not ordered; may contain extra noise).
     */
    fun detectCandidates(
        warped: Mat,
        expectedRadius: Float,
        minExpectedCandidates: Int = 0
    ): List<Pt> {
        if (warped.empty()) return emptyList()
        if (warped.cols() <= 0 || warped.rows() <= 0) return emptyList()
        val r = if (expectedRadius.isFinite() && expectedRadius > 1f) expectedRadius else 30f

        val canny = safeDetect("Canny") { detectViaCanny(warped, r) }
        val otsu = safeDetect("Otsu") { detectViaOtsu(warped, r) }
        val contourMerged = mergeCandidates(canny + otsu, r * 0.6f)

        val houghThreshold = maxOf(
            HOUGH_FALLBACK_MIN_CANDIDATES,
            (minExpectedCandidates.coerceAtLeast(0) * 0.6f).toInt()
        )
        var merged = contourMerged
        if (merged.size < houghThreshold) {
            val hough = safeDetect("Hough") { detectViaHough(warped, r) }
            if (hough.isNotEmpty()) {
                val combined = mergeCandidates(hough + merged, r * 0.5f)
                if (combined.size > merged.size) merged = combined
            }
        }

        if (merged.size > MAX_CANDIDATES) merged = merged.take(MAX_CANDIDATES)
        Timber.d(
            "BubbleDetector: Canny=%d Otsu=%d → merged=%d candidates (r=%.1f, hint=%d)",
            canny.size, otsu.size, merged.size, r, minExpectedCandidates
        )
        return merged
    }

    private fun safeDetect(label: String, block: () -> List<Pt>): List<Pt> =
        try {
            block()
        } catch (e: Exception) {
            Timber.w(e, "BubbleDetector: %s 检测失败", label)
            emptyList()
        }

    // ── Detection strategies ──

    private fun detectViaCanny(gray: Mat, radius: Float): List<Pt> {
        val edges = Mat()
        try {
            Imgproc.Canny(gray, edges, 40.0, 120.0)
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(3.0, 3.0))
            try {
                Imgproc.dilate(edges, edges, kernel)
            } finally {
                kernel.release()
            }
            return extractCircleCenters(edges, radius)
        } finally {
            edges.release()
        }
    }

    private fun detectViaOtsu(gray: Mat, radius: Float): List<Pt> {
        val binary = Mat()
        try {
            Imgproc.threshold(
                gray, binary, 0.0, 255.0,
                Imgproc.THRESH_BINARY_INV + Imgproc.THRESH_OTSU
            )
            val kernel = Imgproc.getStructuringElement(Imgproc.MORPH_ELLIPSE, Size(5.0, 5.0))
            try {
                Imgproc.morphologyEx(binary, binary, Imgproc.MORPH_OPEN, kernel)
            } finally {
                kernel.release()
            }
            return extractCircleCenters(binary, radius)
        } finally {
            binary.release()
        }
    }

    private fun detectViaHough(gray: Mat, radius: Float): List<Pt> {
        val blurred = Mat()
        val circles = Mat()
        try {
            Imgproc.GaussianBlur(gray, blurred, Size(9.0, 9.0), 2.0)
            val minR = (radius * 0.5f).toInt().coerceAtLeast(8)
            val maxR = (radius * MAX_RADIUS_SCALE).toInt().coerceAtLeast(minR + 1)
            val minDist = (radius * 1.6f).toDouble().coerceAtLeast(10.0)
            // param2=15: lower accumulator threshold for sensitivity on sparse
            // circles; false positives are tolerated (the matcher is robust to
            // extra candidates).
            Imgproc.HoughCircles(
                blurred, circles, Imgproc.HOUGH_GRADIENT,
                1.0, minDist, 100.0, 15.0, minR, maxR
            )
            val points = ArrayList<Pt>()
            for (i in 0 until circles.cols()) {
                val v = circles.get(0, i) ?: continue
                if (v.size >= 2 && v[0].isFinite() && v[1].isFinite()) {
                    points.add(Pt(v[0].toFloat(), v[1].toFloat()))
                }
            }
            return points
        } finally {
            blurred.release()
            circles.release()
        }
    }

    // ── Shared contour extraction ──

    private fun extractCircleCenters(binary: Mat, radius: Float): List<Pt> {
        val contours = ArrayList<MatOfPoint>()
        val hierarchy = Mat()
        try {
            Imgproc.findContours(
                binary, contours, hierarchy,
                Imgproc.RETR_EXTERNAL, Imgproc.CHAIN_APPROX_SIMPLE
            )
            val minArea = PI * (radius * MIN_RADIUS_SCALE) * (radius * MIN_RADIUS_SCALE)
            val maxArea = PI * (radius * MAX_RADIUS_SCALE) * (radius * MAX_RADIUS_SCALE)
            val minRadius = radius * MIN_RADIUS_SCALE
            val maxRadius = radius * MAX_RADIUS_SCALE
            val centers = ArrayList<Pt>()
            for (cnt in contours) {
                val area = Imgproc.contourArea(cnt)
                if (area < minArea || area > maxArea) continue
                val pts = cnt.toArray()
                if (pts.size < 5) continue
                val pts2f = MatOfPoint2f(*pts)
                try {
                    val peri = Imgproc.arcLength(pts2f, true)
                    if (peri <= 0.0) continue
                    val circularity = 4.0 * PI * area / (peri * peri)
                    if (circularity < MIN_CIRCULARITY) continue
                    val moments = Imgproc.moments(cnt)
                    if (moments.m00 <= 0.0) continue
                    val cx = moments.m10 / moments.m00
                    val cy = moments.m01 / moments.m00
                    // Radius sanity via minEnclosingCircle.
                    val center = Point()
                    val enclosingRadius = FloatArray(1)
                    Imgproc.minEnclosingCircle(pts2f, center, enclosingRadius)
                    if (enclosingRadius[0] < minRadius || enclosingRadius[0] > maxRadius) continue
                    centers.add(Pt(cx.toFloat(), cy.toFloat()))
                } finally {
                    pts2f.release()
                }
            }
            return centers
        } finally {
            for (c in contours) c.release()
            hierarchy.release()
        }
    }

    // ── Merge nearby candidates ──

    private class Cluster(var sumX: Double, var sumY: Double, var count: Int) {
        fun add(p: Pt) {
            sumX += p.x
            sumY += p.y
            count++
        }

        val cx: Double get() = sumX / count
        val cy: Double get() = sumY / count
    }

    /**
     * Greedy proximity clustering (deterministic: candidates sorted by x then y,
     * each joins the nearest existing cluster within [proximity], else starts a
     * new one). Returns the cluster means.
     */
    private fun mergeCandidates(all: List<Pt>, proximity: Float): List<Pt> {
        val sorted = all
            .filter { it.x.isFinite() && it.y.isFinite() }
            .sortedWith(compareBy<Pt> { it.x }.thenBy { it.y })
        if (sorted.isEmpty()) return emptyList()
        val prox2 = proximity.toDouble() * proximity
        val clusters = ArrayList<Cluster>()
        for (p in sorted) {
            var bestIdx = -1
            var bestD2 = prox2
            for (i in clusters.indices) {
                val c = clusters[i]
                val dx = p.x - c.cx
                val dy = p.y - c.cy
                val d2 = dx * dx + dy * dy
                if (d2 <= bestD2) {
                    bestD2 = d2
                    bestIdx = i
                }
            }
            if (bestIdx >= 0) {
                clusters[bestIdx].add(p)
            } else {
                clusters.add(Cluster(p.x.toDouble(), p.y.toDouble(), 1))
            }
        }
        return clusters.map { Pt(it.cx.toFloat(), it.cy.toFloat()) }
    }
}
