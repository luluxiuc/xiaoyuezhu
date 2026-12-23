package com.xiaoyuezhu.app.ui.exam

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Assessment
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoyuezhu.app.domain.analytics.ExamStats
import com.xiaoyuezhu.app.domain.analytics.QuestionMissStat
import com.xiaoyuezhu.app.domain.analytics.ScoreBucket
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
import com.xiaoyuezhu.app.ui.components.SecondaryButton
import com.xiaoyuezhu.app.ui.components.SectionHeader
import com.xiaoyuezhu.app.ui.components.StatusBadge
import com.xiaoyuezhu.app.ui.components.progressPercent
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
import com.xiaoyuezhu.app.ui.theme.BrandBlue
import com.xiaoyuezhu.app.ui.theme.BrandTeal
import com.xiaoyuezhu.app.ui.theme.AccentAmber
import kotlinx.coroutines.delay
import java.io.File
import java.text.DecimalFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 成绩分析页：
 * - 顶栏：答题卡标题（副标题：班级 · 日期）+ 导出 CSV；
 * - 概览：平均分/及格率/最高/最低/已批人数 + 分数分布 5 段柱状 + 易错题 Top5（未全对 = 半对 + 错误）；
 * - 成绩列表：按得分降序（并列按学号），展开看正确/半对/错误/未答与逐题圆点；
 * - 空状态、旧数据回退提示与“成绩按批改时快照”说明。
 */
@Composable
fun ExamDetailScreen(
    examId: String,
    onNavigateBack: () -> Unit,
    viewModel: ExamViewModel = hiltViewModel()
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    var expandedKey by rememberSaveable { mutableStateOf<String?>(null) }

    LaunchedEffect(examId) { viewModel.loadExam(examId) }

    val exportCsvPath = state.exportCsvPath
    val exportError = state.exportError

    // 导出成功后通过 FileProvider 分享 CSV，并清空一次性路径。
    LaunchedEffect(exportCsvPath) {
        val path = exportCsvPath ?: return@LaunchedEffect
        try {
            val file = File(path)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/csv"
                putExtra(Intent.EXTRA_STREAM, uri)
                putExtra(Intent.EXTRA_SUBJECT, "成绩单")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            context.startActivity(Intent.createChooser(send, "导出成绩 CSV"))
        } catch (e: Exception) {
            viewModel.onExportFailed("无法打开分享：${e.message ?: "请检查系统分享服务"}")
        } finally {
            viewModel.clearExport()
        }
    }

    // 导出/分享失败提示自动消失，也可点击关闭。
    LaunchedEffect(exportError) {
        if (exportError != null) {
            delay(5000)
            viewModel.clearExportError()
        }
    }

    val title = state.exam?.paperTitle?.takeIf { it.isNotBlank() } ?: "成绩分析"
    val subtitle = state.exam?.let { exam ->
        listOf(state.className, formatExamDate(exam.createdAt))
            .filter { it.isNotBlank() }
            .joinToString(" · ")
    }
    val canExport = state.grades.isNotEmpty() && !state.isExporting

    Scaffold(
        containerColor = AppBackground,
        topBar = {
            AppTopBar(
                title = title,
                subtitle = subtitle,
                onBack = onNavigateBack,
                actions = {
                    IconButton(
                        onClick = { viewModel.exportCsv() },
                        enabled = canExport
                    ) {
                        if (state.isExporting) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = BrandBlue
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Rounded.FileDownload,
                                contentDescription = "导出成绩 CSV",
                                tint = if (canExport) AppInkSecondary else AppInkMuted,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                    }
                }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            val loadError = state.errorMessage
            when {
                state.isLoading && state.grades.isEmpty() -> {
                    LoadingState(
                        text = "正在加载成绩…",
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                state.exam == null && loadError != null -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        EmptyState(
                            icon = Icons.Rounded.ErrorOutline,
                            title = "无法加载考试成绩",
                            subtitle = loadError
                        )
                        PrimaryButton(
                            text = "重新加载",
                            onClick = { viewModel.loadExam(examId) },
                            icon = Icons.Rounded.Refresh,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(Modifier.height(10.dp))
                        SecondaryButton(
                            text = "返回上一页",
                            onClick = onNavigateBack,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                else -> {
                    ExamDetailContent(
                        state = state,
                        expandedKey = expandedKey,
                        onToggleExpand = { key -> expandedKey = if (expandedKey == key) null else key },
                        onExportErrorDismiss = { viewModel.clearExportError() }
                    )
                }
            }
        }
    }
}

@Composable
private fun ExamDetailContent(
    state: ExamDetailUiState,
    expandedKey: String?,
    onToggleExpand: (String) -> Unit,
    onExportErrorDismiss: () -> Unit
) {
    val exportError = state.exportError
    val loadError = state.errorMessage
    val maxTotal = state.grades.maxOfOrNull { it.grade.totalScore } ?: 0.0
    val missingDetailCount = state.grades.count { it.questionResults.isEmpty() }
    val hasAnyDetails = missingDetailCount < state.grades.size

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (exportError != null) {
            item(key = "export-error") {
                InfoBanner(
                    text = exportError,
                    tone = BannerTone.Danger,
                    modifier = Modifier.clickable { onExportErrorDismiss() }
                )
            }
        }
        if (loadError != null) {
            item(key = "load-error") {
                InfoBanner(text = loadError, tone = BannerTone.Danger)
            }
        }

        if (state.grades.isEmpty()) {
            item(key = "empty") {
                AppCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    EmptyState(
                        icon = Icons.Rounded.Assessment,
                        title = "还没有成绩",
                        subtitle = "完成答题卡实时批改后，成绩统计与成绩名单会显示在这里。"
                    )
                }
            }
        } else {
            item(key = "summary") {
                ScoreSummaryCard(
                    stats = state.stats,
                    totalStudents = state.exam?.totalStudents ?: 0,
                    maxTotal = maxTotal
                )
            }
            item(key = "most-missed") {
                MostMissedCard(
                    questions = state.stats.mostMissedQuestions,
                    gradedCount = state.stats.gradedCount,
                    hasAnyDetails = hasAnyDetails
                )
            }
            item(key = "list-header") {
                SectionHeader(
                    title = "成绩列表",
                    subtitle = "共 ${state.grades.size} 人 · 按得分从高到低，同分按学号",
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            itemsIndexed(
                items = state.grades,
                key = { index, item -> rowKey(item, index) }
            ) { index, item ->
                val key = rowKey(item, index)
                GradeRowCard(
                    rank = index + 1,
                    item = item,
                    expanded = expandedKey == key,
                    onToggle = { onToggleExpand(key) }
                )
            }
        }

        item(key = "footer-note") {
            Column(modifier = Modifier.fillMaxWidth().padding(top = 2.dp)) {
                if (state.legacyFallbackCount > 0) {
                    InfoBanner(
                        text = "有 ${state.legacyFallbackCount} 条旧成绩缺少逐题快照，逐题圆点已按当前答题卡答案回退计算；分数与计数仍为原成绩记录。",
                        tone = BannerTone.Warning
                    )
                    Spacer(Modifier.height(8.dp))
                }
                if (missingDetailCount > 0) {
                    InfoBanner(
                        text = "有 $missingDetailCount 条成绩暂无逐题明细，易错题统计仅基于已有明细。",
                        tone = BannerTone.Warning
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 2.dp),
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
                        text = "成绩按批改时快照，不随答题卡后续修改变化。",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkMuted,
                        lineHeight = 17.sp
                    )
                }
            }
        }
    }
}

// ── 成绩概览 ────────────────────────────────────────────────────────────

@Composable
private fun ScoreSummaryCard(
    stats: ExamStats,
    totalStudents: Int,
    maxTotal: Double,
    modifier: Modifier = Modifier
) {
    AppCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "成绩概览",
                style = MaterialTheme.typography.titleMedium,
                color = AppInk,
                modifier = Modifier.weight(1f)
            )
            val badgeText = if (totalStudents > 0) {
                "共 $totalStudents 人"
            } else {
                "已批 ${stats.gradedCount} 人"
            }
            StatusBadge(text = badgeText, tone = BadgeTone.Info)
        }

        Spacer(Modifier.height(16.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("平均分", style = MaterialTheme.typography.bodySmall, color = AppInkMuted)
                Spacer(Modifier.height(2.dp))
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = formatScore(stats.averageScore),
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Bold,
                        color = BrandBlue,
                        maxLines = 1
                    )
                    Text(
                        text = "分",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkMuted,
                        modifier = Modifier.padding(start = 3.dp, bottom = 5.dp)
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                Text("及格率", style = MaterialTheme.typography.bodySmall, color = AppInkMuted)
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${progressPercent(stats.passRate)}%",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = passRateColor(stats.passRate),
                    maxLines = 1
                )
            }
        }

        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = AppBorder)
        Spacer(Modifier.height(12.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SummaryMetric("最高分", formatScore(stats.highestScore), Modifier.weight(1f))
            MetricDivider()
            SummaryMetric("最低分", formatScore(stats.lowestScore), Modifier.weight(1f))
            MetricDivider()
            SummaryMetric("已批人数", "${stats.gradedCount}", Modifier.weight(1f))
        }

        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = AppBorder)
        Spacer(Modifier.height(14.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "分数分布",
                style = MaterialTheme.typography.titleSmall,
                color = AppInk,
                modifier = Modifier.weight(1f)
            )
            if (maxTotal > 0) {
                Text(
                    text = "按满分 ${formatScore(maxTotal)} 分划分",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        if (stats.distribution.isEmpty()) {
            Text(
                text = "暂无分数分布数据",
                style = MaterialTheme.typography.bodySmall,
                color = AppInkMuted
            )
        } else {
            ScoreDistributionChart(buckets = stats.distribution)
        }
    }
}

@Composable
private fun SummaryMetric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = AppInk,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(label, style = MaterialTheme.typography.bodySmall, color = AppInkMuted)
    }
}

@Composable
private fun MetricDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(28.dp)
            .background(AppBorder)
    )
}

@Composable
private fun ScoreDistributionChart(
    buckets: List<ScoreBucket>,
    modifier: Modifier = Modifier
) {
    val maxCount = buckets.maxOfOrNull { it.count } ?: 0
    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(116.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        buckets.forEach { bucket ->
            val fraction = if (maxCount > 0) bucket.count.toFloat() / maxCount else 0f
            val barHeight = if (bucket.count > 0) {
                (68.dp * fraction).coerceAtLeast(10.dp)
            } else {
                4.dp
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Bottom
            ) {
                Text(
                    text = "${bucket.count}",
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (bucket.count > 0) AppInk else AppInkMuted,
                    maxLines = 1
                )
                Spacer(Modifier.height(4.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(barHeight)
                        .clip(
                            RoundedCornerShape(
                                topStart = 7.dp,
                                topEnd = 7.dp,
                                bottomStart = 2.dp,
                                bottomEnd = 2.dp
                            )
                        )
                        .background(if (bucket.count > 0) BrandBlue else AppBorder)
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = bucket.label,
                    style = MaterialTheme.typography.labelSmall,
                    color = AppInkSecondary,
                    maxLines = 1,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

// ── 易错题 ──────────────────────────────────────────────────────────────

@Composable
private fun MostMissedCard(
    questions: List<QuestionMissStat>,
    gradedCount: Int,
    hasAnyDetails: Boolean,
    modifier: Modifier = Modifier
) {
    AppCard(
        modifier = modifier.fillMaxWidth(),
        contentPadding = PaddingValues(18.dp)
    ) {
        SectionHeader(
            title = "易错题",
            subtitle = "未全对人数（半对 + 错误）· 已批 $gradedCount 人"
        )
        Spacer(Modifier.height(14.dp))
        if (questions.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = if (hasAnyDetails) Icons.Rounded.CheckCircle else Icons.Rounded.Info,
                    contentDescription = null,
                    tint = if (hasAnyDetails) AppSuccess else AppInkMuted,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = if (hasAnyDetails) {
                        "本次考试没有未全对题目，继续保持！"
                    } else {
                        "暂无逐题明细，无法统计易错题。"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkSecondary
                )
            }
        } else {
            questions.forEachIndexed { index, stat ->
                if (index > 0) Spacer(Modifier.height(12.dp))
                MostMissedRow(rank = index + 1, stat = stat)
            }
        }
    }
}

@Composable
private fun MostMissedRow(rank: Int, stat: QuestionMissStat) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(26.dp)
                .clip(CircleShape)
                .background(AppWarningSoft),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "$rank",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = AppWarning
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "第${stat.questionIndex + 1}题",
                    style = MaterialTheme.typography.titleSmall,
                    color = AppInk,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = "${stat.missedCount}/${stat.totalAnswers} 人未全对",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkSecondary
                )
            }
            Spacer(Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(AppSurfaceMuted)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(stat.missRate.toFloat().coerceIn(0f, 1f))
                        .height(8.dp)
                        .clip(RoundedCornerShape(50))
                        .background(Brush.horizontalGradient(listOf(AppWarning, AppDanger)))
                )
            }
        }
    }
}

// ── 成绩列表行 ──────────────────────────────────────────────────────────

@Composable
private fun GradeRowCard(
    rank: Int,
    item: GradeWithDetails,
    expanded: Boolean,
    onToggle: () -> Unit,
    modifier: Modifier = Modifier
) {
    val grade = item.grade
    val ratio = if (grade.totalScore > 0) {
        (grade.score / grade.totalScore).coerceIn(0.0, 1.0)
    } else {
        0.0
    }
    val scoreColor = when {
        grade.totalScore <= 0 -> AppInk
        ratio >= 0.9 -> AppSuccess
        ratio >= 0.6 -> BrandBlue
        else -> AppDanger
    }
    val badge: Pair<String, BadgeTone>? = when {
        grade.partialCount > 0 -> "半对 ${grade.partialCount}" to BadgeTone.Warning
        grade.wrongCount > 0 -> "错 ${grade.wrongCount}" to BadgeTone.Danger
        grade.totalScore > 0 && grade.blankCount == 0 -> "全对" to BadgeTone.Success
        else -> null
    }

    AppCard(
        modifier = modifier.fillMaxWidth(),
        onClick = onToggle,
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RankBadge(rank = rank)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.studentName,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = AppInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "学号 ${grade.studentId}",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkMuted
                    )
                    badge?.let { (text, tone) ->
                        StatusBadge(text = text, tone = tone)
                    }
                }
            }
            Spacer(Modifier.width(8.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = formatScore(grade.score),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = scoreColor,
                    maxLines = 1
                )
                Text(
                    text = "/${formatScore(grade.totalScore)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    modifier = Modifier.padding(start = 2.dp, bottom = 3.dp)
                )
            }
            Spacer(Modifier.width(2.dp))
            Icon(
                imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                contentDescription = if (expanded) "收起" else "展开",
                tint = AppInkMuted,
                modifier = Modifier.size(22.dp)
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                Spacer(Modifier.height(12.dp))
                HorizontalDivider(color = AppBorder)
                Spacer(Modifier.height(12.dp))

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
                    CountTile("正确", grade.correctCount, correctColor, correctBg, Modifier.weight(1f))
                    CountTile("半对", grade.partialCount, partialColor, partialBg, Modifier.weight(1f))
                    CountTile("错误", grade.wrongCount, wrongColor, wrongBg, Modifier.weight(1f))
                    CountTile("未答", grade.blankCount, blankColor, blankBg, Modifier.weight(1f))
                }

                Spacer(Modifier.height(14.dp))

                if (item.questionResults.isEmpty()) {
                    InfoBanner(
                        text = "该成绩暂无逐题明细（旧数据且未找到当前答题卡答案）",
                        tone = BannerTone.Warning
                    )
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "逐题情况",
                            style = MaterialTheme.typography.titleSmall,
                            color = AppInk,
                            modifier = Modifier.weight(1f)
                        )
                        QuestionLegend()
                    }
                    Spacer(Modifier.height(10.dp))
                    QuestionStatusChips(questions = item.questionResults)
                }
            }
        }
    }
}

@Composable
private fun RankBadge(rank: Int, modifier: Modifier = Modifier) {
    val (background, foreground) = when (rank) {
        1 -> AccentAmber.copy(alpha = 0.18f) to Color(0xFFB45309)
        2 -> BrandBlue.copy(alpha = 0.12f) to BrandBlue
        3 -> BrandTeal.copy(alpha = 0.14f) to BrandTeal
        else -> AppSurfaceMuted to AppInkSecondary
    }
    Box(
        modifier = modifier
            .size(30.dp)
            .clip(CircleShape)
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "$rank",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.Bold,
            color = foreground,
            maxLines = 1
        )
    }
}

@Composable
private fun CountTile(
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

// ── 小工具 ──────────────────────────────────────────────────────────────

private val scoreFormat = DecimalFormat("0.#")

private fun formatScore(value: Double): String = scoreFormat.format(value)

private fun formatExamDate(timestamp: Long): String =
    SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date(timestamp))

private fun passRateColor(rate: Double): Color = when {
    rate >= 0.8 -> AppSuccess
    rate >= 0.6 -> BrandBlue
    else -> AppWarning
}

private fun rowKey(item: GradeWithDetails, index: Int): String =
    item.grade.id.ifBlank { "grade-${item.grade.studentId}-$index" }
