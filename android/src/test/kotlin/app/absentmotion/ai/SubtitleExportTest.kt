package app.absentmotion.ai

import app.absentmotion.editor.TimeRange
import app.absentmotion.editor.TranscriptEdit
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubtitleExportTest {
    @Test
    fun timestampsUseCommaForSrtAndDotForVtt() {
        assertEquals("00:00:00,000", formatSrtTimestamp(0))
        assertEquals("00:00:00.000", formatVttTimestamp(0))
        assertEquals("01:05:09,042", formatSrtTimestamp(3_909_042))
        assertEquals("01:05:09.042", formatVttTimestamp(3_909_042))
        assertEquals("00:00:00,000", formatSrtTimestamp(-50))
    }

    @Test
    fun srtRoundTripsMultiLineAndUtf8Cues() {
        val cues = listOf(
            Chunk("Hello world\nSecond line", 1_000, 2_500),
            Chunk("Café naïve 日本語\nПривет 🚀", 3_909_042, 3_912_250),
        )
        val srt = formatSrt(cues)
        assertTrue(srt.contains("00:00:01,000 --> 00:00:02,500"))
        assertTrue(srt.contains("01:05:09,042 --> 01:05:12,250"))
        val bytes = encodeSubtitleUtf8(srt)
        val decoded = String(bytes, Charsets.UTF_8)
        assertEquals(cues, parseSrt(decoded))
    }

    @Test
    fun vttRoundTripsHeaderNotesStylesSettingsAndShortTimestamps() {
        val cues = listOf(
            Chunk("Line one\nLine two", 500, 2_250),
            Chunk("Über नमस्ते", 65_100, 68_900),
        )
        val vtt = formatVtt(cues)
        assertTrue(vtt.startsWith("WEBVTT\n"))
        assertTrue(vtt.contains("00:00:00.500 --> 00:00:02.250"))
        assertEquals(cues, parseVtt(vtt))

        val richVtt = """
            WEBVTT - Example

            NOTE
            This is a comment block.

            STYLE
            ::cue { color: white; }

            intro
            00:01.000 --> 00:03.500 align:center
            <i>Welcome</i>
            to the show

            00:01:02.000 --> 00:01:04.000
            Fin
        """.trimIndent()
        assertEquals(
            listOf(
                Chunk("Welcome\nto the show", 1_000, 3_500),
                Chunk("Fin", 62_000, 64_000),
            ),
            parseVtt(richVtt),
        )
    }

    @Test
    fun transcriptEditCutsWordSpansAndRippleShiftsRemainingWords() {
        val words = TranscriptEdit.fromWords(
            listOf(
                Word("Hello", 0, 500),
                Word("um", 500, 1000),
                Word("uh", 1000, 1500),
                Word("world", 1500, 2200),
                Word("today", 2500, 3000),
            ),
        )
        val cutWords = TranscriptEdit.deleteRange(words, 1, 2)
        val plan = TranscriptEdit.planCuts(cutWords, totalDurationMs = 3000)

        assertEquals(listOf(TimeRange(500, 1500)), plan.removedRanges)
        assertEquals(1000, plan.removedMs)
        assertEquals(2000, plan.totalOutputMs)
        assertEquals(2, plan.keptSegments.size)
        assertEquals(0, plan.keptSegments[0].outputStartMs)
        assertEquals(500, plan.keptSegments[0].outputEndMs)
        assertEquals(500, plan.keptSegments[1].outputStartMs)
        assertEquals(2000, plan.keptSegments[1].outputEndMs)

        assertNull(TranscriptEdit.remapTime(750, plan))
        assertEquals(500, TranscriptEdit.remapTime(1500, plan))
        assertEquals(listOf("Hello", "world", "today"), plan.remainingWords.map { it.text })
        assertEquals(listOf(0, 500, 1500), plan.remainingWords.map { it.startMs })
        assertEquals(listOf(500, 1200, 2000), plan.remainingWords.map { it.endMs })
    }

    @Test
    fun applyToSceneSplitsAndRippleShiftsVideoLayer() {
        val video = Layer(
            XmlNode(
                "shape",
                mapOf(
                    "id" to "7",
                    "startTime" to "0",
                    "endTime" to "3000",
                    "fillType" to "media",
                    "fillVideo" to "clip.mp4",
                    "inTime" to "0",
                    "outTime" to "3000",
                ),
            ),
        )
        val media = XmlNode("media", mapOf("uri" to "clip.mp4", "duration" to "5000000"))
        val scene = Scene(Scene.create("t", 1080, 1920, 30, 0).node.copy(children = listOf(media, video.node)))
        val words = TranscriptEdit.fromWords(
            listOf(
                Word("First", 0, 1000),
                Word("Cut", 1000, 2000),
                Word("Last", 2000, 3000),
            ),
        )
        val plan = TranscriptEdit.planCuts(TranscriptEdit.toggleWord(words, 1), totalDurationMs = 3000)
        var counter = 100L
        val updated = TranscriptEdit.applyToScene(scene, 7L, plan) { counter++ }

        assertEquals(2, updated.layers.size)
        val first = updated.layers[0]
        val second = updated.layers[1]
        assertEquals(0, first.startTime)
        assertEquals(1000, first.endTime)
        assertEquals("0", first.node["inTime"])
        assertEquals("1000", first.node["outTime"])
        assertEquals(1000, second.startTime)
        assertEquals(2000, second.endTime)
        assertEquals("2000", second.node["inTime"])
        assertEquals("3000", second.node["outTime"])
    }
}
