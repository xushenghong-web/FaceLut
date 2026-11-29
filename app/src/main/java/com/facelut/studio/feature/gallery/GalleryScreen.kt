@file:Suppress("ComposableParamOrder", "LambdaParameterEventTrailing", "MagicNumber", "LoopWithTooManyJumpStatements")
@file:OptIn(
    androidx.compose.ui.ExperimentalComposeUiApi::class,
    androidx.compose.foundation.ExperimentalFoundationApi::class,
)

// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.feature.gallery

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.facelut.studio.core.data.AppState
import com.facelut.studio.core.data.FaceLutRepository
import com.facelut.studio.core.model.Photo
import com.facelut.studio.core.ui.TestTags
import com.facelut.studio.core.ui.theme.Background
import com.facelut.studio.core.ui.theme.Divider
import com.facelut.studio.core.ui.theme.OnPrimary
import com.facelut.studio.core.ui.theme.Primary
import com.facelut.studio.core.ui.theme.Surface
import com.facelut.studio.core.ui.theme.TextPrimary
import com.facelut.studio.core.ui.theme.TextSecondary
import com.facelut.studio.core.ui.theme.Warn
import com.facelut.studio.feature.common.BottomTabs
import com.facelut.studio.feature.common.PhotoArt

@Composable
@Suppress("ComposableParamOrder", "LongMethod", "LongParameterList")
fun GalleryScreen(
    state: AppState,
    repo: FaceLutRepository,
    modifier: Modifier = Modifier,
    onNavigate: (String) -> Unit,
    onOpenPhoto: (String, Bitmap?) -> Unit,
    onImportPhotos: () -> Unit,
    onRepickOutDir: () -> Unit,
    breadcrumb: (String) -> Unit,
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val gridCoords = remember { mutableStateOf<LayoutCoordinates?>(null) }
    val itemCoords = remember { mutableStateMapOf<String, LayoutCoordinates>() }
    val selectedCount = state.photos.count { it.selected }

    // FR-025: the system back gesture leaves selection mode instead of the page.
    BackHandler(enabled = state.selectMode) {
        repo.setSelectMode(false)
        breadcrumb("select_mode back")
    }

    fun hitIdAt(pos: Offset): String? {
        val grid = gridCoords.value ?: return null
        return itemCoords.entries.firstOrNull { (id, coords) ->
            runCatching {
                val topLeft = grid.localPositionOf(coords, Offset.Zero)
                pos.x >= topLeft.x && pos.x <= topLeft.x + coords.size.width &&
                    pos.y >= topLeft.y && pos.y <= topLeft.y + coords.size.height
            }.getOrDefault(false)
        }?.key
    }

    /**
     * R1.8.3 rectangle selection: every item overlapping the axis-aligned
     * rectangle between the gesture start and the current finger gets selected,
     * so a diagonal slide from the top-left corner picks the whole covered grid.
     */
    fun selectInRect(a: Offset, b: Offset) {
        val grid = gridCoords.value ?: return
        val left = kotlin.math.min(a.x, b.x)
        val right = kotlin.math.max(a.x, b.x)
        val top = kotlin.math.min(a.y, b.y)
        val bottom = kotlin.math.max(a.y, b.y)
        itemCoords.forEach { (id, coords) ->
            val overlap = runCatching {
                val topLeft = grid.localPositionOf(coords, Offset.Zero)
                topLeft.x < right && topLeft.x + coords.size.width > left &&
                    topLeft.y < bottom && topLeft.y + coords.size.height > top
            }.getOrDefault(false)
            if (overlap) repo.selectForDrag(id)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .systemBarsPadding()
            .background(Background)
            .testTag(TestTags.PAGE_GALLERY),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp)
                .background(Surface)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "图库",
                color = TextPrimary,
                fontSize = 18.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f).testTag(TestTags.GALLERY_TITLE),
            )
            if (state.selectMode) {
                Text(
                    text = "已选 $selectedCount 张",
                    color = Primary,
                    fontSize = 12.sp,
                    modifier = Modifier.testTag(TestTags.SEL_COUNT),
                )
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(12.dp),
        ) {
            if (state.resumable) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Surface)
                        .border(1.dp, Primary)
                        .clickable {
                            breadcrumb("resume_banner click")
                            onNavigate("P4")
                        }
                        .testTag(TestTags.RESUME_BANNER)
                        .padding(12.dp),
                ) {
                    Text(
                        text = "未完成批次 · 已完成 ${state.doneCount} 张",
                        color = Warn,
                        fontSize = 13.sp,
                        modifier = Modifier.testTag(TestTags.RESUME_TEXT),
                    )
                }
            }
            Row(modifier = Modifier.padding(vertical = 6.dp)) {
                Text("照片 ", color = TextPrimary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(state.photos.size.toString(), color = Primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(TestTags.PHOTO_GRID)
                    .onGloballyPositioned { gridCoords.value = it }
                    .pointerInput(state.selectMode, state.photos.size) {
                        // FR-025: long press enters selection mode, then a held finger
                        // keeps appending every photo it slides across.
                            var rectFrom: Offset? = null
                            detectDragGesturesAfterLongPress(
                            onDragStart = { pos ->
                                breadcrumb("photo_item longpress")
                                repo.setSelectMode(true)
                                rectFrom = pos
                                selectInRect(pos, pos)
                            },
                            onDrag = { change, _ ->
                                rectFrom?.let { selectInRect(it, change.position) }
                            },
                            onDragEnd = { rectFrom = null },
                            onDragCancel = { rectFrom = null },
                        )
                    }
                    .pointerInput(state.selectMode, state.photos.size) {
                        // FR-025 (R1.8.3): in selection mode a slide of ANY direction
                        // keeps appending every photo its path sweeps across (diagonal
                        // slides included), so the user never loses part of the path.
                        if (!state.selectMode) return@pointerInput
                        awaitPointerEventScope {
                            var started = false
                            var rectStart: Offset? = null
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) {
                                    started = false
                                    rectStart = null
                                    continue
                                }
                                val pos = pressed[0].position
                                if (!started) {
                                    started = true
                                    rectStart = pos
                                    continue
                                }
                                rectStart?.let { selectInRect(it, pos) }
                                pressed.forEach { it.consume() }
                            }
                        }
                    },
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                if (state.photos.isEmpty()) {
                    Text(
                        text = "还没有照片，点下方「导入」从相册选择",
                        color = TextSecondary,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(vertical = 24.dp),
                    )
                }
                state.photos.chunked(PHOTO_COLUMNS).forEach { row ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        row.forEach { photo ->
                            Box(modifier = Modifier.weight(1f)) {
                                PhotoItem(
                                    photo = photo, repo = repo, selectMode = state.selectMode,
                                    breadcrumb = breadcrumb,
                                    onOpen = onOpenPhoto,
                                    onRegister = { itemCoords[photo.id] = it },
                                )
                            }
                        }
                        repeat(PHOTO_COLUMNS - row.size) {
                            Box(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().background(Background).padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            GalleryButton("导入", TestTags.BTN_IMPORT_PHOTOS, Modifier.weight(1f)) {
                breadcrumb("btn_import_photos click")
                onImportPhotos()
            }
            GalleryButton("删除", TestTags.BTN_DELETE_PHOTOS, Modifier.weight(1f)) {
                breadcrumb("btn_delete_photos click")
                if (selectedCount > 0) showDeleteConfirm = true
            }
        }
        if (!state.selectMode) {
            BottomTabs(current = "P1", onTab = onNavigate)
        }
    }

    if (showDeleteConfirm) {
        // FR-026: removing only hides the photos in the gallery; sources stay untouched.
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = Surface,
            modifier = Modifier.testTag(TestTags.DIALOG_DELETE_PHOTOS),
            title = { Text("删除照片", color = TextPrimary, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "把已选 $selectedCount 张照片移出图库？源文件不会被删除。",
                    color = TextSecondary,
                    fontSize = 13.sp,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        breadcrumb("dialog_deletePhotos_ok click")
                        repo.removePhotos(repo.selectedIds())
                        showDeleteConfirm = false
                    },
                    modifier = Modifier.testTag(TestTags.dialogAction("deletePhotos", "ok")),
                ) { Text("确认", color = Warn) }
            },
            dismissButton = {
                TextButton(
                    onClick = { showDeleteConfirm = false },
                    modifier = Modifier.testTag(TestTags.dialogAction("deletePhotos", "cancel")),
                ) { Text("取消", color = Primary) }
            },
        )
    }
}

@Composable
private fun GalleryButton(
    label: String,
    tag: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(Surface)
            .border(1.dp, Divider, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .testTag(tag)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Primary, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
@Suppress("ComposableParamOrder", "LongParameterList")
private fun PhotoItem(
    photo: Photo,
    repo: FaceLutRepository,
    selectMode: Boolean,
    breadcrumb: (String) -> Unit,
    onOpen: (String, Bitmap?) -> Unit,
    onRegister: (LayoutCoordinates) -> Unit,
) {
    var thumbnail by remember { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(photo.uri) {
        val uri = photo.uri
        // decodeThumbnail bakes the EXIF rotation, so the card image and the
        // placeholder handed to the edit screen are already upright.
        thumbnail = if (uri == null) null else runCatching { repo.loadThumbnail(uri) }.getOrNull()
    }
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(Surface)
            .border(
                if (photo.selected) 2.dp else 0.dp,
                if (photo.selected) Primary else Divider,
                RoundedCornerShape(6.dp),
            )
            .combinedClickable(
                onClick = {
                    if (selectMode) {
                        breadcrumb("photo_item toggle")
                        repo.toggleSelect(photo.id)
                    } else {
                        breadcrumb("photo_item click")
                        onOpen(photo.id, thumbnail)
                    }
                },
                onLongClick = {
                    breadcrumb("photo_item longpress")
                    repo.setSelectMode(true)
                    repo.selectForDrag(photo.id)
                },
            )
            .testTag(TestTags.photoItem(photo.id))
            .onGloballyPositioned { onRegister(it) }
            .padding(3.dp),
    ) {
        Box {
            val artModifier = Modifier.fillMaxWidth().aspectRatio(4f / 3f).clip(RoundedCornerShape(4.dp))
            val raw = thumbnail
            val bitmap = if (raw != null && photo.rotation != 0) {
                repo.rotateForDisplay(raw, photo.rotation)
            } else {
                raw
            }
            if (bitmap != null) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = artModifier,
                )
            } else {
                PhotoArt(artClass = photo.artClass, modifier = artModifier)
            }
            if (photo.selected) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(18.dp)
                        .clip(CircleShape)
                        .background(Primary),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("✓", color = OnPrimary, fontSize = 11.sp)
                }
            }
        }
        Text(
            photo.name,
            color = TextPrimary,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 3.dp, bottom = 1.dp),
        )
        if (photo.faceTag.isNotEmpty()) {
            Text(photo.faceTag, color = if (photo.hasFace) Primary else TextSecondary, fontSize = 9.sp)
        }
    }
}

private const val PHOTO_COLUMNS = 3
