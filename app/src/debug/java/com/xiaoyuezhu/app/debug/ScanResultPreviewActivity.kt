package com.xiaoyuezhu.app.debug

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.xiaoyuezhu.app.ui.scan.ScanResultScreen
import com.xiaoyuezhu.app.ui.theme.XiaoyuezhuTheme
import dagger.hilt.android.AndroidEntryPoint

/** Debug-only host to render ScanResultScreen without running the camera. */
@AndroidEntryPoint
class ScanResultPreviewActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val examId = intent.getStringExtra("examId") ?: ""
        val studentId = intent.getStringExtra("studentId") ?: "01"
        setContent {
            XiaoyuezhuTheme {
                ScanResultScreen(
                    examId = examId,
                    studentId = studentId,
                    onContinueScan = { _, _ -> finish() },
                    onViewExam = { _ -> finish() },
                    onNavigateHome = { finish() }
                )
            }
        }
    }
}
