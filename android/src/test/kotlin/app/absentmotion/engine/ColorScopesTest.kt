package app.absentmotion.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ColorScopesTest {
    private fun solidRgba(width: Int, height: Int, r: Int, g: Int, b: Int, a: Int = 255): ByteArray {
        val out = ByteArray(width * height * 4)
        for (i in 0 until width * height) {
            val o = i * 4
            out[o] = r.toByte()
            out[o + 1] = g.toByte()
            out[o + 2] = b.toByte()
            out[o + 3] = a.toByte()
        }
        return out
    }

    @Test
    fun pureBlackAndWhiteLandInExpectedHistogramAndWaveformBins() {
        val black = ColorScopes.analyzeRgba(solidRgba(8, 4, 0, 0, 0), 8, 4, waveformColumns = 8, waveformRows = 32)
        assertEquals(32, black.histogram.sampleCount)
        assertEquals(32, black.histogram.red[0])
        assertEquals(32, black.histogram.green[0])
        assertEquals(32, black.histogram.blue[0])
        assertEquals(32, black.histogram.luma[0])
        for (col in 0 until 8) {
            assertEquals(4, black.waveform.at(col, 0))
            assertEquals(0, black.waveform.at(col, 31))
        }

        val white = ColorScopes.analyzeRgba(solidRgba(8, 4, 255, 255, 255), 8, 4, waveformColumns = 8, waveformRows = 32)
        assertEquals(32, white.histogram.sampleCount)
        assertEquals(32, white.histogram.red[255])
        assertEquals(32, white.histogram.green[255])
        assertEquals(32, white.histogram.blue[255])
        assertEquals(32, white.histogram.luma[255])
        for (col in 0 until 8) {
            assertEquals(4, white.waveform.at(col, 31))
            assertEquals(0, white.waveform.at(col, 0))
        }
    }

    @Test
    fun primaryColorsSeparateCleanlyInParadeAndVectorscopeQuadrants() {
        val size = 64
        val mid = (size - 1) / 2

        val red = ColorScopes.analyzeRgba(solidRgba(4, 4, 255, 0, 0), 4, 4, paradeColumns = 4, vectorscopeSize = size)
        assertEquals(16, red.histogram.red[255])
        assertEquals(16, red.histogram.green[0])
        assertEquals(16, red.histogram.blue[0])
        assertTrue(red.parade.redAt(0, red.parade.rows - 1) > 0)
        assertTrue(red.parade.greenAt(0, 0) > 0)
        assertTrue(red.parade.blueAt(0, 0) > 0)
        val (rx, ry) = ColorScopes.vectorscopeCoords(1f, 0f, 0f, size)
        assertTrue(ry < mid)
        assertTrue(rx < mid)
        assertEquals(16, red.vectorscope.at(rx, ry))

        val green = ColorScopes.analyzeRgba(solidRgba(4, 4, 0, 255, 0), 4, 4, paradeColumns = 4, vectorscopeSize = size)
        assertTrue(green.parade.greenAt(0, green.parade.rows - 1) > 0)
        assertTrue(green.parade.redAt(0, 0) > 0)
        val (gx, gy) = ColorScopes.vectorscopeCoords(0f, 1f, 0f, size)
        assertTrue(gx < mid)
        assertTrue(gy > mid)
        assertEquals(16, green.vectorscope.at(gx, gy))

        val blue = ColorScopes.analyzeRgba(solidRgba(4, 4, 0, 0, 255), 4, 4, paradeColumns = 4, vectorscopeSize = size)
        assertTrue(blue.parade.blueAt(0, blue.parade.rows - 1) > 0)
        assertTrue(blue.parade.redAt(0, 0) > 0)
        val (bx, by) = ColorScopes.vectorscopeCoords(0f, 0f, 1f, size)
        assertTrue(bx > mid)
        assertTrue(by >= mid)
        assertEquals(16, blue.vectorscope.at(bx, by))
    }

    @Test
    fun grayscaleRampSpreadsAcrossWaveformAndCentersOnVectorscope() {
        val width = 256
        val height = 2
        val pixels = ByteArray(width * height * 4)
        for (y in 0 until height) {
            for (x in 0 until width) {
                val o = (y * width + x) * 4
                pixels[o] = x.toByte()
                pixels[o + 1] = x.toByte()
                pixels[o + 2] = x.toByte()
                pixels[o + 3] = 255.toByte()
            }
        }
        val snapshot = ColorScopes.analyzeRgba(pixels, width, height, waveformColumns = 64, waveformRows = 64, vectorscopeSize = 65)
        assertEquals(512, snapshot.histogram.sampleCount)
        assertEquals(2, snapshot.histogram.luma[0])
        assertEquals(2, snapshot.histogram.luma[128])
        assertEquals(2, snapshot.histogram.luma[255])
        assertTrue(snapshot.waveform.at(0, 0) > 0)
        assertTrue(snapshot.waveform.at(63, 63) > 0)
        assertEquals(512, snapshot.vectorscope.at(32, 32))
    }

    @Test
    fun handlesEmptyTransparentAndArgbInputsSafely() {
        val empty = ColorScopes.analyzeRgba(ByteArray(0), 0, 0)
        assertEquals(0, empty.histogram.sampleCount)
        assertEquals(0, empty.waveform.maxCount)

        val transparent = ColorScopes.analyzeRgba(solidRgba(4, 4, 255, 0, 0, a = 0), 4, 4)
        assertEquals(0, transparent.histogram.sampleCount)
        assertEquals(0, transparent.vectorscope.maxCount)

        val argb = IntArray(4) { 0xFF00FF00.toInt() }
        val fromArgb = ColorScopes.analyzeArgb(argb, 2, 2)
        assertEquals(4, fromArgb.histogram.sampleCount)
        assertEquals(4, fromArgb.histogram.green[255])
        assertEquals(4, fromArgb.histogram.red[0])
    }
}
