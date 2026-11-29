@file:Suppress("MagicNumber")

// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.engine

import android.graphics.Bitmap
import android.graphics.Matrix
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceContour
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/** Per-pixel lift weights and the number of detected faces; null means no face. */
data class FaceMask(val weights: FloatArray, val faceCount: Int)

/** Soft ellipse for one detected face, in the detection bitmap's coordinates. */
data class FaceEllipse(
    val centerX: Float,
    val centerY: Float,
    val radiusX: Float,
    val radiusY: Float,
) {
    /** Maps the ellipse from a downscaled detection frame into the export frame. */
    fun scaled(scaleX: Float, scaleY: Float): FaceEllipse = FaceEllipse(
        centerX * scaleX,
        centerY * scaleY,
        radiusX * scaleX,
        radiusY * scaleY,
    )

    /**
     * Maps an ellipse detected in the EXIF-corrected frame back into the source
     * pixel frame. ML Kit only recognises upright faces, so rotated source frames
     * are detected upright and their geometry is rotated back afterwards.
     */
    fun unrotate(rotationCw: Int, uprightWidth: Int, uprightHeight: Int): FaceEllipse = when (rotationCw) {
        ROTATE_90 -> FaceEllipse(centerY, uprightWidth - centerX, radiusY, radiusX)
        ROTATE_180 -> FaceEllipse(uprightWidth - centerX, uprightHeight - centerY, radiusX, radiusY)
        ROTATE_270 -> FaceEllipse(uprightHeight - centerY, centerX, radiusY, radiusX)
        else -> this
    }
}

/** ML Kit result: ellipse geometry plus the raw number of detected faces. */
data class FaceScan(val ellipses: List<FaceEllipse>, val count: Int)

/**
 * Bundled ML Kit face detector. No Google Play Services required, so it also
 * works on CN ROM devices. Returns a soft elliptical mask per detected face.
 */
@Suppress("TooManyFunctions")
class FaceMaskDetector(
    private val io: CoroutineDispatcher,
) {
    /** Standard detector: 5% minimum face, tuned for common portrait framing. */
    private val detector: FaceDetector = buildDetector(MIN_FACE_RATIO)

    /**
     * Sensitive detector: 2% minimum face, used by the robustness sweep when
     * the standard one cannot see the faces in a photo.
     */
    private val detectorSensitive: FaceDetector = buildDetector(MIN_FACE_RATIO_SENSITIVE)

    private fun buildDetector(minFaceRatio: Float): FaceDetector = FaceDetection.getClient(
        FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
            .setContourMode(FaceDetectorOptions.CONTOUR_MODE_ALL)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
            .setMinFaceSize(minFaceRatio)
            .build(),
    )

    /** Detects faces in [bitmap]; the returned geometry lives in that bitmap's coordinates. */
    suspend fun detectFaces(bitmap: Bitmap): FaceScan = detectWith(detector, bitmap)

    /** Detects faces with the 2% minimum-face detector (robustness sweep tier 2+). */
    suspend fun detectFacesSensitive(bitmap: Bitmap): FaceScan = detectWith(detectorSensitive, bitmap)

    private suspend fun detectWith(detector: FaceDetector, bitmap: Bitmap): FaceScan = withContext(io) {
        val faces = Tasks.await(detector.process(InputImage.fromBitmap(bitmap, ROTATION_ZERO)))
        val ellipses = faces.mapNotNull { face ->
            val points = face.getContour(FaceContour.FACE)?.points.orEmpty()
            if (points.isEmpty()) {
                val box = face.boundingBox
                FaceEllipse(box.centerX().toFloat(), box.centerY().toFloat(),
                    box.width() * BOX_WIDTH_RATIO, box.height() * BOX_HEIGHT_RATIO)
            } else {
                val minX = points.minOf { it.x }
                val maxX = points.maxOf { it.x }
                val minY = points.minOf { it.y }
                val maxY = points.maxOf { it.y }
                FaceEllipse((minX + maxX) / TWO, (minY + maxY) / TWO,
                    (maxX - minX) / TWO * CONTOUR_WIDTH_RATIO,
                    (maxY - minY) / TWO * CONTOUR_HEIGHT_RATIO)
            }
        }
        FaceScan(ellipses, faces.size)
    }

    /**
     * Detects faces in an EXIF-corrected copy of [bitmap] and maps the geometry
     * back into [bitmap]'s own coordinate system.
     */
    suspend fun detectFacesAligned(bitmap: Bitmap, rotationCw: Int): FaceScan =
        detectFacesAlignedWith(detector, bitmap, rotationCw)

    /** Sensitive variant of [detectFacesAligned] for the robustness sweep. */
    suspend fun detectFacesAlignedSensitive(bitmap: Bitmap, rotationCw: Int): FaceScan =
        detectFacesAlignedWith(detectorSensitive, bitmap, rotationCw)

    private suspend fun detectFacesAlignedWith(
        detector: FaceDetector, bitmap: Bitmap, rotationCw: Int,
    ): FaceScan = withContext(io) {
        val upright = if (rotationCw == 0) bitmap else rotateUpright(bitmap, rotationCw)
        val scan = detectWith(detector, upright)
        val ellipses = if (rotationCw == 0) {
            scan.ellipses
        } else {
            scan.ellipses.map { it.unrotate(rotationCw, upright.width, upright.height) }
        }
        if (upright !== bitmap) upright.recycle()
        FaceScan(ellipses, scan.count)
    }

    /** Detects aligned faces and rasterises a mask in [bitmap]'s coordinate system. */
    suspend fun detectAligned(bitmap: Bitmap, rotationCw: Int): FaceMask? =
        detectAlignedWith(detector, bitmap, rotationCw)

    /** Sensitive variant of [detectAligned] for the robustness sweep. */
    suspend fun detectAlignedSensitive(bitmap: Bitmap, rotationCw: Int): FaceMask? =
        detectAlignedWith(detectorSensitive, bitmap, rotationCw)

    private suspend fun detectAlignedWith(
        detector: FaceDetector, bitmap: Bitmap, rotationCw: Int,
    ): FaceMask? = withContext(io) {
        val scan = detectFacesAlignedWith(detector, bitmap, rotationCw)
        if (scan.ellipses.isEmpty()) return@withContext null
        FaceMask(rasterizeFaceMask(scan.ellipses, bitmap.width, 0, bitmap.height), scan.count)
    }

    /** Releases the native detectors; call when the owning scope is closed. */
    fun close() {
        detector.close()
        detectorSensitive.close()
    }

    private fun rotateUpright(bitmap: Bitmap, rotationCw: Int): Bitmap {
        val matrix = Matrix().apply { postRotate(rotationCw.toFloat()) }
        return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, false)
    }

    private companion object {
        const val ROTATION_ZERO = 0
        const val BOX_WIDTH_RATIO = 0.62f
        const val BOX_HEIGHT_RATIO = 0.72f
        const val MIN_FACE_RATIO = 0.05f
        const val MIN_FACE_RATIO_SENSITIVE = 0.02f
        const val CONTOUR_WIDTH_RATIO = 1.1f
        const val CONTOUR_HEIGHT_RATIO = 1.2f
    }
}

/**
 * Rasterises [ellipses] into soft weights for [rows] scanlines starting at [startY].
 * Export calls this per tile so a full-resolution FloatArray is never allocated.
 */
@Suppress("NestedBlockDepth")
fun rasterizeFaceMask(
    ellipses: List<FaceEllipse>, width: Int, startY: Int, rows: Int,
): FloatArray {
    val weights = FloatArray(width * rows)
    for (row in 0 until rows) {
        val y = startY + row
        for (x in 0 until width) {
            var best = 0f
            ellipses.forEach { ellipse ->
                val dx = (x - ellipse.centerX) / ellipse.radiusX
                val dy = (y - ellipse.centerY) / ellipse.radiusY
                val distance = kotlin.math.sqrt(dx * dx + dy * dy)
                // Radial falloff keeps the centre strong while feathering the rim,
                // so the lift follows facial volume instead of painting a flat disc.
                val radial = ONE - RADIAL_FALLOFF * distance.coerceIn(0f, 1f)
                val weight = (ONE - smoothstep(distance, SOFT_EDGE_START, SOFT_EDGE_END)) * radial
                if (weight > best) best = weight
            }
            weights[row * width + x] = best.coerceIn(0f, 1f)
        }
    }
    return weights
}

private fun smoothstep(value: Float, start: Float, end: Float): Float {
    val ratio = ((value - start) / (end - start)).coerceIn(0f, 1f)
    return ratio * ratio * (THREE - TWO * ratio)
}

private const val ONE = 1f
private const val TWO = 2f
private const val THREE = 3f
private const val ROTATE_90 = 90
private const val ROTATE_180 = 180
private const val ROTATE_270 = 270
private const val SOFT_EDGE_START = 0.45f
private const val SOFT_EDGE_END = 1.25f
private const val RADIAL_FALLOFF = 0.25f
