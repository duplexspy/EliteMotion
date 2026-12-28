package app.absentmotion.library

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

enum class ColorLabel(val id: String, val argb: Long) {
    None("none", 0L),
    Red("red", 0xFFE5534BL),
    Orange("orange", 0xFFF0883EL),
    Yellow("yellow", 0xFFD29922L),
    Green("green", 0xFF3FB950L),
    Blue("blue", 0xFF58A6FFL),
    Purple("purple", 0xFFBC8CFFL),
    Pink("pink", 0xFFF778BAL);

    companion object {
        fun fromId(id: String?): ColorLabel =
            entries.firstOrNull { it.id.equals(id?.trim(), ignoreCase = true) } ?: None
    }
}

data class StoryboardFrame(
    val timeMs: Int,
    val label: String = "",
)

data class ProjectMeta(
    val id: String,
    val tags: List<String> = emptyList(),
    val notes: String = "",
    val pinned: Boolean = false,
    val colorLabel: ColorLabel = ColorLabel.None,
    val storyboardFrames: List<StoryboardFrame> = emptyList(),
) {
    val isDefault: Boolean
        get() = tags.isEmpty() && notes.isEmpty() && !pinned && colorLabel == ColorLabel.None && storyboardFrames.isEmpty()
}

enum class TagQueryMode { AND, OR }

object ProjectMetaStore {
    const val FILE = "project_meta.json"
    const val VERSION = 1
    const val MAX_NOTE_LENGTH = 2000
    const val MAX_TAGS = 20
    const val MAX_TAG_LENGTH = 32
    const val MAX_FRAMES = 60
    const val MAX_FRAME_LABEL = 60

    fun empty(id: String): ProjectMeta = ProjectMeta(id)

    fun normalizeTag(raw: String): String {
        val cleaned = raw.map { if (it.isISOControl()) ' ' else it }.joinToString("")
            .trim()
            .trimStart('#')
            .trim()
            .lowercase(Locale.ROOT)
        if (cleaned.length <= MAX_TAG_LENGTH) return cleaned
        val cut = if (cleaned[MAX_TAG_LENGTH - 1].isHighSurrogate()) MAX_TAG_LENGTH - 1 else MAX_TAG_LENGTH
        return cleaned.take(cut).trim()
    }

    fun normalizeTags(raw: Collection<String>): List<String> =
        raw.asSequence()
            .map(::normalizeTag)
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_TAGS)
            .toList()

    fun capNotes(raw: String, max: Int = MAX_NOTE_LENGTH): String {
        val normalized = raw.replace("\r\n", "\n").replace('\r', '\n')
            .filter { it == '\n' || it == '\t' || !it.isISOControl() }
            .trimEnd()
        if (normalized.length <= max) return normalized
        val cut = if (max > 0 && normalized[max - 1].isHighSurrogate()) max - 1 else max
        return normalized.take(cut).trimEnd()
    }

    fun normalizeFrameLabel(raw: String): String {
        val line = raw.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()
        if (line.length <= MAX_FRAME_LABEL) return line
        val cut = if (line[MAX_FRAME_LABEL - 1].isHighSurrogate()) MAX_FRAME_LABEL - 1 else MAX_FRAME_LABEL
        return line.take(cut).trim()
    }

    fun normalizeFrames(frames: Collection<StoryboardFrame>): List<StoryboardFrame> {
        val byTime = LinkedHashMap<Int, StoryboardFrame>()
        for (frame in frames) {
            val time = frame.timeMs.coerceAtLeast(0)
            byTime[time] = StoryboardFrame(time, normalizeFrameLabel(frame.label))
        }
        return byTime.values.sortedBy { it.timeMs }.take(MAX_FRAMES)
    }

    fun sanitize(meta: ProjectMeta): ProjectMeta = meta.copy(
        tags = normalizeTags(meta.tags),
        notes = capNotes(meta.notes),
        storyboardFrames = normalizeFrames(meta.storyboardFrames),
    )

    fun updated(metaMap: Map<String, ProjectMeta>, meta: ProjectMeta): Map<String, ProjectMeta> {
        val clean = sanitize(meta)
        val out = LinkedHashMap(metaMap)
        if (clean.isDefault) out.remove(clean.id) else out[clean.id] = clean
        return out
    }

    fun matchesTags(
        meta: ProjectMeta?,
        queryTags: Collection<String>,
        mode: TagQueryMode = TagQueryMode.AND,
    ): Boolean {
        val normalizedQuery = normalizeTags(queryTags)
        if (normalizedQuery.isEmpty()) return true
        val itemTags = meta?.tags?.toSet() ?: emptySet()
        return when (mode) {
            TagQueryMode.AND -> normalizedQuery.all { it in itemTags }
            TagQueryMode.OR -> normalizedQuery.any { it in itemTags }
        }
    }

    fun <T> filterByTags(
        items: List<T>,
        queryTags: Collection<String>,
        mode: TagQueryMode = TagQueryMode.AND,
        metaOf: (T) -> ProjectMeta?,
    ): List<T> {
        val normalizedQuery = normalizeTags(queryTags)
        if (normalizedQuery.isEmpty()) return items
        return items.filter { matchesTags(metaOf(it), normalizedQuery, mode) }
    }

    fun <T> sortPinFirst(
        items: List<T>,
        idOf: (T) -> String,
        metaMap: Map<String, ProjectMeta>,
        fallback: Comparator<T>,
    ): List<T> = items.sortedWith(
        compareByDescending<T> { metaMap[idOf(it)]?.pinned == true }.then(fallback),
    )

    fun allTags(metaMap: Map<String, ProjectMeta>): List<String> =
        metaMap.values.flatMap { it.tags }.distinct().sorted()

    fun cleanupOrphans(metaMap: Map<String, ProjectMeta>, validIds: Set<String>): Map<String, ProjectMeta> =
        metaMap.filterKeys { it in validIds }.filterValues { !it.isDefault }

    fun encode(metaMap: Map<String, ProjectMeta>): String {
        val items = JSONObject()
        for ((id, raw) in metaMap) {
            if (id.isBlank()) continue
            val clean = sanitize(raw.copy(id = id))
            if (clean.isDefault) continue
            val frames = JSONArray()
            for (frame in clean.storyboardFrames) {
                frames.put(JSONObject().put("t", frame.timeMs).put("l", frame.label))
            }
            val obj = JSONObject()
                .put("tags", JSONArray(clean.tags))
                .put("notes", clean.notes)
                .put("pinned", clean.pinned)
                .put("color", clean.colorLabel.id)
                .put("frames", frames)
            items.put(id, obj)
        }
        return JSONObject().put("version", VERSION).put("items", items).toString(2)
    }

    fun decode(text: String): Map<String, ProjectMeta> {
        val root = JSONObject(text)
        val items = root.optJSONObject("items") ?: return emptyMap()
        val result = LinkedHashMap<String, ProjectMeta>()
        for (id in items.keys()) {
            if (id.isBlank()) continue
            val obj = items.optJSONObject(id) ?: continue
            val tagsArr = obj.optJSONArray("tags")
            val tags = if (tagsArr != null) {
                (0 until tagsArr.length()).mapNotNull { i -> tagsArr.optString(i, "").takeIf { it.isNotEmpty() } }
            } else emptyList()
            val framesArr = obj.optJSONArray("frames")
            val frames = if (framesArr != null) {
                (0 until framesArr.length()).mapNotNull { i ->
                    val f = framesArr.optJSONObject(i) ?: return@mapNotNull null
                    if (!f.has("t")) return@mapNotNull null
                    StoryboardFrame(f.optInt("t", 0), f.optString("l", ""))
                }
            } else emptyList()
            val meta = sanitize(
                ProjectMeta(
                    id = id,
                    tags = tags,
                    notes = obj.optString("notes", ""),
                    pinned = obj.optBoolean("pinned", false),
                    colorLabel = ColorLabel.fromId(obj.optString("color", ColorLabel.None.id)),
                    storyboardFrames = frames,
                ),
            )
            if (!meta.isDefault) result[id] = meta
        }
        return result
    }

    fun load(file: File): Map<String, ProjectMeta> {
        if (!file.exists()) return emptyMap()
        return runCatching { decode(file.readText()) }.getOrDefault(emptyMap())
    }

    fun save(file: File, metaMap: Map<String, ProjectMeta>): Boolean =
        runCatching { writeAtomically(file, encode(metaMap)) }.isSuccess
}
