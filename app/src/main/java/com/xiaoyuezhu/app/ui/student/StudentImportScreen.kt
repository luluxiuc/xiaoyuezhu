package com.xiaoyuezhu.app.ui.student

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Checklist
import androidx.compose.material.icons.rounded.ContentPaste
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.School
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoyuezhu.app.domain.imports.ImportIssue
import com.xiaoyuezhu.app.domain.imports.ImportedStudent
import com.xiaoyuezhu.app.domain.imports.StudentImportPreview
import com.xiaoyuezhu.app.ui.components.AppCard
import com.xiaoyuezhu.app.ui.components.AppTopBar
import com.xiaoyuezhu.app.ui.components.BadgeTone
import com.xiaoyuezhu.app.ui.components.BannerTone
import com.xiaoyuezhu.app.ui.components.EmptyState
import com.xiaoyuezhu.app.ui.components.IconBadge
import com.xiaoyuezhu.app.ui.components.InfoBanner
import com.xiaoyuezhu.app.ui.components.LoadingState
import com.xiaoyuezhu.app.ui.components.PrimaryButton
import com.xiaoyuezhu.app.ui.components.SecondaryButton
import com.xiaoyuezhu.app.ui.components.SectionHeader
import com.xiaoyuezhu.app.ui.components.StatTile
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
import com.xiaoyuezhu.app.ui.theme.AppSuccessSoft
import com.xiaoyuezhu.app.ui.theme.AppSurface
import com.xiaoyuezhu.app.ui.theme.AppSurfaceMuted
import com.xiaoyuezhu.app.ui.theme.BrandBlue
import com.xiaoyuezhu.app.ui.theme.BrandTeal
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

private val PICK_MIME_TYPES = arrayOf(
    "text/*",
    "text/csv",
    "text/comma-separated-values",
    "application/csv",
    "application/vnd.ms-excel",
    "application/octet-stream",
)

/** 名单文件大小上限：99 行名单远小于该值，避免误选大文件导致内存问题。 */
private const val MAX_IMPORT_FILE_BYTES = 2 * 1024 * 1024

private sealed interface PickedFile {
    data class Success(val bytes: ByteArray, val name: String?) : PickedFile
    data class TooLarge(val name: String?) : PickedFile
    data object Failed : PickedFile
}

@Composable
fun StudentImportScreen(
    classId: String,
    onNavigateBack: () -> Unit,
    onImported: () -> Unit,
    viewModel: StudentImportViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    // 成功页展示片刻后自动返回；用一次性标记避免“完成”按钮与自动返回重复触发 popBackStack。
    val returned = remember { mutableStateOf(false) }
    val finish: () -> Unit = {
        if (!returned.value) {
            returned.value = true
            onImported()
        }
    }

    LaunchedEffect(classId) { viewModel.load(classId) }

    LaunchedEffect(uiState.imported) {
        if (uiState.imported) {
            delay(1200)
            finish()
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        viewModel.beginFileLoad()
        scope.launch {
            when (val picked = readPickedFile(context, uri)) {
                is PickedFile.Success -> viewModel.loadBytes(picked.bytes, picked.name)
                is PickedFile.TooLarge -> viewModel.onFileReadError(
                    "文件过大（超过 2 MB），请确认选择的是名单 CSV / TXT 文件"
                )
                PickedFile.Failed -> viewModel.onFileReadError(
                    "无法读取所选文件，请重试，或直接将内容粘贴到下方输入框"
                )
            }
        }
    }

    val pickFile: () -> Unit = {
        if (uiState.loaded && !uiState.classNotFound && !uiState.loadingFile && !uiState.importing) {
            filePicker.launch(PICK_MIME_TYPES)
        }
    }

    Scaffold(
        containerColor = AppBackground,
        topBar = {
            AppTopBar(
                title = "导入学生",
                subtitle = if (uiState.className.isNotBlank()) "导入到「${uiState.className}」" else "批量导入学生名单",
                onBack = {
                    when {
                        uiState.imported -> finish()
                        !uiState.importing -> onNavigateBack()
                    }
                },
            )
        },
        bottomBar = {
            if (uiState.loaded && !uiState.classNotFound && uiState.loadError == null && !uiState.imported) {
                ImportActionBar(
                    uiState = uiState,
                    onImport = viewModel::importStudents,
                )
            }
        },
    ) { innerPadding ->
        val contentModifier = Modifier
            .fillMaxSize()
            .padding(innerPadding)
        when {
            uiState.imported -> Box(contentModifier, contentAlignment = Alignment.Center) {
                ImportSuccessView(
                    uiState = uiState,
                    onDone = finish,
                )
            }

            !uiState.loaded -> Box(contentModifier, contentAlignment = Alignment.Center) {
                LoadingState("正在加载班级信息…")
            }

            uiState.classNotFound -> Box(contentModifier, contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Rounded.School,
                    title = "班级不存在",
                    subtitle = "该班级可能已被删除，无法导入学生。",
                    action = { SecondaryButton(text = "返回", onClick = onNavigateBack) },
                )
            }

            uiState.loadError != null -> Box(contentModifier, contentAlignment = Alignment.Center) {
                EmptyState(
                    icon = Icons.Rounded.ErrorOutline,
                    title = "加载失败",
                    subtitle = uiState.loadError ?: "请稍后重试",
                    action = {
                        SecondaryButton(
                            text = "重试",
                            onClick = { viewModel.load(classId, force = true) },
                        )
                    },
                )
            }

            else -> StudentImportContent(
                uiState = uiState,
                onPickFile = pickFile,
                onTextChange = viewModel::updateText,
                onClear = viewModel::clearText,
                onPaste = {
                    val clip = clipboard.getText()?.text?.trim().orEmpty()
                    if (clip.isNotEmpty()) {
                        val current = uiState.text
                        val merged = if (current.isBlank()) clip else current.trimEnd() + "\n" + clip
                        viewModel.updateText(merged)
                    }
                },
            )
        }
    }
}

@Composable
private fun StudentImportContent(
    uiState: StudentImportUiState,
    onPickFile: () -> Unit,
    onTextChange: (String) -> Unit,
    onClear: () -> Unit,
    onPaste: () -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "guide") { ImportGuideCard(uiState) }
        item(key = "file") {
            FilePickCard(
                uiState = uiState,
                enabled = uiState.loaded && !uiState.importing && !uiState.loadingFile,
                onPickFile = onPickFile,
            )
        }
        item(key = "paste") {
            PasteCard(
                uiState = uiState,
                onTextChange = onTextChange,
                onClear = onClear,
                onPaste = onPaste,
            )
        }
        item(key = "preview-header") {
            SectionHeader(
                title = "导入预览",
                subtitle = previewSubtitle(uiState),
                modifier = Modifier.padding(top = 4.dp),
            )
        }
        if (uiState.text.isBlank()) {
            item(key = "preview-empty") {
                AppCard(
                    modifier = Modifier.fillMaxWidth(),
                    contentPadding = PaddingValues(0.dp),
                ) {
                    EmptyState(
                        icon = Icons.Rounded.Checklist,
                        title = "暂无预览",
                        subtitle = "粘贴名单或选择文件后，将在这里逐行校验，并显示可导入的学生。",
                    )
                }
            }
        } else {
            item(key = "preview-summary") { PreviewSummaryCard(uiState.preview) }
            if (uiState.preview.duplicateNames.isNotEmpty()) {
                item(key = "preview-dup") {
                    InfoBanner(
                        text = "存在重名：${uiState.preview.duplicateNames.joinToString("、")}。重名仅作提示，不会阻止导入；请确认是否为不同学生。",
                        tone = BannerTone.Warning,
                    )
                }
            }
            if (uiState.preview.issues.isNotEmpty()) {
                item(key = "preview-issues") { StudentIssuesCard(uiState.preview.issues) }
            }
            if (uiState.preview.students.isNotEmpty()) {
                item(key = "preview-list") {
                    PreviewListCard(
                        students = uiState.preview.students,
                        duplicateNames = uiState.preview.duplicateNames,
                    )
                }
            }
            item(key = "preview-foot") {
                Text(
                    text = "以上为本地校验结果，点击底部「导入」后才会写入班级名单；仓库会在事务内再次校验学号与姓名。",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
        }
    }
}

// ── 导入说明卡 ──────────────────────────────────────────────────────────

@Composable
private fun ImportGuideCard(uiState: StudentImportUiState) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(icon = Icons.Rounded.Description, size = 42.dp, iconSize = 22.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "导入说明",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppInk,
                )
                Text(
                    text = "每行一名学生，支持 CSV / TXT 文件或直接粘贴",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        FormatRow(sample = "01 张三", description = "学号 + 空格 + 姓名")
        Spacer(Modifier.height(8.dp))
        FormatRow(sample = "02,李四", description = "学号,姓名（英文逗号、中文逗号或 Tab 均可）")
        Spacer(Modifier.height(8.dp))
        FormatRow(sample = "王五", description = "仅姓名：自动分配最小可用学号（01–99）")
        Spacer(Modifier.height(12.dp))
        HorizontalDivider(color = AppBorder)
        Spacer(Modifier.height(12.dp))
        RuleRow("学号固定 2 位，范围 01–99；00 为保留号，不可使用")
        RuleRow("已有学生或已有历史成绩的学号会被阻止，不能复用")
        RuleRow("姓名必填、最多 20 个字；重名只提示，不阻止导入")
        RuleRow("也支持「姓名,学号」与从表格复制的 Tab 分隔文本")
        Spacer(Modifier.height(10.dp))
        InfoBanner(
            text = rosterSummary(uiState),
            tone = BannerTone.Info,
        )
    }
}

private fun rosterSummary(uiState: StudentImportUiState): String {
    val roster = if (uiState.existingCount > 0) {
        "当前班级已有 ${uiState.existingCount} 名学生"
    } else {
        "当前班级还没有学生"
    }
    val history = if (uiState.historicalIds.isNotEmpty()) {
        "；${uiState.historicalIds.size} 个学号存在历史成绩，不可复用"
    } else {
        ""
    }
    return "$roster$history。导入只追加新学生，不会覆盖或重排已有学号。"
}

@Composable
private fun FormatRow(sample: String, description: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Surface(
            shape = RoundedCornerShape(8.dp),
            color = AppSurfaceMuted,
            border = BorderStroke(1.dp, AppBorder),
        ) {
            Text(
                text = sample,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Medium,
                ),
                color = AppInk,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = description,
            style = MaterialTheme.typography.bodySmall,
            color = AppInkSecondary,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun RuleRow(text: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            modifier = Modifier
                .padding(top = 6.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(BrandBlue)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = AppInkSecondary,
            lineHeight = 18.sp,
        )
    }
}

// ── 从文件导入 ──────────────────────────────────────────────────────────

@Composable
private fun FilePickCard(
    uiState: StudentImportUiState,
    enabled: Boolean,
    onPickFile: () -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = Icons.Rounded.FolderOpen,
                tint = BrandTeal,
                background = AppSuccessSoft,
                size = 42.dp,
                iconSize = 22.dp,
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = "从文件导入",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppInk,
                )
                Text(
                    text = "选择 CSV 或 TXT 文件，自动识别 UTF-8 / GBK 编码",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        SecondaryButton(
            text = if (uiState.loadingFile) "正在读取文件…" else "从文件选择 CSV/TXT",
            onClick = onPickFile,
            modifier = Modifier.fillMaxWidth(),
            enabled = enabled && !uiState.loadingFile,
            icon = Icons.Rounded.FolderOpen,
        )
        uiState.fileName?.let { name ->
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = AppSuccess,
                    modifier = Modifier.size(15.dp),
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    text = "已读取：$name",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

// ── 粘贴名单 ────────────────────────────────────────────────────────────

@Composable
private fun PasteCard(
    uiState: StudentImportUiState,
    onTextChange: (String) -> Unit,
    onClear: () -> Unit,
    onPaste: () -> Unit,
) {
    AppCard(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "粘贴名单",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppInk,
                )
                Text(
                    text = "每行一名学生；可直接从表格或聊天记录粘贴",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            if (uiState.text.isNotBlank()) {
                TextButton(
                    onClick = onClear,
                    enabled = !uiState.importing,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text(
                        text = "清空",
                        style = MaterialTheme.typography.labelMedium,
                        color = if (uiState.importing) AppInkMuted else AppInkSecondary,
                    )
                }
            }
            TextButton(
                onClick = onPaste,
                enabled = !uiState.importing,
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Icon(
                    Icons.Rounded.ContentPaste,
                    contentDescription = null,
                    modifier = Modifier.size(15.dp),
                    tint = if (uiState.importing) AppInkMuted else BrandBlue,
                )
                Spacer(Modifier.width(3.dp))
                Text(
                    text = "粘贴",
                    style = MaterialTheme.typography.labelMedium,
                    color = if (uiState.importing) AppInkMuted else BrandBlue,
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = uiState.text,
            onValueChange = onTextChange,
            modifier = Modifier.fillMaxWidth(),
            enabled = !uiState.importing,
            placeholder = {
                Text(
                    text = "01 张三\n02,李四\n王五",
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppInkMuted,
                    lineHeight = 22.sp,
                )
            },
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = AppInk,
                lineHeight = 22.sp,
            ),
            shape = RoundedCornerShape(12.dp),
            minLines = 6,
            maxLines = 10,
        )
    }
}

// ── 预览：统计 / 问题行 / 名单 ──────────────────────────────────────────

@Composable
private fun PreviewSummaryCard(preview: StudentImportPreview) {
    val hasIssues = preview.issues.isNotEmpty()
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            StatTile(
                label = "可导入",
                value = preview.students.size.toString(),
                modifier = Modifier.weight(1f),
                valueColor = BrandBlue,
                icon = Icons.Rounded.CheckCircle,
            )
            StatDivider()
            StatTile(
                label = "自动分配",
                value = preview.autoAssignedCount.toString(),
                modifier = Modifier.weight(1f),
                valueColor = BrandTeal,
                icon = Icons.Rounded.AutoAwesome,
            )
            StatDivider()
            StatTile(
                label = "问题行",
                value = preview.issues.size.toString(),
                modifier = Modifier.weight(1f),
                valueColor = if (hasIssues) AppDanger else AppSuccess,
                icon = if (hasIssues) Icons.Rounded.ErrorOutline else Icons.Rounded.CheckCircle,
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

@Composable
private fun StudentIssuesCard(issues: List<ImportIssue>) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        containerColor = AppDangerSoft,
        borderColor = AppDanger.copy(alpha = 0.28f),
        contentPadding = PaddingValues(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.ErrorOutline,
                contentDescription = null,
                tint = AppDanger,
                modifier = Modifier.size(18.dp),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "有 ${issues.size} 行需要修正",
                style = MaterialTheme.typography.titleSmall,
                color = AppDanger,
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = "问题行不会导入",
                style = MaterialTheme.typography.bodySmall,
                color = AppDanger.copy(alpha = 0.8f),
            )
        }
        Spacer(Modifier.height(6.dp))
        issues.forEachIndexed { index, issue ->
            if (index > 0) {
                HorizontalDivider(
                    color = AppDanger.copy(alpha = 0.15f),
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            }
            IssueRow(issue)
        }
    }
}

@Composable
private fun IssueRow(issue: ImportIssue) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Surface(
            shape = RoundedCornerShape(6.dp),
            color = AppDanger.copy(alpha = 0.12f),
        ) {
            Text(
                text = "第 ${issue.lineNumber} 行",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.SemiBold,
                color = AppDanger,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
        Spacer(Modifier.width(8.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = issue.message,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = AppDanger,
                lineHeight = 18.sp,
            )
            if (issue.raw.isNotBlank()) {
                Text(
                    text = "原文：${issue.raw}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
    }
}

@Composable
private fun PreviewListCard(
    students: List<ImportedStudent>,
    duplicateNames: List<String>,
) {
    val duplicateSet = duplicateNames.toSet()
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(0.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "预览名单",
                style = MaterialTheme.typography.titleSmall,
                color = AppInk,
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "共 ${students.size} 人",
                style = MaterialTheme.typography.bodySmall,
                color = AppInkMuted,
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "按导入顺序",
                style = MaterialTheme.typography.bodySmall,
                color = AppInkMuted,
            )
        }
        HorizontalDivider(color = AppBorder)
        students.forEachIndexed { index, student ->
            PreviewStudentRow(
                student = student,
                isDuplicateName = student.name in duplicateSet,
            )
            if (index < students.lastIndex) {
                HorizontalDivider(
                    color = AppBorder.copy(alpha = 0.7f),
                    modifier = Modifier.padding(start = 60.dp),
                )
            }
        }
    }
}

@Composable
private fun PreviewStudentRow(
    student: ImportedStudent,
    isDuplicateName: Boolean,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        StudentIdBadge(id = student.id, size = 38.dp)
        Spacer(Modifier.width(10.dp))
        Text(
            text = student.name,
            style = MaterialTheme.typography.bodyLarge,
            fontWeight = FontWeight.Medium,
            color = AppInk,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        if (isDuplicateName) {
            Spacer(Modifier.width(6.dp))
            StatusBadge(text = "重名", tone = BadgeTone.Warning)
        }
        if (student.idWasAuto) {
            Spacer(Modifier.width(6.dp))
            StatusBadge(text = "自动分配", tone = BadgeTone.Info)
        }
    }
}

@Composable
private fun StudentIdBadge(
    id: String,
    modifier: Modifier = Modifier,
    size: Dp = 38.dp,
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(11.dp))
            .background(AppInfoSoft)
            .border(1.dp, BrandBlue.copy(alpha = 0.16f), RoundedCornerShape(11.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = id,
            color = BrandBlue,
            fontWeight = FontWeight.Bold,
            fontSize = 15.sp,
            letterSpacing = 0.5.sp,
            maxLines = 1,
        )
    }
}

// ── 导入成功页 ──────────────────────────────────────────────────────────

@Composable
private fun ImportSuccessView(
    uiState: StudentImportUiState,
    onDone: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            modifier = Modifier
                .size(88.dp)
                .clip(CircleShape)
                .background(AppSuccessSoft),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = AppSuccess,
                modifier = Modifier.size(48.dp),
            )
        }
        Spacer(Modifier.height(20.dp))
        Text(
            text = "导入成功",
            style = MaterialTheme.typography.headlineSmall,
            color = AppInk,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "已将 ${uiState.importedCount} 名学生导入" +
                if (uiState.className.isNotBlank()) "「${uiState.className}」" else "",
            style = MaterialTheme.typography.bodyLarge,
            color = AppInkSecondary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = "已有学生与历史成绩不受影响，学号不会重排。",
            style = MaterialTheme.typography.bodySmall,
            color = AppInkMuted,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(28.dp))
        PrimaryButton(
            text = "完成，返回班级",
            onClick = onDone,
            modifier = Modifier.fillMaxWidth(),
            icon = Icons.Rounded.CheckCircle,
        )
        Spacer(Modifier.height(8.dp))
        Text(
            text = "即将自动返回…",
            style = MaterialTheme.typography.bodySmall,
            color = AppInkMuted,
        )
    }
}

// ── 底部导入栏 ──────────────────────────────────────────────────────────

@Composable
private fun ImportActionBar(
    uiState: StudentImportUiState,
    onImport: () -> Unit,
) {
    Surface(color = AppSurface, shadowElevation = 14.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            uiState.error?.let { message ->
                InfoBanner(text = message, tone = BannerTone.Danger)
                Spacer(Modifier.height(10.dp))
            }
            PrimaryButton(
                text = when {
                    uiState.importing -> "正在导入…"
                    uiState.preview.canImport -> "导入 ${uiState.preview.students.size} 名学生"
                    else -> "导入学生"
                },
                onClick = onImport,
                modifier = Modifier.fillMaxWidth(),
                enabled = uiState.preview.canImport && !uiState.importing && uiState.loaded && !uiState.loadingFile,
                loading = uiState.importing,
                icon = Icons.Rounded.CheckCircle,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = importHint(uiState),
                style = MaterialTheme.typography.bodySmall,
                color = AppInkMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private fun importHint(uiState: StudentImportUiState): String = when {
    uiState.loadingFile -> "正在读取文件…"
    uiState.importing -> "正在写入学生名单，请稍候…"
    uiState.text.isBlank() -> "请先粘贴名单或选择 CSV / TXT 文件"
    uiState.preview.issues.isNotEmpty() -> "还有 ${uiState.preview.issues.size} 行问题需要修正，修正后才能导入"
    uiState.preview.students.isEmpty() -> "没有可导入的有效学生"
    else -> "导入后将追加到现有名单，不会覆盖已有学生；重名仅提示，不阻止导入"
}

private fun previewSubtitle(uiState: StudentImportUiState): String = when {
    uiState.text.isBlank() -> "粘贴或选择文件后，实时校验并预览"
    uiState.preview.issues.isNotEmpty() -> "发现 ${uiState.preview.issues.size} 行问题，修正后即可导入"
    uiState.preview.students.isEmpty() -> "未识别到有效学生"
    else -> "已识别 ${uiState.preview.students.size} 名可导入学生"
}

// ── 文件读取 ────────────────────────────────────────────────────────────

private suspend fun readPickedFile(context: Context, uri: Uri): PickedFile = withContext(Dispatchers.IO) {
    try {
        val name = queryDisplayName(context, uri)
        val stream = context.contentResolver.openInputStream(uri)
        if (stream == null) {
            PickedFile.Failed
        } else {
            stream.use { input ->
                val out = ByteArrayOutputStream()
                val chunk = ByteArray(8 * 1024)
                var total = 0
                var tooLarge = false
                while (true) {
                    val read = input.read(chunk)
                    if (read < 0) break
                    total += read
                    if (total > MAX_IMPORT_FILE_BYTES) {
                        tooLarge = true
                        break
                    }
                    out.write(chunk, 0, read)
                }
                if (tooLarge) PickedFile.TooLarge(name) else PickedFile.Success(out.toByteArray(), name)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        PickedFile.Failed
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String? = runCatching {
    context.contentResolver.query(
        uri,
        arrayOf(OpenableColumns.DISPLAY_NAME),
        null,
        null,
        null,
    )?.use { cursor ->
        val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
    }
}.getOrNull()
