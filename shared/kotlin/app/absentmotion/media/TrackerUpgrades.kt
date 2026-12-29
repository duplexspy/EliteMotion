package app.absentmotion.media

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max

enum class TrackConfidenceState {
    LOCKED,
    WEAK,
    LOST,
}

enum class TrackTargetType {
    NULL_OBJECT,
    VECTOR_MASK,
    VFX_EMITTER,
}

data class TrackSample(
    val frame: Int,
    val x: Float,
    val y: Float,
    val scale: Float = 1f,
    val rotationDeg: Float = 0f,
    val confidence: Float = 1f,
)

data class CornerPoint(val x: Float, val y: Float)

data class PlanarQuad(
    val topLeft: CornerPoint,
    val topRight: CornerPoint,
    val bottomRight: CornerPoint,
    val bottomLeft: CornerPoint,
) {
    fun translated(dx: Float, dy: Float): PlanarQuad = PlanarQuad(
        topLeft = CornerPoint(topLeft.x + dx, topLeft.y + dy),
        topRight = CornerPoint(topRight.x + dx, topRight.y + dy),
        bottomRight = CornerPoint(bottomRight.x + dx, bottomRight.y + dy),
        bottomLeft = CornerPoint(bottomLeft.x + dx, bottomLeft.y + dy),
    )
}

data class PlanarTrackFrame(
    val frame: Int,
    val quad: PlanarQuad,
    val confidence: Float,
)

data class TrackBinding(
    val sourceLayerId: Long,
    val targetLayerId: Long,
    val targetType: TrackTargetType,
    val offsetX: Float = 0f,
    val offsetY: Float = 0f,
)

class OcclusionGuard(
    private val weakThreshold: Float = 0.6f,
    private val lostThreshold: Float = 0.35f,
    private val maxWeakFrames: Int = 3,
) {
    private var consecutiveLow = 0

    fun evaluate(confidence: Float): TrackConfidenceState {
        return when {
            confidence < lostThreshold -> {
                consecutiveLow += 1
                TrackConfidenceState.LOST
            }
            confidence < weakThreshold -> {
                consecutiveLow += 1
                if (consecutiveLow >= maxWeakFrames) TrackConfidenceState.LOST else TrackConfidenceState.WEAK
            }
            else -> {
                consecutiveLow = 0
                TrackConfidenceState.LOCKED
            }
        }
    }

    fun shouldAutoPause(confidence: Float): Boolean =
        evaluate(confidence) == TrackConfidenceState.LOST

    fun reset() {
        consecutiveLow = 0
    }
}

class OneEuroFilter(
    private val minCutoff: Float = 1.0f,
    private val beta: Float = 0.02f,
    private val dCutoff: Float = 1.0f,
) {
    private var prevValue: Float? = null
    private var prevDerivative: Float = 0f

    private fun alpha(cutoff: Float, dt: Float): Float {
        val tau = 1f / (2f * PI.toFloat() * cutoff.coerceAtLeast(0.01f))
        return 1f / (1f + tau / dt.coerceAtLeast(1e-4f))
    }

    fun filter(value: Float, dt: Float = 1f / 30f): Float {
        val last = prevValue
        if (last == null) {
            prevValue = value
            return value
        }
        val dValue = (value - last) / dt.coerceAtLeast(1e-4f)
        val aD = alpha(dCutoff, dt)
        val smoothD = prevDerivative + aD * (dValue - prevDerivative)
        prevDerivative = smoothD
        val cutoff = minCutoff + beta * abs(smoothD)
        val a = alpha(cutoff, dt)
        val result = last + a * (value - last)
        prevValue = result
        return result
    }
}

class Kalman1D(
    private val processNoise: Float = 0.02f,
    private val measurementNoise: Float = 0.25f,
) {
    private var estimate: Float? = null
    private var errorCovariance: Float = 1f

    fun update(measurement: Float): Float {
        val prev = estimate
        if (prev == null) {
            estimate = measurement
            return measurement
        }
        val predCov = errorCovariance + processNoise
        val gain = predCov / (predCov + measurementNoise)
        val next = prev + gain * (measurement - prev)
        errorCovariance = (1f - gain) * predCov
        estimate = next
        return next
    }
}

object TrackerUpgrades {
    fun proxyScaleFactor(width: Int, height: Int, maxProxyPx: Int = 512): Float {
        val largest = max(width, height).coerceAtLeast(1)
        return if (largest <= maxProxyPx) 1f else maxProxyPx.toFloat() / largest
    }

    fun toFullRes(sample: TrackSample, proxyScale: Float): TrackSample {
        val inv = if (proxyScale > 0f) 1f / proxyScale else 1f
        return sample.copy(x = sample.x * inv, y = sample.y * inv)
    }

    fun smoothTrack(samples: List<TrackSample>, smoothing: Float, fps: Float = 30f): List<TrackSample> {
        if (samples.size < 2 || smoothing <= 0.001f) return samples
        val s = smoothing.coerceIn(0f, 1f)
        val minCutoff = 4f - 3.6f * s
        val beta = 0.08f * (1f - s * 0.85f)
        val dt = 1f / fps.coerceAtLeast(1f)
        val fx = OneEuroFilter(minCutoff, beta)
        val fy = OneEuroFilter(minCutoff, beta)
        val fs = OneEuroFilter(minCutoff, beta)
        val fr = OneEuroFilter(minCutoff, beta)
        return samples.map { sample ->
            sample.copy(
                x = fx.filter(sample.x, dt),
                y = fy.filter(sample.y, dt),
                scale = fs.filter(sample.scale, dt),
                rotationDeg = fr.filter(sample.rotationDeg, dt),
            )
        }
    }

    fun decimateTrack(samples: List<TrackSample>, epsilon: Float): List<TrackSample> {
        if (samples.size <= 2 || epsilon <= 0f) return samples
        val kept = BooleanArray(samples.size)
        kept[0] = true
        kept[samples.lastIndex] = true
        markRdp(samples, 0, samples.lastIndex, epsilon, kept)
        return samples.filterIndexed { index, _ -> kept[index] }
    }

    private fun markRdp(samples: List<TrackSample>, start: Int, end: Int, epsilon: Float, kept: BooleanArray) {
        if (end - start <= 1) return
        val a = samples[start]
        val b = samples[end]
        var maxDist = -1f
        var maxIdx = start
        for (i in (start + 1) until end) {
            val d = perpendicularDistance(samples[i], a, b)
            if (d > maxDist) {
                maxDist = d
                maxIdx = i
            }
        }
        if (maxDist > epsilon) {
            kept[maxIdx] = true
            markRdp(samples, start, maxIdx, epsilon, kept)
            markRdp(samples, maxIdx, end, epsilon, kept)
        }
    }

    private fun perpendicularDistance(p: TrackSample, a: TrackSample, b: TrackSample): Float {
        val dx = b.x - a.x
        val dy = b.y - a.y
        val len = hypot(dx, dy)
        if (len < 1e-6f) return hypot(p.x - a.x, p.y - a.y)
        return abs(dy * p.x - dx * p.y + b.x * a.y - b.y * a.x) / len
    }

    fun mergeBidirectional(
        backward: List<TrackSample>,
        anchor: TrackSample,
        forward: List<TrackSample>,
    ): List<TrackSample> {
        val byFrame = linkedMapOf<Int, TrackSample>()
        for (s in backward) byFrame[s.frame] = s
        byFrame[anchor.frame] = anchor
        for (s in forward) byFrame[s.frame] = s
        return byFrame.values.sortedBy { it.frame }
    }

    fun applyOffset(samples: List<TrackSample>, offsetX: Float, offsetY: Float): List<TrackSample> =
        samples.map { it.copy(x = it.x + offsetX, y = it.y + offsetY) }

    fun manualNudge(samples: List<TrackSample>, frame: Int, dx: Float, dy: Float): List<TrackSample> =
        samples.map { if (it.frame == frame) it.copy(x = it.x + dx, y = it.y + dy, confidence = 1f) else it }

    fun interpolateQuad(a: PlanarQuad, b: PlanarQuad, t: Float): PlanarQuad {
        val u = t.coerceIn(0f, 1f)
        fun lerp(p: CornerPoint, q: CornerPoint) = CornerPoint(p.x + (q.x - p.x) * u, p.y + (q.y - p.y) * u)
        return PlanarQuad(
            topLeft = lerp(a.topLeft, b.topLeft),
            topRight = lerp(a.topRight, b.topRight),
            bottomRight = lerp(a.bottomRight, b.bottomRight),
            bottomLeft = lerp(a.bottomLeft, b.bottomLeft),
        )
    }

    fun createBinding(
        sourceLayerId: Long,
        targetLayerId: Long,
        targetType: TrackTargetType,
        offsetX: Float = 0f,
        offsetY: Float = 0f,
    ): TrackBinding = TrackBinding(sourceLayerId, targetLayerId, targetType, offsetX, offsetY)
}
