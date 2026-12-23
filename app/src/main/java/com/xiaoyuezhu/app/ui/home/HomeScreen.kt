package com.xiaoyuezhu.app.ui.home

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Groups
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoyuezhu.app.domain.model.Class
import com.xiaoyuezhu.app.domain.model.Paper
import com.xiaoyuezhu.app.ui.components.AppCard
import com.xiaoyuezhu.app.ui.components.BadgeTone
import com.xiaoyuezhu.app.ui.components.BrandBrush
import com.xiaoyuezhu.app.ui.components.ConfirmDialog
import com.xiaoyuezhu.app.ui.components.EmptyState
import com.xiaoyuezhu.app.ui.components.IconBadge
import com.xiaoyuezhu.app.ui.components.LoadingState
import com.xiaoyuezhu.app.ui.components.PillTabs
import com.xiaoyuezhu.app.ui.components.PrimaryButton
import com.xiaoyuezhu.app.ui.components.SecondaryButton
import com.xiaoyuezhu.app.ui.components.SectionHeader
import com.xiaoyuezhu.app.ui.components.StatTile
import com.xiaoyuezhu.app.ui.components.StatusBadge
import com.xiaoyuezhu.app.ui.theme.AppBackground
import com.xiaoyuezhu.app.ui.theme.AppBorder
import com.xiaoyuezhu.app.ui.theme.AppDanger
import com.xiaoyuezhu.app.ui.theme.AppInk
import com.xiaoyuezhu.app.ui.theme.AppInkMuted
import com.xiaoyuezhu.app.ui.theme.AppInkSecondary
import com.xiaoyuezhu.app.ui.theme.AppSuccess
import com.xiaoyuezhu.app.ui.theme.AppSurface
import com.xiaoyuezhu.app.ui.theme.AppSurfaceMuted
import com.xiaoyuezhu.app.ui.theme.BrandBlue
import com.xiaoyuezhu.app.ui.theme.BrandTeal
import com.xiaoyuezhu.app.ui.theme.BrandTealBright

/**
 * 首页：渐变 Hero（品牌 / 统计 / 开始批改）+ 答题卡 / 班级 两个 Tab。
 * - 答题卡：点击卡片进入编辑；主按钮校准；更多菜单（编辑 / 删除）；删除逐张确认并说明级联清除。
 * - 班级：首页是班级列表 / 新建 / 进入详情的唯一入口；不在此处删除班级。
 */
@Composable
fun HomeScreen(
    onNavigateToPaperEditor: (String) -> Unit,
    onNavigateToClassDetail: (String) -> Unit,
    onStartGrading: () -> Unit,
    onCalibratePaper: (String) -> Unit,
    viewModel: HomeViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var selectedTab by rememberSaveable { mutableStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(uiState.message) {
        val message = uiState.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message)
        viewModel.consumeMessage()
    }

    Scaffold(
        containerColor = AppBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        floatingActionButton = {
            val hasContent = !uiState.isLoading &&
                if (selectedTab == 0) uiState.papers.isNotEmpty() else uiState.classes.isNotEmpty()
            if (hasContent) {
                ExtendedFloatingActionButton(
                    onClick = {
                        if (selectedTab == 0) {
                            onNavigateToPaperEditor("new")
                        } else {
                            viewModel.showCreateClassDialog()
                        }
                    },
                    icon = {
                        Icon(
                            Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    text = {
                        Text(
                            if (selectedTab == 0) "新建答题卡" else "新建班级",
                            style = MaterialTheme.typography.labelLarge
                        )
                    },
                    containerColor = BrandBlue,
                    contentColor = Color.White,
                    shape = RoundedCornerShape(16.dp)
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            HomeHero(
                paperCount = uiState.paperCount,
                classCount = uiState.classCount,
                calibratedCount = uiState.calibratedCount,
                showStartGrading = uiState.papers.isNotEmpty(),
                onStartGrading = onStartGrading
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 20.dp)
            ) {
                Spacer(Modifier.height(14.dp))
                PillTabs(
                    tabs = listOf("答题卡", "班级"),
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(10.dp))

                if (uiState.isLoading) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        LoadingState(text = "正在加载…")
                    }
                } else {
                    AnimatedContent(
                        targetState = selectedTab,
                        transitionSpec = {
                            val forward = targetState > initialState
                            val enter = slideInHorizontally(tween(240)) { width -> if (forward) width / 3 else -width / 3 } +
                                fadeIn(tween(220))
                            val exit = slideOutHorizontally(tween(180)) { width -> if (forward) -width / 3 else width / 3 } +
                                fadeOut(tween(140))
                            enter togetherWith exit
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        label = "homeTabContent"
                    ) { tab ->
                        if (tab == 0) {
                            PapersTab(
                                papers = uiState.papers,
                                onEditPaper = { onNavigateToPaperEditor(it.id) },
                                onCalibrate = { onCalibratePaper(it.id) },
                                onRequestDelete = { viewModel.requestDeletePaper(it) },
                                onCreateNew = { onNavigateToPaperEditor("new") }
                            )
                        } else {
                            ClassesTab(
                                classes = uiState.classes,
                                onClassClick = { onNavigateToClassDetail(it.id) },
                                onCreateClass = { viewModel.showCreateClassDialog() }
                            )
                        }
                    }
                }
            }
        }
    }

    // 删除答题卡：逐张确认，明确说明会级联清除关联考试 / 成绩
    uiState.pendingDeletePaper?.let { paper ->
        ConfirmDialog(
            title = "删除答题卡",
            message = "确定要删除「${paper.title.ifBlank { "未命名答题卡" }}」吗？\n\n删除后将同时清除该答题卡关联的所有考试与成绩记录，且无法恢复。",
            confirmText = if (uiState.isDeletingPaper) "删除中…" else "删除",
            dismissText = "取消",
            destructive = true,
            onConfirm = { viewModel.confirmDeletePaper() },
            onDismiss = { viewModel.cancelDeletePaper() }
        )
    }

    // 新建班级对话框
    if (uiState.showCreateClassDialog) {
        CreateClassDialog(
            name = uiState.newClassName,
            error = uiState.createError,
            creating = uiState.isCreatingClass,
            onNameChange = viewModel::updateNewClassName,
            onCreate = viewModel::createClass,
            onDismiss = viewModel::hideCreateClassDialog
        )
    }
}

// ── 渐变 Hero ─────────────────────────────────────────────────────────────

@Composable
private fun HomeHero(
    paperCount: Int,
    classCount: Int,
    calibratedCount: Int,
    showStartGrading: Boolean,
    onStartGrading: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 28.dp, bottomEnd = 28.dp))
            .background(BrandBrush)
    ) {
        // 装饰性光斑
        Box(
            modifier = Modifier
                .size(190.dp)
                .align(Alignment.TopEnd)
                .offset(x = 64.dp, y = (-80).dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.07f))
        )
        Box(
            modifier = Modifier
                .size(130.dp)
                .align(Alignment.BottomStart)
                .offset(x = (-46).dp, y = 54.dp)
                .clip(CircleShape)
                .background(BrandTealBright.copy(alpha = 0.22f))
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 20.dp, end = 20.dp, top = 14.dp, bottom = 20.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White.copy(alpha = 0.16f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.AutoStories,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "小阅助",
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color.White
                    )
                    Text(
                        "离线答题卡制作与批改",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White.copy(alpha = 0.82f)
                    )
                }
                if (showStartGrading) {
                    HeroCta(onClick = onStartGrading)
                }
            }
            Spacer(Modifier.height(18.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                HeroStat(
                    value = paperCount,
                    label = "答题卡",
                    icon = Icons.Rounded.Description,
                    valueColor = BrandBlue,
                    modifier = Modifier.weight(1f)
                )
                HeroStat(
                    value = classCount,
                    label = "班级",
                    icon = Icons.Rounded.School,
                    valueColor = BrandTeal,
                    modifier = Modifier.weight(1f)
                )
                HeroStat(
                    value = calibratedCount,
                    label = "已校准",
                    icon = Icons.Rounded.CheckCircle,
                    valueColor = AppSuccess,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun HeroCta(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = Color.White,
        contentColor = BrandBlue
    ) {
        Row(
            modifier = Modifier
                .height(48.dp)
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                Icons.Rounded.PlayArrow,
                contentDescription = null,
                modifier = Modifier.size(16.dp)
            )
            Text(
                "开始批改",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun HeroStat(
    value: Int,
    label: String,
    icon: ImageVector,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = Color.White.copy(alpha = 0.95f)
    ) {
        StatTile(
            label = label,
            value = value.toString(),
            icon = icon,
            valueColor = valueColor,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 9.dp)
        )
    }
}

// ── 答题卡 Tab ────────────────────────────────────────────────────────────

@Composable
private fun PapersTab(
    papers: List<Paper>,
    onEditPaper: (Paper) -> Unit,
    onCalibrate: (Paper) -> Unit,
    onRequestDelete: (Paper) -> Unit,
    onCreateNew: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (papers.isEmpty()) {
            item(key = "papers_empty") {
                EmptyState(
                    icon = Icons.Rounded.Description,
                    title = "还没有答题卡",
                    subtitle = "创建答题卡并导出打印，完成校准后就能开始实时批改。",
                    action = {
                        PrimaryButton(
                            text = "新建答题卡",
                            onClick = onCreateNew,
                            icon = Icons.Rounded.Add,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                )
            }
        } else {
            item(key = "papers_header") {
                SectionHeader(
                    title = "我的答题卡",
                    subtitle = "共 ${papers.size} 份 · 已校准 ${papers.count { it.masterJson.isNotBlank() }} 份"
                )
            }
            items(papers, key = { it.id }) { paper ->
                PaperCard(
                    paper = paper,
                    summary = remember(paper.templateJson, paper.correctAnswerJson) { paper.toSummary() },
                    onEdit = { onEditPaper(paper) },
                    onCalibrate = { onCalibrate(paper) },
                    onDelete = { onRequestDelete(paper) }
                )
            }
        }
    }
}

@Composable
private fun PaperCard(
    paper: Paper,
    summary: PaperSummary,
    onEdit: () -> Unit,
    onCalibrate: () -> Unit,
    onDelete: () -> Unit
) {
    val calibrated = paper.masterJson.isNotBlank()
    var menuExpanded by remember { mutableStateOf(false) }

    AppCard(onClick = onEdit) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = Icons.Rounded.Description,
                tint = if (calibrated) BrandBlue else AppInkSecondary,
                background = if (calibrated) BrandBlue.copy(alpha = 0.10f) else AppSurfaceMuted,
                size = 42.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    paper.title.ifBlank { "未命名答题卡" },
                    style = MaterialTheme.typography.titleMedium,
                    color = AppInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    summary.metaLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    summary.optionLine,
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "更多操作",
                        tint = AppInkSecondary
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    DropdownMenuItem(
                        text = { Text("编辑", style = MaterialTheme.typography.bodyMedium) },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = null,
                                tint = AppInkSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Text(
                                "删除",
                                style = MaterialTheme.typography.bodyMedium,
                                color = AppDanger
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = null,
                                tint = AppDanger,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        onClick = {
                            menuExpanded = false
                            onDelete()
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatusBadge(
                text = if (calibrated) "已校准" else "待校准",
                tone = if (calibrated) BadgeTone.Success else BadgeTone.Warning,
                icon = if (calibrated) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber
            )
            Spacer(Modifier.weight(1f))
            if (calibrated) {
                SecondaryButton(
                    text = "重新校准",
                    onClick = onCalibrate,
                    icon = Icons.Rounded.Tune
                )
            } else {
                PrimaryButton(
                    text = "校准答题卡",
                    onClick = onCalibrate,
                    icon = Icons.Rounded.Tune
                )
            }
        }
    }
}

// ── 班级 Tab ──────────────────────────────────────────────────────────────

@Composable
private fun ClassesTab(
    classes: List<Class>,
    onClassClick: (Class) -> Unit,
    onCreateClass: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 6.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (classes.isEmpty()) {
            item(key = "classes_empty") {
                EmptyState(
                    icon = Icons.Rounded.Groups,
                    title = "还没有班级",
                    subtitle = "创建班级后即可导入学生名单、管理考试，并开始实时批改。",
                    action = {
                        PrimaryButton(
                            text = "新建班级",
                            onClick = onCreateClass,
                            icon = Icons.Rounded.Add,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                )
            }
        } else {
            item(key = "classes_header") {
                SectionHeader(
                    title = "我的班级",
                    subtitle = "共 ${classes.size} 个班级 · 点击进入管理学生与考试"
                )
            }
            items(classes, key = { it.id }) { cls ->
                ClassCard(cls = cls, onClick = { onClassClick(cls) })
            }
        }
    }
}

@Composable
private fun ClassCard(
    cls: Class,
    onClick: () -> Unit
) {
    AppCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = Icons.Rounded.School,
                tint = BrandTeal,
                background = BrandTeal.copy(alpha = 0.10f),
                size = 44.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    cls.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = AppInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "创建于 ${formatDateText(cls.createdAt)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted
                )
                Spacer(Modifier.height(3.dp))
                Text(
                    "管理学生与考试",
                    style = MaterialTheme.typography.labelMedium,
                    color = BrandBlue
                )
            }
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = AppInkMuted,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

// ── 新建班级对话框 ────────────────────────────────────────────────────────

@Composable
private fun CreateClassDialog(
    name: String,
    error: String?,
    creating: Boolean,
    onNameChange: (String) -> Unit,
    onCreate: () -> Unit,
    onDismiss: () -> Unit
) {
    val trimmed = name.trim()
    AlertDialog(
        onDismissRequest = { if (!creating) onDismiss() },
        containerColor = AppSurface,
        shape = RoundedCornerShape(22.dp),
        title = {
            Column {
                Text(
                    "新建班级",
                    style = MaterialTheme.typography.titleLarge,
                    color = AppInk
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "班级用于管理学生名单与考试记录",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted
                )
            }
        },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = onNameChange,
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("班级名称") },
                    placeholder = { Text("例如：高一（3）班") },
                    singleLine = true,
                    enabled = !creating,
                    isError = error != null,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (!creating) onCreate() }),
                    supportingText = {
                        if (error != null) {
                            Text(error, color = AppDanger)
                        } else {
                            Text("${trimmed.length}/20 字", color = AppInkMuted)
                        }
                    }
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onCreate,
                enabled = !creating,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = BrandBlue,
                    contentColor = Color.White,
                    disabledContainerColor = AppBorder,
                    disabledContentColor = AppInkMuted
                )
            ) {
                if (creating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = Color.White
                    )
                    Spacer(Modifier.width(6.dp))
                }
                Text(if (creating) "创建中" else "创建")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !creating) {
                Text("取消", color = AppInkSecondary)
            }
        }
    )
}
