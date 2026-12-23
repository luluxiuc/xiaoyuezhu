package com.xiaoyuezhu.app.ui.paper

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoyuezhu.app.ui.components.AppCard
import com.xiaoyuezhu.app.ui.components.AppTopBar
import com.xiaoyuezhu.app.ui.components.BadgeTone
import com.xiaoyuezhu.app.ui.components.BannerTone
import com.xiaoyuezhu.app.ui.components.ConfirmDialog
import com.xiaoyuezhu.app.ui.components.EmptyState
import com.xiaoyuezhu.app.ui.components.InfoBanner
import com.xiaoyuezhu.app.ui.components.LoadingState
import com.xiaoyuezhu.app.ui.components.PrimaryButton
import com.xiaoyuezhu.app.ui.components.SecondaryButton
import com.xiaoyuezhu.app.ui.components.SectionHeader
import com.xiaoyuezhu.app.ui.components.StatusBadge
import com.xiaoyuezhu.app.ui.theme.AppBackground
import com.xiaoyuezhu.app.ui.theme.AppBorder
import com.xiaoyuezhu.app.ui.theme.AppDanger
import com.xiaoyuezhu.app.ui.theme.AppDangerSoft
import com.xiaoyuezhu.app.ui.theme.AppInfoSoft
import com.xiaoyuezhu.app.ui.theme.AppInk
import com.xiaoyuezhu.app.ui.theme.AppInkMuted
import com.xiaoyuezhu.app.ui.theme.AppInkSecondary
import com.xiaoyuezhu.app.ui.theme.AppSuccess
import com.xiaoyuezhu.app.ui.theme.AppSurface
import com.xiaoyuezhu.app.ui.theme.AppSurfaceMuted
import com.xiaoyuezhu.app.ui.theme.AppWarning
import com.xiaoyuezhu.app.ui.theme.BrandBlue
import kotlinx.coroutines.launch
import java.io.File

/**
 * 答题卡编辑页（契约 §4.5）。
 *
 * - 顶栏：返回 / 新建·编辑标题 / 未保存·已保存 + 校准状态 / 预览（已生成时）/ 保存
 * - 概览：标题（≤15 字计数）、题数（1–200，数字输入 + 步进）、总分、校准状态、均分 100
 * - 题目卡片：题号、单选/多选 chip、选项数 2–8、分值 0–999（小数）、A–H 答案、清空、提示
 * - 预览：缩略图卡片（采样解码）+ 可滚动缩放的大图对话框
 * - 底部：未生成→保存（主）；已生成→导出打印（主）+ 保存（次）；含状态与“先保存再导出”提示
 * - 保存：完整校验 →（布局变更且有 master）确认 → 生成 PNG → 保留/清空 master → 清理旧图
 */
@Composable
fun PaperEditorScreen(
    paperId: String,
    onNavigateBack: () -> Unit,
    viewModel: PaperViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    var showPreview by remember { mutableStateOf(false) }

    LaunchedEffect(paperId) { viewModel.loadPaper(paperId) }

    // 保存提示通过 state 传递，由界面以 Snackbar 展示。
    LaunchedEffect(state.savedMessage) {
        val message = state.savedMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message = message, duration = SnackbarDuration.Short)
        viewModel.consumeSavedMessage()
    }

    // 保存（生成 + 写库）期间禁止系统返回，避免导航销毁 ViewModel 中断保存。
    BackHandler(enabled = state.isSaving) { /* 保存中忽略返回 */ }

    // 路由为 "new" 时初始默认状态即可直接编辑；已有答题卡在首次加载完成前显示加载态，
    // 避免先闪现一帧空白编辑表单。新建卡保存后 paperId 变为 UUID，标题随之切换为“编辑答题卡”。
    val isRouteNew = paperId.isBlank() || paperId == "new"
    val isNewPaper = state.paperId == "new" && isRouteNew
    val effectiveLoading = state.isLoading || (!state.isLoaded && state.loadError == null && !isRouteNew)
    val canInteract = !state.isSaving && !effectiveLoading && state.loadError == null
    val subtitle = if (effectiveLoading) {
        "正在加载答题卡…"
    } else {
        "${state.saveStatusText} · ${state.calibrationStatus.label}"
    }

    // LazyColumn 位次：概览(0) → [预览(1)] → 题目区标题 → 题目卡片
    val questionStartIndex = if (state.generatedImagePath != null) 3 else 2
    val firstErrorItemIndex = when {
        state.titleError != null || state.countError != null || state.totalError != null -> 0
        state.emptyAnswerQuestions.isNotEmpty() ->
            questionStartIndex + (state.emptyAnswerQuestions.minOrNull() ?: 0)
        state.scoreErrors.isNotEmpty() ->
            questionStartIndex + (state.scoreErrors.keys.minOrNull() ?: 0)
        state.optionErrors.isNotEmpty() ->
            questionStartIndex + (state.optionErrors.keys.minOrNull() ?: 0)
        else -> 0
    }

    val onExport: () -> Unit = {
        val path = state.generatedImagePath
        when {
            path == null -> viewModel.reportError("尚未生成答题卡图片，请先保存")
            !File(path).exists() -> viewModel.reportError("答题卡图片文件不存在，请重新保存生成")
            !sharePaperImage(context, path) -> viewModel.reportError("导出失败：未找到可用的分享应用，请重试")
        }
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = AppBackground,
        topBar = {
            AppTopBar(
                title = if (isNewPaper) "新建答题卡" else "编辑答题卡",
                subtitle = subtitle,
                onBack = { if (!state.isSaving) onNavigateBack() },
                actions = {
                    if (state.generatedImagePath != null) {
                        IconButton(
                            onClick = { showPreview = true },
                            enabled = canInteract,
                        ) {
                            Icon(
                                Icons.Rounded.Visibility,
                                contentDescription = "预览答题卡",
                                tint = if (canInteract) AppInkSecondary else AppInkMuted,
                            )
                        }
                    }
                    IconButton(
                        onClick = { viewModel.requestSave() },
                        enabled = canInteract,
                    ) {
                        if (state.isSaving) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = BrandBlue,
                            )
                        } else {
                            Icon(
                                Icons.Rounded.Save,
                                contentDescription = "保存答题卡",
                                tint = if (canInteract) AppInkSecondary else AppInkMuted,
                            )
                        }
                    }
                },
            )
        },
        bottomBar = {
            if (!effectiveLoading && state.loadError == null) {
                EditorBottomBar(
                    state = state,
                    enabled = !state.isSaving,
                    onSave = { viewModel.requestSave() },
                    onExport = onExport,
                )
            }
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { innerPadding ->
        when {
            effectiveLoading -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                LoadingState(text = "正在加载答题卡…")
            }

            state.loadError != null -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentAlignment = Alignment.Center,
            ) {
                EmptyState(
                    icon = Icons.Rounded.ErrorOutline,
                    title = "无法打开答题卡",
                    subtitle = state.loadError ?: "请返回后重试",
                    action = {
                        SecondaryButton(text = "返回", onClick = onNavigateBack)
                    },
                )
            }

            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                state = listState,
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "overview", contentType = "overview") {
                    OverviewCard(
                        state = state,
                        enabled = canInteract,
                        onTitleChange = viewModel::updateTitle,
                        onCountTextChange = viewModel::updateQuestionCountText,
                        onCountStep = viewModel::stepQuestionCount,
                        onCountCommit = viewModel::commitQuestionCountText,
                        onEqualize = viewModel::equalizeScores,
                    )
                }

                val imagePath = state.generatedImagePath
                if (imagePath != null) {
                    item(key = "preview", contentType = "preview") {
                        PaperPreviewCard(
                            imagePath = imagePath,
                            questionCount = state.questionCount,
                            totalScore = state.totalScore,
                            isDirty = state.isDirty,
                            onPreview = { if (canInteract) showPreview = true },
                        )
                    }
                }

                item(key = "question_section", contentType = "section") {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        SectionHeader(
                            title = "题目与答案",
                            subtitle = "每题至少选择 1 个正确答案；多选请选多个",
                            trailing = {
                                val allAnswered = state.questionCount > 0 &&
                                    state.emptyAnswerQuestions.isEmpty()
                                StatusBadge(
                                    text = "已选 ${state.answeredCount}/${state.questionCount}",
                                    tone = when {
                                        allAnswered -> BadgeTone.Success
                                        state.answeredCount == 0 -> BadgeTone.Neutral
                                        else -> BadgeTone.Warning
                                    },
                                    icon = if (allAnswered) Icons.Rounded.CheckCircle else null,
                                )
                            },
                        )
                        if (state.attemptedSave && state.validationErrors.isNotEmpty()) {
                            InfoBanner(
                                text = "还有未完善的内容，请修改下方红色标记后再保存。",
                                tone = BannerTone.Danger,
                                icon = Icons.Rounded.ErrorOutline,
                            )
                        }
                    }
                }

                items(
                    count = state.questionCount,
                    key = { index -> "question_$index" },
                    contentType = { "question" },
                ) { index ->
                    QuestionCard(
                        state = state,
                        index = index,
                        enabled = canInteract,
                        onOptionCountChange = { question, count ->
                            viewModel.setQuestionOptionCount(question, count)
                        },
                        onScoreTextChange = { question, text ->
                            viewModel.updateQuestionScoreText(question, text)
                        },
                        onToggleAnswer = { question, option ->
                            viewModel.toggleAnswer(question, option)
                        },
                        onClearAnswers = { question -> viewModel.clearQuestionAnswers(question) },
                    )
                }
            }
        }
    }

    // ── 校验错误对话框 ──
    if (state.showValidationDialog) {
        ValidationErrorsDialog(
            errors = state.validationErrors,
            onDismiss = { viewModel.dismissValidationDialog() },
            onLocate = {
                viewModel.dismissValidationDialog()
                scope.launch {
                    val target = firstErrorItemIndex.coerceAtLeast(0)
                    if (target <= listState.layoutInfo.totalItemsCount) {
                        listState.animateScrollToItem(target.coerceAtMost((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)))
                    }
                }
            },
        )
    }

    // ── 布局变更 / 重新校准确认对话框 ──
    if (state.showLayoutConfirmDialog) {
        ConfirmDialog(
            title = "布局已修改，保存后需重新校准",
            message = "题目数量或每题选项数已发生变化。\n\n保存后将清空当前校准数据（答题卡气泡位置），需要重新校准后才能开始批改。\n\n标题、分值和正确答案的修改不受影响。是否继续保存？",
            confirmText = "继续保存",
            dismissText = "取消",
            destructive = true,
            onConfirm = { viewModel.confirmLayoutChangeAndSave() },
            onDismiss = { viewModel.dismissLayoutConfirmDialog() },
        )
    }

    // ── 可读错误提示（保存失败 / 导出失败等） ──
    state.errorMessage?.let { message ->
        AlertDialog(
            onDismissRequest = { viewModel.clearError() },
            containerColor = AppSurface,
            shape = RoundedCornerShape(22.dp),
            icon = {
                Icon(
                    Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = AppDanger,
                    modifier = Modifier.size(28.dp),
                )
            },
            title = {
                Text("提示", style = MaterialTheme.typography.titleLarge, color = AppInk)
            },
            text = {
                Text(message, style = MaterialTheme.typography.bodyMedium, color = AppInkSecondary)
            },
            confirmButton = {
                TextButton(onClick = { viewModel.clearError() }) {
                    Text("确定", style = MaterialTheme.typography.labelLarge, color = BrandBlue)
                }
            },
        )
    }

    // ── 大图预览对话框 ──
    if (showPreview) {
        val path = state.generatedImagePath
        if (path != null) {
            PaperPreviewDialog(
                imagePath = path,
                questionCount = state.questionCount,
                totalScore = state.totalScore,
                isDirty = state.isDirty,
                onDismiss = { showPreview = false },
            )
        }
    }
}

// ── 底部操作栏 ───────────────────────────────────────────────────────────

@Composable
private fun EditorBottomBar(
    state: PaperEditorState,
    enabled: Boolean,
    onSave: () -> Unit,
    onExport: () -> Unit,
) {
    val generated = state.generatedImagePath != null
    val allAnswered = state.questionCount > 0 && state.emptyAnswerQuestions.isEmpty()
    Surface(color = AppSurface, shadowElevation = 14.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    "共 ${state.questionCount} 题 · 总分 ${formatScore(state.totalScore)} 分",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkSecondary,
                    fontWeight = FontWeight.Medium,
                )
                Text(
                    if (allAnswered) "答案已填完" else "已选答案 ${state.answeredCount}/${state.questionCount}",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (allAnswered) AppSuccess else AppInkMuted,
                    fontWeight = FontWeight.Medium,
                )
            }

            if (generated && state.isDirty) {
                Spacer(Modifier.height(5.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = AppWarning,
                    )
                    Text(
                        "修改后请先保存再导出，当前导出的是上次保存的版本",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppWarning,
                        fontWeight = FontWeight.Medium,
                    )
                }
            } else if (!generated && !state.isDirty && state.paperId != "new" && state.title.isNotBlank()) {
                Spacer(Modifier.height(5.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp),
                ) {
                    Icon(
                        Icons.Rounded.Info,
                        contentDescription = null,
                        modifier = Modifier.size(14.dp),
                        tint = AppInkMuted,
                    )
                    Text(
                        "尚未生成预览图，保存后将生成并可导出打印",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkMuted,
                    )
                }
            }

            Spacer(Modifier.height(8.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (generated) {
                    PrimaryButton(
                        text = "导出打印",
                        onClick = onExport,
                        modifier = Modifier.weight(1f),
                        enabled = enabled,
                        icon = Icons.Rounded.Share,
                    )
                    SecondaryButton(
                        text = when {
                            state.isSaving -> "保存中…"
                            state.isDirty -> "保存修改"
                            else -> "保存"
                        },
                        onClick = onSave,
                        modifier = Modifier.weight(1f),
                        enabled = enabled,
                        icon = Icons.Rounded.Save,
                    )
                } else {
                    PrimaryButton(
                        text = if (state.isSaving) "正在生成…" else "保存并生成",
                        onClick = onSave,
                        modifier = Modifier.weight(1f),
                        enabled = enabled,
                        loading = state.isSaving,
                        icon = Icons.Rounded.Save,
                    )
                }
            }
        }
    }
}

// ── 概览卡片 ─────────────────────────────────────────────────────────────

@Composable
private fun CalibrationBadge(status: CalibrationStatus) {
    when (status) {
        CalibrationStatus.CALIBRATED -> StatusBadge(
            text = "已校准",
            tone = BadgeTone.Success,
            icon = Icons.Rounded.CheckCircle,
        )
        CalibrationStatus.NEEDS_RECALIBRATION -> StatusBadge(
            text = "需重新校准",
            tone = BadgeTone.Warning,
            icon = Icons.Rounded.WarningAmber,
        )
        CalibrationStatus.UNCALIBRATED -> StatusBadge(
            text = "未校准",
            tone = BadgeTone.Neutral,
        )
    }
}

@Composable
private fun OverviewCard(
    state: PaperEditorState,
    enabled: Boolean,
    onTitleChange: (String) -> Unit,
    onCountTextChange: (String) -> Unit,
    onCountStep: (Int) -> Unit,
    onCountCommit: () -> Unit,
    onEqualize: () -> Unit,
) {
    val showTitleError = state.titleError != null && (state.attemptedSave || state.title.isNotBlank())
    // 计数以保存时 trim 后的有效字符为准；首尾空格不占 15 字额度。
    val titleLength = state.title.trim().length
    val titleOverLimit = titleLength > MAX_TITLE_LENGTH

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(16.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text("答题卡概览", style = MaterialTheme.typography.titleMedium, color = AppInk)
                Text(
                    "设置名称、题量与分值，保存后生成答题卡",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            Spacer(Modifier.width(8.dp))
            CalibrationBadge(state.calibrationStatus)
        }

        Spacer(Modifier.height(14.dp))

        OutlinedTextField(
            value = state.title,
            onValueChange = onTitleChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            singleLine = true,
            isError = showTitleError,
            label = { Text("答题卡名称") },
            placeholder = { Text("如：第三单元测验") },
            shape = RoundedCornerShape(12.dp),
            textStyle = MaterialTheme.typography.bodyLarge.copy(color = AppInk),
            supportingText = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (showTitleError) {
                            state.titleError.orEmpty()
                        } else {
                            "最多 $MAX_TITLE_LENGTH 个字，打印在答题卡顶部"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (showTitleError) AppDanger else AppInkMuted,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "$titleLength/$MAX_TITLE_LENGTH",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (titleOverLimit) AppDanger else AppInkMuted,
                        fontWeight = if (titleOverLimit) FontWeight.Bold else FontWeight.Normal,
                    )
                }
            },
        )

        Spacer(Modifier.height(4.dp))

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "题目数量（1–200）",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.countError != null) AppDanger else AppInkMuted,
                )
                Spacer(Modifier.height(5.dp))
                CountStepper(
                    value = state.questionCountText,
                    placeholder = state.questionCount.toString(),
                    hasError = state.countError != null,
                    enabled = enabled,
                    onValueChange = onCountTextChange,
                    onStep = onCountStep,
                    onCommit = onCountCommit,
                )
            }
            Column(modifier = Modifier.width(104.dp)) {
                Text(
                    "总分",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (state.totalError != null) AppDanger else AppInkMuted,
                )
                Spacer(Modifier.height(5.dp))
                TotalScoreBadge(total = state.totalScore, isError = state.totalError != null)
            }
        }

        if (state.countError != null) {
            Spacer(Modifier.height(6.dp))
            InlineError(state.countError)
        } else if (state.isCountPending) {
            Spacer(Modifier.height(6.dp))
            InlineInfo("题数将改为 ${state.questionCountText} 题，按“完成”或点击其他位置后生效")
        }
        if (state.totalError != null) {
            Spacer(Modifier.height(6.dp))
            InlineError(state.totalError)
        }

        Spacer(Modifier.height(12.dp))

        SecondaryButton(
            text = "平均分配总分 100",
            onClick = onEqualize,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled,
            icon = Icons.Rounded.Calculate,
        )

        if (state.scoreChangeHint != null) {
            Spacer(Modifier.height(8.dp))
            InfoBanner(
                text = state.scoreChangeHint,
                tone = BannerTone.Warning,
                icon = Icons.Rounded.WarningAmber,
            )
        }

        Spacer(Modifier.height(10.dp))

        when (state.calibrationStatus) {
            CalibrationStatus.CALIBRATED -> InfoBanner(
                text = "已校准。修改标题、分值和正确答案不会影响气泡位置；保存后保留校准数据。",
                tone = BannerTone.Success,
                icon = Icons.Rounded.CheckCircle,
            )
            CalibrationStatus.NEEDS_RECALIBRATION -> InfoBanner(
                text = if (state.masterExists) {
                    "题目数量或选项数已修改。保存后将清空当前校准数据，需重新校准后才能批改。"
                } else {
                    "布局已变更，请重新校准答题卡后再开始批改。"
                },
                tone = BannerTone.Warning,
                icon = Icons.Rounded.WarningAmber,
            )
            CalibrationStatus.UNCALIBRATED -> InfoBanner(
                text = "尚未校准。保存并生成答题卡后，请在首页校准标准卷。",
                tone = BannerTone.Info,
                icon = Icons.Rounded.Info,
            )
        }
    }
}

@Composable
private fun CountStepper(
    value: String,
    placeholder: String,
    hasError: Boolean,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
    onStep: (Int) -> Unit,
    onCommit: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    var wasFocused by remember { mutableStateOf(false) }
    val parsed = value.toIntOrNull()
    val canDecrease = parsed == null || parsed > MIN_QUESTION_COUNT
    val canIncrease = parsed == null || parsed < MAX_QUESTION_COUNT

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = RoundedCornerShape(12.dp),
        color = AppSurfaceMuted,
        border = BorderStroke(1.dp, if (hasError) AppDanger else AppBorder),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepperButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "减少题目数量",
                enabled = enabled && canDecrease,
                onClick = { onStep(-1) },
            )
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                enabled = enabled,
                singleLine = true,
                textStyle = MaterialTheme.typography.titleSmall.copy(
                    color = if (hasError) AppDanger else AppInk,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center,
                ),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Number,
                    imeAction = ImeAction.Done,
                ),
                keyboardActions = KeyboardActions(
                    onDone = {
                        onCommit()
                        focusManager.clearFocus()
                    },
                ),
                cursorBrush = SolidColor(BrandBlue),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .onFocusChanged { focusState ->
                        if (wasFocused && !focusState.isFocused) onCommit()
                        wasFocused = focusState.isFocused
                    },
                decorationBox = { innerTextField ->
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        if (value.isEmpty()) {
                            Text(
                                placeholder,
                                style = MaterialTheme.typography.titleSmall,
                                color = AppInkMuted,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        innerTextField()
                    }
                },
            )
            StepperButton(
                icon = Icons.Rounded.Add,
                contentDescription = "增加题目数量",
                enabled = enabled && canIncrease,
                onClick = { onStep(1) },
            )
        }
    }
}

@Composable
private fun TotalScoreBadge(total: Double, isError: Boolean) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = RoundedCornerShape(12.dp),
        color = if (isError) AppDangerSoft else AppInfoSoft,
        border = BorderStroke(
            1.dp,
            if (isError) AppDanger.copy(alpha = 0.35f) else BrandBlue.copy(alpha = 0.16f),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = formatScore(total),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = if (isError) AppDanger else BrandBlue,
                maxLines = 1,
            )
            Spacer(Modifier.width(3.dp))
            Text(
                text = "分",
                style = MaterialTheme.typography.bodySmall,
                color = if (isError) AppDanger else AppInkSecondary,
            )
        }
    }
}

@Composable
private fun StepperButton(
    icon: ImageVector,
    contentDescription: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .width(44.dp)
            .height(48.dp)
            .clip(RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(18.dp),
            tint = if (enabled) AppInkSecondary else AppInkMuted.copy(alpha = 0.45f),
        )
    }
}

// ── 题目卡片 ─────────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuestionCard(
    state: PaperEditorState,
    index: Int,
    enabled: Boolean,
    onOptionCountChange: (Int, Int) -> Unit,
    onScoreTextChange: (Int, String) -> Unit,
    onToggleAnswer: (Int, String) -> Unit,
    onClearAnswers: (Int) -> Unit,
) {
    val optionCount = (state.optionCounts[index] ?: DEFAULT_OPTION_COUNT)
        .coerceIn(MIN_OPTION_COUNT, MAX_OPTION_COUNT)
    val labels = optionLabels(optionCount)
    val selected = state.correctAnswers[index].orEmpty().filter { it in labels }
    val isMulti = selected.size >= 2
    val answerMissing = selected.isEmpty()
    val answerError = state.attemptedSave && answerMissing
    val optionError = state.optionErrors[index]
    val scoreError = state.scoreErrors[index]
    val controlsError = listOfNotNull(optionError, scoreError).joinToString("；").ifEmpty { null }
    val hasError = answerError || optionError != null || scoreError != null
    val scoreText = state.scoreTexts[index] ?: formatScore(state.questionScores[index] ?: 0.0)

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(14.dp),
        borderColor = if (hasError) AppDanger else AppBorder,
    ) {
        // 标题行：题号 + 已选摘要 + 单选/多选 chip
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            answerError -> AppDangerSoft
                            selected.isNotEmpty() -> BrandBlue
                            else -> AppSurfaceMuted
                        }
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "${index + 1}",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = when {
                        answerError -> AppDanger
                        selected.isNotEmpty() -> Color.White
                        else -> AppInkSecondary
                    },
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "第 ${index + 1} 题",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = AppInk,
                )
                Text(
                    text = if (selected.isEmpty()) "尚未选择答案" else "已选 ${selected.joinToString("、")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = when {
                        answerError -> AppDanger
                        selected.isEmpty() -> AppInkMuted
                        else -> AppInkSecondary
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            StatusBadge(
                text = if (isMulti) "多选" else "单选",
                tone = if (isMulti) BadgeTone.Info else BadgeTone.Neutral,
            )
        }

        Spacer(Modifier.height(12.dp))

        // 选项数 + 分值
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "选项数",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (optionError != null) AppDanger else AppInkMuted,
                )
                Spacer(Modifier.height(5.dp))
                OptionCountStepper(
                    count = optionCount,
                    hasError = optionError != null,
                    enabled = enabled,
                    onDecrease = { onOptionCountChange(index, optionCount - 1) },
                    onIncrease = { onOptionCountChange(index, optionCount + 1) },
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "分值（0–999）",
                    style = MaterialTheme.typography.labelSmall,
                    color = if (scoreError != null) AppDanger else AppInkMuted,
                )
                Spacer(Modifier.height(5.dp))
                ScoreInputField(
                    value = scoreText,
                    hasError = scoreError != null,
                    enabled = enabled,
                    onValueChange = { raw -> onScoreTextChange(index, raw) },
                )
            }
        }

        if (controlsError != null) {
            Spacer(Modifier.height(6.dp))
            InlineError(controlsError)
        }

        Spacer(Modifier.height(10.dp))

        // 正确答案标题 + 清空
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(40.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "正确答案",
                style = MaterialTheme.typography.labelSmall,
                color = AppInkMuted,
            )
            Spacer(Modifier.weight(1f))
            val canClear = enabled && selected.isNotEmpty()
            TextButton(
                onClick = { onClearAnswers(index) },
                enabled = canClear,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                modifier = Modifier.height(40.dp),
            ) {
                Icon(
                    Icons.Rounded.Clear,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (canClear) AppInkSecondary else AppInkMuted.copy(alpha = 0.55f),
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    "清空",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (canClear) AppInkSecondary else AppInkMuted.copy(alpha = 0.55f),
                )
            }
        }

        // A–H 答案 chips（48dp 触控区域）
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            labels.forEach { label ->
                AnswerChip(
                    label = label,
                    selected = label in selected,
                    enabled = enabled,
                    onClick = { onToggleAnswer(index, label) },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // 提示行
        when {
            answerMissing -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = if (answerError) Icons.Rounded.ErrorOutline else Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (answerError) AppDanger else AppWarning,
                )
                Text(
                    text = "请选择正确答案",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (answerError) AppDanger else AppWarning,
                    fontWeight = if (answerError) FontWeight.SemiBold else FontWeight.Medium,
                )
            }

            isMulti -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Info,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = BrandBlue,
                )
                Text(
                    text = "多选：漏选得一半分，错选不得分",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkSecondary,
                )
            }

            else -> Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = AppSuccess,
                )
                Text(
                    text = "单选：答对得满分；学生涂多个判错",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkSecondary,
                )
            }
        }
    }
}

@Composable
private fun AnswerChip(
    label: String,
    selected: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(enabled = enabled, role = Role.Checkbox, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .background(if (selected) BrandBlue else AppSurfaceMuted)
                .border(1.dp, if (selected) BrandBlue else AppBorder, CircleShape),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (selected) Color.White else AppInkSecondary,
            )
        }
    }
}

@Composable
private fun OptionCountStepper(
    count: Int,
    hasError: Boolean,
    enabled: Boolean,
    onDecrease: () -> Unit,
    onIncrease: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp),
        shape = RoundedCornerShape(12.dp),
        color = AppSurfaceMuted,
        border = BorderStroke(1.dp, if (hasError) AppDanger else AppBorder),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StepperButton(
                icon = Icons.Rounded.Remove,
                contentDescription = "减少选项数",
                enabled = enabled && count > MIN_OPTION_COUNT,
                onClick = onDecrease,
            )
            Box(
                modifier = Modifier.weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = count.toString(),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (hasError) AppDanger else AppInk,
                )
            }
            StepperButton(
                icon = Icons.Rounded.Add,
                contentDescription = "增加选项数",
                enabled = enabled && count < MAX_OPTION_COUNT,
                onClick = onIncrease,
            )
        }
    }
}

@Composable
private fun ScoreInputField(
    value: String,
    hasError: Boolean,
    enabled: Boolean,
    onValueChange: (String) -> Unit,
) {
    val focusManager = LocalFocusManager.current
    BasicTextField(
        value = value,
        onValueChange = onValueChange,
        enabled = enabled,
        singleLine = true,
        textStyle = MaterialTheme.typography.titleSmall.copy(
            color = when {
                hasError -> AppDanger
                enabled -> AppInk
                else -> AppInkMuted
            },
            fontWeight = FontWeight.SemiBold,
        ),
        keyboardOptions = KeyboardOptions(
            keyboardType = KeyboardType.Decimal,
            imeAction = ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onDone = { focusManager.clearFocus() }),
        cursorBrush = SolidColor(BrandBlue),
        modifier = Modifier.fillMaxWidth(),
        decorationBox = { innerTextField ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (hasError) AppDangerSoft.copy(alpha = 0.55f) else AppSurfaceMuted)
                    .border(1.dp, if (hasError) AppDanger else AppBorder, RoundedCornerShape(12.dp))
                    .padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    modifier = Modifier.weight(1f),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) {
                        Text(
                            text = "0",
                            style = MaterialTheme.typography.titleSmall,
                            color = AppInkMuted,
                        )
                    }
                    innerTextField()
                }
                Text(
                    text = "分",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (hasError) AppDanger else AppInkMuted,
                )
            }
        },
    )
}

// ── 错误提示 / 对话框 ─────────────────────────────────────────────────────

@Composable
private fun InlineError(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.ErrorOutline,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = AppDanger,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = AppDanger,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun InlineInfo(text: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.Info,
            contentDescription = null,
            modifier = Modifier.size(15.dp),
            tint = BrandBlue,
        )
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = BrandBlue,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun ValidationErrorsDialog(
    errors: List<String>,
    onDismiss: () -> Unit,
    onLocate: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppSurface,
        shape = RoundedCornerShape(22.dp),
        icon = {
            Icon(
                imageVector = Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = AppWarning,
                modifier = Modifier.size(28.dp),
            )
        },
        title = {
            Text("请先完善答题卡", style = MaterialTheme.typography.titleLarge, color = AppInk)
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 340.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "保存前请修正以下问题：",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                )
                errors.forEach { error ->
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(7.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 7.dp)
                                .size(5.dp)
                                .clip(CircleShape)
                                .background(AppDanger),
                        )
                        Text(
                            text = error,
                            style = MaterialTheme.typography.bodyMedium,
                            color = AppInkSecondary,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onLocate) {
                Text(
                    "查看并修改",
                    style = MaterialTheme.typography.labelLarge,
                    color = BrandBlue,
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    "继续编辑",
                    style = MaterialTheme.typography.labelLarge,
                    color = AppInkSecondary,
                )
            }
        },
    )
}
