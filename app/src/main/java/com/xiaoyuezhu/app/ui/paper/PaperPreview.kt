package com.xiaoyuezhu.app.ui.paper

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.ZoomIn
import androidx.compose.material.icons.rounded.ZoomOut
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.FileProvider
import com.xiaoyuezhu.app.ui.components.AppCard
import com.xiaoyuezhu.app.ui.components.BadgeTone
import com.xiaoyuezhu.app.ui.components.SecondaryButton
import com.xiaoyuezhu.app.ui.components.StatusBadge
import com.xiaoyuezhu.app.ui.theme.AppBorder
import com.xiaoyuezhu.app.ui.theme.AppInk
import com.xiaoyuezhu.app.ui.theme.AppInkMuted
import com.xiaoyuezhu.app.ui.theme.AppInkSecondary
import com.xiaoyuezhu.app.ui.theme.AppSurface
import com.xiaoyuezhu.app.ui.theme.AppSurfaceMuted
import com.xiaoyuezhu.app.ui.theme.AppWarning
import com.xiaoyuezhu.app.ui.theme.BrandBlue
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.io.File

// ── 采样解码（避免大图 OOM） ─────────────────────────────────────────────

private const val THUMB_MAX_WIDTH = 900
private const val THUMB_MAX_HEIGHT = 3600
private const val THUMB_MAX_PIXELS = 1_600_000
private const val PREVIEW_MAX_WIDTH = 1800
private const val PREVIEW_MAX_HEIGHT = 8000
private const val PREVIEW_MAX_PIXELS = 6_000_000

/** 列表缩略图：大图（如 200 题长卷）会被大幅采样，最高约 1.6MP。 */
fun decodePaperThumbnail(path: String): Bitmap? =
    decodeSampledBitmap(path, THUMB_MAX_WIDTH, THUMB_MAX_HEIGHT, THUMB_MAX_PIXELS)

/** 预览大图：宽不超过 1800，总像素不超过 6MP（约 24MB），长卷可滚动查看。 */
fun decodePaperPreview(path: String): Bitmap? =
    decodeSampledBitmap(path, PREVIEW_MAX_WIDTH, PREVIEW_MAX_HEIGHT, PREVIEW_MAX_PIXELS)

/**
 * 采样解码：仅先读边界，再按 2 的幂次降采样到目标尺寸/像素预算内。
 * 发生 OOM 时退回更高采样率，仍失败则返回 null（UI 显示加载失败，不崩溃）。
 */
fun decodeSampledBitmap(path: String, maxWidth: Int, maxHeight: Int, maxPixels: Int): Bitmap? {
    if (path.isBlank()) return null
    val file = File(path)
    if (!file.isFile) return null
    return try {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (sample < 64) {
            val width = bounds.outWidth / sample
            val height = bounds.outHeight / sample
            val fits = width <= maxWidth && height <= maxHeight &&
                width.toLong() * height.toLong() <= maxPixels.toLong()
            if (fits) break
            sample *= 2
        }
        val decoded = decodeFileWithSample(path, sample)
        if (decoded != null) {
            decoded
        } else {
            // 个别机型在极端尺寸下会直接解码失败：再降一档采样兜底。
            decodeFileWithSample(path, (sample * 4).coerceAtLeast(8))
        }
    } catch (e: OutOfMemoryError) {
        Timber.w("答题卡图片采样解码内存不足，尝试更低采样: $path")
        try {
            decodeFileWithSample(path, 64)
        } catch (second: OutOfMemoryError) {
            Timber.w(second, "答题卡图片解码失败（内存不足）: $path")
            null
        }
    } catch (e: Exception) {
        Timber.w(e, "答题卡图片解码失败: $path")
        null
    }
}

private fun decodeFileWithSample(path: String, sample: Int): Bitmap? {
    val options = BitmapFactory.Options().apply {
        inSampleSize = sample.coerceIn(1, 64)
        inPreferredConfig = Bitmap.Config.ARGB_8888
    }
    return BitmapFactory.decodeFile(path, options)
}

// ── 导出分享（ACTION_SEND + FileProvider） ──────────────────────────────

/**
 * 通过 FileProvider 分享 PNG。文件不存在/无分享应用/权限异常时返回 false，
 * 由界面层给出可读错误提示，不崩溃。
 */
fun sharePaperImage(context: Context, imagePath: String): Boolean {
    val file = File(imagePath)
    if (!file.exists() || !file.isFile) return false
    return try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, "答题卡", uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(shareIntent, "导出答题卡").apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(chooser)
        true
    } catch (e: Exception) {
        Timber.w(e, "导出答题卡失败: $imagePath")
        false
    }
}

// ── 预览卡片 + 预览对话框 ────────────────────────────────────────────────

private sealed interface PreviewLoadState {
    object Loading : PreviewLoadState
    data class Loaded(val bitmap: Bitmap) : PreviewLoadState
    object Failed : PreviewLoadState
}

/**
 * 已生成答题卡的缩略图卡片：小尺寸采样解码（BitmapFactory），
 * 长卷（200 题等）裁切显示顶部并提示点击查看完整大图。
 */
@Composable
fun PaperPreviewCard(
    imagePath: String,
    questionCount: Int,
    totalScore: Double,
    isDirty: Boolean,
    onPreview: () -> Unit,
) {
    val loadState by produceState<PreviewLoadState>(
        initialValue = PreviewLoadState.Loading,
        key1 = imagePath,
    ) {
        value = withContext(Dispatchers.IO) {
            decodePaperThumbnail(imagePath)?.let { PreviewLoadState.Loaded(it) }
                ?: PreviewLoadState.Failed
        }
    }

    AppCard(
        modifier = Modifier.fillMaxWidth(),
        onClick = onPreview,
        contentPadding = PaddingValues(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .width(78.dp)
                    .height(100.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(AppSurfaceMuted)
                    .border(1.dp, AppBorder, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                when (val current = loadState) {
                    is PreviewLoadState.Loaded -> {
                        val bitmap = current.bitmap
                        val isTall = bitmap.height > bitmap.width * 1.6f
                        Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "答题卡缩略图",
                            contentScale = if (isTall) ContentScale.Crop else ContentScale.Fit,
                            alignment = if (isTall) Alignment.TopCenter else Alignment.Center,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                    PreviewLoadState.Failed -> Icon(
                        Icons.Rounded.ErrorOutline,
                        contentDescription = null,
                        tint = AppInkMuted,
                        modifier = Modifier.size(24.dp),
                    )
                    PreviewLoadState.Loading -> CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = BrandBlue,
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "答题卡预览",
                        style = MaterialTheme.typography.titleSmall,
                        color = AppInk,
                        fontWeight = FontWeight.SemiBold,
                    )
                    if (isDirty) {
                        StatusBadge("待保存", BadgeTone.Warning)
                    } else {
                        StatusBadge("已生成", BadgeTone.Success)
                    }
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    text = if (isDirty) {
                        "当前为上次保存的版本，保存后更新"
                    } else {
                        "共 $questionCount 题 · 总分 ${formatScore(totalScore)} 分"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isDirty) AppWarning else AppInkSecondary,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = if (loadState is PreviewLoadState.Failed) {
                        "图片加载失败，请重新保存生成"
                    } else {
                        "点击查看大图，可缩放与滚动"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = AppInkMuted,
            )
        }
    }
}

/**
 * 大图预览对话框：滚动查看完整答题卡，支持 100%–300% 缩放。
 * 预览使用采样图；导出始终使用完整原图。
 */
@Composable
fun PaperPreviewDialog(
    imagePath: String,
    questionCount: Int,
    totalScore: Double,
    isDirty: Boolean,
    onDismiss: () -> Unit,
) {
    val zoomSteps = remember { listOf(1f, 1.25f, 1.5f, 2f, 2.5f, 3f) }
    var zoomIndex by remember { mutableStateOf(0) }
    val zoom = zoomSteps[zoomIndex]

    var loadState by remember(imagePath) { mutableStateOf<PreviewLoadState>(PreviewLoadState.Loading) }
    var reloadToken by remember { mutableStateOf(0) }
    LaunchedEffect(imagePath, reloadToken) {
        loadState = PreviewLoadState.Loading
        val decoded = withContext(Dispatchers.IO) { decodePaperPreview(imagePath) }
        loadState = decoded?.let { PreviewLoadState.Loaded(it) } ?: PreviewLoadState.Failed
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Surface(
            modifier = Modifier
                .fillMaxSize()
                .padding(10.dp),
            shape = RoundedCornerShape(22.dp),
            color = AppSurface,
            tonalElevation = 4.dp,
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 6.dp, top = 8.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "答题卡预览",
                            style = MaterialTheme.typography.titleMedium,
                            color = AppInk,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Text(
                            text = if (isDirty) {
                                "当前为上次保存的版本，保存后更新"
                            } else {
                                "共 $questionCount 题 · 总分 ${formatScore(totalScore)} 分"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isDirty) AppWarning else AppInkMuted,
                        )
                    }
                    IconButton(onClick = onDismiss) {
                        Icon(
                            Icons.Rounded.Close,
                            contentDescription = "关闭预览",
                            tint = AppInk,
                        )
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    IconButton(
                        onClick = { if (zoomIndex > 0) zoomIndex-- },
                        enabled = zoomIndex > 0,
                    ) {
                        Icon(
                            Icons.Rounded.ZoomOut,
                            contentDescription = "缩小预览",
                            tint = if (zoomIndex > 0) AppInk else AppInkMuted,
                        )
                    }
                    Text(
                        text = "${(zoom * 100).toInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = AppInkSecondary,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.width(44.dp),
                    )
                    IconButton(
                        onClick = { if (zoomIndex < zoomSteps.lastIndex) zoomIndex++ },
                        enabled = zoomIndex < zoomSteps.lastIndex,
                    ) {
                        Icon(
                            Icons.Rounded.ZoomIn,
                            contentDescription = "放大预览",
                            tint = if (zoomIndex < zoomSteps.lastIndex) AppInk else AppInkMuted,
                        )
                    }
                    Spacer(Modifier.weight(1f))
                    Text(
                        "可滚动查看完整内容",
                        style = MaterialTheme.typography.bodySmall,
                        color = AppInkMuted,
                    )
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(AppSurfaceMuted),
                    contentAlignment = Alignment.Center,
                ) {
                    when (val current = loadState) {
                        PreviewLoadState.Loading -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            CircularProgressIndicator(
                                color = BrandBlue,
                                strokeWidth = 3.dp,
                                modifier = Modifier.size(28.dp),
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "正在加载大图…",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppInkMuted,
                            )
                        }

                        PreviewLoadState.Failed -> Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp),
                        ) {
                            Icon(
                                Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = AppInkMuted,
                                modifier = Modifier.size(34.dp),
                            )
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "预览加载失败",
                                style = MaterialTheme.typography.titleSmall,
                                color = AppInk,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "图片文件可能已丢失，请重新保存生成。",
                                style = MaterialTheme.typography.bodySmall,
                                color = AppInkMuted,
                                textAlign = TextAlign.Center,
                            )
                            Spacer(Modifier.height(10.dp))
                            SecondaryButton(
                                text = "重试",
                                onClick = { reloadToken++ },
                                icon = Icons.Rounded.Refresh,
                            )
                        }

                        is PreviewLoadState.Loaded -> {
                            val bitmap = current.bitmap
                            val aspectRatio = if (bitmap.height > 0) {
                                (bitmap.width.toFloat() / bitmap.height.toFloat()).coerceAtLeast(0.01f)
                            } else {
                                1f
                            }
                            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                val imageWidth = maxWidth * zoom
                                val horizontalScrollState = rememberScrollState()
                                val verticalScrollState = rememberScrollState()
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .horizontalScroll(horizontalScrollState)
                                        .verticalScroll(verticalScrollState),
                                ) {
                                    Image(
                                        bitmap = bitmap.asImageBitmap(),
                                        contentDescription = "答题卡大图",
                                        contentScale = ContentScale.FillBounds,
                                        modifier = Modifier
                                            .width(imageWidth)
                                            .aspectRatio(aspectRatio),
                                    )
                                }
                            }
                        }
                    }
                }

                Text(
                    "导出打印始终使用完整清晰原图；缩放与滚动仅影响预览。",
                    style = MaterialTheme.typography.bodySmall,
                    color = AppInkMuted,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}
