// Kotlin guideline compliant (android-kotlin-standard)
package com.facelut.studio.core.engine

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

/** FR-009/R1.6.1: tiled export must produce exactly the same pixels as a full-frame render. */
class FaceMaskDetectorTest {
    @Test
    fun `FR-009 分块栅格化与整图蒙版逐像素一致`() {
        val ellipse = FaceEllipse(32f, 24f, 10f, 12f)
        val full = rasterizeFaceMask(listOf(ellipse), WIDTH, 0, HEIGHT)
        val top = rasterizeFaceMask(listOf(ellipse), WIDTH, 0, TILE_ROWS)
        val rest = rasterizeFaceMask(listOf(ellipse), WIDTH, TILE_ROWS, HEIGHT - TILE_ROWS)
        for (index in top.indices) {
            assertEquals(full[index], top[index], 0f)
        }
        for (index in rest.indices) {
            assertEquals(full[TILE_ROWS * WIDTH + index], rest[index], 0f)
        }
    }

    @Test
    fun `FR-009 分块调色结果与整图处理一致`() {
        val ellipse = FaceEllipse(32f, 24f, 10f, 12f)
        val params = ToneParams(exposure = 20, faceBoost = 45, curve = CurveType.S)
        val source = IntArray(WIDTH * HEIGHT) { index -> argb(index) }
        val expected = IntArray(source.size)
        TonePipeline(params).process(source, expected, rasterizeFaceMask(listOf(ellipse), WIDTH, 0, HEIGHT))
        val actual = IntArray(source.size)
        var startY = 0
        while (startY < HEIGHT) {
            val rows = minOf(TILE_ROWS, HEIGHT - startY)
            val tile = source.copyOfRange(startY * WIDTH, (startY + rows) * WIDTH)
            val output = IntArray(tile.size)
            TonePipeline(params).process(tile, output, rasterizeFaceMask(listOf(ellipse), WIDTH, startY, rows))
            output.copyInto(actual, startY * WIDTH)
            startY += rows
        }
        assertArrayEquals(expected, actual)
    }

    @Test
    fun `FR-009 低分辨率人脸椭圆按帧比例放大`() {
        val scaled = FaceEllipse(10f, 20f, 4f, 6f).scaled(5f, 4f)
        assertEquals(50f, scaled.centerX, 0f)
        assertEquals(80f, scaled.centerY, 0f)
        assertEquals(20f, scaled.radiusX, 0f)
        assertEquals(24f, scaled.radiusY, 0f)
    }

    @Test
    fun `R1-6-2 EXIF 90 度检测帧坐标映射回源帧`() {
        val expected = FaceEllipse(100f, 60f, 20f, 30f)
        val upright = FaceEllipse(SOURCE_HEIGHT - 60f, 100f, 30f, 20f)
        assertEllipse(expected, upright.unrotate(90, SOURCE_HEIGHT.toInt(), SOURCE_WIDTH.toInt()))
    }

    @Test
    fun `R1-6-2 EXIF 180 度检测帧坐标映射回源帧`() {
        val expected = FaceEllipse(100f, 60f, 20f, 30f)
        val upright = FaceEllipse(SOURCE_WIDTH - 100f, SOURCE_HEIGHT - 60f, 20f, 30f)
        assertEllipse(expected, upright.unrotate(180, SOURCE_WIDTH.toInt(), SOURCE_HEIGHT.toInt()))
    }

    @Test
    fun `R1-6-2 EXIF 270 度检测帧坐标映射回源帧`() {
        val expected = FaceEllipse(100f, 60f, 20f, 30f)
        val upright = FaceEllipse(60f, SOURCE_WIDTH - 100f, 30f, 20f)
        assertEllipse(expected, upright.unrotate(270, SOURCE_HEIGHT.toInt(), SOURCE_WIDTH.toInt()))
        assertEquals(expected, expected.unrotate(0, SOURCE_WIDTH.toInt(), SOURCE_HEIGHT.toInt()))
    }

    @Test
    fun `R1-6-2 映射后的椭圆蒙版峰值仍在人脸中心`() {
        val upright = FaceEllipse(60f, SOURCE_WIDTH - 100f, 30f, 20f)
        val sourceFrame = upright.unrotate(270, SOURCE_HEIGHT.toInt(), SOURCE_WIDTH.toInt())
        val weights = rasterizeFaceMask(listOf(sourceFrame), SOURCE_WIDTH.toInt(), 0, SOURCE_HEIGHT.toInt())
        val centre = 60 * SOURCE_WIDTH.toInt() + 100
        var peak = 0
        for (index in weights.indices) {
            if (weights[index] > weights[peak]) peak = index
        }
        assertEquals(centre, peak)
    }

    private fun assertEllipse(expected: FaceEllipse, actual: FaceEllipse) {
        assertEquals(expected.centerX, actual.centerX, 0f)
        assertEquals(expected.centerY, actual.centerY, 0f)
        assertEquals(expected.radiusX, actual.radiusX, 0f)
        assertEquals(expected.radiusY, actual.radiusY, 0f)
    }

    private companion object {
        const val SOURCE_WIDTH = 600f
        const val SOURCE_HEIGHT = 400f
        const val WIDTH = 64
        const val HEIGHT = 48
        const val TILE_ROWS = 20

        fun argb(index: Int): Int = (0xFF shl 24) or
            (index * 7 and 0xFF shl 16) or (index * 3 and 0xFF shl 8) or (index * 11 and 0xFF)
    }
}
