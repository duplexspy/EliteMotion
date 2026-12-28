package app.absentmotion.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class CurveLibraryTest {
    @Test fun packEncodeDecodeRoundTripPreservesCollectionsTagsAndCurves() {
        var cols = CurveLibrary.createCollection(emptyList(), "Smooth Moves", id = "smooth")
        cols = CurveLibrary.addCurve(cols, "smooth", "Snappy In", "cubicBezier 0.42 0 0.58 1", listOf("#Fast", "velocity", "FAST"), id = "c1")
        cols = CurveLibrary.addCurve(cols, "smooth", "Bounce Out", "bounce 1 0.5", listOf("playful"), id = "c2")
        val pack = CurvePack("Starter Pack", CurveLibrary.PACK_VERSION, cols)

        val json = CurveLibrary.encodePack(pack)
        val decoded = CurveLibrary.decodePack(json).getOrThrow()

        assertEquals("Starter Pack", decoded.name)
        assertEquals(1, decoded.version)
        assertEquals(1, decoded.collections.size)
        assertEquals("smooth", decoded.collections[0].id)
        assertEquals("Smooth Moves", decoded.collections[0].name)
        assertEquals(2, decoded.collections[0].curves.size)
        assertEquals(listOf("fast", "velocity"), decoded.collections[0].curves[0].tags)
        assertEquals("cubicBezier 0.42 0 0.58 1", decoded.collections[0].curves[0].easing)
        assertEquals("bounce 1 0.5", decoded.collections[0].curves[1].easing)
    }

    @Test fun rejectsMalformedAndMaliciousEasingStrings() {
        assertTrue(CurveLibrary.validEasing("cubicBezier 0.25 0.1 0.25 1"))
        assertTrue(CurveLibrary.validEasing("linear"))
        assertTrue(CurveLibrary.validEasing("reverse cubicBezier 0.4 0 0.2 1"))
        assertFalse(CurveLibrary.validEasing(""))
        assertFalse(CurveLibrary.validEasing("javascript:alert(1)"))
        assertFalse(CurveLibrary.validEasing("cubicBezier 0 0 1 1; DROP TABLE curves"))
        assertFalse(CurveLibrary.validEasing("cubicBezier NaN 0 1 1"))
        assertFalse(CurveLibrary.validEasing("cubicBezier Infinity 0 1 1"))
        assertFalse(CurveLibrary.validEasing("linear garbage"))
        assertFalse(CurveLibrary.validEasing("cubicBezier 0.1 0.2"))
        assertFalse(CurveLibrary.validEasing("cubicBezier " + "0 ".repeat(CurveLibrary.MAX_EASING_LENGTH)))

        val maliciousJson = """
            {
              "schema": "absentmotion.curves",
              "version": 1,
              "name": "Bad Pack",
              "collections": [
                {
                  "id": "bad",
                  "name": "Bad",
                  "curves": [
                    { "id": "ok", "name": "Ok", "easing": "cubicBezier 0 0 0.58 1" },
                    { "id": "evil", "name": "Evil", "easing": "cubicBezier 0 0 1 1; <script>" }
                  ]
                }
              ]
            }
        """.trimIndent()
        assertTrue(CurveLibrary.decodePack(maliciousJson, strict = true).isFailure)

        val lenient = CurveLibrary.decodePack(maliciousJson, strict = false).getOrThrow()
        assertEquals(1, lenient.collections[0].curves.size)
        assertEquals("ok", lenient.collections[0].curves[0].id)
    }

    @Test fun rejectsInvalidJsonSchemaAndVersion() {
        assertTrue(CurveLibrary.decodePack("not json").isFailure)
        assertTrue(CurveLibrary.decodePack("""{"schema":"wrong","version":1,"collections":[]}""").isFailure)
        assertTrue(CurveLibrary.decodePack("""{"schema":"absentmotion.curves","version":99,"collections":[]}""").isFailure)
        assertTrue(CurveLibrary.decodePack("""{"schema":"absentmotion.curves","version":1}""").isFailure)
    }

    @Test fun mergeDeduplicatesCurvesAndUnionsTags() {
        var base = CurveLibrary.createCollection(emptyList(), "Favorites", id = "fav-1")
        base = CurveLibrary.addCurve(base, "fav-1", "Ease Out", "cubicBezier 0 0 0.58 1", listOf("out"), id = "e1")

        var incoming = CurveLibrary.createCollection(emptyList(), "favorites", id = "fav-2")
        incoming = CurveLibrary.addCurve(incoming, "fav-2", "Duplicate Ease Out", "cubicBezier  0 0   0.58 1", listOf("smooth", "out"), id = "e2")
        incoming = CurveLibrary.addCurve(incoming, "fav-2", "Sharp In", "cubicBezier 0.9 0 1 1", listOf("in"), id = "e3")
        incoming = CurveLibrary.createCollection(incoming, "Transitions", id = "tr-1")
        incoming = CurveLibrary.addCurve(incoming, "tr-1", "Zoom", "cubicBezier 0.7 0 0.3 1", listOf("zoom"), id = "e4")

        val merged = CurveLibrary.merge(base, incoming)
        assertEquals(2, merged.size)
        assertEquals("Favorites", merged[0].name)
        assertEquals(2, merged[0].curves.size)
        assertEquals("Ease Out", merged[0].curves[0].name)
        assertEquals(listOf("out", "smooth"), merged[0].curves[0].tags)
        assertEquals("Transitions", merged[1].name)
        assertEquals(1, merged[1].curves.size)
    }

    @Test fun collectionRenameDeleteAndCurveMoveWork() {
        var cols = CurveLibrary.createCollection(emptyList(), "Inbox", id = "a")
        cols = CurveLibrary.createCollection(cols, "Archive", id = "b")
        cols = CurveLibrary.addCurve(cols, "a", "Pop", "elastic 1 0.3 0.2 0", listOf("ui"), id = "c1")

        cols = CurveLibrary.renameCollection(cols, "a", "Active")
        assertEquals("Active", cols.first { it.id == "a" }.name)

        cols = CurveLibrary.moveCurve(cols, "a", "b", "c1")
        assertTrue(cols.first { it.id == "a" }.curves.isEmpty())
        assertEquals(1, cols.first { it.id == "b" }.curves.size)

        cols = CurveLibrary.updateCurveTags(cols, "b", "c1", listOf("bounce", "#Spring"))
        assertEquals(listOf("bounce", "spring"), cols.first { it.id == "b" }.curves[0].tags)

        cols = CurveLibrary.renameCurve(cols, "b", "c1", "Spring Pop")
        assertEquals("Spring Pop", cols.first { it.id == "b" }.curves[0].name)

        val found = CurveLibrary.search(cols, "spring", tag = "bounce")
        assertEquals(1, found.size)
        assertEquals("Spring Pop", found[0].second.name)

        cols = CurveLibrary.deleteCollection(cols, "a")
        assertEquals(1, cols.size)
        assertEquals("b", cols[0].id)
    }

    @Test fun migratesFromFlatSavedCurvesFilteringDuplicatesAndInvalid() {
        val legacy = listOf(
            SavedCurve("Curve 1", "cubicBezier 0.42 0 0.58 1"),
            SavedCurve("Curve 2", "cubicBezier  0.42 0 0.58 1"),
            SavedCurve("Broken", "evil;cmd"),
            SavedCurve("Curve 3", "bounce 1 0.5"),
        )
        val migrated = CurveLibrary.migrateFromSavedCurves(legacy)
        assertEquals(1, migrated.size)
        assertEquals(CurveLibrary.DEFAULT_COLLECTION_NAME, migrated[0].name)
        assertEquals(2, migrated[0].curves.size)
        assertEquals("Curve 1", migrated[0].curves[0].name)
        assertEquals("Curve 3", migrated[0].curves[1].name)
        assertTrue(CurveLibrary.migrateFromSavedCurves(emptyList()).isEmpty())
    }

    @Test fun filePersistenceRoundTripWorks() {
        val dir = Files.createTempDirectory("curve_lib_test").toFile()
        try {
            val file = File(dir, CurveLibrary.FILE)
            var cols = CurveLibrary.createCollection(emptyList(), "Pack A", id = "pack-a")
            cols = CurveLibrary.addCurve(cols, "pack-a", "Linear", "linear", listOf("basic"), id = "l1")
            assertTrue(CurveLibrary.save(file, cols))
            val loaded = CurveLibrary.load(file)
            assertEquals(1, loaded.size)
            assertEquals("Linear", loaded[0].curves[0].name)
            assertEquals(listOf("basic"), loaded[0].curves[0].tags)
        } finally {
            dir.deleteRecursively()
        }
    }
}
