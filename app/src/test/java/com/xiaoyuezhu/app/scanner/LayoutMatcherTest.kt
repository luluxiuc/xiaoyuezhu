package com.xiaoyuezhu.app.scanner

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayoutMatcherTest {

    private fun grid(): List<Pt> {
        val out = ArrayList<Pt>()
        for (row in 0 until 5) {
            for (col in 0 until 6) {
                // ID-like left block + two answer grids; spacing 70/72 like the real layout.
                if (col < 2) out += Pt(60f + col * 80f, 90f + row * 70f)
                else out += Pt(300f + (col - 2) * 72f, 110f + row * 110f)
            }
        }
        return out
    }

    @Test
    fun recoversScaledOffsetLayout_andReportsGoodResidual() {
        val expected = grid()
        val detected = expected.map { Pt(it.x * 0.88f + 40f, it.y * 0.82f + 25f) }
            .filterIndexed { index, _ -> index % 9 != 0 } // drop ~11%
            .toMutableList()
        // title/noise outliers
        detected += listOf(Pt(420f, 30f), Pt(470f, 35f), Pt(530f, 28f), Pt(610f, 33f))

        val outcome = LayoutMatcher.matchDetailed(expected, detected, 30f)
        assertNotNull(outcome.result)
        val result = outcome.result!!
        assertEquals(expected.size, result.centers.size)
        assertTrue("matched=${result.matchedCount}/${expected.size}", result.matchedCount >= expected.size * 2 / 3)
        assertTrue("median=${result.medianResidual}", result.medianResidual <= 8f)
        // Transform should be near the simulated scale/offset.
        assertEquals(0.88f, result.transform.ax, 0.05f)
        assertEquals(0.82f, result.transform.ay, 0.05f)
        assertEquals(40f, result.transform.bx, 6f)
        assertEquals(25f, result.transform.by, 6f)
    }

    @Test
    fun unmatchedBubbles_fallBackToFittedPosition() {
        val expected = grid()
        val detected = expected.map { Pt(it.x * 0.9f + 20f, it.y * 0.9f + 15f) }.toMutableList()
        // Remove everything near two expected bubbles so they cannot match.
        val removed = expected[3]
        detected.removeAll { kotlin.math.abs(it.x - (removed.x * 0.9f + 20f)) < 12f && kotlin.math.abs(it.y - (removed.y * 0.9f + 15f)) < 12f }
        val outcome = LayoutMatcher.matchDetailed(expected, detected, 30f)
        assertNotNull(outcome.result)
        val centers = outcome.result!!.centers
        assertEquals(expected.size, centers.size)
        val fallback = centers[3]
        assertEquals(removed.x * 0.9f + 20f, fallback.x, 12f)
        assertEquals(removed.y * 0.9f + 15f, fallback.y, 12f)
    }

    @Test
    fun emptyOrUnrelatedDetected_fails() {
        val expected = grid()
        assertNull(LayoutMatcher.matchDetailed(expected, emptyList(), 30f).result)
        val unrelated = (0 until 30).map { Pt(900f + it * 7f, 700f + it * 11f) }
        assertNull(LayoutMatcher.matchDetailed(expected, unrelated, 30f).result)
    }

    @Test
    fun fittedBubbleRadiusTracksContentScale() {
        val scaled = LayoutMatcher.fittedBubbleRadius(30f, Affine(0.88f, 40f, 0.82f, 25f))
        assertEquals(25.5f, scaled, 0.1f)
    }
}
