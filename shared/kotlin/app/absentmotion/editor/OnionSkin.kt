package app.absentmotion.editor

import app.absentmotion.model.Layer
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

enum class OnionMode {
    Frames,
    Keyframes,
}

data class OnionSkinConfig(
    val enabled: Boolean = false,
    val mode: OnionMode = OnionMode.Frames,
    val beforeCount: Int = 2,
    val afterCount: Int = 2,
    val frameStep: Int = 1,
    val maxAlpha: Float = 0.45f,
    val minAlpha: Float = 0.1f,
    val beforeColorArgb: Int = 0xFFFF4D4F.toInt(),
    val afterColorArgb: Int = 0xFF3B82F6.toInt(),
    val showMotionPath: Boolean = true,
    val showTimingChart: Boolean = true,
)

data class OnionGhost(
    val timeMs: Int,
    val deltaMs: Int,
    val isBefore: Boolean,
    val stepIndex: Int,
    val alpha: Float,
    val colorArgb: Int,
)

data class OnionLayerSnapshot(
    val ghost: OnionGhost,
    val x: Float,
    val y: Float,
    val scaleX: Float,
    val scaleY: Float,
    val rotationDeg: Float,
    val opacity: Float,
)

data class MotionPathSample(
    val timeMs: Int,
    val x: Float,
    val y: Float,
    val isCurrent: Boolean,
    val isKeyframe: Boolean,
)

data class TimingChartTick(
    val timeMs: Int,
    val normalized: Float,
    val isCurrent: Boolean,
    val isKeyframe: Boolean,
    val isGhostBefore: Boolean,
    val isGhostAfter: Boolean,
)

object OnionSkinCalculator {
    fun alphaForStep(stepIndex: Int, count: Int, minAlpha: Float, maxAlpha: Float): Float {
        val hi = max(minAlpha, maxAlpha).coerceIn(0f, 1f)
        val lo = min(minAlpha, maxAlpha).coerceIn(0f, 1f)
        if (count <= 1) return hi
        val fraction = ((stepIndex - 1).coerceIn(0, count - 1)).toFloat() / (count - 1).toFloat()
        return (hi - (hi - lo) * fraction).coerceIn(lo, hi)
    }

    fun computeGhosts(
        currentTimeMs: Int,
        totalTimeMs: Int,
        fps: Int,
        config: OnionSkinConfig,
        keyframeTimesMs: List<Int> = emptyList(),
    ): List<OnionGhost> {
        if (!config.enabled || totalTimeMs <= 0) return emptyList()
        val safeFps = fps.coerceAtLeast(1)
        val clampedCurrent = currentTimeMs.coerceIn(0, totalTimeMs)
        val beforeCount = config.beforeCount.coerceAtLeast(0)
        val afterCount = config.afterCount.coerceAtLeast(0)
        val out = ArrayList<OnionGhost>(beforeCount + afterCount)

        when (config.mode) {
            OnionMode.Frames -> {
                val stepMs = max(1, (max(1, config.frameStep) * 1000.0 / safeFps).roundToInt())
                val seenBefore = HashSet<Int>()
                var beforeStep = 0
                for (i in 1..beforeCount) {
                    val t = (clampedCurrent - i * stepMs).coerceIn(0, totalTimeMs)
                    if (t == clampedCurrent || !seenBefore.add(t)) continue
                    beforeStep++
                    out += OnionGhost(
                        timeMs = t,
                        deltaMs = t - clampedCurrent,
                        isBefore = true,
                        stepIndex = beforeStep,
                        alpha = alphaForStep(beforeStep, beforeCount, config.minAlpha, config.maxAlpha),
                        colorArgb = config.beforeColorArgb,
                    )
                }
                val seenAfter = HashSet<Int>()
                var afterStep = 0
                for (i in 1..afterCount) {
                    val t = (clampedCurrent + i * stepMs).coerceIn(0, totalTimeMs)
                    if (t == clampedCurrent || !seenAfter.add(t)) continue
                    afterStep++
                    out += OnionGhost(
                        timeMs = t,
                        deltaMs = t - clampedCurrent,
                        isBefore = false,
                        stepIndex = afterStep,
                        alpha = alphaForStep(afterStep, afterCount, config.minAlpha, config.maxAlpha),
                        colorArgb = config.afterColorArgb,
                    )
                }
            }
            OnionMode.Keyframes -> {
                val sortedKeys = keyframeTimesMs.map { it.coerceIn(0, totalTimeMs) }.distinct().sorted()
                val beforeKeys = sortedKeys.filter { it < clampedCurrent }.takeLast(beforeCount).asReversed()
                beforeKeys.forEachIndexed { idx, t ->
                    val step = idx + 1
                    out += OnionGhost(
                        timeMs = t,
                        deltaMs = t - clampedCurrent,
                        isBefore = true,
                        stepIndex = step,
                        alpha = alphaForStep(step, beforeCount, config.minAlpha, config.maxAlpha),
                        colorArgb = config.beforeColorArgb,
                    )
                }
                val afterKeys = sortedKeys.filter { it > clampedCurrent }.take(afterCount)
                afterKeys.forEachIndexed { idx, t ->
                    val step = idx + 1
                    out += OnionGhost(
                        timeMs = t,
                        deltaMs = t - clampedCurrent,
                        isBefore = false,
                        stepIndex = step,
                        alpha = alphaForStep(step, afterCount, config.minAlpha, config.maxAlpha),
                        colorArgb = config.afterColorArgb,
                    )
                }
            }
        }
        return out.sortedBy { it.timeMs }
    }

    fun computeTimingChart(
        currentTimeMs: Int,
        totalTimeMs: Int,
        fps: Int,
        config: OnionSkinConfig,
        keyframeTimesMs: List<Int> = emptyList(),
    ): List<TimingChartTick> {
        if (!config.enabled || totalTimeMs <= 0) return emptyList()
        val clampedCurrent = currentTimeMs.coerceIn(0, totalTimeMs)
        val ghosts = computeGhosts(clampedCurrent, totalTimeMs, fps, config, keyframeTimesMs)
        val beforeSet = ghosts.filter { it.isBefore }.map { it.timeMs }.toSet()
        val afterSet = ghosts.filter { !it.isBefore }.map { it.timeMs }.toSet()
        val keySet = keyframeTimesMs.map { it.coerceIn(0, totalTimeMs) }.toSet()
        val times = (beforeSet + afterSet + keySet + clampedCurrent).sorted()
        val span = totalTimeMs.toFloat()
        return times.map { t ->
            TimingChartTick(
                timeMs = t,
                normalized = (t.toFloat() / span).coerceIn(0f, 1f),
                isCurrent = t == clampedCurrent,
                isKeyframe = t in keySet,
                isGhostBefore = t in beforeSet,
                isGhostAfter = t in afterSet,
            )
        }
    }

    fun sampleLayerGhostRects(
        layer: Layer,
        ghosts: List<OnionGhost>,
        fps: Int,
    ): List<OnionLayerSnapshot> {
        if (ghosts.isEmpty()) return emptyList()
        val safeFps = fps.coerceAtLeast(1)
        return ghosts.map { ghost ->
            val sampled = layer.at(ghost.timeMs, safeFps)
            val loc = sampled.location
            val sc = sampled.scale
            OnionLayerSnapshot(
                ghost = ghost,
                x = loc.getOrElse(0) { 0f },
                y = loc.getOrElse(1) { 0f },
                scaleX = sc.getOrElse(0) { 1f },
                scaleY = sc.getOrElse(1) { 1f },
                rotationDeg = sampled.rotation,
                opacity = sampled.opacity,
            )
        }
    }

    fun sampleMotionPath(
        layer: Layer,
        currentTimeMs: Int,
        totalTimeMs: Int,
        fps: Int,
        samples: Int = 24,
    ): List<MotionPathSample> {
        if (totalTimeMs <= 0) return emptyList()
        val safeFps = fps.coerceAtLeast(1)
        val start = layer.startTime.coerceIn(0, totalTimeMs)
        val end = layer.endTime.coerceIn(start, totalTimeMs)
        val keys = layer.keyframeTimes().toSet()
        if (end <= start || samples <= 1) {
            val sampled = layer.at(start, safeFps)
            val loc = sampled.location
            return listOf(
                MotionPathSample(
                    timeMs = start,
                    x = loc.getOrElse(0) { 0f },
                    y = loc.getOrElse(1) { 0f },
                    isCurrent = start == currentTimeMs.coerceIn(0, totalTimeMs),
                    isKeyframe = start in keys,
                ),
            )
        }
        val count = samples.coerceAtLeast(2)
        val step = (end - start).toDouble() / (count - 1)
        val times = (0 until count).map { (start + it * step).roundToInt().coerceIn(start, end) }
        val allTimes = (times + keys.filter { it in start..end }).distinct().sorted()
        return allTimes.map { ms ->
            val sampled = layer.at(ms, safeFps)
            val loc = sampled.location
            MotionPathSample(
                timeMs = ms,
                x = loc.getOrElse(0) { 0f },
                y = loc.getOrElse(1) { 0f },
                isCurrent = ms == currentTimeMs.coerceIn(0, totalTimeMs),
                isKeyframe = ms in keys,
            )
        }
    }
}
