package com.xiaoyuezhu.app.ui.camera

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.FactCheck
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoyuezhu.app.ui.components.BadgeTone
import com.xiaoyuezhu.app.ui.components.StatusBadge
import com.xiaoyuezhu.app.ui.theme.AppSuccess
import com.xiaoyuezhu.app.ui.theme.BrandBlue
import java.util.Locale

// ── 相机页专用色（深色取景背景上的高对比色）─────────────────────────────

internal val CameraGreen = Color(0xFF34D399)
internal val CameraIdleColor = Color(0xFFE2E8F0)
internal val CameraInk = Color(0xFF0B1220)
internal val CameraCardColor = Color(0xFF0F172A)

/** 分数展示：最多一位小数，整数不带 .0 */
internal fun formatScore(value: Double): String {
    val rounded = Math.round(value * 10.0) / 10.0
    return if (rounded == Math.floor(rounded)) {
        rounded.toLong().toString()
    } else {
        String.format(Locale.US, "%.1f", rounded)
    }
}

internal fun formatOptionsText(options: List<String>): String =
    if (options.isEmpty()) "未填涂" else options.joinToString("、")

// ── 取景框 + 扫描线 + 进度 ──────────────────────────────────────────────

/**
 * 相机取景覆盖层：四角扫描框、脉冲高亮、扫过动画与 8 帧稳定进度。
 * 找到答题卡边框后取景框由白转绿；不绘制快门或任何静态矩形占位。
 */
@Composable
fun CameraOverlay(
    borderFound: Boolean,
    triggerProgress: Int,
    status: ScanStatus,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val infinite = rememberInfiniteTransition(label = "cameraOverlay")
    val pulse by infinite.animateFloat(
        initialValue = 0.42f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1100, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "framePulse"
    )
    val scanProgress by infinite.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "scanLine"
    )
    val foundFraction by animateFloatAsState(
        targetValue = if (borderFound) 1f else 0f,
        animationSpec = tween(durationMillis = 240),
        label = "frameFound"
    )
    val showScanLine = status == ScanStatus.SEARCHING || status == ScanStatus.IDLE

    BoxWithConstraints(
        modifier = modifier.semantics { contentDescription = "答题卡扫描取景框" }
    ) {
        val screenW = constraints.maxWidth.toFloat()
        val screenH = constraints.maxHeight.toFloat()
        // 顶部留给状态栏 + 顶栏（约 108dp）；底部留给提示卡 + 导航栏（含一次性提示时约 200dp）。
        val topReserved = with(density) { 118.dp.toPx() }
        val bottomReserved = with(density) { 220.dp.toPx() }
        val minFrameH = with(density) { 150.dp.toPx() }
        val availH = (screenH - topReserved - bottomReserved).coerceAtLeast(minFrameH)
        val aspect = 1.414f
        var frameW = screenW * 0.84f
        var frameH = frameW * aspect
        if (frameH > availH) {
            frameH = availH
            frameW = frameH / aspect
        }
        val frameLeft = (screenW - frameW) / 2f
        val frameTop = topReserved + (availH - frameH) / 2f

        Canvas(modifier = Modifier.fillMaxSize()) {
            val corner = with(density) { 22.dp.toPx() }
            val frameRect = Rect(frameLeft, frameTop, frameLeft + frameW, frameTop + frameH)

            // 1) 框外压暗，让视线集中在答题卡区域
            val dimPath = Path().apply {
                fillType = PathFillType.EvenOdd
                addRect(Rect(0f, 0f, size.width, size.height))
                addRoundRect(RoundRect(frameRect, CornerRadius(corner, corner)))
            }
            drawPath(dimPath, color = Color.Black.copy(alpha = 0.38f))

            val activeColor = lerp(CameraIdleColor, CameraGreen, foundFraction)

            // 2) 细边框
            drawRoundRect(
                color = activeColor.copy(alpha = 0.32f + 0.18f * pulse),
                topLeft = Offset(frameLeft, frameTop),
                size = Size(frameW, frameH),
                cornerRadius = CornerRadius(corner, corner),
                style = Stroke(width = with(density) { 1.5.dp.toPx() })
            )

            // 3) 四角粗括号（带柔光）
            val bracketLen = with(density) { 30.dp.toPx() }
            val bracketStroke = with(density) { 4.5.dp.toPx() }
            val glowStroke = with(density) { 11.dp.toPx() }
            val bracketAlpha = 0.72f + 0.28f * pulse
            val left = frameLeft
            val right = frameLeft + frameW
            val top = frameTop
            val bottom = frameTop + frameH
            val brackets = listOf(
                Offset(left, top) to Offset(left + bracketLen, top),
                Offset(left, top) to Offset(left, top + bracketLen),
                Offset(right, top) to Offset(right - bracketLen, top),
                Offset(right, top) to Offset(right, top + bracketLen),
                Offset(left, bottom) to Offset(left + bracketLen, bottom),
                Offset(left, bottom) to Offset(left, bottom - bracketLen),
                Offset(right, bottom) to Offset(right - bracketLen, bottom),
                Offset(right, bottom) to Offset(right, bottom - bracketLen)
            )
            brackets.forEach { (start, end) ->
                drawLine(
                    color = activeColor.copy(alpha = 0.20f * bracketAlpha),
                    start = start,
                    end = end,
                    strokeWidth = glowStroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = activeColor.copy(alpha = bracketAlpha),
                    start = start,
                    end = end,
                    strokeWidth = bracketStroke,
                    cap = StrokeCap.Round
                )
            }

            // 4) 往复扫描线（仅取景识别中显示）
            if (showScanLine) {
                val inset = with(density) { 14.dp.toPx() }
                val verticalInset = with(density) { 16.dp.toPx() }
                val travel = (frameH - 2 * verticalInset).coerceAtLeast(0f)
                val lineY = frameTop + verticalInset + travel * scanProgress
                val glowH = with(density) { 36.dp.toPx() }
                drawRect(
                    brush = Brush.verticalGradient(
                        colors = listOf(Color.Transparent, activeColor.copy(alpha = 0.24f)),
                        startY = lineY - glowH,
                        endY = lineY
                    ),
                    topLeft = Offset(frameLeft + inset, lineY - glowH),
                    size = Size(frameW - 2 * inset, glowH)
                )
                drawLine(
                    color = activeColor.copy(alpha = 0.22f),
                    start = Offset(frameLeft + inset, lineY),
                    end = Offset(frameLeft + frameW - inset, lineY),
                    strokeWidth = with(density) { 8.dp.toPx() },
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = activeColor.copy(alpha = 0.96f),
                    start = Offset(frameLeft + inset, lineY),
                    end = Offset(frameLeft + frameW - inset, lineY),
                    strokeWidth = with(density) { 2.5.dp.toPx() },
                    cap = StrokeCap.Round
                )
            }

            // 5) 8 帧稳定进度（找到边框后出现）
            val progress = triggerProgress.coerceIn(0, STABILIZE_FRAMES)
            if (progress > 0 || borderFound) {
                val segW = with(density) { 20.dp.toPx() }
                val segH = with(density) { 4.dp.toPx() }
                val gap = with(density) { 6.dp.toPx() }
                val totalW = segW * STABILIZE_FRAMES + gap * (STABILIZE_FRAMES - 1)
                val startX = (size.width - totalW) / 2f
                val segY = (frameTop + frameH + with(density) { 20.dp.toPx() })
                    .coerceAtMost(size.height - with(density) { 12.dp.toPx() })
                for (i in 0 until STABILIZE_FRAMES) {
                    val filled = i < progress
                    drawRoundRect(
                        color = if (filled) CameraGreen else Color.White.copy(alpha = 0.26f),
                        topLeft = Offset(startX + i * (segW + gap), segY),
                        size = Size(segW, segH),
                        cornerRadius = CornerRadius(segH / 2f, segH / 2f)
                    )
                }
            }
        }
    }
}

/** 与 ScanProcessor 中 FrameStabilizer(requiredFrames = 8) 保持一致 */
internal const val STABILIZE_FRAMES = 8

// ── 顶部栏 ──────────────────────────────────────────────────────────────

@Composable
internal fun CameraBackButton(
    onClick: () -> Unit,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(Color.Black.copy(alpha = 0.42f))
            .border(1.dp, Color.White.copy(alpha = 0.16f), CircleShape)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
            contentDescription = "返回",
            tint = if (enabled) Color.White else Color.White.copy(alpha = 0.38f),
            modifier = Modifier.size(22.dp)
        )
    }
}

@Composable
internal fun CameraTopBar(
    title: String,
    subtitle: String,
    badgeText: String,
    badgeTone: BadgeTone,
    onBack: () -> Unit,
    backEnabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        CameraBackButton(onClick = onBack, enabled = backEnabled)
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.72f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 1.dp)
            )
        }
        StatusBadge(text = badgeText, tone = badgeTone)
    }
}

// ── 底部提示卡 ──────────────────────────────────────────────────────────

@Composable
internal fun CameraInstructionCard(
    title: String,
    message: String,
    icon: ImageVector,
    iconTint: Color,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = CameraCardColor.copy(alpha = 0.88f),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconTint.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(22.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.72f),
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
            if (trailing != null) trailing()
        }
    }
}

/** 取景状态对应的提示卡内容 */
internal data class CameraHint(
    val title: String,
    val message: String,
    val icon: ImageVector,
    val iconTint: Color
)

internal fun cameraHintFor(
    status: ScanStatus,
    isCalibration: Boolean,
    borderFound: Boolean,
    triggerProgress: Int
): CameraHint {
    val frames = triggerProgress.coerceIn(0, STABILIZE_FRAMES)
    return when (status) {
        ScanStatus.IDLE -> CameraHint(
            title = "正在准备识别…",
            message = "请将答题卡放在取景框内，系统会自动开始识别",
            icon = Icons.Rounded.DocumentScanner,
            iconTint = CameraIdleColor
        )
        ScanStatus.SEARCHING -> if (borderFound) {
            CameraHint(
                title = "已识别到答题卡边框",
                message = "保持手机稳定，正在自动识别（$frames/$STABILIZE_FRAMES 帧）",
                icon = Icons.Rounded.CheckCircle,
                iconTint = CameraGreen
            )
        } else {
            CameraHint(
                title = if (isCalibration) "将填好的标准卷放入框内" else "将答题卡放入框内",
                message = if (isCalibration) {
                    "保持手机稳定，四角完整可见；系统会自动定位气泡并比对答案，无需按快门"
                } else {
                    "保持手机稳定，四角完整可见；系统会自动识别学号与答案，无需按快门"
                },
                icon = Icons.Rounded.DocumentScanner,
                iconTint = CameraIdleColor
            )
        }
        ScanStatus.PROCESSING -> CameraHint(
            title = if (isCalibration) "正在定位气泡并核对答案…" else "正在识别答案并判分…",
            message = "请保持手机稳定，识别完成后会自动提示",
            icon = Icons.Rounded.FactCheck,
            iconTint = BrandBlue
        )
        ScanStatus.CALIBRATION_REVIEW -> CameraHint(
            title = "识别完成，请核对不一致项",
            message = "请在弹出的核对面板中选择处理方式",
            icon = Icons.Rounded.FactCheck,
            iconTint = CameraGreen
        )
        ScanStatus.DUPLICATE -> CameraHint(
            title = "该学号已有成绩",
            message = "请选择保留原成绩并继续，或使用本次成绩覆盖",
            icon = Icons.Rounded.WarningAmber,
            iconTint = Color(0xFFFBBF24)
        )
        ScanStatus.SUCCESS, ScanStatus.CALIBRATED -> CameraHint(
            title = if (isCalibration) "校准完成" else "批改完成",
            message = "正在跳转…",
            icon = Icons.Rounded.CheckCircle,
            iconTint = CameraGreen
        )
        ScanStatus.ERROR -> CameraHint(
            title = "本次识别未完成",
            message = "请按提示处理后重试",
            icon = Icons.Rounded.WarningAmber,
            iconTint = Color(0xFFFBBF24)
        )
    }
}

// ── 处理中 / 成功 / 启动中遮罩 ──────────────────────────────────────────

@Composable
internal fun CameraProcessingOverlay(
    title: String,
    message: String,
    modifier: Modifier = Modifier
) {
    CameraBlockingOverlay(modifier = modifier) {
        Surface(
            modifier = Modifier.widthIn(min = 220.dp),
            shape = RoundedCornerShape(24.dp),
            color = CameraCardColor.copy(alpha = 0.94f),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(
                    color = CameraGreen,
                    strokeWidth = 3.dp,
                    modifier = Modifier.size(38.dp)
                )
                Spacer(Modifier.height(14.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.70f),
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
        }
    }
}

@Composable
internal fun CameraSuccessOverlay(
    title: String,
    message: String,
    modifier: Modifier = Modifier
) {
    CameraBlockingOverlay(modifier = modifier) {
        Surface(
            modifier = Modifier.widthIn(min = 220.dp),
            shape = RoundedCornerShape(24.dp),
            color = CameraCardColor.copy(alpha = 0.94f),
            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.10f))
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 28.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(60.dp)
                        .clip(CircleShape)
                        .background(CameraGreen.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = CameraGreen,
                        modifier = Modifier.size(36.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color.White
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = Color.White.copy(alpha = 0.74f),
                    modifier = Modifier.padding(top = 5.dp)
                )
            }
        }
    }
}

@Composable
internal fun CameraStartingOverlay(
    message: String = "正在启动相机…",
    modifier: Modifier = Modifier
) {
    CameraBlockingOverlay(modifier = modifier) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
            Spacer(Modifier.height(14.dp))
            Text(message, style = MaterialTheme.typography.titleSmall, color = Color.White)
            Text(
                "首次启动可能需要几秒",
                style = MaterialTheme.typography.bodySmall,
                color = Color.White.copy(alpha = 0.66f),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

@Composable
private fun CameraBlockingOverlay(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.60f))
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null,
                onClick = {}
            ),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}
