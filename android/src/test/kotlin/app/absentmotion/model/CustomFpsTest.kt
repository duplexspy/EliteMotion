package app.absentmotion.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomFpsTest {
    @Test fun validationEnforcesRangeOneThrough240() {
        assertTrue(CustomFps.isValid(1.0))
        assertTrue(CustomFps.isValid(24.0))
        assertTrue(CustomFps.isValid(59.94))
        assertTrue(CustomFps.isValid(240.0))

        assertFalse(CustomFps.isValid(0.999))
        assertFalse(CustomFps.isValid(0.0))
        assertFalse(CustomFps.isValid(-30.0))
        assertFalse(CustomFps.isValid(240.001))
        assertFalse(CustomFps.isValid(Double.NaN))
        assertFalse(CustomFps.isValid(Double.POSITIVE_INFINITY))
        assertFalse(CustomFps.isValid(Double.NEGATIVE_INFINITY))
    }

    @Test fun parseFormatAndXmlPersistenceRoundTrip() {
        assertEquals(56.0, CustomFps.parse("56")!!, 1e-9)
        assertEquals(59.94, CustomFps.parse(" 59.94 ")!!, 1e-9)
        assertEquals(23.976, CustomFps.parse("23.976")!!, 1e-9)
        assertNull(CustomFps.parse(""))
        assertNull(CustomFps.parse("0"))
        assertNull(CustomFps.parse("241"))
        assertNull(CustomFps.parse("60fps"))
        assertNull(CustomFps.parse("-24"))

        assertEquals("60", CustomFps.format(60.0))
        assertEquals("59.94", CustomFps.format(59.94))
        assertEquals("23.976", CustomFps.format(23.976))

        val xml = CustomFps.toXmlValue(56.0)
        assertEquals("56", xml)
        assertEquals(56.0, CustomFps.fromXmlValue(xml), 1e-9)
        assertEquals(59.94, CustomFps.fromXmlValue(CustomFps.toXmlValue(59.94)), 1e-9)
        assertEquals(30.0, CustomFps.fromXmlValue("invalid", fallback = 30.0), 1e-9)
    }

    @Test fun bpmRecommendationsProduceExactIntegerFramesPerBeatFor140Bpm() {
        val candidates = CustomFps.recommendForBpm(140.0, preferredFps = 60.0, maxResults = 6, integerFpsOnly = true)
        assertTrue(candidates.isNotEmpty())
        val fpsValues = candidates.map { it.fps }
        assertTrue(56.0 in fpsValues)
        assertTrue(63.0 in fpsValues)
        assertTrue(70.0 in fpsValues)
        for (c in candidates) {
            assertTrue(c.isExact)
            assertEquals(0.0, c.driftBpm, 1e-9)
            assertEquals(0.0, c.driftMsPerMinute, 1e-9)
            assertEquals(140.0, c.effectiveBpm, 1e-6)
        }

        val nearest = CustomFps.nearestExactIntegerFps(140.0, preferredFps = 56.0)
        assertNotNull(nearest)
        assertEquals(56.0, nearest!!.fps, 1e-9)
        assertEquals(24, nearest.framesPerBeat)
    }

    @Test fun driftCalculationReportsNonZeroDriftForMisalignedFps() {
        val drift140At60 = CustomFps.driftFor(140.0, 60.0)
        assertFalse(drift140At60.isExact)
        assertTrue(drift140At60.driftBpm != 0.0)
        assertTrue(drift140At60.driftMsPerMinute != 0.0)

        val exact120At60 = CustomFps.driftFor(120.0, 60.0)
        assertTrue(exact120At60.isExact)
        assertEquals(30, exact120At60.framesPerBeat)
        assertEquals(0.0, exact120At60.driftBpm, 1e-9)
        assertEquals(0.0, exact120At60.driftMsPerMinute, 1e-9)

        assertTrue(CustomFps.recommendForBpm(0.0).isEmpty())
        assertTrue(CustomFps.recommendForBpm(-120.0).isEmpty())
    }
}
