package com.xiaoyuezhu.app.grader

import com.xiaoyuezhu.app.domain.model.AnswerItemJson

/**
 * One question where the preset answer key (answer card editor) and the answers
 * detected on the calibration sheet disagree.
 */
data class AnswerMismatch(
    val questionIndex: Int,
    /** Preset selected options for this question; empty when the key has no entry. */
    val preset: List<String>,
    /** Detected selected options on the calibration sheet; empty when none were read. */
    val detected: List<String>
)

/**
 * Pure comparison between the preset answer key and the answers detected on the
 * calibration sheet (contract §2.3).
 *
 * - Questions are compared by index `0 until questionCount`; missing entries on
 *   either side count as empty.
 * - Selection is compared as a SET: option order and duplicates are ignored.
 * - Only mismatches are returned, in ascending question index order.
 * - Indices outside `0 until questionCount` are ignored.
 *
 * No Android/OpenCV dependencies.
 */
object AnswerKeyMatcher {

    /**
     * @param preset preset answers from `paper.correctAnswerJson`
     * @param detected answers detected on the calibration sheet
     * @param questionCount number of questions in the template
     * @return mismatching questions ordered by index
     */
    fun mismatches(
        preset: List<AnswerItemJson>,
        detected: List<AnswerItemJson>,
        questionCount: Int
    ): List<AnswerMismatch> {
        if (questionCount <= 0) return emptyList()

        // Merge duplicate entries for the same question index (union of selected
        // options) and keep first-seen option order for display.
        val presetByIndex = LinkedHashMap<Int, LinkedHashSet<String>>()
        for (item in preset) {
            if (item.questionIndex < 0 || item.questionIndex >= questionCount) continue
            presetByIndex.getOrPut(item.questionIndex) { LinkedHashSet() }
                .addAll(item.selectedOptions)
        }
        val detectedByIndex = LinkedHashMap<Int, LinkedHashSet<String>>()
        for (item in detected) {
            if (item.questionIndex < 0 || item.questionIndex >= questionCount) continue
            detectedByIndex.getOrPut(item.questionIndex) { LinkedHashSet() }
                .addAll(item.selectedOptions)
        }

        val mismatches = ArrayList<AnswerMismatch>()
        for (qi in 0 until questionCount) {
            val presetSet: Set<String> = presetByIndex[qi] ?: emptySet()
            val detectedSet: Set<String> = detectedByIndex[qi] ?: emptySet()
            if (presetSet != detectedSet) {
                mismatches.add(
                    AnswerMismatch(
                        questionIndex = qi,
                        preset = presetSet.toList(),
                        detected = detectedSet.toList()
                    )
                )
            }
        }
        return mismatches
    }
}
