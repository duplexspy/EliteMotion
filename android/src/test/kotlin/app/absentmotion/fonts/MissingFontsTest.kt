package app.absentmotion.fonts

import app.absentmotion.model.XmlNode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MissingFontsTest {
    private fun sampleTree(): XmlNode = XmlNode(
        "scene",
        mapOf("title" to "Font Test"),
        listOf(
            XmlNode("media", mapOf("uri" to "content://m/1", "font" to "ShouldIgnoreMedia")),
            XmlNode("text", mapOf("id" to "1", "font" to "googlefonts?name=Roboto&weight=400")),
            XmlNode("text", mapOf("id" to "2", "font" to "imported?name=Cool_Display-Bold.ttf")),
            XmlNode(
                "embedScene",
                mapOf("id" to "3"),
                listOf(
                    XmlNode(
                        "scene",
                        emptyMap(),
                        listOf(
                            XmlNode("text", mapOf("id" to "4", "font" to "imported?name=Cool_Display-Bold.ttf")),
                            XmlNode("text", mapOf("id" to "5", "font" to "BebasNeue")),
                            XmlNode("text", mapOf("id" to "6", "font" to "googlefonts?name=Montserrat&weight=700&italic=1")),
                        ),
                    ),
                ),
            ),
        ),
    )

    @Test fun scansNestedLayersForDistinctUnresolvedFontsAndCountsUsages() {
        val usages = MissingFonts.fontUsages(sampleTree())
        assertFalse(usages.containsKey("ShouldIgnoreMedia"))
        assertEquals(2, usages["imported?name=Cool_Display-Bold.ttf"])
        assertEquals(1, usages["BebasNeue"])
        assertEquals(1, usages["googlefonts?name=Roboto&weight=400"])
        assertEquals(1, usages["googlefonts?name=Montserrat&weight=700&italic=1"])

        val report = MissingFonts.scan(
            root = sampleTree(),
            installedFonts = setOf("googlefonts?name=Montserrat&weight=400"),
            bundledAssets = setOf("Roboto/Roboto-Regular.ttf"),
        )
        assertEquals(2, report.items.size)
        assertEquals(3, report.totalUsages)
        val families = report.items.map { it.family }.toSet()
        assertTrue("Cool Display Bold" in families)
        assertTrue("BebasNeue" in families)
    }

    @Test fun handlesBareFontNamesWithoutFallingBackToRoboto() {
        val parsed = MissingFonts.parseFontRef("BebasNeue")
        assertEquals("BebasNeue", parsed.family)
        assertEquals("Cool Display", MissingFonts.cleanFamilyName("imported?name=Cool_Display.ttf"))
    }

    @Test fun buildsEncodedSearchUrlsForAllThreeProviders() {
        val da = MissingFonts.daFontSearchUrl("Cool Display")
        val gf = MissingFonts.googleFontsSearchUrl("Cool Display")
        val of = MissingFonts.openFontsSearchUrl("Cool Display")
        assertTrue(da.startsWith("https://www.dafont.com/search.php?q="))
        assertTrue("Cool+Display" in da)
        assertTrue(gf.startsWith("https://fonts.google.com/?query="))
        assertTrue("Cool+Display" in gf)
        assertTrue(of.startsWith("https://fontlibrary.org/en/search?q="))
        assertTrue("Cool+Display" in of)
    }

    @Test fun ranksLocalAliasesWithExactMatchAndStyleTieBreaking() {
        val target = FontName("googlefonts", "Montserrat-Bold.ttf", weight = 700, italic = true)
        val candidates = listOf(
            FontName("googlefonts", "Arial", weight = 400),
            FontName("googlefonts", "Montserrat", weight = 400, italic = false),
            FontName("googlefonts", "Montserrat", weight = 700, italic = true),
            FontName("googlefonts", "Montserrat Alternates", weight = 700, italic = false),
        )
        val ranked = MissingFonts.rankAliases(target, candidates, limit = 3)
        assertEquals(3, ranked.size)
        assertEquals("Montserrat", ranked[0].family)
        assertEquals(700, ranked[0].weight)
        assertTrue(ranked[0].italic)
        assertTrue(ranked[0].score > ranked[1].score)
        assertTrue(ranked.none { it.family == "Arial" })
    }

    @Test fun bulkReplacesFontsAcrossNestedXmlTree() {
        val mapping = mapOf(
            "imported?name=Cool_Display-Bold.ttf" to "googlefonts?name=Oswald&weight=700",
            "BebasNeue" to "googlefonts?name=Anton&weight=400",
        )
        val replaced = MissingFonts.replaceFonts(sampleTree(), mapping)
        val after = MissingFonts.fontUsages(replaced)
        assertFalse(after.containsKey("imported?name=Cool_Display-Bold.ttf"))
        assertFalse(after.containsKey("BebasNeue"))
        assertEquals(2, after["googlefonts?name=Oswald&weight=700"])
        assertEquals(1, after["googlefonts?name=Anton&weight=400"])
        assertEquals(1, after["googlefonts?name=Roboto&weight=400"])
        assertEquals(1, after["googlefonts?name=Montserrat&weight=700&italic=1"])
    }
}
