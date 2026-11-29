@file:Suppress("MagicNumber", "TooManyFunctions", "ReturnCount", "LongParameterList")

// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.data

import android.annotation.SuppressLint
import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.facelut.studio.core.engine.FaceMaskDetector
import com.facelut.studio.core.engine.FaceScan
import com.facelut.studio.core.engine.ToneParams
import com.facelut.studio.core.engine.TonePipeline
import com.facelut.studio.core.engine.rasterizeFaceMask
import com.facelut.studio.core.log.L
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class RenderResult(val bitmap: Bitmap, val faceCount: Int)

/** All parameters of one export, grouped to keep the suspend signature short. */
@Suppress("LongParameterList")
data class ExportRequest(
    val sourceUri: Uri,
    val outputTreeUri: Uri,
    val sourceName: String,
    val sourceMime: String,
    val params: ToneParams,
    val boost: Int,
    val suffix: String,
    val keepFormat: Boolean,
)

data class ExportResult(val name: String, val faceCount: Int, val preview: Bitmap? = null)

/**
 * Bitmap decode -> tone pipeline -> face lift -> SAF export.
 * Preview uses a downscaled decode; export always decodes at full resolution.
 * R1.6: the edited photo's source pixels and face mask are cached once, and
 * slider drags render from a 720px draft before settling on the 2048px frame.
 */
@Suppress("TooManyFunctions")
class ImagePipeline(
    private val resolver: ContentResolver,
    private val dataSource: DocumentTreeDataSource,
    private val faceDetector: FaceMaskDetector,
    private val io: CoroutineDispatcher,
) {
    private val cacheLock = Any()
    private var draftCache: DraftCache? = null
    private var fullCache: FullCache? = null

    /** R1.8.8 GPU export path (API 33+); null on older devices. */
    private val gpuRenderer: com.facelut.studio.core.engine.GpuToneRenderer? by lazy {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            com.facelut.studio.core.engine.GpuToneRenderer()
        } else {
            null
        }
    }

    /** Two parallel thumbnail decodes max (provider stalls beyond that). */
    private val thumbGate = java.util.concurrent.Semaphore(2)

    /** Auto-rotation learned during preview; lets export skip the sweep. */
    private val directionByUri = java.util.concurrent.ConcurrentHashMap<String, Int>()

    private data class DraftCache(
        val bitmap: Bitmap,
        val buffer: SourceBuffer,
        val mask: FloatArray?,
        val faceCount: Int,
        val rotation: Int,
    )

    private data class FullCache(
        val bitmap: Bitmap,
        val buffer: SourceBuffer,
        val mask: FloatArray?,
        val faceCount: Int,
    )

    /** R1.8.3: renders from the split caches; the 720px draft never waits on the
     *  2048px decode, so the first preview lands in about a second. */
    suspend fun renderCached(uri: Uri, params: ToneParams, boost: Int, draft: Boolean): RenderResult =
        withContext(io) {
            if (draft) {
                val cached = ensureDraft(uri)
                val mask = if (boost > 0) cached.mask else null
                renderBuffer(cached.buffer, params, boost, mask, cached.faceCount)
            } else {
                val cached = ensureFull(uri)
                val mask = if (boost > 0) cached.mask else null
                renderBuffer(cached.buffer, params, boost, mask, cached.faceCount)
            }
        }

    /** R1.6: no-face comparison frame, generated only while the "人脸" button is held. */
    suspend fun renderNoFaceCached(uri: Uri, params: ToneParams, draft: Boolean): RenderResult =
        withContext(io) {
            if (draft) {
                val cached = ensureDraft(uri)
                renderBuffer(cached.buffer, params, 0, null, cached.faceCount)
            } else {
                val cached = ensureFull(uri)
                renderBuffer(cached.buffer, params, 0, null, cached.faceCount)
            }
        }

    /** R1.6: untouched source bitmap reused for the long-press original view. */
    suspend fun originalCached(uri: Uri): Bitmap = withContext(io) {
        ensureFull(uri).bitmap
    }

    /**
     * R1.8.7 gallery thumbnail: decoded through the SAME path as the editor
     * (EXIF baked), so the gallery orientation always matches the edit screen
     * and the system album, regardless of what the ROM's loadThumbnail() does.
     * Serialised through 2 permits: the provider stalls under many parallel
     * openInputStream() calls.
     */
    suspend fun decodeThumbnail(uri: Uri, maxLongEdge: Int = THUMB_EDGE): Bitmap = withContext(io) {
        thumbGate.acquire()
        try {
            decode(uri, maxLongEdge)
        } finally {
            thumbGate.release()
        }
    }

    /**
     * Clockwise EXIF rotation for a photo, read cheaply (header only). Stored at
     * import time so gallery thumbnails can match the editor's orientation even
     * on ROMs whose loadThumbnail() ignores the EXIF tag.
     */
    @Suppress("TooGenericExceptionCaught")
    suspend fun exifRotation(uri: Uri): Int = withContext(io) {
        // A picker uri can be unreadable at the moment the picker returns
        // (ENOENT) - a missing angle degrades to 0, never crashes the import.
        runCatching { readExifRotation(uri) }.getOrDefault(ROTATION_ZERO)
    }

    /**
     * Warms the ContentProvider so the first real decode does not stall: on
     * ColorOS the first photopicker openInputStream() after a process start can
     * hang for minutes while the provider initialises.
     */
    suspend fun warmUpProvider(uri: Uri): Boolean = withContext(io) {
        runCatching {
            decode(uri, WARM_UP_EDGE).recycle()
            true
        }.getOrElse { e ->
            L.w(TAG, "warm-up skipped: ${e.message}")
            false
        }
    }

    /** Rotates a decoded bitmap clockwise; returns a new bitmap (caller owns both). */
    fun rotateBitmap(bitmap: Bitmap, degrees: Int): Bitmap {
        if (degrees == ROTATION_ZERO) return bitmap
        val matrix = Matrix().apply { postRotate(degrees.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /** Drops the per-photo caches when the edited photo changes. Bitmaps are left to GC. */
    fun clearCache() {
        synchronized(cacheLock) {
            draftCache = null
            fullCache = null
        }
    }

    /**
     * R1.8.3 two-stage caches: the 720px draft decodes and detects on its own
     * cheap frame (about a second), the 2048px full frame fills in afterwards.
     */
    @Suppress("ReturnCount")
    /**
     * R1.8.3 draft stage: 720px decode + robustness sweep (tiered detection),
     * publishing the upright frame with a tier-matched mask in about a second.
     */
    private suspend fun ensureDraft(uri: Uri): DraftCache {
        synchronized(cacheLock) { draftCache?.let { return it } }
        val base = decode(uri, PREVIEW_DRAFT_EDGE)
        var mask = faceDetector.detectAligned(base, ROTATION_ZERO)
        var applied = ROTATION_ZERO
        if (mask == null) {
            // Standard 0 deg found nothing: run the robustness sweep over the
            // remaining rotations, then rebuild the draft upright with a
            // tier-matched mask so the geometry matches the published frame.
            val swept = robustSweep(base)
            if (swept != null) {
                applied = swept.first
                val tierDetector = if (swept.second >= 2) {
                    faceDetector::detectAlignedSensitive
                } else {
                    faceDetector::detectAligned
                }
                val uprightDraft = rotateKeep(base, applied)
                base.recycle()
                mask = tierDetector(uprightDraft, ROTATION_ZERO)
                val built = DraftCache(
                    bitmap = uprightDraft,
                    buffer = toBuffer(uprightDraft),
                    mask = mask?.weights,
                    faceCount = mask?.faceCount ?: 0,
                    rotation = applied,
                )
                directionByUri[uri.toString()] = applied
                synchronized(cacheLock) {
                    draftCache?.let { return it }
                    draftCache = built
                }
                return built
            }
            L.i(TAG, "robust sweep found no face for $uri")
        }
        directionByUri[uri.toString()] = ROTATION_ZERO
        val built = DraftCache(
            bitmap = base,
            buffer = toBuffer(base),
            mask = mask?.weights,
            faceCount = mask?.faceCount ?: 0,
            rotation = ROTATION_ZERO,
        )
        synchronized(cacheLock) {
            draftCache?.let { return it }
            draftCache = built
        }
        return built
    }

    private suspend fun ensureFull(uri: Uri): FullCache {
        synchronized(cacheLock) { fullCache?.let { return it } }
        val known = directionByUri[uri.toString()]
        val big = decode(uri, PREVIEW_FULL_EDGE)
        val upright = if (known != null && known != ROTATION_ZERO) {
            rotateKeep(big, known).also { big.recycle() }
        } else {
            big
        }
        val mask = faceDetector.detectAligned(upright, ROTATION_ZERO)
        val built = FullCache(
            bitmap = upright,
            buffer = toBuffer(upright),
            mask = mask?.weights,
            faceCount = mask?.faceCount ?: 0,
        )
        synchronized(cacheLock) { fullCache = built }
        return built
    }

    /** Rotation without recycling the source, for the multi-orientation sweep. */
    private fun rotateKeep(bitmap: Bitmap, degrees: Int): Bitmap =
        rotateBitmap(bitmap, degrees)

    /** Rotation plus upscale (tier 3 of the robustness sweep). */
    private fun rotateScaleKeep(bitmap: Bitmap, degrees: Int, scale: Float): Bitmap {
        val matrix = Matrix().apply {
            postRotate(degrees.toFloat())
            postScale(scale, scale)
        }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
    }

    /**
     * FR robustness sweep, three tiers so hard photos (sideways storage, tiny
     * faces, low-head poses) still get a mask: 1. standard detector over
     * 0/90/270/180; 2. sensitive detector (2% min face) over the same; 3.
     * sensitive detector over 1.5x-upscaled frames. Returns the winning
     * rotation and tier, or null when nothing is found.
     */
    private suspend fun robustSweep(base: Bitmap): Pair<Int, Int>? {
        val rotations = intArrayOf(ROTATION_90, ROTATION_270, ROTATION_180)
        // Tier 1: standard detector over all rotations.
        for (r in rotations) {
            val cand = if (r == ROTATION_ZERO) base else rotateKeep(base, r)
            val mask = faceDetector.detectAligned(cand, ROTATION_ZERO)
            if (cand !== base) cand.recycle()
            if (mask != null) return Pair(r, 1)
        }
        // Tier 2: sensitive detector over all rotations.
        for (r in rotations) {
            val cand = if (r == ROTATION_ZERO) base else rotateKeep(base, r)
            val mask = faceDetector.detectAlignedSensitive(cand, ROTATION_ZERO)
            if (cand !== base) cand.recycle()
            if (mask != null) return Pair(r, 2)
        }
        // Tier 3: sensitive detector over 1.5x upscaled frames.
        for (r in rotations) {
            val rotated = if (r == ROTATION_ZERO) base else rotateKeep(base, r)
            val cand = rotateScaleKeep(rotated, 0, UPSCALE_FACTOR)
            if (rotated !== base) rotated.recycle()
            val mask = faceDetector.detectAlignedSensitive(cand, ROTATION_ZERO)
            cand.recycle()
            if (mask != null) return Pair(r, 3)
        }
        return null
    }

    private fun toBuffer(bitmap: Bitmap): SourceBuffer {
        val pixels = IntArray(bitmap.width * bitmap.height)
        bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return SourceBuffer(bitmap.width, bitmap.height, pixels)
    }

    private fun renderBuffer(
        source: SourceBuffer, params: ToneParams, boost: Int, mask: FloatArray?, faceCount: Int,
    ): RenderResult {
        val output = IntArray(source.pixels.size)
        TonePipeline(params.copy(faceBoost = boost)).process(source.pixels, output, mask)
        val bitmap = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(output, 0, source.width, 0, 0, source.width, source.height)
        return RenderResult(bitmap, faceCount)
    }

    private data class SourceBuffer(val width: Int, val height: Int, val pixels: IntArray)

    /** Decodes a downscaled unprocessed bitmap for the long-press original view. */
    suspend fun decodePreview(uri: Uri, maxLongEdge: Int): Bitmap = withContext(io) {
        decode(uri, maxLongEdge)
    }

    /** Renders a low-resolution preview (long edge capped) for the edit screen. */
    suspend fun render(uri: Uri, params: ToneParams, boost: Int, maxLongEdge: Int): RenderResult = withContext(io) {
        val source = decode(uri, maxLongEdge)
        val result = process(source, params, boost)
        source.recycle()
        result
    }

    /** GPU tone pass; null means "not available or failed, use the CPU path".
     * Guarded by [gpuRenderer], which is null below API 33. */
    @SuppressLint("NewApi")
    private fun renderOnGpu(
        source: Bitmap, params: ToneParams, scan: ExportScan,
    ): Bitmap? {
        val gpu = gpuRenderer ?: return null
        return runCatching {
            val scaleX = source.width.toFloat() / scan.frameWidth
            val scaleY = source.height.toFloat() / scan.frameHeight
            val flat = FloatArray(scan.scan.ellipses.size * 4)
            scan.scan.ellipses.forEachIndexed { index, ellipse ->
                flat[index * 4] = ellipse.centerX * scaleX
                flat[index * 4 + 1] = ellipse.centerY * scaleY
                flat[index * 4 + 2] = ellipse.radiusX * scaleX
                flat[index * 4 + 3] = ellipse.radiusY * scaleY
            }
            val curve = com.facelut.studio.core.engine.TonePipeline.buildCurve(params.curve)
            gpu.render(source, params, curve, flat, scan.scan.count)
        }.getOrElse { e ->
            L.w(TAG, "GPU export failed, falling back to CPU: ${e.message}")
            null
        }
    }

    /** Applies the recipe at full resolution and writes a new SAF document. */
    suspend fun export(request: ExportRequest): ExportResult = withContext(io) {
        val exportStart = System.currentTimeMillis()
        val decoded = decode(request.sourceUri, null)
        L.i(TAG, "export ${request.sourceName} decode ${System.currentTimeMillis() - exportStart}ms")
        // BitmapFactory may return an immutable bitmap, which setPixels() rejects.
        var source = if (decoded.isMutable) {
            decoded
        } else {
            val writable = requireNotNull(decoded.copy(Bitmap.Config.ARGB_8888, true)) {
                "cannot create writable bitmap: ${request.sourceName}"
            }
            decoded.recycle()
            writable
        }
        // Sideways-stored photos need the same auto-rotation as the preview path,
        // otherwise faces are missed and the mask would not line up.
        val scan = detectExportScan(request.sourceUri, request.boost, request.sourceName)
        if (scan.autoRotation != ROTATION_ZERO) {
            val upright = rotateKeep(source, scan.autoRotation)
            source.recycle()
            source = if (upright.isMutable) {
                upright
            } else {
                requireNotNull(
                    upright.copy(Bitmap.Config.ARGB_8888, true),
                ) { "cannot create writable bitmap: ${request.sourceName}" }
            }
        }
        val tileStart = System.currentTimeMillis()
        // R1.8.8: GPU first (API 33+), CPU tiles as the fallback.
        val processed = renderOnGpu(source, request.params, scan)
        var faceCount: Int
        if (processed != null) {
            L.i(TAG, "export ${request.sourceName} gpu ${System.currentTimeMillis() - tileStart}ms")
            faceCount = scan.scan.count
            source.recycle()
            source = processed
        } else {
            faceCount = processInPlace(source, request.params, request.boost, scan)
            L.i(TAG, "export ${request.sourceName} tile ${System.currentTimeMillis() - tileStart}ms")
        }
        val (mime, format) = targetFormat(request.sourceMime, request.keepFormat)
        val name = outputName(request.sourceName, request.suffix, mime)
        val compressStart = System.currentTimeMillis()
        val documentUri = dataSource.createDocument(request.outputTreeUri, name, mime)
        dataSource.openOutput(documentUri).use { stream ->
            require(source.compress(format, JPEG_QUALITY, stream)) { "compress failed: $name" }
        }
        L.i(TAG, "export ${request.sourceName} write ${System.currentTimeMillis() - compressStart}ms total " +
            "${System.currentTimeMillis() - exportStart}ms")
        // R1.8.7: the live preview comes straight from the processed frame — the
        // old separate render() pass (decode + detect + pipeline) cost 2-3s per
        // photo for exactly the same pixels.
        val scale = BATCH_PREVIEW_EDGE.toFloat() / maxOf(source.width, source.height)
        val preview = Bitmap.createScaledBitmap(
            source,
            (source.width * scale).toInt().coerceAtLeast(1),
            (source.height * scale).toInt().coerceAtLeast(1),
            true,
        )
        source.recycle()
        ExportResult(name, faceCount, preview)
    }

    /** Face scan on a 1536px frame, trying the other orientations when 0° finds none. */
    @Suppress("ReturnCount")
    private suspend fun detectExportScan(uri: Uri, boost: Int, name: String): ExportScan {
        if (boost <= 0) return ExportScan(FaceScan(emptyList(), 0), ROTATION_ZERO, ONE, ONE)
        // The preview stage already learned the orientation for this photo.
        val known = directionByUri[uri.toString()]
        if (known != null) {
            val base = decode(uri, FACE_DETECT_EDGE)
            val small = if (known != ROTATION_ZERO) rotateKeep(base, known) else base
            val detected = faceDetector.detectFacesAligned(small, ROTATION_ZERO)
            val frameW = small.width
            val frameH = small.height
            small.recycle()
            L.i(TAG, "export detect $name rotation=$known(known) faces=${detected.count}")
            return ExportScan(detected, known, frameW, frameH)
        }
        val small0 = decode(uri, FACE_DETECT_EDGE)
        val detected0 = faceDetector.detectFacesAligned(small0, ROTATION_ZERO)
        if (detected0.count > 0) {
            L.i(TAG, "export detect $name frame=${small0.width}x${small0.height} faces=${detected0.count}")
            val frameW = small0.width
            val frameH = small0.height
            small0.recycle()
            return ExportScan(detected0, ROTATION_ZERO, frameW, frameH)
        }
        var small = small0
        var detected = detected0
        var applied = ROTATION_ZERO
        for (candidateRotation in intArrayOf(ROTATION_90, ROTATION_270, ROTATION_180)) {
            val candidate = rotateKeep(small, candidateRotation)
            val found = faceDetector.detectFacesAligned(candidate, ROTATION_ZERO)
            if (small !== candidate) small.recycle()
            small = candidate
            if (found.count > 0) {
                detected = found
                applied = candidateRotation
                break
            }
        }
        L.i(TAG, "export detect $name rotation=$applied " +
            "frame=${small.width}x${small.height} faces=${detected.count}")
        val frameW = small.width
        val frameH = small.height
        small.recycle()
        directionByUri[uri.toString()] = applied
        return ExportScan(detected, applied, frameW, frameH)
    }

    private data class ExportScan(
        val scan: FaceScan,
        val autoRotation: Int,
        val frameWidth: Int,
        val frameHeight: Int,
    )

    /**
     * R1.6.1: applies the recipe in place, one tile at a time. Faces are detected
     * on a downscaled frame and their ellipses scaled up, so export never holds
     * several full-resolution pixel/mask arrays at once (the batch OOM root cause).
     */
    @Suppress("LongMethod")
    private suspend fun processInPlace(
        bitmap: Bitmap, params: ToneParams, boost: Int, exportScan: ExportScan,
    ): Int {
        val scan = if (boost > 0) {
            val scaleX = bitmap.width.toFloat() / exportScan.frameWidth
            val scaleY = bitmap.height.toFloat() / exportScan.frameHeight
            FaceScan(exportScan.scan.ellipses.map { it.scaled(scaleX, scaleY) }, exportScan.scan.count)
        } else {
            FaceScan(emptyList(), 0)
        }
        val pipeline = TonePipeline(params.copy(faceBoost = boost))
        val width = bitmap.width
        val height = bitmap.height
        // R1.8.3: parallel row bands. Bitmap getPixels/setPixels serialises on an
        // internal lock, so workers must NOT touch the bitmap — bands are read
        // into arrays first, processed as pure CPU work in parallel, then the
        // finished bands are written back in one pass.
        val workers = minOf(MAX_EXPORT_WORKERS, height / EXPORT_TILE_ROWS).coerceAtLeast(1)
        if (workers == 1) {
            var y = 0
            while (y < height) {
                val rows = minOf(EXPORT_TILE_ROWS, height - y)
                val tile = IntArray(width * rows)
                bitmap.getPixels(tile, 0, width, 0, y, width, rows)
                val output = IntArray(tile.size)
                val mask = if (scan.ellipses.isEmpty()) {
                    null
                } else {
                    rasterizeFaceMask(scan.ellipses, width, y, rows)
                }
                pipeline.process(tile, output, mask)
                bitmap.setPixels(output, 0, width, 0, y, width, rows)
                y += rows
            }
            return scan.count
        }
        val bandRows = (height + workers - 1) / workers
        data class Band(val startY: Int, val rows: Int, val pixels: IntArray)
        val bands = (0 until workers).mapNotNull { w ->
            val startY = w * bandRows
            val rows = minOf(bandRows, height - startY)
            if (rows <= 0) {
                null
            } else {
                val pixels = IntArray(width * rows)
                bitmap.getPixels(pixels, 0, width, 0, startY, width, rows)
                Band(startY, rows, pixels)
            }
        }
        val scope = CoroutineScope(io)
        bands.map { band ->
            scope.launch {
                var y = band.startY
                var offset = 0
                while (offset < band.pixels.size) {
                    val rows = minOf(EXPORT_TILE_ROWS, band.rows - (y - band.startY))
                    val tile = IntArray(width * rows)
                    System.arraycopy(band.pixels, offset, tile, 0, tile.size)
                    val output = IntArray(tile.size)
                    val mask = if (scan.ellipses.isEmpty()) {
                        null
                    } else {
                        rasterizeFaceMask(scan.ellipses, width, y, rows)
                    }
                    pipeline.process(tile, output, mask)
                    System.arraycopy(output, 0, band.pixels, offset, output.size)
                    y += rows
                    offset += tile.size
                }
            }
        }.forEach { it.join() }
        bands.forEach { band ->
            bitmap.setPixels(band.pixels, 0, width, 0, band.startY, width, band.rows)
        }
        return scan.count
    }

    private suspend fun process(source: Bitmap, params: ToneParams, boost: Int): RenderResult {
        val pixels = IntArray(source.width * source.height)
        source.getPixels(pixels, 0, source.width, 0, 0, source.width, source.height)
        val faceMask = if (boost > 0) faceDetector.detectAligned(source, ROTATION_ZERO) else null
        val output = IntArray(pixels.size)
        TonePipeline(params.copy(faceBoost = boost)).process(pixels, output, faceMask?.weights)
        val bitmap = Bitmap.createBitmap(source.width, source.height, Bitmap.Config.ARGB_8888)
        bitmap.setPixels(output, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)
        return RenderResult(bitmap, faceMask?.faceCount ?: 0)
    }

    /**
     * Decodes (optionally downscaled) and bakes the EXIF rotation into the pixels.
     * Every later stage — preview, face mask, batch preview, export — therefore
     * works on upright frames and the exported pixels are upright by themselves.
     */
    private fun decode(uri: Uri, maxLongEdge: Int?): Bitmap {
        val rotation = readExifRotation(uri)
        val options = BitmapFactory.Options().apply {
            inPreferredConfig = Bitmap.Config.ARGB_8888
            inMutable = true
        }
        if (maxLongEdge != null) {
            options.inJustDecodeBounds = true
            requireNotNull(resolver.openInputStream(uri)).use { BitmapFactory.decodeStream(it, null, options) }
            options.inSampleSize = sampleSize(options.outWidth, options.outHeight, maxLongEdge)
            options.inJustDecodeBounds = false
        }
        val stream = requireNotNull(resolver.openInputStream(uri)) { "cannot open image: $uri" }
        val decoded = requireNotNull(stream.use { BitmapFactory.decodeStream(it, null, options) }) {
            "cannot decode image: $uri"
        }
        return if (rotation == ROTATION_ZERO) decoded else rotate(decoded, rotation)
    }

    private fun rotate(bitmap: Bitmap, degrees: Int): Bitmap {
        val upright = rotateBitmap(bitmap, degrees)
        if (upright != bitmap) bitmap.recycle()
        return upright
    }

    /** Clockwise degrees needed to make the stored pixels upright (EXIF orientation). */
    private fun readExifRotation(uri: Uri): Int {
        val stream = resolver.openInputStream(uri) ?: return ROTATION_ZERO
        return stream.use { input ->
            val orientation = ExifInterface(input).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL,
            )
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> ROTATION_90
                ExifInterface.ORIENTATION_ROTATE_180 -> ROTATION_180
                ExifInterface.ORIENTATION_ROTATE_270 -> ROTATION_270
                else -> ROTATION_ZERO
            }
        }
    }

    private fun sampleSize(width: Int, height: Int, maxLongEdge: Int): Int =
        maxOf(ONE, maxOf(width, height) / maxLongEdge)

    private fun targetFormat(sourceMime: String, keepFormat: Boolean): Pair<String, Bitmap.CompressFormat> =
        if (!keepFormat || sourceMime !in SUPPORTED_MIME) {
            MIME_PNG to Bitmap.CompressFormat.PNG
        } else {
            sourceMime to FORMAT_BY_MIME.getValue(sourceMime)
        }

    private fun outputName(sourceName: String, suffix: String, mime: String): String {
        val dot = sourceName.lastIndexOf(DOT)
        val base = if (dot > 0) sourceName.substring(0, dot) else sourceName
        val extension = when (mime) {
            MIME_JPEG -> "jpg"
            MIME_WEBP -> "webp"
            else -> "png"
        }
        return "$base$suffix.$extension"
    }

    private companion object {
        const val ONE = 1
        const val PREVIEW_FULL_EDGE = 2048
        const val PREVIEW_DRAFT_EDGE = 720
        const val FACE_DETECT_EDGE = 1536
        const val EXPORT_TILE_ROWS = 128
        const val MAX_EXPORT_WORKERS = 6
        const val WARM_UP_EDGE = 128
        const val THUMB_EDGE = 512
        const val BATCH_PREVIEW_EDGE = 1024
        const val UPSCALE_FACTOR = 1.5f
        const val DOT = '.'
        const val TAG = "ImagePipeline"
        const val ROTATION_ZERO = 0
        const val ROTATION_90 = 90
        const val ROTATION_180 = 180
        const val ROTATION_270 = 270
        const val JPEG_QUALITY = 92
        const val MIME_JPEG = "image/jpeg"
        const val MIME_PNG = "image/png"
        const val MIME_WEBP = "image/webp"
        val SUPPORTED_MIME = setOf(MIME_JPEG, MIME_PNG, MIME_WEBP)
        val FORMAT_BY_MIME = mapOf(
            MIME_JPEG to Bitmap.CompressFormat.JPEG,
            MIME_PNG to Bitmap.CompressFormat.PNG,
            MIME_WEBP to Bitmap.CompressFormat.WEBP,
        )
    }
}
