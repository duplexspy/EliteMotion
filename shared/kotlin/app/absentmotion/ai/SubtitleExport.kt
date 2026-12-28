package app.absentmotion.ai

import java.util.Locale

enum class SubtitleFormat(val extension: String, val mimeType: String) {
    Srt("srt", "application/x-subrip"),
    Vtt("vtt", "text/vtt"),
}

private val VttTimePattern = Regex("""(?:(\d+):)?(\d{1,2}):(\d{1,2})(?:[.,](\d{1,3}))?""")
private val VttInlineTagPattern = Regex("""</?\s*(?:i|b|u|c|v|lang|ruby|rt)\b[^>]*>""", RegexOption.IGNORE_CASE)

private fun formatTimestamp(ms: Int, decimalSeparator: Char): String {
    val clamped = ms.coerceAtLeast(0).toLong()
    val hours = clamped / 3_600_000L
    val minutes = (clamped % 3_600_000L) / 60_000L
    val seconds = (clamped % 60_000L) / 1_000L
    val millis = clamped % 1_000L
    return String.format(Locale.US, "%02d:%02d:%02d%c%03d", hours, minutes, seconds, decimalSeparator, millis)
}

fun formatSrtTimestamp(ms: Int): String = formatTimestamp(ms, ',')

fun formatVttTimestamp(ms: Int): String = formatTimestamp(ms, '.')

private fun normalizeCueText(text: String): String =
    text.split("\r\n", "\n", "\r").map { it.trimEnd() }.joinToString("\n").trim()

private fun cleanCues(cues: List<Chunk>): List<Chunk> =
    cues.mapNotNull { cue ->
        val body = normalizeCueText(cue.text)
        if (body.isEmpty() || cue.endMs <= cue.startMs) null
        else Chunk(body, cue.startMs.coerceAtLeast(0), cue.endMs)
    }.sortedWith(compareBy<Chunk> { it.startMs }.thenBy { it.endMs })

fun formatSrt(cues: List<Chunk>): String {
    val valid = cleanCues(cues)
    if (valid.isEmpty()) return ""
    return buildString {
        valid.forEachIndexed { index, cue ->
            if (index > 0) append('\n')
            append(index + 1).append('\n')
            append(formatSrtTimestamp(cue.startMs)).append(" --> ").append(formatSrtTimestamp(cue.endMs)).append('\n')
            append(cue.text).append('\n')
        }
    }
}

fun formatVtt(cues: List<Chunk>): String {
    val valid = cleanCues(cues)
    return buildString {
        append("WEBVTT\n")
        for (cue in valid) {
            append('\n')
            append(formatVttTimestamp(cue.startMs)).append(" --> ").append(formatVttTimestamp(cue.endMs)).append('\n')
            append(cue.text).append('\n')
        }
    }
}

fun formatSubtitles(cues: List<Chunk>, format: SubtitleFormat): String = when (format) {
    SubtitleFormat.Srt -> formatSrt(cues)
    SubtitleFormat.Vtt -> formatVtt(cues)
}

fun encodeSubtitleUtf8(content: String): ByteArray = content.toByteArray(Charsets.UTF_8)

fun parseSrt(text: String): List<Chunk> = srtCues(text)

private fun parseVttMs(match: MatchResult): Int {
    val h = match.groupValues[1].toLongOrNull() ?: 0L
    val m = match.groupValues[2].toLongOrNull() ?: 0L
    val s = match.groupValues[3].toLongOrNull() ?: 0L
    val f = match.groupValues[4].padEnd(3, '0').toLongOrNull() ?: 0L
    return ((h * 3600L + m * 60L + s) * 1000L + f).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
}

fun parseVtt(text: String): List<Chunk> {
    val lines = text.removePrefix("\uFEFF").split("\r\n", "\n", "\r")
    val cues = ArrayList<Chunk>()
    var i = 0

    if (i < lines.size && lines[i].trimStart().startsWith("WEBVTT")) {
        i++
        while (i < lines.size && lines[i].isNotBlank() && "-->" !in lines[i]) i++
    }

    while (i < lines.size) {
        val line = lines[i].trim()
        if (line.isEmpty()) {
            i++
            continue
        }
        if (line == "NOTE" || line.startsWith("NOTE ") || line.startsWith("NOTE\t") ||
            line == "STYLE" || line.startsWith("STYLE ") ||
            line == "REGION" || line.startsWith("REGION ")
        ) {
            i++
            while (i < lines.size && lines[i].isNotBlank()) i++
            continue
        }

        if ("-->" !in lines[i]) {
            i++
            if (i >= lines.size || "-->" !in lines[i]) continue
        }

        val arrowParts = lines[i++].split("-->")
        if (arrowParts.size != 2) continue
        val startMatch = VttTimePattern.find(arrowParts[0]) ?: continue
        val endMatch = VttTimePattern.find(arrowParts[1]) ?: continue
        val startMs = parseVttMs(startMatch)
        val endMs = parseVttMs(endMatch)

        val body = ArrayList<String>()
        while (i < lines.size && lines[i].isNotBlank()) {
            body += lines[i++].replace(VttInlineTagPattern, "").trimEnd()
        }
        val joined = body.joinToString("\n").trim()
        if (joined.isNotEmpty() && endMs > startMs) {
            cues += Chunk(joined, startMs, endMs)
        }
    }

    return cues.sortedWith(compareBy<Chunk> { it.startMs }.thenBy { it.endMs })
}
