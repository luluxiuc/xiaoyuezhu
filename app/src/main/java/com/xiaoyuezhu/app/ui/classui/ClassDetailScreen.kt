package com.xiaoyuezhu.app.ui.classui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Assignment
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.PersonAdd
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoyuezhu.app.domain.model.Exam
import com.xiaoyuezhu.app.domain.model.ExamStatus
import com.xiaoyuezhu.app.domain.model.Student
import com.xiaoyuezhu.app.ui.components.AppCard
import com.xiaoyuezhu.app.ui.components.AppTopBar
import com.xiaoyuezhu.app.ui.components.BadgeTone
import com.xiaoyuezhu.app.ui.components.BannerTone
import com.xiaoyuezhu.app.ui.components.ConfirmDialog
import com.xiaoyuezhu.app.ui.components.EmptyState
import com.xiaoyuezhu.app.ui.components.IconBadge
import com.xiaoyuezhu.app.ui.components.InfoBanner
import com.xiaoyuezhu.app.ui.components.LoadingState
import com.xiaoyuezhu.app.ui.components.PillTabs
import com.xiaoyuezhu.app.ui.components.PrimaryButton
import com.xiaoyuezhu.app.ui.components.SecondaryButton
import com.xiaoyuezhu.app.ui.components.StatTile
import com.xiaoyuezhu.app.ui.components.StatusBadge
import com.xiaoyuezhu.app.ui.theme.AppBackground
import com.xiaoyuezhu.app.ui.theme.AppBorder
import com.xiaoyuezhu.app.ui.theme.AppDanger
import com.xiaoyuezhu.app.ui.theme.AppInfoSoft
import com.xiaoyuezhu.app.ui.theme.AppInk
import com.xiaoyuezhu.app.ui.theme.AppInkMuted
import com.xiaoyuezhu.app.ui.theme.AppInkSecondary
import com.xiaoyuezhu.app.ui.theme.AppSuccess
import com.xiaoyuezhu.app.ui.theme.AppSuccessSoft
import com.xiaoyuezhu.app.ui.theme.AppSurface
import com.xiaoyuezhu.app.ui.theme.BrandBlue
import com.xiaoyuezhu.app.ui.theme.BrandTeal
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@Composable
fun ClassDetailScreen(
    classId: String,
    onNavigateBack: () -> Unit,
    onNavigateToExam: (String) -> Unit,
    onNavigateToImport: (String) -> Unit,
    viewModel: ClassDetailViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(classId) { viewModel.loadClass(classId) }

    LaunchedEffect(uiState.message) {
        val message = uiState.message ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
        viewModel.consumeMessage()
    }

    LaunchedEffect(uiState.classDeleted) {
        if (uiState.classDeleted) {
            viewModel.consumeClassDeleted()
            onNavigateBack()
        }
    }

    Scaffold(
        containerColor = AppBackground,
        topBar = {
            AppTopBar(
                title = uiState.className.ifBlank { "班级详情" },
                subtitle = "学生名单与考试记录",
                onBack = onNavigateBack,
                actions = {
                    if (!uiState.loading && !uiState.notFound && uiState.loadError == null) {
                        IconButton(onClick = { viewModel.requestDeleteClass() }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "删除班级",
                                tint = AppDanger,
                            )
                        }
                    }
                },
            )
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            ) { data ->
                Snackbar(
                    snackbarData = data,
                    shape = RoundedCornerShape(12.dp),
                    containerColor = if (uiState.messageIsError) AppDanger else AppInk,
                    contentColor = Color.White,
                )
            }
        },
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
        when {
            uiState.loading -> Box(contentModifier, contentAlignment = Alignment.Center) {
                LoadingState("正在加载班级…")
            }

            uiState.notFound -> Box(contentModifier, contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Rounded.School,
                    title = "班级不存在",
                    subtitle = "该班级可能已被删除，返回首页查看其他班级。",
                    action = { SecondaryButton(text = "返回", onClick = onNavigateBack) },
                )
            }

            uiState.loadError != null -> Box(contentModifier, contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Rounded.ErrorOutline,
                    title = "加载失败",
                    subtitle = uiState.loadError ?: "请稍后重试",
                    action = { SecondaryButton(text = "重试", onClick = viewModel::retryLoad) },
                )
            }

            else -> ClassDetailContent(
                uiState = uiState,
                viewModel = viewModel,
                onNavigateToImport = onNavigateToImport,
                onNavigateToExam = onNavigateToExam,
            )
        }
    }

    // ── 添加学生 ──────────────────────────────────────────────────────────
    uiState.addForm?.let { form ->
        StudentFormDialog(
            title = "添加学生",
            subtitle = "学号固定 2 位（01–99），保存时自动补零",
            icon = Icons.Rounded.PersonAdd,
            id = form.id,
            onIdChange = viewModel::updateAddId,
            idEnabled = true,
            idSupporting = "2 位数字，范围 01–99；00 为保留号",
            idLocked = false,
            name = form.name,
            onNameChange = viewModel::updateAddName,
            warning = null,
            error = form.error,
            saving = form.saving,
            confirmText = "添加",
            onConfirm = viewModel::saveAddStudent,
            onDismiss = viewModel::cancelAddStudent,
        )
    }

    // ── 编辑学生 ──────────────────────────────────────────────────────────
    uiState.editForm?.let { form ->
        StudentFormDialog(
            title = "编辑学生",
            subtitle = if (form.idLocked) "该学生已有历史成绩，学号不可修改" else "可修改学号与姓名",
            icon = Icons.Rounded.Edit,
            id = form.id,
            onIdChange = viewModel::updateEditId,
            idEnabled = !form.idLocked,
            idSupporting = if (form.idLocked) "已有历史成绩，学号已锁定" else "2 位数字，范围 01–99；保存时自动补零",
            idLocked = form.idLocked,
            name = form.name,
            onNameChange = viewModel::updateEditName,
            warning = if (form.idLocked) {
                "该学生已有历史成绩，学号不可修改；修改姓名不会影响已保存的成绩与姓名快照。"
            } else {
                null
            },
            error = form.error,
            saving = form.saving,
            confirmText = "保存",
            onConfirm = viewModel::saveEditStudent,
            onDismiss = viewModel::cancelEditStudent,
        )
    }

    // ── 删除学生确认 ──────────────────────────────────────────────────────
    uiState.deleteTarget?.let { student ->
        val hasGrades = student.id in uiState.historicalIds
        ConfirmDialog(
            title = "删除学生",
            message = buildString {
                append("确定删除学生 ${student.id} ${student.name} 吗？\n\n")
                if (hasGrades) {
                    append("该学生已有历史成绩：删除后历史成绩与原姓名快照会保留，学号 ${student.id} 不可被新学生复用；其他学生学号不会重排。")
                } else {
                    append("该学生暂无历史成绩：删除后空出的学号 ${student.id} 可被新学生使用；其他学生学号不会重排。")
                }
                uiState.deleteError?.let { append("\n\n删除失败：$it") }
            },
            onConfirm = viewModel::confirmDeleteStudent,
            onDismiss = viewModel::cancelDeleteStudent,
            confirmText = if (uiState.deletingStudent) "删除中…" else "删除",
            dismissText = "取消",
            destructive = true,
        )
    }

    // ── 删除班级确认（级联警告）───────────────────────────────────────────
    if (uiState.showDeleteClass) {
        ConfirmDialog(
            title = "删除班级",
            message = buildString {
                append("确定删除班级「${uiState.className.ifBlank { "未命名班级" }}」吗？\n\n")
                append("将同时删除该班级下的 ${uiState.students.size} 名学生、${uiState.exams.size} 场考试及全部成绩，且无法恢复。")
                uiState.classDeleteError?.let { append("\n\n删除失败：$it") }
            },
            onConfirm = viewModel::confirmDeleteClass,
            onDismiss = viewModel::cancelDeleteClass,
            confirmText = if (uiState.deletingClass) "删除中…" else "删除班级",
            dismissText = "取消",
            destructive = true,
        )
    }
}

@Composable
private fun ClassDetailContent(
    uiState: ClassDetailUiState,
    viewModel: ClassDetailViewModel,
    onNavigateToImport: (String) -> Unit,
    onNavigateToExam: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "summary") {
            ClassSummaryCard(uiState)
        }
        item(key = "tabs") {
            PillTabs(
                tabs = listOf("学生 (${uiState.students.size})", "考试记录 (${uiState.exams.size})"),
                selectedIndex = uiState.selectedTab,
                onSelect = viewModel::selectTab,
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (uiState.selectedTab == 0) {
            item(key = "student-actions") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    PrimaryButton(
                        text = "导入名单",
                        onClick = { onNavigateToImport(uiState.classId) },
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.UploadFile,
                    )
                    SecondaryButton(
                        text = "添加学生",
                        onClick = viewModel::showAddStudent,
                        modifier = Modifier.weight(1f),
                        icon = Icons.Rounded.PersonAdd,
                    )
                }
            }
            if (uiState.students.isEmpty()) {
                item(key = "students-empty") {
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        EmptyState(
                            icon = Icons.Rounded.People,
                            title = "还没有学生",
                            subtitle = "从名单文件导入可一次添加多位学生，也可以手动添加单个学生。\n学号固定 2 位（01–99），00 为保留号。",
                        )
                    }
                }
            } else {
                items(uiState.students, key = { "student-${it.id}" }) { student ->
                    StudentRow(
                        student = student,
                        hasGrades = student.id in uiState.historicalIds,
                        onEdit = { viewModel.startEditStudent(student) },
                        onDelete = { viewModel.requestDeleteStudent(student) },
                    )
                }
                item(key = "students-hint") {
                    InfoBanner(
                        text = "学号 01–99 固定 2 位，00 为保留号。已有历史成绩的学号不可复用；删除学生不会删除历史成绩，也不会重排其他学号。",
                        tone = BannerTone.Info,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
        } else {
            if (uiState.exams.isEmpty()) {
                item(key = "exams-empty") {
                    AppCard(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(0.dp),
                    ) {
                        EmptyState(
                            icon = Icons.AutoMirrored.Rounded.Assignment,
                            title = "暂无考试记录",
                            subtitle = "完成实时批改并保存成绩后，考试记录会自动出现在这里。",
                            action = {
                                SecondaryButton(
                                    text = "查看学生名单",
                                    onClick = { viewModel.selectTab(0) },
                                )
                            },
                        )
                    }
                }
            } else {
                items(uiState.exams, key = { "exam-${it.id}" }) { exam ->
                    ExamCard(exam = exam, onClick = { onNavigateToExam(exam.id) })
                }
                item(key = "exams-hint") {
                    Text(
                        text = "点击考试卡片可查看成绩分析、易错题与导出 CSV。",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkMuted,
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                    )
                }
            }
        }
    }
}

// ── 概览卡 ──────────────────────────────────────────────────────────────

@Composable
private fun ClassSummaryCard(uiState: ClassDetailUiState) {
    val completedExams = uiState.exams.count { it.status == ExamStatus.COMPLETED }
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = Icons.Rounded.School, size = 46.dp, iconSize = 24.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "班级概览",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppInk,
                )
                Text(
                    text = uiState.createdAt?.let { "创建于 ${formatDate(it)}" } ?: "学生名单与考试记录",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(14.dp))
        HorizontalDivider(color = AppBorder)
        Spacer(Modifier.height(14.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatTile(
                label = "学生人数",
                value = uiState.students.size.toString(),
                modifier = Modifier.weight(1f),
                valueColor = BrandBlue,
                icon = Icons.Rounded.People,
            )
            StatDivider()
            StatTile(
                label = "考试场次",
                value = uiState.exams.size.toString(),
                modifier = Modifier.weight(1f),
                valueColor = BrandTeal,
                icon = Icons.AutoMirrored.Rounded.Assignment,
            )
            StatDivider()
            StatTile(
                label = "已完成",
                value = completedExams.toString(),
                modifier = Modifier.weight(1f),
                valueColor = AppSuccess,
                icon = Icons.Rounded.CheckCircle,
            )
        }
    }
}

@Composable
private fun StatDivider() {
    Box(
        modifier = Modifier
            .width(1.dp)
            .height(34.dp)
            .background(AppBorder)
    )
}

// ── 学生行 ──────────────────────────────────────────────────────────────

@Composable
private fun StudentRow(
    student: Student,
    hasGrades: Boolean,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onEdit,
        contentPadding = PaddingValues(start = 12.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StudentIdBadge(id = student.id, size = 42.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = student.name,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = AppInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (hasGrades) {
                        Spacer(Modifier.width(8.dp))
                        StatusBadge(
                            text = "有成绩",
                            tone = BadgeTone.Success,
                            icon = Icons.Rounded.CheckCircle,
                        )
                    }
                }
                if (hasGrades) {
                    Text(
                        text = "历史成绩已保留 · 学号不可复用",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkMuted,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }
            IconButton(onClick = onEdit) {
                Icon(
                    Icons.Rounded.Edit,
                    contentDescription = "编辑 ${student.name}",
                    tint = AppInkSecondary,
                    modifier = Modifier.size(20.dp),
                )
            }
            IconButton(onClick = onDelete) {
                Icon(
                    Icons.Rounded.DeleteOutline,
                    contentDescription = "删除 ${student.name}",
                    tint = AppDanger,
                    modifier = Modifier.size(20.dp),
                )
            }
        }
    }
}

@Composable
private fun StudentIdBadge(
    id: String,
    modifier: Modifier = Modifier,
    size: Dp = 42.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(AppInfoSoft)
            .border(1.dp, BrandBlue.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = id,
            color = BrandBlue,
            fontWeight = FontWeight.Bold,
            fontSize = 16.sp,
            letterSpacing = 0.5.sp,
            maxLines = 1,
        )
    }
}

// ── 考试卡片 ────────────────────────────────────────────────────────────

@Composable
private fun ExamCard(
    exam: Exam,
    onClick: () -> Unit,
) {
    val completed = exam.status == ExamStatus.COMPLETED
    val total = exam.totalStudents
    val ratio = if (total > 0) (exam.gradedCount.toFloat() / total).coerceIn(0f, 1f) else 0f
    val percent = (ratio * 100).toInt()
    val progressText = if (total > 0) {
        "已批 ${exam.gradedCount}/$total · $percent%"
    } else {
        "已批 0/0"
    }

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onClick,
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = Icons.AutoMirrored.Rounded.Assignment,
                tint = if (completed) AppSuccess else BrandBlue,
                background = if (completed) AppSuccessSoft else AppInfoSoft,
                size = 42.dp,
                iconSize = 21.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = exam.paperTitle.ifBlank { "未命名答题卡" },
                    style = MaterialTheme.typography.titleMedium,
                    color = AppInk,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = formatExamDate(exam.createdAt),
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkMuted,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Spacer(Modifier.width(8.dp))
                    StatusBadge(
                        text = if (completed) "已完成" else "批改中",
                        tone = if (completed) BadgeTone.Success else BadgeTone.Info,
                        icon = if (completed) Icons.Rounded.CheckCircle else null,
                    )
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = progressText,
                style = MaterialTheme.typography.bodySmall,
                color = AppInkSecondary,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "查看成绩",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = BrandBlue,
            )
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = BrandBlue,
                modifier = Modifier.size(16.dp),
            )
        }
        Spacer(Modifier.height(6.dp))
        LinearProgressIndicator(
            progress = { ratio },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50)),
            color = if (completed) AppSuccess else BrandBlue,
            trackColor = AppBorder,
        )
        if (total == 0) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = "班级暂无学生，添加学生后批改进度会自动更新。",
                style = MaterialTheme.typography.bodySmall,
                color = AppInkMuted,
            )
        }
    }
}

// ── 添加 / 编辑学生对话框 ────────────────────────────────────────────────

@Composable
private fun StudentFormDialog(
    title: String,
    subtitle: String,
    icon: ImageVector,
    id: String,
    onIdChange: (String) -> Unit,
    idEnabled: Boolean,
    idSupporting: String,
    idLocked: Boolean,
    name: String,
    onNameChange: (String) -> Unit,
    warning: String?,
    error: String?,
    saving: Boolean,
    confirmText: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    val focusManager = LocalFocusManager.current
    val trimmedName = name.trim()
    val nameLength = trimmedName.codePointCount(0, trimmedName.length)
    val nameTooLong = nameLength > MAX_NAME_LENGTH
    val lockIcon: (@Composable () -> Unit)? = if (idLocked) {
        {
            Icon(
                Icons.Rounded.Lock,
                contentDescription = "学号已锁定",
                tint = AppInkMuted,
                modifier = Modifier.size(18.dp),
            )
        }
    } else {
        null
    }

    Dialog(
        onDismissRequest = { if (!saving) onDismiss() },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(horizontal = 20.dp, vertical = 24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp),
                color = AppSurface,
                tonalElevation = 0.dp,
                shadowElevation = 12.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(20.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconBadge(icon = icon, size = 42.dp, iconSize = 22.dp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleLarge,
                                color = AppInk,
                            )
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = AppInkMuted,
                                modifier = Modifier.padding(top = 2.dp),
                            )
                        }
                    }
                    if (warning != null) {
                        Spacer(Modifier.height(14.dp))
                        InfoBanner(
                            text = warning,
                            tone = if (idLocked) BannerTone.Warning else BannerTone.Info,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    OutlinedTextField(
                        value = id,
                        onValueChange = onIdChange,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = idEnabled && !saving,
                        label = { Text("学号") },
                        placeholder = { Text("如 05") },
                        singleLine = true,
                        shape = RoundedCornerShape(12.dp),
                        supportingText = { Text(idSupporting) },
                        trailingIcon = lockIcon,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Number,
                            imeAction = ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { focusManager.moveFocus(FocusDirection.Down) },
                        ),
                    )
                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = name,
                        onValueChange = onNameChange,
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !saving,
                        label = { Text("姓名") },
                        placeholder = { Text("请输入学生姓名") },
                        singleLine = true,
                        isError = nameTooLong,
                        shape = RoundedCornerShape(12.dp),
                        supportingText = {
                            Text(
                                if (nameTooLong) {
                                    "姓名不能超过 $MAX_NAME_LENGTH 个字（当前 $nameLength 个）"
                                } else {
                                    "最多 $MAX_NAME_LENGTH 个字"
                                }
                            )
                        },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                        keyboardActions = KeyboardActions(
                            onDone = {
                                focusManager.clearFocus()
                                if (!saving) onConfirm()
                            },
                        ),
                    )
                    if (error != null) {
                        Spacer(Modifier.height(4.dp))
                        InfoBanner(text = error, tone = BannerTone.Danger)
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SecondaryButton(
                            text = "取消",
                            onClick = onDismiss,
                            modifier = Modifier.weight(1f),
                            enabled = !saving,
                        )
                        PrimaryButton(
                            text = confirmText,
                            onClick = onConfirm,
                            modifier = Modifier.weight(1f),
                            enabled = !saving,
                            loading = saving,
                        )
                    }
                }
            }
        }
    }
}

// ── 日期格式化 ──────────────────────────────────────────────────────────

private fun formatDate(timestamp: Long): String =
    SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(Date(timestamp))

private fun formatExamDate(timestamp: Long): String {
    val nowYear = Calendar.getInstance().get(Calendar.YEAR)
    val target = Calendar.getInstance().apply { setTimeInMillis(timestamp) }
    val pattern = if (target.get(Calendar.YEAR) == nowYear) "M月d日 HH:mm" else "yyyy年M月d日 HH:mm"
    return SimpleDateFormat(pattern, Locale.CHINA).format(Date(timestamp))
}
