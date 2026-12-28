package app.absentmotion.export

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExportQueueTest {
    @Test fun builtInPresetsCoverAllPlatformsAndRoundTripCustomJson() {
        val ids = ExportPresets.builtIn.map { it.id }.toSet()
        assertTrue("tiktok" in ids)
        assertTrue("instagram_reels" in ids)
        assertTrue("youtube_shorts" in ids)
        assertTrue("youtube_1080p" in ids)
        assertTrue("youtube_4k" in ids)
        assertTrue("lossless_alpha_webm" in ids)
        assertTrue(ExportPresets.LosslessAlphaWebM.transparent)
        assertTrue(ExportPresets.LosslessAlphaWebM.toExportSettings().clear)

        val custom = ExportPreset(
            id = "podcast_hd",
            name = "Podcast HD",
            platform = PresetPlatform.Custom,
            shortSide = 1080,
            fps = 24,
            codec = Codec.H264,
            container = Container.Mp4,
            quality = 0.8f,
            bitrate = 8_000_000,
            audioCodec = AudioCodec.Aac,
            audioBitrateKbps = 256,
            audioSampleRate = 48000,
            targetAspect = "16:9",
        )
        val encoded = ExportPresets.encodeCustom(listOf(ExportPresets.TikTok, custom, custom))
        val decoded = ExportPresets.decodeCustom(encoded)
        assertEquals(1, decoded.size)
        assertEquals(custom, decoded[0])

        val mixed = """[{"id":"bad"},{"name":"missing id"},${custom.toJson()}]"""
        assertEquals(1, ExportPresets.decodeCustom(mixed).size)
    }

    @Test fun validatesPresetsAgainstContainerSdkAndDeviceCapabilities() {
        val h264Hw = EncoderCaps(
            name = "c2.hw.avc",
            mime = Codec.H264.mime,
            hardware = true,
            widths = 16..4096,
            heights = 16..4096,
            sizes = listOf(SizePoint(1920, 1080, 60.0)),
        )
        val vp9Sw = EncoderCaps(
            name = "c2.sw.vp9",
            mime = Codec.Vp9.mime,
            hardware = false,
            widths = 16..4096,
            heights = 16..4096,
            sizes = listOf(SizePoint(1920, 1080, 60.0)),
        )
        val report = DeviceReport("test", listOf(h264Hw, vp9Sw), sdk = 33)

        val ok = ExportPresets.validate(ExportPresets.TikTok, report, width = 1080, height = 1920)
        assertTrue(ok.valid)
        assertTrue(ok.issues.isEmpty())

        val swOnly = ExportPresets.validate(ExportPresets.LosslessAlphaWebM, report, width = 1920, height = 1080)
        assertTrue(swOnly.valid)
        assertEquals(1, swOnly.issues.size)
        assertFalse(swOnly.issues[0].fatal)

        val noHevc = ExportPresets.validate(ExportPresets.YouTube4K, report, width = 3840, height = 2160)
        assertFalse(noHevc.valid)
        assertNotNull(noHevc.fallback)
        assertEquals(Codec.H264, noHevc.fallback?.codec)

        val badAlpha = ExportPreset(
            id = "bad_alpha",
            name = "Alpha MP4",
            shortSide = 1080,
            fps = 30,
            codec = Codec.H264,
            container = Container.Mp4,
            transparent = true,
        )
        assertFalse(ExportPresets.validate(badAlpha).valid)

        val av1OldSdk = ExportPreset(
            id = "av1_mp4",
            name = "AV1 MP4",
            shortSide = 1080,
            fps = 30,
            codec = Codec.Av1,
            container = Container.Mp4,
        )
        assertFalse(ExportPresets.validate(av1OldSdk, sdk = 33).valid)
        assertTrue(ExportPresets.validate(av1OldSdk, sdk = 34).valid)
    }

    @Test fun executesFifoLifecycleRetryCancelSkipAndReorder() {
        var now = 1000L
        val queue = ExportQueue(clock = { now++ })
        val j1 = queue.enqueue("p1", "Intro", ExportPresets.TikTok)
        val j2 = queue.enqueue("p2", "Outro", ExportPresets.YouTube1080p)
        val j3 = queue.enqueue("p3", "Overlay", ExportPresets.LosslessAlphaWebM)

        assertEquals(3, queue.pendingCount)
        assertTrue(queue.moveUp(j2.id))
        assertEquals(j2.id, queue.nextPending()?.id)
        assertTrue(queue.moveDown(j2.id))
        assertEquals(j1.id, queue.nextPending()?.id)

        assertNull(queue.complete(j1.id))

        val running = queue.startNext()
        assertEquals(j1.id, running?.id)
        assertEquals(ExportJobStatus.Running, running?.status)
        assertEquals(1, running?.attempts)
        assertNull(queue.startNext())
        assertFalse(queue.remove(j1.id))

        val mid = queue.updateProgress(j1.id, 0.5f)
        assertEquals(0.5f, mid?.progress ?: 0f, 0.001f)
        val failed = queue.fail(j1.id, "Encoder timeout")
        assertEquals(ExportJobStatus.Failed, failed?.status)
        assertEquals("Encoder timeout", failed?.error)

        val retried = queue.retry(j1.id)
        assertEquals(ExportJobStatus.Pending, retried?.status)
        assertNull(retried?.error)

        queue.start(j1.id)
        assertEquals(ExportJobStatus.Done, queue.complete(j1.id)?.status)
        assertEquals(1, queue.doneCount)

        assertEquals("Skipped", queue.skip(j2.id)?.error)
        assertEquals(ExportJobStatus.Cancelled, queue.jobs.first { it.id == j2.id }.status)

        queue.startNext()
        assertEquals(ExportJobStatus.Cancelled, queue.cancel(j3.id)?.status)
        assertEquals(3, queue.clearFinished())
        assertTrue(queue.jobs.isEmpty())
    }

    @Test fun suffixesDuplicateOutputNamesCaseInsensitively() {
        val queue = ExportQueue()
        val first = queue.enqueue("p1", "My Edit", ExportPresets.TikTok)
        val second = queue.enqueue("p1", "My Edit", ExportPresets.TikTok)
        val third = queue.enqueue("p2", "my edit", ExportPresets.TikTok)
        assertEquals("My Edit_tiktok.mp4", first.outputName)
        assertEquals("My Edit_tiktok (2).mp4", second.outputName)
        assertEquals("my edit_tiktok (3).mp4", third.outputName)
    }

    @Test fun persistsAndRestoresQueueResettingRunningJobsToPending() {
        val queue = ExportQueue()
        val j1 = queue.enqueue("p1", "Clip A", ExportPresets.TikTok)
        val j2 = queue.enqueue("p2", "Clip B", ExportPresets.YouTubeShorts)
        queue.startNext()
        queue.updateProgress(j1.id, 0.4f)

        val json = queue.toJson()
        val restored = ExportQueue()
        restored.restore(json)

        assertEquals(2, restored.jobs.size)
        assertEquals(ExportJobStatus.Pending, restored.jobs[0].status)
        assertEquals(0f, restored.jobs[0].progress, 0.001f)
        assertEquals(j2.id, restored.jobs[1].id)
    }
}
