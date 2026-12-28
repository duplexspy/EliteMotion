package app.absentmotion.model

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.roundToLong

data class FpsCandidate(
    val fps: Double,
    val framesPerBeat: Int,
    val effectiveBpm: Double,
    val driftBpm: Double,
    val driftMsPerMinute: Double,
    val isExact: Boolean,
)

object CustomFps {
    const val MIN = 1.0
    const val MAX = 240.0
    const val DEFAULT = 30.0
    private const val EXACT_EPSILON = 1e-6

    val PRESETS: List<Int> = listOf(12, 15, 18, 20, 24, 25, 30, 48, 50, 60, 90, 120)

    fun isValid(fps: Double): Boolean = fps.isFinite() && fps in MIN..MAX

    fun clamp(fps: Double): Double = if (!fps.isFinite()) DEFAULT else fps.coerceIn(MIN, MAX)

    fun parse(text: String?): Double? {
        val cleaned = text?.trim() ?: return null
        if (cleaned.isEmpty()) return null
        if (!Regex("^[0-9]+(\\.[0-9]+)?$").matches(cleaned)) return null
        val value = cleaned.toDoubleOrNull() ?: return null
        return value.takeIf(::isValid)
    }

    fun format(fps: Double, maxDecimals: Int = 3): String {
        val safe = clamp(fps)
        val roundedInt = safe.roundToLong()
        if (abs(safe - roundedInt.toDouble()) < EXACT_EPSILON) return roundedInt.toString()
        val decimals = maxDecimals.coerceIn(0, 6)
        val formatted = String.format(Locale.US, "%.${decimals}f", safe)
        return if (formatted.contains('.')) formatted.trimEnd('0').trimEnd('.') else formatted
    }

    fun toXmlValue(fps: Double): String = format(fps)

    fun fromXmlValue(raw: String?, fallback: Double = DEFAULT): Double = parse(raw) ?: clamp(fallback)

    fun framesPerBeat(bpm: Double, fps: Double): Double {
        if (!bpm.isFinite() || bpm <= 0.0 || !isValid(fps)) return 0.0
        return (fps * 60.0) / bpm
    }

    fun driftFor(bpm: Double, fps: Double): FpsCandidate {
        require(bpm.isFinite() && bpm > 0.0) { "BPM must be positive" }
        require(isValid(fps)) { "FPS must be within $MIN..$MAX" }
        val exactFpb = (fps * 60.0) / bpm
        val fpb = exactFpb.roundToInt().coerceAtLeast(1)
        val effectiveBpm = (fps * 60.0) / fpb
        val driftBpm = effectiveBpm - bpm
        val driftMsPerMinute = ((bpm / effectiveBpm) - 1.0) * 60_000.0
        val exact = abs(driftBpm) < EXACT_EPSILON
        return FpsCandidate(
            fps = fps,
            framesPerBeat = fpb,
            effectiveBpm = effectiveBpm,
            driftBpm = if (exact) 0.0 else driftBpm,
            driftMsPerMinute = if (exact) 0.0 else driftMsPerMinute,
            isExact = exact,
        )
    }

    fun recommendForBpm(
        bpm: Double,
        preferredFps: Double = 60.0,
        maxResults: Int = 5,
        integerFpsOnly: Boolean = true,
    ): List<FpsCandidate> {
        if (!bpm.isFinite() || bpm <= 0.0 || maxResults <= 0) return emptyList()
        val target = clamp(preferredFps)
        val minFpb = ((MIN * 60.0) / bpm).toInt().coerceAtLeast(1)
        val maxFpb = ((MAX * 60.0) / bpm).toInt().coerceAtLeast(minFpb)
        val seen = LinkedHashMap<Long, FpsCandidate>()
        for (fpb in minFpb..maxFpb) {
            val ideal = (bpm * fpb) / 60.0
            if (!isValid(ideal)) continue
            if (integerFpsOnly) {
                val rounded = ideal.roundToInt()
                if (!isValid(rounded.toDouble())) continue
                if (abs(ideal - rounded.toDouble()) > EXACT_EPSILON) continue
                val key = rounded.toLong()
                if (key !in seen) seen[key] = driftFor(bpm, rounded.toDouble())
            } else {
                val rounded = (ideal * 1000.0).roundToLong() / 1000.0
                if (!isValid(rounded)) continue
                val key = (rounded * 1000.0).roundToLong()
                if (key !in seen) seen[key] = driftFor(bpm, rounded)
            }
        }
        return seen.values
            .sortedWith(
                compareBy<FpsCandidate> { abs(it.driftBpm) }
                    .thenBy { abs(it.fps - target) }
                    .thenBy { it.fps },
            )
            .take(maxResults)
    }

    fun nearestExactIntegerFps(bpm: Double, preferredFps: Double = 60.0): FpsCandidate? =
        recommendForBpm(bpm, preferredFps, maxResults = 1, integerFpsOnly = true).firstOrNull()
}
