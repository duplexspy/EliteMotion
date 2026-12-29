package app.absentmotion.editor

import app.absentmotion.model.Layer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class AnchorPreset(val normX: Float, val normY: Float) {
    TOP_LEFT(0f, 0f),
    TOP_CENTER(0.5f, 0f),
    TOP_RIGHT(1f, 0f),
    MIDDLE_LEFT(0f, 0.5f),
    CENTER(0.5f, 0.5f),
    MIDDLE_RIGHT(1f, 0.5f),
    BOTTOM_LEFT(0f, 1f),
    BOTTOM_CENTER(0.5f, 1f),
    BOTTOM_RIGHT(1f, 1f),
}

enum class StaggerOrder {
    FORWARD,
    REVERSE,
    CENTER_OUT,
    RANDOM,
}

data class QuickDockItem(
    val id: String,
    val label: String,
    val actionKey: String,
)

class QuickActionDock(private val maxItems: Int = 8) {
    private val items = mutableListOf<QuickDockItem>()

    fun pinned(): List<QuickDockItem> = items.toList()

    fun pin(item: QuickDockItem): Boolean {
        if (items.any { it.id == item.id }) return true
        if (items.size >= maxItems) return false
        items.add(item)
        return true
    }

    fun unpin(id: String): Boolean = items.removeAll { it.id == id }
}

object EaseClipboard {
    @Volatile
    private var copiedEase: String? = null

    fun copy(easeSpec: String) {
        copiedEase = easeSpec
    }

    fun paste(): String? = copiedEase

    fun clear() {
        copiedEase = null
    }
}

object WorkflowHelpers {
    fun slipLayer(layer: Layer, deltaMs: Int, mediaDurationMs: Int): Layer {
        val currentIn = layer.node["inTime"]?.toIntOrNull() ?: 0
        val clipDuration = (layer.endTime - layer.startTime).coerceAtLeast(1)
        val maxIn = (mediaDurationMs - clipDuration).coerceAtLeast(0)
        val nextIn = (currentIn + deltaMs).coerceIn(0, maxIn)
        val nextOut = (nextIn + clipDuration).coerceAtMost(mediaDurationMs.coerceAtLeast(clipDuration))
        return layer.copy(
            node = layer.node
                .with("inTime", nextIn.toString())
                .with("outTime", nextOut.toString()),
        )
    }

    fun anchorOffset(width: Float, height: Float, preset: AnchorPreset): Pair<Float, Float> {
        val ax = (preset.normX - 0.5f) * width
        val ay = (preset.normY - 0.5f) * height
        return ax to ay
    }

    fun springValue(
        elapsedSec: Float,
        amplitude: Float = 1f,
        frequencyHz: Float = 3f,
        decay: Float = 5f,
    ): Float {
        if (elapsedSec <= 0f) return 0f
        val omega = 2f * PI.toFloat() * frequencyHz
        return (amplitude * exp(-decay * elapsedSec) * sin(omega * elapsedSec))
    }

    fun staggerLayers(
        layers: List<Layer>,
        stepMs: Int,
        order: StaggerOrder,
        seed: Long = 42L,
    ): List<Layer> {
        if (layers.isEmpty()) return emptyList()
        val orderedIndices = when (order) {
            StaggerOrder.FORWARD -> layers.indices.toList()
            StaggerOrder.REVERSE -> layers.indices.reversed()
            StaggerOrder.CENTER_OUT -> {
                val center = (layers.size - 1) / 2.0
                layers.indices.sortedBy { abs(it - center) }
            }
            StaggerOrder.RANDOM -> layers.indices.shuffled(Random(seed))
        }
        val offsets = IntArray(layers.size)
        orderedIndices.forEachIndexed { rank, idx ->
            offsets[idx] = rank * stepMs
        }
        return layers.mapIndexed { idx, layer ->
            val shift = offsets[idx]
            val duration = (layer.endTime - layer.startTime).coerceAtLeast(1)
            val newStart = (layer.startTime + shift).coerceAtLeast(0)
            layer.copy(
                node = layer.node
                    .with("startTime", newStart.toString())
                    .with("endTime", (newStart + duration).toString()),
            )
        }
    }

    fun batchRename(
        layers: List<Layer>,
        prefix: String,
        startIndex: Int = 1,
        padWidth: Int = 2,
    ): List<Layer> {
        val cleanPrefix = prefix.ifBlank { "Clip" }
        return layers.mapIndexed { idx, layer ->
            val label = "${cleanPrefix}_${(startIndex + idx).toString().padStart(padWidth, '0')}"
            layer.copy(node = layer.node.with("label", label))
        }
    }

    fun searchFxEntries(query: String, entries: List<String>, limit: Int = 20): List<String> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return entries.take(limit)
        return entries
            .filter { it.lowercase().contains(q) }
            .sortedWith(
                compareBy<String> { !it.lowercase().startsWith(q) }
                    .thenBy { it.length },
            )
            .take(limit)
    }
}
