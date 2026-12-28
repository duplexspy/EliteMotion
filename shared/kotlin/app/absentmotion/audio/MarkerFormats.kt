package app.absentmotion.audio

import app.absentmotion.model.Scene
import java.util.Locale

data class TimelineMarker(
    val timeMs: Int,
    val name: String = "",
    val color: String? = null,
    val endTimeMs: Int? = null,
)

object MarkerFormats {
    private val TimecodeRegex = Regex("""^(?:(\d+):)?(\d{1,2}):(\d{1,2})(?:[.,](\d{1,3}))?$""")

    fun fromSceneMarks(marks: List<Scene.Mark>): List<TimelineMarker> =
        marks.map { TimelineMarker(timeMs = it.t, name = it.name, color = it.colour) }.sortedBy { it.timeMs }

    fun applyToScene(scene: Scene, markers: List<TimelineMarker>): Scene {
        val sorted = markers.filter { it.timeMs >= 0 }.sortedBy { it.timeMs }
        if (sorted.isEmpty()) return scene
        var next = scene.withBookmarks(sorted.map { it.timeMs })
        for (marker in sorted) {
            if (marker.name.isNotBlank() || marker.color != null) {
                next = next.withBookmarkDetails(marker.timeMs, marker.name.ifBlank { null }, marker.color)
            }
        }
        return next
    }

    fun formatChapterTimestamp(ms: Int): String {
        val totalSeconds = ms.coerceAtLeast(0).toLong() / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun exportYouTubeChapters(
        markers: List<TimelineMarker>,
        defaultPrefix: String = "Chapter",
        ensureZeroStart: Boolean = true,
    ): String {
        val sorted = markers.filter { it.timeMs >= 0 }.sortedBy { it.timeMs }
        if (sorted.isEmpty()) return ""
        val entries = ArrayList<Pair<Int, String>>()
        if (ensureZeroStart && sorted.first().timeMs >= 1000) {
            entries += 0 to "Intro"
        }
        sorted.forEachIndexed { index, marker ->
            val cleaned = marker.name.replace('\r', ' ').replace('\n', ' ').trim()
            val label = cleaned.ifEmpty { "$defaultPrefix ${index + 1}" }
            entries += marker.timeMs to label
        }
        return entries.joinToString("\n") { (t, label) -> "${formatChapterTimestamp(t)} $label" }
    }

    fun exportCsv(markers: List<TimelineMarker>): String {
        val sorted = markers.filter { it.timeMs >= 0 }.sortedBy { it.timeMs }
        return buildString {
            append("time_ms,timecode,name,color\n")
            for (marker in sorted) {
                append(marker.timeMs)
                append(',')
                append(csvEscape(formatChapterTimestamp(marker.timeMs)))
                append(',')
                append(csvEscape(marker.name))
                append(',')
                append(csvEscape(marker.color.orEmpty()))
                append('\n')
            }
        }
    }

    fun parseCsv(text: String): List<TimelineMarker> {
        val rows = parseCsvRows(text.removePrefix("\uFEFF"))
        if (rows.isEmpty()) return emptyList()
        val first = rows.first().map { it.trim().lowercase(Locale.US) }
        val hasHeader = first.any { it == "time_ms" || it == "time" || it == "timecode" || it == "name" }
        val startIndex = if (hasHeader) 1 else 0
        val timeMsCol = if (hasHeader) first.indexOf("time_ms").takeIf { it >= 0 } ?: first.indexOf("time") else 0
        val timecodeCol = if (hasHeader) first.indexOf("timecode") else if (first.size >= 3) 1 else -1
        val nameCol = if (hasHeader) first.indexOf("name") else if (first.size >= 3) 2 else 1
        val colorCol = if (hasHeader) first.indexOf("color") else if (first.size >= 4) 3 else -1

        val out = ArrayList<TimelineMarker>()
        for (i in startIndex until rows.size) {
            val cols = rows[i]
            if (cols.all { it.isBlank() }) continue
            val rawMs = timeMsCol.takeIf { it in cols.indices }?.let { cols[it].trim().toIntOrNull() }
            val fallbackMs = timecodeCol.takeIf { it in cols.indices }?.let { parseTimecodeMs(cols[it].trim()) }
            val timeMs = rawMs ?: fallbackMs ?: continue
            val name = nameCol.takeIf { it in cols.indices }?.let { cols[it] }.orEmpty()
            val color = colorCol.takeIf { it in cols.indices }?.let { cols[it].trim().ifEmpty { null } }
            if (timeMs >= 0) out += TimelineMarker(timeMs = timeMs, name = name, color = color)
        }
        return out.sortedBy { it.timeMs }
    }

    fun exportAudacityLabels(markers: List<TimelineMarker>): String {
        val sorted = markers.filter { it.timeMs >= 0 }.sortedBy { it.timeMs }
        return buildString {
            for (marker in sorted) {
                val startSec = marker.timeMs / 1000.0
                val endSec = (marker.endTimeMs?.takeIf { it >= marker.timeMs } ?: marker.timeMs) / 1000.0
                append(String.format(Locale.US, "%.6f\t%.6f\t%s\n", startSec, endSec, escapeLabel(marker.name)))
            }
        }
    }

    fun parseAudacityLabels(text: String): List<TimelineMarker> {
        val lines = text.removePrefix("\uFEFF").split("\r\n", "\n", "\r")
        val out = ArrayList<TimelineMarker>()
        for (line in lines) {
            if (line.isBlank() || line.startsWith("\\")) continue
            val parts = line.split('\t', limit = 3)
            if (parts.size < 2) continue
            val startSec = parts[0].trim().toDoubleOrNull()?.takeIf { it.isFinite() } ?: continue
            val startMs = (startSec * 1000.0).coerceAtLeast(0.0).let { kotlin.math.round(it).toInt() }
            val (endMs, rawLabel) = if (parts.size >= 3) {
                val parsedEnd = parts[1].trim().toDoubleOrNull()?.takeIf { it.isFinite() }
                    ?.let { kotlin.math.round(it * 1000.0).toInt().coerceAtLeast(startMs) }
                parsedEnd to parts[2]
            } else {
                null to parts[1]
            }
            val label = unescapeLabel(rawLabel)
            out += TimelineMarker(timeMs = startMs, name = label, endTimeMs = endMs?.takeIf { it > startMs })
        }
        return out.sortedBy { it.timeMs }
    }

    private fun csvEscape(field: String): String {
        if (field.none { it == ',' || it == '"' || it == '\n' || it == '\r' }) return field
        return "\"" + field.replace("\"", "\"\"") + "\""
    }

    private fun parseCsvRows(text: String): List<List<String>> {
        val rows = ArrayList<List<String>>()
        val currentRow = ArrayList<String>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') {
                        field.append('"')
                        i += 2
                        continue
                    }
                    inQuotes = false
                } else {
                    field.append(c)
                }
            } else {
                when (c) {
                    '"' -> inQuotes = true
                    ',' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                    }
                    '\r' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                        rows += ArrayList(currentRow)
                        currentRow.clear()
                        if (i + 1 < text.length && text[i + 1] == '\n') i++
                    }
                    '\n' -> {
                        currentRow += field.toString()
                        field.setLength(0)
                        rows += ArrayList(currentRow)
                        currentRow.clear()
                    }
                    else -> field.append(c)
                }
            }
            i++
        }
        if (field.isNotEmpty() || currentRow.isNotEmpty()) {
            currentRow += field.toString()
            rows += currentRow
        }
        return rows
    }

    private fun escapeLabel(raw: String): String = buildString(raw.length) {
        for (c in raw) {
            when (c) {
                '\\' -> append("\\\\")
                '\t' -> append("\\t")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                else -> append(c)
            }
        }
    }

    private fun unescapeLabel(raw: String): String = buildString(raw.length) {
        var i = 0
        while (i < raw.length) {
            val c = raw[i]
            if (c == '\\' && i + 1 < raw.length) {
                when (raw[i + 1]) {
                    '\\' -> { append('\\'); i += 2; continue }
                    't' -> { append('\t'); i += 2; continue }
                    'n' -> { append('\n'); i += 2; continue }
                    'r' -> { append('\r'); i += 2; continue }
                }
            }
            append(c)
            i++
        }
    }

    private fun parseTimecodeMs(text: String): Int? {
        val m = TimecodeRegex.matchEntire(text) ?: return null
        val h = m.groupValues[1].toLongOrNull() ?: 0L
        val min = m.groupValues[2].toLongOrNull() ?: return null
        val s = m.groupValues[3].toLongOrNull() ?: return null
        val ms = m.groupValues[4].padEnd(3, '0').toLongOrNull() ?: 0L
        return ((h * 3600L + min * 60L + s) * 1000L + ms).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }
}
