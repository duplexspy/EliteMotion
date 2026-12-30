package app.absentmotion.audio

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

data class TimeRangeMs(
    val startMs: Long,
    val endMs: Long,
) {
    init {
        require(startMs >= 0L) { "startMs must be >= 0" }
        require(endMs >= startMs) { "endMs must be >= startMs" }
    }

    val durationMs: Long
        get() = endMs - startMs
}

data class TimedWord(
    val text: String,
    val startMs: Long,
    val endMs: Long,
) {
    init {
        require(startMs >= 0L) { "startMs must be >= 0" }
        require(endMs >= startMs) { "endMs must be >= startMs" }
    }
}

enum class AudioMasteringPreset(
    val targetLufs: Double,
    val compressionRatio: Double,
    val thresholdDb: Double,
    val lowShelfGainDb: Double,
    val highShelfGainDb: Double,
    val limiterCeilingDb: Double,
) {
    PODCAST_CRISP(
        targetLufs = -16.0,
        compressionRatio = 3.5,
        thresholdDb = -20.0,
        lowShelfGainDb = -1.5,
        highShelfGainDb = 2.5,
        limiterCeilingDb = -1.0,
    ),
    PUNCHY_EDIT(
        targetLufs = -14.0,
        compressionRatio = 4.0,
        thresholdDb = -18.0,
        lowShelfGainDb = 2.0,
        highShelfGainDb = 2.0,
        limiterCeilingDb = -0.8,
    ),
    AMV_BASS(
        targetLufs = -12.0,
        compressionRatio = 4.5,
        thresholdDb = -16.0,
        lowShelfGainDb = 5.0,
        highShelfGainDb = 1.5,
        limiterCeilingDb = -0.5,
    ),
    SOCIAL_MINUS_14_LUFS(
        targetLufs = -14.0,
        compressionRatio = 2.5,
        thresholdDb = -18.0,
        lowShelfGainDb = 0.0,
        highShelfGainDb = 1.0,
        limiterCeilingDb = -1.0,
    ),
}

fun detectSilenceRanges(
    pcmSamples: FloatArray,
    sampleRate: Int,
    thresholdDb: Double = -40.0,
    minSilenceMs: Long = 300L,
): List<TimeRangeMs> {
    require(sampleRate > 0) { "sampleRate must be > 0" }
    require(minSilenceMs >= 0L) { "minSilenceMs must be >= 0" }
    if (pcmSamples.isEmpty()) return emptyList()

    val windowSize = max(1, sampleRate / 100)
    val linearThreshold = 10.0.pow(thresholdDb / 20.0)
    val ranges = ArrayList<TimeRangeMs>()

    var silenceStartSample = -1
    var startSample = 0
    while (startSample < pcmSamples.size) {
        val endSample = min(startSample + windowSize, pcmSamples.size)
        var sumSq = 0.0
        for (i in startSample until endSample) {
            val s = pcmSamples[i].toDouble()
            sumSq += s * s
        }
        val rms = sqrt(sumSq / (endSample - startSample))
        if (rms <= linearThreshold) {
            if (silenceStartSample < 0) {
                silenceStartSample = startSample
            }
        } else if (silenceStartSample >= 0) {
            val startMs = silenceStartSample.toLong() * 1000L / sampleRate.toLong()
            val endMs = startSample.toLong() * 1000L / sampleRate.toLong()
            if (endMs - startMs >= minSilenceMs) {
                ranges += TimeRangeMs(startMs, endMs)
            }
            silenceStartSample = -1
        }
        startSample = endSample
    }

    if (silenceStartSample >= 0) {
        val startMs = silenceStartSample.toLong() * 1000L / sampleRate.toLong()
        val endMs = pcmSamples.size.toLong() * 1000L / sampleRate.toLong()
        if (endMs - startMs >= minSilenceMs) {
            ranges += TimeRangeMs(startMs, endMs)
        }
    }

    return ranges
}

fun keepRangesForJumpCuts(
    totalDurationMs: Long,
    silenceRanges: List<TimeRangeMs>,
    padMs: Long = 0L,
): List<TimeRangeMs> {
    require(totalDurationMs >= 0L) { "totalDurationMs must be >= 0" }
    require(padMs >= 0L) { "padMs must be >= 0" }
    if (totalDurationMs == 0L) return emptyList()

    val adjustedCuts = ArrayList<TimeRangeMs>()
    for (range in silenceRanges) {
        val clampedStart = range.startMs.coerceIn(0L, totalDurationMs)
        val clampedEnd = range.endMs.coerceIn(0L, totalDurationMs)
        val cutStart = clampedStart + padMs
        val cutEnd = clampedEnd - padMs
        if (cutEnd > cutStart) {
            adjustedCuts += TimeRangeMs(cutStart, cutEnd)
        }
    }

    val mergedCuts = mergeRanges(adjustedCuts)
    val keep = ArrayList<TimeRangeMs>()
    var cursor = 0L
    for (cut in mergedCuts) {
        if (cut.startMs > cursor) {
            keep += TimeRangeMs(cursor, cut.startMs)
        }
        cursor = max(cursor, cut.endMs)
    }
    if (cursor < totalDurationMs) {
        keep += TimeRangeMs(cursor, totalDurationMs)
    }
    return keep
}

fun computeDuckingEnvelope(
    dialogueRms: FloatArray,
    duckDb: Double = -12.0,
    threshold: Float = 0.05f,
    attackMs: Double = 20.0,
    releaseMs: Double = 250.0,
    frameMs: Double = 10.0,
): FloatArray {
    require(attackMs >= 0.0) { "attackMs must be >= 0" }
    require(releaseMs >= 0.0) { "releaseMs must be >= 0" }
    require(frameMs > 0.0) { "frameMs must be > 0" }
    if (dialogueRms.isEmpty()) return FloatArray(0)

    val duckGain = 10.0.pow(min(0.0, duckDb) / 20.0)
    val attackCoeff = if (attackMs == 0.0) 0.0 else exp(-frameMs / attackMs)
    val releaseCoeff = if (releaseMs == 0.0) 0.0 else exp(-frameMs / releaseMs)
    val envelope = FloatArray(dialogueRms.size)

    var currentGain = 1.0
    for (i in dialogueRms.indices) {
        val targetGain = if (dialogueRms[i] >= threshold) duckGain else 1.0
        currentGain = if (targetGain < currentGain) {
            attackCoeff * currentGain + (1.0 - attackCoeff) * targetGain
        } else {
            releaseCoeff * currentGain + (1.0 - releaseCoeff) * targetGain
        }
        envelope[i] = currentGain.coerceIn(0.0, 1.0).toFloat()
    }
    return envelope
}

fun findCensorRanges(
    words: List<TimedWord>,
    flaggedWords: Set<String>,
    padMs: Long = 0L,
): List<TimeRangeMs> {
    require(padMs >= 0L) { "padMs must be >= 0" }
    if (words.isEmpty() || flaggedWords.isEmpty()) return emptyList()

    val normalizedFlagged = flaggedWords
        .map { normalizeToken(it) }
        .filter { it.isNotEmpty() }
        .toSet()
    if (normalizedFlagged.isEmpty()) return emptyList()

    val rawRanges = ArrayList<TimeRangeMs>()
    for (word in words) {
        if (normalizeToken(word.text) in normalizedFlagged) {
            val startMs = max(0L, word.startMs - padMs)
            val endMs = word.endMs + padMs
            rawRanges += TimeRangeMs(startMs, endMs)
        }
    }
    return mergeRanges(rawRanges)
}

fun generateBleepTone(
    sampleRate: Int,
    durationMs: Long,
    freqHz: Double = 1000.0,
    amplitude: Double = 0.25,
): FloatArray {
    require(sampleRate > 0) { "sampleRate must be > 0" }
    require(durationMs >= 0L) { "durationMs must be >= 0" }
    require(freqHz > 0.0) { "freqHz must be > 0" }
    require(amplitude >= 0.0) { "amplitude must be >= 0" }

    val sampleCount = ((sampleRate.toLong() * durationMs) / 1000L).toInt()
    if (sampleCount == 0) return FloatArray(0)

    val fadeSamples = min(sampleCount / 4, sampleRate / 200)
    val clampedAmp = amplitude.coerceIn(0.0, 1.0)
    val out = FloatArray(sampleCount)
    val angularStep = 2.0 * PI * freqHz / sampleRate.toDouble()

    for (i in 0 until sampleCount) {
        val env = when {
            fadeSamples == 0 -> 1.0
            i < fadeSamples -> i.toDouble() / fadeSamples.toDouble()
            i >= sampleCount - fadeSamples -> (sampleCount - 1 - i).toDouble() / fadeSamples.toDouble()
            else -> 1.0
        }
        out[i] = (clampedAmp * env * sin(angularStep * i)).toFloat()
    }
    return out
}

fun assignActiveKaraokeWord(
    words: List<TimedWord>,
    timeMs: Long,
): Int {
    for (i in words.indices) {
        val word = words[i]
        if (timeMs >= word.startMs && timeMs < word.endMs) {
            return i
        }
    }
    return -1
}

private fun normalizeToken(raw: String): String {
    return raw.trim()
        .trim { !it.isLetterOrDigit() }
        .lowercase()
}

private fun mergeRanges(ranges: List<TimeRangeMs>): List<TimeRangeMs> {
    if (ranges.size <= 1) return ranges.sortedBy { it.startMs }
    val sorted = ranges.sortedBy { it.startMs }
    val merged = ArrayList<TimeRangeMs>(sorted.size)
    var current = sorted[0]
    for (i in 1 until sorted.size) {
        val next = sorted[i]
        if (next.startMs <= current.endMs) {
            current = TimeRangeMs(current.startMs, max(current.endMs, next.endMs))
        } else {
            merged += current
            current = next
        }
    }
    merged += current
    return merged
}
