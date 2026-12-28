package app.absentmotion.audio

import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

class AudioMixerTest {
    @Test
    fun constantPowerPanLawPreservesEnergy() {
        val left = AudioMixer.panGains(-1f)
        assertEquals(1f, left.left, 1e-5f)
        assertEquals(0f, left.right, 1e-5f)

        val center = AudioMixer.panGains(0f)
        val invSqrt2 = (1.0 / sqrt(2.0)).toFloat()
        assertEquals(invSqrt2, center.left, 1e-5f)
        assertEquals(invSqrt2, center.right, 1e-5f)

        val right = AudioMixer.panGains(1f)
        assertEquals(0f, right.left, 1e-5f)
        assertEquals(1f, right.right, 1e-5f)

        for (step in -10..10) {
            val g = AudioMixer.panGains(step / 10f)
            assertEquals(1f, g.left * g.left + g.right * g.right, 1e-5f)
        }
    }

    @Test
    fun muteAndSoloOverrideAudibility() {
        val a = MixerTrack(1L, "Dialogue", volume = 1f, pan = 0f)
        val b = MixerTrack(2L, "Music", volume = 1f, pan = 0f)
        val c = MixerTrack(3L, "SFX", volume = 1f, pan = 0f, muted = true)
        val state = MixerState(tracks = listOf(a, b, c))

        assertTrue(state.isAudible(a))
        assertTrue(state.isAudible(b))
        assertFalse(state.isAudible(c))

        val soloed = state.withSolo(1L, true)
        assertTrue(soloed.isAudible(soloed.tracks[0]))
        assertFalse(soloed.isAudible(soloed.tracks[1]))
        assertFalse(soloed.isAudible(soloed.tracks[2]))

        val mutedSolo = soloed.withMuted(1L, true)
        assertFalse(mutedSolo.isAudible(mutedSolo.tracks[0]))
        assertFalse(mutedSolo.isAudible(mutedSolo.tracks[1]))

        val masterMuted = state.withMasterMuted(true)
        assertFalse(masterMuted.isAudible(a))
        assertEquals(PanGains(0f, 0f), masterMuted.effectivePanGains(a))
    }

    @Test
    fun mixStereoAppliesPanMuteSoloAndTracksPeakHold() {
        val t1 = MixerTrack(1L, "L", volume = 1f, pan = -1f)
        val t2 = MixerTrack(2L, "R", volume = 0.5f, pan = 1f)
        val state = MixerState(tracks = listOf(t1, t2), masterVolume = 1f)
        val s1 = floatArrayOf(0.8f, 0.8f, 0.4f, 0.4f)
        val s2 = floatArrayOf(0.6f, 0.6f, 0.2f, 0.2f)

        val (mixed, metered) = AudioMixer.mixAndUpdateMeters(state, mapOf(1L to s1, 2L to s2))
        assertEquals(4, mixed.size)
        assertEquals(0.8f, mixed[0], 1e-5f)
        assertEquals(0.3f, mixed[1], 1e-5f)
        assertEquals(0.8f, metered.masterPeakLeft, 1e-5f)
        assertEquals(0.3f, metered.masterPeakRight, 1e-5f)
        assertEquals(0.8f, metered.masterPeakHold, 1e-5f)

        val (_, quieter) = AudioMixer.mixAndUpdateMeters(metered, mapOf(1L to floatArrayOf(0.1f, 0.1f), 2L to floatArrayOf(0.1f, 0.1f)))
        assertEquals(0.8f, quieter.masterPeakHold, 1e-5f)
        assertEquals(0f, quieter.resetPeaks().masterPeakHold, 1e-5f)
    }

    @Test
    fun lufsEstimateMeasuresFullScaleSineWave() {
        val rate = 48_000
        val frames = rate
        val stereo = FloatArray(frames * 2)
        val amp = 0.5f
        for (i in 0 until frames) {
            val s = (sin(2.0 * PI * 1000.0 * i / rate) * amp).toFloat()
            stereo[i * 2] = s
            stereo[i * 2 + 1] = s
        }
        val lufs = AudioMixer.estimateIntegratedLufs(stereo, rate)
        assertNotNull(lufs)
        assertTrue("expected sensible LUFS near -6 dB, got $lufs", lufs!! in -10.0..-2.0)
    }

    @Test
    fun xmlRoundTripPreservesMixerStateInScene() {
        val audio1 = XmlNode("audio", mapOf("id" to "10", "label" to "Voice", "src" to "voice.m4a", "startTime" to "0", "endTime" to "3000"))
        val audio2 = XmlNode("audio", mapOf("id" to "20", "label" to "Bed", "src" to "bed.m4a", "startTime" to "0", "endTime" to "3000"))
        val scene = Scene(Scene.create("mix", 1080, 1920, 30, 0).node.copy(children = listOf(audio1, audio2)))

        val initial = scene.audioMixerState()
        assertEquals(2, initial.tracks.size)
        val edited = initial
            .withVolume(10L, 1.35f)
            .withPan(10L, -0.45f)
            .withSolo(10L, true)
            .withMuted(20L, true)
            .withMasterVolume(0.8f)

        val savedXml = scene.withAudioMixerState(edited).toXml()
        val reloaded = Scene.parse(savedXml).audioMixerState()
        assertEquals(0.8f, reloaded.masterVolume, 1e-4f)
        assertFalse(reloaded.masterMuted)
        assertEquals(1.35f, reloaded.tracks[0].volume, 1e-4f)
        assertEquals(-0.45f, reloaded.tracks[0].pan, 1e-4f)
        assertTrue(reloaded.tracks[0].solo)
        assertTrue(reloaded.tracks[1].muted)
    }
}
