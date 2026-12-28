package app.absentmotion.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class ProjectMetaTest {
    @Test fun tagNormalizationHandlesCasePrefixControlCharsAndDuplicates() {
        val tags = ProjectMetaStore.normalizeTags(
            listOf(" #Client ", "CLIENT", "music\u0007edit", "", "   ", "amv", "reel"),
        )
        assertEquals(listOf("client", "music edit", "amv", "reel"), tags)

        val longTag = "a".repeat(ProjectMetaStore.MAX_TAG_LENGTH + 15)
        assertEquals(ProjectMetaStore.MAX_TAG_LENGTH, ProjectMetaStore.normalizeTag(longTag).length)

        val many = (1..30).map { "tag$it" }
        assertEquals(ProjectMetaStore.MAX_TAGS, ProjectMetaStore.normalizeTags(many).size)
    }

    @Test fun andOrTagFilteringMatchesExpectedProjects() {
        val p1 = ProjectMeta("p1", tags = listOf("amv", "client", "2026"))
        val p2 = ProjectMeta("p2", tags = listOf("amv", "personal"))
        val p3 = ProjectMeta("p3", tags = listOf("reel"))
        val list = listOf(p1, p2, p3)

        assertEquals(list, ProjectMetaStore.filterByTags(list, emptyList(), TagQueryMode.AND) { it })
        assertEquals(listOf(p1), ProjectMetaStore.filterByTags(list, listOf("#AMV", "client"), TagQueryMode.AND) { it })
        assertEquals(listOf(p1, p2), ProjectMetaStore.filterByTags(list, listOf("amv"), TagQueryMode.OR) { it })
        assertEquals(listOf(p1, p3), ProjectMetaStore.filterByTags(list, listOf("client", "reel"), TagQueryMode.OR) { it })
        assertFalse(ProjectMetaStore.matchesTags(null, listOf("amv"), TagQueryMode.OR))
        assertTrue(ProjectMetaStore.matchesTags(null, emptyList(), TagQueryMode.AND))
    }

    @Test fun pinFirstSortingPreservesFallbackOrderWithinGroups() {
        val items = listOf("a", "b", "c", "d")
        val map = mapOf(
            "b" to ProjectMeta("b", pinned = true),
            "d" to ProjectMeta("d", pinned = true),
        )
        val sorted = ProjectMetaStore.sortPinFirst(items, { it }, map, compareBy { it })
        assertEquals(listOf("b", "d", "a", "c"), sorted)
    }

    @Test fun noteCappingPreservesNewlinesAndStripsControlCharacters() {
        val clean = ProjectMetaStore.capNotes("line1\r\nline2\u0000end   ")
        assertEquals("line1\nline2end", clean)

        val oversized = "x".repeat(ProjectMetaStore.MAX_NOTE_LENGTH + 250)
        assertEquals(ProjectMetaStore.MAX_NOTE_LENGTH, ProjectMetaStore.capNotes(oversized).length)

        val prefix = "a".repeat(ProjectMetaStore.MAX_NOTE_LENGTH - 1)
        val withSurrogate = prefix + "\uD83D\uDE80"
        val capped = ProjectMetaStore.capNotes(withSurrogate)
        assertEquals(ProjectMetaStore.MAX_NOTE_LENGTH - 1, capped.length)
    }

    @Test fun storyboardFramesNormalizeOrderTimeAndDeduplicate() {
        val normalized = ProjectMetaStore.normalizeFrames(
            listOf(
                StoryboardFrame(3000, "Drop"),
                StoryboardFrame(-100, "Intro"),
                StoryboardFrame(1500, "Build"),
                StoryboardFrame(1500, "Build v2"),
            ),
        )
        assertEquals(3, normalized.size)
        assertEquals(0, normalized[0].timeMs)
        assertEquals("Intro", normalized[0].label)
        assertEquals(1500, normalized[1].timeMs)
        assertEquals("Build v2", normalized[1].label)
        assertEquals(3000, normalized[2].timeMs)
    }

    @Test fun jsonRoundTripPersistenceAndOrphanCleanupWork() {
        var map = emptyMap<String, ProjectMeta>()
        map = ProjectMetaStore.updated(
            map,
            ProjectMeta(
                id = "live-1",
                tags = listOf("Client", "#Short"),
                notes = "Final color pass",
                pinned = true,
                colorLabel = ColorLabel.Blue,
                storyboardFrames = listOf(StoryboardFrame(0, "Open"), StoryboardFrame(2500, "Beat")),
            ),
        )
        map = ProjectMetaStore.updated(
            map,
            ProjectMeta(id = "orphan-1", pinned = true, notes = "Delete me"),
        )
        map = ProjectMetaStore.updated(map, ProjectMetaStore.empty("empty-1"))
        assertFalse("empty-1" in map)

        val encoded = ProjectMetaStore.encode(map)
        val decoded = ProjectMetaStore.decode(encoded)
        assertEquals(2, decoded.size)
        val live = decoded.getValue("live-1")
        assertTrue(live.pinned)
        assertEquals(ColorLabel.Blue, live.colorLabel)
        assertEquals(listOf("client", "short"), live.tags)
        assertEquals("Final color pass", live.notes)
        assertEquals(2, live.storyboardFrames.size)

        val cleaned = ProjectMetaStore.cleanupOrphans(decoded, setOf("live-1"))
        assertEquals(setOf("live-1"), cleaned.keys)

        val dir = Files.createTempDirectory("project_meta_test").toFile()
        try {
            val file = File(dir, ProjectMetaStore.FILE)
            assertTrue(ProjectMetaStore.save(file, cleaned))
            val loaded = ProjectMetaStore.load(file)
            assertEquals(cleaned, loaded)
        } finally {
            dir.deleteRecursively()
        }
    }
}
