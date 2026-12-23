package com.xiaoyuezhu.app.ui.scan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoyuezhu.app.domain.model.Exam
import com.xiaoyuezhu.app.domain.model.Grade
import com.xiaoyuezhu.app.domain.model.GradedQuestion
import com.xiaoyuezhu.app.ui.components.AppCard
import com.xiaoyuezhu.app.ui.components.AppTopBar
import com.xiaoyuezhu.app.ui.components.BadgeTone
import com.xiaoyuezhu.app.ui.components.BannerTone
import com.xiaoyuezhu.app.ui.components.EmptyState
import com.xiaoyuezhu.app.ui.components.InfoBanner
import com.xiaoyuezhu.app.ui.components.LoadingState
import com.xiaoyuezhu.app.ui.components.PrimaryButton
import com.xiaoyuezhu.app.ui.components.QuestionLegend
import com.xiaoyuezhu.app.ui.components.QuestionStatusChips
import com.xiaoyuezhu.app.ui.components.ScoreRing
import com.xiaoyuezhu.app.ui.components.SecondaryButton
import com.xiaoyuezhu.app.ui.components.SectionHeader
import com.xiaoyuezhu.app.ui.components.StatusBadge
import com.xiaoyuezhu.app.ui.theme.AppBackground
import com.xiaoyuezhu.app.ui.theme.AppBorder
import com.xiaoyuezhu.app.ui.theme.AppDanger
import com.xiaoyuezhu.app.ui.theme.AppDangerSoft
import com.xiaoyuezhu.app.ui.theme.AppInk
import com.xiaoyuezhu.app.ui.theme.AppInkMuted
import com.xiaoyuezhu.app.ui.theme.AppInkSecondary
import com.xiaoyuezhu.app.ui.theme.AppSuccess
import com.xiaoyuezhu.app.ui.theme.AppSuccessSoft
import com.xiaoyuezhu.app.ui.theme.AppSurfaceMuted
import com.xiaoyuezhu.app.ui.theme.AppWarning
import com.xiaoyuezhu.app.ui.theme.AppWarningSoft

/**
 * 批改结果页：
 * 成功视觉 + 学生姓名/学号 + 得分环 + “成绩已保存” + 正确/半对/错误/未答 + 逐题圆点；
 * 操作：继续批改（exam.classId / exam.paperId）、查看成绩分析（examId）、返回首页。
 */
@Composable
fun ScanResultScreen(
    examId: String,
    studentId: String,
    onContinueScan: (classId: String, paperId: String) -> Unit,
    onViewExam: (examId: String) -> Unit,
    onNavigateHome: () -> Unit,
    viewModel: ScanResultViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    LaunchedEffect(examId, studentId) { viewModel.load(examId, studentId) }

    val grade = state.grade
    val exam = state.exam
    val error = state.error

    Scaffold(
        containerColor = AppBackground,
        topBar = {
            AppTopBar(
                title = "批改结果",
                subtitle = exam?.paperTitle?.takeIf { it.isNotBlank() }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when {
                state.isLoading -> {
                    LoadingState(
                        text = "正在读取成绩…",
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                error != null -> {
                    ScanResultError(
                        message = error,
                        onRetry = { viewModel.load(examId, studentId) },
                        onNavigateHome = onNavigateHome,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                    )
                }

                grade != null && exam != null -> {
                    ScanResultContent(
                        grade = grade,
                        exam = exam,
                        studentName = state.studentName,
                        questions = state.questions,
                        onContinueScan = onContinueScan,
                        onViewExam = { onViewExam(examId) },
                        onNavigateHome = onNavigateHome
                    )
                }

                else -> {
                    ScanResultError(
                        message = "未找到该学生的成绩记录",
                        onRetry = { viewModel.load(examId, studentId) },
                        onNavigateHome = onNavigateHome,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .fillMaxWidth()
                    )
                }
            }
        }
    }
}

@Composable
private fun ScanResultContent(
    grade: Grade,
    exam: Exam,
    studentName: String,
    questions: List<GradedQuestion>,
    onContinueScan: (classId: String, paperId: String) -> Unit,
    onViewExam: () -> Unit,
    onNavigateHome: () -> Unit
) {
    val canContinue = exam.classId.isNotBlank() && exam.paperId.isNotBlank()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp)
            .padding(top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        ResultHeroCard(grade = grade, studentName = studentName)

        QuestionDetailCard(questions = questions)

        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            PrimaryButton(
                text = "继续批改",
                onClick = { onContinueScan(exam.classId, exam.paperId) },
                enabled = canContinue,
                icon = Icons.Rounded.CameraAlt,
                modifier = Modifier.fillMaxWidth()
            )
            SecondaryButton(
                text = "查看成绩分析",
                onClick = onViewExam,
                icon = Icons.Rounded.BarChart,
                modifier = Modifier.fillMaxWidth()
            )
            TextButton(
                onClick = onNavigateHome,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Home,
                    contentDescription = null,
                    tint = AppInkSecondary,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "返回首页",
                    style = MaterialTheme.typography.labelLarge,
                    color = AppInkSecondary
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 2.dp, vertical = 2.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.Info,
                contentDescription = null,
                tint = AppInkMuted,
                modifier = Modifier
                    .padding(top = 2.dp)
                    .size(14.dp)
            )
            Text(
                text = "成绩已保存为批改时快照，后续修改答题卡答案或分值不会改变本次成绩。",
                style = MaterialTheme.typography.bodySmall,
                color = AppInkMuted,
                lineHeight = 17.sp
            )
        }
    }
}

@Composable
private fun ResultHeroCard(
    grade: Grade,
    studentName: String,
    modifier: Modifier = Modifier
) {
    AppCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 22.dp)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 成功视觉
            Box(
                modifier = Modifier
                    .size(76.dp)
                    .clip(CircleShape)
                    .background(AppSuccessSoft),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = AppSuccess,
                    modifier = Modifier.size(42.dp)
                )
            }
            Spacer(Modifier.height(12.dp))
            Text(
                text = "批改完成",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = AppInk
            )

            Spacer(Modifier.height(14.dp))
            Text(
                text = studentName,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = AppInk,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("学号", style = MaterialTheme.typography.bodySmall, color = AppInkMuted)
                Surface(shape = RoundedCornerShape(6.dp), color = AppSurfaceMuted) {
                    Text(
                        text = grade.studentId,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = AppInkSecondary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(Modifier.height(16.dp))
            Text("本次得分", style = MaterialTheme.typography.bodySmall, color = AppInkMuted)
            Spacer(Modifier.height(6.dp))
            ScoreRing(
                score = grade.score,
                total = grade.totalScore,
                size = 164.dp,
                strokeWidth = 14.dp
            )

            Spacer(Modifier.height(12.dp))
            StatusBadge(
                text = "成绩已保存",
                tone = BadgeTone.Success,
                icon = Icons.Rounded.CheckCircle
            )

            Spacer(Modifier.height(16.dp))
            HorizontalDivider(color = AppBorder)
            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val (correctColor, correctBg) =
                    if (grade.correctCount > 0) (AppSuccess to AppSuccessSoft) else (AppInkMuted to AppSurfaceMuted)
                val (partialColor, partialBg) =
                    if (grade.partialCount > 0) (AppWarning to AppWarningSoft) else (AppInkMuted to AppSurfaceMuted)
                val (wrongColor, wrongBg) =
                    if (grade.wrongCount > 0) (AppDanger to AppDangerSoft) else (AppInkMuted to AppSurfaceMuted)
                val (blankColor, blankBg) =
                    if (grade.blankCount > 0) (AppInkSecondary to AppSurfaceMuted) else (AppInkMuted to AppSurfaceMuted)
                ResultCountTile("正确", grade.correctCount, correctColor, correctBg, Modifier.weight(1f))
                ResultCountTile("半对", grade.partialCount, partialColor, partialBg, Modifier.weight(1f))
                ResultCountTile("错误", grade.wrongCount, wrongColor, wrongBg, Modifier.weight(1f))
                ResultCountTile("未答", grade.blankCount, blankColor, blankBg, Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun QuestionDetailCard(
    questions: List<GradedQuestion>,
    modifier: Modifier = Modifier
) {
    AppCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp)
    ) {
        SectionHeader(
            title = "逐题情况",
            subtitle = if (questions.isNotEmpty()) "共 ${questions.size} 题" else null
        )
        Spacer(Modifier.height(10.dp))
        if (questions.isEmpty()) {
            InfoBanner(
                text = "暂无逐题明细，无法展示每题对错。",
                tone = BannerTone.Warning
            )
        } else {
            QuestionLegend()
            Spacer(Modifier.height(10.dp))
            QuestionStatusChips(questions = questions)
        }
    }
}

@Composable
private fun ResultCountTile(
    label: String,
    count: Int,
    color: Color,
    background: Color,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(background)
            .padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = "$count",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = color,
            maxLines = 1
        )
        Spacer(Modifier.height(1.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = AppInkSecondary
        )
    }
}

@Composable
private fun ScanResultError(
    message: String,
    onRetry: () -> Unit,
    onNavigateHome: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        EmptyState(
            icon = Icons.Rounded.ErrorOutline,
            title = "无法读取批改结果",
            subtitle = message
        )
        PrimaryButton(
            text = "重新加载",
            onClick = onRetry,
            icon = Icons.Rounded.Refresh,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(10.dp))
        SecondaryButton(
            text = "返回首页",
            onClick = onNavigateHome,
            icon = Icons.Rounded.Home,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
