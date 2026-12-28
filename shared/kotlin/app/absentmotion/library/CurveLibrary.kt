package app.absentmotion.library

import app.absentmotion.model.Easing
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.UUID

data class CurveEntry(
    val id: String,
    val name: String,
    val easing: String,
    val tags: List<String> = emptyList(),
)

data class CurveCollection(
    val id: String,
    val name: String,
    val curves: List<CurveEntry> = emptyList(),
)

data class CurvePack(
    val name: String,
    val version: Int = CurveLibrary.PACK_VERSION,
    val collections: List<CurveCollection>,
)

object CurveLibrary {
    const val FILE = "curve_library.json"
    const val SCHEMA = "absentmotion.curves"
    const val PACK_VERSION = 1
    const val DEFAULT_COLLECTION_ID = "default"
    const val DEFAULT_COLLECTION_NAME = "Saved"
    const val MAX_COLLECTIONS = 100
    const val MAX_CURVES_PER_COLLECTION = 200
    const val MAX_TOTAL_CURVES = 2000
    const val MAX_NAME = 60
    const val MAX_ID = 80
    const val MAX_TAG = 32
    const val MAX_TAGS = 12
    const val MAX_EASING_LENGTH = SavedCurves.MAX_TEXT

    private val AllowedEasing = Regex("[A-Za-z0-9.+\\- ]{1,$MAX_EASING_LENGTH}")
    private val Whitespace = Regex("\\s+")
    private val AllowedPrefixes = setOf("local", "reverse")

    fun validEasing(text: String?): Boolean {
        val trimmed = text?.trim() ?: return false
        if (trimmed.isEmpty() || trimmed.length > MAX_EASING_LENGTH) return false
        if (!AllowedEasing.matches(trimmed)) return false
        val parsed = Easing.parse(trimmed)
        if (parsed.type == "linear") {
            val parts = trimmed.split(Whitespace)
            return parts.lastOrNull() == "linear" && parts.dropLast(1).all { it in AllowedPrefixes }
        }
        return true
    }

    fun normalizeEasing(text: String): String = text.trim().replace(Whitespace, " ")

    fun cleanName(raw: String, max: Int = MAX_NAME): String {
        val line = raw.map { if (it.isISOControl()) ' ' else it }.joinToString("").trim()
        if (line.length <= max) return line
        val cut = if (line[max - 1].isHighSurrogate()) max - 1 else max
        return line.take(cut).trim()
    }

    fun cleanId(raw: String): String {
        val stripped = raw.trim().filter { !it.isISOControl() && !it.isWhitespace() }
        return stripped.take(MAX_ID)
    }

    fun normalizeTag(raw: String): String {
        val cleaned = raw.map { if (it.isISOControl()) ' ' else it }.joinToString("")
            .trim()
            .trimStart('#')
            .trim()
            .lowercase(Locale.ROOT)
        if (cleaned.length <= MAX_TAG) return cleaned
        val cut = if (cleaned[MAX_TAG - 1].isHighSurrogate()) MAX_TAG - 1 else MAX_TAG
        return cleaned.take(cut).trim()
    }

    fun normalizeTags(tags: Collection<String>): List<String> =
        tags.asSequence()
            .map(::normalizeTag)
            .filter { it.isNotEmpty() }
            .distinct()
            .take(MAX_TAGS)
            .toList()

    fun createCollection(
        collections: List<CurveCollection>,
        name: String,
        id: String = UUID.randomUUID().toString(),
    ): List<CurveCollection> {
        val clean = cleanName(name).ifEmpty { return collections }
        if (collections.size >= MAX_COLLECTIONS) return collections
        if (collections.any { it.name.equals(clean, ignoreCase = true) }) return collections
        val cleanKey = cleanId(id).ifEmpty { UUID.randomUUID().toString() }
        val uniqueId = if (collections.any { it.id == cleanKey }) UUID.randomUUID().toString() else cleanKey
        return collections + CurveCollection(uniqueId, clean, emptyList())
    }

    fun renameCollection(
        collections: List<CurveCollection>,
        id: String,
        newName: String,
    ): List<CurveCollection> {
        val clean = cleanName(newName).ifEmpty { return collections }
        val target = collections.firstOrNull { it.id == id } ?: return collections
        if (target.name == clean) return collections
        if (collections.any { it.id != id && it.name.equals(clean, ignoreCase = true) }) return collections
        return collections.map { if (it.id == id) it.copy(name = clean) else it }
    }

    fun deleteCollection(collections: List<CurveCollection>, id: String): List<CurveCollection> =
        collections.filterNot { it.id == id }

    fun addCurve(
        collections: List<CurveCollection>,
        collectionId: String,
        name: String,
        easing: String,
        tags: Collection<String> = emptyList(),
        id: String = UUID.randomUUID().toString(),
    ): List<CurveCollection> {
        val cleanCurveName = cleanName(name).ifEmpty { return collections }
        if (!validEasing(easing)) return collections
        val normalized = normalizeEasing(easing)
        val total = collections.sumOf { it.curves.size }
        if (total >= MAX_TOTAL_CURVES) return collections
        val target = collections.firstOrNull { it.id == collectionId } ?: return collections
        if (target.curves.size >= MAX_CURVES_PER_COLLECTION) return collections
        if (target.curves.any { normalizeEasing(it.easing) == normalized }) return collections
        val cleanKey = cleanId(id).ifEmpty { UUID.randomUUID().toString() }
        val uniqueId = if (target.curves.any { it.id == cleanKey }) UUID.randomUUID().toString() else cleanKey
        val entry = CurveEntry(uniqueId, cleanCurveName, normalized, normalizeTags(tags))
        return collections.map { if (it.id == collectionId) it.copy(curves = it.curves + entry) else it }
    }

    fun renameCurve(
        collections: List<CurveCollection>,
        collectionId: String,
        curveId: String,
        newName: String,
    ): List<CurveCollection> {
        val clean = cleanName(newName).ifEmpty { return collections }
        return collections.map { collection ->
            if (collection.id != collectionId) collection
            else collection.copy(curves = collection.curves.map { if (it.id == curveId) it.copy(name = clean) else it })
        }
    }

    fun updateCurveTags(
        collections: List<CurveCollection>,
        collectionId: String,
        curveId: String,
        tags: Collection<String>,
    ): List<CurveCollection> {
        val normalized = normalizeTags(tags)
        return collections.map { collection ->
            if (collection.id != collectionId) collection
            else collection.copy(curves = collection.curves.map { if (it.id == curveId) it.copy(tags = normalized) else it })
        }
    }

    fun deleteCurve(
        collections: List<CurveCollection>,
        collectionId: String,
        curveId: String,
    ): List<CurveCollection> = collections.map { collection ->
        if (collection.id != collectionId) collection
        else collection.copy(curves = collection.curves.filterNot { it.id == curveId })
    }

    fun moveCurve(
        collections: List<CurveCollection>,
        fromCollectionId: String,
        toCollectionId: String,
        curveId: String,
    ): List<CurveCollection> {
        if (fromCollectionId == toCollectionId) return collections
        val source = collections.firstOrNull { it.id == fromCollectionId } ?: return collections
        val entry = source.curves.firstOrNull { it.id == curveId } ?: return collections
        val target = collections.firstOrNull { it.id == toCollectionId } ?: return collections
        if (target.curves.size >= MAX_CURVES_PER_COLLECTION) return collections
        val normalized = normalizeEasing(entry.easing)
        if (target.curves.any { normalizeEasing(it.easing) == normalized }) return collections
        return collections.map { collection ->
            when (collection.id) {
                fromCollectionId -> collection.copy(curves = collection.curves.filterNot { it.id == curveId })
                toCollectionId -> collection.copy(curves = collection.curves + entry)
                else -> collection
            }
        }
    }

    fun deduplicate(collection: CurveCollection): CurveCollection {
        val merged = LinkedHashMap<String, CurveEntry>()
        for (curve in collection.curves) {
            if (!validEasing(curve.easing)) continue
            val normalized = normalizeEasing(curve.easing)
            val existing = merged[normalized]
            if (existing == null) {
                merged[normalized] = curve.copy(easing = normalized, tags = normalizeTags(curve.tags))
            } else {
                merged[normalized] = existing.copy(tags = normalizeTags(existing.tags + curve.tags))
            }
        }
        return collection.copy(curves = merged.values.take(MAX_CURVES_PER_COLLECTION))
    }

    fun merge(base: List<CurveCollection>, incoming: List<CurveCollection>): List<CurveCollection> {
        val result = base.map(::deduplicate).toMutableList()
        var total = result.sumOf { it.curves.size }
        for (raw in incoming) {
            val clean = deduplicate(raw)
            val matchIndex = result.indexOfFirst {
                it.id == clean.id || it.name.equals(clean.name, ignoreCase = true)
            }
            if (matchIndex < 0) {
                if (result.size >= MAX_COLLECTIONS) continue
                val allowedCount = (MAX_TOTAL_CURVES - total).coerceAtLeast(0)
                val bounded = clean.curves.take(minOf(MAX_CURVES_PER_COLLECTION, allowedCount))
                val uniqueId = if (result.any { it.id == clean.id }) UUID.randomUUID().toString() else clean.id
                result += clean.copy(id = uniqueId, curves = bounded)
                total += bounded.size
            } else {
                val target = result[matchIndex]
                val byEasing = LinkedHashMap<String, CurveEntry>()
                for (entry in target.curves) byEasing[normalizeEasing(entry.easing)] = entry
                for (entry in clean.curves) {
                    val key = normalizeEasing(entry.easing)
                    val existing = byEasing[key]
                    if (existing != null) {
                        byEasing[key] = existing.copy(tags = normalizeTags(existing.tags + entry.tags))
                    } else if (byEasing.size < MAX_CURVES_PER_COLLECTION && total < MAX_TOTAL_CURVES) {
                        val entryId = if (byEasing.values.any { it.id == entry.id }) UUID.randomUUID().toString() else entry.id
                        byEasing[key] = entry.copy(id = entryId, easing = key)
                        total++
                    }
                }
                result[matchIndex] = target.copy(curves = byEasing.values.toList())
            }
        }
        return result
    }

    fun migrateFromSavedCurves(
        saved: List<SavedCurve>,
        collectionName: String = DEFAULT_COLLECTION_NAME,
        collectionId: String = DEFAULT_COLLECTION_ID,
    ): List<CurveCollection> {
        val name = cleanName(collectionName).ifEmpty { DEFAULT_COLLECTION_NAME }
        val seen = LinkedHashSet<String>()
        val entries = ArrayList<CurveEntry>()
        for ((index, curve) in saved.withIndex()) {
            val curveName = cleanName(curve.name).ifEmpty { continue }
            if (!validEasing(curve.easing)) continue
            val normalized = normalizeEasing(curve.easing)
            if (!seen.add(normalized)) continue
            if (entries.size >= MAX_CURVES_PER_COLLECTION) break
            entries += CurveEntry("migrated-$index", curveName, normalized, emptyList())
        }
        if (entries.isEmpty()) return emptyList()
        return listOf(CurveCollection(cleanId(collectionId).ifEmpty { DEFAULT_COLLECTION_ID }, name, entries))
    }

    fun allTags(collections: List<CurveCollection>, collectionId: String? = null): List<String> =
        collections
            .filter { collectionId == null || it.id == collectionId }
            .flatMap { it.curves }
            .flatMap { it.tags }
            .distinct()
            .sorted()

    fun search(
        collections: List<CurveCollection>,
        query: String,
        collectionId: String? = null,
        tag: String? = null,
    ): List<Pair<CurveCollection, CurveEntry>> {
        val q = query.trim().lowercase(Locale.ROOT)
        val normalizedTag = tag?.let(::normalizeTag)?.takeIf { it.isNotEmpty() }
        val out = ArrayList<Pair<CurveCollection, CurveEntry>>()
        for (collection in collections) {
            if (collectionId != null && collection.id != collectionId) continue
            val collectionMatches = q.isEmpty() || collection.name.lowercase(Locale.ROOT).contains(q)
            for (curve in collection.curves) {
                if (normalizedTag != null && normalizedTag !in curve.tags) continue
                val curveMatches = collectionMatches ||
                    curve.name.lowercase(Locale.ROOT).contains(q) ||
                    curve.easing.lowercase(Locale.ROOT).contains(q) ||
                    curve.tags.any { it.contains(q) }
                if (curveMatches) out += collection to curve
            }
        }
        return out
    }

    fun encodePack(pack: CurvePack): String {
        val root = JSONObject()
            .put("schema", SCHEMA)
            .put("version", pack.version.coerceIn(1, PACK_VERSION))
            .put("name", cleanName(pack.name).ifEmpty { DEFAULT_COLLECTION_NAME })
        val cols = JSONArray()
        for (collection in pack.collections.take(MAX_COLLECTIONS)) {
            val colObj = JSONObject()
                .put("id", cleanId(collection.id).ifEmpty { UUID.randomUUID().toString() })
                .put("name", cleanName(collection.name).ifEmpty { DEFAULT_COLLECTION_NAME })
            val items = JSONArray()
            for (curve in collection.curves.take(MAX_CURVES_PER_COLLECTION)) {
                if (!validEasing(curve.easing)) continue
                val curveObj = JSONObject()
                    .put("id", cleanId(curve.id).ifEmpty { UUID.randomUUID().toString() })
                    .put("name", cleanName(curve.name))
                    .put("easing", normalizeEasing(curve.easing))
                    .put("tags", JSONArray(normalizeTags(curve.tags)))
                items.put(curveObj)
            }
            colObj.put("curves", items)
            cols.put(colObj)
        }
        return root.put("collections", cols).toString(2)
    }

    fun decodePack(text: String, strict: Boolean = true): Result<CurvePack> = runCatching {
        val root = JSONObject(text)
        if (root.has("schema")) {
            val schema = root.optString("schema")
            require(schema == SCHEMA) { "Unsupported curve pack schema" }
        }
        val version = root.optInt("version", -1)
        require(version in 1..PACK_VERSION) { "Unsupported curve pack version" }
        val packName = cleanName(root.optString("name", "")).ifEmpty { DEFAULT_COLLECTION_NAME }
        val cols = root.optJSONArray("collections") ?: throw IllegalArgumentException("Missing collections array")
        val collections = ArrayList<CurveCollection>()
        var total = 0
        for (i in 0 until minOf(cols.length(), MAX_COLLECTIONS)) {
            val colObj = cols.optJSONObject(i) ?: if (strict) {
                throw IllegalArgumentException("Collection entry is not an object")
            } else continue
            val rawColName = colObj.optString("name", "")
            val colName = cleanName(rawColName)
            if (colName.isEmpty()) {
                if (strict) throw IllegalArgumentException("Collection name is empty")
                continue
            }
            val colId = cleanId(colObj.optString("id", "")).ifEmpty { UUID.randomUUID().toString() }
            val curvesArray = colObj.optJSONArray("curves") ?: if (strict) {
                throw IllegalArgumentException("Collection curves field is missing")
            } else JSONArray()
            val curves = ArrayList<CurveEntry>()
            val seen = HashSet<String>()
            for (j in 0 until minOf(curvesArray.length(), MAX_CURVES_PER_COLLECTION)) {
                if (total >= MAX_TOTAL_CURVES) break
                val curveObj = curvesArray.optJSONObject(j) ?: if (strict) {
                    throw IllegalArgumentException("Curve entry is not an object")
                } else continue
                val curveName = cleanName(curveObj.optString("name", ""))
                val rawEasing = if (curveObj.has("easing") && !curveObj.isNull("easing")) curveObj.get("easing") as? String else null
                if (curveName.isEmpty() || rawEasing == null || !validEasing(rawEasing)) {
                    if (strict) throw IllegalArgumentException("Invalid curve entry")
                    continue
                }
                val normalized = normalizeEasing(rawEasing)
                if (!seen.add(normalized)) continue
                val curveId = cleanId(curveObj.optString("id", "")).ifEmpty { UUID.randomUUID().toString() }
                val tagsJson = curveObj.optJSONArray("tags")
                val tags = if (tagsJson != null) {
                    (0 until minOf(tagsJson.length(), MAX_TAGS * 2)).mapNotNull { k -> tagsJson.optString(k, "").takeIf { it.isNotEmpty() } }
                } else emptyList()
                curves += CurveEntry(curveId, curveName, normalized, normalizeTags(tags))
                total++
            }
            collections += CurveCollection(colId, colName, curves)
        }
        CurvePack(packName, version, collections)
    }

    fun load(file: File): List<CurveCollection> {
        if (!file.exists()) return emptyList()
        return runCatching { decodePack(file.readText(), strict = false).getOrThrow().collections }
            .getOrDefault(emptyList())
    }

    fun save(file: File, collections: List<CurveCollection>): Boolean =
        runCatching { writeAtomically(file, encodePack(CurvePack(DEFAULT_COLLECTION_NAME, PACK_VERSION, collections))) }.isSuccess
}
