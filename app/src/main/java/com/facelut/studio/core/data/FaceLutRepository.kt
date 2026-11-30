@file:Suppress("MagicNumber", "TooManyFunctions", "LongParameterList")

// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.data

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import com.facelut.studio.core.engine.CurveType
import com.facelut.studio.core.engine.ToneParams
import com.facelut.studio.core.log.L
import com.facelut.studio.core.model.LogEntry
import com.facelut.studio.core.model.Photo
import com.facelut.studio.core.model.Recipe
import com.facelut.studio.core.model.Settings
import com.facelut.studio.core.model.Thumb
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/** UI-SPEC states plus real render results; no mock payloads remain. */
data class AppState(
    val outDir: String = "未选择",
    val resumable: Boolean = false,
    val doneCount: Int = 0,
    val photos: List<Photo> = emptyList(),
    val selectMode: Boolean = false,
    val editName: String = "",
    val compare: Boolean = false,
    val curveName: String = "S 曲线",
    val recipe: Recipe = Recipe(),
    val batchView: String = "ready",
    val progress: Int = 0,
    val progressText: String = "0 / 0",
    val logs: List<LogEntry> = emptyList(),
    val thumbs: List<Thumb> = emptyList(),
    val doneText: String = "",
    val settings: Settings = Settings(),
    val previewBitmap: Bitmap? = null,
    val placeholderBitmap: Bitmap? = null,
    val originalBitmap: Bitmap? = null,
    val noFaceBitmap: Bitmap? = null,
    val holdFaceActive: Boolean = false,
    val rotation: Int = 0,
    val previewFaceCount: Int = 0,
    val previewLoading: Boolean = false,
    val batchPreview: Bitmap? = null,
)

/**
 * Single source of truth for cross-screen state. R1.8: the gallery is the
 * Photo Picker import list, the LUT/preset chain is gone, and all user
 * choices are persisted through [PreferencesStore].
 */
class FaceLutRepository(
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val context: Context,
    private val dataSource: DocumentTreeDataSource,
    private val preferences: PreferencesStore,
    private val imagePipeline: ImagePipeline,
    private val mock: Boolean = false,
) {
    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    private var persisted = PersistedState()
    private var outputTreeUri: String? = null
    private var draftJob: Job? = null
    private var fullJob: Job? = null
    private var noFaceJob: Job? = null
    private var batchJob: Job? = null
    private val batchPaused = MutableStateFlow(false)
    private var doneNames = mutableSetOf<String>()
    private var batchTotal = 0

    init {
        // Restore once: this repository owns subsequent writes, so a later
        // DataStore emission must not clobber the in-memory selection.
        // A failed restore degrades to defaults instead of crashing at launch.
        scope.launch(io) {
            runCatching { applyPersisted(preferences.state.first()) }
                .onFailure { L.e(TAG, "restore failed: ${it.message}", it) }
        }
    }

    private suspend fun applyPersisted(restored: PersistedState) {
        val settingsChanged = persisted.settings != restored.settings
        val firstLoad = persisted.outputTreeUri.isEmpty()
        persisted = restored
        outputTreeUri = restored.outputTreeUri.ifBlank { null }
        doneNames = restored.batchDone.toMutableSet()
        batchTotal = restored.batchTotal
        // R1.8.6: a batch that already finished must not swallow the next "开始" —
        // every photo would be skipped as already-done. Reset the checkpoint so a
        // fresh start re-converts everything (resume only applies to interrupted
        // batches, which keep doneNames < total).
        if (batchTotal > 0 && doneNames.size >= batchTotal) {
            doneNames = mutableSetOf()
            batchTotal = restored.importedPhotos.size
            persisted = persisted.copy(batchDone = emptySet(), batchTotal = batchTotal)
            scope.launch(io) { preferences.save(persisted) }
            L.i(TAG, "finished batch checkpoint reset for a fresh run")
        }
        // R1.8.9: OEM pickers once stored numeric media ids as file names. Repair
        // those legacy entries on load so batch exports use the real file name.
        val repaired = repairedPhotos(restored.importedPhotos)
        if (repaired != restored.importedPhotos) {
            persisted = persisted.copy(importedPhotos = repaired)
            scope.launch(io) { preferences.save(persisted) }
        }
        val photos = repaired.map { it.toPhoto() }
        _state.update { current ->
            current.copy(
                settings = restored.settings,
                recipe = restored.recipe,
                curveName = restored.recipe.curveName,
                photos = photos,
                editName = photos.firstOrNull()?.name.orEmpty(),
                progressText = "0 / ${photos.size}",
                resumable = doneNames.isNotEmpty() && doneNames.size < batchTotal,
                doneCount = doneNames.size,
            )
        }
        if (settingsChanged) L.setFileLogging(context, scope, restored.settings.fileLogging)
        if (firstLoad) outputTreeUri?.let { restoreOutput(it) }
        // Warm the ContentProvider (ColorOS photopicker openInputStream can hang
        // for minutes on the first access) so gallery thumbs and batch decodes
        // do not stall behind it. Try the first few photos until one succeeds.
        scope.launch(io) {
            photos.take(WARM_UP_PHOTOS).forEach { photo ->
                photo.uri?.let {
                    val warm = imagePipeline.warmUpProvider(parseUri(it))
                    if (warm) return@launch
                }
            }
        }
        if (photos.isNotEmpty()) schedulePreview()
    }

    private suspend fun restoreOutput(uriString: String) {
        val uri = Uri.parse(uriString)
        if (!hasWritePermission(uri)) {
            _state.update { it.copy(outDir = "需重新选择") }
            return
        }
        _state.update { it.copy(outDir = dataSource.displayName(uri)) }
    }

    private fun hasWritePermission(uri: Uri): Boolean = context.contentResolver.persistedUriPermissions
        .any { it.uri == uri && it.isWritePermission }

    /** FR-001: imports Photo Picker results; dedups by display name, appends new ones. */
    fun importPhotos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        scope.launch(io) {
            val existing = _state.value.photos.associateBy { it.name }
            val fresh = mutableListOf<ImportedPhoto>()
            uris.forEach { uri ->
                val name = dataSource.displayNameFor(uri)
                if (name.isEmpty() || existing.containsKey(name) ||
                    fresh.any { it.name == name }
                ) {
                    L.i(TAG, "import dedup skip: $name")
                    return@forEach
                }
                try {
                    context.contentResolver
                        .takePersistableUriPermission(uri, IMPORT_GRANT_FLAGS)
                } catch (e: SecurityException) {
                    // FR-001: degrade to placeholder instead of crashing later.
                    L.w(TAG, "persist import permission failed for $name: ${e.message}")
                }
                val rotation = imagePipeline.exifRotation(uri)
                fresh += ImportedPhoto(name, uri.toString(), dataSource.mimeTypeFor(uri), rotation)
            }
            if (fresh.isEmpty()) return@launch
            persisted = persisted.copy(importedPhotos = persisted.importedPhotos + fresh)
            preferences.save(persisted)
            val photos = persisted.importedPhotos.map { it.toPhoto() }
            resetCheckpointLocked(photos)
            L.i(TAG, "imported ${fresh.size} photos, gallery=${photos.size}")
        }
    }

    /**
     * FR-026 (R1.8.2): removal persists across restarts and re-imports — the
     * imported-record entries are dropped too, so deleted photos never come
     * back. Source files in the album stay untouched.
     */
    fun removePhotos(ids: Set<String>) {
        if (ids.isEmpty()) return
        val remaining = _state.value.photos.filterNot { it.id in ids }
        if (remaining.size == _state.value.photos.size) return
        persisted = persisted.copy(importedPhotos = persisted.importedPhotos.filterNot { it.uri in ids })
        resetCheckpointLocked(remaining)
        _state.update { it.copy(selectMode = false) }
        L.i(TAG, "removed ${ids.size} photos permanently, gallery=${remaining.size}")
    }

    /** FR-025: selection mode hides the bottom tabs and arms the delete flow. */
    fun setSelectMode(active: Boolean) {
        _state.update { current ->
            current.copy(
                selectMode = active,
                photos = if (active) {
                    current.photos
                } else {
                    current.photos.map { if (it.selected) it.copy(selected = false) else it }
                },
            )
        }
    }

    /** FR-025: tapping a selected photo deselects it; otherwise it is added. */
    fun toggleSelect(id: String) {
        _state.update { current ->
            current.copy(photos = current.photos.map {
                if (it.id == id) it.copy(selected = !it.selected) else it
            })
        }
    }

    /** FR-025: dragging across photos only appends to the selection. */
    fun selectForDrag(id: String) {
        _state.update { current ->
            current.copy(photos = current.photos.map {
                if (it.id == id && !it.selected) it.copy(selected = true) else it
            })
        }
    }

    fun selectedIds(): Set<String> = _state.value.photos.filter { it.selected }.map { it.id }.toSet()

    /**
     * R1.7: the batch scope is the current gallery list, so any gallery change
     * resets the checkpoint instead of pointing at stale photo names.
     */
    private fun resetCheckpointLocked(photos: List<Photo>) {
        doneNames = mutableSetOf()
        batchTotal = photos.size
        persisted = persisted.copy(batchDone = emptySet(), batchTotal = photos.size)
        savePersistedAsync()
        _state.update { current ->
            current.copy(
                photos = photos,
                editName = current.editName.takeIf { name ->
                    photos.any { it.name == name }
                } ?: photos.firstOrNull()?.name.orEmpty(),
                progressText = "0 / ${photos.size}",
                batchView = "ready",
                resumable = false,
                doneCount = 0,
                progress = 0,
                thumbs = emptyList(),
                logs = emptyList(),
                doneText = "",
            )
        }
        if (photos.isNotEmpty()) schedulePreview()
    }

    /** FR-002: output tree is persisted for SAF writes and resume across restarts. */
    suspend fun selectOutputTree(uri: Uri) {
        val displayName = withContext(io) { dataSource.displayName(uri) }
        outputTreeUri = uri.toString()
        persisted = persisted.copy(outputTreeUri = uri.toString())
        preferences.save(persisted)
        _state.update { it.copy(outDir = displayName) }
        L.i(TAG, "output tree: $displayName")
    }

    fun currentOutputTree(): String? = outputTreeUri

    @Suppress("TooGenericExceptionCaught")
    suspend fun loadThumbnail(uri: String): Bitmap? = withContext(io) {
        // Decoded through the editor's path (EXIF baked): the ROM's
        // loadThumbnail() applies EXIF inconsistently across photo sources,
        // which double-rotated part of the gallery. A revoked uri degrades
        // to null instead of crashing.
        try {
            imagePipeline.decodeThumbnail(Uri.parse(uri))
        } catch (e: Exception) {
            L.w(TAG, "thumbnail unavailable: ${e.message}")
            null
        }
    }

    fun pickPhoto(id: String, placeholder: Bitmap? = null) {
        val photo = _state.value.photos.firstOrNull { it.id == id } ?: return
        imagePipeline.clearCache()
        val rotation = persisted.rotations[photo.name] ?: 0
        // Drop the previous photo's frames immediately: the preview must show the
        // picked photo (the placeholder) right away, not the stale last image.
        _state.update {
            it.copy(
                editName = photo.name,
                rotation = rotation,
                placeholderBitmap = placeholder,
                previewBitmap = null,
                originalBitmap = null,
                noFaceBitmap = null,
            )
        }
        schedulePreview()
    }

    /** FR-031: uri of the neighbour the user is sliding towards (null at ends). */
    fun neighbourUri(delta: Int): String? {
        val photos = _state.value.photos
        val index = photos.indexOfFirst { it.name == _state.value.editName }
        val target = index + delta
        if (index < 0 || target !in photos.indices) return null
        return photos[target].uri
    }

    /** FR-031: true when the neighbour in the gallery list exists (head/tail stop). */
    fun canSwitchPhoto(delta: Int): Boolean {
        val photos = _state.value.photos
        val index = photos.indexOfFirst { it.name == _state.value.editName }
        if (index < 0) return false
        val target = index + delta
        return target in photos.indices
    }

    /** FR-031: sliding to a neighbour changes the edit target; recipe stays global. */
    fun switchPhoto(delta: Int): Boolean {
        val photos = _state.value.photos
        val index = photos.indexOfFirst { it.name == _state.value.editName }
        val target = index + delta
        val switched = index >= 0 && target in photos.indices
        if (switched) pickPhoto(photos[target].id)
        return switched
    }

    /**
     * FR-031 carousel: renders a lightweight (720px) draft of the neighbour the
     * user is sliding towards, so the drag can show both photos side by side.
     * Independent of the main preview cache; failures degrade to no neighbour.
     */
    @Suppress("ReturnCount", "TooGenericExceptionCaught")
    suspend fun renderNeighborDraft(delta: Int): Bitmap? {
        val snapshot = _state.value
        val photos = snapshot.photos
        val index = photos.indexOfFirst { it.name == snapshot.editName }
        val target = index + delta
        if (index < 0 || target !in photos.indices) return null
        val uri = photos[target].uri?.let(::parseUri) ?: return null
        return withContext(io) {
            try {
                imagePipeline.render(uri, toneParams(snapshot), snapshot.settings.boost, NEIGHBOR_EDGE).bitmap
            } catch (e: Exception) {
                // Any decode/detect failure just means no neighbour frame to show.
                L.w(TAG, "neighbor draft failed: ${e.message}")
                null
            }
        }
    }

    /** FR-019: rotates only the current preview, persists per photo; export ignores it. */
    fun rotatePreview() {
        val name = _state.value.editName
        if (name.isEmpty()) return
        val next = (_state.value.rotation + QUARTER_TURN) % FULL_TURN
        _state.update { it.copy(rotation = next) }
        persisted = persisted.copy(rotations = persisted.rotations + (name to next))
        savePersistedAsync()
        L.d(TAG, "rotation $name -> $next")
    }

    fun setCompare(value: Boolean) = _state.update { it.copy(compare = value) }

    /** R1.6: the no-face comparison frame is only generated while this hold is active. */
    fun setHoldFace(active: Boolean) {
        _state.update { it.copy(holdFaceActive = active) }
        if (active) requestNoFace()
    }

    private fun requestNoFace() {
        noFaceJob?.cancel()
        val snapshot = _state.value
        val uriString = snapshot.photos.firstOrNull { it.name == snapshot.editName }?.uri ?: return
        val target = Uri.parse(uriString)
        val params = toneParams(snapshot)
        noFaceJob = scope.launch(io) {
            // A revoked picker uri must not take the process down (FR-001 degrade).
            // R1.8.3: only publish the FULL frame — swapping a 720px draft in and
            // out made the held "人脸" comparison flicker/streak on screen.
            runCatching {
                val full = imagePipeline.renderNoFaceCached(target, params, draft = false)
                _state.update { it.copy(noFaceBitmap = full.bitmap) }
            }.onFailure { L.w(TAG, "no-face render failed: ${it.message}") }
        }
    }

    /** FR-018: curve back to linear and all six params to zero (no LUT since R1.8). */
    fun resetToOriginal() {
        _state.update { current ->
            current.copy(
                compare = false,
                curveName = "线性",
                recipe = Recipe(curveName = "线性"),
            )
        }
        saveRecipe()
        schedulePreview()
    }

    fun setCurve(name: String) {
        _state.update { it.copy(curveName = name, recipe = it.recipe.copy(curveName = name)) }
        saveRecipe()
        schedulePreview()
    }

    fun setParam(name: String, value: Int) {
        _state.update { current ->
            current.copy(recipe = when (name) {
                PARAM_EXPOSURE -> current.recipe.copy(exposure = value)
                PARAM_CONTRAST -> current.recipe.copy(contrast = value)
                PARAM_SATURATION -> current.recipe.copy(saturation = value)
                PARAM_TEMPERATURE -> current.recipe.copy(temperature = value)
                PARAM_HIGHLIGHTS -> current.recipe.copy(highlights = value)
                PARAM_SHADOWS -> current.recipe.copy(shadows = value)
                else -> current.recipe
            })
        }
        saveRecipe()
        schedulePreview()
    }

    /** FR-008: "下一步" confirms the recipe snapshot before entering the batch page. */
    fun confirmRecipe() {
        _state.update { it.copy(batchView = "ready") }
        saveRecipe()
    }

    fun setBoost(value: Int) = updateSettings { it.copy(boost = value) }

    fun setSuffix(value: String) = updateSettings { it.copy(suffix = value) }

    fun setKeepFormat(value: Boolean) = updateSettings { it.copy(keepFormat = value) }

    fun setConcurrency(value: Int) = updateSettings { it.copy(concurrency = value) }

    fun setFileLogging(value: Boolean) = updateSettings { it.copy(fileLogging = value) }

    private fun updateSettings(transform: (Settings) -> Settings) {
        _state.update { current ->
            val settings = transform(current.settings)
            persisted = persisted.copy(settings = settings)
            current.copy(settings = settings)
        }
        savePersistedAsync()
        L.setFileLogging(context, scope, persisted.settings.fileLogging)
        schedulePreview()
    }

    /** FR-009: starts the real batch over the current gallery list; progress checkpoints. */
    fun startBatch() {
        batchJob?.cancel()
        // R1.6.1: release the 2048px preview cache and stale comparison frames before
        // full-resolution exports; the preview shown on P2 stays untouched.
        draftJob?.cancel()
        fullJob?.cancel()
        noFaceJob?.cancel()
        imagePipeline.clearCache()
        batchPaused.value = false
        _state.update { current ->
            current.copy(
                batchView = "running", logs = emptyList(),
                noFaceBitmap = null, batchPreview = null, holdFaceActive = false,
                previewLoading = false,
            )
        }
        batchJob = scope.launch(io) { runBatch() }
    }

    private suspend fun runBatch() {
        val initial = _state.value
        if (initial.photos.isEmpty()) return failBatch("图库为空，请先导入照片")
        val output = outputTreeUri?.let(::parseUri) ?: return failBatch("请先选择输出文件夹")
        val params = toneParams(initial)
        val total = initial.photos.size
        batchTotal = total
        for (photo in initial.photos) {
            currentCoroutineContext().ensureActive()
            while (batchPaused.value) {
                currentCoroutineContext().ensureActive()
                delay(PAUSE_POLL_MS)
            }
            if (photo.name in doneNames) continue
            exportOne(photo, output, params, total)
        }
        val success = doneNames.size
        val noFace = _state.value.thumbs.count { !it.hasFace }
        _state.update { current ->
            current.copy(
                batchView = "done", progress = total, progressText = "$total / $total",
                doneText = "成功 $success / $total 张 · 跳提亮 $noFace 张", resumable = false,
            )
        }
        L.i(TAG, "batch finished: $success / $total")
    }

    private suspend fun exportOne(photo: Photo, output: Uri, params: ToneParams, total: Int) {
        val uri = photo.uri?.let(::parseUri) ?: return
        try {
            // R1.8.7: the preview frame now arrives with the export result — no
            // separate decode/detect/render pass per photo any more.
            val result = imagePipeline.export(
                ExportRequest(
                    sourceUri = uri, outputTreeUri = output,
                    sourceName = photo.name, sourceMime = photo.mime,
                    params = params, boost = _state.value.settings.boost,
                    suffix = _state.value.settings.suffix, keepFormat = _state.value.settings.keepFormat,
                ),
            )
            _state.update { it.copy(batchPreview = result.preview) }
            doneNames += photo.name
            persisted = persisted.copy(batchDone = doneNames, batchTotal = total)
            preferences.save(persisted)
            addLog(photo.name, if (result.faceCount == 0) "无人脸 → 跳过提亮" else "已导出 · 提亮 ${result.faceCount} 张脸")
            _state.update { current ->
                current.copy(
                    progress = doneNames.size,
                    progressText = "${doneNames.size} / $total",
                    thumbs = current.thumbs + Thumb(photo.id, result.faceCount > 0,
                        if (result.faceCount > 0) "✓" else "—", "", photo.uri, photo.rotation),
                    resumable = doneNames.size < total,
                    doneCount = doneNames.size,
                )
            }
        } catch (e: SecurityException) {
            L.w(TAG, "export permission lost for ${photo.name}: ${e.message}")
            addLog(photo.name, "权限失效，请重新选择目录")
        } catch (e: IOException) {
            L.w(TAG, "export IO failed for ${photo.name}: ${e.message}")
            addLog(photo.name, "写入失败")
        } catch (e: IllegalStateException) {
            L.w(TAG, "export decode failed for ${photo.name}: ${e.message}", e)
            addLog(photo.name, "图片无法解码")
        }
    }

    private fun failBatch(message: String) {
        _state.update { it.copy(batchView = "ready", doneText = message) }
        L.w(TAG, message)
    }

    private fun addLog(name: String, detail: String) {
        val time = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.getDefault())
            .format(java.util.Date())
        val id = "l-${System.currentTimeMillis()}"
        _state.update { current ->
            current.copy(logs = current.logs + LogEntry(id, time, "$name $detail"))
        }
    }

    fun pauseBatch() {
        batchPaused.value = true
        _state.update { it.copy(batchView = "paused") }
    }

    fun resumeBatch() {
        batchPaused.value = false
        if (batchJob?.isActive != true) {
            batchJob = scope.launch(io) { runBatch() }
        }
        _state.update { it.copy(batchView = "running") }
    }

    fun stopBatch() {
        batchJob?.cancel()
        batchPaused.value = false
        _state.update { it.copy(batchView = "stopped", resumable = doneNames.isNotEmpty()) }
    }

    fun resetBatch() {
        resetCheckpointLocked(_state.value.photos)
    }

    fun isMock(): Boolean = mock

    /** Rotates a gallery/batch thumbnail to the editor orientation (EXIF angle). */
    fun rotateForDisplay(bitmap: Bitmap, degrees: Int): Bitmap =
        imagePipeline.rotateBitmap(bitmap, degrees)

    private fun parseUri(value: String): Uri = Uri.parse(value)

    private fun ImportedPhoto.toPhoto(): Photo = Photo(
        id = uri, name = name, uri = uri,
        mime = mime, artClass = "", rotation = rotation,
    )

    /**
     * R1.8.9: legacy imports may hold a bare numeric media id as the display
     * name (ColorOS picker bug). Re-resolve those through the source uri.
     */
    private fun repairedPhotos(photos: List<ImportedPhoto>): List<ImportedPhoto> = photos.map { photo ->
        val stem = photo.name.substringBeforeLast('.', photo.name)
        if (stem.isEmpty() || !stem.all(Char::isDigit)) return@map photo
        val realName = dataSource.displayNameFor(parseUri(photo.uri))
        if (realName == photo.name) {
            photo
        } else {
            L.i(TAG, "repaired legacy name ${photo.name} -> $realName")
            photo.copy(name = realName)
        }
    }

    private fun saveRecipe() {
        val recipe = _state.value.recipe
        persisted = persisted.copy(recipe = recipe)
        savePersistedAsync()
    }

    private fun savePersistedAsync() {
        val snapshot = persisted
        scope.launch(io) { preferences.save(snapshot) }
    }

    /**
     * R1.6: a 720px draft is throttled during the drag (not debounced away),
     * while the 2048px frame is debounced and settles after the gesture. Both
     * reuse cached source pixels and the cached face mask.
     */
    private fun schedulePreview() {
        fullJob?.cancel()
        noFaceJob?.cancel()
        _state.update { it.copy(previewLoading = true) }
        if (draftJob?.isActive != true) {
            draftJob = scope.launch(io) {
                delay(DRAFT_DEBOUNCE_MS)
                renderPreview(draft = true)
            }
        }
        fullJob = scope.launch(io) {
            delay(FULL_DEBOUNCE_MS)
            renderPreview(draft = false)
            if (_state.value.holdFaceActive) requestNoFace()
        }
    }

    private suspend fun renderPreview(draft: Boolean) {
        val snapshot = _state.value
        val uriString = snapshot.photos.firstOrNull { it.name == snapshot.editName }?.uri
        if (uriString == null) {
            _state.update { it.copy(previewLoading = false) }
            return
        }
        val target = Uri.parse(uriString)
        val params = toneParams(snapshot)
        val boost = snapshot.settings.boost
        val start = System.nanoTime()
        val result = runCatching {
            imagePipeline.renderCached(target, params, boost, draft)
        }.getOrElse { e ->
            // Revoked/deleted source: degrade to the placeholder instead of crashing.
            L.w(TAG, "preview render failed: ${e.message}")
            null
        } ?: run {
            _state.update { it.copy(previewLoading = false) }
            return
        }
        currentCoroutineContext().ensureActive()
        if (draft) {
            L.i(TAG, "preview draft ${elapsedMs(start)}ms edge=720")
            _state.update { it.copy(previewBitmap = result.bitmap, placeholderBitmap = null) }
        } else {
            val original = runCatching { imagePipeline.originalCached(target) }
                .getOrElse { e ->
                    L.w(TAG, "original decode failed: ${e.message}")
                    null
                }
            L.i(TAG, "preview full ${elapsedMs(start)}ms edge=2048 faces=${result.faceCount}")
            _state.update { current ->
                current.copy(
                    previewBitmap = result.bitmap, originalBitmap = original,
                    previewFaceCount = result.faceCount, previewLoading = false,
                )
            }
        }
    }

    private fun elapsedMs(start: Long): Long = (System.nanoTime() - start) / 1_000_000L

    private fun toneParams(state: AppState): ToneParams {
        val curve = when (state.curveName) {
            "线性" -> CurveType.LINEAR
            "提暗部" -> CurveType.LIFT
            else -> CurveType.S
        }
        val recipe = state.recipe
        return ToneParams(
            exposure = recipe.exposure, contrast = recipe.contrast, saturation = recipe.saturation,
            temperature = recipe.temperature, highlights = recipe.highlights, shadows = recipe.shadows,
            curve = curve,
        )
    }

    private companion object {
        const val BATCH_PREVIEW_EDGE = 1024
        const val NEIGHBOR_EDGE = 720
        const val WARM_UP_PHOTOS = 8
        const val DRAFT_DEBOUNCE_MS = 60L
        const val FULL_DEBOUNCE_MS = 220L
        const val QUARTER_TURN = 90
        const val FULL_TURN = 360
        const val PAUSE_POLL_MS = 100L
        const val PARAM_EXPOSURE = "exposure"
        const val PARAM_CONTRAST = "contrast"
        const val PARAM_SATURATION = "saturation"
        const val PARAM_TEMPERATURE = "temperature"
        const val PARAM_HIGHLIGHTS = "highlights"
        const val PARAM_SHADOWS = "shadows"
        const val TAG = "FaceLutRepository"
    }
}

private const val IMPORT_GRANT_FLAGS =
    android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION
