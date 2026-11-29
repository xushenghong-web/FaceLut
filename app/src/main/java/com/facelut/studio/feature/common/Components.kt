@file:Suppress("ModifierMissing")
@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)

// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.feature.common

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.facelut.studio.core.ui.TestTags
import com.facelut.studio.core.ui.theme.Divider
import com.facelut.studio.core.ui.theme.OnPrimary
import com.facelut.studio.core.ui.theme.Panel2
import com.facelut.studio.core.ui.theme.Primary
import com.facelut.studio.core.ui.theme.Surface
import com.facelut.studio.core.ui.theme.TextPrimary
import com.facelut.studio.core.ui.theme.TextSecondary

private const val GESTURE_SLOP_PX = 12f

@Composable
fun AppBar(
    title: String,
    back: Boolean = false,
    onBack: () -> Unit = {},
    tag: String? = null,
    trailing: String? = null,
    trailingTag: String? = null,
) {
    // R1.8: a Row instead of the old Box(CenterStart) so the back arrow and the
    // title no longer overlap on narrow titles like long photo filenames.
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Surface)
            .height(56.dp)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (back) {
            Text(
                text = "‹",
                fontSize = 28.sp,
                color = TextPrimary,
                modifier = Modifier
                    .clickable(onClick = onBack)
                    .testTag(TestTags.BACK_BTN)
                    .padding(end = 8.dp),
            )
        }
        Text(
            text = title,
            fontSize = 18.sp,
            fontWeight = FontWeight.Bold,
            color = TextPrimary,
            maxLines = 1,
            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
            modifier = (if (tag != null) Modifier.testTag(tag) else Modifier).weight(1f),
        )
        if (trailing != null) {
            Text(
                text = trailing,
                fontSize = 13.sp,
                fontWeight = FontWeight.Bold,
                color = Primary,
                modifier = if (trailingTag != null) Modifier.testTag(trailingTag) else Modifier,
            )
        }
    }
}

@Composable
fun BottomTabs(current: String, onTab: (String) -> Unit, modifier: Modifier = Modifier) {
    // R1.8: gallery and settings are the only tabs; edit/batch are push pages.
    val tabs = listOf(
        Triple("P1", "▦", "图库"), Triple("P5", "⚙", "设置"),
    )
    val tags = listOf(TestTags.TAB_GALLERY, TestTags.TAB_SETTINGS)
    Row(
        modifier = modifier
            .fillMaxWidth()
            .background(Surface)
            .border(1.dp, Divider)
            .padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
    ) {
        tabs.forEachIndexed { index, (id, icon, label) ->
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clickable(onClick = { onTab(id) })
                    .testTag(tags[index])
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            ) {
                Text(text = icon, fontSize = 18.sp, color = if (current == id) Primary else TextSecondary)
                Text(text = label, fontSize = 11.sp, color = if (current == id) Primary else TextSecondary)
            }
        }
    }
}

@Composable
fun DotSlider(
    value: Float,
    onValueChange: (Float) -> Unit,
    valueRange: ClosedFloatingPointRange<Float>,
    modifier: Modifier = Modifier,
) {
    val span = valueRange.endInclusive - valueRange.start
    val fraction = if (span <= 0f) 0f else ((value - valueRange.start) / span).coerceIn(0f, 1f)
    val callback = rememberUpdatedState(onValueChange)
    Box(
        modifier = modifier
            .height(24.dp)
            .pointerInput(valueRange) {
                awaitPointerEventScope {
                    while (true) {
                        val down = awaitPointerEvent()
                        val start = down.changes.firstOrNull { it.pressed }?.position ?: continue
                        var horizontal: Boolean? = null
                        while (true) {
                            val event = awaitPointerEvent()
                            val active = event.changes.filter { it.pressed }
                            if (active.isEmpty()) break
                            val point = active.first().position
                            val dx = kotlin.math.abs(point.x - start.x)
                            val dy = kotlin.math.abs(point.y - start.y)
                            if (horizontal == null && (dx > GESTURE_SLOP_PX || dy > GESTURE_SLOP_PX)) {
                                horizontal = dx >= dy
                            }
                            if (horizontal == true) {
                                val ratio = (point.x / size.width.toFloat().coerceAtLeast(1f)).coerceIn(0f, 1f)
                                callback.value(valueRange.start + ratio * span)
                                active.forEach { it.consume() }
                            }
                            // Vertical intent: do not consume, so the parent verticalScroll can scroll.
                        }
                    }
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val centerY = size.height / 2f
            val trackHeight = 3.dp.toPx()
            val corner = CornerRadius(trackHeight / 2f, trackHeight / 2f)
            drawRoundRect(
                color = Divider,
                topLeft = Offset(0f, centerY - trackHeight / 2f),
                size = Size(size.width, trackHeight),
                cornerRadius = corner,
            )
            if (fraction > 0f) {
                drawRoundRect(
                    color = Primary,
                    topLeft = Offset(0f, centerY - trackHeight / 2f),
                    size = Size(size.width * fraction, trackHeight),
                    cornerRadius = corner,
                )
            }
            drawCircle(
                color = Primary,
                radius = 6.dp.toPx(),
                center = Offset(size.width * fraction, centerY),
            )
        }
    }
}

@Composable
fun PhotoArt(artClass: String, modifier: Modifier = Modifier, warm: Boolean = false) {
    val isDark = artClass == "dark"
    val noFace = artClass == "noface"
    val base = when {
        warm -> listOf(Color(0xFF8A6134), Color(0xFFC99B62))
        isDark -> listOf(Color(0xFF3E3A38), Color(0xFF6B5B4E))
        else -> listOf(Color(0xFF5A6B74), Color(0xFF94A7AF))
    }
    Box(
        modifier = modifier
            .background(Brush.linearGradient(base))
            .clip(RoundedCornerShape(4.dp)),
        contentAlignment = Alignment.Center,
    ) {
        if (!noFace) {
            Box(
                modifier = Modifier
                    .size(width = 22.dp, height = 28.dp)
                    .clip(RoundedCornerShape(50))
                    .background(Color(0xFFE8C9A8)),
            )
        }
    }
}

@Composable
fun PrimaryButton(
    text: String,
    tag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = 44.dp,
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(10.dp))
            .background(Primary)
            .clickable(onClick = onClick)
            .testTag(tag),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = text, color = OnPrimary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
fun SectionTitle(text: String, detail: String? = null) {
    Row(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(text = text, color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        if (detail != null) {
            Text(text = " $detail", color = Primary, fontSize = 13.sp)
        }
    }
}

@Composable
fun SummaryLine(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(text = label, color = TextSecondary, fontSize = 12.sp)
        Text(text = value, color = TextPrimary, fontSize = 12.sp)
    }
}

@Composable
fun Badge(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(4.dp))
            .background(OnPrimary.copy(alpha = 0.75f))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(text = text, color = TextPrimary, fontSize = 11.sp, textAlign = TextAlign.Center)
    }
}

@Composable
fun EmptySurface(content: @Composable () -> Unit) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        content = { content() },
    )
}
