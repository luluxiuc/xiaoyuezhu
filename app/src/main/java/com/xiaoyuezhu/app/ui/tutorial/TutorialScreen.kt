package com.xiaoyuezhu.app.ui.tutorial

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateDpAsState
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.CameraAlt
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.xiaoyuezhu.app.ui.components.AppCard
import com.xiaoyuezhu.app.ui.components.AppTopBar
import com.xiaoyuezhu.app.ui.components.BannerTone
import com.xiaoyuezhu.app.ui.components.InfoBanner
import com.xiaoyuezhu.app.ui.components.PrimaryButton
import com.xiaoyuezhu.app.ui.components.SecondaryButton
import com.xiaoyuezhu.app.ui.theme.AccentAmber
import com.xiaoyuezhu.app.ui.theme.AppBackground
import com.xiaoyuezhu.app.ui.theme.AppBorder
import com.xiaoyuezhu.app.ui.theme.AppBorderStrong
import com.xiaoyuezhu.app.ui.theme.AppInfoSoft
import com.xiaoyuezhu.app.ui.theme.AppInk
import com.xiaoyuezhu.app.ui.theme.AppInkSecondary
import com.xiaoyuezhu.app.ui.theme.AppSurface
import com.xiaoyuezhu.app.ui.theme.BrandBlue
import com.xiaoyuezhu.app.ui.theme.BrandTeal

private data class TutorialPageData(
    val icon: ImageVector,
    val tint: Color,
    val title: String,
    val summary: String,
    val points: List<String>,
    val note: String,
    val noteTone: BannerTone
)

private val tutorialPages: List<TutorialPageData> = listOf(
    TutorialPageData(
        icon = Icons.Rounded.Description,
        tint = BrandBlue,
        title = "制作答题卡",
        summary = "正确答案只在答题卡编辑页设置，是判分的唯一依据。",
        points = listOf(
            "新建答题卡：填写标题，设置题目数量（1–200）和每题选项数（2–8 个）",
            "为每题设置分值；可用「平均分配总分 100」一键均分，末题自动补齐",
            "点选正确答案：单选点 1 个，多选可点多个；每题至少选 1 个，界面会标明「多选」",
            "保存后可预览并导出打印；之后修改答案或分值不会改变历史成绩"
        ),
        note = "保存前会校验每题至少有一个正确答案；题目或选项数量变化会清空已校准模板，并在保存前提示需重新校准。",
        noteTone = BannerTone.Info
    ),
    TutorialPageData(
        icon = Icons.Rounded.Print,
        tint = BrandTeal,
        title = "打印答题卡",
        summary = "按原比例导出打印，保留四角与完整外框。",
        points = listOf(
            "在编辑页点击「导出打印」，把答题卡保存为 PNG 图片",
            "建议横向打印，选择「实际大小 / 100%」，不要使用「适应页面」缩放",
            "完整保留答题卡外框和四角定位标记，不要裁切或额外加白边",
            "更换打印机、纸张或缩放比例后，请重新校准"
        ),
        note = "打印设置变化会改变气泡在纸上的位置，必须重新校准后才能用于批改。",
        noteTone = BannerTone.Warning
    ),
    TutorialPageData(
        icon = Icons.Rounded.Tune,
        tint = AccentAmber,
        title = "校准标准卷",
        summary = "用标准卷让系统认识真实打印稿上的每个气泡，并核对答案。",
        points = listOf(
            "在首页答题卡卡片上点「校准答题卡」，将标准卷对准扫描框",
            "标准卷：用铅笔或黑色笔填一份；学号可填 00（可选，便于区分），选择题填正确答案",
            "系统自动定位学号与每题气泡，并把识别到的填涂与编辑页预设答案逐题比对",
            "全部一致：直接保存校准结果，预设答案保持不变",
            "不一致：弹出「校准结果核对」，可选择「重新校准」「保持预设答案」或「采用识别结果」",
            "气泡数不足或题数/选项数不符会报错，不会保存残缺模板，请调整后重新校准"
        ),
        note = "学号 00 不是硬性要求；建议填 00 便于区分标准卷，但系统不依赖它。",
        noteTone = BannerTone.Info
    ),
    TutorialPageData(
        icon = Icons.Rounded.People,
        tint = BrandBlue,
        title = "班级与学生",
        summary = "首页「班级」是班级和学生名单的唯一入口。",
        points = listOf(
            "首页切到「班级」Tab：新建班级、进入班级详情、管理学生与考试",
            "导入名单支持「学号 姓名」「学号,姓名」「姓名,学号」以及 CSV / TSV",
            "学号固定两位，范围 01–99，00 保留；重复、非法或与历史成绩冲突的学号会逐行报错",
            "只有「仅姓名」时才自动分配最小可用学号，导入前先预览确认",
            "导入只追加新学生，不覆盖、不重排现有名单；删除学生不会重排其他学号",
            "有历史成绩的学号不可复用；编辑有成绩的学生时学号锁定，姓名可改"
        ),
        note = "导入前会先预览：有效人数、自动分配数、错误行与重名提示都会列出，确认后再写入。",
        noteTone = BannerTone.Info
    ),
    TutorialPageData(
        icon = Icons.Rounded.CameraAlt,
        tint = BrandTeal,
        title = "实时批改",
        summary = "不需要按快门，稳定后自动识别、判分并保存。",
        points = listOf(
            "底部「批改」→ 选择班级与已校准的答题卡 → 点「开始实时批改」",
            "把学生答题卡平放在桌面，对准扫描框，保持光线均匀、纸面平整",
            "系统持续识别边框、学号与填涂，稳定后自动判分并保存，无需逐张拍照",
            "同一学生重复扫描会提示已有成绩，可选择「保留原成绩」或「用本次覆盖」",
            "未校准的答题卡会显示「需先校准」，请先回首页完成校准"
        ),
        note = "批改时不要移动答题卡；等待成绩页出现后再换下一张。",
        noteTone = BannerTone.Warning
    ),
    TutorialPageData(
        icon = Icons.Rounded.BarChart,
        tint = BrandBlue,
        title = "成绩分析",
        summary = "每次批改都会保存成绩快照，历史成绩不受后续修改影响。",
        points = listOf(
            "进入班级 → 考试记录 → 查看「成绩分析」",
            "正确、半对、错误、未答分开统计；多选部分正确计为「半对」",
            "易错题按「未全对人数」（半对 + 错误）统计，未答不计入",
            "可导出 CSV 成绩表；姓名与学号已做转义，防止表格公式注入",
            "成绩在批改时快照姓名与逐题结果；之后修改答案、分值或重新校准都不影响历史成绩"
        ),
        note = "删除学生后历史成绩仍保留原姓名；重要成绩请及时导出 CSV 备份。",
        noteTone = BannerTone.Info
    )
)

/**
 * 使用教程：6 页（制作答题卡 / 打印 / 校准 / 班级与学生 / 实时批改 / 成绩分析）。
 * 内容与 v6 行为一致：答案以编辑页为唯一来源、校准只定位与比对、学号 00 可选、新导入规则与实时批改。
 */
@Composable
fun TutorialScreen(onDismiss: () -> Unit) {
    var currentPage by remember { mutableIntStateOf(0) }
    val totalPages = tutorialPages.size

    Scaffold(
        containerColor = AppBackground,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            AppTopBar(
                title = "使用教程",
                subtitle = "第 ${currentPage + 1} / $totalPages 页",
                onBack = onDismiss
            )
        },
        bottomBar = {
            TutorialBottomBar(
                currentPage = currentPage,
                totalPages = totalPages,
                onPrev = { if (currentPage > 0) currentPage-- },
                onNext = {
                    if (currentPage < totalPages - 1) currentPage++ else onDismiss()
                }
            )
        }
    ) { padding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .background(Brush.verticalGradient(listOf(AppInfoSoft, AppBackground)))
        ) {
            AnimatedContent(
                targetState = currentPage,
                modifier = Modifier.fillMaxSize(),
                transitionSpec = {
                    if (targetState > initialState) {
                        (slideInHorizontally(tween(260)) { width -> width / 3 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(200)) { width -> -width / 3 } + fadeOut(tween(160)))
                    } else {
                        (slideInHorizontally(tween(260)) { width -> -width / 3 } + fadeIn(tween(220))) togetherWith
                            (slideOutHorizontally(tween(200)) { width -> width / 3 } + fadeOut(tween(160)))
                    }
                },
                label = "tutorialPage"
            ) { page ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp)
                        .padding(top = 16.dp, bottom = 20.dp)
                ) {
                    TutorialPageCard(
                        page = tutorialPages[page],
                        index = page,
                        total = totalPages
                    )
                }
            }
        }
    }
}

@Composable
private fun TutorialPageCard(
    page: TutorialPageData,
    index: Int,
    total: Int
) {
    AppCard(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(20.dp)
    ) {
        // 顶部插画区
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(132.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            page.tint.copy(alpha = 0.16f),
                            page.tint.copy(alpha = 0.05f)
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(104.dp)
                    .align(Alignment.TopEnd)
                    .offset(x = 28.dp, y = (-30).dp)
                    .clip(CircleShape)
                    .background(page.tint.copy(alpha = 0.10f))
            )
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .align(Alignment.BottomStart)
                    .offset(x = (-20).dp, y = 24.dp)
                    .clip(CircleShape)
                    .background(page.tint.copy(alpha = 0.10f))
            )
            Box(
                modifier = Modifier
                    .size(78.dp)
                    .clip(CircleShape)
                    .background(AppSurface),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    page.icon,
                    contentDescription = null,
                    tint = page.tint,
                    modifier = Modifier.size(38.dp)
                )
            }
            Surface(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(10.dp),
                shape = RoundedCornerShape(50),
                color = AppSurface.copy(alpha = 0.94f)
            ) {
                Text(
                    "第 ${index + 1} 步 / 共 $total 步",
                    style = MaterialTheme.typography.labelSmall,
                    color = page.tint,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        Text(
            page.title,
            style = MaterialTheme.typography.headlineSmall,
            color = AppInk
        )
        Spacer(Modifier.height(6.dp))
        Text(
            page.summary,
            style = MaterialTheme.typography.bodyMedium,
            color = AppInkSecondary,
            lineHeight = 22.sp
        )

        Spacer(Modifier.height(16.dp))
        HorizontalDivider(color = AppBorder)
        Spacer(Modifier.height(14.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            page.points.forEachIndexed { pointIndex, point ->
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(20.dp)
                            .clip(CircleShape)
                            .background(page.tint.copy(alpha = 0.12f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            "${pointIndex + 1}",
                            color = page.tint,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Text(
                        point,
                        style = MaterialTheme.typography.bodyMedium,
                        color = AppInk,
                        lineHeight = 22.sp,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))
        InfoBanner(text = page.note, tone = page.noteTone)
    }
}

@Composable
private fun TutorialBottomBar(
    currentPage: Int,
    totalPages: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = AppSurface,
        shadowElevation = 12.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(totalPages) { i ->
                    val dotWidth by animateDpAsState(
                        targetValue = if (i == currentPage) 22.dp else 6.dp,
                        animationSpec = tween(220),
                        label = "tutorialDot"
                    )
                    Box(
                        modifier = Modifier
                            .padding(horizontal = 3.dp)
                            .height(6.dp)
                            .width(dotWidth)
                            .clip(CircleShape)
                            .background(if (i == currentPage) BrandBlue else AppBorderStrong)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SecondaryButton(
                    text = "上一步",
                    onClick = onPrev,
                    enabled = currentPage > 0,
                    modifier = Modifier.weight(1f)
                )
                PrimaryButton(
                    text = if (currentPage < totalPages - 1) "下一步" else "开始使用",
                    onClick = onNext,
                    icon = if (currentPage < totalPages - 1) null else Icons.Rounded.CheckCircle,
                    modifier = Modifier.weight(1.4f)
                )
            }
        }
    }
}
