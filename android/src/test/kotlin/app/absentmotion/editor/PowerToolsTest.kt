package app.absentmotion.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerToolsTest {
    @Test
    fun renderCacheBarTracksRangesAndInvalidation() {
        val bar = RenderCacheBar(totalFrames = 10)
        assertEquals(0f, bar.cacheProgressFraction(), 0.0001f)
        assertEquals(10, bar.countByState(CacheSegmentState.UNCACHED))

        bar.markRange(0, 4, CacheSegmentState.CACHED)
        assertEquals(0.5f, bar.cacheProgressFraction(), 0.0001f)
        assertEquals(CacheSegmentState.CACHED, bar.stateAt(4))
        assertEquals(CacheSegmentState.UNCACHED, bar.stateAt(5))

        bar.invalidateRange(2, 7)
        assertEquals(CacheSegmentState.CACHED, bar.stateAt(1))
        assertEquals(CacheSegmentState.STALE, bar.stateAt(2))
        assertEquals(CacheSegmentState.STALE, bar.stateAt(4))
        assertEquals(CacheSegmentState.UNCACHED, bar.stateAt(5))
        assertEquals(0.2f, bar.cacheProgressFraction(), 0.0001f)

        bar.clear()
        assertEquals(0f, bar.cacheProgressFraction(), 0.0001f)
        assertEquals(10, bar.countByState(CacheSegmentState.UNCACHED))
    }

    @Test
    fun renderCacheBarHandlesEmptyTimeline() {
        val bar = RenderCacheBar(totalFrames = 0)
        bar.markRange(0, 5, CacheSegmentState.CACHED)
        bar.invalidateRange(0, 5)
        assertEquals(0f, bar.cacheProgressFraction(), 0.0001f)
        assertTrue(bar.segmentStates().isEmpty())
    }

    @Test
    fun assetCleanerFindsUnusedAndDuplicatesWithoutDoubleCounting() {
        val assets = listOf(
            AssetFileEntry("/media/hero.png", "aaa", 1000L),
            AssetFileEntry("/media/hero_copy.png", "aaa", 1000L),
            AssetFileEntry("/media/used_dup.mp4", "bbb", 5000L),
            AssetFileEntry("/media/used_dup2.mp4", "bbb", 5000L),
            AssetFileEntry("/media/orphan.wav", "ccc", 2500L),
        )
        val referenced = setOf("/media/hero.png", "/media/used_dup.mp4", "/media/used_dup2.mp4")

        val report = AssetCleaner.findUnusedAndDuplicates(referenced, assets)

        assertEquals(listOf("/media/hero_copy.png", "/media/orphan.wav"), report.unusedFiles.map { it.path })
        assertEquals(setOf("aaa", "bbb"), report.duplicateGroups.keys)
        assertEquals(8500L, report.totalReclaimableBytes)
    }

    @Test
    fun versionSnapshotDiffDetectsAddedRemovedAndChanged() {
        val before = mapOf(
            "title" to "Intro",
            "fps" to "30",
            "legacy" to "true",
        )
        val after = mapOf(
            "title" to "Outro",
            "fps" to "30",
            "resolution" to "1080p",
        )

        val diff = VersionSnapshotDiff.compare(before, after)

        assertTrue(diff.hasChanges())
        assertEquals(mapOf("resolution" to "1080p"), diff.added)
        assertEquals(mapOf("legacy" to "true"), diff.removed)
        assertEquals(mapOf("title" to ("Intro" to "Outro")), diff.changed)

        assertFalse(VersionSnapshotDiff.compare(after, after).hasChanges())
    }

    @Test
    fun eliteTemplateRoundTripsJsonWithAllSlotTypes() {
        val template = EliteTemplate(
            id = "tpl-lower-third-01",
            name = "News \"Lower Third\"\nPro",
            version = 2,
            slots = listOf(
                TemplateSlot("headline", "Headline", TemplateSlotType.TEXT, "Breaking News", "Primary text"),
                TemplateSlot("accent", "Accent Color", TemplateSlotType.COLOR, "#FF3366", "Bar fill"),
                TemplateSlot("avatar", "Avatar", TemplateSlotType.IMAGE, "file:///media/avatar.png", "Host portrait"),
            ),
            payloadJson = "{\"layers\":[{\"id\":\"l1\"}]}",
        )

        val json = EliteTemplate.encode(template)
        val decoded = EliteTemplate.decode(json)

        assertEquals(".elitetpl", EliteTemplate.FILE_EXTENSION)
        assertEquals(template, decoded)
    }

    @Test(expected = IllegalArgumentException::class)
    fun eliteTemplateRejectsInvalidSlotType() {
        EliteTemplate.decode(
            """{"id":"t1","name":"Bad","version":1,"slots":[{"key":"k","label":"K","type":"VIDEO","defaultValue":""}],"payloadJson":"{}"}""",
        )
    }

    @Test
    fun multiCamSyncFindsPositiveAndNegativeOffsets() {
        val size = 128
        val ref = FloatArray(size) { 0f }
        val pulse = floatArrayOf(0.2f, 0.8f, -0.5f, 1.0f, -0.9f, 0.6f, 0.3f, -0.2f)
        for (i in pulse.indices) {
            ref[40 + i] = pulse[i]
        }

        val targetDelayed = FloatArray(size) { 0f }
        val positiveShift = 12
        for (i in pulse.indices) {
            targetDelayed[40 + positiveShift + i] = pulse[i]
        }
        assertEquals(positiveShift, MultiCamSync.estimateOffsetSamples(ref, targetDelayed, maxLag = 30))

        val targetEarly = FloatArray(size) { 0f }
        val negativeShift = -9
        for (i in pulse.indices) {
            targetEarly[40 + negativeShift + i] = pulse[i]
        }
        assertEquals(negativeShift, MultiCamSync.estimateOffsetSamples(ref, targetEarly, maxLag = 30))
    }

    @Test
    fun multiCamSyncReturnsZeroForSilentSignals() {
        assertEquals(0, MultiCamSync.estimateOffsetSamples(FloatArray(32), FloatArray(32), maxLag = 10))
    }

    @Test
    fun cloudflarePairingPayloadEncodesAndDecodesUri() {
        val endpoint = "https://mcp.example.workers.dev/rpc?v=1&mode=edit"
        val token = "tok_ab+cd/ef=="
        val schema = "https://mcp.example.workers.dev/schema.json"

        val uri = CloudflarePairingPayload.encode(endpoint, token, schema)
        assertTrue(uri.startsWith("elitemotion://mcp-pair?"))

        val decoded = CloudflarePairingPayload.decode(uri)
        assertEquals(endpoint, decoded.endpointUrl)
        assertEquals(token, decoded.token)
        assertEquals(schema, decoded.schemaUrl)
    }

    @Test(expected = IllegalArgumentException::class)
    fun cloudflarePairingPayloadRejectsWrongScheme() {
        CloudflarePairingPayload.decode("https://mcp-pair?endpoint=a&token=b&schema=c")
    }
}
