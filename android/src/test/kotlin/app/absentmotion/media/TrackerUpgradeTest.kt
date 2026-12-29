package app.absentmotion.media

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackerUpgradeTest {
    @Test
    fun occlusionGuardDetectsWeakAndLost() {
        val guard = OcclusionGuard(weakThreshold = 0.6f, lostThreshold = 0.35f, maxWeakFrames = 2)
        assertEquals(TrackConfidenceState.LOCKED, guard.evaluate(0.9f))
        assertEquals(TrackConfidenceState.WEAK, guard.evaluate(0.5f))
        assertTrue(guard.shouldAutoPause(0.5f))
        guard.reset()
        assertFalse(guard.shouldAutoPause(0.8f))
    }

    @Test
    fun smoothingReducesJitter() {
        val raw = (0..10).map { i ->
            TrackSample(frame = i, x = i * 10f + if (i % 2 == 0) 8f else -8f, y = 0f)
        }
        val smooth = TrackerUpgrades.smoothTrack(raw, smoothing = 0.9f)
        val rawJitter = raw.zipWithNext().sumOf { (a, b) -> abs(b.x - a.x).toDouble() }
        val smoothJitter = smooth.zipWithNext().sumOf { (a, b) -> abs(b.x - a.x).toDouble() }
        assertTrue("Expected smoothing ($smoothJitter) < raw ($rawJitter)", smoothJitter < rawJitter)
    }

    @Test
    fun decimateRemovesCollinearSamples() {
        val line = (0..20).map { i -> TrackSample(frame = i, x = i * 5f, y = i * 2f) }
        val reduced = TrackerUpgrades.decimateTrack(line, epsilon = 0.5f)
        assertEquals(2, reduced.size)
        assertEquals(0, reduced.first().frame)
        assertEquals(20, reduced.last().frame)
    }

    @Test
    fun mergeBidirectionalAndProxyScaling() {
        val back = listOf(TrackSample(1, 10f, 20f), TrackSample(0, 5f, 10f))
        val anchor = TrackSample(2, 15f, 30f)
        val fwd = listOf(TrackSample(3, 20f, 40f), TrackSample(4, 25f, 50f))
        val merged = TrackerUpgrades.mergeBidirectional(back, anchor, fwd)
        assertEquals(listOf(0, 1, 2, 3, 4), merged.map { it.frame })

        val scale = TrackerUpgrades.proxyScaleFactor(1920, 1080, 512)
        val full = TrackerUpgrades.toFullRes(TrackSample(0, 100f, 50f), scale)
        assertEquals(375f, full.x, 1f)
    }
}
