package com.xiaoyuezhu.app.engine

import kotlin.math.abs

/** Role of an expected bubble in the template layout. */
enum class ExpectedBubbleKind { ID, OPTION }

/**
 * One expected bubble position in template (canvas) coordinates, together with
 * its structural mapping back to an ID column/digit or a question/option.
 */
data class ExpectedBubble(
    val x: Float,
    val y: Float,
    val kind: ExpectedBubbleKind,
    val idColumn: Int = -1,
    val idDigit: Int = -1,
    val questionIndex: Int = -1,
    val optionIndex: Int = -1
)

/**
 * Template layout flattened in the canonical calibration order:
 * ID columns first (column by column, digits 0..9 top to bottom), then
 * questions (question order, options left to right).
 *
 * Calibration uses these positions as its prior and locates the real bubbles
 * on the printed sheet by matching them, instead of inferring columns, rows
 * and question boundaries from raw detections.
 */
data class ExpectedLayout(
    val canvasWidth: Int,
    val canvasHeight: Int,
    /** ID columns left to right; each column holds digits 0..9 top to bottom. */
    val idColumns: List<List<ExpectedBubble>>,
    /** Per question, options in option order (A, B, C...). */
    val questions: List<List<ExpectedBubble>>,
    /** ID columns flattened, then questions flattened (same order as [idColumns] + [questions]). */
    val bubbles: List<ExpectedBubble>,
    /** Effective per-question option counts used to build this layout. */
    val optionCounts: List<Int>
) {
    val idBubbleCount: Int get() = idColumns.sumOf { it.size }
    val questionBubbleCount: Int get() = questions.sumOf { it.size }
}

/**
 * Flatten [LayoutEngine]'s row based result into the canonical expected layout
 * (ID columns first, then questions). Pure Kotlin, no OpenCV/Android imports,
 * so it can be unit tested on the JVM.
 */
fun LayoutResult.toExpectedLayout(spec: PaperSpec): ExpectedLayout {
    val effectiveOptionCounts = List(spec.questionCount) { spec.optionCounts.getOrElse(it) { 4 } }

    // ── ID bubbles: group by column x, sort columns left→right, digits top→bottom ──
    val idBubbles = rows.firstOrNull { it.isIdRow }?.bubbles ?: emptyList()
    val idGroups = mutableListOf<MutableList<BubblePos>>()
    for (b in idBubbles) {
        val existing = idGroups.firstOrNull { abs(it.first().cx - b.cx) <= 0.5f }
        if (existing != null) existing.add(b) else idGroups.add(mutableListOf(b))
    }
    val idColumns = idGroups
        .sortedBy { it.first().cx }
        .mapIndexed { colIdx, group ->
            group.sortedBy { it.cy }.mapIndexed { digitIdx, b ->
                ExpectedBubble(
                    x = b.cx,
                    y = b.cy,
                    kind = ExpectedBubbleKind.ID,
                    idColumn = colIdx,
                    idDigit = digitIdx
                )
            }
        }

    // ── Question bubbles: walk answer rows in question order, consuming each
    //    question's option count from that row's bubbles ──
    val questionLists = List(effectiveOptionCounts.size) { mutableListOf<ExpectedBubble>() }
    val answerRows = rows.filter { !it.isIdRow }.sortedBy { it.index }
    for (row in answerRows) {
        var bubbleOffset = 0
        for (qi in row.questionIndices) {
            val oc = effectiveOptionCounts.getOrElse(qi) { 0 }
            if (oc <= 0 || qi !in questionLists.indices) {
                bubbleOffset += oc
                continue
            }
            if (bubbleOffset + oc <= row.bubbles.size) {
                for (oi in 0 until oc) {
                    val b = row.bubbles[bubbleOffset + oi]
                    questionLists[qi].add(
                        ExpectedBubble(
                            x = b.cx,
                            y = b.cy,
                            kind = ExpectedBubbleKind.OPTION,
                            questionIndex = qi,
                            optionIndex = oi
                        )
                    )
                }
            }
            bubbleOffset += oc
        }
    }
    val questions = questionLists.map { it.toList() }
    val bubbles = idColumns.flatten() + questions.flatten()

    return ExpectedLayout(
        canvasWidth = canvasWidth,
        canvasHeight = canvasHeight,
        idColumns = idColumns,
        questions = questions,
        bubbles = bubbles,
        optionCounts = effectiveOptionCounts
    )
}
