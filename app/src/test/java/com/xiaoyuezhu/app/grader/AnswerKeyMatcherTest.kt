package com.xiaoyuezhu.app.grader

import com.xiaoyuezhu.app.domain.model.AnswerItemJson
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AnswerKeyMatcherTest {

    private fun a(q: Int, vararg opts: String) = AnswerItemJson(q, opts.toList())

    @Test
    fun identicalKeys_noMismatch_orderAndDuplicatesIgnored() {
        val preset = listOf(a(0, "A", "C"), a(1, "B"), a(2, "D"))
        val detected = listOf(a(2, "D"), a(0, "C", "A", "A"), a(1, "B"))
        assertTrue(AnswerKeyMatcher.mismatches(preset, detected, 3).isEmpty())
    }

    @Test
    fun reportsMismatchesInIndexOrder_withPresetAndDetected() {
        val preset = listOf(a(0, "A"), a(1, "B"), a(2, "A", "C"), a(3, "D"))
        val detected = listOf(a(0, "A"), a(1, "C"), a(2, "A"), a(3, "A", "B"))
        val mismatches = AnswerKeyMatcher.mismatches(preset, detected, 4)
        assertEquals(listOf(1, 2, 3), mismatches.map { it.questionIndex })
        assertEquals(listOf("B"), mismatches[0].preset)
        assertEquals(listOf("C"), mismatches[0].detected)
        assertEquals(listOf("A", "C"), mismatches[1].preset)
        assertEquals(listOf("A"), mismatches[1].detected)
        assertEquals(listOf("D"), mismatches[2].preset)
        assertEquals(listOf("A", "B"), mismatches[2].detected)
    }

    @Test
    fun missingDetectedOrPresetEntry_countsAsEmpty() {
        val preset = listOf(a(0, "A"), a(1, "B"))
        val detected = listOf(a(1, "B"))
        val mismatches = AnswerKeyMatcher.mismatches(preset, detected, 2)
        assertEquals(1, mismatches.size)
        assertEquals(0, mismatches[0].questionIndex)
        assertEquals(listOf("A"), mismatches[0].preset)
        assertTrue(mismatches[0].detected.isEmpty())
    }

    @Test
    fun blankDetectedMismatchesNonBlankPreset() {
        val preset = listOf(a(0, "A"), a(1, "B"))
        val detected = listOf(a(0, "A"), a(1))
        val mismatches = AnswerKeyMatcher.mismatches(preset, detected, 2)
        assertEquals(listOf(1), mismatches.map { it.questionIndex })
        assertEquals(listOf("B"), mismatches[0].preset)
        assertTrue(mismatches[0].detected.isEmpty())
    }

    @Test
    fun outOfRangeAndDuplicateEntries_areHandledSafely() {
        val preset = listOf(a(-1, "A"), a(0, "A"), a(0, "B"), a(9, "C"))
        val detected = listOf(a(0, "A", "B"), a(99, "D"))
        assertTrue(AnswerKeyMatcher.mismatches(preset, detected, 3).isEmpty())
        // questionCount 0 -> no mismatches.
        assertTrue(AnswerKeyMatcher.mismatches(preset, detected, 0).isEmpty())
    }
}
