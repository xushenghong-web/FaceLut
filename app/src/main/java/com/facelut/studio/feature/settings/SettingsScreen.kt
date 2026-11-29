@file:Suppress("ComposableParamOrder")
@file:OptIn(
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class,
)

// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.feature.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.facelut.studio.core.data.AppState
import com.facelut.studio.core.data.FaceLutRepository
import com.facelut.studio.core.ui.TestTags
import com.facelut.studio.core.ui.theme.Background
import com.facelut.studio.core.ui.theme.Divider
import com.facelut.studio.core.ui.theme.OnPrimary
import com.facelut.studio.core.ui.theme.Primary
import com.facelut.studio.core.ui.theme.Surface
import com.facelut.studio.core.ui.theme.TextPrimary
import com.facelut.studio.core.ui.theme.TextSecondary
import com.facelut.studio.feature.common.AppBar
import com.facelut.studio.feature.common.BottomTabs

@Composable
fun SettingsScreen(
    state: AppState,
    repo: FaceLutRepository,
    modifier: Modifier = Modifier,
    onNavigate: (String) -> Unit,
    onExportLog: () -> Unit,
    breadcrumb: (String) -> Unit,
) {
    val settings = state.settings
    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .background(Background)
            .testTag(TestTags.PAGE_SETTINGS),
    ) {
        AppBar(title = "设置", tag = TestTags.SETTINGS_TITLE)
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Surface)
                    .border(1.dp, Divider, RoundedCornerShape(10.dp))
                    .padding(12.dp),
            ) {
                // R1.8: the boost slider moved to the edit page; settings keeps
                // the export/log preferences only.
                SettingRow("输出后缀") {
                    BasicTextField(
                        value = settings.suffix,
                        onValueChange = {
                            repo.setSuffix(it)
                            breadcrumb("suffix_input input")
                        },
                        singleLine = true,
                        textStyle = TextStyle(color = TextPrimary, fontSize = 12.sp),
                        modifier = Modifier
                            .height(32.dp)
                            .background(Background, RoundedCornerShape(6.dp))
                            .border(1.dp, Divider, RoundedCornerShape(6.dp))
                            .padding(horizontal = 8.dp, vertical = 6.dp)
                            .testTag(TestTags.SUFFIX_INPUT),
                    )
                }
                SettingRow("保持原格式") {
                    Switch(
                        checked = settings.keepFormat,
                        onCheckedChange = {
                            repo.setKeepFormat(it)
                            breadcrumb("fmt_switch toggle")
                        },
                        modifier = Modifier.testTag(TestTags.FMT_SWITCH),
                    )
                }
                SettingRow("并发数") {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SegChip("1", settings.concurrency == 1, TestTags.conc1) {
                            repo.setConcurrency(1); breadcrumb("conc_1 click")
                        }
                        SegChip("2", settings.concurrency == 2, TestTags.conc2) {
                            repo.setConcurrency(2); breadcrumb("conc_2 click")
                        }
                    }
                }
                SettingRow("预览长边") {
                    Text("2048 px", color = Primary, fontSize = 12.sp)
                }
                SettingRow("诊断日志") {
                    Switch(
                        checked = settings.fileLogging,
                        onCheckedChange = {
                            repo.setFileLogging(it)
                            breadcrumb("log_switch toggle")
                        },
                        modifier = Modifier.testTag(TestTags.LOG_SWITCH),
                    )
                }
                SettingRow("导出诊断日志") {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .background(Primary)
                            .clickable {
                                breadcrumb("btn_export_log click")
                                onExportLog()
                            }
                            .testTag(TestTags.BTN_EXPORT_LOG)
                            .padding(horizontal = 14.dp, vertical = 8.dp),
                    ) { Text("导出", color = OnPrimary, fontSize = 12.sp, fontWeight = FontWeight.Bold) }
                }
            }
        }
        BottomTabs(current = "P5", onTab = onNavigate)
    }
}

@Composable
private fun SettingRow(label: String, content: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = TextPrimary, fontSize = 13.sp)
        content()
    }
}

@Composable
private fun SegChip(text: String, selected: Boolean, tag: String, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Primary else Surface)
            .border(1.dp, Divider, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) { Text(text, color = if (selected) OnPrimary else TextSecondary, fontSize = 12.sp) }
}
