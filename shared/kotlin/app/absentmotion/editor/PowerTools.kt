package app.absentmotion.editor

import kotlin.math.abs
import kotlin.math.sqrt

enum class CacheSegmentState {
    UNCACHED,
    CACHED,
    STALE,
}

class RenderCacheBar(val totalFrames: Int) {
    private val states: Array<CacheSegmentState> = Array(totalFrames.coerceAtLeast(0)) { CacheSegmentState.UNCACHED }

    fun markRange(startFrame: Int, endFrameInclusive: Int, state: CacheSegmentState) {
        if (states.isEmpty()) return
        val start = startFrame.coerceIn(0, states.lastIndex)
        val end = endFrameInclusive.coerceIn(0, states.lastIndex)
        if (start > end) return
        for (i in start..end) {
            states[i] = state
        }
    }

    fun invalidateRange(startFrame: Int, endFrameInclusive: Int) {
        if (states.isEmpty()) return
        val start = startFrame.coerceIn(0, states.lastIndex)
        val end = endFrameInclusive.coerceIn(0, states.lastIndex)
        if (start > end) return
        for (i in start..end) {
            if (states[i] == CacheSegmentState.CACHED) {
                states[i] = CacheSegmentState.STALE
            }
        }
    }

    fun clear() {
        for (i in states.indices) {
            states[i] = CacheSegmentState.UNCACHED
        }
    }

    fun stateAt(frame: Int): CacheSegmentState {
        require(frame in states.indices) { "Frame out of range: $frame" }
        return states[frame]
    }

    fun segmentStates(): List<CacheSegmentState> = states.toList()

    fun countByState(state: CacheSegmentState): Int = states.count { it == state }

    fun cacheProgressFraction(): Float {
        if (states.isEmpty()) return 0f
        return countByState(CacheSegmentState.CACHED).toFloat() / states.size.toFloat()
    }
}

data class AssetFileEntry(
    val path: String,
    val sha256: String,
    val sizeBytes: Long,
)

data class AssetCleanupReport(
    val unusedFiles: List<AssetFileEntry>,
    val duplicateGroups: Map<String, List<AssetFileEntry>>,
    val totalReclaimableBytes: Long,
)

object AssetCleaner {
    fun findUnusedAndDuplicates(
        referencedPaths: Set<String>,
        allAssetFilesWithSha256: List<AssetFileEntry>,
    ): AssetCleanupReport {
        val unusedFiles = allAssetFilesWithSha256.filter { it.path !in referencedPaths }
        val duplicateGroups = allAssetFilesWithSha256
            .filter { it.sha256.isNotBlank() }
            .groupBy { it.sha256 }
            .filterValues { it.size > 1 }

        val reclaimablePaths = linkedSetOf<String>()
        unusedFiles.forEach { reclaimablePaths.add(it.path) }

        duplicateGroups.values.forEach { group ->
            val referencedInGroup = group.filter { it.path in referencedPaths }
            if (referencedInGroup.size > 1) {
                referencedInGroup.drop(1).forEach { reclaimablePaths.add(it.path) }
            }
        }

        val totalReclaimableBytes = allAssetFilesWithSha256
            .asSequence()
            .filter { it.path in reclaimablePaths }
            .sumOf { it.sizeBytes.coerceAtLeast(0L) }

        return AssetCleanupReport(
            unusedFiles = unusedFiles,
            duplicateGroups = duplicateGroups,
            totalReclaimableBytes = totalReclaimableBytes,
        )
    }
}

data class SnapshotDiffResult(
    val added: Map<String, String>,
    val removed: Map<String, String>,
    val changed: Map<String, Pair<String, String>>,
) {
    fun hasChanges(): Boolean = added.isNotEmpty() || removed.isNotEmpty() || changed.isNotEmpty()
}

object VersionSnapshotDiff {
    fun compare(
        before: Map<String, String>,
        after: Map<String, String>,
    ): SnapshotDiffResult {
        val added = linkedMapOf<String, String>()
        val removed = linkedMapOf<String, String>()
        val changed = linkedMapOf<String, Pair<String, String>>()

        before.forEach { (key, oldValue) ->
            if (!after.containsKey(key)) {
                removed[key] = oldValue
            } else {
                val newValue = after.getValue(key)
                if (oldValue != newValue) {
                    changed[key] = oldValue to newValue
                }
            }
        }

        after.forEach { (key, newValue) ->
            if (!before.containsKey(key)) {
                added[key] = newValue
            }
        }

        return SnapshotDiffResult(
            added = added,
            removed = removed,
            changed = changed,
        )
    }
}

enum class TemplateSlotType {
    TEXT,
    COLOR,
    IMAGE,
}

data class TemplateSlot(
    val key: String,
    val label: String,
    val type: TemplateSlotType,
    val defaultValue: String,
    val description: String = "",
)

data class EliteTemplate(
    val id: String,
    val name: String,
    val version: Int = 1,
    val slots: List<TemplateSlot> = emptyList(),
    val payloadJson: String = "{}",
) {
    fun toJson(): String = encode(this)

    companion object {
        const val FILE_EXTENSION = ".elitetpl"

        fun encode(template: EliteTemplate): String = buildString {
            append('{')
            append("\"id\":").append(PowerJson.quote(template.id))
            append(",\"name\":").append(PowerJson.quote(template.name))
            append(",\"version\":").append(template.version)
            append(",\"slots\":[")
            template.slots.forEachIndexed { idx, slot ->
                if (idx > 0) append(',')
                append('{')
                append("\"key\":").append(PowerJson.quote(slot.key))
                append(",\"label\":").append(PowerJson.quote(slot.label))
                append(",\"type\":").append(PowerJson.quote(slot.type.name))
                append(",\"defaultValue\":").append(PowerJson.quote(slot.defaultValue))
                append(",\"description\":").append(PowerJson.quote(slot.description))
                append('}')
            }
            append(']')
            append(",\"payloadJson\":").append(PowerJson.quote(template.payloadJson))
            append('}')
        }

        fun decode(json: String): EliteTemplate {
            val root = PowerJson.parseObject(json)
            val id = root["id"] as? String ?: throw IllegalArgumentException("Missing template id")
            val name = root["name"] as? String ?: throw IllegalArgumentException("Missing template name")
            val version = (root["version"] as? Number)?.toInt() ?: 1
            val payloadJson = root["payloadJson"] as? String ?: "{}"
            val rawSlots = root["slots"] as? List<*> ?: emptyList<Any?>()
            val slots = rawSlots.map { item ->
                @Suppress("UNCHECKED_CAST")
                val obj = item as? Map<String, Any?>
                    ?: throw IllegalArgumentException("Invalid slot entry")
                val key = obj["key"] as? String ?: throw IllegalArgumentException("Missing slot key")
                val label = obj["label"] as? String ?: key
                val typeName = obj["type"] as? String ?: throw IllegalArgumentException("Missing slot type")
                val type = runCatching { TemplateSlotType.valueOf(typeName) }
                    .getOrElse { throw IllegalArgumentException("Unsupported slot type: $typeName") }
                val defaultValue = obj["defaultValue"] as? String ?: ""
                val description = obj["description"] as? String ?: ""
                TemplateSlot(
                    key = key,
                    label = label,
                    type = type,
                    defaultValue = defaultValue,
                    description = description,
                )
            }
            return EliteTemplate(
                id = id,
                name = name,
                version = version,
                slots = slots,
                payloadJson = payloadJson,
            )
        }
    }
}

private object PowerJson {
    fun quote(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> {
                    if (ch.code < 0x20) {
                        append("\\u")
                        append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        append(ch)
                    }
                }
            }
        }
        append('"')
    }

    fun parseObject(input: String): Map<String, Any?> {
        val parser = Parser(input)
        val value = parser.parseValue()
        parser.skipWhitespace()
        if (!parser.isAtEnd()) {
            throw IllegalArgumentException("Unexpected trailing JSON content at index ${parser.pos}")
        }
        @Suppress("UNCHECKED_CAST")
        return value as? Map<String, Any?> ?: throw IllegalArgumentException("Expected JSON object")
    }

    private class Parser(private val src: String) {
        var pos: Int = 0
            private set

        fun isAtEnd(): Boolean = pos >= src.length

        fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) {
                pos++
            }
        }

        fun parseValue(): Any? {
            skipWhitespace()
            if (isAtEnd()) throw IllegalArgumentException("Unexpected end of JSON")
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> parseLiteral("true", true)
                'f' -> parseLiteral("false", false)
                'n' -> parseLiteral("null", null)
                '-', in '0'..'9' -> parseNumber()
                else -> throw IllegalArgumentException("Unexpected character '${src[pos]}' at index $pos")
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val map = linkedMapOf<String, Any?>()
            skipWhitespace()
            if (peek('}')) {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = parseString()
                skipWhitespace()
                expect(':')
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                when {
                    peek(',') -> pos++
                    peek('}') -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("Expected ',' or '}' at index $pos")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val list = mutableListOf<Any?>()
            skipWhitespace()
            if (peek(']')) {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                when {
                    peek(',') -> pos++
                    peek(']') -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("Expected ',' or ']' at index $pos")
                }
            }
        }

        private fun parseString(): String {
            expect('"')
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                when (ch) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        if (pos >= src.length) throw IllegalArgumentException("Unterminated escape sequence")
                        when (val esc = src[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > src.length) throw IllegalArgumentException("Invalid unicode escape")
                                val hex = src.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("Invalid unicode hex: $hex")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("Invalid escape character: \\$esc")
                        }
                    }
                    else -> sb.append(ch)
                }
            }
            throw IllegalArgumentException("Unterminated JSON string")
        }

        private fun parseLiteral(expected: String, result: Any?): Any? {
            if (!src.startsWith(expected, pos)) {
                throw IllegalArgumentException("Expected '$expected' at index $pos")
            }
            pos += expected.length
            return result
        }

        private fun parseNumber(): Number {
            val start = pos
            if (peek('-')) pos++
            while (pos < src.length && src[pos].isDigit()) pos++
            var isFloating = false
            if (pos < src.length && src[pos] == '.') {
                isFloating = true
                pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isFloating = true
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos].isDigit()) pos++
            }
            val token = src.substring(start, pos)
            return if (isFloating) {
                token.toDoubleOrNull() ?: throw IllegalArgumentException("Invalid number: $token")
            } else {
                token.toLongOrNull() ?: token.toDoubleOrNull()
                    ?: throw IllegalArgumentException("Invalid number: $token")
            }
        }

        private fun peek(expected: Char): Boolean = pos < src.length && src[pos] == expected

        private fun expect(expected: Char) {
            if (pos >= src.length || src[pos] != expected) {
                throw IllegalArgumentException("Expected '$expected' at index $pos")
            }
            pos++
        }
    }
}

object MultiCamSync {
    fun estimateOffsetSamples(
        refSignal: FloatArray,
        targetSignal: FloatArray,
        maxLag: Int,
    ): Int {
        if (refSignal.isEmpty() || targetSignal.isEmpty()) return 0
        val effectiveMaxLag = maxLag.coerceAtLeast(0)
        val refMean = refSignal.average()
        val targetMean = targetSignal.average()

        val refCentered = DoubleArray(refSignal.size) { refSignal[it] - refMean }
        val targetCentered = DoubleArray(targetSignal.size) { targetSignal[it] - targetMean }

        var bestLag = 0
        var bestScore = Double.NEGATIVE_INFINITY

        for (lag in -effectiveMaxLag..effectiveMaxLag) {
            val startRef = maxOf(0, -lag)
            val endRef = minOf(refCentered.size, targetCentered.size - lag)
            if (endRef <= startRef) continue

            var dot = 0.0
            var refEnergy = 0.0
            var targetEnergy = 0.0
            for (i in startRef until endRef) {
                val r = refCentered[i]
                val t = targetCentered[i + lag]
                dot += r * t
                refEnergy += r * r
                targetEnergy += t * t
            }

            val denom = sqrt(refEnergy * targetEnergy)
            if (denom <= 1e-12) continue

            val score = dot / denom
            val isBetter = score > bestScore + 1e-9
            val isTieCloserToZero = abs(score - bestScore) <= 1e-9 && abs(lag) < abs(bestLag)
            if (isBetter || isTieCloserToZero) {
                bestScore = score
                bestLag = lag
            }
        }

        return bestLag
    }
}

data class CloudflarePairingPayload(
    val endpointUrl: String,
    val token: String,
    val schemaUrl: String,
) {
    companion object {
        const val SCHEME = "elitemotion"
        const val HOST = "mcp-pair"

        private const val PARAM_ENDPOINT = "endpoint"
        private const val PARAM_TOKEN = "token"
        private const val PARAM_SCHEMA = "schema"

        fun encode(
            endpointUrl: String,
            token: String,
            schemaUrl: String,
        ): String {
            require(endpointUrl.isNotBlank()) { "endpointUrl must not be blank" }
            require(token.isNotBlank()) { "token must not be blank" }
            require(schemaUrl.isNotBlank()) { "schemaUrl must not be blank" }

            return buildString {
                append(SCHEME)
                append("://")
                append(HOST)
                append('?')
                append(PARAM_ENDPOINT).append('=').append(percentEncode(endpointUrl))
                append('&')
                append(PARAM_TOKEN).append('=').append(percentEncode(token))
                append('&')
                append(PARAM_SCHEMA).append('=').append(percentEncode(schemaUrl))
            }
        }

        fun decode(uri: String): CloudflarePairingPayload {
            val prefix = "$SCHEME://$HOST"
            val normalized = uri.trim()
            val lower = normalized.lowercase()
            require(lower.startsWith(prefix)) { "Invalid pairing URI scheme or host" }
            val remainder = normalized.substring(prefix.length)
            require(remainder.startsWith("?")) { "Missing pairing URI query parameters" }
            val query = remainder.substring(1).substringBefore('#')

            val params = linkedMapOf<String, String>()
            if (query.isNotEmpty()) {
                query.split('&').forEach { pair ->
                    if (pair.isEmpty()) return@forEach
                    val eqIdx = pair.indexOf('=')
                    if (eqIdx <= 0) return@forEach
                    val key = percentDecode(pair.substring(0, eqIdx))
                    val value = percentDecode(pair.substring(eqIdx + 1))
                    params[key] = value
                }
            }

            val endpoint = params[PARAM_ENDPOINT]
            val token = params[PARAM_TOKEN]
            val schema = params[PARAM_SCHEMA]
            require(!endpoint.isNullOrBlank()) { "Missing endpoint parameter" }
            require(!token.isNullOrBlank()) { "Missing token parameter" }
            require(!schema.isNullOrBlank()) { "Missing schema parameter" }

            return CloudflarePairingPayload(
                endpointUrl = endpoint,
                token = token,
                schemaUrl = schema,
            )
        }

        private fun percentEncode(value: String): String {
            val bytes = value.encodeToByteArray()
            val hex = "0123456789ABCDEF"
            return buildString(bytes.size) {
                for (b in bytes) {
                    val code = b.toInt() and 0xFF
                    val isUnreserved = (code in 'A'.code..'Z'.code) ||
                        (code in 'a'.code..'z'.code) ||
                        (code in '0'.code..'9'.code) ||
                        code == '-'.code || code == '_'.code || code == '.'.code || code == '~'.code
                    if (isUnreserved) {
                        append(code.toChar())
                    } else {
                        append('%')
                        append(hex[code shr 4])
                        append(hex[code and 0x0F])
                    }
                }
            }
        }

        private fun percentDecode(value: String): String {
            val out = ArrayList<Byte>(value.length)
            var i = 0
            while (i < value.length) {
                val ch = value[i]
                when {
                    ch == '+' -> {
                        out.add(' '.code.toByte())
                        i++
                    }
                    ch == '%' && i + 2 < value.length -> {
                        val hi = hexDigit(value[i + 1])
                        val lo = hexDigit(value[i + 2])
                        if (hi >= 0 && lo >= 0) {
                            out.add(((hi shl 4) or lo).toByte())
                            i += 3
                        } else {
                            throw IllegalArgumentException("Invalid percent-encoding at index $i")
                        }
                    }
                    else -> {
                        ch.toString().encodeToByteArray().forEach { out.add(it) }
                        i++
                    }
                }
            }
            return out.toByteArray().decodeToString()
        }

        private fun hexDigit(ch: Char): Int = when (ch) {
            in '0'..'9' -> ch.code - '0'.code
            in 'A'..'F' -> ch.code - 'A'.code + 10
            in 'a'..'f' -> ch.code - 'a'.code + 10
            else -> -1
        }
    }
}
