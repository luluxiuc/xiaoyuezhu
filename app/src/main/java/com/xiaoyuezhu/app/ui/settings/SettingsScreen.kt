package com.xiaoyuezhu.app.ui.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoyuezhu.app.core.log.AppLogger
import com.xiaoyuezhu.app.ui.components.AppCard
import com.xiaoyuezhu.app.ui.components.AppTopBar
import com.xiaoyuezhu.app.ui.components.BrandBrush
import com.xiaoyuezhu.app.ui.components.IconBadge
import com.xiaoyuezhu.app.ui.components.SecondaryButton
import com.xiaoyuezhu.app.ui.theme.AccentAmber
import com.xiaoyuezhu.app.ui.theme.AppBackground
import com.xiaoyuezhu.app.ui.theme.AppBorder
import com.xiaoyuezhu.app.ui.theme.AppInfoSoft
import com.xiaoyuezhu.app.ui.theme.AppInk
import com.xiaoyuezhu.app.ui.theme.AppInkMuted
import com.xiaoyuezhu.app.ui.theme.AppInkSecondary
import com.xiaoyuezhu.app.ui.theme.AppSuccess
import com.xiaoyuezhu.app.ui.theme.AppSurface
import com.xiaoyuezhu.app.ui.theme.AppSurfaceMuted
import com.xiaoyuezhu.app.ui.theme.BrandBlue
import com.xiaoyuezhu.app.ui.theme.BrandTeal

/**
 * 设置页：卡片式布局（关于 / 版本、使用教程、使用日志、离线与隐私、联系作者）。
 * 版本号通过 PackageManager 动态读取，不硬编码。
 */
@Composable
fun SettingsScreen(onNavigateToTutorial: () -> Unit = {}) {
    val context = LocalContext.current
    val versionName = remember(context) { readVersionName(context) }

    Scaffold(
        containerColor = AppBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = "设置",
                subtitle = "离线使用 · 数据仅保存在本机"
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(top = 16.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            AboutBrandCard(versionName = versionName)

            SettingsSectionLabel("使用与支持")
            TutorialCard(onClick = onNavigateToTutorial)
            LogExportCard(onClick = { exportLogs(context) })

            SettingsSectionLabel("隐私与联系")
            OfflinePrivacyCard()
            ContactCard()

            Text(
                "小阅助 v$versionName · 离线答题卡制作与批改\n所有数据仅保存在本机",
                style = MaterialTheme.typography.bodySmall,
                color = AppInkMuted,
                textAlign = TextAlign.Center,
                lineHeight = 18.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp)
            )
        }
    }
}

/** 版本号动态读取：PackageManager.getPackageInfo(packageName, 0).versionName。 */
@Suppress("DEPRECATION")
private fun readVersionName(context: Context): String {
    return runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: "未知"
}

@Composable
private fun SettingsSectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = AppInkMuted,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 4.dp, top = 8.dp)
    )
}

// ── 关于 / 版本 ───────────────────────────────────────────────────────────

@Composable
private fun AboutBrandCard(versionName: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(BrandBrush)
    ) {
        Box(
            modifier = Modifier
                .size(160.dp)
                .align(Alignment.TopEnd)
                .offset(x = 48.dp, y = (-56).dp)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.08f))
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.White.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.AutoStories,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(Modifier.width(14.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        "小阅助",
                        style = MaterialTheme.typography.headlineSmall,
                        color = Color.White
                    )
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color.White.copy(alpha = 0.18f)
                    ) {
                        Text(
                            "版本 v$versionName",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                        )
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    "离线答题卡制作与批改",
                    style = MaterialTheme.typography.bodyMedium,
                    color = Color.White.copy(alpha = 0.86f)
                )
            }
        }
    }
}

// ── 使用教程 ──────────────────────────────────────────────────────────────

@Composable
private fun TutorialCard(onClick: () -> Unit) {
    AppCard(onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = Icons.Rounded.MenuBook,
                tint = BrandBlue,
                background = BrandBlue.copy(alpha = 0.10f),
                size = 42.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "使用教程",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppInk
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "6 步了解制作、打印、校准、导入学生与实时批改",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    lineHeight = 18.sp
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

// ── 使用日志 ──────────────────────────────────────────────────────────────

@Composable
private fun LogExportCard(onClick: () -> Unit) {
    AppCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = Icons.Rounded.ReceiptLong,
                tint = BrandTeal,
                background = BrandTeal.copy(alpha = 0.10f),
                size = 42.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "使用日志",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppInk
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "遇到闪退或识别异常时，导出日志发给作者，便于快速排查问题。",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    lineHeight = 18.sp
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        SecondaryButton(
            text = "导出使用日志",
            onClick = onClick,
            icon = Icons.Rounded.Share,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun exportLogs(context: Context) {
    runCatching {
        val shareIntent = AppLogger.getLogExportIntent(context)
        context.startActivity(Intent.createChooser(shareIntent, "导出使用日志"))
    }.onFailure {
        Toast.makeText(context, "导出失败：未找到可用的分享应用，请稍后重试", Toast.LENGTH_SHORT).show()
    }
}

// ── 离线与隐私 ────────────────────────────────────────────────────────────

@Composable
private fun OfflinePrivacyCard() {
    AppCard(
        contentPadding = PaddingValues(16.dp),
        containerColor = AppInfoSoft,
        borderColor = BrandBlue.copy(alpha = 0.16f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = Icons.Rounded.Lock,
                tint = BrandBlue,
                background = BrandBlue.copy(alpha = 0.12f),
                size = 42.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "离线与隐私",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppInk
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "小阅助完全离线运行：不联网、无账号、无云同步。",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkSecondary,
                    lineHeight = 18.sp
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            PrivacyRow("答题卡、学生名单与成绩仅保存在本机，不会上传到任何服务器。")
            PrivacyRow("应用不申请网络权限；系统备份已关闭，数据不会进入云备份。")
            PrivacyRow("卸载应用或清除应用数据会删除本机记录，重要成绩请及时导出 CSV 备份。")
        }
    }
}

@Composable
private fun PrivacyRow(text: String) {
    Row(
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(
            Icons.Rounded.CheckCircle,
            contentDescription = null,
            tint = AppSuccess,
            modifier = Modifier
                .padding(top = 1.dp)
                .size(15.dp)
        )
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = AppInkSecondary,
            lineHeight = 18.sp,
            modifier = Modifier.weight(1f)
        )
    }
}

// ── 联系作者 ──────────────────────────────────────────────────────────────

@Composable
private fun ContactCard() {
    val context = LocalContext.current
    AppCard(contentPadding = PaddingValues(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconBadge(
                icon = Icons.Rounded.ChatBubbleOutline,
                tint = AccentAmber,
                background = AccentAmber.copy(alpha = 0.14f),
                size = 42.dp
            )
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    "联系作者",
                    style = MaterialTheme.typography.titleMedium,
                    color = AppInk
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    "发现问题或有建议？欢迎添加作者好友，并附上导出的日志。",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    lineHeight = 18.sp
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = AppSurfaceMuted,
            border = BorderStroke(1.dp, AppBorder)
        ) {
            Column(modifier = Modifier.fillMaxWidth()) {
                ContactRow(
                    label = "QQ",
                    value = "2121815491",
                    onClick = { copyContact(context, "QQ", "2121815491") }
                )
                HorizontalDivider(
                    color = AppBorder,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                ContactRow(
                    label = "微信",
                    value = "w0m0s9",
                    onClick = { copyContact(context, "微信", "w0m0s9") }
                )
                HorizontalDivider(
                    color = AppBorder,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                ContactRow(
                    label = "GitHub",
                    value = "luluxiuc",
                    onClick = { copyContact(context, "GitHub", "luluxiuc") }
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            "点击任意一行可复制",
            style = MaterialTheme.typography.bodySmall,
            color = AppInkMuted,
            modifier = Modifier.padding(start = 4.dp)
        )
    }
}

@Composable
private fun ContactRow(label: String, value: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = AppInkMuted,
            modifier = Modifier.width(52.dp)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = AppInk,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
        Icon(
            Icons.Rounded.ContentCopy,
            contentDescription = "复制",
            tint = AppInkMuted,
            modifier = Modifier.size(16.dp)
        )
    }
}

private fun copyContact(context: Context, label: String, value: String) {
    runCatching {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
        Toast.makeText(context, "已复制$label：$value", Toast.LENGTH_SHORT).show()
    }.onFailure {
        Toast.makeText(context, "复制失败，请手动记录", Toast.LENGTH_SHORT).show()
    }
}
