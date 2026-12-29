package app.absentmotion.roto

import kotlin.io.path.createTempDirectory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RotoBrushTest {
    @Test
    fun foregroundAndBackgroundStrokesUpdateMask() {
        val mask = RotoMask(20, 20)
        mask.applyStroke(RotoStroke(0, RotoTool.FOREGROUND, radiusPx = 5f, hardness = 1f, points = listOf(RotoPoint(10f, 10f))))
        assertTrue(mask.get(10, 10) > 0.9f)
        mask.applyStroke(RotoStroke(0, RotoTool.BACKGROUND, radiusPx = 3f, hardness = 1f, points = listOf(RotoPoint(10f, 10f))))
        assertTrue(mask.get(10, 10) < 0.1f)
    }

    @Test
    fun refineChokeAndInvertWork() {
        val mask = RotoMask(20, 20)
        mask.set(10, 10, 1f)
        val expanded = mask.refined(RotoEdgeSettings(featherPx = 0f, chokePx = 1f, contrast = 1f))
        assertTrue(expanded.get(11, 10) > 0.9f)
        val inverted = mask.refined(RotoEdgeSettings(featherPx = 0f, chokePx = 0f, contrast = 1f, invert = true))
        assertEquals(0f, inverted.get(10, 10), 0.01f)
        assertEquals(1f, inverted.get(0, 0), 0.01f)
    }

    @Test
    fun propagateSpanShiftsAndFreezesToCache() {
        val seed = RotoMask(16, 16)
        seed.applyStroke(RotoStroke(2, RotoTool.FOREGROUND, radiusPx = 3f, hardness = 1f, points = listOf(RotoPoint(6f, 6f))))
        val result = RotoPropagator.propagateSpan(
            seedFrame = 2,
            seedMask = seed,
            startFrame = 1,
            endFrame = 3,
            motionEstimator = { from, to -> MotionVector(dx = (to - from) * 2f, dy = 0f) },
        )
        assertEquals(3, result.size)
        assertTrue(result[3]!!.get(8, 6) > 0.5f)
        assertTrue(result[1]!!.get(4, 6) > 0.5f)

        val dir = createTempDirectory("elite_roto_cache").toFile()
        try {
            val cache = RotoFrameCache(dir)
            val frozen = RotoPropagator.freezeToCache(cache, 42L, result)
            assertTrue(frozen.frozen)
            assertEquals(3, frozen.cachedFrames)
            val loaded = cache.load(42L, 3)
            assertNotNull(loaded)
            assertTrue(loaded!!.get(8, 6) > 0.5f)
        } finally {
            dir.deleteRecursively()
        }
    }
}
