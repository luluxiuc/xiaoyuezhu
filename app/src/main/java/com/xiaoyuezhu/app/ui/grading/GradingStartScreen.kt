package com.xiaoyuezhu.app.ui.grading

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoyuezhu.app.ui.components.AppCard
import com.xiaoyuezhu.app.ui.components.AppTopBar
import com.xiaoyuezhu.app.ui.components.BadgeTone
import com.xiaoyuezhu.app.ui.components.BannerTone
import com.xiaoyuezhu.app.ui.components.EmptyState
import com.xiaoyuezhu.app.ui.components.IconBadge
import com.xiaoyuezhu.app.ui.components.InfoBanner
import com.xiaoyuezhu.app.ui.components.LoadingState
import com.xiaoyuezhu.app.ui.components.PrimaryButton
import com.xiaoyuezhu.app.ui.components.SectionHeader
import com.xiaoyuezhu.app.ui.components.SelectableCard
import com.xiaoyuezhu.app.ui.components.StatusBadge
import com.xiaoyuezhu.app.ui.home.formatDateText
import com.xiaoyuezhu.app.ui.home.formatScoreText
import com.xiaoyuezhu.app.ui.theme.AppBackground
import com.xiaoyuezhu.app.ui.theme.AppBorder
import com.xiaoyuezhu.app.ui.theme.AppInk
import com.xiaoyuezhu.app.ui.theme.AppInkMuted
import com.xiaoyuezhu.app.ui.theme.AppInkSecondary
import com.xiaoyuezhu.app.ui.theme.AppSuccess
import com.xiaoyuezhu.app.ui.theme.AppSurface
import com.xiaoyuezhu.app.ui.theme.BrandBlue

/**
 * 开始批改页（底部导航“批改”）。
 * 只做三件事：选班级 → 选已校准的答题卡 → 开始实时批改。
 * 班级的新建 / 删除 / 学生管理都在首页“班级”Tab 与班级详情中完成，这里不重复 CRUD。
 */
@Composable
fun GradingStartScreen(
    onStartGrading: (classId: String, paperId: String) -> Unit,
    onNavigateToHome: () -> Unit,
    onNavigateToClassDetail: (String) -> Unit = {},
    viewModel: GradingStartViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()

    Scaffold(
        containerColor = AppBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = "开始批改",
                subtitle = "选择班级与已校准的答题卡，开始实时批改"
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            when {
                uiState.isLoading -> {
                    LoadingState(
                        text = "正在加载班级与答题卡…",
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }

                uiState.classes.isEmpty() -> {
                    GradingEmptyContent(
                        icon = Icons.Rounded.School,
                        title = "还没有班级",
                        subtitle = "请先回到首页，在「班级」中新建班级并导入学生名单，再回来开始实时批改。",
                        actionText = "去首页创建班级",
                        onAction = onNavigateToHome,
                        errorMessage = uiState.errorMessage
                    )
                }

                uiState.calibratedPaperCount == 0 -> {
                    GradingEmptyContent(
                        icon = Icons.Rounded.Tune,
                        title = "还没有已校准的答题卡",
                        subtitle = if (uiState.papers.isEmpty()) {
                            "请先回到首页新建答题卡并导出打印，再用标准卷完成校准后，即可开始实时批改。"
                        } else {
                            "首页有 ${uiState.papers.size} 份答题卡尚未校准。答题卡必须先完成校准，才能用于实时批改。"
                        },
                        actionText = "去首页校准答题卡",
                        onAction = onNavigateToHome,
                        errorMessage = uiState.errorMessage
                    )
                }

                else -> {
                    GradingStartContent(
                        uiState = uiState,
                        onSelectClass = viewModel::selectClass,
                        onSelectPaper = viewModel::selectPaper,
                        onNavigateToHome = onNavigateToHome,
                        onNavigateToClassDetail = onNavigateToClassDetail,
                        onStartGrading = onStartGrading
                    )
                }
            }
        }
    }
}

// ── 实时批改说明卡 ────────────────────────────────────────────────────────

@Composable
private fun RealtimeIntroCard(modifier: Modifier = Modifier) {
    AppCard(
        modifier = modifier.fillMaxWidth(),
        containerColor = AppSurface,
        borderColor = AppBorder,
        contentPadding = PaddingValues(16.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            IconBadge(
                icon = Icons.Rounded.AutoAwesome,
                tint = BrandBlue,
                background = BrandBlue.copy(alpha = 0.10f),
                size = 42.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "实时自动识别，无需按快门",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppInk
                )
                Spacer(Modifier.height(5.dp))
                Text(
                    "将答题卡平放在桌面并对准扫描框，系统会持续识别学号与填涂，稳定后自动判分并保存，不需要逐张拍照。",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkSecondary,
                    lineHeight = 19.sp
                )
                Spacer(Modifier.height(11.dp))
                IntroSteps()
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun IntroSteps() {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        IntroStep("1", "选班级")
        IntroStep("2", "选已校准答题卡")
        IntroStep("3", "对准自动识别")
    }
}

@Composable
private fun IntroStep(number: String, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(BrandBlue),
            contentAlignment = Alignment.Center
        ) {
            Text(
                number,
                color = Color.White,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
        Text(
            text,
            style = MaterialTheme.typography.labelSmall,
            color = AppInkSecondary,
            fontWeight = FontWeight.SemiBold
        )
    }
}

// ── 空状态（无班级 / 无已校准答题卡） ────────────────────────────────────

@Composable
private fun GradingEmptyContent(
    icon: ImageVector,
    title: String,
    subtitle: String,
    actionText: String,
    onAction: () -> Unit,
    errorMessage: String?
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        RealtimeIntroCard()
        if (errorMessage != null) {
            InfoBanner(text = errorMessage, tone = BannerTone.Danger)
        }
        EmptyState(
            icon = icon,
            title = title,
            subtitle = subtitle,
            action = {
                PrimaryButton(
                    text = actionText,
                    onClick = onAction,
                    icon = Icons.Rounded.Home,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        )
    }
}

// ── 主内容：选班级 + 选答题卡 + 底部开始栏 ────────────────────────────────

@Composable
private fun GradingStartContent(
    uiState: GradingStartUiState,
    onSelectClass: (String) -> Unit,
    onSelectPaper: (String) -> Unit,
    onNavigateToHome: () -> Unit,
    onNavigateToClassDetail: (String) -> Unit,
    onStartGrading: (classId: String, paperId: String) -> Unit
) {
    val selectedClass = uiState.selectedClass
    val selectedPaper = uiState.selectedPaper
    val errorMessage = uiState.errorMessage
    val uncalibratedCount = uiState.uncalibratedPaperCount

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item(key = "grading_intro") {
                RealtimeIntroCard()
            }

            if (errorMessage != null) {
                item(key = "grading_error") {
                    InfoBanner(text = errorMessage, tone = BannerTone.Danger)
                }
            }

            item(key = "grading_class_header") {
                SectionHeader(
                    title = "选择班级",
                    subtitle = "共 ${uiState.classes.size} 个班级 · 点击卡片切换",
                    modifier = Modifier.padding(top = 8.dp),
                    trailing = {
                        if (selectedClass != null) {
                            TextButton(
                                onClick = { onNavigateToClassDetail(selectedClass.id) },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    "班级详情",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = BrandBlue
                                )
                                Icon(
                                    Icons.Rounded.ChevronRight,
                                    contentDescription = null,
                                    tint = BrandBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                )
            }

            items(uiState.classes, key = { "grading_class_${it.id}" }) { cls ->
                SelectableCard(
                    title = cls.name,
                    subtitle = "已有 ${cls.examCount} 场考试 · 创建于 ${formatDateText(cls.createdAt)}",
                    selected = cls.id == uiState.selectedClassId,
                    onClick = { onSelectClass(cls.id) },
                    icon = Icons.Rounded.School
                )
            }

            item(key = "grading_paper_header") {
                SectionHeader(
                    title = "选择答题卡",
                    subtitle = "仅已校准的答题卡可用于实时批改",
                    modifier = Modifier.padding(top = 8.dp),
                    trailing = {
                        if (uncalibratedCount > 0) {
                            TextButton(
                                onClick = onNavigateToHome,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    "去首页校准",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = BrandBlue
                                )
                                Icon(
                                    Icons.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = BrandBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                )
            }

            items(uiState.papers, key = { "grading_paper_${it.id}" }) { paper ->
                val calibrated = paper.isCalibrated
                SelectableCard(
                    title = paper.title.ifBlank { "未命名答题卡" },
                    subtitle = paperSubtitle(paper),
                    selected = paper.id == uiState.selectedPaperId,
                    enabled = calibrated,
                    onClick = { onSelectPaper(paper.id) },
                    icon = Icons.Rounded.Description,
                    badge = {
                        if (calibrated) {
                            StatusBadge(text = "已校准", tone = BadgeTone.Success)
                        } else {
                            StatusBadge(
                                text = "需先校准",
                                tone = BadgeTone.Warning,
                                icon = Icons.Rounded.WarningAmber
                            )
                        }
                    }
                )
            }

            if (uncalibratedCount > 0) {
                item(key = "grading_uncalibrated_hint") {
                    Column(modifier = Modifier.padding(top = 4.dp)) {
                        InfoBanner(
                            text = "有 $uncalibratedCount 份答题卡尚未校准，校准后才能用于实时批改。",
                            tone = BannerTone.Warning
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            TextButton(
                                onClick = onNavigateToHome,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    "去首页校准答题卡",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = BrandBlue
                                )
                                Spacer(Modifier.width(4.dp))
                                Icon(
                                    Icons.Rounded.ArrowForward,
                                    contentDescription = null,
                                    tint = BrandBlue,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        StartGradingBar(
            selectedClass = selectedClass,
            selectedPaper = selectedPaper,
            canStart = uiState.canStart,
            onStart = {
                val cls = selectedClass
                val paper = selectedPaper
                if (cls != null && paper != null && paper.isCalibrated) {
                    onStartGrading(cls.id, paper.id)
                }
            }
        )
    }
}

private fun paperSubtitle(paper: GradingPaperItem): String {
    val parts = mutableListOf<String>()
    if (paper.questionCount > 0) parts += "共 ${paper.questionCount} 题"
    parts += "总分 ${formatScoreText(paper.totalScore)} 分"
    if (paper.multiSelectCount > 0) parts += "含 ${paper.multiSelectCount} 道多选"
    return parts.joinToString(" · ")
}

// ── 底部开始批改栏 ────────────────────────────────────────────────────────

@Composable
private fun StartGradingBar(
    selectedClass: GradingClassItem?,
    selectedPaper: GradingPaperItem?,
    canStart: Boolean,
    onStart: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = AppSurface,
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            if (selectedClass != null && selectedPaper != null) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = AppSuccess,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        "${selectedClass.name} · ${selectedPaper.title.ifBlank { "未命名答题卡" }}",
                        style = MaterialTheme.typography.labelLarge,
                        color = AppInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "已有 ${selectedClass.examCount} 场考试",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkMuted
                    )
                }
            } else {
                Text(
                    "请选择班级和已校准的答题卡",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted
                )
            }
            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                text = "开始实时批改",
                onClick = onStart,
                enabled = canStart,
                icon = Icons.Rounded.CameraAlt,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
