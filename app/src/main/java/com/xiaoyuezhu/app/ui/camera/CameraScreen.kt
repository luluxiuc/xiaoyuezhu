package com.xiaoyuezhu.app.ui.camera

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.util.Size
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.CameraState
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.Observer
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.xiaoyuezhu.app.ui.components.AppCard
import com.xiaoyuezhu.app.ui.components.BadgeTone
import com.xiaoyuezhu.app.ui.components.BannerTone
import com.xiaoyuezhu.app.ui.components.InfoBanner
import com.xiaoyuezhu.app.ui.components.PrimaryButton
import com.xiaoyuezhu.app.ui.components.SecondaryButton
import com.xiaoyuezhu.app.ui.theme.AppDanger
import com.xiaoyuezhu.app.ui.theme.AppDangerSoft
import com.xiaoyuezhu.app.ui.theme.AppInfoSoft
import com.xiaoyuezhu.app.ui.theme.AppInk
import com.xiaoyuezhu.app.ui.theme.AppInkMuted
import com.xiaoyuezhu.app.ui.theme.AppInkSecondary
import com.xiaoyuezhu.app.ui.theme.AppSurface
import com.xiaoyuezhu.app.ui.theme.AppWarning
import com.xiaoyuezhu.app.ui.theme.AppWarningSoft
import com.xiaoyuezhu.app.ui.theme.BrandBlue
import com.xiaoyuezhu.app.ui.theme.SystemBarAppearance
import kotlinx.coroutines.delay
import timber.log.Timber
import java.util.concurrent.Executors

private enum class CameraPermissionState { UNKNOWN, GRANTED, DENIED_CAN_ASK, DENIED_PERMANENT }

/**
 * 相机页：校准答题卡（isCalibration = true）与实时批改共用。
 *
 * 特性：
 * - 纯实时自动识别：无快门按钮；稳定 8 帧自动触发（由 ScanProcessor 负责）；
 * - CameraX Preview 1280x720 + ImageAnalysis 640x480 KEEP_ONLY_LATEST；
 *   分析器运行在独立单线程 executor，绝不占用主线程；每帧 finally 关闭 ImageProxy；
 * - 权限：进入自动请求一次；拒绝展示授权卡片；永久拒绝引导到系统设置；
 * - 绑定失败：展示错误卡片与重试，不静默吞异常；
 * - 校准：答案不一致弹出核对面板（重新校准 / 保持预设答案 / 采用识别结果）；
 * - 批改：重复学号弹出对比面板（保留原成绩并继续 / 用本次覆盖）；
 * - 深色沉浸式取景：四角扫描框、脉冲、扫描线、8 帧进度、底部提示卡。
 */
@Composable
fun CameraScreen(
    classId: String,
    paperId: String,
    isCalibration: Boolean = false,
    onNavigateBack: () -> Unit,
    onCalibrated: () -> Unit,
    onScanComplete: (examId: String, studentId: String) -> Unit,
    viewModel: CameraViewModel = hiltViewModel()
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findActivity() }
    val calibrationMode = isCalibration || uiState.isCalibration
    val pageTitle = if (calibrationMode) "校准答题卡" else "实时批改"

    // 相机页使用白色系统栏图标。离开页面后的恢复由 AppNavHost 的全局 SystemBarAppearance 负责：
    // NavHost 退场动画期间相机仍留在组合中，若在 onDispose 里强行恢复浅色图标，会覆盖
    // 目标页（例如首页深色 Hero 需要 white icons）的样式。
    SystemBarAppearance(dark = true)

    LaunchedEffect(classId, paperId, isCalibration) {
        viewModel.init(classId, paperId, isCalibration)
    }

    // ── 相机权限：检查 / 请求 / 永久拒绝 ─────────────────────────────────
    var permissionState by remember {
        mutableStateOf(
            if (hasCameraPermission(context)) {
                CameraPermissionState.GRANTED
            } else {
                CameraPermissionState.UNKNOWN
            }
        )
    }
    var autoRequested by rememberSaveable { mutableStateOf(false) }
    var requestInFlight by remember { mutableStateOf(false) }

    // 相机绑定状态
    var bindAttempt by remember { mutableStateOf(0) }
    var bindError by remember { mutableStateOf<String?>(null) }
    var cameraReady by remember { mutableStateOf(false) }

    fun evaluateDeniedState(): CameraPermissionState {
        val canAsk = activity?.shouldShowRequestPermissionRationale(Manifest.permission.CAMERA) == true
        return if (canAsk) CameraPermissionState.DENIED_CAN_ASK else CameraPermissionState.DENIED_PERMANENT
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        requestInFlight = false
        if (granted) {
            cameraReady = false
            permissionState = CameraPermissionState.GRANTED
        } else {
            cameraReady = false
            permissionState = evaluateDeniedState()
        }
    }

    val requestCameraPermission: () -> Unit = {
        if (!requestInFlight) {
            requestInFlight = true
            try {
                permissionLauncher.launch(Manifest.permission.CAMERA)
            } catch (e: Exception) {
                Timber.e(e, "请求相机权限失败")
                requestInFlight = false
                permissionState = evaluateDeniedState()
            }
        }
    }

    LaunchedEffect(Unit) {
        // 进入页面自动请求一次；之后由用户点击授权卡片按钮触发。
        if (permissionState != CameraPermissionState.GRANTED && !autoRequested) {
            autoRequested = true
            requestCameraPermission()
        }
    }

    // 从系统设置/权限弹窗返回时刷新权限状态
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val granted = hasCameraPermission(context)
                if (granted) {
                    requestInFlight = false
                    if (permissionState != CameraPermissionState.GRANTED) {
                        cameraReady = false
                    }
                    permissionState = CameraPermissionState.GRANTED
                } else {
                    if (permissionState == CameraPermissionState.GRANTED) {
                        cameraReady = false
                    }
                    if (!requestInFlight && permissionState != CameraPermissionState.UNKNOWN) {
                        permissionState = evaluateDeniedState()
                    }
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val retryCameraBind: () -> Unit = {
        bindError = null
        cameraReady = false
        bindAttempt += 1
    }

    val handleBindError: (String) -> Unit = { message ->
        cameraReady = false
        bindError = message.ifBlank { "无法打开相机，请检查相机是否被其他应用占用" }
    }

    // 保存/跳转中屏蔽系统返回，避免保存事务被取消或重复回调
    val blockBack = uiState.status == ScanStatus.PROCESSING ||
        uiState.status == ScanStatus.SUCCESS ||
        uiState.status == ScanStatus.CALIBRATED
    BackHandler(enabled = blockBack) { /* 忽略返回 */ }

    // 校准成功 / 批改成功：短暂反馈后回调
    LaunchedEffect(uiState.status) {
        when (uiState.status) {
            ScanStatus.CALIBRATED -> {
                delay(900)
                onCalibrated()
            }
            ScanStatus.SUCCESS -> {
                delay(650)
                val latest = viewModel.uiState.value
                onScanComplete(latest.examId, latest.studentId)
            }
            else -> Unit
        }
    }

    // 一次性提示自动消失
    LaunchedEffect(uiState.infoMessage) {
        if (uiState.infoMessage != null) {
            delay(2800)
            viewModel.consumeInfoMessage()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraInk)
    ) {
        when {
            permissionState != CameraPermissionState.GRANTED -> {
                CameraPermissionPage(
                    state = permissionState,
                    requestInFlight = requestInFlight,
                    title = pageTitle,
                    onBack = onNavigateBack,
                    onRequestPermission = requestCameraPermission,
                    onOpenSettings = { openAppSettings(context) }
                )
            }

            bindError != null -> {
                CameraBindErrorPage(
                    title = pageTitle,
                    message = bindError.orEmpty(),
                    onBack = onNavigateBack,
                    onRetry = retryCameraBind
                )
            }

            else -> {
                // 1) CameraX 预览（旋转由 ScanFrameConverter 统一处理，这里不做二次旋转）
                CameraPreview(
                    viewModel = viewModel,
                    lifecycleOwner = lifecycleOwner,
                    bindKey = bindAttempt,
                    onBound = { cameraReady = true },
                    onBindError = handleBindError,
                    modifier = Modifier.fillMaxSize()
                )

                // 2) 取景框 / 扫描线 / 8 帧进度
                CameraOverlay(
                    borderFound = uiState.borderFound,
                    triggerProgress = uiState.triggerProgress,
                    status = uiState.status,
                    modifier = Modifier.fillMaxSize()
                )

                // 3) 顶部与底部渐变遮罩，保证白字可读
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(176.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Black.copy(alpha = 0.74f),
                                    Color.Black.copy(alpha = 0.34f),
                                    Color.Transparent
                                )
                            )
                        )
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(300.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.Black.copy(alpha = 0.44f),
                                    Color.Black.copy(alpha = 0.86f)
                                )
                            )
                        )
                )

                // 4) 顶部栏（返回、标题、步骤徽章）
                CameraTopBar(
                    title = pageTitle,
                    subtitle = if (calibrationMode) {
                        "对准标准卷 · 自动定位气泡并核对答案"
                    } else {
                        "学号与答案自动识别 · 无需快门"
                    },
                    badgeText = stepBadgeText(uiState.status, calibrationMode),
                    badgeTone = stepBadgeTone(uiState.status),
                    onBack = onNavigateBack,
                    backEnabled = !blockBack,
                    modifier = Modifier.align(Alignment.TopCenter)
                )

                // 5) 底部提示卡（+ 保留原成绩后的一次性提示）
                val hint = cameraHintFor(
                    status = uiState.status,
                    isCalibration = calibrationMode,
                    borderFound = uiState.borderFound,
                    triggerProgress = uiState.triggerProgress
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 20.dp)
                        .padding(bottom = 14.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    val info = uiState.infoMessage
                    if (info != null && uiState.status == ScanStatus.SEARCHING) {
                        InfoBanner(text = info, tone = BannerTone.Success)
                        Spacer(Modifier.height(10.dp))
                    }
                    CameraInstructionCard(
                        title = hint.title,
                        message = hint.message,
                        icon = hint.icon,
                        iconTint = hint.iconTint
                    )
                }

                // 6) 遮罩层：启动中 → 处理中 → 成功短暂反馈
                if (!cameraReady) {
                    CameraStartingOverlay(modifier = Modifier.fillMaxSize())
                }
                if (uiState.status == ScanStatus.PROCESSING) {
                    val copy = processingCopy(uiState, calibrationMode)
                    CameraProcessingOverlay(
                        title = copy.first,
                        message = copy.second,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                if (uiState.status == ScanStatus.SUCCESS || uiState.status == ScanStatus.CALIBRATED) {
                    val copy = successCopy(uiState, calibrationMode)
                    CameraSuccessOverlay(
                        title = copy.first,
                        message = copy.second,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        }

        // ── 校准结果核对（ModalBottomSheet）──────────────────────────────
        val review = uiState.review
        val showReviewSheet = review != null &&
            (uiState.status == ScanStatus.CALIBRATION_REVIEW ||
                (uiState.status == ScanStatus.PROCESSING && review != null))
        if (showReviewSheet && review != null) {
            val busy = uiState.status == ScanStatus.PROCESSING
            CalibrationReviewSheet(
                review = review,
                busy = busy,
                onRescan = { viewModel.rescanCalibration() },
                onKeepPreset = { viewModel.applyCalibrationKeepPreset() },
                onUseDetected = { viewModel.applyCalibrationUseDetected() },
                onDismissRequest = { viewModel.rescanCalibration() }
            )
        }

        // ── 重复学号（保留 / 覆盖）───────────────────────────────────────
        val showDuplicateSheet = uiState.status == ScanStatus.DUPLICATE ||
            (uiState.status == ScanStatus.PROCESSING && uiState.pendingSubmission != null)
        if (showDuplicateSheet) {
            val busy = uiState.status == ScanStatus.PROCESSING
            DuplicateGradeSheet(
                studentId = uiState.studentId,
                studentName = uiState.studentName,
                existing = uiState.duplicateGrade,
                pending = uiState.pendingSubmission,
                newScore = uiState.score,
                newTotalScore = uiState.totalScore,
                newCorrectCount = uiState.correctCount,
                newPartialCount = uiState.partialCount,
                newWrongCount = uiState.wrongCount,
                newBlankCount = uiState.blankCount,
                busy = busy,
                onKeepExisting = { viewModel.keepExistingAndContinue() },
                onOverwrite = { viewModel.overwriteGrade() },
                onDismissRequest = { viewModel.keepExistingAndContinue() }
            )
        }

        // ── 错误对话框 ───────────────────────────────────────────────────
        val errorMessage = uiState.errorMessage
        if (errorMessage != null && uiState.status == ScanStatus.ERROR) {
            val initLike = errorMessage.contains("答题卡不存在") ||
                errorMessage.contains("尚未校准") ||
                errorMessage.contains("模板") ||
                errorMessage.contains("校准数据") ||
                errorMessage.contains("初始化") ||
                errorMessage.contains("班级信息缺失")
            CameraErrorDialog(
                title = when {
                    initLike -> "无法开始"
                    calibrationMode -> "校准失败"
                    else -> "扫描失败"
                },
                message = errorMessage,
                retryText = when {
                    initLike -> "重试"
                    calibrationMode -> "重新校准"
                    else -> "重新扫描"
                },
                onRetry = { viewModel.retryAfterError() },
                onDismiss = onNavigateBack
            )
        }
    }
}

// ── CameraX 预览与后台分析 ───────────────────────────────────────────────

/**
 * Preview + ImageAnalysis 绑定。
 * - Preview：1280x720；ImageAnalysis：640x480 + KEEP_ONLY_LATEST；
 * - 分析器在独立单线程 executor 上运行，`proxy.close()` 放在 finally；
 * - 绑定异常一律回调 [onBindError] 展示重试卡片，不静默吞掉；
 * - 离开组合时 unbindAll + 关闭 executor。
 */
@Composable
private fun CameraPreview(
    viewModel: CameraViewModel,
    lifecycleOwner: LifecycleOwner,
    bindKey: Int,
    onBound: () -> Unit,
    onBindError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val previewView = remember {
        PreviewView(context).apply {
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
            scaleType = PreviewView.ScaleType.FILL_CENTER
        }
    }
    val analysisExecutor = remember {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "xy-camera-analysis").apply { isDaemon = true }
        }
    }
    val mainExecutor = remember(context) { ContextCompat.getMainExecutor(context) }

    // 分析线程池生命周期与本组件一致；离开页面即关闭。
    DisposableEffect(Unit) {
        onDispose {
            try {
                analysisExecutor.shutdown()
            } catch (e: Exception) {
                Timber.w(e, "关闭分析线程池失败")
            }
        }
    }

    // 绑定/解绑：bindKey 变化时（重试）先解绑再重新绑定。
    DisposableEffect(lifecycleOwner, bindKey, previewView) {
        var provider: ProcessCameraProvider? = null
        var disposed = false
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (disposed) return@addListener
            try {
                val cameraProvider = future.get()
                provider = cameraProvider
                val preview = Preview.Builder()
                    .setTargetResolution(Size(1280, 720))
                    .build()
                    .also { it.setSurfaceProvider(previewView.surfaceProvider) }
                val analysis = ImageAnalysis.Builder()
                    .setTargetResolution(Size(640, 480))
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .build()
                    .also { imageAnalysis ->
                        imageAnalysis.setAnalyzer(analysisExecutor) { proxy ->
                            try {
                                viewModel.processFrame(proxy)
                            } catch (e: Exception) {
                                Timber.e(e, "分析帧时发生未捕获异常")
                            } finally {
                                proxy.close()
                            }
                        }
                    }
                cameraProvider.unbindAll()
                val camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner,
                    CameraSelector.DEFAULT_BACK_CAMERA,
                    preview,
                    analysis
                )
                // 绑定可能异步失败（相机被占用/被系统禁用等），不能只处理同步异常。
                camera.cameraInfo.cameraState.observe(
                    lifecycleOwner,
                    object : Observer<CameraState> {
                        override fun onChanged(state: CameraState) {
                            if (disposed) return
                            val error = state.error ?: return
                            Timber.w("相机状态异常: code=%d, cause=%s", error.code, error.cause?.message)
                            onBindError(cameraErrorMessage(error.code))
                        }
                    }
                )
                onBound()
            } catch (e: Exception) {
                Timber.e(e, "相机绑定失败")
                onBindError(e.message?.takeIf { it.isNotBlank() } ?: "无法打开相机")
            }
        }, mainExecutor)

        onDispose {
            disposed = true
            val boundProvider = provider
            provider = null
            try {
                boundProvider?.unbindAll()
            } catch (e: Exception) {
                Timber.w(e, "相机解绑失败")
            }
        }
    }

    AndroidView(
        factory = { previewView },
        modifier = modifier
    )
}

// ── 权限页 / 绑定失败页 ─────────────────────────────────────────────────

@Composable
private fun CameraPermissionPage(
    state: CameraPermissionState,
    requestInFlight: Boolean,
    title: String,
    onBack: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val permanent = state == CameraPermissionState.DENIED_PERMANENT
    CameraDarkPage(title = title, onBack = onBack) {
        AppCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = AppSurface,
            borderColor = Color.White.copy(alpha = 0.10f),
            contentPadding = PaddingValues(22.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (permanent) AppWarningSoft else AppInfoSoft,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (permanent) Icons.Rounded.Lock else Icons.Rounded.CameraAlt,
                        contentDescription = null,
                        tint = if (permanent) AppWarning else BrandBlue,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = if (permanent) "相机权限未开启" else "需要相机权限",
                style = MaterialTheme.typography.headlineSmall,
                color = AppInk,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = if (permanent) {
                    "你已拒绝相机权限。请前往系统设置开启「相机」权限，返回本页后会自动开始识别。"
                } else {
                    "校准答题卡与实时批改都需要使用相机。请允许访问相机，所有识别与判分均在本机完成。"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = AppInkSecondary,
                lineHeight = 22.sp
            )
            Spacer(Modifier.height(14.dp))
            PermissionTip(icon = Icons.Rounded.DocumentScanner, text = "无需按快门，对准答题卡自动识别")
            Spacer(Modifier.height(8.dp))
            PermissionTip(icon = Icons.Rounded.Lock, text = "离线识别，照片不会上传或联网")
            Spacer(Modifier.height(18.dp))
            if (permanent) {
                PrimaryButton(
                    text = "前往系统设置",
                    onClick = onOpenSettings,
                    modifier = Modifier.fillMaxWidth(),
                    icon = Icons.Rounded.Settings
                )
            } else {
                PrimaryButton(
                    text = if (requestInFlight) "等待授权…" else "授权使用相机",
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth(),
                    loading = requestInFlight,
                    icon = if (requestInFlight) null else Icons.Rounded.CameraAlt
                )
            }
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = "返回",
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun PermissionTip(icon: ImageVector, text: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, contentDescription = null, tint = AppInkMuted, modifier = Modifier.size(16.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = AppInkSecondary)
    }
}

@Composable
private fun CameraBindErrorPage(
    title: String,
    message: String,
    onBack: () -> Unit,
    onRetry: () -> Unit
) {
    CameraDarkPage(title = title, onBack = onBack) {
        AppCard(
            modifier = Modifier.fillMaxWidth(),
            containerColor = AppSurface,
            borderColor = Color.White.copy(alpha = 0.10f),
            contentPadding = PaddingValues(22.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AppDangerSoft,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = AppDanger,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text(
                text = "相机启动失败",
                style = MaterialTheme.typography.headlineSmall,
                color = AppInk,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = "无法打开相机：${message.ifBlank { "未知错误" }}",
                style = MaterialTheme.typography.bodyMedium,
                color = AppInkSecondary,
                lineHeight = 22.sp
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = "请确认相机未被其他应用占用，或检查系统相机权限；若仍失败，请重启手机后重试。",
                style = MaterialTheme.typography.bodySmall,
                color = AppInkMuted,
                lineHeight = 18.sp
            )
            Spacer(Modifier.height(18.dp))
            PrimaryButton(
                text = "重试",
                onClick = onRetry,
                modifier = Modifier.fillMaxWidth(),
                icon = Icons.Rounded.Refresh
            )
            Spacer(Modifier.height(8.dp))
            SecondaryButton(
                text = "返回",
                onClick = onBack,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

/** 深色沉浸式全屏信息页（权限 / 绑定失败）：顶栏返回 + 居中卡片 + 离线隐私说明。 */
@Composable
private fun CameraDarkPage(
    title: String,
    onBack: () -> Unit,
    content: @Composable () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFF0B1220), Color(0xFF0F172A), Color(0xFF111827))
                )
            )
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp)
                .padding(top = 96.dp, bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            content()
            Spacer(Modifier.height(18.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.50f),
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = "离线识别 · 照片不会上传或联网",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.58f)
                )
            }
        }
        Row(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            CameraBackButton(onClick = onBack)
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

// ── 错误对话框 ───────────────────────────────────────────────────────────

@Composable
private fun CameraErrorDialog(
    title: String,
    message: String,
    retryText: String,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppSurface,
        shape = RoundedCornerShape(24.dp),
        icon = {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = AppDangerSoft,
                modifier = Modifier.size(52.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = AppDanger,
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
        },
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = AppInk,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
        },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = AppInkSecondary,
                    textAlign = TextAlign.Center,
                    lineHeight = 22.sp,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(18.dp))
                PrimaryButton(
                    text = retryText,
                    onClick = onRetry,
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    text = "返回",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {},
        dismissButton = null
    )
}

// ── 文案 / 状态辅助 ──────────────────────────────────────────────────────

private fun stepBadgeText(status: ScanStatus, isCalibration: Boolean): String = when (status) {
    ScanStatus.IDLE -> "准备中"
    ScanStatus.SEARCHING -> if (isCalibration) "第 1 步 / 共 2 步" else "实时识别"
    ScanStatus.PROCESSING -> if (isCalibration) "第 1 步 / 共 2 步" else "识别中"
    ScanStatus.CALIBRATION_REVIEW -> "第 2 步 / 共 2 步"
    ScanStatus.DUPLICATE -> "待确认"
    ScanStatus.SUCCESS, ScanStatus.CALIBRATED -> "已完成"
    ScanStatus.ERROR -> "需重试"
}

private fun stepBadgeTone(status: ScanStatus): BadgeTone = when (status) {
    ScanStatus.IDLE, ScanStatus.SEARCHING, ScanStatus.PROCESSING -> BadgeTone.Info
    ScanStatus.CALIBRATION_REVIEW, ScanStatus.DUPLICATE, ScanStatus.ERROR -> BadgeTone.Warning
    ScanStatus.SUCCESS, ScanStatus.CALIBRATED -> BadgeTone.Success
}

private fun processingCopy(state: CameraUiState, calibrationMode: Boolean): Pair<String, String> = when {
    state.review != null -> "正在保存校准结果…" to "请稍候，保存完成后会自动返回"
    state.pendingSubmission != null -> "正在覆盖原成绩…" to "请稍候，完成后会自动跳转"
    calibrationMode -> "正在定位气泡并核对答案…" to "请保持手机稳定"
    else -> "正在识别答案并判分…" to "请保持手机稳定"
}

private fun successCopy(state: CameraUiState, calibrationMode: Boolean): Pair<String, String> {
    return if (state.status == ScanStatus.CALIBRATED || calibrationMode) {
        "校准完成" to "已保存答题卡气泡位置与校准结果"
    } else {
        val name = if (state.studentName.isNotBlank()) " ${state.studentName}" else ""
        "批改完成" to "学号 ${state.studentId}$name · ${formatScore(state.score)} / ${formatScore(state.totalScore)} 分"
    }
}

// ── 相机错误文案 / 权限 / 设置辅助 ────────────────────────────────────────

/** 把 CameraX 的异步错误码转成可操作的中文提示。 */
private fun cameraErrorMessage(code: Int): String = when (code) {
    CameraState.ERROR_CAMERA_IN_USE -> "相机正被其他应用占用，请关闭占用相机的应用后重试"
    CameraState.ERROR_MAX_CAMERAS_IN_USE -> "同时使用相机的应用过多，请关闭其他应用后重试"
    CameraState.ERROR_CAMERA_DISABLED -> "系统已禁用相机（可能受设备管理策略限制），请检查系统设置"
    CameraState.ERROR_DO_NOT_DISTURB_MODE_ENABLED -> "勿扰模式已禁用相机，请关闭勿扰模式后重试"
    CameraState.ERROR_CAMERA_FATAL_ERROR -> "相机发生严重错误，请重启手机后重试"
    CameraState.ERROR_STREAM_CONFIG -> "相机画面配置失败，请重试"
    CameraState.ERROR_OTHER_RECOVERABLE_ERROR -> "相机暂时不可用，请重试"
    else -> "相机不可用（错误码 $code），请重试"
}

private fun hasCameraPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private fun openAppSettings(context: Context) {
    val detailsIntent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
        data = Uri.fromParts("package", context.packageName, null)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }
    try {
        context.startActivity(detailsIntent)
    } catch (e: Exception) {
        Timber.w(e, "打开应用详情设置失败，回退到系统设置")
        try {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (e2: Exception) {
            Timber.e(e2, "打开系统设置失败")
            Toast.makeText(
                context,
                "无法打开系统设置，请手动在系统设置中开启相机权限",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
