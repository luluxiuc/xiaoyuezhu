package com.xiaoyuezhu.app.debug

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Bundle
import android.util.Log
import android.widget.TextView
import com.xiaoyuezhu.app.domain.model.AnswerItemJson
import com.xiaoyuezhu.app.domain.model.GradedQuestion
import com.xiaoyuezhu.app.domain.model.MasterTemplate
import com.xiaoyuezhu.app.domain.model.StudentAnswerJson
import com.xiaoyuezhu.app.domain.model.TemplateJson
import com.xiaoyuezhu.app.engine.CanvasDrawer
import com.xiaoyuezhu.app.engine.LayoutEngine
import com.xiaoyuezhu.app.engine.LayoutResult
import com.xiaoyuezhu.app.engine.PaperSpec
import com.xiaoyuezhu.app.grader.GradeEngine
import com.xiaoyuezhu.app.scanner.CalibrationProcessor
import com.xiaoyuezhu.app.scanner.ScanFrameResult
import com.xiaoyuezhu.app.scanner.ScanProcessor
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.imgproc.Imgproc

/**
 * Debug-only end-to-end calibration + scan regression harness.
 *
 * It renders the real answer sheet via CanvasDrawer, fills teacher/student
 * bubbles, simulates a printed sheet that sits inset/scaled inside the warped
 * camera image (the PageFinder paper-edge case), then runs the real
 * CalibrationProcessor + ScanProcessor + GradeEngine. Nothing here ships in
 * release builds.
 */
class ScannerSelfTestActivity : Activity() {

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }
    private val lines = mutableListOf<String>()
    private var failures = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val tv = TextView(this).apply {
            textSize = 13f
            setPadding(32, 48, 32, 32)
            setTextIsSelectable(true)
            setBackgroundColor(Color.WHITE)
            setTextColor(Color.BLACK)
        }
        setContentView(tv)
        Thread {
            try {
                runAll()
            } catch (t: Throwable) {
                failures++
                add("FATAL: ${t.javaClass.simpleName}: ${t.message}")
                Log.e(TAG, "FATAL", t)
            }
            add("RESULT: ${if (failures == 0) "ALL PASS" else "$failures FAILURE(S)"}")
            runOnUiThread { tv.text = lines.joinToString("\n") }
            lines.forEach { Log.i(TAG, it) }
        }.start()
    }

    private fun add(line: String) {
        lines += line
        Log.i(TAG, line)
    }

    private fun check(cond: Boolean, name: String, detail: String = "") {
        if (!cond) failures++
        add("${if (cond) "PASS" else "FAIL"} $name${if (detail.isNotBlank()) " — $detail" else ""}")
    }

    private data class Scenario(
        val name: String,
        val optionCounts: List<Int>,
        val key: List<List<String>>,
        val student: List<List<String>>,
        val studentId: String,
        val margins: Margins
    )

    private data class Margins(val left: Int, val top: Int, val width: Int, val height: Int)

    private fun runAll() {
        val multiKey = List(20) { q ->
            when (q) {
                3 -> listOf("A", "C")
                10 -> listOf("B", "D")
                else -> listOf(listOf("A", "B", "C", "D")[q % 4])
            }
        }
        val multiStudent = List(20) { q ->
            when (q) {
                0 -> listOf("A")
                1 -> listOf("A")            // wrong (key B)
                2 -> emptyList()            // blank
                3 -> listOf("A")            // partial (key A,C)
                4 -> listOf("A", "B")       // overfill single (key D) -> wrong
                5 -> listOf("A")
                6 -> listOf("B")
                7 -> listOf("C")
                8 -> listOf("D")
                9 -> listOf("A")
                10 -> listOf("B")           // partial (key B,D)
                11 -> listOf("C")
                12 -> listOf("A")
                13 -> listOf("B")
                14 -> listOf("C")
                15 -> listOf("D")
                16 -> listOf("A")
                17 -> listOf("B")
                18 -> listOf("C")
                19 -> listOf("D")
                else -> emptyList()
            }
        }
        val key20 = multiKey.map { it.sorted() }
        runScenario(
            Scenario(
                name = "20q-all-4opts-multi",
                optionCounts = List(20) { 4 },
                key = key20,
                student = multiStudent,
                studentId = "07",
                margins = Margins(left = 70, top = 45, width = 1060, height = 770)
            )
        )

        val key10 = listOf(
            listOf("A"), listOf("B"), listOf("A"), listOf("B"), listOf("A"),
            listOf("B"), listOf("A"), listOf("B"), listOf("A"), listOf("B")
        )
        val student10 = listOf(
            listOf("A"),        // correct
            listOf("A"),        // wrong (key B)
            emptyList(),        // blank
            listOf("B"), listOf("A"), listOf("B"), listOf("A"), listOf("B"), listOf("A"), listOf("B")
        )
        runScenario(
            Scenario(
                name = "10q-all-2opts-trailing-single-row",
                optionCounts = List(10) { 2 },
                key = key10,
                student = student10,
                studentId = "07",
                margins = Margins(left = 105, top = 60, width = 990, height = 680)
            )
        )

        val mixedCounts = listOf(8, 4, 2, 2, 4, 8, 2, 4, 2, 2, 4, 8)
        val mixedKey = listOf(
            listOf("A"), listOf("B"), listOf("A"), listOf("B"), listOf("C"), listOf("D"),
            listOf("A"), listOf("B"), listOf("A"), listOf("B"), listOf("C"), listOf("D")
        )
        val mixedStudent = mixedKey.mapIndexed { q, k ->
            when (q) {
                1 -> listOf("A")   // wrong (key B)
                2 -> emptyList()   // blank
                else -> k
            }
        }
        runScenario(
            Scenario(
                name = "12q-mixed-options-8-4-2",
                optionCounts = mixedCounts,
                key = mixedKey,
                student = mixedStudent,
                studentId = "07",
                margins = Margins(left = 85, top = 48, width = 1030, height = 700)
            )
        )
    }

    private fun runScenario(sc: Scenario) {
        add("── scenario: ${sc.name} ──")
        try {
            val spec = PaperSpec(
                title = "自测卷",
                questionCount = sc.optionCounts.size,
                optionCounts = sc.optionCounts,
                questionScores = List(sc.optionCounts.size) { 100.0 / sc.optionCounts.size }
            )
            val layout = LayoutEngine().calculate(spec)
            val (base, template) = CanvasDrawer().draw(layout, spec)
            val keyJson = json.encodeToString(
                sc.key.mapIndexed { i, opts -> AnswerItemJson(i, opts.sorted()) }
            )
            checkTemplate(template, sc)

            val teacherBase = base.copy(Bitmap.Config.ARGB_8888, true)
            fillSheet(teacherBase, layout, spec, teacherId = "00", answers = sc.key)
            val (teacherGray, warpW, warpH) = simulatePrintedSheet(teacherBase, template, sc.margins)

            val cal = try {
                CalibrationProcessor.calibrate(teacherGray, template, warpW, warpH)
            } catch (e: Throwable) {
                check(false, "calibration", "${e.javaClass.simpleName}: ${e.message}")
                teacherGray.release()
                return
            }
            teacherGray.release()
            add("calib: ${cal.master.questions.size}题, idCols=${cal.master.idColumns.size}, 匹配=${cal.matchedBubbles}/${cal.totalBubbles}, warp=${warpW}x${warpH}")
            check(cal.master.questions.size == sc.optionCounts.size, "calibration question count", "${cal.master.questions.size}/${sc.optionCounts.size}")
            check(cal.master.idColumns.size == 2, "calibration id columns", "${cal.master.idColumns.size}/2")
            cal.master.idColumns.forEachIndexed { i, col ->
                check(col.circles.size == 10, "id column $i has 10 circles", "${col.circles.size}")
            }
            cal.master.questions.forEachIndexed { qi, q ->
                check(q.options.size == sc.optionCounts[qi], "q${qi + 1} option count", "${q.options.size}/${sc.optionCounts[qi]}")
            }
            val detectedKey = cal.correctAnswers.associate { it.questionIndex to it.selectedOptions.map { o -> o.trim() }.sorted() }
            val keyMatches = (0 until sc.optionCounts.size).all { qi ->
                (detectedKey[qi].orEmpty()) == sc.key[qi].sorted()
            }
            if (!keyMatches) {
                for (qi in 0 until sc.optionCounts.size) {
                    val exp = sc.key[qi].sorted()
                    val got = detectedKey[qi].orEmpty()
                    if (exp != got) add("  key mismatch q${qi + 1}: expected=$exp detected=$got")
                }
            }
            check(keyMatches, "calibration detected key == preset key")

            val masterJson = json.encodeToString(cal.master)
            val master = json.decodeFromString<MasterTemplate>(masterJson)
            check(master.questionThresholds.size == sc.optionCounts.size, "per-question thresholds", "${master.questionThresholds.size}")

            val studentBase = base.copy(Bitmap.Config.ARGB_8888, true)
            fillSheet(studentBase, layout, spec, teacherId = sc.studentId, answers = sc.student)
            val (studentGray, sw, sh) = simulatePrintedSheet(studentBase, template, sc.margins)
            val scan = ScanProcessor().apply {
                setScanMode(template, master)
            }
            val result = scan.scanWarpedForTest(studentGray)
            studentGray.release()
            when (result) {
                is ScanFrameResult.Success -> {
                    val answer = json.decodeFromString<StudentAnswerJson>(result.studentAnswerJson)
                    add("scan: id=${result.studentId}, answered=${answer.answers.count { it.selectedOptions.isNotEmpty() }}/${answer.answers.size}")
                    check(result.studentId == sc.studentId, "student id", "${result.studentId}/${sc.studentId}")
                    val answerMap = answer.answers.associate { it.questionIndex to it.selectedOptions.sorted() }
                    val answersMatch = (0 until sc.optionCounts.size).all { qi ->
                        answerMap[qi].orEmpty() == sc.student[qi].sorted()
                    }
                    if (!answersMatch) {
                        for (qi in 0 until sc.optionCounts.size) {
                            val exp = sc.student[qi].sorted()
                            val got = answerMap[qi].orEmpty()
                            if (exp != got) add("  answer mismatch q${qi + 1}: expected=$exp got=$got")
                        }
                    }
                    check(answersMatch, "scan answers == filled answers")

                    val grading = GradeEngine.grade(
                        correctAnswerJson = keyJson,
                        studentAnswerJson = result.studentAnswerJson,
                        totalScore = spec.totalScore,
                        questionScores = spec.questionScores
                    )
                    if (grading == null) {
                        check(false, "grade result", "null")
                    } else {
                        add("grade: score=${grading.score}/${spec.totalScore}, full=${grading.correctCount}, partial=${grading.partialCount}, wrong=${grading.wrongCount}, blank=${grading.blankCount}")
                        val expected = computeExpectedGrading(sc.key, sc.student, spec.questionScores, spec.totalScore)
                        check(kotlin.math.abs(grading.score - expected.score) < 0.001, "grade score", "${grading.score}/${expected.score}")
                        check(
                            grading.correctCount == expected.full && grading.partialCount == expected.partial &&
                                grading.wrongCount == expected.wrong && grading.blankCount == expected.blank,
                            "grade counts",
                            "got ${grading.correctCount}/${grading.partialCount}/${grading.wrongCount}/${grading.blankCount} expected ${expected.full}/${expected.partial}/${expected.wrong}/${expected.blank}"
                        )
                        check(grading.details.size == sc.optionCounts.size, "grade detail count", "${grading.details.size}")
                        check(grading.details.all { it.index in 0 until sc.optionCounts.size }, "grade detail indices")
                        check(grading.details.map { it.earnedScore }.sum() == grading.score, "details sum == score")
                    }
                }
                is ScanFrameResult.Error -> check(false, "scan", result.message)
                else -> check(false, "scan", "unexpected result $result")
            }
            base.recycle()
            teacherBase.recycle()
            studentBase.recycle()
            check(sw == warpW && sh == warpH, "warp dimensions consistent", "${sw}x${sh} vs ${warpW}x${warpH}")
        } catch (t: Throwable) {
            failures++
            add("FAIL scenario ${sc.name}: ${t.javaClass.simpleName}: ${t.message}")
            Log.e(TAG, "scenario failed", t)
        }
    }

    private data class ExpectedGrade(val score: Double, val full: Int, val partial: Int, val wrong: Int, val blank: Int)

    private fun computeExpectedGrading(
        key: List<List<String>>,
        student: List<List<String>>,
        scores: List<Double>,
        total: Double
    ): ExpectedGrade {
        var score = 0.0
        var full = 0
        var partial = 0
        var wrong = 0
        var blank = 0
        val perQ = if (scores.size == key.size) scores else List(key.size) { total / key.size }
        for (qi in key.indices) {
            val correct = key[qi].toSet()
            val selected = student[qi].toSet()
            val max = perQ[qi]
            when {
                selected.isEmpty() -> blank++
                selected == correct -> { full++; score += max }
                selected.all { it in correct } && selected.any { it in correct } -> { partial++; score += max / 2.0 }
                else -> wrong++
            }
        }
        return ExpectedGrade(score, full, partial, wrong, blank)
    }

    private fun checkTemplate(template: TemplateJson, sc: Scenario) {
        check(template.questionCount == sc.optionCounts.size, "template question count", "${template.questionCount}/${sc.optionCounts.size}")
        check(template.optionCounts == sc.optionCounts, "template option counts")
        check(template.studentIdDigits == 2, "template id digits", "${template.studentIdDigits}")
        check(template.canvasWidth == 1800 && template.canvasHeight > 0, "template canvas", "${template.canvasWidth}x${template.canvasHeight}")
    }

    private fun fillSheet(
        bitmap: Bitmap,
        layout: LayoutResult,
        spec: PaperSpec,
        teacherId: String,
        answers: List<List<String>>
    ) {
        val canvas = Canvas(bitmap)
        val paint = Paint().apply {
            color = Color.BLACK
            style = Paint.Style.FILL
            isAntiAlias = true
        }
        // ID bubbles: columns are consecutive chunks of 10 (column 0 digits 0..9, column 1 digits 0..9).
        val idRow = layout.rows.firstOrNull { it.isIdRow } ?: error("no ID row")
        val columns = idRow.bubbles.chunked(10)
        for ((colIdx, digitChar) in teacherId.padStart(spec.studentIdDigits, '0').take(spec.studentIdDigits).withIndex()) {
            val digit = digitChar.digitToIntOrNull() ?: continue
            columns.getOrNull(colIdx)?.firstOrNull { it.label == digit.toString() }?.let { b ->
                canvas.drawCircle(b.cx, b.cy, LayoutEngine.CIRCLE_R * 0.80f, paint)
            }
        }
        // Answer bubbles.
        val questionBubbles = questionBubbles(layout, spec)
        for (qi in answers.indices) {
            val labels = answers[qi]
            val bubbles = questionBubbles.getOrNull(qi) ?: continue
            for (label in labels) {
                bubbles.firstOrNull { it.label == label }?.let { b ->
                    canvas.drawCircle(b.cx, b.cy, LayoutEngine.CIRCLE_R * 0.80f, paint)
                }
            }
        }
    }

    private fun questionBubbles(layout: LayoutResult, spec: PaperSpec): List<List<com.xiaoyuezhu.app.engine.BubblePos>> {
        val out = ArrayList<List<com.xiaoyuezhu.app.engine.BubblePos>>(spec.questionCount)
        repeat(spec.questionCount) { out.add(emptyList()) }
        for (row in layout.rows) {
            if (row.isIdRow) continue
            var idx = 0
            for (qi in row.questionIndices) {
                val oc = spec.optionCounts.getOrElse(qi) { 4 }
                if (idx + oc <= row.bubbles.size) {
                    out[qi] = row.bubbles.subList(idx, idx + oc)
                }
                idx += oc
            }
        }
        return out
    }

    /**
     * Simulate the camera's warped image when PageFinder picked the paper edge:
     * the printed content (with its own border) sits inset inside the warp and
     * may be scaled slightly non-uniformly.
     */
    private fun simulatePrintedSheet(
        base: Bitmap,
        template: TemplateJson,
        margins: Margins
    ): Triple<Mat, Int, Int> {
        val warpW = 1200
        val warpH = (warpW.toDouble() * template.canvasHeight / template.canvasWidth).toInt().coerceAtLeast(100)
        val out = Bitmap.createBitmap(warpW, warpH, Bitmap.Config.ARGB_8888)
        val c = Canvas(out)
        c.drawColor(Color.WHITE)
        val paint = Paint().apply {
            isFilterBitmap = true
            isAntiAlias = true
        }
        val dst = RectF(
            margins.left.toFloat(),
            margins.top.toFloat(),
            (margins.left + margins.width).toFloat(),
            (margins.top + margins.height).toFloat()
        )
        c.drawBitmap(base, null, dst, paint)
        val rgba = Mat()
        Utils.bitmapToMat(out, rgba)
        val gray = Mat()
        Imgproc.cvtColor(rgba, gray, Imgproc.COLOR_RGBA2GRAY)
        rgba.release()
        out.recycle()
        return Triple(gray, warpW, warpH)
    }

    companion object {
        private const val TAG = "ScannerSelfTest"
    }
}
