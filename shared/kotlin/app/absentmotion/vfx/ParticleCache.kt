package app.absentmotion.vfx

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File

class ParticleCache(
    private var budgetBytes: Long = VfxQualityProfile.BALANCED.cacheBudgetBytes,
    private val diskDir: File? = null,
) {
    private data class CacheKey(val configHash: Int, val frameIndex: Int)

    private val entries = object : LinkedHashMap<CacheKey, RenderSnapshot>(64, 0.75f, true) {}
    private var bytesUsed: Long = 0L
    private var hitCount: Long = 0L
    private var missCount: Long = 0L
    private var totalBakeFrames: Int = 0

    @Synchronized
    fun setBudgetBytes(newBudget: Long) {
        budgetBytes = newBudget.coerceAtLeast(256L * 1024L)
        evictIfNeeded()
    }

    @Synchronized
    fun setTotalBakeFrames(totalFrames: Int) {
        totalBakeFrames = totalFrames.coerceAtLeast(0)
    }

    @Synchronized
    fun put(configHash: Int, snapshot: RenderSnapshot, persistToDisk: Boolean = false) {
        val key = CacheKey(configHash, snapshot.frameIndex)
        val previous = entries.remove(key)
        if (previous != null) {
            bytesUsed -= previous.estimatedBytes()
        }
        val size = snapshot.estimatedBytes()
        if (size <= budgetBytes) {
            entries[key] = snapshot
            bytesUsed += size
            evictIfNeeded()
        }
        if (persistToDisk && diskDir != null) {
            saveFrameToDisk(configHash, snapshot)
        }
    }

    @Synchronized
    fun get(configHash: Int, frameIndex: Int): RenderSnapshot? {
        val key = CacheKey(configHash, frameIndex)
        val mem = entries[key]
        if (mem != null) {
            hitCount++
            return mem
        }
        val disk = loadFrameFromDisk(configHash, frameIndex)
        if (disk != null) {
            hitCount++
            val size = disk.estimatedBytes()
            if (size <= budgetBytes) {
                entries[key] = disk
                bytesUsed += size
                evictIfNeeded()
            }
            return disk
        }
        missCount++
        return null
    }

    @Synchronized
    fun nearestAtOrBefore(configHash: Int, frameIndex: Int): RenderSnapshot? {
        var bestFrame = Int.MIN_VALUE
        var best: RenderSnapshot? = null
        for ((k, v) in entries) {
            if (k.configHash == configHash && k.frameIndex <= frameIndex && k.frameIndex > bestFrame) {
                bestFrame = k.frameIndex
                best = v
            }
        }
        return best
    }

    @Synchronized
    fun clearForConfig(configHash: Int) {
        val iter = entries.entries.iterator()
        while (iter.hasNext()) {
            val e = iter.next()
            if (e.key.configHash == configHash) {
                bytesUsed -= e.value.estimatedBytes()
                iter.remove()
            }
        }
        if (diskDir != null && diskDir.exists()) {
            val prefix = "vfx_${configHash}_"
            diskDir.listFiles()?.forEach { file ->
                if (file.name.startsWith(prefix)) file.delete()
            }
        }
    }

    @Synchronized
    fun clearAll() {
        entries.clear()
        bytesUsed = 0L
        hitCount = 0L
        missCount = 0L
        totalBakeFrames = 0
        if (diskDir != null && diskDir.exists()) {
            diskDir.listFiles()?.forEach { file ->
                if (file.name.startsWith("vfx_") && file.name.endsWith(".bin")) file.delete()
            }
        }
    }

    @Synchronized
    fun status(): VfxCacheStatus = VfxCacheStatus(
        cachedFrames = entries.size,
        totalBakeFrames = totalBakeFrames,
        bytesUsed = bytesUsed.coerceAtLeast(0L),
        budgetBytes = budgetBytes,
        hitCount = hitCount,
        missCount = missCount,
        diskBacked = diskDir != null,
    )

    private fun evictIfNeeded() {
        val iter = entries.entries.iterator()
        while (bytesUsed > budgetBytes && iter.hasNext()) {
            val oldest = iter.next()
            bytesUsed -= oldest.value.estimatedBytes()
            iter.remove()
        }
        if (bytesUsed < 0L) bytesUsed = 0L
    }

    private fun frameFile(configHash: Int, frameIndex: Int): File? {
        val dir = diskDir ?: return null
        if (!dir.exists()) dir.mkdirs()
        return File(dir, "vfx_${configHash}_${frameIndex}.bin")
    }

    private fun saveFrameToDisk(configHash: Int, snapshot: RenderSnapshot) {
        val file = frameFile(configHash, snapshot.frameIndex) ?: return
        file.writeBytes(encodeSnapshot(snapshot))
    }

    private fun loadFrameFromDisk(configHash: Int, frameIndex: Int): RenderSnapshot? {
        val dir = diskDir ?: return null
        val file = File(dir, "vfx_${configHash}_${frameIndex}.bin")
        if (!file.exists()) return null
        return runCatching { decodeSnapshot(file.readBytes()) }.getOrNull()
    }

    companion object {
        private const val MAGIC = 0x56465831
        private const val VERSION = 1

        fun encodeSnapshot(snapshot: RenderSnapshot): ByteArray {
            val n = snapshot.count
            val baos = ByteArrayOutputStream(20 + n * 36)
            DataOutputStream(baos).use { out ->
                out.writeInt(MAGIC)
                out.writeInt(VERSION)
                out.writeInt(snapshot.frameIndex)
                out.writeFloat(snapshot.timeSec)
                out.writeInt(n)
                for (i in 0 until n * 3) out.writeFloat(snapshot.positions[i])
                for (i in 0 until n * 3) out.writeFloat(snapshot.velocities[i])
                for (i in 0 until n) out.writeInt(snapshot.colorsArgb[i])
                for (i in 0 until n) out.writeFloat(snapshot.sizes[i])
                for (i in 0 until n) out.writeFloat(snapshot.ages[i])
                for (i in 0 until n) out.writeFloat(snapshot.opacities[i])
                for (i in 0 until n) out.writeFloat(snapshot.rotations[i])
            }
            return baos.toByteArray()
        }

        fun decodeSnapshot(bytes: ByteArray): RenderSnapshot {
            DataInputStream(ByteArrayInputStream(bytes)).use { inp ->
                val magic = inp.readInt()
                require(magic == MAGIC) { "Invalid VFX cache magic" }
                val version = inp.readInt()
                require(version == VERSION) { "Unsupported VFX cache version: $version" }
                val frameIndex = inp.readInt()
                val timeSec = inp.readFloat()
                val n = inp.readInt()
                require(n >= 0) { "Negative particle count" }
                val positions = FloatArray(n * 3) { inp.readFloat() }
                val velocities = FloatArray(n * 3) { inp.readFloat() }
                val colors = IntArray(n) { inp.readInt() }
                val sizes = FloatArray(n) { inp.readFloat() }
                val ages = FloatArray(n) { inp.readFloat() }
                val opacities = FloatArray(n) { inp.readFloat() }
                val rotations = FloatArray(n) { inp.readFloat() }
                return RenderSnapshot(
                    frameIndex = frameIndex,
                    timeSec = timeSec,
                    count = n,
                    positions = positions,
                    velocities = velocities,
                    colorsArgb = colors,
                    sizes = sizes,
                    ages = ages,
                    opacities = opacities,
                    rotations = rotations,
                )
            }
        }
    }
}
