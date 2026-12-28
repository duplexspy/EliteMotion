package app.absentmotion.fonts

import app.absentmotion.library.mapFonts
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import java.net.URLEncoder
import java.util.Locale
import kotlin.math.abs
import kotlin.math.min

data class FontAliasCandidate(
    val targetXml: String,
    val family: String,
    val weight: Int,
    val italic: Boolean,
    val score: Int,
)

data class MissingFontItem(
    val rawFont: String,
    val family: String,
    val weight: Int,
    val italic: Boolean,
    val usageCount: Int,
    val daFontUrl: String,
    val googleFontsUrl: String,
    val openFontsUrl: String,
    val suggestions: List<FontAliasCandidate>,
)

data class MissingFontsReport(val items: List<MissingFontItem>) {
    val isEmpty: Boolean get() = items.isEmpty()
    val totalUsages: Int get() = items.sumOf { it.usageCount }
}

object MissingFonts {
    private val metadataNodes = setOf("media", "bookmark", "facepath", "stabpath")
    private val fontExtensionRegex = Regex("""\.(?:ttf|otf|woff2?|ttc)$""", RegexOption.IGNORE_CASE)
    private val styleSuffixRegex = Regex("""(?:[\s_-]+(?:thin|hairline|extralight|ultralight|light|regular|normal|book|medium|semibold|demibold|bold|extrabold|ultrabold|black|heavy|italic|oblique))+$""", RegexOption.IGNORE_CASE)
    private val separatorRegex = Regex("""[_-]+""")
    private val spacesRegex = Regex("""\s+""")

    fun parseFontRef(rawFont: String): FontName {
        val trimmed = rawFont.trim()
        if (trimmed.contains('?')) return FontName.parse(trimmed)
        val cleaned = cleanFamilyName(trimmed).ifEmpty { trimmed }
        return FontName("imported", cleaned)
    }

    fun cleanFamilyName(rawFont: String): String {
        val base = if (rawFont.contains('?')) FontName.parse(rawFont).family else rawFont.trim()
        val withoutExt = fontExtensionRegex.replace(base.substringAfterLast('/').substringAfterLast('\\'), "")
        return spacesRegex.replace(separatorRegex.replace(withoutExt, " "), " ").trim()
    }

    fun baseFamilyKey(name: String): String {
        val withoutExt = fontExtensionRegex.replace(name.substringAfterLast('/').substringAfterLast('\\'), "")
        val stripped = styleSuffixRegex.replace(withoutExt, "").trim()
        return GoogleFonts.key(stripped.ifEmpty { withoutExt })
    }

    fun fontUsages(root: XmlNode): Map<String, Int> {
        val counts = LinkedHashMap<String, Int>()
        fun walk(node: XmlNode) {
            if (node.name in metadataNodes) return
            val font = node["font"]?.trim()
            if (!font.isNullOrEmpty()) {
                counts[font] = (counts[font] ?: 0) + 1
            }
            for (child in node.children) walk(child)
        }
        walk(root)
        return counts
    }

    fun scan(
        root: XmlNode,
        installedFonts: Set<String> = emptySet(),
        bundledAssets: Set<String> = emptySet(),
        localAliases: List<FontName> = emptyList(),
        suggestionLimit: Int = 5,
        resolvedCheck: ((String) -> Boolean)? = null,
    ): MissingFontsReport {
        val installedExact = installedFonts
        val installedKeys = installedFonts.mapTo(HashSet()) { raw ->
            val parsed = parseFontRef(raw)
            GoogleFonts.key(cleanFamilyName(parsed.family))
        }
        val installedBaseKeys = installedFonts.mapTo(HashSet()) { raw ->
            baseFamilyKey(parseFontRef(raw).family)
        }
        val bundledKeys = bundledAssets.mapTo(HashSet()) { asset ->
            val folder = asset.substringBefore('/')
            GoogleFonts.key(folder)
        }

        val usages = fontUsages(root)
        val missing = ArrayList<MissingFontItem>()
        for ((raw, count) in usages) {
            if (resolvedCheck?.invoke(raw) == true) continue
            val parsed = parseFontRef(raw)
            val familyKey = GoogleFonts.key(cleanFamilyName(parsed.family))
            val baseKey = baseFamilyKey(parsed.family)
            val inInstalled = raw in installedExact ||
                (familyKey.isNotEmpty() && familyKey in installedKeys) ||
                (baseKey.isNotEmpty() && baseKey in installedBaseKeys)
            val inBundled = BundledFonts.pick(parsed, bundledAssets, exact = false) != null ||
                (parsed.source != "imported" && familyKey.isNotEmpty() && familyKey in bundledKeys) ||
                (baseKey.isNotEmpty() && baseKey in bundledKeys)
            if (inInstalled || inBundled) continue

            val displayFamily = cleanFamilyName(raw).ifEmpty { parsed.family }
            missing += MissingFontItem(
                rawFont = raw,
                family = displayFamily,
                weight = parsed.weight,
                italic = parsed.italic,
                usageCount = count,
                daFontUrl = daFontSearchUrl(displayFamily),
                googleFontsUrl = googleFontsSearchUrl(displayFamily),
                openFontsUrl = openFontsSearchUrl(displayFamily),
                suggestions = rankAliases(parsed, localAliases, suggestionLimit),
            )
        }
        return MissingFontsReport(missing)
    }

    fun daFontSearchUrl(family: String): String = daFontUrl(cleanFamilyName(family))

    fun googleFontsSearchUrl(family: String): String {
        val query = cleanFamilyName(family)
        return if (query.isEmpty()) "https://fonts.google.com/"
        else "https://fonts.google.com/?query=" + URLEncoder.encode(query, "UTF-8")
    }

    fun openFontsSearchUrl(family: String): String {
        val query = cleanFamilyName(family)
        return if (query.isEmpty()) "https://fontlibrary.org/"
        else "https://fontlibrary.org/en/search?q=" + URLEncoder.encode(query, "UTF-8")
    }

    fun rankAliases(target: FontName, candidates: List<FontName>, limit: Int = 5): List<FontAliasCandidate> {
        if (limit <= 0 || candidates.isEmpty()) return emptyList()
        val targetClean = cleanFamilyName(target.family).lowercase(Locale.ROOT)
        val targetKey = GoogleFonts.key(targetClean)
        val targetBase = baseFamilyKey(target.family)
        val targetTokens = targetClean.split(spacesRegex).filter { it.isNotEmpty() }.toSet()

        val scored = candidates.distinctBy { it.xml }.mapNotNull { candidate ->
            val candClean = cleanFamilyName(candidate.family).lowercase(Locale.ROOT)
            val candKey = GoogleFonts.key(candClean)
            val candBase = baseFamilyKey(candidate.family)
            if (candKey.isEmpty()) return@mapNotNull null

            val baseScore = when {
                targetKey.isNotEmpty() && candKey == targetKey -> 100
                targetBase.isNotEmpty() && candBase == targetBase -> 90
                targetBase.length >= 3 && (candBase.startsWith(targetBase) || targetBase.startsWith(candBase)) -> 70
                else -> {
                    val candTokens = candClean.split(spacesRegex).filter { it.isNotEmpty() }.toSet()
                    val overlap = targetTokens.intersect(candTokens).size
                    val union = targetTokens.union(candTokens).size
                    val tokenScore = if (union > 0) (overlap * 65) / union else 0
                    val dist = levenshtein(targetBase.ifEmpty { targetKey }, candBase.ifEmpty { candKey })
                    val maxLen = maxOf(targetBase.length, candBase.length, targetKey.length, candKey.length, 1)
                    val simScore = ((maxLen - dist) * 60) / maxLen
                    maxOf(tokenScore, simScore)
                }
            }
            if (baseScore < 20) return@mapNotNull null

            val weightPenalty = min(10, abs(candidate.weight - target.weight) / 100)
            val italicBonus = if (candidate.italic == target.italic) 5 else 0
            val total = (baseScore + italicBonus - weightPenalty).coerceIn(1, 115)
            FontAliasCandidate(candidate.xml, candidate.family, candidate.weight, candidate.italic, total)
        }
        return scored.sortedWith(compareByDescending<FontAliasCandidate> { it.score }.thenBy { it.family.lowercase(Locale.ROOT) }).take(limit)
    }

    fun replaceFonts(root: XmlNode, mapping: Map<String, String>): XmlNode =
        if (mapping.isEmpty()) root else root.mapFonts(mapping)

    fun replaceFonts(scene: Scene, mapping: Map<String, String>): Scene =
        if (mapping.isEmpty()) scene else Scene(replaceFonts(scene.node, mapping))

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val curr = IntArray(b.length + 1)
        for (i in a.indices) {
            curr[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                curr[j + 1] = min(min(curr[j] + 1, prev[j + 1] + 1), prev[j] + cost)
            }
            curr.copyInto(prev)
        }
        return prev[b.length]
    }
}
