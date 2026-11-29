@file:Suppress("MultipleEmitters, ComposableParamOrder", "MagicNumber")
@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.feature.batch

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.facelut.studio.core.data.AppState
import com.facelut.studio.core.data.FaceLutRepository
import com.facelut.studio.core.model.LogEntry
import com.facelut.studio.core.model.Thumb
import com.facelut.studio.core.ui.TestTags
import com.facelut.studio.core.ui.theme.Background
import com.facelut.studio.core.ui.theme.Divider
import com.facelut.studio.core.ui.theme.OkGreen
import com.facelut.studio.core.ui.theme.Primary
import com.facelut.studio.core.ui.theme.Surface
import com.facelut.studio.core.ui.theme.TextPrimary
import com.facelut.studio.core.ui.theme.TextSecondary
import com.facelut.studio.core.ui.theme.Warn
import com.facelut.studio.feature.common.AppBar
import com.facelut.studio.feature.common.Badge
import com.facelut.studio.feature.common.PhotoArt
import com.facelut.studio.feature.common.PrimaryButton
import com.facelut.studio.feature.common.SectionTitle
import com.facelut.studio.feature.common.SummaryLine

@Composable
@Suppress("ComposableParamOrder")
fun BatchScreen(
    state: AppState,
    repo: FaceLutRepository,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onPickOutDir: () -> Unit,
    breadcrumb: (String) -> Unit,
) {
    Column(modifier = modifier.fillMaxSize().systemBarsPadding().background(Background).testTag(TestTags.PAGE_BATCH)) {
        AppBar(title = "批量转换", back = true, onBack = onBack, tag = TestTags.BATCH_TITLE)
        // R1.8.6: the running view is a fixed column (preview fills the remaining
        // height via weight) — a scrollable parent collapses the weighted preview.
        if (state.batchView == "running" || state.batchView == "paused") {
            Column(modifier = Modifier.weight(1f).padding(12.dp)) {
                WorkingView(state, repo, breadcrumb)
            }
        } else {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(12.dp),
            ) {
                if (state.batchView == "done") {
                    DoneCard(state, repo, breadcrumb)
                } else {
                    ReadyCard(state, repo, onPickOutDir, breadcrumb)
                }
            }
        }
    }
}

@Composable
private fun ReadyCard(
    state: AppState,
    repo: FaceLutRepository,
    onPickOutDir: () -> Unit,
    breadcrumb: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Surface)
            .border(1.dp, Divider, RoundedCornerShape(10.dp))
            .padding(14.dp),
    ) {
        SummaryLine("照片来源", "相册导入 · ${state.photos.size} 张")
        SummaryLine("输出文件夹", state.outDir)
        SummaryLine("曲线", state.curveName)
        SummaryLine("人脸提亮", "${state.settings.boost}%")
        SummaryLine("导出", "${state.settings.suffix} · 保持原格式")
        // FR-027: the batch page keeps an entry to re-pick the output folder.
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 10.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, Divider, RoundedCornerShape(8.dp))
                .clickable {
                    breadcrumb("btn_pick_out_dir click")
                    onPickOutDir()
                }
                .testTag(TestTags.BTN_PICK_OUT_DIR)
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text("重新选择输出文件夹", color = Primary, fontSize = 12.sp)
        }
        PrimaryButton(
            text = "开始批量转换 →",
            tag = TestTags.BTN_START,
            onClick = {
                breadcrumb("btn_start click")
                repo.startBatch()
            },
            modifier = Modifier.padding(top = 10.dp),
        )
    }
}

@Composable
@Suppress("MultipleEmitters")
private fun WorkingView(state: AppState, repo: FaceLutRepository, breadcrumb: (String) -> Unit) {
    Column(modifier = Modifier.fillMaxSize()) {
    // R1.8.3: the live preview owns the remaining height; controls, the
    // single status line and the thumbnail strip are pinned to the bottom.
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(Surface)
            .testTag(TestTags.LIVE_PREVIEW),
        contentAlignment = Alignment.Center,
    ) {
        val bitmap = state.batchPreview
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(), contentDescription = "实时预览",
                contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize(),
            )
        } else {
            PhotoArt(artClass = "", warm = false, modifier = Modifier.fillMaxSize())
        }
        Badge(text = "效果", modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
    }
    SectionTitle("进度", state.progressText)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(8.dp)
            .clip(RoundedCornerShape(4.dp))
            .background(Divider),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth(state.progress / maxOf(1, state.photos.size).toFloat())
                .height(8.dp)
                .background(Primary)
                .testTag(TestTags.PROGRESS_FILL),
        )
    }
    // R1.8.3: only the latest status line is shown instead of the full log.
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Surface)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .testTag(TestTags.LOG_LIST),
    ) {
        state.logs.lastOrNull()?.let { entry -> LogLine(entry) }
    }
    // R1.8.7: the thumbnail strip is gone — progress is already shown by the
    // progress bar and the single status line, and skipping the per-photo
    // thumbnail loads makes the batch itself faster.
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (state.batchView == "running") {
            SmallBtn("暂停", TestTags.BTN_PAUSE) { breadcrumb("btn_pause click"); repo.pauseBatch() }
        } else {
            SmallBtn("继续", TestTags.BTN_RESUME) { breadcrumb("btn_resume click"); repo.resumeBatch() }
        }
        SmallBtn("停止", TestTags.BTN_STOP) { breadcrumb("btn_stop click"); repo.stopBatch() }
    }
    }
}

@Composable
private fun DoneCard(state: AppState, repo: FaceLutRepository, breadcrumb: (String) -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Surface)
            .border(1.dp, OkGreen, RoundedCornerShape(10.dp))
            .padding(14.dp)
            .testTag(TestTags.DONE_BANNER),
    ) {
        Text("批量转换完成", color = OkGreen, fontSize = 14.sp, fontWeight = FontWeight.Bold,
            modifier = Modifier.testTag(TestTags.DONE_TITLE))
        Text(state.doneText, color = TextPrimary, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        Text("输出：${state.outDir}", color = TextSecondary, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        SmallBtn("重新转换", TestTags.BTN_START) {
            breadcrumb("btn_start click")
            repo.resetBatch()
        }
    }
}

@Composable
private fun LogLine(entry: LogEntry) {
    Row(modifier = Modifier.padding(vertical = 3.dp)) {
        Text(entry.tm, color = Primary, fontSize = 11.sp, modifier = Modifier.padding(end = 8.dp))
        Text(entry.msg, color = if (entry.msg.contains("跳过")) Warn else TextPrimary, fontSize = 11.sp,
            modifier = Modifier.testTag(TestTags.logItem(entry.id)))
    }
}

@Composable
private fun SmallBtn(text: String, tag: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Surface)
            .border(1.dp, Divider, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 16.dp, vertical = 10.dp),
    ) { Text(text, color = Primary, fontSize = 12.sp) }
}
