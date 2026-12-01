# FaceLut 测试报告（Stage 4）

## 1. 环境表

| 项 | 值 |
|---|---|
| 设备 | Android SDK 模拟器 `emulator-5554`（photostack_avd, API 35 x86_64, 1080×2400 @420dpi） |
| App | FaceLut `com.facelut.studio` v1.0.0 (code 1), debug 构建（默认 debug 签名） |
| 日期 | 2026-11-28 |
| 构建产物 | `app/build/outputs/apk/debug/FaceLut-1.0.0-debug-nogit-20261128.apk` |
| 测试基准 | 需求 R1.5 / UI-SPEC R1.5 / 5 页（R1.5 图库贴底提示+网格滚动、编辑页人脸/原图/旋转、滑条手势分层） |
| 目标真机 | Find X7 Ultra（PHY110 / serial 88df9ca7）为当前目标机；ace2（PDHM00，Android 13）为回归机。X7U 已完成 R1.5 受影响项复验，完整 5 页 AC-UI-01 仍待测 |
| 设备治理 | device_guard arm ✓（常亮/解锁/动画关闭），结束前 restore |

**验证层级说明**：静态门（编译/detekt/lint/JVM 单测/init 顺序/insets 静态扫描）+ AVD 预检已执行；R1.1/R1.2 在 ace2 真机完成 SAF 目录选择、真实照片加载、系统返回导航、真实预览/调色/长按对比/批量导出/持久化/日志分享（§8/§9）；R1.3 在目标机 Find X7 Ultra 完成圆点 thumb、恢复按钮、P2/P4 底栏回归（§10）；R1.4 在 X7U 完成滑块视觉重绘与后缀输入框文字可见性复验（§11）；R1.5 在 X7U 完成图库贴底提示/网格滚动、编辑页人脸与原图按住、旋转持久化、滑条手势分层复验（§12）。**X7U 完整 5 页 AC-UI-01、性能埋点、温控仍未执行**。按 builder 规范，模拟器结果只作预检，不顶替目标机验收。

## 2. 结果汇总表

| TC / 项 | FR | 内容 | verify_method | 判定 | 证据 |
|---|---|---|---|---|---|
| BUILD | - | `assembleDebug` | auto | **已验证通过** | APK 生成成功 |
| STATIC-DETEKT | - | `detekt` 0 issues | auto | **已验证通过** | BUILD SUCCESSFUL |
| STATIC-LINT | - | `lintDebug` 0 errors | auto | **已验证通过** | lint-results-debug.html |
| STATIC-INIT | - | `check_init_order.py` 0 命中 | auto | **已验证通过** | 16 文件 0 findings |
| STATIC-BARS | - | `check_systembars.py static` 0 缺 insets | auto | **已验证通过** | 5 Screen 0 suspects |
| FR-001 | FR-001 | 选源文件夹（SAF 系统文件管理器） | manual | **已验证通过（ace2 真机）** | 选择 DCIM/Camera，卡片显示 Camera / 4 张照片；见 `shots/ace2-r1.1-real-photos.png` |
| FR-002 | FR-002 | 选输出文件夹（SAF 系统文件管理器） | manual | **已验证通过（ace2 真机）** | 选择 Pictures 后卡片显示 Pictures；系统根目录可见新建文件夹按钮，见 §8 |
| FR-003 | FR-003 | 照片网格 + 点图进编辑页 | auto | **已验证通过（AVD）** | `shots/FR003_P2_edit.png` + UI dump: page_P2/preview_big/hold_original |
| FR-004 | FR-004 | 预设库列表 + .cube 导入 | manual | **部分通过** | CubeParser 4 条 JVM 单测通过；真机文件选择器分类限制导致导入对话框链路未走通，见 §9 |
| FR-005 | FR-005 | 6 滑块 + 3 曲线实时预览 | auto | **已验证通过（ace2 真机）** | 曝光拖至 72，预览照片明显变亮（`shots/ace2-r1.2-exposure.png`）；曲线表单调性有单测 |
| FR-006 | FR-006 | 长按看原图 | manual | **已验证通过（ace2 真机）** | `motionevent DOWN/UP`：按下徽标“原图”，松开恢复“效果”，真实原图/效果两张位图切换，见 §9 |
| FR-007 | FR-007 | 全局提亮强度 + 编辑页无滑块 | auto | **已验证通过（AVD）** | 拖动滑块 45→50%；编辑页 UI dump 无 boost_slider；批量页快照显示 40% |
| FR-008 | FR-008 | 确认配方进批量 + 摘要 | auto | **已验证通过（AVD）** | `shots/page_P4.png` 摘要显示 LUT/曲线/提亮/导出 |
| FR-009 | FR-009 | 批量转换 + 实时预览 | auto | **已验证通过（ace2 真机）** | 4/4 张真实导出，`shots/ace2-r1.2-batch-running.png` 显示完成卡片 |
| FR-010 | FR-010 | 暂停/继续/停止 | auto | **代码已实现，未单独真机验证** | Repository 中 `batchPaused` + `ensureActive` 控制，UI 按钮已接线 |
| FR-011 | FR-011 | 断点续跑 | auto | **部分通过** | 已完成文件名写入 DataStore，重启后目录/张数恢复已验证；未完成批次的续跑横幅未单独真机验证 |
| FR-012 | FR-012 | 导出规则（原图哈希不变） | auto | **已验证通过（ace2 真机）** | 源图 2,964,388 B / md5 bbfc…，导出 1,539,759 B / md5 b7d5…；后缀 `_edited`，原格式 JPEG |
| FR-013 | FR-013 | 无人脸跳过提亮 | auto | **已验证通过（ace2 真机）** | ML Kit 真实检测，完成卡片显示「跳提亮 3 张」 |
| FR-014 | FR-014 | 非破坏性编辑与持久化 | auto | **已验证通过（ace2 真机）** | 杀进程重启后源目录 Camera/4 张、输出目录 Pictures、配方自动恢复 |
| FR-015 | FR-015 | 并发数 1/2 | auto | **已验证通过（AVD）** | `shots/FR007_P5_settings.png` conc_1 高亮 |
| FR-016 | FR-016 | 诊断日志导出 | auto | **已验证通过（ace2 真机）** | 点“导出”后前台变为 `android/com.android.internal.app.ChooserActivity`，见 §9 |
| FR-017 | FR-017 | 系统返回导航 | manual | **已验证通过（ace2 真机）** | `input keyevent 4`：P2→P1、P4→P2，UI dump 确认 `edit_title` / `gallery_title` |
| FR-018 | FR-018 | 编辑页一键恢复原图 | manual | **已验证通过（X7U 真机）** | 提暗部+参数 -3/19 → 点恢复后曲线回线性、六参数全 0，见 §10 |
| R1.3-UI | FR-005/FR-017 | 圆点 thumb + P2/P4 底栏回归 | auto | **已验证通过（X7U 真机）** | `shots/x7u-r1.3-P2.png` / `P4.png` / `P5.png`，五个 tab resource-id 齐全 |
| R1.4-UI | FR-005/FR-012 | 连续轨道滑块 + 后缀输入框文字可见 | manual | **已验证通过（X7U 真机）** | `shots/x7u-r1.4-P2-slider.png`、`P5-input.png`、`P5-slider-tapped-crop.png`，见 §11 |
| REAL-PHOTOS | FR-003 | 图库显示真实照片而非 mock | manual | **已验证通过（ace2 真机）** | 源目录选 Camera 后显示 4 张真实图片（3 JPG + 1 GIF），文件名 IMG2026…，无 IMG_0001 mock |
| AC-UI-01 | 全部 | 逐页视觉复刻 | auto | **已验证通过（AVD 预检 5/5）** | 见 §4；真机项待测 |
| BARS-RUNTIME | - | 运行时系统栏交集 | auto | **已验证通过（AVD）** | 34 元素 0 违规（status=136px nav=126px） |
| TC-INTERACTION | 全部 | R1.5 重生成 50 条交互 TC（auto 33 / manual 17） | auto | **历史验证失败（工具兼容性）** | 旧 53 条在 AVD 上因 Compose AlertDialog 独立窗口与执行器快照口径不一致失败；改用 FR 级 adb 真机验证，见 §5/§8/§9 |

## 3. 已测清单

- 全部静态门（编译、detekt、lint、init 顺序、insets 静态扫描）
- AVD 导航闭环：P1↔P2/P3/P4/P5 五页可达，页面锚点 `page_P1`~`page_P5` 均在 UI 树
- 交互闭环：源/输出对话框、照片→编辑页、6 滑块、预设库、批量启动→完成、提亮强度全局生效
- testTag 覆盖：UI 树 21 个 resource-id（P1）与 UI-SPEC 一致，根级 `testTagsAsResourceId` 生效
- 系统栏遮挡：静态 5/5 有 insets，运行时 34 元素 0 交集违规
- 日志基建：breadcrumb 正确记录 `dir_src click` / `param_highlights input` / `btn_start click` 等
- 5 页截图 + 设计稿渲染 + SSIM + 语义终判（全部 PASS）

## 4. 逐页视觉验收表（AC-UI-01，AVD 预检）

| 页面 | 到达路径 | 设备截图 | 设计稿渲染 | SSIM | 语义 verdict | 判定 |
|---|---|---|---|---|---|---|
| P1 图库 | 冷启动 | `shots/page_P1.png` | `compare/P1_design.png` | 0.575 | PASS：标题/源输出卡片/12 缩略图/按钮/5tab 齐全，无遮挡 | 已验证通过（AVD） |
| P2 编辑 | P1 点第一张照片 | `shots/page_P2.png` | `compare/P2_design.png` | 0.599 | PASS：大图/LUT 条/长按按钮/6 滑块/曲线/确认按钮，无提亮滑块 | 已验证通过（AVD） |
| P3 预设库 | P1 点预设 tab | `shots/page_P3.png` | `compare/P3_design.png` | 0.897 | PASS：标题/预设列表/导入按钮 | 已验证通过（AVD） |
| P4 批量 | P1 点批量 tab | `shots/page_P4.png` | `compare/P4_design.png` | 0.878 | PASS：标题/摘要卡片/开始按钮 | 已验证通过（AVD） |
| P5 设置 | P1 点设置 tab | `shots/page_P5.png` | `compare/P5_design.png` | 0.869 | PASS：7 个设置项齐全 | 已验证通过（AVD） |

**覆盖率：AVD 预检已比对 5/5 页；目标真机 0/5（待测）。**

SSIM 低于 0.85 的原因（P1/P2）：设计稿状态栏 mock 高 72px，真机实际 136px，裁切对齐偏差；缩略图设计稿用 SVG 艺术图、App 用色块模拟，像素必然不同。按规范以语义终判为准。

## 5. 问题清单

1. **交互 TC 执行器窗口模型不兼容**（工具侧）：`run_interaction_tcs.py` 在对话框打开后只 dump 到对话框窗口，但期望快照要求主页面元素同时可见，导致 45 条 auto TC 全判验证失败/待测。截图证据（`TC-P1-dir_src-click_after.png`）证明对话框正确弹出、选项齐全。未篡改期望值；FR 级手工 adb 验证作为补充证据。
2. **R1.2 已消除 mock 数据源**：LUT 解析、调色管线、ML Kit 人脸蒙版、SAF 全清导出、DataStore 持久化、批量断点状态均已接入；`.cube` 真机导入对话框链路仍受文件选择器分类限制未走通。
3. **目标机未连接**：Find X7 Ultra 的 AC-UI-01、性能埋点（20 张中位数）、温控降频拐点均未执行；ace2 只作验证机。
4. **打包签名**：未提供用户 keystore，debug 包用默认签名；release 打包在打包确认门后执行。

## 6. 人工步骤清单

| 项 | 步骤 | 预期 | 记录方式 |
|---|---|---|---|
| FR-004 导入 .cube | 真机点"导入 .cube 文件"→ 选真实文件 → 命名保存 → 编辑页 LUT 条出现 | 新预设可选用 | 截图 |
| FR-006 长按看原图 | 真机编辑页长按按钮 → 显示原图标签"原图"；松开恢复"效果" | 无闪烁、自然 | 录屏/截图 |
| FR-011 断点续跑 | 真机批量中杀进程 → 重启 → 图库显示"未完成批次" → 续跑不重不漏 | 已导出项跳过 | 截图 + 文件数 |
| FR-012 导出规则 | 真机批量处理 HEIF/JPEG 混合样片 → 核对 `_edited` 后缀、格式保持、原图哈希不变 | 哈希前后一致 | sha256sum |
| FR-016 日志导出 | 真机打开诊断日志开关 → 导出 zip → 系统分享打开 | zip 可解压 | 截图 |
| AC-UI-01 真机 | Find X7 Ultra 安装 → 逐页截图与设计稿比对 → `check_systembars.py runtime` | 5/5 页零违规 | 截图 + JSON |
| 性能 | 真机按阶段 `System.nanoTime()` 埋点跑 20 张取中位数，`dumpsys thermalservice` 看拐点 | 12MP JPEG 0.2-0.5s/张 | 日志 |

## 7. 门禁结论

- 静态检查门：**通过**（编译 ✓ / detekt 0 / lint 0 / JVM 单测 8/8）
- 全部 auto 类 FR：ace2 真机 **大部分通过**（预览/调色/导出/持久化/日志分享已验证；暂停续跑细项未单独验证）
- AC-UI-01 逐页：**AVD 预检 5/5 通过，目标真机 Find X7 Ultra 0/5 待测**（覆盖率未达 100%）

**结论：核心功能已在 ace2 真机跑通，但未通过完整验收。** 目标交付机验收、性能/温控、`.cube` 真机导入链路、release 签名包仍待补。按 builder 规范，不进入打包确认门。

## 8. R1.1 真机验证补充（2026-11-28，ace2）

设备：ace2（OPPO Ace2 / PDHM00，Android 13，1080×2400 / 480dpi = 360×800dp），serial `2e304d68`。
产物：`app/build/outputs/apk/debug/FaceLut-1.0.0-debug-nogit-20261128.apk`（R1.1 重建）。
静态门复跑：`assembleDebug` ✓ / `detekt` 0 issues ✓ / `lintDebug` 0 errors ✓ / `check_init_order` 17 文件 0 命中 ✓ / `check_systembars static` 5 Screen 0 suspects ✓。

| 项 | 真机操作与证据 | 判定 |
|---|---|---|
| 源目录 SAF | 点源卡片 → 系统文件管理器 → DCIM → Camera → 使用此文件夹 → 系统授权"允许"；App 卡片显示 `Camera` / `4 张照片`，UI dump 出现 `IMG20261108200625.jpg` 等真实文件名；`shots/ace2-r1.1-real-photos.png` 显示 3 张真实照片缩略图（不再是渐变色块/IMG_0001 mock） | 已验证通过 |
| 输出目录 SAF | 点输出卡片 → 系统文件管理器（根目录可见"新建文件夹"按钮，满足新建/选择诉求）→ Pictures → 使用此文件夹 → 允许；卡片更新为 `Pictures`；`shots/ace2-r1.1-final.png` | 已验证通过 |
| 系统返回导航 | 点真实照片进 P2，`input keyevent 4` → UI dump 出现 `gallery_title`；P2 确认配方进 P4 后再返回 → UI dump 出现 `edit_title`（P2）；再返回 → P1 | 已验证通过 |
| 首次返回栈 bug | 初版把 P2 当 tab 根页，P2 返回直接退出；已改为 P1 复位、其余页面入栈，重建后复测通过 | 已修复 |

**已知限制（如实）**：
- treeUri 仅保存在内存 Repository，杀进程/重启后需重新选目录；DataStore 持久化（FR-014）仍未接入。
- 目录只枚举所选文件夹的直接子项，不递归；Camera 下 3 JPG + 1 GIF，GIF 缩略图全黑（系统 `loadThumbnail` 表现）。
- 目标交付机 Find X7 Ultra 的 AC-UI-01 5 页、性能埋点、温控仍未测；真实 LUT 渲染、人脸提亮、文件导出仍是 M1-M4。
- release 包仍在打包确认门，需用户提供 keystore。

**R1.1 结论**：SAF 目录选择、系统返回导航、图库真实照片三项已在 ace2 真机验证通过；完整验收仍未通过。

## 9. R1.2 真实功能验证（2026-11-28，ace2）

产物：同一 debug APK 的 R1.2 重建版（ML Kit bundled face detection 16.1.7 + DataStore + 真实引擎）。
静态门：`assembleDebug` ✓ / `detekt` 0 / `lintDebug` 0 / `testDebugUnitTest` **8/8 通过**（CubeLutTest 4 + TonePipelineTest 4）。

| 项 | 真机操作与证据 | 判定 |
|---|---|---|
| 真实预览 | 点 `IMG20261108200625.jpg` 进 P2，预览区显示真实作业纸照片（非渐变占位），`shots/ace2-r1.2-edit.png` | 已验证通过 |
| 长按看原图 | `motionevent DOWN` 徽标变「原图」并切换原图位图；`UP` 恢复「效果」，`shots/ace2-r1.2-hold-original.png` | 已验证通过 |
| 调色生效 | 曝光滑块拖到 72，预览照片明显变亮，`shots/ace2-r1.2-exposure.png` | 已验证通过 |
| 持久化恢复 | 杀进程重启后源目录 Camera / 4 张、输出目录 Pictures、配方自动恢复，UI dump `shots/r2.xml` | 已验证通过 |
| 批量导出 | 确认配方进 P4 → 开始转换 → `成功 4 / 4 张 · 跳提亮 3 张`，输出目录生成 3 个 `_edited.jpg` + 1 个 `_edited.png`，`shots/ace2-r1.2-batch-running.png` | 已验证通过 |
| 非破坏性 | 源图 2,964,388 B / md5 `bbfc5b…`；导出图 1,539,759 B / md5 `b7d57a…`，原图未改 | 已验证通过 |
| 人脸检测 | ML Kit 真实检测，3 张作业纸无脸被跳过提亮；GIF 导出为 PNG（源 mime 不支持保持） | 已验证通过 |
| 日志分享 | 设置页点「导出」→ 前台 `android/com.android.internal.app.ChooserActivity`，`shots/ace2-r1.2-log-export.png` | 已验证通过 |
| .cube 导入 | 解析器 JVM 单测通过（1D/3D/DOMAIN/错误行数）；真机文件选择器把 `.cube` 归为 BIN、分类下滚动不稳定，导入对话框链路未走通 | **未验证** |

**过程中修复**：
1. ML Kit 版本由不存在的 17.0.7 改为仓库实际最新的 16.1.7。
2. CubeParser 的 DOMAIN_MIN/MAX 误把键名当数值解析，已修正（`parts.drop(1)`）。
3. DataStore 持续 collect 会在导入后回写覆盖内存选中态，改为启动时 `first()` 恢复一次。
4. OPPO 在命名对话框阶段重建 Activity 导致 SAF URI 丢失；待导入 URI 改由 Repository 持有，并给 Activity 加 `configChanges` 自处理。
5. 常量必须置于 `companion object`；`ensureActive()` 需 `currentCoroutineContext()` 接收者。

**已知限制（如实）**：
- `.cube` 真机导入未验证；预设页「删除」与重命名已接线但未做真机回归。
- 人脸蒙版是椭圆软边近似（ML Kit 轮廓外接框），非逐像素曲面；GIF 只导出首帧并转 PNG。
- 批量实时预览使用 1024px 解码，完成后 bitmap 未显式 recycle，长批次内存占用待观察。
- 断点续跑的状态已持久化，但「中途停止→重启→续跑」未单独真机演示。
- 性能埋点、温控、Find X7 Ultra 验收、release keystore 仍未完成。

**R1.2 结论**：核心修图链路（真实照片 → 调色/人脸提亮 → SAF 非破坏性导出 → 持久化）在 ace2 真机跑通；完整验收仍未通过。

## 10. R1.3 X7U 真机复验（用户批准后立即执行）

**环境**：Find X7 Ultra（PHY110 / `88df9ca7`），debug 签名，APK `FaceLut-1.0.0-debug-nogit-20261128.apk` 覆盖安装；`device_guard arm/check` 全程通过，结束前 restore。需求/UI-SPEC 升 R1.3，交互 TC 重生成 48 条（auto 34 / manual 14）。

**代码改动**：`Components.RoundSliderThumb` 12dp 圆点 + `SliderDefaults.colors` 统一主色；`EditScreen`、`SettingsScreen` 的 Slider 全部换自定义圆点 thumb；`EditScreen` 曲线行新增 `btn_restore`，点击调 `repo.resetToOriginal()`（LUT 回中性、曲线回线性、六参数归零、退出对比态并触发预览重算）；`EditScreen`/`BatchScreen` 补回 `BottomTabs`，与设计稿 P2/P4 一致。

**静态门**：`assembleDebug` ✓；`detekt` 0 issues ✓；`lintDebug` 0 errors ✓；JVM 单测 8/8 ✓；`check_init_order.py` 24 文件 0 命中 ✓；`check_systembars.py static` 5 Screen 0 suspects ✓。

| 项 | X7U 操作与证据 | 判定 |
|---|---|---|
| 滑块圆点 | P2 `shots/x7u-r1.3-P2.png`、P5 `shots/x7u-r1.3-P5.png`：六个调色滑块与提亮强度滑块 thumb 均为橙色圆点，不再为竖条 | 已验证通过 |
| P2 底栏 | `shots/x7u-r1.3-P2.xml`：`tab_gallery/edit/presets/batch/settings` 五个 resource-id 全部存在 | 已验证通过 |
| P4 底栏 | `shots/x7u-r1.3-P4.png` + `.xml`：五个 tab 可见且 resource-id 齐全，恢复设计稿外观 | 已验证通过（实现回归设计稿，非新需求） |
| 底栏导航 | P2 点 `tab_batch` 到 `page_P4`；P4 点 `tab_settings` 到 P5，证明 P2/P4 底栏可交互 | 已验证通过 |
| 恢复按钮 | 先切「提暗部」并把曝光拖到 -3、饱和 19（`x7u-r1.3-before-restore.xml`）；点恢复后曲线标题回「线性」、六参数全 0、LUT 保持「中性」（`x7u-r1.3-after-restore.xml`） | 已验证通过 |

**限制（如实）**：X7U 当前未配置源目录/真实照片，因此本次只验证 UI 与状态复位；非中性 LUT 的复位分支由代码审查覆盖，未在真机用已导入 .cube 复验。`.cube` 真机导入、完整 5 页 AC-UI-01、性能埋点/温控、release keystore 仍未完成。

**R1.3 结论**：用户本轮反馈的三项（圆点 thumb、恢复按钮、P2/P4 底栏）在目标机 X7U 上已复验通过；完整项目验收仍待 X7U 全页 AC-UI-01 与剩余性能/打包项。

## 11. R1.4 X7U 真机复验（滑块断层与后缀文字不可见）

**环境**：Find X7 Ultra（PHY110 / `88df9ca7`），debug 签名同一 APK 路径覆盖安装；`device_guard arm/check/restore` 全程通过。需求升 R1.4，UI-SPEC 仍 R1.3（本次为修复实现偏离设计稿，非新增视觉需求），交互语义未变，TC 保持 48 条。

**根因与改动**：
- 滑块：R1.3 使用 Material3 `Slider` + 自定义 12dp thumb，Material3 默认轨道在 thumb 两侧按默认 thumb 半径预留空隙，导致圆点周围出现黑边/断层，轨道末端另有多余小圆点。改为 `Components.DotSlider` 自绘：一条 3dp 连续圆角轨道（已调橙色、未调灰色）、半径 6dp 的橙色圆点直接覆盖在轨道上；`pointerInput` + `awaitPointerEventScope` 处理按下/拖动映射值。
- 后缀输入框：`BasicTextField` 未指定 `textStyle`，默认 `LocalContentColor` 在深色背景上几乎与背景同色。显式设置 `TextStyle(color = TextPrimary, fontSize = 12.sp)` 并按设计稿补 1dp `Divider` 边框。

**静态门**：`assembleDebug` ✓；`detekt` 0 issues ✓；`lintDebug` 0 errors ✓；JVM 单测 8/8 ✓。

| 项 | X7U 操作与证据 | 判定 |
|---|---|---|
| P2 六滑块外观 | `shots/x7u-r1.4-P2-slider.png`：橙色已调段与灰色未调段连续无黑边，圆点紧贴轨道，轨道末端无多余小圆点，与设计稿一致 | 已验证通过 |
| P5 提亮滑块外观 | `shots/x7u-r1.4-P5-slider.png`：同上，45% 位置圆点紧贴连续轨道 | 已验证通过 |
| 滑块交互 | P5 点击 `boost_slider`（bounds `[666,480][1237,576]`）x=1100：45% → 76%，圆点与橙色填充同步移动（`shots/x7u-r1.4-P5-slider-tapped-crop.png`）；随后点 x=926 恢复 45% | 已验证通过 |
| 后缀输入框 | `shots/x7u-r1.4-P5-input.png`：`_editekjkd` 以浅色文字清晰显示，深底 + 1dp 边框，不再与背景同色；UI dump 仍可见 `suffix_input` | 已验证通过 |

**限制（如实）**：本次只改视觉与文字配色，未重复验证导出/人脸提亮等引擎链路；X7U 真机上的后缀值 `_editekjkd` 为先前测试遗留的持久化数据，未擅自重置。`.cube` 真机导入、完整 5 页 AC-UI-01、性能埋点/温控、release keystore 仍未完成。

**R1.4 结论**：用户本轮反馈的两处显示问题在目标机 X7U 上均已复验通过；完整项目验收仍待 X7U 全页 AC-UI-01 与剩余性能/打包项。

## 12. R1.5 X7U 真机复验（grillme 共识实现）

**环境**：Find X7 Ultra（PHY110 / `88df9ca7`），debug 签名，APK `FaceLut-1.0.0-debug-nogit-20261128.apk` 覆盖安装；`device_guard arm/check/restore` 全程完成。需求/UI-SPEC R1.5，交互 TC 重生成 50 条（auto 33 / manual 17）。

**代码改动**：
- P1：`btn_set_first` 改为贴底纯文字 `ref_hint`「选择参考图片」（不可点击、固定在 BottomTabs 上方）；照片网格由嵌套 `LazyVerticalGrid(userScrollEnabled=false)` 改为外层 `verticalScroll` 内的普通 `Column/Row` 网格（含空格补齐），修复大量照片滚不动；末行单张不再拉伸整行。
- P2：LUT 行拆为整行 chip + 操作行；`hold_original` 改名「原图」并与中性同高，左侧新增 `hold_face`「人脸」按住按钮；新增 `btn_rotate`「旋转 ↻」；仓库新增 `noFaceBitmap`（`boost=0` 调色预览）供人脸对比，旋转角度按文件名写入 DataStore（`PreferencesStore.rotations`），`graphicsLayer{rotationZ}` 只转预览（含对比画面），不进导出。
- `DotSlider` 手势分层：首次移动按 `|dx|/|dy|` 判定，横向调色并消费事件，纵向不消费放行父级 `verticalScroll`。

**静态门**：`assembleDebug` ✓；`detekt` 0 issues ✓；`lintDebug` 0 errors ✓；JVM 单测 8/8 ✓；`check_init_order.py` 24 文件 0 命中 ✓；`check_systembars.py static` 5 Screen 0 suspects ✓。

| 项 | X7U 操作与证据 | 判定 |
|---|---|---|
| P1 贴底提示 | `shots/x7u-r1.5-P1.png`：底部「选择参考图片」在五个标签上方，UI dump 有 `ref_hint`（`[0,2686][1440,2862]`），无 `btn_set_first` | 已验证通过 |
| P1 网格滚动 | 上滑后首张从 y=1008→310，末张 `DSC02081.JPG` 完整可见（`shots/x7u-r1.5-P1-scrolled.png`）；末行单张等宽不再拉伸（`P1-grid-final.png`） | 已验证通过 |
| P2 按钮行 | `shots/x7u-r1.5-P2.png`：`hold_face`/`hold_original`/`btn_rotate` 均可见，「原图」为单字标签，三者与中性同高 | 已验证通过 |
| 旋转与角标 | 点 `btn_rotate`：大图顺时针 90°（人物横躺）+ 右下角「↻ 90°」（`P2-rotate90.png`） | 已验证通过 |
| 旋转持久化 | P2→返回 P1→再进同图仍「↻ 90°」（`x7u-r1.5-rot-persist.xml`）；`am force-stop` 冷启动后再进同图仍「↻ 90°」（`x7u-r1.5-rot-cold.xml`） | 已验证通过 |
| 按住原图 | `input motionevent DOWN/UP`：`DOWN` 时标签「原图」（`x7u-r1.5-hold-original.xml`），`UP` 后回「效果」（`x7u-r1.5-release.xml`） | 已验证通过 |
| 按住人脸 | `DOWN` 在 `hold_face`：标签「无人脸提亮」、按钮高亮、画面仍调色（`x7u-r1.5-hold-face.png`） | 已验证通过 |
| 滑条手势分层 | 在 `param_exposure` 上纵向滑 950px：滑块从 y=2504→1726、曝光仍 45（`x7u-r1.5-slider-vscroll.png`）；横向拖：45→4（`x7u-r1.5-slider-hdrag.png`），证明横调色/纵滚动分层生效 | 已验证通过 |

**限制（如实）**：旋转持久化当前只验证单张照片 90°；180/270 循环与「不同照片各自角度」为代码逻辑覆盖（`rotations[name]` map），未在真机逐项演示。横向拖动测试后曝光由 45 变为 4，已拖回约 46（像素取整差 1），未精确复位到 45。`.cube` 真机导入、完整 5 页 AC-UI-01、性能埋点/温控、release keystore 仍未完成。

**R1.5 结论**：本轮 grillme 五项（贴底提示、网格滚动、原图/人脸按住、旋转持久化、滑条分层）在目标机 X7U 上均复验通过；完整项目验收仍待全页 AC-UI-01 与剩余性能/打包项。

## 13. R1.6 X7U 真机复验（人脸补光自然化 / 缩放 / 提速 / 文案等宽）

**环境**：Find X7 Ultra（PHY110 / `88df9ca7`），同一 debug 签名覆盖安装；`device_guard arm/check` 通过。需求/UI-SPEC 升 R1.6，交互 TC 重生成 50 条（auto 33 / manual 17），P2 设计稿渲染 `compare/P2-r1.6-design.png`。验证前先把遗留六参数复位为 0（点 `btn_restore`），并把遗留的 14% 提亮强度拖回 46%（目标 45%，像素取整差 1）。

**代码改动**：
- `TonePipeline`：人脸提亮由「R/G/B 向纯白线性插值」改为亮度域乘法增益 `gain = 1 + mask·boost·(1-luma²)²·1.2`，保 R:G:B 比例与饱和度；高光 roll-off + 轻微暖调；`FaceMaskDetector` 增加 0.25 径向衰减，避免整脸平板推亮。
- `ImagePipeline`：新增按 URI 的 `PreviewCache`（2048 源像素 + 720 草稿源像素 + 一次 ML Kit 蒙版 + 下采样草稿蒙版 + 未处理原图），`renderCached / renderNoFaceCached / originalCached`；导出路径仍全分辨率解码，不受影响。
- `FaceLutRepository`：双级预览（拖动中 720 草稿节流 60ms、松手 2048 全清 debounce 220ms）；`setHoldFace/requestNoFace` 让「无人脸提亮」对比图只在按住时按需生成；`preview draft/full ...ms` INFO 埋点。
- `EditScreen`：`previewZoom` 自定义 `pointerInput`（两指中心 1–4× 缩放、放大后单指平移并 clamp、双击复位、1× 时放行页面滚动），缩放/平移/旋转同时作用于三种对比画面、不进导出不持久化；文案与等宽布局定稿。

**静态门**：`assembleDebug` ✓；`detekt` 0 issues ✓；`lintDebug` 0 errors ✓；JVM 单测 10/10 ✓（新增 2 条彩色肤色/高光用例）；`check_init_order.py` 24 文件 0 命中 ✓；`check_systembars.py static` 5 Screen 0 suspects ✓；X7U `runtime` 55 元素 0 违规 ✓；crash buffer 无 FATAL ✓。

### 13.1 改前/改后单次预览耗时（同机同图，BC 日志时间戳，boost 均为 14%）

| 轮次 | R1.5 旧包端到端 | R1.5 估算渲染（减 180ms debounce） | R1.6 草稿 | R1.6 全清 | R1.6 端到端到全清 |
|---|---|---|---|---|---|
| 1 | 4235 ms | 4055 ms | 46 ms | 397 ms | 618 ms |
| 2 | 4239 ms | 4059 ms | 55 ms | 390 ms | 616 ms |
| 3 | 4160 ms | 3980 ms | 42 ms | 379 ms | 603 ms |
| 中位数 | 4235 ms | 4055 ms | 46 ms | 390 ms | 616 ms |

**结论**：稳态单次全清渲染 4055 ms → 390 ms（≈10.4×），拖动到可见反馈从 ~4.2 s 降到 46 ms 草稿首帧，端到端 4235 → 616 ms（≈6.9×）。改前每次滑块变化都重复 3 次解码 + 1 次 ML Kit + 2 遍 2048 逐像素循环；改后拖动只跑缓存上的单遍循环。**口径说明**：改后数值为缓存命中后的稳态；首次进入编辑页的一次性解码 + 人脸检测未计入，导出仍全分辨率解码。

### 13.2 人脸补光 A/B（46% 强度，同一张 DSC01778.JPG，脸部区域 (540,960)-(750,1230)）

| 画面 | 平均亮度 | 平均饱和度 | 近白像素占比 | 视觉 |
|---|---|---|---|---|
| 无人脸提亮（按住「人脸」） | 144.7 | 0.206 | 5.26% | 基准 |
| R1.6 效果 | 152.1 | 0.208 | 5.26% | 肤色有血色、无灰白平板感、额头鼻梁无死白、脸缘无白圈、明暗立体感保留 |

脸部 41.92% 像素亮度变化 >8、最大差 35；饱和度未下降（略升 0.002），近白比例未增加。证据：`shots/x7u-r1.6-P2-effect45.png` / `x7u-r1.6-hold-face45.png` / `x7u-r1.6-hold-face.png`（14% 时同样生效）。

### 13.3 交互与布局验证

| 项 | X7U 操作与证据 | 判定 |
|---|---|---|
| 文案定稿 | UI dump：`旋转`（无 ↻）、`导入`、`预设`、`确认效果，批量转换`（无箭头符号）；角标 `90°` 亦去箭头 | 已验证通过 |
| 等宽 50% | `btn_import_cube [48,1414][708,1606]` 与 `btn_to_presets [732,1414][1392,1606]` 各 660px，左右边缘与上方三按钮行同为 48/1392 | 已验证通过 |
| 等宽 25% | 线性/S 曲线/提暗部/恢复 `[48,366] [390,708] [732,1050] [1074,1392]` 各 318px、间距 24px 平铺整行 | 已验证通过 |
| 无人脸对比按需生成 | `motionevent DOWN` 在「人脸」：按钮高亮 + 徽标「无人脸提亮」，画面变暗（先 720 草稿后 2048）；`UP` 后回「效果」、按钮复位（`x7u-r1.6-release.png`） | 已验证通过 |
| 手势分层不回归 | 预览区单指 swipe 后 `preview_big` bounds 由 `[48,432][1392,1776]` 变为 `[48,384][1392,998]`（页面滚动、手势放行）；双击预览区后 App 仍在前台、无崩溃 | 已验证通过 |
| 系统栏 / 崩溃 | static 5 Screen 0 suspects；runtime 55 元素 0 违规；crash buffer 空 | 已验证通过 |

### 13.4 四态与遗留

- **人工待执行（M-13）**：双指 1–4× 缩放、放大后单指平移、双击复位、三种对比画面同步缩放。adb `input` 无法注入双指 MotionEvent，需人工在 X7U 操作：进入 P2 → 双指在预览区由近及远张开 → 观察以两指中点放大 → 单指拖动不越界 → 双击回 1× → 按住「人脸」/「原图」确认同步 → 返回 P1 再进入确认归 1×。代码已实现且编译/静态门通过，但未在真机双指复现。
- **本版未重跑**：完整 5 页 AC-UI-01 逐页截图比对（R1.6 仅 P2 用无障碍树 + 截图做语义验收）；`.cube` 真机导入；性能埋点中位数/温控拐点；release keystore —— 均为既有独立遗留，不并入 R1.6。
- **持久化遗留（未擅自重置）**：设置页输出后缀仍为 R1.4 测试值 `_editekjckd`；本版仅把提亮强度由遗留的 14% 调到 46%（目标 45%，像素取整差 1），供 A/B 使用。

**R1.6 结论**：人脸补光自然化、双级预览提速、文案与等宽布局、按住对比按需生成在目标机 X7U 上均**已验证通过**；双指缩放/平移为**人工待执行**（工具限制），其余四项遗留保持未测。

## 14. R1.6.1 批量转换闪退修复（X7U 取证 → 修复 → 复测）

**用户反馈**：「批量转换的时候闪退」。按调试铁律先取证再改：crash buffer 与按描述复现（进入 P4 → 点 `btn_start`）得到同一堆栈。

### 14.1 改前证据与根因

- `shots/x7u-r1.6-batch-crash.log`（21:40:00，用户反馈时刻）与 `shots/x7u-r1.6-batch-crash-repro.log`（21:42:40，复现，点击后约 5s）：
  `java.lang.OutOfMemoryError: Failed to allocate a 36000019 byte allocation with 17987792 free bytes and 17MB until OOM, target footprint 268435456, growth limit 268435456`，
  栈顶 `ImageConvertUtils.convertToNv21Buffer` → ML Kit 人脸检测，线程 `pool-5-thread-4`。
- 36000019 B ≈ 6000×4000×1.5，即源图为 24MP；本机 `dalvik.vm.heapgrowthlimit=256m`。
- 根因：`ImagePipeline.export` 全分辨率解码后 `process()` 同时持有 source Bitmap、pixels IntArray、output IntArray、result Bitmap 与全分辨率人脸蒙版 FloatArray（24MP 下各约 96MB，合计约 480MB），并对全分辨率图跑 ML Kit（NV21 36MB）；R1.6 的 2048 预览缓存（约 52MB）与 state 中的预览 Bitmap 又常驻，必然越过 256MB 堆上限。

### 14.2 修复（最小范围）

- `ImagePipeline.export` 改为 `processInPlace`：全分辨率**分块（128 行/tile）就地处理**，只保留一份源 Bitmap；人脸检测在 1024 长边小图上做，椭圆按帧比例放大后按 tile 栅格化蒙版，不再分配全分辨率 FloatArray / 中间数组；导出仍为全清 6000×4000。
- `FaceMaskDetector` 拆出 `FaceEllipse / FaceScan / detectFaces / rasterizeFaceMask`（纯 Kotlin，供分块复用）；新增 3 条 JVM 单测断言「分块蒙版 == 整图蒙版」「分块调色 == 整图调色」「椭圆按帧比例缩放」。
- `FaceLutRepository.startBatch`：批量开始前取消预览 job、清 2048 预览缓存与无人脸对比帧，释放常驻内存；保留 P2 正在显示的 preview/original Bitmap；`exportOne` 的 `IllegalStateException` 日志补 throwable 堆栈。
- `AndroidManifest` 加 `android:largeHeap="true"` 作为 50MP 超大图兜底（本机 `heapsize=512m`）。
- 修复中新暴露的第二处问题：BitmapFactory 返回的位图可能 immutable，`setPixels` 抛无 message 的 `IllegalStateException`（堆栈见 `shots/x7u-r1.6.1-batch-stack.log`），首轮复测曾导致 7/7 张被判「图片无法解码」；`decode` 加 `inMutable = true`，`export` 对非 mutable 位图复制为可写副本后再分块写回。

### 14.3 复测证据（X7U，同一 7 张 24MP 图，boost 46%，同签名覆盖安装）

| 项 | 改前 | 改后 |
|---|---|---|
| 点「开始批量转换」 | 约 5s OOM 崩溃 | 38.6s 完成，`batch finished: 7 / 7`，crash buffer 0 条 FATAL |
| 完成页 | — | 「批量转换完成 / 成功 7 / 7 张 · 跳提亮 6 张」（`shots/x7u-r1.6.1-batch-done.png`） |
| 输出文件 | — | `/storage/emulated/0/测试P图结果` 新增 7 个 `*_editekjkd.jpg`（21:51）；抽样 DSC01778 / DSC01871 源 6000×4000 → 导出 6000×4000 |
| 内存 | 崩溃时 footprint 268MB / 上限 256MB | 运行期最大 PSS 346MB（largeHeap 生效），无 OOM |
| 质量门 | — | `assembleDebug` ✓、`detekt` 0、`lintDebug` 0 errors、JVM 单测 13/13、`check_init_order` 24 文件 0 命中、`check_systembars static` 5 Screen 0 suspects |
| 回归 | — | 批量后回 P2：预览 / 按住原图 / 按住人脸均正常；拖滑条重建缓存后 `preview draft 42ms / full 371ms`（与 §13 基线一致）；无 `export decode failed`、无崩溃 |

### 14.4 四态与遗留

- **已验证通过**：批量不再闪退、7/7 张全分辨率真实导出、编辑页预览与双级提速回归、静态/单测门、设备守护 arm→check→restore。
- **人工待执行 / 未测**：50MP 级（8192×6144 等）超大照片的批量导出（当前 7 张均为 24MP，已加 largeHeap 兜底但未实跑 50MP）；双指缩放 M-13 仍待人工。
- **既有遗留不变**：`.cube` 真机导入、完整 5 页 AC-UI-01、性能埋点/温控、release keystore；设置页输出后缀仍为 R1.4 测试值 `_editekjkd`（未擅自重置，故导出文件名带该后缀）。

## 15. R1.6.2 · 「7 张都有人脸，6 张跳提亮」根因与修复（X7U）

### 15.1 取证与根因

用户反馈批量完成页显示「成功 7 / 7 张 · 跳提亮 6 张」，但 7 张照片都明显有人脸。判定链路：`exportOne` 用 `result.faceCount == 0` 写「无人脸 → 跳过提亮」，`faceCount` 来自 `ImagePipeline.processInPlace` 对 1024 长边小图跑的 ML Kit 检测。

| 照片 | EXIF orientation | 原始像素里的人脸 | R1.6.1 检测结果 |
|---|---|---|---|
| DSC01778 | 1（正向横图） | 正向 | faces=1 → 提亮 |
| DSC01781 / 01782 / 01783 / 01871 / 01883 / 02081 | 8（`ORIENTATION_ROTATE_270`，竖拍） | 横躺 90° | faces=0 → 跳提亮 |

证据：`shots/x7u-r1.6.2-src-1-raw-orientation.jpg`（原始像素，人脸横躺）与 `shots/x7u-r1.6.2-src-1.jpg`（按 EXIF 转正，清晰正脸）；`shots/x7u-r1.6.2-src-0.jpg` 为唯一正向的那张。

**根因**：`decode()` 按原始像素解码、不应用 EXIF 方向，而 ML Kit 的正面人脸检测器只认正脸。6 张竖拍照片靠 EXIF 标记在相册里转正，喂给检测器的却是横躺像素，于是全部返回 0 张脸。与 R1.6.1 的 OOM 是两个独立问题；「跳提亮 6 张」与 6 张 `orientation=8` 一一对应。

### 15.2 修复（检测方向对齐，不改显示/导出方向）

- 新增 `androidx.exifinterface:exifinterface:1.3.6`；`ImagePipeline.readExifRotation(uri)` 把 EXIF 的 ROTATE_90/180/270 转成顺时针角度（其余 flip 类标记按 0 处理）。
- `FaceMaskDetector` 新增 `detectFacesAligned(bitmap, rotationCw)`：先把检测帧旋转到正向送 ML Kit，再用 `FaceEllipse.unrotate(...)` 把椭圆中心与半径映射回原始像素坐标；`detectAligned(...)` 直接在原帧坐标系栅格化蒙版。
- 三处检测统一走对齐路径：编辑页 2048 预览缓存 `ensureCache`、批量实时预览 `render/process`、导出 `processInPlace`（椭圆映射回小图后再 `scaled` 到 6000×4000 导出帧）。
- 辅助鲁棒性：导出检测帧 1024 → 1536 长边（实际 2000×1333）、`setMinFaceSize(0.05f)`；导出日志加文件名与 rotation/frame/faces，便于逐张定位。
- 新增 4 条 JVM 单测：EXIF 90/180/270 椭圆往返映射、映射后蒙版峰值仍在人脸中心。JVM 单测 **17/17**（4+7+6）。

### 15.3 真机 A/B（同一 7 张 24MP，boost 46%）

| 版本 | 完成页 | 逐张检测日志 | 耗时 / PSS | 崩溃 |
|---|---|---|---|---|
| R1.6.1（§14） | 成功 7/7 · **跳提亮 6 张** | — | 38.6s / 346MB | 0 |
| EXIF 对齐（1200×800 帧） | 成功 7/7 · **跳提亮 1 张** | rotation=0/270；faces=1,1,2,**0**,2,1,1 | 82.6s | 0 |
| 对齐 + 2000×1333 帧 + minFaceSize 0.05 | 成功 7/7 · **跳提亮 1 张** | `shots/x7u-r1.6.2-batch-detect-final.log` 带文件名 7 行，DSC01783 仍 faces=0 | 96.3s / 418MB | 0 |

- 输出目录新增 7 个 `*_editekjkd (3).jpg`，逐张解码均为 **6000×4000**（与源图一致）。
- 编辑页回归：从图库选竖拍 DSC01781 进入 P2，徽标显示「检测到 1 张人脸」（`shots/x7u-r1.6.2-P2-rotated.png`）；预览、按住对比、滑条均正常，崩溃缓冲 0 条 FATAL。
- 质量门：`assembleDebug`、`detekt` 0、`lintDebug` 0 errors、JVM 单测 17/17、`check_init_order` 24 文件 0 命中、`check_systembars static` 5 Screen 0 suspects；设备守护 arm → 每步 check → restore。

### 15.4 剩余 1 张与已知现象

- **DSC01783 仍漏检**：`shots/x7u-r1.6.2-src-3.jpg` 是低头 3/4 侧脸 + 眼镜、视线朝下，属 ML Kit 正面人脸检测器的姿态边界；把检测帧放大 1.67×、最小人脸比例降到 0.05 后仍为 `faces=0`，已排除方向与尺寸因素。可选后续：换更宽容的检测模型、提供手动圈选人脸、或对漏检帧做整体温和提亮——均需先确认，未实施。
- **EXIF 只用于检测，未用于显示/导出**：竖拍照片在编辑页预览和导出文件里仍是原始像素方向（横躺），截图中可见。这是既有行为，本次未改，因为「按 EXIF 转正显示/导出」会改变导出图像内容与 UI-SPEC，需要单独确认后再做。
- 试探性优化（更大检测帧 + 更低阈值）对该侧脸无效，但保留用于小脸/远景场景；代价是同批耗时 82.6s → 96.3s，已在表中如实记录。
- 其余遗留不变：50MP 批量未实跑、双指缩放 M-13 待人工、`.cube` 真机导入、全页 AC-UI-01、性能温控、release keystore、后缀 `_editekjkd` 未重置。

## 16. R1.8 交互改版（图库/设置双 tab + 编辑页重构 + 滑动切换照片）

### 16.1 变更概览

- 需求：`requirement.md` 升 R1.8（FR-004 LUT/预设功能整体删除、FR-005/006/007/008/014/018/019/020 修订、新增 FR-031 滑动切换；M-06 删除、新增 M-18；页面清单移除 P3）。设计稿 `ui-design.html` 升 R1.8，`sync_engine --check` OK，TC 重生成 38 条（auto 13 / manual 25），`gen_interaction_tcs --check-text` 0 疑似；4 页渲染图 `compare/P{1,2,4,5}-r1.8-design.png`。
- 代码：底栏只留图库/设置；P2/P4 无底栏 push 页；P3 预设页、PresetsScreen、DialogHost（cube 对话框）、LutStore、CubeParser、CubeLut、CubeLutTest 删除；TonePipeline 去 LUT；Recipe 去 lut 字段（解码兼容旧 9 字段格式，真机已验证旧配方"线性/曝光-1"正确恢复）；Repository 改 Photo Picker 导入列表（去重/排尾/uri 持久化/断点随图库重置/选择模式/滑动切换 switchPhoto）；ImagePipeline decode 后统一 EXIF 物理转正（FR-028 全管线竖直）；编辑页重构（提亮强度行迁入、6 参数按钮+共用滑条、上一步/下一步、AppBar Row 修复重叠、previewZoom 整合滑动切换：1x 横拖跟手+1/4 宽度阈值+放大边沿转换+到头阻尼回弹）；图库长按选择模式+滑动连选（onGloballyPositioned 命中测试）+删除确认框；批量页真实缩略图+补选入口；设置页删提亮强度行。

### 16.2 环境与质量门

- 环境：ace2（2e304d68，PDHM00，Android 13，1080×2400）回归机；**X7U（88df9ca7）本轮未连接，全部 AC-UI-01 逐页比对与 X7U 项记待测**。
- 质量门全绿：`assembleDebug` ✓ / `detekt` 0 / `lintDebug` 0 errors / JVM 单测 13/13（CubeLutTest 随功能删除，13 = TonePipeline 8 + FaceMask 5）/ `check_init_order` 19 文件 0 / `check_systembars static` 4 Screen 0；设备守护 arm → 交互期间 check → restore 完成。

### 16.3 ace2 真机验证（全部实测通过）

| 项 | 结果 | 证据 |
|----|------|------|
| FR-001 Photo Picker 导入 | 「导入」拉起系统相册（照片/影集 Tab ✓），多选 2 张导入成功，真实缩略图显示；增量导入按名去重、新照片排表尾（620/622 后追加 615 排尾） | shots/ace2-r1.8-picker.png、ace2-r1.8-P1-imported.png |
| 导入上限闪退修复 | 首测 `PickMultipleVisualMedia(200)` 超系统上限崩溃（IllegalArgumentException）；改为运行时取 `MediaStore.getPickImagesMaxLimit()` 后正常 | crash buffer 取证 + 修复后重测通过 |
| FR-025/026 选择模式 | 长按进入选择模式：顶部"已选 2 张"、照片高亮+✓、底栏隐藏；删除弹确认框（源文件不删提示）；仅移出图库 | shots/ace2-r1.8-delete-dialog3.png |
| FR-002/FR-027 输出目录 | 已选目录时弹底部弹层（上次目录名+用此目录/重新选择/取消）；权限失效显示"需重新选择"（卸载重装后 Auto Backup 恢复数据、URI 权限失效场景）；重新选择拉起系统文件管理器（含新建文件夹入口）→ Pictures → 授权对话框 → 允许后自动进入编辑页 | shots/ace2-r1.8-dir-sheet.png、ace2-r1.8-saf2.png |
| FR-005/FR-007 编辑页 | 顶栏文件名与返回箭头不重叠；提亮强度行（标签+滑条+45%）；调色参数无"实时预览"尾字、单行 6 按钮选中态；共用滑条拖曝光 91 实时变亮（数值同步）；曲线无"S 曲线"尾字、4 按钮；上一步/下一步双按钮；无底栏、一页显示完 | shots/ace2-r1.8-P2.png、ace2-r1.8-P2-exposure.png |
| FR-031 滑动切换 | 预览区左滑（840→180px）松手切换下一张，标题 1000000615.jpg → 1000000597.jpg；放大边沿转换与 1/4 阈值回弹按设计实现，阈值细节待 X7U 人工复核（M-18） | dump edit_title 前后对照 |
| FR-008/FR-009/FR-013 批量 | 下一步进批量页：摘要"照片来源 相册导入·N 张"（无 LUT 项）+ 重新选择输出文件夹入口；批量真跑（615 检出 2 脸提亮、622 无人脸跳提亮），完成横幅"成功 N/N 张·跳提亮 1 张" | shots/ace2-r1.8-P4.png、ace2-r1.8-P4-done.png |
| FR-028 EXIF 转正 | 导出 `1000000615_edited.jpg` 像素即竖直 3000×4000（SOF 解析），不依赖 orientation 标签；检测帧 1500×2000 竖直 | shots/x-acex2-out-615.jpg |
| FR-012 保持原格式 | 发现并修复：`ImportedPhoto` 缺 mime 字段导致 JPG→PNG；补 mime 后 JPG 源→`_edited.jpg`，PNG 源→`_edited.png`（620/622 在 MediaStore 中即 image/png，PNG 输出为正确行为）；持久化行兼容旧 2 字段格式 | shots/ace2-r1.8-P4-done.png、Pictures 目录列表 |
| FR-007 设置页 | "脸部提亮强度"行已移除，其余设置项不变；底栏两 tab | shots/ace2-r1.8-P5.png |

### 16.4 未验证 / 待办

- **X7U（88df9ca7）本轮未连接**：AC-UI-01 五页（现为 4 页）逐页比对、M-18 滑动切换手感（1/4 阈值/阻尼/边沿转换）真机复核、Find X7 Ultra 全套回归——待设备接入后执行。
- M-05 按住原图/人脸、M-13 双指缩放/平移：previewZoom 手势整合重写（新增切换分支），双指/按住分支逻辑保留但本轮未复测，待人工。
- 批量暂停/继续/停止、断点续跑未复测（逻辑未改动）；auto TC 13 条未跑运行器（历史 Compose AlertDialog 快照口径问题仍在）。
- 遗留不变：50MP 批量、性能温控埋点、release keystore；ace2 图库当前存有 3 张测试照片（620/622 PNG、615 JPG），验证后未清理。

### 16.5 R1.8.1 用户反馈七项修复（X7U 回归，2026-11-29）

用户 X7U 手动测试反馈 7 项，全部修复并回归：

| # | 反馈 | 根因 / 修复 | 回归证据 |
|---|------|-------------|----------|
| 1 | 删除一张照片后闪退，之后 App 永远打不开 | **根因（crash log 抓到）**：`ContentResolver.loadThumbnail` 对失效照片 uri 抛 **IOException**（`Failed to onOpenPreview, mediaUri is null`），loadThumbnail 只接 SecurityException/IAE → 图库 LaunchedEffect 未捕获即崩，失效照片每次启动都触发 → 启动即永久闪退；第二处：失效照片渲染 decode 抛 FileNotFoundException 在 io 协程未捕获 | 修复：loadThumbnail/渲染链路（renderPreview draft+full、originalCached、requestNoFace）全部降级为占位图不崩；DataStore catch 加 CorruptionException；Repository init runCatching。X7U：删除 3 张失效照片 crash=0、启动正常打开（shots/x7u-r1.8.1-P1.png） |
| 2 | 左右滑动会旋转图片才切换，应从当前图平移接切 | 改**并排衔接**：拖动时当前照片滑出+相邻照片 720 草稿（renderNeighborDraft）从边缘跟手滑入，拖动中两张不旋转；≥1/4 宽松手→滑出动画后 commit（邻图位图接管显示，正式 preview 到达自动交接），不足 180ms 回弹。**修复过程中又发现并修掉：pointerInput(neighborDir) 的 key 随预加载变化重启手势协程导致松手事件丢失 → 改固定 Unit key** | shots/x7u-r1.8.1-P2-mid.png（邻图跟手滑入中间帧）；切换后标题/计数更新（4/6→5/6、53473→53472） |
| 3 | 3 张照片人脸都没识别 | X7U 这批照片无 EXIF orientation 且像素横躺（系统相册同样横躺显示），ML Kit 正脸检测必然失败。修复：0° 无脸时按 90/270/180 枚举，检出即整帧转正，预览缓存/导出分块同一方向（蒙版对齐） | 聚焦合照 51158.jpg：`preview full faces=3`，徽标"检测到 3 张人脸"（shots/x7u-r1.8.1-P2-final.png）；横躺枚举路径已实现，原横躺样片已被系统侧删除无法复测，待同类照片验证 |
| 4 | 编辑页下方留白多、按钮应贴底、照片要完整不削顶 | 去 verticalScroll：预览 Box weight(1f) 撑满剩余高度，控件依次贴底；照片 ContentScale.Fit 完整显示 | shots/x7u-r1.8.1-P2.png、P2-final.png：竖拍/横拍均完整不削顶、无大片留白 |
| 5 | 预览右上角显示当前张/总张数（与文件名同水平） | AppBar 加 trailing，编辑页顶栏右侧显示 N/M（edit_index） | shots：4/6、4/8、8/8 等 |
| 6 | 图库卡片下方黑区多 | 空 faceTag 行不再渲染，卡片=缩略图+文件名 | shots/x7u-r1.8.1-P1.png |
| 7 | 长按选择后松手再滑动无法连选 | 选择模式下新增 pointerInput：横向主导滑动消费为连选（滑过即追加），纵向放行滚动 | X7U：长按 1 张 → 松手 → 再滑滑过 3 张 → "已选 3 张"（shots/x7u-r1.8.1-select.png） |

设计稿 R1.8.1 同步（预览 flex 撑满/edit_index 元素/photo_item 模板/gestures 两段），TC 38 条，`compare/P2-r1.8.1-design.png`。

批量回归（R1.8.1 导出检测链路改动后）：8 张图库（含 3 张失效 uri）批量 → "成功 5/8 · 跳提亮 3 张"，失效照片记"图片无法解码"不中断；输出目录"测试P图结果"5 个文件齐全，合照 51158_editekjkd.jpg 4096×3072 正向、3 脸提亮、JPG 原格式+用户自定义后缀（shots/x7u-r1.8.1-batch3.png）。质量门全绿（assembleDebug/detekt 0/lint 0/单测 13/13），device_guard arm→restore 完成。

遗留：横躺枚举路径待真实横躺样片复测；M-05/M-13（按住对比/双指缩放）previewZoom 重写后待人工复测；ace2 未装 R1.8.1 修复版；X7U 图库留 8 张测试照片与"测试P图结果"输出目录未清理。

### 16.6 R1.8.2 用户反馈五项修复（X7U 回归，2026-11-29）

| # | 反馈 | 根因 / 修复 | 回归 |
|---|------|-------------|------|
| 1 | 斜向滑动连选漏格 | 快速对角滑动时指针事件离散跳格。修复：连选命中改线段采样（40px 步长扫过起止点之间全部格子），长按连选与松手后再滑连选两条路径统一 | 长按+横滑连选 3 张"已选 3 张"（shots/x7u-r1.8.3 系列） |
| 2 | 删除的照片重导入又复活 | 删除原为内存态（R1.7 共识）。R1.8.2 起删除持久化：removePhotos 同步从 persisted.importedPhotos 移除（4 段编码含 rotation），重启/再导入不复活；源文件不动，同名可重新导入 | 删 3 张失效占位 → force-stop 重启 → 不复活（19→12 张真实照片） |
| 3 | 导出的图在 App 图库显示是反的 + 一张无法识别人脸 | **根因（X7U 实测）**：ColorOS 的 `ContentResolver.loadThumbnail` 对部分照片不应用 EXIF 转正（同一张 53478.jpg 图库横躺而编辑页 decode 路径正向）→ 图库缩略图与系统相册/编辑页方向不一致。修复：导入时读 EXIF 角度持久化（ImportedPhoto.rotation，4 段编码兼容旧格式），图库/批量缩略图按角度旋转显示，与编辑页基准一致。无法识别人脸那张属姿态边界（R1.6.2 DSC01783 类），多方向枚举已实现，待该样片复测 | 图库 22 张缩略图方向与系统相册一致；旧记录 rotation=0 与系统相册一致，重导入即带角度 |
| 4 | 批量转换很慢 | 三项优化：a) 多方向枚举从 2048 全帧改 720 小帧（无人脸张省 ~4s）；b) 方向缓存 directionByUri——预览阶段学到的方向导出直接复用（免 3-4 次重扫）；c) ContentProvider 预热：ColorOS photopicker **进程启动后首次 openInputStream 会挂起数分钟**（22 张缩略图全卡死的根因，实测 decode 本身仅 287ms），App 启动后台用前 8 张依次 128px 解码预热，批量首张不再撞预热期 | 图库 22 张缩略图 10s 内加载完成（此前 3 分钟占位）；批量耗时待用户侧复测（预热后应恢复 R1.6.2 基线） |
| 5 | 进编辑页图片不立即显示、滑动切换也慢 | a) 图库点照片把已加载的缩略图位图带入编辑页（placeholder 链路），draft 到达自动交接；b) 进入编辑页即后台预加载左右邻图 720 草稿（滑动切换无需等待渲染）；c) 枚举小帧使 draft 首渲染从 7.5s 降至 ~2s | 进编辑页 1.5s 即有图显示（shots/x7u-r1.8.3-P2-quick.png，"渲染中"徽标+占位图） |

额外修复（回归中发现）：导入期 `exifRotation` 对刚返回的 picker uri 偶发 ENOENT → runCatching 降级 0° 不崩。质量门全绿（assembleDebug/detekt 0/lint 0/单测 13/13），需求 FR-026 语义更新（删除持久化），设计稿 R1.8.2（连选线段采样措辞）。device_guard arm→restore 完成。

### 16.7 R1.8.3 六项反馈修复（X7U 回归，2026-11-29）

| # | 反馈 | 根因 / 修复 | 回归 |
|---|------|-------------|------|
| 1 | 对角线滑动连选仍漏格 | 选择模式下纵向主导的滑动被判"放行滚动"不连选，对角线 dy>dx 时整段失效。修复：选择模式滑动全方向连选（无方向判定，路径扫过即选） | 斜滑/横滑连选均全选 |
| 2 | 滑到第一张/最后一张后左右都不能滑 | 手势 intent 一次性锁死：到头时 canSwitch=false 把 intent 锁成 VERTICAL、且 accumulateSwitch 的方向锁拒绝反向。修复：仅首个超 slop 的 move 决定横向/纵向归属，横向内手指可自由反向，到头方向阻尼回弹 | 连滑 6 次到 7/7 → 再滑停住 → 反滑 6/7 ✓ |
| 3 | 切换时当前图跳动归位后才显示下一张 | commit 时序：LaunchedEffect(editName) 清 neighbors 与 drag 先于 override 生效 → 一帧旧图。修复：commit 先设 override 再 switchPhoto，且切换后不清邻图缓存（两侧邻图恰好仍有效，反滑零等待） | 顺滑衔接（标题/计数同步切换） |
| 4 | 目录弹窗"测试P图结果"像按钮 | 去边框/背景，改纯文本 | 弹窗为纯文字显示 |
| 5 | 按住人脸预览闪/花屏 | requestNoFace 先发布 720 草稿再换 2048 全清，两次尺寸跳变造成闪烁。修复：只发布全清帧（"渲染中"徽标覆盖等待期） | 待人工复测（截图无法验证闪烁） |
| 6 | 批量预览削顶 | 批量实时预览 ContentScale.Crop→Fit，固定限高 240dp | 批量预览完整显示 |

批量回归：7 张全有人脸 → **7/7 全成功·跳提亮 0 张**（多方向检测生效），约 30s（≈4-5s/张，较用户实测 10s/张 提速；预热+方向缓存+枚举小帧生效）。编辑页 draft 3.6s/full 4.5s faces=1。质量门全绿，device_guard arm→restore 完成。

### 16.8 R1.8.4 五项反馈修复（X7U 回归，2026-11-29）

| # | 反馈 | 根因 / 修复 | 回归 |
|---|------|-------------|------|
| 1 | 对角线滑动仍漏选 | 上一轮"线段采样"语义不符合期望——用户要的是**矩形框选**：起点到当前点的轴对齐矩形覆盖的照片全选（x 0~1080、y 0~1920 即前两行全选）。修复：selectInRect 矩形相交判定，长按与松手再滑两条路径统一（整段手势包围盒） | 长按 1 张 → 对角滑到右下 → "已选 7 张"（全部 7 张矩形覆盖全选） |
| 2 | 进编辑页先显示上一张 | pickPhoto 未清旧帧。修复：pickPhoto 时清 preview/original/noFace，placeholder（图库缩略图）立即接管 | 进编辑页 1.2s 即显示所选照片缩略图（渲染中徽标） |
| 3 | 滑动切换不跟手、松手后才出现下一张 | 邻图 720 草稿渲染 2-7s 导致拖动中邻图缺失。修复：邻图**双级预加载**——图库缩略图（毫秒级）拖动中即时跟入，720 调色草稿到达后自动替换 | 滑动后 0.8s 新照片缩略图已接管显示（x7u-r1.8.5-P2-mid.png） |
| 4 | 渲染慢 | **两阶段缓存拆分**：720 草稿独立解码+检测（含枚举）约 1.5s 内出图，不再等 2048 全图解码；2048 全清后台补齐。draft 从 3.5-7.5s → **1.5s**，full 4.5→3.5s | logcat：preview draft 1496ms / full 3468ms |
| 5 | 批量一张 10 秒 | 加分段耗时日志（decode/tile/write）；7/7 完成于 45s 内（≈5-6s/张，含 UI 时间）。分段明细被系统日志轮转，需开诊断日志跑一轮取文件日志精确数据 | batch finished 7/7（shots/x7u-r1.8.5-batch.png） |

需求文档 FR-026 连选语义已更新为矩形框选；设计稿 gestures 更新。质量门全绿（assembleDebug/detekt 0/lint 0/单测 13/13），device_guard restore 完成。

### 16.9 R1.8.5 四项反馈修复（X7U 部分回归，2026-11-29）

| # | 反馈 | 根因 / 修复 | 回归 |
|---|------|-------------|------|
| 1 | 53483.jpg 仍不识别人脸，要强鲁棒性 | 该照片为低头+侧脸（ML Kit 正脸检测姿态硬边界）。修复：**三档鲁棒性 sweep**——tier1 标准 4 方向；tier2 敏感检测器（minFace 2%）4 方向；tier3 敏感+1.5× 放大帧 4 方向；检出方向以同档检测器在 upright 帧上出精确蒙版 | 53483 三档全失败（"robust sweep found no face"）——确认为姿态硬边界，小脸/远脸类已覆盖；**突破该姿态需换模型或手动圈选（待用户决策）**。其它照片 faces=1 正常检出 |
| 2 | 滑动切图"从右边滑过来" | **符号 bug**：slideOutAndSwitch 的 end=side*width 使主图向与滑动相反的方向滑出。修复 end=-side*width（当前照片向手指来向滑出、下一张顺势补位） | 待人工复测（动态效果截图无法验证） |
| 3 | 批量页日志增量堆叠、预览不占满 | WorkingView 重排：预览 Box weight(1f) 撑满剩余高度；日志只显示**最新一条**状态；进度/缩略图/按钮全部贴底 | 待人工复测（本轮自动化误入设置页） |
| 4 | 渲染/批量还是慢 | **导出像素处理并行化**：processInPlace 拆 2-4 worker 行带并行（tone 管线纯函数、行带不重叠），导出像素阶段约按 worker 数提速；**draft 已达 617ms**（两阶段缓存）；配合设置页并发数=2 叠加 | draft 617ms（logcat）；批量分段耗时需开诊断日志复跑 |

质量门全绿（assembleDebug/detekt 0/lint 0/单测 13/13、init 19 文件 0）。

### 16.10 R1.8.6 四项反馈修复（X7U 回归，2026-11-29）

| # | 反馈 | 根因 / 修复 | 回归 |
|---|------|-------------|------|
| 1 | 进编辑页先闪反向图片 0.x 秒 | placeholder 传的是未旋转的原始缩略图。修复：PhotoItem 统一在加载时旋转（卡片与 placeholder 同一位图），编辑页占位方向即刻正确 | 缩略图/占位全程正向（shots/x7u-r1.8.6-*） |
| 2 | 批量大预览不见了 | WorkingView 的 weight(1f) 预览在 verticalScroll 父容器里高度塌陷。修复：批量页按状态分支——running/paused 走固定 Column（预览 weight 撑满），ready/done 保留滚动 | 预览最大化显示（待人工复测） |
| 3 | 重进批量点开始没反应 | 上次批次全部完成时 doneNames 持久化满额，点开始全部跳过秒完。修复：启动恢复时已完成批次自动重置 checkpoint，"开始"即全新转换（断点续跑语义只对中断批次保留） | checkpoint 重置逻辑就位（待人工复测） |
| 4 | 保存目录弹窗三按钮 | 用此目录/重新选择/取消 横向等宽排列 | shots/x7u-r1.8.6-sheet.png ✓ |

另：批量像素处理**并行 tile 重构**——分段日志抓到实锤（tile 14.3s 占 16s 总耗时的 89%），根因是 4 个 worker 对同一 Bitmap 并发 getPixels/setPixels 被 Bitmap 内部锁串行化。重构为：像素一次性读出内存数组 → worker 纯 CPU 并行处理（无 Bitmap 访问）→ 完成后统一写回。预计像素阶段按 worker 数提速（14.3s → ~4s），整张导出预计 16s → 5-6s（50MP）。质量门全绿。

### 16.11 R1.8.7 图库方向统一 + 批量提速（X7U 回归，2026-11-29）

**1. 图库 6 张逆时针 90°（根因实锤）**：X7U 的 `loadThumbnail` 对这批照片**自身已应用 EXIF 转正**，而 R1.8.2 的方案是在其结果上再按导入记录的 EXIF 角度旋转 → 双重旋转（上一批照片 loadThumbnail 未转正所以当时正确，ColorOS 缩略图管线对不同来源照片行为不一致）。修复：图库缩略图彻底弃用 loadThumbnail，改走与编辑页完全相同的 decode 路径（512px + EXIF 物理转正，Semaphore(2) 限流防 provider 并发挂起）——图库/编辑页/批量三处一个方向基准。X7U 验证：7 张缩略图全部正向（加载约 10s 内就绪，期间占位图）。

**2. 批量提速（两项）**：
- 去掉批量页缩略图条（用户要求；省每张导出后的 loadThumbnail 开销，进度由进度条+单行状态呈现）；
- 实时预览改从导出处理完的内存帧降采样（保持宽高比 1024px），删除原来每张独立的"解码+检测+管线"预览渲染（约省 2-3s/张）；并行 worker 4→6。

**3. 批量耗时实测（分段日志，50MP）**：无人脸张 **3.4s**；有人脸张 8.7-15.6s（蒙版逐像素权重+提亮计算约使像素阶段翻倍，且批内耗时劣化明显=**温控降频**特征：同管线从 3.4s 漂移到 15.6s）。7/7 完成约 60-70s。**结论**：像素管线是剩余大头，进一步提速需算法级改造（色调链 LUT 融合/NDK）或降采样导出选项——超出本轮，待用户决策。

质量门全绿（assembleDebug/detekt 0/lint 0/单测 13/13），device_guard restore 完成。

### 16.12 R1.8.8 GPU 导出路径（AGSL，已实现待真机验证，2026-11-29）

**实现**（用户选定方案 D）：
- 新增 `core/engine/GpuToneRenderer.kt`（API 33+）：整条调色链（曝光/色温/对比/饱和/阴影高光/曲线 LUT/人脸提亮蒙版）写成一段 AGSL 片元着色器，经 `RuntimeShader + BitmapShader(src) + RenderNode + HardwareRenderer + ImageReader` 离屏渲染，回读为软件位图后走原 JPEG 压缩。着色器常数与 `TonePipeline`/`rasterizeFaceMask` 逐项对齐（luma 系数、0.8 对比程、0.15 温度程、0.35 色调程、曲线 256 LUT 经 256x1 纹理采样、椭圆软边 0.45/1.25 + 0.25 径向衰减、提亮增益 1.2/暖调 0.02）。
- `ImagePipeline.export()`：API 33+ 先走 GPU（renderOnGpu），**任何异常自动回落 CPU 分块路径**（runCatching，ROM 兼容兜底）；日志带 `gpu Nms` / `tile Nms` 区分两条路径。
- 预期：像素阶段 15.6s → ~1-2s（GPU 处理 48MP <100ms + 纹理上传/回读 ~1s），单张总计 3-5s；且 CPU 空闲不再触温控降频，长跑不掉速。

**验证状态（如实）**：
- 静态门全绿：assembleDebug / detekt 0 / lintDebug 0 errors（NewApi 豁免已注释说明守卫）/ JVM 单测 13/13 / init 20 文件 0。
- **真机验证未做**：X7U 断开（在用户处）。待回连后须验证：①AGSL 在 X7U 编译通过、无回落（logcat 无 "GPU export failed"）；②GPU 输出与 CPU 输出逐像素一致性（同片两路导出对比均值差）；③实际耗时（目标 3-5s/张）。

### 16.13 GPU 路径真机验证通过（2026-11-29）

- 冒烟首轮发现 **GPU 输出全黑**（24MP 仅 141KB）：根因是曲线 LUT 采样坐标写错——AGSL 的 `shader.eval()` 使用纹理自身像素坐标，除以 256 后全部落在第 0 像素（曲线表首值≈0）→ 整图映射为黑。修复为 `curve.eval(float2(index+0.5, 0.5))`。
- 修复后实测（X7U，7 张 24MP，boost 生效）：
  - GPU 像素阶段 **145-251ms/张**（CPU 串行 14.3s → 提速 **~60 倍**；并行 CPU 也要 4-8s）；
  - **整批 7/7 共 15.5s ≈ 2.2s/张**（用户此前实测 10-16s/张）；剩余耗时为解码 ~0.6s + 检测 ~0.8s + 写 JPEG ~0.35s；
  - 输出 3.4-5.1MB 与 CPU 路径体积一致，内容/方向/人脸提亮目视正确（shots/x7u-gpu-out2.jpg）；
  - 无 "GPU export failed" 回落；温控不再是瓶颈（CPU 只做解码/检测/压缩）。
- 已装机交付用户测试。质量门全绿（assembleDebug/detekt 0/lint 0/单测 13/13）。

### 16.14 R1.8.9 批量导出文件名丢失原图名（ColorOS Photo Picker，已修复验证，2026-11-30）

**用户反馈**：手机 `DCIM/<测试相册>` 文件夹里，批量转换输出 `53789_editekjkd.jpg`…`53810_editekjkd.jpg`，与原图 `IMG_0001.JPG`…`IMG_0022.JPG` 完全对不上。

**取证（真机 PHY110 / ColorOS，逐层定位）**：
1. 输出目录实列：22 张 `IMG_*.JPG` 原图 vs 22 张 `<数字ID>_editekjkd.jpg`，一一对应但名字被换成数字。
2. DataStore `imported_photos` 实读：URI 为 `content://media/picker/0/com.coloros.gallery3d.photopicker/media/53789`，存-name 为 `53794.jpg`。
3. MediaStore 反查：`_id=53789` → `_display_name=IMG_0001.JPG`、`_data=/storage/emulated/0/DCIM/<测试相册>/IMG_0001.JPG`。
4. 枚举 picker URI 全部 9 列：`_display_name=53789.jpg`、`_data=/sdcard/.transforms/synthetic/picker/.../53789.jpg` —— **所有列都被 ColorOS 替换成数字 ID，无真名**。
5. `ImagePipeline.outputName()` 本身正确，错在导入时 `displayNameFor()` 取了 picker 给的假名并持久化。

**根因**：ColorOS Photo Picker provider 用媒体 ID 冒充 display name；真名只在 MediaStore 常规 URI，读取需要 `READ_MEDIA_IMAGES` 权限（app manifest 已声明但运行时未授予）。

**修复**（用户选定「申请相册权限」方案，改 3 个文件）：
- `MainActivity.kt`：导入前请求媒体权限（API33+ READ_MEDIA_IMAGES / 以下 READ_EXTERNAL_STORAGE），拒绝也照常打开 picker，不阻断导入。
- `DocumentTreeDataSource.kt`：数字 ID 名时用 URI 尾段 mediaId 查 MediaStore 常规 URI 反查真名，无权限时降级。
- `FaceLutRepository.kt`：applyPersisted 里 `repairedPhotos()` 把历史持久化的数字 ID 名自动迁移成真名。

**真机验证（已通过）**：
- 权限弹窗正常；授权后日志 `resolved picker id 53789 -> IMG_0001.JPG`。
- 导入后图库显示 `IMG_0001.JPG`。
- 批量转换输出 **`DSC_8060_edited.jpg`**（原图 `IMG_0001.JPG` 未动），符合 FR-012「原文件名 + `_edited` + 原扩展名」。
- 恢复用户原有 23 张图库数据后，启动时 23 条 `repaired legacy name <数字ID>.jpg -> IMG_*.JPG` 全部迁移成功，图库 UI 全显 DSC 真名。
- 质量门全绿：assembleDebug / detekt 0 / lintDebug 0 / JVM 单测 13/13（75 tasks）。device_guard arm→restore 完成。
- 已授权相册权限并保留；设备设置已恢复原值。

### 16.15 R1.9 图库滚动条与拖选到边缘自动滚动到底（已修复验证，2026-12-01）

**用户反馈**：图库导入很多图片超过预览窗口后，要有滚动条可拖动/可滑动；长按选择下拉拖动要能一直选到底。

**grill-me 共识（Stage 0）**：目标为 P1 图库网格；滚动条内容超出时常驻、3px 细条 + 16dp 热区、拇指可拖；选择模式保持 R1.8.4 矩形框选，拖到顶/底边缘自动滚动（越贴边越快、停手持续滚）并持续追加选中；选择模式下拖滚动条只滚不选；不回退 LazyVerticalGrid。设计稿 R1.9 已经用户明确批准。

**改动（4 文件）**：
- `GalleryScreen.kt`：外层 Box 固定视口坐标（关键：不能把 viewport 挂在滚动列上，否则拿到的是内容总高 3348px 而非可视区 2480px，边缘速度恒为 0）；自绘 `GalleryScrollbar`（Canvas 3px 条 + 16dp 热区 + detectDragGestures 拖动跳转）；`updateEdgeSpeed` 按距边缘比例映射速度（48dp 区，最大 22px/帧）；LaunchedEffect 16ms 循环 `scrollBy`，滚动时把矩形终点按同量下移并 `selectInRect` 持续追加；selectMode 下事件仍被消费只连选，滚动条在网格外不触发连选。
- `TestTags.kt`：新增 `GALLERY_SCROLLBAR`。
- `requirement.md`：R1.9，新增 FR-032 / FR-033、M-19 / M-20。
- `ui-design.html`：UI-SPEC vR1.9，P1 增 `gallery_scrollbar` 元素、gestures 增 `rect_select` / `edge_auto_scroll` / `scroll_vs_select` / `scrollbar_drag`；原型 JS 可演示滚动条跟随/拖动与边缘自动滚动。

**真机验证（PHY110 / 88df9ca7，17 张图）**：
- 滚动条节点 `com.facelut.studio:id/gallery_scrollbar` bounds `[1376,384][1440,2622]`（64px = 16dp 热区贴右），截图可见细条；8 张时按设计隐藏。
- 非选择模式拖滚动条：首张从 `IMG20261122165700.jpg` 变为 `IMG20261115152250.jpg`，跳转生效。
- 长按进入选择模式后拖滚动条：首张滚动位置变化、`已选 1 张` 保持不变 → 只滚不选。
- 长按拖到屏幕底部边缘停住 4s：诊断确认边缘速度从 0→8.9→19.25px/帧，自动滚动循环 153 帧跑到 `value=532 max=532`（列表底部），停手期间持续滚动且不松手；结束后 `已选 6 张`（第一列全选，矩形宽由手势 x 决定），拖到右下角时计数 1→10（矩形覆盖区域随滚动持续追加）→ 「一直选到底」生效。
- 最终移除诊断日志后重装回归：滚动条节点仍存在、图库正常。

**质量门**：`./gradlew test detekt lintDebug assembleDebug` 全绿（75 tasks）；`check_init_order.py` 0 命中；device_guard arm→restore 完成。UI-SPEC JSON 与内联引擎 JS 语法校验通过；设计稿渲染 1080x2400 成功。

**四态**：FR-032 已验证通过（auto + manual M-19）；FR-033 已验证通过（manual M-20，真机触摸事件序列取证）；AC-UI-01 P1 本轮未做像素比对（设计稿为 18 张 mock 占位图，真机为真实照片，语义不同），记「人工待执行」，其余页面未改动沿用上轮结果。
