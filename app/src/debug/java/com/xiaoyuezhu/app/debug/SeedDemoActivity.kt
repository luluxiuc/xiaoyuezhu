package com.xiaoyuezhu.app.debug

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import com.xiaoyuezhu.app.MainActivity
import com.xiaoyuezhu.app.data.repository.ClassRepositoryImpl
import com.xiaoyuezhu.app.data.repository.GradeRepositoryImpl
import com.xiaoyuezhu.app.data.repository.PaperRepositoryImpl
import com.xiaoyuezhu.app.domain.model.AnswerItemJson
import com.xiaoyuezhu.app.domain.model.CirclePos
import com.xiaoyuezhu.app.domain.model.Class
import com.xiaoyuezhu.app.domain.repository.GradeSubmission
import com.xiaoyuezhu.app.domain.model.IdColumn
import com.xiaoyuezhu.app.domain.model.MasterTemplate
import com.xiaoyuezhu.app.domain.model.Paper
import com.xiaoyuezhu.app.domain.model.QuestionMaster
import com.xiaoyuezhu.app.domain.model.Student
import com.xiaoyuezhu.app.engine.BubblePos
import com.xiaoyuezhu.app.engine.CanvasDrawer
import com.xiaoyuezhu.app.engine.LayoutEngine
import com.xiaoyuezhu.app.engine.PaperSpec
import com.xiaoyuezhu.app.grader.GradeEngine
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import javax.inject.Inject

/**
 * Debug-only seeder: creates a calibrated paper, a class with 4 students and
 * one completed exam with snapshot details so the analytics / result / grade
 * screens can be exercised on an emulator without a printer or camera.
 */
@AndroidEntryPoint
class SeedDemoActivity : ComponentActivity() {

    @Inject lateinit var paperRepository: PaperRepositoryImpl
    @Inject lateinit var classRepository: ClassRepositoryImpl
    @Inject lateinit var gradeRepository: GradeRepositoryImpl

    private val json = Json { ignoreUnknownKeys = true; prettyPrint = false }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Thread {
            try {
                seed()
            } catch (t: Throwable) {
                Log.e(TAG, "SEED FAILED", t)
            }
            runOnUiThread {
                startActivity(Intent(this, MainActivity::class.java))
                finish()
            }
        }.start()
    }

    private fun seed() = runBlocking {
        val spec = PaperSpec(
            title = "期末数学模拟卷",
            questionCount = 10,
            optionCounts = List(10) { 4 },
            questionScores = List(10) { 10.0 }
        )
        val layout = LayoutEngine().calculate(spec)
        val (base, template) = CanvasDrawer().draw(layout, spec)
        val imageFile = File(filesDir, "papers/demo_${System.currentTimeMillis()}.png")
        imageFile.parentFile?.mkdirs()
        FileOutputStream(imageFile).use { base.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val optionLabels = listOf("A", "B", "C", "D")
        val key: List<List<String>> = List(10) { q ->
            when (q) {
                2 -> listOf("A", "C") // multi-select
                else -> listOf(optionLabels[q % 4])
            }
        }
        val correctAnswerJson = json.encodeToString(
            key.mapIndexed { i, opts -> AnswerItemJson(i, opts.sorted()) }
        )
        val master = buildMaster(layout, spec, key, template)
        val paper = Paper(
            id = "demo-paper-${System.currentTimeMillis()}",
            title = spec.title,
            correctAnswerJson = correctAnswerJson,
            templateJson = json.encodeToString(template),
            masterJson = json.encodeToString(master),
            imagePath = imageFile.absolutePath
        )
        paperRepository.savePaper(paper)

        val cls = Class(name = "高一(3)班")
        classRepository.saveClass(cls)
        val students = listOf(
            Student("01", "张三", cls.id),
            Student("02", "李四", cls.id),
            Student("03", "王五", cls.id),
            Student("04", "赵六", cls.id)
        )
        classRepository.addStudents(cls.id, students)

        // Designed outcomes: 01 excellent; 02 partial; 03 mid; 04 weak.
        val answerPatterns: Map<String, List<List<String>>> = mapOf(
            "01" to List(10) { q ->
                when (q) {
                    2 -> listOf("A", "C")
                    7 -> listOf("B") // wrong (key C)
                    else -> key[q]
                }
            },
            "02" to List(10) { q ->
                when (q) {
                    2 -> listOf("A")       // partial
                    5 -> emptyList()       // blank
                    8 -> listOf("A", "B")  // wrong single overfill (key A? q8 key A)
                    else -> key[q]
                }
            },
            "03" to List(10) { q ->
                when (q) {
                    0 -> emptyList()
                    2 -> listOf("C")       // partial
                    6 -> listOf("D")       // wrong (key B)
                    9 -> listOf("B")       // wrong (key C)
                    else -> key[q]
                }
            },
            "04" to List(10) { q ->
                when (q) {
                    2 -> emptyList()       // blank multi
                    3 -> listOf("A")       // wrong (key D)
                    4 -> listOf("B")       // wrong (key A)
                    5 -> listOf("C")       // wrong (key B)
                    7 -> listOf("A")       // wrong (key C)
                    else -> key[q]
                }
            }
        )

        var examId = ""
        for (student in students) {
            val answerItems = (answerPatterns[student.id] ?: emptyList()).mapIndexed { i, opts ->
                AnswerItemJson(i, opts)
            }
            val studentAnswerJson = json.encodeToString(
                com.xiaoyuezhu.app.domain.model.StudentAnswerJson(student.id, answerItems)
            )
            val grading = GradeEngine.grade(
                correctAnswerJson = correctAnswerJson,
                studentAnswerJson = studentAnswerJson,
                totalScore = spec.totalScore,
                questionScores = spec.questionScores
            ) ?: error("grade failed for ${student.id}")
            val submission = GradeSubmission(
                classId = cls.id,
                paperId = paper.id,
                paperTitle = paper.title,
                studentId = student.id,
                studentName = student.name,
                score = grading.score,
                totalScore = spec.totalScore,
                studentAnswerJson = studentAnswerJson,
                detailsJson = json.encodeToString(grading.details),
                correctCount = grading.correctCount,
                partialCount = grading.partialCount,
                wrongCount = grading.wrongCount,
                blankCount = grading.blankCount
            )
            val result = gradeRepository.saveGrade(submission)
            Log.i(TAG, "SEED grade ${student.id} ${student.name}: $result")
            if (result is com.xiaoyuezhu.app.domain.repository.SaveGradeResult.Success) {
                examId = result.grade.examId
            }
        }
        Log.i(TAG, "SEED OK classId=${cls.id} paperId=${paper.id} examId=$examId")
        File(filesDir, "seed_demo.txt").writeText("classId=${cls.id}\npaperId=${paper.id}\nexamId=$examId\n")
    }

    private fun buildMaster(
        layout: com.xiaoyuezhu.app.engine.LayoutResult,
        spec: PaperSpec,
        key: List<List<String>>,
        template: com.xiaoyuezhu.app.domain.model.TemplateJson
    ): MasterTemplate {
        val warpW = 1200
        val warpH = (warpW.toDouble() * template.canvasHeight / template.canvasWidth).toInt()
        val sx = warpW.toFloat() / template.canvasWidth.toFloat()
        val sy = warpH.toFloat() / template.canvasHeight.toFloat()
        val radius = LayoutEngine.CIRCLE_R * (sx + sy) / 2f
        val idRow = layout.rows.first { it.isIdRow }
        val columns = idRow.bubbles.chunked(10).map { col ->
            IdColumn(col.map { CirclePos(it.cx * sx, it.cy * sy, radius, 0.0) })
        }
        val questionBubbles = questionBubbles(layout, spec)
        val questions = questionBubbles.mapIndexed { qi, bubbles ->
            QuestionMaster(
                index = qi,
                options = bubbles.map { CirclePos(it.cx * sx, it.cy * sy, radius, 0.0) },
                correctOptions = key[qi].mapNotNull { label -> bubbles.indexOfFirst { it.label == label }.takeIf { it >= 0 } }
            )
        }
        return MasterTemplate(
            version = 3,
            canvasWidth = warpW,
            canvasHeight = warpH,
            studentIdDigits = 2,
            idColumns = columns,
            questions = questions,
            optionLabels = listOf("A", "B", "C", "D", "E", "F", "G", "H"),
            globalThreshold = 100.0,
            questionThresholds = List(questions.size) { 100.0 },
            warpWidth = warpW,
            warpHeight = warpH
        )
    }

    private fun questionBubbles(layout: com.xiaoyuezhu.app.engine.LayoutResult, spec: PaperSpec): List<List<BubblePos>> {
        val out = ArrayList<List<BubblePos>>(spec.questionCount)
        repeat(spec.questionCount) { out.add(emptyList()) }
        for (row in layout.rows) {
            if (row.isIdRow) continue
            var idx = 0
            for (qi in row.questionIndices) {
                val oc = spec.optionCounts.getOrElse(qi) { 4 }
                if (idx + oc <= row.bubbles.size) out[qi] = row.bubbles.subList(idx, idx + oc)
                idx += oc
            }
        }
        return out
    }

    companion object {
        private const val TAG = "SeedDemo"
    }
}
