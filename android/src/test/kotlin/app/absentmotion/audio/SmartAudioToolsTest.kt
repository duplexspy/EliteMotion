package app.absentmotion.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.pow
import kotlin.math.sin

class SmartAudioToolsTest {

    @Test
    fun detectSilenceRangesFindsInteriorAndTrailingPauses() {
        val sampleRate = 1000
        val pcm = FloatArray(2000)
        for (i in 0 until 400) pcm[i] = 0.5f * sin(i * 0.2f)
        for (i in 900 until 1300) pcm[i] = 0.5f * sin(i * 0.2f)

        val ranges = detectSilenceRanges(pcm, sampleRate, thresholdDb = -30.0, minSilenceMs = 300L)
        assertEquals(2, ranges.size)
        assertEquals(TimeRangeMs(400L, 900L), ranges[0])
        assertEquals(TimeRangeMs(1300L, 2000L), ranges[1])
    }

    @Test
    fun detectSilenceRangesIgnoresShortPausesAndEmptyInput() {
        assertTrue(detectSilenceRanges(FloatArray(0), 48000, -40.0, 200L).isEmpty())

        val sampleRate = 1000
        val pcm = FloatArray(1000) { 0.4f }
        for (i in 300 until 450) pcm[i] = 0.0f

        val ranges = detectSilenceRanges(pcm, sampleRate, thresholdDb = -30.0, minSilenceMs = 200L)
        assertTrue(ranges.isEmpty())
    }

    @Test
    fun keepRangesForJumpCutsRemovesSilenceWithPaddingAndMerges() {
        val silence = listOf(
            TimeRangeMs(500L, 1200L),
            TimeRangeMs(1100L, 1800L),
            TimeRangeMs(2400L, 3000L),
        )
        val keep = keepRangesForJumpCuts(totalDurationMs = 3000L, silenceRanges = silence, padMs = 50L)
        assertEquals(
            listOf(
                TimeRangeMs(0L, 550L),
                TimeRangeMs(1750L, 2450L),
                TimeRangeMs(2950L, 3000L),
            ),
            keep,
        )
    }

    @Test
    fun keepRangesForJumpCutsHandlesEmptySilenceAndShortPauses() {
        assertEquals(
            listOf(TimeRangeMs(0L, 1000L)),
            keepRangesForJumpCuts(1000L, emptyList()),
        )
        assertEquals(
            listOf(TimeRangeMs(0L, 1000L)),
            keepRangesForJumpCuts(1000L, listOf(TimeRangeMs(400L, 480L)), padMs = 50L),
        )
        assertTrue(keepRangesForJumpCuts(0L, emptyList()).isEmpty())
    }

    @Test
    fun computeDuckingEnvelopeAppliesAttackAndReleaseSmoothing() {
        val rms = FloatArray(40) { i -> if (i in 5 until 15) 0.5f else 0.0f }
        val env = computeDuckingEnvelope(
            dialogueRms = rms,
            duckDb = -12.0,
            threshold = 0.1f,
            attackMs = 20.0,
            releaseMs = 100.0,
            frameMs = 10.0,
        )
        val expectedDuck = 10.0.pow(-12.0 / 20.0).toFloat()

        assertEquals(rms.size, env.size)
        assertEquals(1.0f, env[0], 1e-5f)
        assertEquals(1.0f, env[4], 1e-5f)
        assertTrue(env[5] < 1.0f && env[5] > expectedDuck)
        assertTrue(env[14] < env[5])
        assertTrue(abs(env[14] - expectedDuck) < 0.05f)
        assertTrue(env[15] > env[14] && env[15] < 1.0f)
        assertTrue(env[39] > env[20])
        assertTrue(env[39] > 0.9f)
    }

    @Test
    fun computeDuckingEnvelopeHandlesInstantAttackAndEmptyInput() {
        assertEquals(0, computeDuckingEnvelope(FloatArray(0)).size)

        val env = computeDuckingEnvelope(
            dialogueRms = floatArrayOf(0.0f, 0.5f, 0.0f),
            duckDb = -6.0,
            threshold = 0.1f,
            attackMs = 0.0,
            releaseMs = 0.0,
            frameMs = 10.0,
        )
        val expectedDuck = 10.0.pow(-6.0 / 20.0).toFloat()
        assertEquals(1.0f, env[0], 1e-5f)
        assertEquals(expectedDuck, env[1], 1e-5f)
        assertEquals(1.0f, env[2], 1e-5f)
    }

    @Test
    fun audioMasteringPresetsExposeExpectedValues() {
        assertEquals(4, AudioMasteringPreset.entries.size)
        assertEquals(-16.0, AudioMasteringPreset.PODCAST_CRISP.targetLufs, 1e-6)
        assertEquals(-14.0, AudioMasteringPreset.PUNCHY_EDIT.targetLufs, 1e-6)
        assertEquals(-12.0, AudioMasteringPreset.AMV_BASS.targetLufs, 1e-6)
        assertEquals(-14.0, AudioMasteringPreset.SOCIAL_MINUS_14_LUFS.targetLufs, 1e-6)

        for (preset in AudioMasteringPreset.entries) {
            assertTrue(preset.compressionRatio > 1.0)
            assertTrue(preset.thresholdDb < 0.0)
            assertTrue(preset.limiterCeilingDb <= 0.0)
        }
        assertTrue(AudioMasteringPreset.AMV_BASS.lowShelfGainDb > AudioMasteringPreset.PODCAST_CRISP.lowShelfGainDb)
    }

    @Test
    fun findCensorRangesMatchesCaseInsensitivelyStripsPunctuationAndMerges() {
        val words = listOf(
            TimedWord("Hello", 0L, 300L),
            TimedWord("Darn!", 350L, 650L),
            TimedWord("heck,", 700L, 950L),
            TimedWord("world.", 1000L, 1400L),
            TimedWord("darn", 2000L, 2300L),
        )
        val ranges = findCensorRanges(words, setOf("darn", "HECK"), padMs = 50L)
        assertEquals(
            listOf(
                TimeRangeMs(300L, 1000L),
                TimeRangeMs(1950L, 2350L),
            ),
            ranges,
        )
    }

    @Test
    fun findCensorRangesClampsStartAtZeroAndHandlesEmpty() {
        val words = listOf(TimedWord("bad", 20L, 200L))
        assertEquals(listOf(TimeRangeMs(0L, 300L)), findCensorRanges(words, setOf("bad"), padMs = 100L))
        assertTrue(findCensorRanges(emptyList(), setOf("bad"), 0L).isEmpty())
        assertTrue(findCensorRanges(words, emptySet(), 0L).isEmpty())
    }

    @Test
    fun generateBleepToneProducesExpectedLengthAndAmplitude() {
        val sampleRate = 16000
        val tone = generateBleepTone(sampleRate, durationMs = 200L, freqHz = 1000.0, amplitude = 0.25)
        assertEquals(3200, tone.size)

        var maxAbs = 0f
        for (s in tone) {
            val a = abs(s)
            if (a > maxAbs) maxAbs = a
        }
        assertEquals(0.25f, maxAbs, 1e-3f)
        assertEquals(0f, tone[0], 1e-5f)
        assertEquals(0f, tone[tone.lastIndex], 1e-5f)

        val zeroCrossings = (1000 until 2600).count { i ->
            (tone[i - 1] <= 0f && tone[i] > 0f)
        }
        assertEquals(100, zeroCrossings)
        assertEquals(0, generateBleepTone(sampleRate, 0L).size)
    }

    @Test
    fun assignActiveKaraokeWordTracksHalfOpenIntervals() {
        val words = listOf(
            TimedWord("one", 100L, 400L),
            TimedWord("two", 400L, 750L),
            TimedWord("three", 900L, 1200L),
        )
        assertEquals(-1, assignActiveKaraokeWord(words, 99L))
        assertEquals(0, assignActiveKaraokeWord(words, 100L))
        assertEquals(0, assignActiveKaraokeWord(words, 399L))
        assertEquals(1, assignActiveKaraokeWord(words, 400L))
        assertEquals(-1, assignActiveKaraokeWord(words, 800L))
        assertEquals(2, assignActiveKaraokeWord(words, 900L))
        assertEquals(-1, assignActiveKaraokeWord(words, 1200L))
        assertEquals(-1, assignActiveKaraokeWord(emptyList(), 100L))
    }
}
