package app.absentmotion.editor

import app.absentmotion.audio.MarkerFormats
import app.absentmotion.audio.TimelineMarker
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkerAndExtendTest {
    @Test
    fun youtubeChaptersFormatUnderAndOverOneHour() {
        assertEquals("0:00", MarkerFormats.formatChapterTimestamp(0))
        assertEquals("0:42", MarkerFormats.formatChapterTimestamp(42_900))
        assertEquals("12:05", MarkerFormats.formatChapterTimestamp(725_000))
        assertEquals("1:05:09", MarkerFormats.formatChapterTimestamp(3_909_000))

        val chapters = MarkerFormats.exportYouTubeChapters(
            listOf(
                TimelineMarker(3_909_000, "Outro"),
                TimelineMarker(15_000, "Beat Drop 🔥"),
                TimelineMarker(95_000, ""),
            ),
        )
        assertEquals(
            "0:00 Intro\n0:15 Beat Drop 🔥\n1:35 Chapter 2\n1:05:09 Outro",
            chapters,
        )
    }

    @Test
    fun csvRoundTripsUnicodeQuotesCommasAndNewlines() {
        val original = listOf(
            TimelineMarker(0, "Opening, \"Scene 1\"", "#ff0000"),
            TimelineMarker(2_500, "日本語 マーカー\nLine 2", "#00ff88"),
            TimelineMarker(10_250, "Café Drop", null),
        )
        val csv = MarkerFormats.exportCsv(original)
        assertTrue(csv.startsWith("time_ms,timecode,name,color\n"))
        val parsed = MarkerFormats.parseCsv(csv)
        assertEquals(original, parsed)
    }

    @Test
    fun audacityLabelsRoundTripUnicodeAndEscapedTabsNewlines() {
        val original = listOf(
            TimelineMarker(1_250, "Intro\tMix", endTimeMs = 3_500),
            TimelineMarker(4_000, "ドロップ\nLine\\2"),
        )
        val exported = MarkerFormats.exportAudacityLabels(original)
        val parsed = MarkerFormats.parseAudacityLabels(exported)
        assertEquals(original, parsed)

        val scene = MarkerFormats.applyToScene(Scene.create("m", 1080, 1920, 30, 0), listOf(TimelineMarker(1_000, "Drop", "#ff8800")))
        assertEquals(listOf(1_000), scene.bookmarks)
        assertEquals("Drop", scene.bookmarkMarks.single().name)
    }

    @Test
    fun extendStaticLayersMovesStartAndEndDirectlyToPlayhead() {
        val shape = Layer(XmlNode("shape", mapOf("id" to "1", "startTime" to "1000", "endTime" to "2000")))
        val scene = Scene(Scene.create("e", 1080, 1920, 30, 0).node.copy(children = listOf(shape.node)))

        val endExtended = scene.extendEndToPlayhead(1L, frame = 149)!!
        assertEquals(1000, endExtended.layer(1L)!!.startTime)
        assertEquals(4999, endExtended.layer(1L)!!.endTime)

        val startExtended = endExtended.extendStartToPlayhead(1L, frame = 15)!!
        assertEquals(500, startExtended.layer(1L)!!.startTime)
        assertEquals(4999, startExtended.layer(1L)!!.endTime)

        assertNull(startExtended.extendEndToPlayhead(1L, frame = 60))
        assertNull(startExtended.extendStartToPlayhead(1L, frame = 60))
    }

    @Test
    fun extendVideoPreservesSpeedAndRespectsDurationBounds() {
        val media = XmlNode("media", mapOf("uri" to "vid.mp4", "duration" to "4000000"))
        val video = Layer(
            XmlNode(
                "shape",
                mapOf(
                    "id" to "2",
                    "startTime" to "1000",
                    "endTime" to "2000",
                    "fillType" to "media",
                    "fillVideo" to "vid.mp4",
                    "inTime" to "1000",
                    "outTime" to "3000",
                    "speed" to "2",
                ),
            ),
        )
        val scene = Scene(Scene.create("v", 1080, 1920, 30, 0).node.copy(children = listOf(media, video.node)))

        val extendedEnd = scene.extendEndToPlayhead(2L, frame = 150)!!
        val afterEnd = extendedEnd.layer(2L)!!
        assertEquals("2", afterEnd.node["speed"])
        assertEquals(2500, afterEnd.endTime)
        assertEquals("4000", afterEnd.node["outTime"])

        val extendedStart = extendedEnd.extendStartToPlayhead(2L, frame = 0)!!
        val afterStart = extendedStart.layer(2L)!!
        assertEquals("2", afterStart.node["speed"])
        assertEquals(500, afterStart.startTime)
        assertEquals("0", afterStart.node["inTime"])
    }

    @Test
    fun extendLockedLayerAndAudioLayerRespectLimits() {
        val locked = Layer(XmlNode("shape", mapOf("id" to "3", "startTime" to "500", "endTime" to "1000", "lock" to "timing")))
        assertNull(locked.extendEndTo(2000))
        assertNull(locked.extendStartTo(0))

        val audio = Layer(XmlNode("audio", mapOf("id" to "4", "src" to "a.m4a", "startTime" to "0", "endTime" to "1000", "inTime" to "0", "outTime" to "1000")))
        val extendedAudio = audio.extendEndTo(5000, mediaMs = 3000)!!
        assertEquals(3000, extendedAudio.endTime)
        assertEquals("3000", extendedAudio.node["outTime"])
    }
}
