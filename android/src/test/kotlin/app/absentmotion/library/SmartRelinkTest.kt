package app.absentmotion.library

import app.absentmotion.model.MediaDeclaration
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class SmartRelinkTest {
    private fun media(
        uri: String,
        filename: String = "",
        title: String = "",
        size: Long = -1L,
        durationUs: Long = -1L,
        type: String = "",
    ): MediaDeclaration {
        val attrs = linkedMapOf("uri" to uri)
        if (filename.isNotEmpty()) attrs["filename"] = filename
        if (title.isNotEmpty()) attrs["title"] = title
        if (size >= 0L) attrs["size"] = size.toString()
        if (durationUs >= 0L) attrs["duration"] = durationUs.toString()
        if (type.isNotEmpty()) attrs["type"] = type
        return MediaDeclaration(XmlNode("media", attrs))
    }

    @Test fun normalizesWindowsAndPosixPaths() {
        assertEquals("C:/Users/Editor/Clips/intro.mp4", SmartRelink.normalizePath("  C:\\Users\\Editor\\\\Clips\\intro.mp4  "))
        assertEquals("intro.mp4", SmartRelink.baseName("C:\\Users\\Editor\\Clips\\intro.mp4"))
        assertEquals("clips", SmartRelink.parentSegment("C:\\Users\\Editor\\Clips\\intro.mp4"))
        assertEquals("myclip", SmartRelink.normalizedStem("My_Clip (1).MP4"))
        assertEquals("myclip", SmartRelink.normalizedStem("my-clip_copy.mp4"))
    }

    @Test fun matchesExactNameAndSizeBeforeLowerTiers() {
        val missing = listOf(media("content://old/1", filename = "shot01.mp4", size = 5000L))
        val entries = listOf(
            RelinkEntry("file:///a/SHOT01.mp4", "/a/SHOT01.mp4", "SHOT01.mp4", size = 5000L),
            RelinkEntry("file:///b/shot01.mp4", "/b/shot01.mp4", "shot01.mp4", size = 5000L),
            RelinkEntry("file:///c/shot01.mp4", "/c/shot01.mp4", "shot01.mp4", size = 9999L),
        )
        val report = SmartRelink.match(missing, entries)
        assertEquals(1, report.matches.size)
        assertEquals(0, report.unmatched.size)
        assertEquals("file:///b/shot01.mp4", report.matches[0].candidate.uri)
        assertEquals(RelinkTier.ExactNameAndSize, report.matches[0].tier)
        assertEquals(100, report.matches[0].confidence)
        assertFalse(report.matches[0].ambiguous)
    }

    @Test fun matchesWhenXmlOmitsSizeOrUsesCaseMismatch() {
        val missing = listOf(
            media("content://old/1", filename = "C:\\Footage\\Hero_Cut.MOV", size = 0L),
            media("content://old/2", title = "logo_dark.png"),
        )
        val entries = listOf(
            RelinkEntry("file:///media/hero_cut.mov", "/media/hero_cut.mov", "hero_cut.mov", size = 2048L),
            RelinkEntry("file:///media/LOGO_DARK.PNG", "/media/LOGO_DARK.PNG", "LOGO_DARK.PNG", size = 1024L),
        )
        val report = SmartRelink.match(missing, entries)
        assertEquals(2, report.matches.size)
        assertEquals(RelinkTier.ExactNameCaseInsensitive, report.matches[0].tier)
        assertEquals(90, report.matches[0].confidence)
        assertEquals("file:///media/LOGO_DARK.PNG", report.matches[1].candidate.uri)
        assertTrue(report.unmatched.isEmpty())
    }

    @Test fun matchesNormalizedStemAndUniquePrefix() {
        val missing = listOf(
            media("content://old/1", filename = "Summer_Vlog (1).mp4"),
            media("content://old/2", filename = "broll_sunset.mp4"),
        )
        val entries = listOf(
            RelinkEntry("file:///x/summer-vlog.MP4", "/x/summer-vlog.MP4", "summer-vlog.MP4", size = 3000L),
            RelinkEntry("file:///x/broll_sunset_final_grade.mp4", "/x/broll_sunset_final_grade.mp4", "broll_sunset_final_grade.mp4", size = 8000L),
        )
        val report = SmartRelink.match(missing, entries)
        assertEquals(2, report.matches.size)
        assertEquals(RelinkTier.NormalizedStemAndExt, report.matches[0].tier)
        assertEquals(75, report.matches[0].confidence)
        assertEquals(RelinkTier.UniqueExtensionPrefix, report.matches[1].tier)
        assertEquals(55, report.matches[1].confidence)
    }

    @Test fun disambiguatesDuplicatesBySizeDurationAndParentFolder() {
        val byDurationMissing = listOf(media("content://old/1", filename = "clip.mp4", durationUs = 4_000_000L))
        val durationEntries = listOf(
            RelinkEntry("file:///a/clip.mp4", "/a/clip.mp4", "clip.mp4", size = 1000L, durationMs = 2000L),
            RelinkEntry("file:///b/clip.mp4", "/b/clip.mp4", "clip.mp4", size = 1000L, durationMs = 4020L),
        )
        val durationReport = SmartRelink.match(byDurationMissing, durationEntries)
        assertEquals("file:///b/clip.mp4", durationReport.matches[0].candidate.uri)
        assertFalse(durationReport.matches[0].ambiguous)

        val byParentMissing = listOf(media("content://old/2", filename = "D:\\Day2\\take.mp4"))
        val parentEntries = listOf(
            RelinkEntry("file:///day1/take.mp4", "/day1/take.mp4", "take.mp4", size = 1000L),
            RelinkEntry("file:///day2/take.mp4", "/day2/take.mp4", "take.mp4", size = 1000L),
        )
        val parentReport = SmartRelink.match(byParentMissing, parentEntries)
        assertEquals("file:///day2/take.mp4", parentReport.matches[0].candidate.uri)
        assertFalse(parentReport.matches[0].ambiguous)

        val stillAmbiguous = SmartRelink.match(
            listOf(media("content://old/3", filename = "dup.png")),
            listOf(
                RelinkEntry("file:///a/dup.png", "/a/dup.png", "dup.png", size = 500L),
                RelinkEntry("file:///b/dup.png", "/b/dup.png", "dup.png", size = 600L),
            ),
        )
        assertTrue(stillAmbiguous.matches[0].ambiguous)
        assertEquals(80, stillAmbiguous.matches[0].confidence)
    }

    @Test fun rejectsIncompatibleKindsAndReportsUnmatched() {
        val missing = listOf(
            media("content://old/1", filename = "missing_audio.wav", type = "audio/wav"),
            media("content://old/2"),
            media("content://old/3", filename = "nope.mp4"),
        )
        val entries = listOf(
            RelinkEntry("file:///a/missing_audio.wav", "/a/missing_audio.wav", "missing_audio.wav", kind = "image"),
        )
        val report = SmartRelink.match(missing, entries)
        assertTrue(report.matches.isEmpty())
        assertEquals(3, report.unmatched.size)
    }

    @Test fun indexesFolderRecursivelyAndAppliesToScene() {
        val root = Files.createTempDirectory("smart_relink_test").toFile()
        try {
            val sub = File(root, "nested/clips").apply { mkdirs() }
            val clip = File(sub, "Intro_Cut.mp4").apply { writeBytes(ByteArray(256)) }
            File(sub, "notes.txt").writeText("ignore me")

            val indexed = SmartRelink.indexFolder(root)
            assertEquals(1, indexed.size)
            assertEquals("Intro_Cut.mp4", indexed[0].name)
            assertEquals(256L, indexed[0].size)

            val scene = Scene.create("Test", 1080, 1920, 30, 0).withMedia(
                MediaDeclaration(XmlNode("media", mapOf("uri" to "content://old/99", "filename" to "intro_cut.mp4", "missing" to "true"))),
            )
            val layer = XmlNode("shape", mapOf("id" to "1", "fillType" to "media", "fillVideo" to "content://old/99"))
            val withLayer = Scene(scene.node.copy(children = scene.node.children + layer))

            val report = SmartRelink.relinkFolder(withLayer, setOf("content://old/99"), root)
            assertEquals(1, report.matches.size)
            val applied = report.applyTo(withLayer)
            val newUri = clip.toURI().toString()
            val updatedMedia = applied.media(newUri)
            assertTrue(updatedMedia != null)
            assertEquals(256L, updatedMedia?.size)
            assertEquals("video/mp4", updatedMedia?.type)
            assertFalse(applied.isMissing(newUri))
        } finally {
            root.deleteRecursively()
        }
    }
}
