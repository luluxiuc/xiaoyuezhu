# 小阅助 v6.0.0

![Android](https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-1.9.22-7F52FF?logo=kotlin&logoColor=white)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-2024.02-4285F4)
![Offline](https://img.shields.io/badge/100%25-Offline-0D9488)
![Version](https://img.shields.io/badge/version-v6.0.0-2563EB)

**100% 离线 Android 答题卡制作与批改系统**：老师在手机上制作答题卡 → 导出打印 → 用标准卷校准 → 实时相机批改 → 成绩分析 / CSV 导出。无需网络，数据保存在本机。

> **当前默认分支 `master` 即 v6.0.0**（2026-12-24）。`v6-redesign` 是本次大改的开发分支；`发行版` 已同步到 v6.0.0；上一版已验证的 v5.0.1 保留在 tag `v5.0.1`（`acfd05f`），v5.0.0 在 master 历史中。

## 下载与安装

- **GitHub Releases（推荐）**：[v6.0.0 发布页](https://github.com/luluxiuc/xiaoyuezhu/releases/tag/v6.0.0)，APK 在附件 `xiaoyuezhu-v6.0.0.apk`；仓库内同时保留一份 [`release/xiaoyuezhu-v6.0.0.apk`](release/xiaoyuezhu-v6.0.0.apk)。
- **正式 APK（推荐，ARM，14.87 MB）**：[`release/xiaoyuezhu-v6.0.0.apk`](release/xiaoyuezhu-v6.0.0.apk)  
  SHA-256：`22648F0227F33ED196CD10E9CF43A3CE11BBEAB53F17E2762AFE9D733DB3244C`  
  versionCode 18 / versionName 6.0.0；minSdk 26（Android 8.0+）；仅 `arm64-v8a` + `armeabi-v7a`；v2 签名（证书与原发布密钥一致，可直接覆盖安装 v5.x）。
- 首次安装需允许「安装未知来源应用」；相机权限在第一次进入校准/批改时申请。
- 调试包（含 x86_64，可装模拟器，72.9 MB）不随仓库发布；可自行 `./gradlew :app:assembleDebug`。
- 旧版 v5.0.1 APK 仍在旧本地构建目录/历史中；需要时可从 tag `v5.0.1` 构建。

> **注意**：本版 APK 是 ARM 包；如果你的测试机是 x86 模拟器，请用 debug 包。真机（OPPO Reno6 等 ARM 手机）装正式包即可。

## 这一版改了什么

### 1. 正确答案只有一个来源：答题卡编辑页

- 编辑答题卡时逐题设置正确答案；**每题至少 1 个**，选中多个即为多选，界面明确显示“单选 / 多选”。
- 校准不再“凭填涂生成答案键”：它只做两件事：
  1. 用模板已知布局去定位真实打印稿上的每一个气泡（学号 2 列 × 10 + 每题选项）；
  2. 识别标准卷填涂，并与预设答案逐题比对。
- 全部一致 → 只保存气泡位置（master），预设答案不变；
- 不一致 → 弹出“校准结果核对”，列出每题 `预设 vs 识别`，由老师选择：
  - **重新校准**（不保存）；
  - **保持预设答案**（保存位置，答案以编辑页为准）；
  - **采用识别结果**（保存位置并把识别到的答案写回答题卡；未识别的题保留预设）。
- 结构/定位失败（题数、每题选项数、学号列数、气泡匹配不足）会给出具体错误并拒绝保存，不会写残缺模板。
- 答题卡编辑页保存时：题数、每题选项数（布局）不变 → **保留原校准**；布局变化才清空 master，并在保存前提示“需重新校准”。标题、分值、答案的修改不再破坏校准。
- 教程不再要求“学号 00”（仍建议填 00 以区分标准卷，但代码不依赖）。

### 2. 校准算法重做：模板先验 + 气泡匹配

旧版靠“找圆 → 按行过滤 → 按选项数顺序切题”，10 题全 2 选项会静默少一题，混合选项数会校准失败，漏一个气泡会整行错位。

新版流程：

1. 用 `LayoutEngine` + `TemplateJson` 生成所有预期气泡位置（1800 画布坐标 → 1200 warp 坐标）；
2. Canny + Otsu（必要时 Hough）检测候选圆心；
3. `LayoutMatcher` 用多起点 1D 对齐 + 2D 匹配 + ICP 拟合 x/y 仿射，恢复真实打印缩放/偏移；允许缺失/多余/噪声点；
4. 对每个预期气泡：匹配到就用检测中心，未匹配则用拟合位置兜底；按模板结构精确映射到学号列与题目，不再顺序切题；
5. 结构校验（学号列/每列 10 个/题数/每题选项数）；
6. 填涂分析按“每道题”为一行（不是物理行），得到逐题阈值与识别答案。

自测（`debug` 源码里的 `ScannerSelfTestActivity`，模拟 WPS 非等比缩放/页边距、纸边被当页面四边形的情况）覆盖：

- 20 题 × 4 选项（含多选、漏涂、半对、单选涂多、未答）——全部通过；
- **10 题 × 2 选项（旧版会少一题）**——全部通过；
- 12 题混合选项（8/4/2 选项混排）——全部通过。

### 3. 学生管理重做：学号稳定，不再“按人数自动编号”

- 学号固定 2 位 `01..99`，`00` 保留；**删除学生不重排**其他学号；**已有历史成绩的学号不得复用**；有成绩的学生不允许改学号（姓名可改）；无成绩的可改学号。
- 唯一班级入口：首页“班级”Tab（列表 / 新建 / 进入详情 / 删除在详情页）。底部“批改”改为独立的“开始批改”页（只选班级 + 已校准答题卡 + 开始实时批改，不再重复班级 CRUD）。
- **导入学生**（新页面）：
  - 支持 `01 张三`、`01,张三`、Tab 分隔、`姓名,学号`、仅姓名（自动分配最小可用学号）；CSV/TXT 文件（自动识别 UTF-8 / GBK / UTF-16 BOM）或直接粘贴；
  - 实时预览：可导入人数、自动分配数、逐行错误、重名警告、名单预览；
  - 导入前不写库；仓库事务内再次校验；不覆盖、不重排、不占用历史学号；
  - 逐行错误会明确指出学号/姓名问题；导入成功自动返回。
- 删除学生：若已有成绩，提示“历史成绩保留姓名快照、学号不可复用”；无成绩则正常删除。
- 考试进度随名单变化自动校正；删除班级会级联删除学生、考试与成绩（有确认与数量说明）。

### 4. 成绩与分析：批改时快照，不再随答案键漂移

- 成绩写入时快照：`studentName`、`detailsJson`（逐题：正确答案、学生答案、对/半对/错/未答、得分、满分）、`partialCount`。
- 统计口径：
  - 正确 / 半对 / 错误 / 未答四类互斥；单选涂多、多选含错项算“错误”，不再算“未答”；
  - 多选：全对满分；无错项但少选半对（半题分）；含错项 0 分；未答 0 分；
  - 及格线 60%；分数分布按满分动态 5 段（100 分制：80-100、60-79、40-59、20-39、0-19）；
  - 易错题 = “未全对”（半对 + 错误）人数，分母为已批人数，按人数降序、题号升序取前 5；未答不计入易错；
  - 之后修改答案键、分值或重新校准，**不改变历史成绩**。
- 成绩详情：平均/最高/最低/及格率、分布、易错题、排名、展开逐题圆点与四类计数；支持 CSV（UTF-8 BOM、字段转义、公式注入防护、含半对列与统计/易错题）。
- 批改结果页：学生姓名、学号、分数环、正确/半对/错误/未答、逐题圆点；可继续批改、查看成绩分析或回首页。
- 重复学号：弹窗对比“已有成绩 vs 本次成绩”；保留原成绩则留在相机继续扫描下一张；覆盖则事务内替换。

### 5. 相机与实时批改

- 保留 **CameraX 实时分析 + 稳定帧自动触发**，不改成按快门。
- 修复 90°/270° 旋转裁剪：改用 `Core.rotate`，画面完整、尺寸正确。
- 图像分析移到独立后台线程；`ImageProxy` 在 `finally` 中关闭；相机权限拒绝/绑定失败有明确页面与重试，不再黑屏。
- 校准与批改共用相机界面：扫描框、扫描线、边框进度、处理中遮罩；校准不一致用底部核对面板。
- 学号必须完整且存在于当前班级名单；否则不保存成绩并给出明确提示。

### 6. 界面与体验

- 统一设计系统（`ui/theme` + `ui/components`）：深蓝渐变 Hero、青绿主色、卡片、状态徽章、分数环、分段 Tab、统一按钮/弹窗/空态/加载态；新应用图标与自适应图标。
- 首页：答题卡 / 班级两个 Tab；状态徽章、校准入口、更多菜单（编辑/删除）；删除逐张确认并说明级联清除；创建班级校验。
- 开始批改：选班级 → 选已校准答题卡 → 实时批改；未校准卡片禁用并引导校准；空态引导。
- 答题卡编辑：概览卡、题数/总分、平均分配 100、每题卡片（选项数、分值、正确答案、单选/多选/清空）、校验、缩略图预览、保存/导出打印；已生成可预览大图。
- 班级详情：概览、学生/考试 Tab、导入名单/添加学生、编辑/删除、考试进度、删除班级确认。
- 导入学生：格式说明、文件/粘贴、实时预览、问题行、重名警告、成功态。
- 成绩详情 / 批改结果 / 设置 / 教程全部重做；设置里版本号动态读取；教程更新为新流程。

### 7. 数据与工程

- 数据库 v3；`MIGRATION_2_3` 给 `grades` 增加 `student_name`、`partial_count`、`details_json`；**移除破坏性迁移**，保留旧数据。
- 成绩写入/覆盖使用 `AppDatabase.withTransaction`，原子完成“校验 →（建考试）→ 写成绩 → 更新进度”。
- 学生写操作（导入/添加/更新/删除/改学号）事务内校验并同步考试总人数/状态。
- 删除 3 个无引用旧文件（旧确认框、旧分数环、旧日志弹窗）；清理旧版“按人数排学号”逻辑。
- 依赖：仅增加 JUnit 4（单元测试）；无网络/云/AI 依赖；`allowBackup=false`。
- 构建配置：版本 `6.0.0` / `versionCode 18`；`settings.gradle.kts` 增加阿里云 Maven 镜像以适配国内网络（官方仓库仍保留）。
- 修复旧版“release 注释说裁剪 x86 但没有真正裁剪”的问题：release 通过 `ndk.abiFilters` 只保留 `arm64-v8a` + `armeabi-v7a`，APK 从约 49.5 MiB 降到 **14.87 MB**；debug 仍含全部 ABI 以便 x86_64 模拟器自测。

## 核心流程

1. **制作答题卡**：首页 → 新建答题卡 → 设置名称、题量、每题选项数（2–8）、分值、正确答案（至少 1 个；多选选多个）→ 保存并生成 → 导出打印（PNG，经系统分享/WPS 等打印）。
2. **校准**：打印后填一份标准卷（建议学号 00、按预设答案填涂）→ 首页点“校准答题卡” → 实时对准、自动定位气泡 → 比对答案；不一致时按提示选择重新校准 / 保持预设 / 采用识别；保存后卡片显示“已校准”。
3. **建班与导入学生**：首页“班级” → 新建班级 → 进入详情 → “导入名单”或“添加学生”；学号 01–99，支持粘贴或 CSV/TXT；预览确认后导入。
4. **实时批改**：底部“批改” → 选班级 + 已校准答题卡 → 开始实时批改 → 对准学生答题卡、保持稳定，自动识别学号与填涂、判分并保存；重复学号选择保留或覆盖。
5. **成绩分析**：批改结果 → 查看成绩分析；或班级 → 考试记录 → 某场考试：统计、分布、易错题、排名、逐题详情、导出 CSV。
6. **其他**：设置 → 使用教程 / 导出使用日志（当前会话）/ 联系作者 / 关于；首页卡片可编辑、重新校准、删除。

## 打印与校准说明（重要）

- 答题卡是 1800px 宽的 PNG（高度随题量变化），**不是固定 A4 PDF**；用 WPS/打印 App 打印时建议横向、保留完整黑色外框、按比例或适度缩放。
- 打印缩放、页边距、纸张方向改变后，气泡相对纸边的位置会变；**换打印设置后请重新校准**。校准会学习真实打印稿的气泡位置；只改标题/分值/答案且布局不变时不需要重校准。
- 标准卷建议填“学号 00”并按编辑页答案填涂；系统不强制 00，但会逐题比对答案。
- 若打印时外框被裁掉/折痕严重/反光，校准可能失败并明确提示重新校准。
- 题量建议：20–60 题较舒适；单张长图在 200 题时气泡会过小，不建议。

## 技术栈

Kotlin 1.9.22 · Jetpack Compose (BOM 2024.02) · CameraX 1.3.1 · OpenCV 4.5.3.0 · Room 2.6.1 · Hilt 2.50 · Navigation Compose · kotlinx.serialization · MVVM。minSdk 26 / targetSdk 34。

## 构建与测试

环境：JDK 17+（本机使用 JDK 21）、Android SDK 34、Gradle 8.5（wrapper）。

```powershell
# 本机 Android SDK 实际位置（环境变量 ANDROID_HOME 可能失效）
$env:ANDROID_HOME = "$env:LOCALAPPDATA\Android\Sdk"
$env:ANDROID_SDK_ROOT = $env:ANDROID_HOME

.\gradlew.bat :app:testDebugUnitTest
.\gradlew.bat :app:assembleDebug
.\gradlew.bat :app:assembleRelease   # 需要仓库根目录 xiaoyuezhu.keystore（gitignore）
```

- Release 签名：`app/build.gradle.kts` 读取仓库根目录 `xiaoyuezhu.keystore`（alias `xiaoyuezhu`，口令见构建配置）。该密钥不在 Git 中，请从原工程/备份恢复并妥善保管；否则无法构建升级包（可临时使用 debug 包）。
- 单元测试（JVM，无 Android/OpenCV 依赖）：`GradeEngineTest`、`AnswerKeyMatcherTest`、`ExamAnalyticsTest`、`ExamCsvExporterTest`、`ExamProgressTest`、`StudentImportParserTest`、`StudentRosterRulesTest`、`GradeDetailTest`、`GradeEntityTest`、`MigrationsTest`、`LayoutMatcherTest` 等。
- 模拟器端到端自测（仅 debug 源码，不进入 release）：
  - `ScannerSelfTestActivity`：真实 Canvas 生成答题卡 → 模拟非等比缩放/页边距的“打印稿” → 真实校准 → 真实扫描 → 判分，覆盖 20 题多选、10 题全 2 选项、12 题混合选项；
  - `SeedDemoActivity`：写入一场含 4 名学生的演示考试，用于看成绩分析/结果页；
  - `ScanResultPreviewActivity`：不经过相机直接预览批改结果页。
  - 运行：`adb shell am start -n com.xiaoyuezhu.app/.debug.ScannerSelfTestActivity`，日志过滤 `ScannerSelfTest`。

## 验证记录

- **JVM 单元测试：117 个全部通过**（11 个测试类，0 failure / 0 error / 0 skipped），覆盖判分、答案键比对、分析/CSV、导入解析/学号规则、数据库实体与迁移、布局匹配等。
- **模拟器端到端扫描自测：`RESULT: ALL PASS`**（Android 14 x86_64 AOSP ATD；真实 Canvas 渲染 → 模拟非等比缩放/页边距 → 真实校准 → 真实扫描 → 判分；20 题多选、10 题全 2 选项、12 题混合选项 3 组场景）。
- **模拟器 UI 实测**：首页（2 答题卡/2 班级/1 已校准）、新建答题卡（输入 20 题答案→保存→导出入口）、班级创建、学生导入（`01 Alice`/`02 Bob`/`Carol`→自动 03→预览→导入→名单刷新）、开始批改入口（未校准禁用与引导）、校准相机（权限请求→CameraX 绑定→取景界面）、成绩分析（4 人：平均 72.5 / 最高 90 / 最低 50 / 及格率 75%；分布 1/2/1/0/0；易错题第 3、8 题各 2/4）、批改结果页（李四 75 分，7/1/1/1，逐题圆点）均正常渲染，无崩溃。
- **Release**：`assembleRelease` + `lintVitalRelease` 通过；APK 14.87 MB（仅 arm64-v8a + armeabi-v7a），versionCode 18 / versionName 6.0.0，v2 签名，证书 SHA-256 `AB:CB:41:AD…B9:47:9E` 与原发布密钥一致。
- **未验证**：真实打印机、真实 OPPO Reno6（PEQM00）相机、真实光照/折痕/打印裁边、真实拍照触发校准/批改（模拟器虚拟摄像头无答题卡）。旋转、页面检测与实际打印偏移仍需真机回归。

## 已知限制

- 仍是单张长图 PNG，非多页 PDF；题量很大时气泡过小；不支持多页答题卡。
- 一张答题卡在一个班级只对应一场考试（按 class + paper 自动创建/复用）；暂不支持同一张卡建多场考试或删除单场考试。
- 学号固定 2 位（01–99），单班最多 99 人；`00` 保留。
- 不支持手写/OCR 识别，不支持云同步/账号/多设备。
- Release APK 只含 ARM ABI（`arm64-v8a` + `armeabi-v7a`），不能在 x86 模拟器安装；debug 包保留全部 ABI。
- 真实打印件的光照、透视、折痕、打印裁边等仍需实物回归；自测只覆盖合成渲染 + 几何变换。
- `ScannerSelfTestActivity` / `SeedDemoActivity` / `ScanResultPreviewActivity` 只存在于 debug 源码，不会进入 release；release 的 `MainActivity` 无启动入口指向它们。

## 版本与分支

| 分支 / tag | 版本 | 说明 |
|---|---|---|
| `master`（默认分支） | **v6.0.0** | 当前首页版本，与 `发行版`、`v6-redesign`、tag `v6.0.0` 同步 |
| `发行版` | **v6.0.0** | 发布分支，与 `master` 同步 |
| `v6-redesign` | **v6.0.0** | 本次大改开发分支（与 `master` 同步）；后续开发可在此分支继续 |
| `v5.0.1`（tag） | v5.0.1 | 上一版已验证版本，提交 `acfd05f` |
| 历史 | v5.0.0 | 更早版本，位于 master 历史中 |

- 从 v5.x 直接安装 v6.0.0 正式 APK 可覆盖安装（同一发布证书）；数据库会从 v2 自动迁移到 v3，旧成绩保留。
- 旧版 v5.0.1 仍可从 tag `v5.0.1`（`acfd05f`）检出；v6 的代码改动在 `f76de31`，随后是 README/APK 提交；tag `v6.0.0` 指向当前发布提交（即 `master`、`发行版`、`v6-redesign` 顶端）。
- 本仓库不包含 keystore；自行构建 release 需恢复 `xiaoyuezhu.keystore`。
- 本次大改未改动原 v5 的 `发行版` 历史提交；`发行版` 仅快进到 v6.0.0。

## 目录结构（主要）

```
app/src/main/java/com/xiaoyuezhu/app/
  engine/        LayoutEngine / CanvasDrawer / PaperGenerator（1800 画布、3 题/行自适应）
  scanner/       PageFinder / BubbleDetector / LayoutMatcher / CalibrationProcessor / FillAnalyzer / ScanProcessor
  grader/        GradeEngine + AnswerKeyMatcher（判分与答案比对纯逻辑）
  domain/        model（Paper/Exam/Grade/GradedQuestion/MasterTemplate/TemplateJson）
                 analytics（ExamAnalytics / ExamCsvExporter）
                 imports（StudentImportParser / StudentRosterRules）
                 repository（接口）
  data/          Room entity/DAO/迁移/Repository 实现
  ui/            theme + components（设计系统）+ home/grading/paper/classui/student/camera/scan/exam/settings/tutorial
  core/log/      Timber 文件日志、崩溃捕获
app/src/test/    117 个 JVM 单测
app/src/debug/   模拟器自测/演示数据（不进入 release）
```

## 联系作者

- QQ：2121815491
- 微信：w0m0s9
- GitHub：https://github.com/luluxiuc
