package com.xiaoyuezhu.app.ui.camera

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoyuezhu.app.domain.model.Grade
import com.xiaoyuezhu.app.domain.repository.GradeSubmission
import com.xiaoyuezhu.app.grader.AnswerMismatch
import com.xiaoyuezhu.app.ui.components.BannerTone
import com.xiaoyuezhu.app.ui.components.DangerButton
import com.xiaoyuezhu.app.ui.components.InfoBanner
import com.xiaoyuezhu.app.ui.components.PrimaryButton
import com.xiaoyuezhu.app.ui.components.SecondaryButton
import com.xiaoyuezhu.app.ui.components.StatTile
import com.xiaoyuezhu.app.ui.theme.AppBorder
import com.xiaoyuezhu.app.ui.theme.AppDanger
import com.xiaoyuezhu.app.ui.theme.AppInfoSoft
import com.xiaoyuezhu.app.ui.theme.AppInk
import com.xiaoyuezhu.app.ui.theme.AppInkMuted
import com.xiaoyuezhu.app.ui.theme.AppInkSecondary
import com.xiaoyuezhu.app.ui.theme.AppSuccess
import com.xiaoyuezhu.app.ui.theme.AppSurface
import com.xiaoyuezhu.app.ui.theme.AppSurfaceMuted
import com.xiaoyuezhu.app.ui.theme.AppWarning
import com.xiaoyuezhu.app.ui.theme.AppWarningSoft
import com.xiaoyuezhu.app.ui.theme.BrandBlue

// ── 校准结果核对底部面板 ────────────────────────────────────────────────

/**
 * 校准答案不一致时的核对面板。
 *
 * - 标题/统计固定，题目比对列表在 LazyColumn 中滚动（长列表、小屏都可用）；
 * - 操作按钮固定在底部，长列表滚动时仍可点；
 * - 三个显式选择：重新校准 / 保持预设答案 / 采用识别结果；不会静默保存。
 * - 下滑或点遮罩关闭 = 重新校准（安全默认，不保存任何内容）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CalibrationReviewSheet(
    review: CalibrationReview,
    busy: Boolean,
    onRescan: () -> Unit,
    onKeepPreset: () -> Unit,
    onUseDetected: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    // 固定头部 + 按钮区 + 拖拽柄约 320dp；剩余高度留给比对列表（长列表滚动，按钮始终可见）。
    // 小屏按屏高收缩，避免列表把按钮挤出屏幕。
    val listMaxHeight = (screenHeight - 380.dp).coerceIn(88.dp, 300.dp)

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismissRequest() },
        sheetState = sheetState,
        containerColor = AppSurface,
        contentColor = AppInk,
        scrimColor = Color.Black.copy(alpha = 0.58f),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 12.dp)
        ) {
            // 固定头部
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = AppWarningSoft,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.FactCheck,
                            contentDescription = null,
                            tint = AppWarning,
                            modifier = Modifier.size(23.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "校准结果核对",
                        style = MaterialTheme.typography.titleLarge,
                        color = AppInk,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "识别答案与预设答案不一致，请核对后选择处理方式",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkSecondary,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            // 可滚动区域：概览 + 说明 + 不一致题目列表（限制最大高度；题目少时按内容收缩）
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = listMaxHeight),
                contentPadding = PaddingValues(top = 12.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item(key = "summary") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        SummaryTile(
                            label = "题目数",
                            value = "${review.questionCount} 题",
                            modifier = Modifier.weight(1f)
                        )
                        SummaryTile(
                            label = "定位气泡",
                            value = "${review.matchedBubbles}/${review.totalBubbles}",
                            modifier = Modifier.weight(1f)
                        )
                        SummaryTile(
                            label = "不一致",
                            value = "${review.mismatches.size} 题",
                            valueColor = AppWarning,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                item(key = "banner") {
                    val unrecognized = review.mismatches.count { it.detected.isEmpty() }
                    val bannerText = buildString {
                        append("「保持预设答案」不会修改答题卡答案；「采用识别结果」会用识别到的填涂覆盖预设答案。")
                        if (unrecognized > 0) {
                            append("本次有 $unrecognized 题未识别，采用识别结果时这些题将保留预设答案。")
                        }
                        append("若识别有误，请重新校准。")
                    }
                    InfoBanner(
                        text = bannerText,
                        tone = BannerTone.Warning
                    )
                }
                item(key = "list-header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "不一致题目",
                            style = MaterialTheme.typography.titleSmall,
                            color = AppInk,
                            fontWeight = FontWeight.SemiBold
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = "共 ${review.mismatches.size} 题 · 预设 vs 识别",
                            style = MaterialTheme.typography.bodySmall,
                            color = AppInkMuted
                        )
                    }
                }
                items(
                    items = review.mismatches,
                    key = { it.questionIndex }
                ) { mismatch ->
                    MismatchCard(mismatch)
                }
            }

            if (busy) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = BrandBlue
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "正在保存校准结果…",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkSecondary
                    )
                }
            }

            Spacer(Modifier.height(10.dp))
            PrimaryButton(
                text = "保持预设答案",
                onClick = onKeepPreset,
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = "采用识别结果",
                onClick = onUseDetected,
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy
            )
            Spacer(Modifier.height(2.dp))
            TextButton(
                onClick = onRescan,
                enabled = !busy,
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 44.dp),
                colors = ButtonDefaults.textButtonColors(
                    contentColor = BrandBlue,
                    disabledContentColor = AppInkMuted
                )
            ) {
                Text("重新校准", style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun SummaryTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = AppInk
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = AppSurfaceMuted,
        border = BorderStroke(1.dp, AppBorder)
    ) {
        Box(modifier = Modifier.padding(vertical = 9.dp, horizontal = 6.dp), contentAlignment = Alignment.Center) {
            StatTile(label = label, value = value, valueColor = valueColor)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MismatchCard(mismatch: AnswerMismatch) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = AppSurface,
        border = BorderStroke(1.dp, AppBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = AppInfoSoft,
                border = BorderStroke(1.dp, BrandBlue.copy(alpha = 0.16f))
            ) {
                Box(
                    modifier = Modifier.size(34.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "${mismatch.questionIndex + 1}",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = BrandBlue
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "第 ${mismatch.questionIndex + 1} 题",
                    style = MaterialTheme.typography.titleSmall,
                    color = AppInk,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.height(6.dp))
                OptionCompareRow(
                    label = "预设",
                    options = mismatch.preset,
                    emptyText = "未设置",
                    emptyTone = AppInkMuted
                )
                Spacer(Modifier.height(5.dp))
                OptionCompareRow(
                    label = "识别",
                    options = mismatch.detected,
                    emptyText = "未识别",
                    emptyTone = AppWarning
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OptionCompareRow(
    label: String,
    options: List<String>,
    emptyText: String,
    emptyTone: Color
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = AppInkMuted,
            modifier = Modifier.width(34.dp)
        )
        val sorted = options.sorted()
        if (sorted.isEmpty()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = emptyTone,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = emptyText,
                    style = MaterialTheme.typography.bodySmall,
                    color = emptyTone,
                    fontWeight = FontWeight.SemiBold
                )
            }
        } else {
            FlowRow(
                modifier = Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                sorted.forEach { option ->
                    OptionPill(option)
                }
            }
        }
    }
}

@Composable
private fun OptionPill(option: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = AppSurfaceMuted,
        border = BorderStroke(1.dp, AppBorder)
    ) {
        Text(
            text = option,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = AppInk,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
        )
    }
}

// ── 重复学号：保留 / 覆盖 ───────────────────────────────────────────────

/**
 * 重复学号处理面板：对比原成绩与本次成绩。
 *
 * - 保留原成绩并继续：不写库，留在相机页继续扫描下一张（由 ViewModel 设置 infoMessage）；
 * - 用本次覆盖：用 pendingSubmission 原子覆盖，成功后走 SUCCESS 回调；
 * - 下滑或点遮罩关闭 = 保留原成绩并继续（安全默认）。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicateGradeSheet(
    studentId: String,
    studentName: String,
    existing: Grade?,
    pending: GradeSubmission?,
    newScore: Double,
    newTotalScore: Double,
    newCorrectCount: Int,
    newPartialCount: Int,
    newWrongCount: Int,
    newBlankCount: Int,
    busy: Boolean,
    onKeepExisting: () -> Unit,
    onOverwrite: () -> Unit,
    onDismissRequest: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val resolvedName = pending?.studentName?.ifBlank { null }
        ?: existing?.studentName?.ifBlank { null }
        ?: studentName
    val resolvedStudentId = pending?.studentId?.ifBlank { null } ?: studentId

    // 本次成绩：优先取 pendingSubmission（即将写入的完整快照），否则用 state 里的新成绩字段
    val thisScore = pending?.score ?: newScore
    val thisTotal = pending?.totalScore ?: newTotalScore
    val thisCorrect = pending?.correctCount ?: newCorrectCount
    val thisPartial = pending?.partialCount ?: newPartialCount
    val thisWrong = pending?.wrongCount ?: newWrongCount
    val thisBlank = pending?.blankCount ?: newBlankCount

    ModalBottomSheet(
        onDismissRequest = { if (!busy) onDismissRequest() },
        sheetState = sheetState,
        containerColor = AppSurface,
        contentColor = AppInk,
        scrimColor = Color.Black.copy(alpha = 0.58f),
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(13.dp),
                    color = AppWarningSoft,
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.Rounded.WarningAmber,
                            contentDescription = null,
                            tint = AppWarning,
                            modifier = Modifier.size(24.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "该学号已有成绩",
                        style = MaterialTheme.typography.titleLarge,
                        color = AppInk,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "学号 $resolvedStudentId${if (resolvedName.isNotBlank()) " $resolvedName" else ""} 已批改过，请选择保留或覆盖",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkSecondary,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                ScoreCompareCard(
                    label = "原成绩",
                    score = existing?.score,
                    total = existing?.totalScore,
                    correct = existing?.correctCount,
                    partial = existing?.partialCount,
                    wrong = existing?.wrongCount,
                    blank = existing?.blankCount,
                    highlight = false,
                    modifier = Modifier.weight(1f)
                )
                ScoreCompareCard(
                    label = "本次成绩",
                    score = thisScore,
                    total = thisTotal,
                    correct = thisCorrect,
                    partial = thisPartial,
                    wrong = thisWrong,
                    blank = thisBlank,
                    highlight = true,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))
            InfoBanner(
                text = "覆盖后，原成绩将被本次成绩替换且无法恢复；保留原成绩会继续扫描下一张。",
                tone = BannerTone.Warning
            )

            if (busy) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp, bottom = 2.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = BrandBlue
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "正在覆盖原成绩…",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkSecondary
                    )
                }
            }

            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = "保留原成绩并继续",
                onClick = onKeepExisting,
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy
            )
            Spacer(Modifier.height(8.dp))
            DangerButton(
                text = "用本次覆盖",
                onClick = onOverwrite,
                modifier = Modifier.fillMaxWidth(),
                enabled = !busy,
                icon = Icons.Rounded.SwapHoriz
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "覆盖后学号 ${resolvedStudentId.ifBlank { "—" }} 的成绩将更新为本次结果",
                style = MaterialTheme.typography.bodySmall,
                color = AppInkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 4.dp)
            )
        }
    }
}

@Composable
private fun ScoreCompareCard(
    label: String,
    score: Double?,
    total: Double?,
    correct: Int?,
    partial: Int?,
    wrong: Int?,
    blank: Int?,
    highlight: Boolean,
    modifier: Modifier = Modifier
) {
    val scoreText = score?.let { formatScore(it) } ?: "—"
    val totalText = total?.let { formatScore(it) } ?: "—"
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = if (highlight) AppInfoSoft else AppSurfaceMuted,
        border = BorderStroke(1.dp, if (highlight) BrandBlue.copy(alpha = 0.32f) else AppBorder)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = if (highlight) BrandBlue else AppInkSecondary,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = scoreText,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = if (highlight) BrandBlue else AppInk,
                    maxLines = 1
                )
                Text(
                    text = " / $totalText",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    modifier = Modifier.padding(bottom = 3.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                CountChip("对", correct, AppSuccess)
                CountChip("半对", partial, AppWarning)
            }
            Spacer(Modifier.height(3.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                CountChip("错", wrong, AppDanger)
                CountChip("未答", blank, AppInkMuted)
            }
        }
    }
}

@Composable
private fun CountChip(label: String, value: Int?, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = AppInkMuted,
            fontSize = 10.sp
        )
        Text(
            text = value?.toString() ?: "—",
            style = MaterialTheme.typography.labelMedium,
            color = color,
            fontWeight = FontWeight.Bold,
            fontSize = 12.sp
        )
    }
}
