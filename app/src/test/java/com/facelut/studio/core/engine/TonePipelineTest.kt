// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** FR-005/FR-006: tone controls, curves and face lift operate on packed ARGB pixels. */
class TonePipelineTest {
    @Test
    fun `FR-005 中性参数与线性曲线不改变像素`() {
        val source = intArrayOf(GREY, BLACK, WHITE)
        val output = IntArray(source.size)
        TonePipeline(ToneParams(curve = CurveType.LINEAR)).process(source, output)
        assertEquals(GREY, output[0])
        assertEquals(BLACK, output[1])
        assertEquals(WHITE, output[2])
    }

    @Test
    fun `FR-005 曝光提升像素亮度`() {
        val output = IntArray(1)
        TonePipeline(ToneParams(exposure = 100, curve = CurveType.LINEAR)).process(intArrayOf(GREY), output)
        val red = output[0] shr TonePipeline.RED_SHIFT and TonePipeline.COLOR_MASK
        assertTrue("red=$red", red > 0x80)
    }

    @Test
    fun `FR-005 曲线表保持单调`() {
        val table = TonePipeline.buildCurve(CurveType.S)
        for (index in 1 until table.size) {
            assertTrue(table[index] >= table[index - 1])
        }
    }

    @Test
    fun `FR-006 人脸蒙版只提亮权重为正的像素`() {
        val source = intArrayOf(GREY, GREY)
        val mask = floatArrayOf(1f, 0f)
        val output = IntArray(2)
        TonePipeline(
            ToneParams(faceBoost = 100, curve = CurveType.LINEAR),
        ).process(source, output, mask)
        val boosted = output[0] shr TonePipeline.RED_SHIFT and TonePipeline.COLOR_MASK
        val untouched = output[1] shr TonePipeline.RED_SHIFT and TonePipeline.COLOR_MASK
        assertTrue("boosted=$boosted", boosted > 0x80)
        assertEquals(0x80, untouched)
    }

    @Test
    fun `FR-023 彩色肤色提亮保持通道比例与饱和度`() {
        val skin = argb(200, 140, 120)
        val output = IntArray(2)
        TonePipeline(ToneParams(faceBoost = 45, curve = CurveType.LINEAR))
            .process(intArrayOf(skin, skin), output, floatArrayOf(1f, 0f))
        val liftedRed = red(output[0])
        val liftedGreen = green(output[0])
        val liftedBlue = blue(output[0])
        assertTrue("red=$liftedRed", liftedRed > 200)
        assertTrue("green=$liftedGreen", liftedGreen > 140)
        assertTrue("blue=$liftedBlue", liftedBlue > 120)
        assertTrue("saturation=${liftedRed - liftedBlue}", liftedRed - liftedBlue >= 200 - 120)
        val ratioBefore = 200f / 140f
        val ratioAfter = liftedRed.toFloat() / liftedGreen.toFloat()
        assertTrue("ratio=$ratioAfter", kotlin.math.abs(ratioAfter - ratioBefore) < 0.1f)
        val plain = IntArray(1)
        TonePipeline(ToneParams(faceBoost = 45, curve = CurveType.LINEAR))
            .process(intArrayOf(skin), plain)
        assertEquals(plain[0], output[1])
    }

    @Test
    fun `FR-023 高光区不死白且提亮弱于暗肤色`() {
        val bright = argb(245, 240, 235)
        val shadowSkin = argb(170, 110, 90)
        val output = IntArray(2)
        TonePipeline(ToneParams(faceBoost = 100, curve = CurveType.LINEAR))
            .process(intArrayOf(bright, shadowSkin), output, floatArrayOf(1f, 1f))
        val brightRed = red(output[0])
        val shadowRed = red(output[1])
        assertTrue("bright=$brightRed", brightRed < 0xFF)
        assertTrue(
            "brightGain=${brightRed / 245f} shadowGain=${shadowRed / 170f}",
            brightRed.toFloat() / 245f < shadowRed.toFloat() / 170f,
        )
    }

    private companion object {
        const val GREY = -0x7F7F80
        const val BLACK = -0x1000000
        const val WHITE = -1

        fun argb(red: Int, green: Int, blue: Int): Int =
            (0xFF shl 24) or (red shl 16) or (green shl 8) or blue

        fun red(argb: Int): Int = argb shr 16 and 0xFF

        fun green(argb: Int): Int = argb shr 8 and 0xFF

        fun blue(argb: Int): Int = argb and 0xFF
    }
}
