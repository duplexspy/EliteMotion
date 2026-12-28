package app.absentmotion.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class EqResponseTest {
    @Test
    fun zeroGainProducesFlatResponseAcrossSpectrum() {
        val bands = EqResponse.defaultEqBands()
        val curve = EqResponse.sampleCurve(bands, points = 256)
        assertEquals(256, curve.size)
        for (db in curve) {
            assertEquals(0.0, db.toDouble(), 1e-6)
        }
    }

    @Test
    fun peakingBandsHitTargetGainAtCenterFrequency() {
        val freqs = listOf(400.0, 1500.0, 5000.0)
        val gains = listOf(6.0, -9.0, 12.0)
        freqs.zip(gains).forEach { (freq, gain) ->
            val band = EqBand("p", "P", EqBandKind.Peaking, "mid1Freq", "mid1Gain", "mid1Q", freq, gain, q = 2.0)
            val atCenter = EqResponse.bandMagnitudeDb(band, freq)
            assertEquals(gain, atCenter, 0.05)
            val farLow = EqResponse.bandMagnitudeDb(band, 20.0)
            val farHigh = EqResponse.bandMagnitudeDb(band, 20_000.0)
            assertTrue("expected far low attenuation near 0 dB, got $farLow", abs(farLow) < 0.5)
            assertTrue("expected far high attenuation near 0 dB, got $farHigh", abs(farHigh) < 0.5)
        }
    }

    @Test
    fun lowShelfBoostsBassAndLeavesHighsFlat() {
        val band = EqBand("low", "Low", EqBandKind.LowShelf, "lowFreq", "lowGain", null, 200.0, 9.0)
        assertEquals(9.0, EqResponse.bandMagnitudeDb(band, 20.0), 0.2)
        assertEquals(4.5, EqResponse.bandMagnitudeDb(band, 200.0), 0.3)
        assertEquals(0.0, EqResponse.bandMagnitudeDb(band, 20_000.0), 0.05)
    }

    @Test
    fun highShelfCutsTrebleAndLeavesLowsFlat() {
        val band = EqBand("high", "High", EqBandKind.HighShelf, "highFreq", "highGain", null, 4000.0, -10.0)
        assertEquals(0.0, EqResponse.bandMagnitudeDb(band, 20.0), 0.05)
        assertEquals(-5.0, EqResponse.bandMagnitudeDb(band, 4000.0), 0.4)
        assertEquals(-10.0, EqResponse.bandMagnitudeDb(band, 20_000.0), 0.6)
    }

    @Test
    fun combinedBandsSumInDecibels() {
        val low = EqBand("low", "Low", EqBandKind.LowShelf, "lowFreq", "lowGain", null, 120.0, 6.0)
        val mid = EqBand("mid2", "M2", EqBandKind.Peaking, "mid2Freq", "mid2Gain", "mid2Q", 1500.0, -6.0, 1.5)
        val high = EqBand("high", "High", EqBandKind.HighShelf, "highFreq", "highGain", null, 10000.0, 4.0)
        val expected = EqResponse.bandMagnitudeDb(low, 1500.0) +
            EqResponse.bandMagnitudeDb(mid, 1500.0) +
            EqResponse.bandMagnitudeDb(high, 1500.0)
        assertEquals(expected, EqResponse.totalMagnitudeDb(listOf(low, mid, high), 1500.0), 1e-6)
    }

    @Test
    fun logFrequencyAndGainNormalizationRoundTrips() {
        for (f in listOf(20.0, 80.0, 440.0, 1000.0, 6324.5, 20_000.0)) {
            val norm = EqResponse.freqToNormalized(f)
            assertTrue(norm in 0f..1f)
            assertEquals(f, EqResponse.normalizedToFreq(norm), f * 1e-4)
        }
        for (g in listOf(-24.0, -6.0, 0.0, 6.5, 24.0)) {
            val norm = EqResponse.gainToNormalized(g)
            assertTrue(norm in 0f..1f)
            assertEquals(g, EqResponse.normalizedToGain(norm), 1e-4)
        }
    }

    @Test
    fun bandsExtractAndApplyBackToAudioFx() {
        val fx = AudioFx.of(FxKind.Eq, "mid2Freq" to 2200f, "mid2Gain" to 7.5f, "mid2Q" to 2.5f)
        val bands = EqResponse.bandsFrom(fx)
        assertEquals(5, bands.size)
        val mid2 = bands[2]
        assertEquals(2200.0, mid2.freqHz, 0.5)
        assertEquals(7.5, mid2.gainDb, 0.05)
        assertEquals(2.5, mid2.q, 0.05)

        val updated = EqResponse.applyBand(fx, mid2, 3100.0, -4.5, 1.8)
        val after = EqResponse.bandsFrom(updated)[2]
        assertEquals(3100.0, after.freqHz, 0.5)
        assertEquals(-4.5, after.gainDb, 0.05)
        assertEquals(1.8, after.q, 0.05)
    }

    @Test
    fun everyFxKindIsMappedToACategory() {
        val covered = AudioFxCategory.entries.flatMap { fxKindsIn(it) }
        assertEquals(FxKind.entries.size, covered.size)
        assertEquals(FxKind.entries.toSet(), covered.toSet())
        assertTrue(fxKindsIn(AudioFxCategory.EQ).contains(FxKind.Eq))
        assertTrue(fxKindsIn(AudioFxCategory.Dynamics).contains(FxKind.Compressor))
        assertTrue(fxKindsIn(AudioFxCategory.Space).contains(FxKind.Rotate8D))
        assertTrue(fxKindsIn(AudioFxCategory.Pitch).contains(FxKind.Harmony))
        assertTrue(fxKindsIn(AudioFxCategory.Modulation).contains(FxKind.RingModulator))
    }
}
