package app.absentmotion.ui.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeZonePresetsTest {
    private val aspectCases = listOf(
        1080f to 1920f,
        1920f to 1080f,
        1080f to 1080f,
        1080f to 1350f,
    )

    @Test
    fun allPresetsProduceNormalizedBoundsAcrossAspectRatios() {
        for ((w, h) in aspectCases) {
            for (preset in SafeZonePreset.entries) {
                val spec = computeSafeZone(preset, w, h, CustomAspectRatio(21f, 9f, "21:9"))
                val tag = "${preset.name} ${w}x${h}"
                spec.covered.forEach { assertTrue(tag, it.isValid) }
                spec.outlines.forEach { assertTrue(tag, it.isValid) }
                spec.letterbox.forEach { assertTrue(tag, it.isValid) }
                spec.lines.forEach { assertTrue(tag, it.isValid) }
            }
        }
    }

    @Test
    fun handlesDegenerateDimensionsWithoutDivisionByZero() {
        val badDims = listOf(
            0f to 1080f,
            1080f to 0f,
            -100f to 1080f,
            1080f to -100f,
            Float.NaN to 1080f,
            1080f to Float.POSITIVE_INFINITY,
            0f to 0f,
        )
        for ((w, h) in badDims) {
            for (preset in SafeZonePreset.entries) {
                val spec = computeSafeZone(preset, w, h, CustomAspectRatio(16f, 9f))
                assertTrue("${preset.name} ($w,$h)", spec.isEmpty)
            }
        }
        assertTrue(computeCustomAspectMask(1080f, 1920f, 0f).isEmpty)
        assertTrue(computeCustomAspectMask(1080f, 1920f, -1f).isEmpty)
        assertTrue(computeCustomAspectMask(1080f, 1920f, Float.NaN).isEmpty)
    }

    @Test
    fun customAspectCreatesSymmetricLetterboxAndPillarbox() {
        val letterbox = computeCustomAspectMask(1080f, 1080f, 2f)
        assertEquals(2, letterbox.letterbox.size)
        assertEquals(0.25f, letterbox.letterbox[0].bottom, 1e-4f)
        assertEquals(0.75f, letterbox.letterbox[1].top, 1e-4f)
        assertEquals(0.5f, letterbox.outlines.single().height, 1e-4f)

        val pillarbox = computeCustomAspectMask(1920f, 1080f, 1080f / 1080f)
        assertEquals(2, pillarbox.letterbox.size)
        assertEquals(pillarbox.letterbox[0].width, pillarbox.letterbox[1].width, 1e-4f)
        assertEquals(1080f / 1920f, pillarbox.outlines.single().width, 1e-4f)

        val exact = computeCustomAspectMask(1920f, 1080f, 16f / 9f)
        assertTrue(exact.letterbox.isEmpty())
        assertEquals(NormRect(0f, 0f, 1f, 1f), exact.outlines.single())
    }

    @Test
    fun socialPresetsReturnThreeObstructedZonesAndSafeOutline() {
        for (preset in listOf(SafeZonePreset.TikTok, SafeZonePreset.InstagramReels, SafeZonePreset.YouTubeShorts)) {
            val portrait = computeSafeZone(preset, 1080f, 1920f)
            assertEquals(preset.name, 3, portrait.covered.size)
            assertEquals(preset.name, 1, portrait.outlines.size)
            val square = computeSafeZone(preset, 1080f, 1080f)
            assertEquals(preset.name, 3, square.covered.size)
            assertTrue(square.outlines.single().isValid)
        }
    }

    @Test
    fun broadcastAndCompositionGridsMatchExpectedGeometry() {
        val broadcast = computeSafeZone(SafeZonePreset.Broadcast, 1920f, 1080f)
        assertEquals(2, broadcast.outlines.size)
        assertEquals(0.90f, broadcast.outlines[0].width, 1e-4f)
        assertEquals(0.80f, broadcast.outlines[1].width, 1e-4f)

        val thirds = computeSafeZone(SafeZonePreset.RuleOfThirds, 1920f, 1080f)
        assertEquals(4, thirds.lines.size)
        assertEquals(1f / 3f, thirds.lines[0].x1, 1e-4f)
        assertEquals(2f / 3f, thirds.lines[1].x1, 1e-4f)

        val golden = computeSafeZone(SafeZonePreset.GoldenRatio, 1920f, 1080f)
        assertEquals(4, golden.lines.size)
        assertEquals(0.381966f, golden.lines[0].x1, 1e-4f)
        assertEquals(0.618034f, golden.lines[1].x1, 1e-4f)

        val cross = computeSafeZone(SafeZonePreset.Crosshair, 1920f, 1080f)
        assertEquals(6, cross.lines.size)
        assertEquals(1, cross.outlines.size)
    }
}
