package app.absentmotion.roto

import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import kotlin.math.floor

data class MotionVector(val dx: Float, val dy: Float)

data class RotoFreezeState(
    val layerId: Long,
    val startFrame: Int,
    val endFrame: Int,
    val cachedFrames: Int,
    val frozen: Boolean,
)

class RotoFrameCache(private val baseDir: File) {
    fun layerDir(layerId: Long): File = File(baseDir, "roto/$layerId").apply { mkdirs() }

    private fun frameFile(layerId: Long, frameIndex: Int): File =
        File(layerDir(layerId), "f_${frameIndex.toString().padStart(6, '0')}.rmask")

    fun save(layerId: Long, frameIndex: Int, mask: RotoMask) {
        val file = frameFile(layerId, frameIndex)
        DataOutputStream(FileOutputStream(file)).use { out ->
            out.writeInt(mask.width)
            out.writeInt(mask.height)
            for (v in mask.alpha) {
                out.writeByte((v.coerceIn(0f, 1f) * 255f).toInt())
            }
        }
    }

    fun load(layerId: Long, frameIndex: Int): RotoMask? {
        val file = frameFile(layerId, frameIndex)
        if (!file.isFile) return null
        DataInputStream(FileInputStream(file)).use { input ->
            val w = input.readInt()
            val h = input.readInt()
            if (w <= 0 || h <= 0) return null
            val alpha = FloatArray(w * h)
            for (i in alpha.indices) {
                alpha[i] = input.readUnsignedByte() / 255f
            }
            return RotoMask(w, h, alpha)
        }
    }

    fun countCached(layerId: Long): Int =
        layerDir(layerId).listFiles { f -> f.isFile && f.extension == "rmask" }?.size ?: 0

    fun clear(layerId: Long) {
        layerDir(layerId).deleteRecursively()
    }
}

object RotoPropagator {
    fun warpMask(mask: RotoMask, vector: MotionVector): RotoMask {
        val out = RotoMask(mask.width, mask.height)
        for (y in 0 until mask.height) {
            val sy = y - vector.dy
            for (x in 0 until mask.width) {
                val sx = x - vector.dx
                out.set(x, y, sampleBilinear(mask, sx, sy))
            }
        }
        return out
    }

    private fun sampleBilinear(mask: RotoMask, x: Float, y: Float): Float {
        if (x < 0f || y < 0f || x >= mask.width - 1f || y >= mask.height - 1f) {
            if (x < 0f || y < 0f || x > mask.width - 1f || y > mask.height - 1f) return 0f
            return mask.get(x.toInt(), y.toInt())
        }
        val x0 = floor(x).toInt()
        val y0 = floor(y).toInt()
        val fx = x - x0
        val fy = y - y0
        val a = mask.get(x0, y0)
        val b = mask.get(x0 + 1, y0)
        val c = mask.get(x0, y0 + 1)
        val d = mask.get(x0 + 1, y0 + 1)
        val top = a + (b - a) * fx
        val bottom = c + (d - c) * fx
        return top + (bottom - top) * fy
    }

    fun propagateSpan(
        seedFrame: Int,
        seedMask: RotoMask,
        startFrame: Int,
        endFrame: Int,
        corrections: Map<Int, List<RotoStroke>> = emptyMap(),
        motionEstimator: (fromFrame: Int, toFrame: Int) -> MotionVector = { _, _ -> MotionVector(0f, 0f) },
        onProgress: (frameIndex: Int, completed: Int, total: Int) -> Unit = { _, _, _ -> },
    ): Map<Int, RotoMask> {
        val lo = minOf(startFrame, endFrame, seedFrame)
        val hi = maxOf(startFrame, endFrame, seedFrame)
        val total = (hi - lo + 1).coerceAtLeast(1)
        val results = LinkedHashMap<Int, RotoMask>(total)
        val seeded = corrections[seedFrame]?.let { RotoBrushEngine.applyStrokes(seedMask, it) } ?: seedMask.copy()
        results[seedFrame] = seeded
        var done = 1
        onProgress(seedFrame, done, total)

        var current = seeded
        for (frame in (seedFrame + 1)..hi) {
            val warped = warpMask(current, motionEstimator(frame - 1, frame))
            current = corrections[frame]?.let { RotoBrushEngine.applyStrokes(warped, it) } ?: warped
            results[frame] = current
            done += 1
            onProgress(frame, done, total)
        }

        current = seeded
        for (frame in (seedFrame - 1) downTo lo) {
            val warped = warpMask(current, motionEstimator(frame + 1, frame))
            current = corrections[frame]?.let { RotoBrushEngine.applyStrokes(warped, it) } ?: warped
            results[frame] = current
            done += 1
            onProgress(frame, done, total)
        }

        return results
    }

    fun freezeToCache(
        cache: RotoFrameCache,
        layerId: Long,
        frames: Map<Int, RotoMask>,
    ): RotoFreezeState {
        for ((frame, mask) in frames) {
            cache.save(layerId, frame, mask)
        }
        val minF = frames.keys.minOrNull() ?: 0
        val maxF = frames.keys.maxOrNull() ?: 0
        return RotoFreezeState(
            layerId = layerId,
            startFrame = minF,
            endFrame = maxF,
            cachedFrames = frames.size,
            frozen = frames.isNotEmpty(),
        )
    }
}
