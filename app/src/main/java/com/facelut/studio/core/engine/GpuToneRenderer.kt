@file:Suppress("MagicNumber", "TooManyFunctions", "LongMethod")

// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.engine

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.HardwareRenderer
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.hardware.HardwareBuffer
import android.media.Image
import android.media.ImageReader
import android.os.Build
import androidx.annotation.RequiresApi

/**
 * R1.8.8 GPU export path: the whole tone chain (exposure, temperature,
 * contrast, saturation, shadows/highlights, curve LUT, face lift) runs as one
 * AGSL fragment shader, so the 48MP pixel stage moves off the CPU entirely —
 * thermal throttling no longer slows a batch down. Numeric constants mirror
 * [TonePipeline] and [rasterizeFaceMask] one-to-one; the CPU path stays as the
 * pre-API-33 fallback.
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
class GpuToneRenderer {

    private val shader = RuntimeShader(AGSL_SOURCE)
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { this.shader = this@GpuToneRenderer.shader }
    private var curveBitmap: Bitmap? = null

    /**
     * Renders [source] through the tone shader and returns a new software
     * bitmap. [faceEllipses] is a flat cx,cy,rx,ry list in output-pixel coords.
     */
    fun render(
        source: Bitmap,
        params: ToneParams,
        curveTable: FloatArray,
        faceEllipses: FloatArray,
        faceCount: Int,
    ): Bitmap {
        val width = source.width
        val height = source.height
        uploadCurve(curveTable)
        shader.setInputShader("src", BitmapShader(source, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
        shader.setFloatUniform("exposureGain", pow2(params.exposure / SCALE))
        shader.setFloatUniform("contrastGain", 1f + params.contrast / SCALE * CONTRAST_RANGE)
        shader.setFloatUniform("saturationGain", 1f + params.saturation / SCALE)
        shader.setFloatUniform("temperatureShift", params.temperature / SCALE * TEMPERATURE_RANGE)
        shader.setFloatUniform("shadowGain", params.shadows / SCALE * TONE_RANGE)
        shader.setFloatUniform("highlightGain", params.highlights / SCALE * TONE_RANGE)
        shader.setFloatUniform("faceBoost", params.faceBoost / SCALE * FACE_BOOST_RANGE)
        shader.setIntUniform("faceCount", faceCount.coerceAtMost(MAX_FACES))
        if (faceEllipses.isNotEmpty()) {
            shader.setFloatUniform("faces", faceEllipses.copyOf(MAX_FACES * FLOATS_PER_FACE))
        }

        val node = RenderNode("facelut_export").apply {
            setPosition(0, 0, width, height)
            beginRecording().drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            endRecording()
        }
        val reader = ImageReader.newInstance(
            width, height, PixelFormat.RGBA_8888, MAX_IMAGES,
            HardwareBuffer.USAGE_GPU_COLOR_OUTPUT or HardwareBuffer.USAGE_GPU_SAMPLED_IMAGE,
        )
        val renderer = HardwareRenderer()
        try {
            renderer.setSurface(reader.surface)
            renderer.setContentRoot(node)
            renderer.createRenderRequest().setWaitForPresent(true).syncAndDraw()
            val image = requireNotNull(reader.acquireLatestImage()) { "GPU render returned no image" }
            try {
                val buffer = requireNotNull(image.hardwareBuffer) { "GPU render returned no buffer" }
                val hardware = requireNotNull(Bitmap.wrapHardwareBuffer(buffer, null)) {
                    "cannot wrap GPU output"
                }
                return requireNotNull(hardware.copy(Bitmap.Config.ARGB_8888, false)) {
                    "cannot read back GPU output"
                }
            } finally {
                image.close()
            }
        } finally {
            renderer.destroy()
            reader.close()
        }
    }

    fun release() {
        curveBitmap?.recycle()
        curveBitmap = null
    }

    /** 256x1 RGBA strip sampled by the shader as the curve LUT. */
    private fun uploadCurve(curveTable: FloatArray) {
        val existing = curveBitmap
        if (existing != null && existing.width == curveTable.size) {
            val pixels = IntArray(curveTable.size) { index ->
                val value = (curveTable[index] * COLOR_MAX).toInt().coerceIn(0, 0xFF)
                0xFF shl 24 or (value shl 16) or (value shl 8) or value
            }
            existing.setPixels(pixels, 0, curveTable.size, 0, 0, curveTable.size, 1)
            shader.setInputShader("curve", BitmapShader(existing, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
            return
        }
        existing?.recycle()
        val bitmap = Bitmap.createBitmap(curveTable.size, 1, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(curveTable.size) { index ->
            val value = (curveTable[index] * COLOR_MAX).toInt().coerceIn(0, 0xFF)
            0xFF shl 24 or (value shl 16) or (value shl 8) or value
        }
        bitmap.setPixels(pixels, 0, curveTable.size, 0, 0, curveTable.size, 1)
        curveBitmap = bitmap
        shader.setInputShader("curve", BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
    }

    private fun pow2(exponent: Float): Float = java.lang.Math.pow(2.0, exponent.toDouble()).toFloat()

    private companion object {
        const val SCALE = 100f
        const val CONTRAST_RANGE = 0.8f
        const val TEMPERATURE_RANGE = 0.15f
        const val TONE_RANGE = 0.35f
        const val FACE_BOOST_RANGE = 0.6f
        const val COLOR_MAX = 255f
        const val MAX_FACES = 8
        const val FLOATS_PER_FACE = 4
        const val MAX_IMAGES = 1

        /** Mirrors TonePipeline.process + rasterizeFaceMask exactly. */
        const val AGSL_SOURCE = """
uniform shader src;
uniform shader curve;
uniform float exposureGain;
uniform float contrastGain;
uniform float saturationGain;
uniform float temperatureShift;
uniform float shadowGain;
uniform float highlightGain;
uniform float faceBoost;
uniform int faceCount;
uniform float4 faces[8];

float sampleCurve(float v) {
    // eval() takes the LUT shader's own pixel coordinates: 0..255 on the x axis.
    float index = clamp(floor(v * 255.0), 0.0, 255.0);
    return curve.eval(float2(index + 0.5, 0.5)).r;
}

half4 main(float2 fragCoord) {
    float3 rgb = src.eval(fragCoord).rgb;
    rgb *= exposureGain;
    rgb.r += temperatureShift;
    rgb.b -= temperatureShift;
    rgb = (rgb - 0.5) * contrastGain + 0.5;
    float luma = dot(rgb, float3(0.2126, 0.7152, 0.0722));
    rgb = luma + (rgb - luma) * saturationGain;
    float toneLuma = clamp(dot(rgb, float3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
    float sw = (1.0 - toneLuma) * (1.0 - toneLuma);
    float hw = toneLuma * toneLuma;
    rgb += shadowGain * sw + highlightGain * hw;
    rgb = float3(sampleCurve(rgb.r), sampleCurve(rgb.g), sampleCurve(rgb.b));
    if (faceBoost > 0.0 && faceCount > 0) {
        float best = 0.0;
        for (int i = 0; i < 8; i++) {
            if (i >= faceCount) { break; }
            float dx = (fragCoord.x - faces[i].r) / max(faces[i].b, 1.0);
            float dy = (fragCoord.y - faces[i].g) / max(faces[i].a, 1.0);
            float d = sqrt(dx * dx + dy * dy);
            float radial = 1.0 - 0.25 * clamp(d, 0.0, 1.0);
            float ratio = clamp((d - 0.45) / 0.8, 0.0, 1.0);
            float s = ratio * ratio * (3.0 - 2.0 * ratio);
            best = max(best, (1.0 - s) * radial);
        }
        float maskWeight = best * faceBoost;
        if (maskWeight > 0.0) {
            float faceLuma = clamp(dot(rgb, float3(0.2126, 0.7152, 0.0722)), 0.0, 1.0);
            float tone = 1.0 - faceLuma * faceLuma;
            float lift = maskWeight * tone * tone;
            float gain = 1.0 + lift * 1.2;
            rgb = float3(clamp(rgb.r * gain + lift * 0.02, 0.0, 1.0),
                         clamp(rgb.g * gain, 0.0, 1.0),
                         clamp(rgb.b * gain - lift * 0.012, 0.0, 1.0));
        }
    }
    return half4(float4(clamp(rgb, 0.0, 1.0), 1.0));
}
"""
    }
}
