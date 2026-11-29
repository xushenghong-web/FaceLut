@file:Suppress("ComposableParamOrder", "MagicNumber")
@file:OptIn(
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.feature.edit

import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.facelut.studio.core.data.AppState
import com.facelut.studio.core.data.FaceLutRepository
import com.facelut.studio.core.model.Recipe
import com.facelut.studio.core.ui.TestTags
import com.facelut.studio.core.ui.theme.Background
import com.facelut.studio.core.ui.theme.Divider
import com.facelut.studio.core.ui.theme.OnPrimary
import com.facelut.studio.core.ui.theme.Primary
import com.facelut.studio.core.ui.theme.Surface
import com.facelut.studio.core.ui.theme.TextPrimary
import com.facelut.studio.feature.common.AppBar
import com.facelut.studio.feature.common.Badge
import com.facelut.studio.feature.common.DotSlider
import com.facelut.studio.feature.common.PhotoArt
import com.facelut.studio.feature.common.PrimaryButton
import com.facelut.studio.feature.common.SectionTitle
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** R1.8: one shared slider serves six parameter chips selected by tap. */
private val PARAM_ITEMS = listOf(
    Triple("exposure", "曝光", TestTags.PARAM_EXPOSURE),
    Triple("contrast", "对比", TestTags.PARAM_CONTRAST),
    Triple("saturation", "饱和", TestTags.PARAM_SATURATION),
    Triple("temperature", "色温", TestTags.PARAM_TEMPERATURE),
    Triple("highlights", "高光", TestTags.PARAM_HIGHLIGHTS),
    Triple("shadows", "阴影", TestTags.PARAM_SHADOWS),
)

@Composable
@Suppress("LongMethod", "LongParameterList")
fun EditScreen(
    state: AppState,
    repo: FaceLutRepository,
    modifier: Modifier = Modifier,
    onNavigate: (String) -> Unit,
    onBack: () -> Unit,
    breadcrumb: (String) -> Unit,
) {
    var holdOriginal by remember { mutableStateOf(false) }
    var holdFace by remember { mutableStateOf(false) }
    var selectedParam by rememberSaveable { mutableStateOf("exposure") }
    val zoomScale = remember { mutableFloatStateOf(1f) }
    val zoomOffset = remember { mutableStateOf(Offset.Zero) }
    val switchDrag = remember { mutableFloatStateOf(0f) }
    var neighbors by remember { mutableStateOf<Map<Int, Bitmap>>(emptyMap()) }
    var neighborThumbs by remember { mutableStateOf<Map<Int, Bitmap>>(emptyMap()) }
    var overrideBitmap by remember { mutableStateOf<Bitmap?>(null) }
    val scope = rememberCoroutineScope()

    val editIndex = state.photos.indexOfFirst { it.name == state.editName }
    val indexLabel = if (editIndex >= 0 && state.photos.isNotEmpty()) {
        "${editIndex + 1}/${state.photos.size}"
    } else {
        ""
    }

    // FR-031: a successful slide switches the edit target. The neighbour draft
    // (override) stays on screen until the real preview of the new photo lands,
    // which shows up as a new previewBitmap instance. Both neighbours are
    // preloaded right after a target switch so slides never wait on rendering.
    LaunchedEffect(state.editName) {
        zoomScale.floatValue = 1f
        zoomOffset.value = Offset.Zero
        switchDrag.floatValue = 0f
        // Two-tier preload: the cheap cached thumbnail lands in milliseconds so a
        // slide always has the next photo at hand; the toned 720px draft arrives
        // later and replaces it.
        for (dir in intArrayOf(-1, 1)) {
            scope.launch {
                val uri = repo.neighbourUri(dir) ?: return@launch
                val thumb = runCatching { repo.loadThumbnail(uri) }.getOrNull() ?: return@launch
                neighborThumbs = neighborThumbs + (dir to thumb)
            }
            scope.launch {
                val bmp = repo.renderNeighborDraft(dir) ?: return@launch
                neighbors = neighbors + (dir to bmp)
            }
        }
    }
    LaunchedEffect(state.previewBitmap) {
        if (overrideBitmap != null && state.previewBitmap != null) overrideBitmap = null
    }
    val currentCanSwitch by rememberUpdatedState { dir: Int -> repo.canSwitchPhoto(dir) }
    val currentPreload by rememberUpdatedState { dir: Int ->
        if (neighbors[dir] == null) {
            scope.launch {
                val bitmap = repo.renderNeighborDraft(dir) ?: return@launch
                neighbors = neighbors + (dir to bitmap)
            }
        }
    }
    val currentSwitch by rememberUpdatedState { dir: Int ->
        scope.launch {
            val bitmap = neighbors[dir] ?: neighborThumbs[dir]
            if (bitmap != null) overrideBitmap = bitmap
            val switched = repo.switchPhoto(dir)
            if (switched && bitmap == null) overrideBitmap = null
        }
    }

    val showOriginal = state.compare || holdOriginal
    val showNoFace = !showOriginal && holdFace
    val label = when {
        showOriginal -> "原图"
        showNoFace -> "无人脸提亮"
        else -> "效果"
    }
    val overlay = overrideBitmap

    Column(modifier = modifier.fillMaxSize().systemBarsPadding().background(Background).testTag(TestTags.PAGE_EDIT)) {
        AppBar(title = state.editName, back = true, onBack = onBack, tag = TestTags.EDIT_TITLE,
            trailing = indexLabel, trailingTag = TestTags.EDIT_INDEX)
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 12.dp),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Surface)
                    .previewZoom(
                        zoomScale, zoomOffset, switchDrag,
                        { dir -> currentPreload(dir) },
                        { dir -> currentCanSwitch(dir) },
                        { dir -> currentSwitch(dir) },
                    )
                    .testTag(TestTags.PREVIEW_BIG),
                contentAlignment = Alignment.Center,
            ) {
                val mainBitmap = overlay ?: (when {
                    showOriginal -> state.originalBitmap
                    showNoFace -> state.noFaceBitmap ?: state.previewBitmap
                    else -> state.previewBitmap
                } ?: state.placeholderBitmap)
                // Carousel: the neighbour slides in from the leading edge while
                // the current photo slides out; neither is rotated during the drag.
                val dragDir = if (switchDrag.floatValue < 0f) 1 else -1
                val neighborBitmap = neighbors[dragDir] ?: neighborThumbs[dragDir]
                if (neighborBitmap != null && switchDrag.floatValue != 0f) {
                    val side = dragDir.toFloat()
                    Image(
                        bitmap = neighborBitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationX = switchDrag.floatValue + side * size.width
                            },
                    )
                }
                val previewModifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = zoomScale.floatValue
                        scaleY = zoomScale.floatValue
                        translationX = zoomOffset.value.x + switchDrag.floatValue
                        translationY = zoomOffset.value.y
                        rotationZ = if (switchDrag.floatValue != 0f) 0f else state.rotation.toFloat()
                    }
                if (mainBitmap != null) {
                    Image(
                        bitmap = mainBitmap.asImageBitmap(), contentDescription = label,
                        contentScale = ContentScale.Fit, modifier = previewModifier,
                    )
                } else {
                    PhotoArt(artClass = "", warm = false, modifier = previewModifier)
                }
                Badge(text = label, modifier = Modifier.align(Alignment.TopEnd).padding(8.dp))
                if (state.rotation != 0) {
                    Badge(
                        text = "${state.rotation}°",
                        modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp),
                    )
                }
                if (state.previewLoading) {
                    Badge(text = "渲染中", modifier = Modifier.align(Alignment.BottomStart).padding(8.dp))
                } else if (!showOriginal && state.previewFaceCount > 0) {
                    Badge(
                        text = "检测到 ${state.previewFaceCount} 张人脸",
                        modifier = Modifier.align(Alignment.BottomStart).padding(8.dp),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            ) {
                Text("提亮强度", color = TextPrimary, fontSize = 13.sp)
                DotSlider(
                    value = state.settings.boost.toFloat(),
                    onValueChange = {
                        repo.setBoost(it.toInt())
                        breadcrumb("boost_slider input")
                    },
                    valueRange = 0f..100f,
                    modifier = Modifier.weight(1f).padding(horizontal = 8.dp).testTag(TestTags.BOOST_SLIDER),
                )
                Text("${state.settings.boost}%", color = Primary, fontSize = 12.sp)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                HoldButton(
                    text = "人脸", tag = TestTags.HOLD_FACE, held = holdFace,
                    modifier = Modifier.weight(1f),
                    onHeldChange = {
                        holdFace = it
                        repo.setHoldFace(it)
                        breadcrumb("hold_face pointer$it")
                    },
                )
                HoldButton(
                    text = "原图", tag = TestTags.HOLD_ORIGINAL, held = holdOriginal,
                    modifier = Modifier.weight(1f),
                    onHeldChange = { holdOriginal = it; breadcrumb("hold_original pointer$it") },
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Surface)
                        .border(1.dp, Divider, RoundedCornerShape(8.dp))
                        .clickable { repo.rotatePreview(); breadcrumb("btn_rotate click") }
                        .testTag(TestTags.BTN_ROTATE)
                        .padding(horizontal = 8.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("旋转", color = Primary, fontSize = 12.sp, textAlign = TextAlign.Center)
                }
            }
            SectionTitle("调色参数")
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                PARAM_ITEMS.forEach { (key, labelText, tag) ->
                    ParamChip(
                        label = labelText, tag = tag, selected = selectedParam == key,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            selectedParam = key
                            breadcrumb("param_$key click")
                        },
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            ) {
                DotSlider(
                    value = paramValue(state.recipe, selectedParam).toFloat(),
                    onValueChange = {
                        repo.setParam(selectedParam, it.toInt())
                        breadcrumb("param_$selectedParam input")
                    },
                    valueRange = -100f..100f,
                    modifier = Modifier.weight(1f).testTag(TestTags.PARAM_SLIDER),
                )
                Text(
                    text = paramValue(state.recipe, selectedParam).toString(),
                    color = Primary,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(start = 8.dp).testTag(TestTags.PARAM_VALUE),
                )
            }
            SectionTitle("曲线")
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                CurveChip("线性", TestTags.CURVE_LINEAR, state.curveName == "线性",
                    onClick = {
                        repo.setCurve("线性"); breadcrumb("curve_linear click")
                    }, modifier = Modifier.weight(1f))
                CurveChip("S 曲线", TestTags.CURVE_S, state.curveName == "S 曲线",
                    onClick = {
                        repo.setCurve("S 曲线"); breadcrumb("curve_s click")
                    }, modifier = Modifier.weight(1f))
                CurveChip("提暗部", TestTags.CURVE_LIFT, state.curveName == "提暗部",
                    onClick = {
                        repo.setCurve("提暗部"); breadcrumb("curve_lift click")
                    }, modifier = Modifier.weight(1f))
                CurveChip("恢复", TestTags.BTN_RESTORE, false,
                    onClick = {
                        repo.resetToOriginal(); breadcrumb("btn_restore click")
                    }, modifier = Modifier.weight(1f))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(BOTTOM_BUTTON_DP.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Surface)
                        .border(1.dp, Divider, RoundedCornerShape(10.dp))
                        .clickable {
                            breadcrumb("btn_back_gallery click")
                            onBack()
                        }
                        .testTag(TestTags.BTN_BACK_GALLERY),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("上一步", color = Primary, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
                PrimaryButton(
                    text = "下一步",
                    tag = TestTags.BTN_GO_BATCH,
                    onClick = {
                        breadcrumb("btn_go_batch click")
                        repo.confirmRecipe()
                        onNavigate("P4")
                    },
                    modifier = Modifier.weight(1f),
                    height = BOTTOM_BUTTON_DP.dp,
                )
            }
        }
    }
}

private fun paramValue(recipe: Recipe, key: String): Int = when (key) {
    "contrast" -> recipe.contrast
    "saturation" -> recipe.saturation
    "temperature" -> recipe.temperature
    "highlights" -> recipe.highlights
    "shadows" -> recipe.shadows
    else -> recipe.exposure
}

@Composable
private fun ParamChip(
    label: String,
    tag: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Primary else Surface)
            .border(1.dp, if (selected) Primary else Divider, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 2.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) OnPrimary else TextPrimary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun HoldButton(
    text: String,
    tag: String,
    held: Boolean,
    onHeldChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    val heldCallback = rememberUpdatedState(onHeldChange)
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (held) Primary else Surface)
            .border(1.dp, Divider, RoundedCornerShape(8.dp))
            .pointerInput(tag) {
                awaitPointerEventScope {
                    var localHeld = false
                    while (true) {
                        val event = awaitPointerEvent()
                        val pressed = event.changes.any { it.pressed }
                        if (pressed != localHeld) {
                            localHeld = pressed
                            heldCallback.value(pressed)
                        }
                    }
                }
            }
            .testTag(tag)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (held) OnPrimary else Primary,
            fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

@Composable
private fun CurveChip(
    text: String, tag: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Primary else Surface)
            .border(1.dp, if (selected) Primary else Divider, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(horizontal = 4.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, color = if (selected) OnPrimary else TextPrimary,
            fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}

/**
 * FR-031 carousel sliding with R1.6 FR-022 observation gestures:
 * - 1x horizontal drag slides the current photo out and the preloaded
 *   neighbour draft in (follow-finger, no rotation during the slide);
 *   release beyond 1/4 of the width completes the switch, otherwise the
 *   drag springs back.
 * - While zoomed, panning past the horizontal edge converts into the slide.
 * - Vertical drags stay unconsumed for page-level gestures; two-finger
 *   pinch zooms about the centroid and a double tap resets the view.
 */
@Suppress("LongMethod", "CyclomaticComplexMethod", "LongParameterList")
private fun Modifier.previewZoom(
    scaleState: MutableFloatState,
    offsetState: MutableState<Offset>,
    switchDrag: MutableFloatState,
    onPreload: (Int) -> Unit,
    canSwitch: (Int) -> Boolean,
    onSwitchCommit: (Int) -> Unit,
): Modifier = pointerInput(Unit) {
    var lastDistance = 0f
    var lastSingle: Offset? = null
    var lastTapTime = 0L
    var lastTapPos: Offset? = null
    var switchIntent = 0 // 0 unknown, +1 next, -1 prev, 2 vertical/page gesture
    var animating = false
    coroutineScope {
    fun springBack() {
        if (animating || switchDrag.floatValue == 0f) return
        animating = true
        launch {
            val start = switchDrag.floatValue
            val startTime = System.nanoTime()
            val durationNs = SPRING_BACK_MS * 1_000_000f
            while (animating) {
                withFrameNanos { }
                val t = ((System.nanoTime() - startTime) / durationNs).coerceIn(0f, 1f)
                switchDrag.floatValue = start * (1f - t)
                if (t >= 1f) {
                    switchDrag.floatValue = 0f
                    animating = false
                }
            }
        }
    }
    fun slideOutAndSwitch(dir: Int) {
        if (animating) return
        animating = true
        launch {
            val start = switchDrag.floatValue
            val side = if (dir > 0) 1f else -1f
            val width = size.width.toFloat()
            // The current photo exits on the side the finger came FROM, so the
            // neighbour keeps sliding in seamlessly to full display.
            val end = -side * width
            val startTime = System.nanoTime()
            val durationNs = SLIDE_OUT_MS * 1_000_000f
            while (animating) {
                withFrameNanos { }
                val t = ((System.nanoTime() - startTime) / durationNs).coerceIn(0f, 1f)
                switchDrag.floatValue = start + (end - start) * t
                if (t >= 1f) break
            }
            animating = false
            onSwitchCommit(dir)
        }
    }
    awaitPointerEventScope {
        while (true) {
            val event = awaitPointerEvent()
            val pressed = event.changes.filter { it.pressed }
            when {
                pressed.size >= 2 -> {
                    val first = pressed[0].position
                    val second = pressed[1].position
                    val dx = first.x - second.x
                    val dy = first.y - second.y
                    val distance = kotlin.math.sqrt(dx * dx + dy * dy)
                    if (lastDistance > 0f) {
                        val oldScale = scaleState.floatValue
                        val nextScale = (oldScale * distance / lastDistance).coerceIn(MIN_SCALE, MAX_SCALE)
                        if (nextScale != oldScale) {
                            val centroid = Offset((first.x + second.x) / 2f, (first.y + second.y) / 2f)
                            val origin = Offset(size.width / 2f, size.height / 2f)
                            val focus = centroid - origin
                            val ratio = nextScale / oldScale
                            val next = offsetState.value * ratio + focus * (1f - ratio)
                            offsetState.value = clampOffset(next, nextScale, size.width, size.height)
                            scaleState.floatValue = nextScale
                        }
                    }
                    lastDistance = distance
                    lastSingle = null
                    pressed.forEach { it.consume() }
                }

                pressed.size == 1 -> {
                    val position = pressed[0].position
                    val previous = lastSingle
                    if (scaleState.floatValue > MIN_SCALE) {
                        if (previous != null) {
                            val delta = position - previous
                            val next = offsetState.value + delta
                            val clamped = clampOffset(next, scaleState.floatValue, size.width, size.height)
                            val leftoverX = next.x - clamped.x
                            offsetState.value = clamped
                            if (leftoverX != 0f) {
                                // Panning past the horizontal edge converts into
                                // the photo slide gesture (FR-031).
                                accumulateSwitch(leftoverX, canSwitch, switchDrag)
                            }
                        }
                        lastSingle = position
                        lastDistance = 0f
                        pressed[0].consume()
                    } else {
                        if (previous != null) {
                            val dx = position.x - previous.x
                            val dy = position.y - previous.y
                            if (switchIntent == 0 &&
                                (kotlin.math.abs(dx) > SWITCH_SLOP || kotlin.math.abs(dy) > SWITCH_SLOP)
                            ) {
                                // Only the first sweep past the slop decides whether
                                // this touch belongs to the slide or to the page;
                                // afterwards the finger may reverse freely.
                                switchIntent = if (kotlin.math.abs(dx) >= kotlin.math.abs(dy)) {
                                    SWITCH_HORIZONTAL
                                } else {
                                    SWITCH_VERTICAL
                                }
                                onPreload(if (dx < 0f) SWITCH_NEXT else SWITCH_PREV)
                            }
                            when (switchIntent) {
                                SWITCH_HORIZONTAL -> {
                                    accumulateSwitch(dx, canSwitch, switchDrag)
                                    pressed[0].consume()
                                }
                                else -> {
                                    // Vertical intent: do not consume, so the
                                    // surrounding scroll/gesture host continues.
                                }
                            }
                        }
                        lastSingle = position
                        lastDistance = 0f
                    }
                }

                pressed.isEmpty() -> {
                    val up = event.changes.firstOrNull()
                    if (up != null) {
                        val now = System.currentTimeMillis()
                        val previous = lastTapPos
                        if (switchDrag.floatValue != 0f) {
                            val width = size.width.coerceAtLeast(1)
                            val dir = if (switchDrag.floatValue < 0f) SWITCH_NEXT else SWITCH_PREV
                            if (!animating) {
                                if (kotlin.math.abs(switchDrag.floatValue) >= width / SWITCH_THRESHOLD_DENOM &&
                                    canSwitch(dir)
                                ) {
                                    slideOutAndSwitch(dir)
                                } else {
                                    springBack()
                                }
                            }
                            switchIntent = 0
                            lastTapPos = null
                        } else if (previous != null && now - lastTapTime < DOUBLE_TAP_MS &&
                            (up.position - previous).getDistance() < DOUBLE_TAP_SLOP
                        ) {
                            scaleState.floatValue = MIN_SCALE
                            offsetState.value = Offset.Zero
                            lastTapPos = null
                        } else {
                            lastTapPos = up.position
                            lastTapTime = now
                        }
                    }
                    lastDistance = 0f
                    lastSingle = null
                }

                else -> {
                    lastDistance = 0f
                    lastSingle = null
                }
            }
        }
    }
    }
}

/** Follows the finger; resists (1/3 speed) towards an end with no neighbour. */
private fun accumulateSwitch(
    delta: Float,
    canSwitch: (Int) -> Boolean,
    switchDrag: MutableFloatState,
) {
    val dir = if (delta < 0f) SWITCH_NEXT else SWITCH_PREV
    val effective = if (canSwitch(dir)) delta else delta / SWITCH_RESISTANCE
    switchDrag.floatValue += effective
}

private fun clampOffset(offset: Offset, scale: Float, width: Int, height: Int): Offset {
    val maxX = width * (scale - MIN_SCALE) / 2f
    val maxY = height * (scale - MIN_SCALE) / 2f
    return Offset(offset.x.coerceIn(-maxX, maxX), offset.y.coerceIn(-maxY, maxY))
}

private const val MIN_SCALE = 1f
private const val MAX_SCALE = 4f
private const val DOUBLE_TAP_MS = 300L
private const val DOUBLE_TAP_SLOP = 40f
private const val SWITCH_SLOP = 12f
private const val SWITCH_NEXT = 1
private const val SWITCH_PREV = -1
private const val SWITCH_HORIZONTAL = 3
private const val SWITCH_VERTICAL = 2
private const val SWITCH_THRESHOLD_DENOM = 4
private const val SWITCH_RESISTANCE = 3f
private const val SPRING_BACK_MS = 180
private const val SLIDE_OUT_MS = 160
private const val BOTTOM_BUTTON_DP = 40
