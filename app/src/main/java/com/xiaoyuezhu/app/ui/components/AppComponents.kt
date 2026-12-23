package com.xiaoyuezhu.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoyuezhu.app.domain.model.GradedQuestion
import com.xiaoyuezhu.app.ui.theme.AppBorder
import com.xiaoyuezhu.app.ui.theme.AppBorderStrong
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
import com.xiaoyuezhu.app.ui.theme.AppWarning
import com.xiaoyuezhu.app.ui.theme.AppWarningSoft
import com.xiaoyuezhu.app.ui.theme.BrandBlue
import com.xiaoyuezhu.app.ui.theme.BrandBlueDark
import com.xiaoyuezhu.app.ui.theme.BrandBlueDeep
import com.xiaoyuezhu.app.ui.theme.BrandTeal
import java.text.DecimalFormat
import kotlin.math.roundToInt

val BrandBrush: Brush = Brush.linearGradient(
    listOf(BrandBlueDeep, BrandBlueDark, BrandBlue)
)

val BrandTealBrush: Brush = Brush.linearGradient(
    listOf(BrandTeal, Color(0xFF14B8A6))
)

enum class BadgeTone { Neutral, Info, Success, Warning, Danger }

enum class BannerTone { Info, Success, Warning, Danger }

// ── 顶栏 ────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit = {}
) {
    TopAppBar(
        title = {
            Column {
                Text(
                    title,
                    style = MaterialTheme.typography.titleLarge,
                    color = AppInk,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        },
        navigationIcon = {
            if (onBack != null) {
                IconButton(onClick = onBack) {
                    Icon(
                        Icons.Rounded.ArrowBack,
                        contentDescription = "返回",
                        tint = AppInk
                    )
                }
            }
        },
        actions = actions,
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = AppSurface,
            scrolledContainerColor = AppSurface,
            titleContentColor = AppInk,
            navigationIconContentColor = AppInk,
            actionIconContentColor = AppInkSecondary
        )
    )
}

// ── 卡片与分组 ──────────────────────────────────────────────────────────

@Composable
fun AppCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    containerColor: Color = AppSurface,
    borderColor: Color = AppBorder,
    content: @Composable ColumnScope.() -> Unit
) {
    val base = if (onClick != null) modifier.clip(RoundedCornerShape(16.dp)).clickable(onClick = onClick) else modifier
    Card(
        modifier = base,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = containerColor),
        border = BorderStroke(1.dp, borderColor),
        elevation = CardDefaults.cardElevation(defaultElevation = 1.dp)
    ) {
        Column(modifier = Modifier.padding(contentPadding), content = content)
    }
}

@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = AppInk)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle, style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted, modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        if (trailing != null) trailing()
    }
}

// ── 徽章 / 横幅 ─────────────────────────────────────────────────────────

@Composable
fun StatusBadge(
    text: String,
    tone: BadgeTone = BadgeTone.Neutral,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null
) {
    val (bg, fg) = when (tone) {
        BadgeTone.Neutral -> AppSurfaceMuted to AppInkSecondary
        BadgeTone.Info -> AppInfoSoft to BrandBlue
        BadgeTone.Success -> AppSuccessSoft to AppSuccess
        BadgeTone.Warning -> AppWarningSoft to AppWarning
        BadgeTone.Danger -> AppDangerSoft to AppDanger
    }
    Surface(modifier = modifier, shape = RoundedCornerShape(50), color = bg, contentColor = fg) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (icon != null) Icon(icon, null, Modifier.size(13.dp), tint = fg)
            Text(text, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.SemiBold, color = fg)
        }
    }
}

@Composable
fun InfoBanner(
    text: String,
    modifier: Modifier = Modifier,
    tone: BannerTone = BannerTone.Info,
    icon: ImageVector? = null
) {
    val (bg, fg, defaultIcon) = when (tone) {
        BannerTone.Info -> Triple(AppInfoSoft, BrandBlue, Icons.Rounded.Info)
        BannerTone.Success -> Triple(AppSuccessSoft, AppSuccess, Icons.Rounded.CheckCircle)
        BannerTone.Warning -> Triple(AppWarningSoft, AppWarning, Icons.Rounded.WarningAmber)
        BannerTone.Danger -> Triple(AppDangerSoft, AppDanger, Icons.Rounded.ErrorOutline)
    }
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp), color = bg) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Icon(icon ?: defaultIcon, null, Modifier.size(18.dp), tint = fg)
            Text(text, style = MaterialTheme.typography.bodySmall, color = fg, lineHeight = 18.sp)
        }
    }
}

// ── 按钮 ────────────────────────────────────────────────────────────────

@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    loading: Boolean = false,
    icon: ImageVector? = null,
    containerColor: Color = BrandBlue
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(50.dp),
        enabled = enabled && !loading,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = Color.White,
            disabledContainerColor = AppBorder,
            disabledContentColor = AppInkMuted
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp)
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp), strokeWidth = 2.dp,
                color = Color.White
            )
            Spacer(Modifier.width(8.dp))
        } else if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(7.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun SecondaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    contentColor: Color = AppInk
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.height(50.dp),
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, if (enabled) AppBorder else AppBorder.copy(alpha = 0.6f)),
        colors = ButtonDefaults.outlinedButtonColors(
            containerColor = AppSurface,
            contentColor = contentColor,
            disabledContentColor = AppInkMuted
        ),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 0.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun DangerButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null
) {
    Button(
        onClick = onClick,
        modifier = modifier.height(50.dp),
        enabled = enabled,
        shape = RoundedCornerShape(12.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = AppDanger,
            contentColor = Color.White,
            disabledContainerColor = AppBorder,
            disabledContentColor = AppInkMuted
        ),
        contentPadding = PaddingValues(horizontal = 18.dp, vertical = 0.dp)
    ) {
        if (icon != null) {
            Icon(icon, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

// ── 统计 / 空态 / 加载 ──────────────────────────────────────────────────

@Composable
fun StatTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color = AppInk,
    icon: ImageVector? = null
) {
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (icon != null) Icon(icon, null, Modifier.size(14.dp), tint = valueColor.copy(alpha = 0.8f))
            Text(
                value,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = valueColor,
                maxLines = 1
            )
        }
        Text(label, style = MaterialTheme.typography.bodySmall, color = AppInkMuted, modifier = Modifier.padding(top = 2.dp))
    }
}

@Composable
fun LoadingState(text: String = "加载中…", modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        CircularProgressIndicator(color = BrandBlue, strokeWidth = 3.dp, modifier = Modifier.size(28.dp))
        Spacer(Modifier.height(12.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = AppInkMuted)
    }
}

// ── 分段 Tab ────────────────────────────────────────────────────────────

@Composable
fun PillTabs(
    tabs: List<String>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(14.dp),
        color = AppSurfaceMuted,
        border = BorderStroke(1.dp, AppBorder)
    ) {
        Row(modifier = Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            tabs.forEachIndexed { index, label ->
                val selected = index == selectedIndex
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) AppSurface else Color.Transparent)
                        .then(
                            if (selected) Modifier.border(1.dp, AppBorder, RoundedCornerShape(10.dp)) else Modifier
                        )
                        .clickable { onSelect(index) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = if (selected) BrandBlue else AppInkSecondary
                    )
                }
            }
        }
    }
}

// ── 可选中卡片（批改选班级/答题卡） ────────────────────────────────────

@Composable
fun SelectableCard(
    title: String,
    subtitle: String? = null,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    badge: (@Composable () -> Unit)? = null
) {
    val border = when {
        selected -> BrandBlue
        else -> AppBorder
    }
    val bg = when {
        !enabled -> AppSurfaceMuted.copy(alpha = 0.7f)
        selected -> AppInfoSoft
        else -> AppSurface
    }
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(enabled = enabled, onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        color = bg,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, border),
        tonalElevation = 0.dp
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (icon != null) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(if (selected) BrandBlue.copy(alpha = 0.12f) else AppSurfaceMuted),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        icon, null, Modifier.size(20.dp),
                        tint = if (enabled) (if (selected) BrandBlue else AppInkSecondary) else AppInkMuted
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = if (enabled) AppInk else AppInkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!subtitle.isNullOrBlank()) {
                    Text(
                        subtitle, style = MaterialTheme.typography.bodySmall,
                        color = if (enabled) AppInkMuted else AppInkMuted.copy(alpha = 0.7f),
                        modifier = Modifier.padding(top = 2.dp),
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            if (badge != null) badge()
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .border(2.dp, if (selected) BrandBlue else AppBorderStrong, CircleShape)
                    .background(if (selected) BrandBlue else Color.Transparent),
                contentAlignment = Alignment.Center
            ) {
                if (selected) Icon(Icons.Rounded.CheckCircle, null, Modifier.size(18.dp), tint = Color.White)
            }
        }
    }
}

// ── 对话框 ──────────────────────────────────────────────────────────────

@Composable
fun ConfirmDialog(
    title: String,
    message: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    confirmText: String = "确定",
    dismissText: String = "取消",
    destructive: Boolean = false
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = AppSurface,
        shape = RoundedCornerShape(22.dp),
        title = { Text(title, style = MaterialTheme.typography.titleLarge, color = AppInk) },
        text = { Text(message, style = MaterialTheme.typography.bodyMedium, color = AppInkSecondary, lineHeight = 21.sp) },
        confirmButton = {
            if (destructive) {
                Button(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = AppDanger, contentColor = Color.White)
                ) { Text(confirmText) }
            } else {
                Button(
                    onClick = onConfirm,
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = BrandBlue, contentColor = Color.White)
                ) { Text(confirmText) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(dismissText, color = AppInkSecondary) }
        }
    )
}

// ── 成绩环 ──────────────────────────────────────────────────────────────

@Composable
fun ScoreRing(
    score: Double,
    total: Double,
    modifier: Modifier = Modifier,
    size: Dp = 156.dp,
    strokeWidth: Dp = 14.dp,
    scoreOverride: String? = null
) {
    val ratio = if (total > 0) (score / total).coerceIn(0.0, 1.0) else 0.0
    val animated by animateFloatAsState(
        targetValue = ratio.toFloat(),
        animationSpec = tween(700), label = "scoreRing"
    )
    val ringColor = when {
        total <= 0 -> AppInkMuted
        ratio >= 0.9 -> AppSuccess
        ratio >= 0.6 -> BrandBlue
        else -> AppDanger
    }
    val df = rememberDf()
    Box(modifier = modifier.size(size), contentAlignment = Alignment.Center) {
        androidx.compose.foundation.Canvas(modifier = Modifier.size(size)) {
            val stroke = strokeWidth.toPx()
            val inset = stroke / 2f
            drawArc(
                color = AppBorder,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(this.size.width - stroke, this.size.height - stroke),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
            drawArc(
                color = ringColor,
                startAngle = -90f,
                sweepAngle = 360f * animated,
                useCenter = false,
                topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                size = androidx.compose.ui.geometry.Size(this.size.width - stroke, this.size.height - stroke),
                style = Stroke(width = stroke, cap = StrokeCap.Round)
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                scoreOverride ?: df.format(score),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                color = AppInk
            )
            Text(
                "/ ${df.format(total)}",
                style = MaterialTheme.typography.bodySmall,
                color = AppInkMuted
            )
        }
    }
}

@Composable
private fun rememberDf(): DecimalFormat = androidx.compose.runtime.remember { DecimalFormat("0.#") }

// ── 逐题状态圆点 ────────────────────────────────────────────────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QuestionStatusChips(
    questions: List<GradedQuestion>,
    modifier: Modifier = Modifier
) {
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        questions.forEach { q ->
            val bg = when {
                q.isCorrect -> AppSuccess
                q.isPartial -> AppWarning
                q.isBlank -> AppInkMuted
                else -> AppDanger
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(bg),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    "${q.index + 1}",
                    color = Color.White,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

@Composable
fun QuestionLegend(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LegendDot("对", AppSuccess)
        LegendDot("半对", AppWarning)
        LegendDot("错", AppDanger)
        LegendDot("未答", AppInkMuted)
    }
}

@Composable
private fun LegendDot(label: String, color: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Text(label, fontSize = 11.sp, color = AppInkSecondary)
    }
}

// ── 圆角图标容器 ────────────────────────────────────────────────────────

@Composable
fun IconBadge(
    icon: ImageVector,
    modifier: Modifier = Modifier,
    tint: Color = BrandBlue,
    background: Color = tint.copy(alpha = 0.10f),
    size: Dp = 40.dp,
    iconSize: Dp = 21.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(RoundedCornerShape(12.dp))
            .background(background),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, null, Modifier.size(iconSize), tint = tint)
    }
}

fun progressPercent(value: Double): Int = (value.coerceIn(0.0, 1.0) * 100).roundToInt()
