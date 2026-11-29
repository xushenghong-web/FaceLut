@file:Suppress("MagicNumber")

// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.engine

import kotlin.math.pow

/** Built-in tone curves; LINEAR leaves channel values untouched. */
enum class CurveType { LINEAR, S, LIFT }

/** All user-adjustable colour controls, expressed with the UI's -100..100 scale. */
@Suppress("LongParameterList")
data class ToneParams(
    val exposure: Int = 0,
    val contrast: Int = 0,
    val saturation: Int = 0,
    val temperature: Int = 0,
    val highlights: Int = 0,
    val shadows: Int = 0,
    val curve: CurveType = CurveType.S,
    val faceBoost: Int = 0,
)

/**
 * Pure Kotlin pixel pipeline: tone controls -> curve -> face lift.
 * Callers own Bitmap conversion; [faceMask] is a per-pixel 0..1 weight.
 */
class TonePipeline(private val params: ToneParams) {
    private val curveTable = buildCurve(params.curve)

    fun process(src: IntArray, dest: IntArray, faceMask: FloatArray? = null) {
        val exposureGain = 2f.pow(params.exposure / SCALE)
        val contrastGain = 1f + params.contrast / SCALE * CONTRAST_RANGE
        val saturationGain = 1f + params.saturation / SCALE * SATURATION_RANGE
        val temperatureShift = params.temperature / SCALE * TEMPERATURE_RANGE
        val shadowGain = params.shadows / SCALE * TONE_RANGE
        val highlightGain = params.highlights / SCALE * TONE_RANGE
        val boost = params.faceBoost / SCALE * FACE_BOOST_RANGE
        for (index in src.indices) {
            val argb = src[index]
            val alpha = argb and ALPHA_MASK
            var red = channel(argb, RED_SHIFT) * exposureGain
            var green = channel(argb, GREEN_SHIFT) * exposureGain
            var blue = channel(argb, BLUE_SHIFT) * exposureGain

            red += temperatureShift
            blue -= temperatureShift
            red = (red - MID) * contrastGain + MID
            green = (green - MID) * contrastGain + MID
            blue = (blue - MID) * contrastGain + MID

            val luma = LUMA_R * red + LUMA_G * green + LUMA_B * blue
            red = luma + (red - luma) * saturationGain
            green = luma + (green - luma) * saturationGain
            blue = luma + (blue - luma) * saturationGain

            val toneLuma = (LUMA_R * red + LUMA_G * green + LUMA_B * blue).coerceIn(0f, 1f)
            val shadowWeight = (1f - toneLuma) * (1f - toneLuma)
            val highlightWeight = toneLuma * toneLuma
            red += shadowGain * shadowWeight + highlightGain * highlightWeight
            green += shadowGain * shadowWeight + highlightGain * highlightWeight
            blue += shadowGain * shadowWeight + highlightGain * highlightWeight

            red = curveTable[byteIndex(red)]
            green = curveTable[byteIndex(green)]
            blue = curveTable[byteIndex(blue)]

            if (faceMask != null && boost > 0f) {
                val maskWeight = faceMask[index] * boost
                if (maskWeight > 0f) {
                    // Lift in the luminance domain: multiplying all three channels by
                    // the same gain keeps the R:G:B ratio (and therefore skin hue and
                    // saturation) instead of interpolating towards flat white.
                    val faceLuma = (LUMA_R * red + LUMA_G * green + LUMA_B * blue).coerceIn(0f, 1f)
                    val tone = 1f - faceLuma * faceLuma
                    val toneWeight = tone * tone
                    val lift = maskWeight * toneWeight
                    val gain = 1f + lift * FACE_GAIN_RANGE
                    red = (red * gain + lift * FACE_WARM).coerceIn(0f, 1f)
                    green = (green * gain).coerceIn(0f, 1f)
                    blue = (blue * gain - lift * FACE_WARM * FACE_WARM_BLUE_RATIO).coerceIn(0f, 1f)
                }
            }
            dest[index] = alpha or (byteIndex(red) shl RED_SHIFT) or
                (byteIndex(green) shl GREEN_SHIFT) or byteIndex(blue)
        }
    }

    private fun channel(argb: Int, shift: Int): Float = (argb shr shift and COLOR_MASK) / COLOR_MAX

    private fun byteIndex(value: Float): Int = (value * COLOR_MAX).toInt().coerceIn(0, COLOR_MASK)

    companion object {
        const val ALPHA_MASK = -0x1000000
        const val COLOR_MASK = 0xFF
        const val COLOR_MAX = 255f
        const val RED_SHIFT = 16
        const val GREEN_SHIFT = 8
        const val BLUE_SHIFT = 0
        const val SCALE = 100f
        const val CURVE_STEPS = 256
        private const val MID = 0.5f
        private const val LUMA_R = 0.2126f
        private const val LUMA_G = 0.7152f
        private const val LUMA_B = 0.0722f
        private const val CONTRAST_RANGE = 0.8f
        private const val SATURATION_RANGE = 1f
        private const val TEMPERATURE_RANGE = 0.15f
        private const val TONE_RANGE = 0.35f
        private const val FACE_BOOST_RANGE = 0.6f
        private const val FACE_GAIN_RANGE = 1.2f
        private const val FACE_WARM = 0.02f
        private const val FACE_WARM_BLUE_RATIO = 0.6f
        private const val CURVE_MIX = 0.45f
        private const val LIFT_GAMMA = 0.72f

        /** Precomputes a 256-entry curve so the per-pixel loop has no pow() calls. */
        fun buildCurve(type: CurveType): FloatArray = FloatArray(CURVE_STEPS) { index ->
            val value = index / COLOR_MAX
            when (type) {
                CurveType.LINEAR -> value
                CurveType.S -> {
                    val smooth = value * value * (3f - 2f * value)
                    value * (1f - CURVE_MIX) + smooth * CURVE_MIX
                }
                CurveType.LIFT -> value.pow(LIFT_GAMMA)
            }
        }
    }
}
