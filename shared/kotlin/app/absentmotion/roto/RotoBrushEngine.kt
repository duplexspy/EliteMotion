package app.absentmotion.roto

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow

enum class RotoTool {
    FOREGROUND,
    BACKGROUND,
    ERASE,
    REFINE_EDGE,
}

enum class RotoOverlayMode {
    RED_TINT,
    ALPHA_ONLY,
    ORIGINAL,
    ON_CHECKER,
}

enum class RotoOutputMode {
    CUTOUT_LAYER,
    SPLIT_FG_BG,
    REUSABLE_MATTE,
}

data class RotoPoint(val x: Float, val y: Float)

data class RotoStroke(
    val frameIndex: Int,
    val tool: RotoTool,
    val radiusPx: Float,
    val hardness: Float = 0.7f,
    val points: List<RotoPoint>,
)

data class RotoEdgeSettings(
    val featherPx: Float = 1.5f,
    val chokePx: Float = 0f,
    val contrast: Float = 1f,
    val decontaminateStrength: Float = 0f,
    val motionBlur: Float = 0f,
    val invert: Boolean = false,
)

class RotoMask(
    val width: Int,
    val height: Int,
    val alpha: FloatArray = FloatArray(width * height),
) {
    init {
        require(width > 0 && height > 0) { "Mask dimensions must be positive" }
        require(alpha.size == width * height) { "Alpha buffer size mismatch" }
    }

    fun copy(): RotoMask = RotoMask(width, height, alpha.copyOf())

    fun get(x: Int, y: Int): Float =
        alpha[y.coerceIn(0, height - 1) * width + x.coerceIn(0, width - 1)]

    fun set(x: Int, y: Int, value: Float) {
        if (x in 0 until width && y in 0 until height) {
            alpha[y * width + x] = value.coerceIn(0f, 1f)
        }
    }

    fun applyStroke(stroke: RotoStroke) {
        if (stroke.points.isEmpty()) return
        val radius = stroke.radiusPx.coerceAtLeast(1f)
        val hardness = stroke.hardness.coerceIn(0f, 1f)
        val target = when (stroke.tool) {
            RotoTool.FOREGROUND -> 1f
            RotoTool.BACKGROUND, RotoTool.ERASE -> 0f
            RotoTool.REFINE_EDGE -> -1f
        }
        if (stroke.points.size == 1) {
            stampDisc(stroke.points[0].x, stroke.points[0].y, radius, hardness, target)
            return
        }
        for ((a, b) in stroke.points.zipWithNext()) {
            val dist = hypot(b.x - a.x, b.y - a.y)
            val steps = max(1, ceil(dist / max(1f, radius * 0.35f)).toInt())
            for (i in 0..steps) {
                val u = i.toFloat() / steps
                stampDisc(a.x + (b.x - a.x) * u, a.y + (b.y - a.y) * u, radius, hardness, target)
            }
        }
    }

    private fun stampDisc(cx: Float, cy: Float, radius: Float, hardness: Float, target: Float) {
        val x0 = max(0, floor(cx - radius).toInt())
        val x1 = min(width - 1, ceil(cx + radius).toInt())
        val y0 = max(0, floor(cy - radius).toInt())
        val y1 = min(height - 1, ceil(cy + radius).toInt())
        val inner = radius * hardness
        val feather = max(0.5f, radius - inner)
        for (y in y0..y1) {
            for (x in x0..x1) {
                val d = hypot(x - cx, y - cy)
                if (d > radius) continue
                val w = if (d <= inner) 1f else (1f - (d - inner) / feather).coerceIn(0f, 1f)
                val idx = y * width + x
                if (target < 0f) {
                    val v = alpha[idx]
                    val sharpened = ((v - 0.5f) * 1.15f + 0.5f).coerceIn(0f, 1f)
                    alpha[idx] = v + (sharpened - v) * (w * 0.5f)
                } else {
                    alpha[idx] = alpha[idx] + (target - alpha[idx]) * w
                }
            }
        }
    }

    fun refined(settings: RotoEdgeSettings): RotoMask {
        var work = alpha.copyOf()
        val chokeSteps = settings.chokePx.toInt().coerceIn(-8, 8)
        if (chokeSteps != 0) {
            val dilate = chokeSteps > 0
            repeat(abs(chokeSteps)) {
                work = morph1px(work, dilate)
            }
        }
        val blurRadius = settings.featherPx.toInt().coerceIn(0, 12)
        if (blurRadius > 0) {
            work = boxBlurHorizontal(work, blurRadius)
            work = boxBlurVertical(work, blurRadius)
        }
        val contrast = settings.contrast.coerceIn(0.2f, 5f)
        if (abs(contrast - 1f) > 0.001f || settings.invert) {
            for (i in work.indices) {
                var v = work[i]
                if (abs(contrast - 1f) > 0.001f) {
                    v = ((v - 0.5f) * contrast + 0.5f).coerceIn(0f, 1f)
                }
                if (settings.invert) {
                    v = 1f - v
                }
                work[i] = v
            }
        }
        return RotoMask(width, height, work)
    }

    fun foregroundFraction(): Float {
        if (alpha.isEmpty()) return 0f
        var count = 0
        for (v in alpha) {
            if (v >= 0.5f) count += 1
        }
        return count.toFloat() / alpha.size
    }

    private fun morph1px(src: FloatArray, dilate: Boolean): FloatArray {
        val out = FloatArray(src.size)
        for (y in 0 until height) {
            val y0 = max(0, y - 1)
            val y1 = min(height - 1, y + 1)
            for (x in 0 until width) {
                val x0 = max(0, x - 1)
                val x1 = min(width - 1, x + 1)
                var best = src[y * width + x]
                for (ny in y0..y1) {
                    for (nx in x0..x1) {
                        val v = src[ny * width + nx]
                        best = if (dilate) max(best, v) else min(best, v)
                    }
                }
                out[y * width + x] = best
            }
        }
        return out
    }

    private fun boxBlurHorizontal(src: FloatArray, r: Int): FloatArray {
        val out = FloatArray(src.size)
        for (y in 0 until height) {
            val row = y * width
            for (x in 0 until width) {
                val x0 = max(0, x - r)
                val x1 = min(width - 1, x + r)
                var sum = 0f
                for (nx in x0..x1) sum += src[row + nx]
                out[row + x] = sum / (x1 - x0 + 1)
            }
        }
        return out
    }

    private fun boxBlurVertical(src: FloatArray, r: Int): FloatArray {
        val out = FloatArray(src.size)
        for (x in 0 until width) {
            for (y in 0 until height) {
                val y0 = max(0, y - r)
                val y1 = min(height - 1, y + r)
                var sum = 0f
                for (ny in y0..y1) sum += src[ny * width + x]
                out[y * width + x] = sum / (y1 - y0 + 1)
            }
        }
        return out
    }
}

object RotoBrushEngine {
    fun applyStrokes(base: RotoMask, strokes: List<RotoStroke>): RotoMask {
        val out = base.copy()
        for (stroke in strokes) {
            out.applyStroke(stroke)
        }
        return out
    }

    fun decontaminateColor(rgb: Int, alpha: Float, spillColor: Int, strength: Float): Int {
        val s = (strength * (1f - alpha)).coerceIn(0f, 1f)
        if (s <= 0.001f) return rgb
        val r = (rgb shr 16) and 0xff
        val g = (rgb shr 8) and 0xff
        val b = rgb and 0xff
        val sr = (spillColor shr 16) and 0xff
        val sg = (spillColor shr 8) and 0xff
        val sb = spillColor and 0xff
        val lum = (0.299f * r + 0.587f * g + 0.114f * b)
        val nr = (r + (lum - sr * 0.25f - r) * s).toInt().coerceIn(0, 255)
        val ng = (g + (lum - sg * 0.25f - g) * s).toInt().coerceIn(0, 255)
        val nb = (b + (lum - sb * 0.25f - b) * s).toInt().coerceIn(0, 255)
        return (rgb and 0xff000000.toInt()) or (nr shl 16) or (ng shl 8) or nb
    }

    fun blendEdge(rawAlpha: Float, confidence: Float, settings: RotoEdgeSettings): Float {
        val c = confidence.coerceIn(0f, 1f)
        val base = rawAlpha.coerceIn(0f, 1f)
        val sharpened = ((base - 0.5f) * settings.contrast.coerceIn(0.2f, 5f) + 0.5f).coerceIn(0f, 1f)
        return (base + (sharpened - base) * c).let { if (settings.invert) 1f - it else it }
    }

    fun edgeSnapStrength(lumaCenter: Float, lumaNeighbor: Float): Float {
        val delta = abs(lumaCenter - lumaNeighbor).coerceIn(0f, 1f)
        return (1f - (delta * 2.5f).pow(1.2f)).coerceIn(0f, 1f)
    }
}
