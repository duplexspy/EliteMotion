package app.absentmotion.library

import app.absentmotion.model.MediaDeclaration
import app.absentmotion.model.Scene
import app.absentmotion.model.replaceMedia
import java.io.File
import java.nio.file.Files
import java.util.Locale
import kotlin.math.abs

enum class RelinkTier(val confidence: Int, val label: String) {
    ExactNameAndSize(100, "Exact name & size"),
    ExactNameCaseInsensitive(90, "Exact name"),
    NormalizedStemAndExt(75, "Normalized name"),
    UniqueExtensionPrefix(55, "Prefix match"),
}

data class RelinkEntry(
    val uri: String,
    val path: String,
    val name: String,
    val size: Long = -1L,
    val durationMs: Long = -1L,
    val kind: String? = SmartRelink.kindOf(name),
)

data class RelinkMatch(
    val media: MediaDeclaration,
    val candidate: RelinkEntry,
    val tier: RelinkTier,
    val confidence: Int,
    val ambiguous: Boolean = false,
)

data class SmartRelinkReport(
    val matches: List<RelinkMatch>,
    val unmatched: List<MediaDeclaration>,
    val scannedFiles: Int,
) {
    fun acceptedMatches(minConfidence: Int = 0): List<RelinkMatch> =
        matches.filter { it.confidence >= minConfidence }

    fun applyTo(
        scene: Scene,
        selected: Set<String> = matches.map { it.media.uri }.toSet(),
    ): Scene = matches.fold(scene) { acc, match ->
        if (match.media.uri !in selected || acc.media(match.media.uri) == null) {
            acc
        } else {
            val updatedNode = match.media.node
                .with("uri", match.candidate.uri)
                .with("missing", null)
                .let { node ->
                    if (match.candidate.name.isNotEmpty()) node.with("filename", match.candidate.name) else node
                }
                .let { node ->
                    if (match.media.size <= 0L && match.candidate.size > 0L) node.with("size", match.candidate.size.toString()) else node
                }
                .let { node ->
                    if (match.media.duration <= 0L && match.candidate.durationMs > 0L) node.with("duration", (match.candidate.durationMs * 1000L).toString()) else node
                }
                .let { node ->
                    val mime = SmartRelink.mimeOf(match.candidate.name)
                    if (match.media.type.isEmpty() && mime != null) node.with("type", mime) else node
                }
            acc.replaceMedia(match.media.uri, MediaDeclaration(updatedNode), dropMarks = false)
        }
    }
}

object SmartRelink {
    private val imageMimes = mapOf(
        "png" to "image/png",
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "bmp" to "image/bmp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "svg" to "image/svg+xml",
    )
    private val copySuffixRegex = Regex("""(?:[ _-]+copy|\s*\(\d+\)|\s*\[\d+])+$""")
    private val separatorRegex = Regex("""[^a-z0-9]+""")
    private val repeatSlashRegex = Regex("""/+""")
    private val schemeRegex = Regex("""^([A-Za-z][A-Za-z0-9+.-]*://+)(.*)$""")

    fun normalizePath(raw: String): String {
        val trimmed = raw.trim().replace('\\', '/')
        val scheme = schemeRegex.matchEntire(trimmed)
        return if (scheme != null) {
            scheme.groupValues[1] + repeatSlashRegex.replace(scheme.groupValues[2], "/")
        } else {
            repeatSlashRegex.replace(trimmed, "/")
        }
    }

    fun baseName(raw: String): String =
        normalizePath(raw).trimEnd('/').substringAfterLast('/')

    fun parentSegment(raw: String): String {
        val normalized = normalizePath(raw).trimEnd('/')
        val slash = normalized.lastIndexOf('/')
        if (slash <= 0) return ""
        return normalized.substring(0, slash).substringAfterLast('/').lowercase(Locale.ROOT)
    }

    fun extensionOf(name: String): String =
        baseName(name).substringAfterLast('.', "").lowercase(Locale.ROOT)

    fun normalizedStem(name: String): String {
        val file = baseName(name)
        val dot = file.lastIndexOf('.')
        val stem = (if (dot > 0) file.substring(0, dot) else file).lowercase(Locale.ROOT).trim()
        val stripped = copySuffixRegex.replace(stem, "").trim()
        return separatorRegex.replace(stripped.ifEmpty { stem }, "")
    }

    fun kindOf(name: String): String? = when (extensionOf(name)) {
        in MediaFiles.videos -> "video"
        in imageMimes -> "image"
        in MediaFiles.sounds -> "audio"
        else -> null
    }

    fun mimeOf(name: String): String? {
        val ext = extensionOf(name)
        return MediaFiles.videos[ext] ?: MediaFiles.sounds[ext] ?: imageMimes[ext]
    }

    fun lookupKind(media: MediaDeclaration): String? = when {
        media.type.startsWith("video") -> "video"
        media.type.startsWith("image") -> "image"
        media.type.startsWith("audio") -> "audio"
        else -> kindOf(baseName(media.filename.ifEmpty { media.title }))
    }

    fun durationMsOf(media: MediaDeclaration): Long =
        if (media.duration >= 1000L) media.duration / 1000L else -1L

    fun indexFolder(root: File, maxDepth: Int = 12, maxFiles: Int = 50_000): List<RelinkEntry> {
        if (!root.exists() || !root.isDirectory) return emptyList()
        val results = ArrayList<RelinkEntry>()
        val visitedDirs = HashSet<String>()
        fun walk(dir: File, depth: Int) {
            if (depth > maxDepth || results.size >= maxFiles) return
            val canonical = runCatching { dir.canonicalPath }.getOrNull() ?: return
            if (!visitedDirs.add(canonical)) return
            val children = dir.listFiles()?.sortedBy { it.name.lowercase(Locale.ROOT) } ?: return
            for (child in children) {
                if (results.size >= maxFiles) return
                val isLink = runCatching { Files.isSymbolicLink(child.toPath()) }.getOrDefault(false)
                if (isLink) continue
                if (child.isDirectory) {
                    walk(child, depth + 1)
                } else if (child.isFile) {
                    val kind = kindOf(child.name) ?: continue
                    val normalized = normalizePath(child.absolutePath)
                    results += RelinkEntry(
                        uri = child.toURI().toString(),
                        path = normalized,
                        name = child.name,
                        size = child.length(),
                        durationMs = -1L,
                        kind = kind,
                    )
                }
            }
        }
        walk(root, 0)
        return results
    }

    fun match(missing: List<MediaDeclaration>, entries: List<RelinkEntry>): SmartRelinkReport {
        val byExact = entries.groupBy { it.name }
        val byLower = entries.groupBy { it.name.lowercase(Locale.ROOT) }
        val byStemExt = entries.groupBy { Pair(normalizedStem(it.name), extensionOf(it.name)) }
        val byExt = entries.groupBy { extensionOf(it.name) }

        val matches = ArrayList<RelinkMatch>()
        val unmatched = ArrayList<MediaDeclaration>()

        for (media in missing) {
            val found = matchOne(media, byExact, byLower, byStemExt, byExt)
            if (found != null) matches += found else unmatched += media
        }
        return SmartRelinkReport(matches, unmatched, entries.size)
    }

    fun matchScene(scene: Scene, missingUris: Set<String>, entries: List<RelinkEntry>): SmartRelinkReport {
        val missing = missingUris.mapNotNull { uri ->
            scene.media(uri) ?: MediaDeclaration(app.absentmotion.model.XmlNode("media", mapOf("uri" to uri)))
        }
        return match(missing, entries)
    }

    fun relinkFolder(scene: Scene, missingUris: Set<String>, root: File): SmartRelinkReport =
        matchScene(scene, missingUris, indexFolder(root))

    private fun matchOne(
        media: MediaDeclaration,
        byExact: Map<String, List<RelinkEntry>>,
        byLower: Map<String, List<RelinkEntry>>,
        byStemExt: Map<Pair<String, String>, List<RelinkEntry>>,
        byExt: Map<String, List<RelinkEntry>>,
    ): RelinkMatch? {
        val rawPath = media.filename.ifEmpty { media.title }.ifEmpty {
            if (media.uri.contains("://")) "" else media.uri
        }
        val targetName = baseName(rawPath)
        if (targetName.isEmpty()) return null
        val targetLower = targetName.lowercase(Locale.ROOT)
        val targetExt = extensionOf(targetName)
        val targetStem = normalizedStem(targetName)
        val targetKind = lookupKind(media)
        val targetSize = media.size
        val targetDurationMs = durationMsOf(media)
        val targetParent = parentSegment(rawPath)

        fun compatible(pool: List<RelinkEntry>): List<RelinkEntry> =
            if (targetKind == null) pool else pool.filter { it.kind == null || it.kind == targetKind }

        if (targetSize > 0L) {
            val exactSizePool = compatible(byExact[targetName].orEmpty()).filter { it.size == targetSize }
            pickBest(exactSizePool, targetSize, targetDurationMs, targetParent)?.let { (entry, amb) ->
                val score = if (amb) (RelinkTier.ExactNameAndSize.confidence - 10) else RelinkTier.ExactNameAndSize.confidence
                return RelinkMatch(media, entry, RelinkTier.ExactNameAndSize, score, amb)
            }
            val lowerSizePool = compatible(byLower[targetLower].orEmpty()).filter { it.size == targetSize }
            pickBest(lowerSizePool, targetSize, targetDurationMs, targetParent)?.let { (entry, amb) ->
                val base = RelinkTier.ExactNameCaseInsensitive.confidence + 5
                return RelinkMatch(media, entry, RelinkTier.ExactNameCaseInsensitive, if (amb) base - 10 else base, amb)
            }
        }

        val lowerPool = compatible(byLower[targetLower].orEmpty())
        pickBest(lowerPool, targetSize, targetDurationMs, targetParent)?.let { (entry, amb) ->
            val score = if (amb) (RelinkTier.ExactNameCaseInsensitive.confidence - 10) else RelinkTier.ExactNameCaseInsensitive.confidence
            return RelinkMatch(media, entry, RelinkTier.ExactNameCaseInsensitive, score, amb)
        }

        if (targetStem.isNotEmpty() && targetExt.isNotEmpty()) {
            val stemPool = compatible(byStemExt[Pair(targetStem, targetExt)].orEmpty())
            pickBest(stemPool, targetSize, targetDurationMs, targetParent)?.let { (entry, amb) ->
                val score = if (amb) (RelinkTier.NormalizedStemAndExt.confidence - 10) else RelinkTier.NormalizedStemAndExt.confidence
                return RelinkMatch(media, entry, RelinkTier.NormalizedStemAndExt, score, amb)
            }
        }

        if (targetStem.length >= 3 && targetExt.isNotEmpty()) {
            val prefixPool = compatible(byExt[targetExt].orEmpty()).filter { entry ->
                val candidateStem = normalizedStem(entry.name)
                candidateStem.length >= 3 && (candidateStem.startsWith(targetStem) || targetStem.startsWith(candidateStem))
            }
            pickBest(prefixPool, targetSize, targetDurationMs, targetParent)?.let { (entry, amb) ->
                val score = if (amb) (RelinkTier.UniqueExtensionPrefix.confidence - 10) else RelinkTier.UniqueExtensionPrefix.confidence
                return RelinkMatch(media, entry, RelinkTier.UniqueExtensionPrefix, score, amb)
            }
        }

        return null
    }

    private fun pickBest(
        pool: List<RelinkEntry>,
        targetSize: Long,
        targetDurationMs: Long,
        targetParent: String,
    ): Pair<RelinkEntry, Boolean>? {
        if (pool.isEmpty()) return null
        if (pool.size == 1) return pool[0] to false

        var narrowed = pool
        if (targetSize > 0L) {
            val bySize = narrowed.filter { it.size == targetSize }
            if (bySize.isNotEmpty()) narrowed = bySize
        }
        if (narrowed.size > 1 && targetDurationMs > 0L) {
            val byDuration = narrowed.filter { it.durationMs > 0L && abs(it.durationMs - targetDurationMs) <= 50L }
            if (byDuration.isNotEmpty()) narrowed = byDuration
        }
        if (narrowed.size > 1 && targetParent.isNotEmpty()) {
            val byParent = narrowed.filter { parentSegment(it.path) == targetParent }
            if (byParent.isNotEmpty()) narrowed = byParent
        }
        val sorted = narrowed.sortedBy { it.path.lowercase(Locale.ROOT) }
        return sorted[0] to (sorted.size > 1)
    }
}
