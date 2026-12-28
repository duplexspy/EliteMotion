package app.absentmotion.editor

import app.absentmotion.ai.Chunk
import app.absentmotion.ai.Word
import app.absentmotion.ai.chunkWords
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.trimmedTo
import kotlin.math.roundToInt

data class TranscriptWord(
    val id: Int,
    val text: String,
    val startMs: Int,
    val endMs: Int,
    val deleted: Boolean = false,
    val glued: Boolean = false,
)

data class TimeRange(val startMs: Int, val endMs: Int) {
    val durationMs: Int get() = (endMs - startMs).coerceAtLeast(0)
}

data class CutSegment(
    val originalStartMs: Int,
    val originalEndMs: Int,
    val outputStartMs: Int,
    val outputEndMs: Int,
) {
    val durationMs: Int get() = (originalEndMs - originalStartMs).coerceAtLeast(0)
}

data class TranscriptPlan(
    val totalOriginalMs: Int,
    val removedRanges: List<TimeRange>,
    val keptSegments: List<CutSegment>,
    val totalOutputMs: Int,
    val remainingWords: List<TranscriptWord>,
) {
    val removedMs: Int get() = (totalOriginalMs - totalOutputMs).coerceAtLeast(0)
}

object TranscriptEdit {
    fun fromWords(words: List<Word>): List<TranscriptWord> =
        words.mapIndexed { index, word ->
            val start = word.startMs.coerceAtLeast(0)
            val end = maxOf(word.endMs, start + 1)
            TranscriptWord(id = index, text = word.text, startMs = start, endMs = end, deleted = false, glued = word.glued)
        }

    fun fromChunks(chunks: List<Chunk>): List<TranscriptWord> {
        val out = ArrayList<TranscriptWord>()
        var nextId = 0
        for (chunk in chunks) {
            val tokens = chunk.text.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (tokens.isEmpty() || chunk.endMs <= chunk.startMs) continue
            val start = chunk.startMs.coerceAtLeast(0)
            val span = (chunk.endMs - start).toDouble()
            val totalWeight = tokens.sumOf { it.length.coerceAtLeast(1) }.toDouble()
            var cursor = start.toDouble()
            tokens.forEachIndexed { idx, token ->
                val weight = token.length.coerceAtLeast(1).toDouble() / totalWeight
                val segStart = cursor.roundToInt()
                val segEnd = if (idx == tokens.lastIndex) chunk.endMs else maxOf(segStart + 1, (cursor + span * weight).roundToInt())
                out += TranscriptWord(id = nextId++, text = token, startMs = segStart, endMs = maxOf(segEnd, segStart + 1))
                cursor += span * weight
            }
        }
        return out
    }

    fun toggleWord(words: List<TranscriptWord>, wordId: Int): List<TranscriptWord> =
        words.map { if (it.id == wordId) it.copy(deleted = !it.deleted) else it }

    fun deleteRange(words: List<TranscriptWord>, fromIndex: Int, toIndex: Int): List<TranscriptWord> {
        if (words.isEmpty()) return words
        val lo = minOf(fromIndex, toIndex).coerceIn(0, words.lastIndex)
        val hi = maxOf(fromIndex, toIndex).coerceIn(0, words.lastIndex)
        return words.mapIndexed { index, word -> if (index in lo..hi) word.copy(deleted = true) else word }
    }

    fun restoreAll(words: List<TranscriptWord>): List<TranscriptWord> =
        words.map { if (it.deleted) it.copy(deleted = false) else it }

    fun mergeRanges(ranges: List<TimeRange>, mergeGapMs: Int = 0): List<TimeRange> {
        val gap = mergeGapMs.coerceAtLeast(0)
        val valid = ranges.filter { it.endMs > it.startMs }.sortedWith(compareBy<TimeRange> { it.startMs }.thenBy { it.endMs })
        if (valid.isEmpty()) return emptyList()
        val merged = ArrayList<TimeRange>()
        var current = valid.first()
        for (i in 1 until valid.size) {
            val next = valid[i]
            if (next.startMs <= current.endMs + gap) {
                current = TimeRange(current.startMs, maxOf(current.endMs, next.endMs))
            } else {
                merged += current
                current = next
            }
        }
        merged += current
        return merged
    }

    fun planCuts(words: List<TranscriptWord>, totalDurationMs: Int, mergeGapMs: Int = 0): TranscriptPlan {
        val inferredEnd = words.maxOfOrNull { it.endMs } ?: 0
        val total = maxOf(totalDurationMs, inferredEnd).coerceAtLeast(0)
        val rawRemoved = words.filter { it.deleted }.mapNotNull { w ->
            val a = w.startMs.coerceIn(0, total)
            val b = w.endMs.coerceIn(0, total)
            if (b > a) TimeRange(a, b) else null
        }
        val removed = mergeRanges(rawRemoved, mergeGapMs)
        val kept = ArrayList<CutSegment>()
        var origCursor = 0
        var outCursor = 0

        for (cut in removed) {
            if (cut.startMs > origCursor) {
                val dur = cut.startMs - origCursor
                kept += CutSegment(origCursor, cut.startMs, outCursor, outCursor + dur)
                outCursor += dur
            }
            origCursor = maxOf(origCursor, cut.endMs)
        }
        if (origCursor < total) {
            val dur = total - origCursor
            kept += CutSegment(origCursor, total, outCursor, outCursor + dur)
            outCursor += dur
        }

        val partialPlan = TranscriptPlan(total, removed, kept, outCursor, emptyList())
        val shiftedWords = words.filterNot { it.deleted }.mapNotNull { w ->
            val start = remapTime(w.startMs.coerceIn(0, total), partialPlan)
                ?: kept.firstOrNull { it.originalStartMs >= w.startMs }?.outputStartMs
                ?: return@mapNotNull null
            val rawEnd = remapTime(w.endMs.coerceIn(0, total), partialPlan)
                ?: kept.lastOrNull { it.originalEndMs <= w.endMs }?.outputEndMs
                ?: start
            val end = maxOf(rawEnd, start + 1).coerceAtMost(maxOf(outCursor, start + 1))
            w.copy(startMs = start, endMs = end)
        }

        return partialPlan.copy(remainingWords = shiftedWords)
    }

    fun remapTime(originalMs: Int, plan: TranscriptPlan): Int? {
        for (seg in plan.keptSegments) {
            if (originalMs in seg.originalStartMs..seg.originalEndMs) {
                return seg.outputStartMs + (originalMs - seg.originalStartMs)
            }
        }
        return null
    }

    fun applyToLayer(
        layer: Layer,
        plan: TranscriptPlan,
        mediaMs: Int = Int.MAX_VALUE,
        nextId: () -> Long = Layer::newId,
    ): List<Layer> {
        val result = ArrayList<Layer>()
        for (seg in plan.keptSegments) {
            val a = maxOf(layer.startTime, seg.originalStartMs)
            val b = minOf(layer.endTime, seg.originalEndMs)
            if (b <= a) continue
            val trimmed = layer.trimmedTo(a, b, mediaMs)
            val shiftedStart = seg.outputStartMs + (a - seg.originalStartMs)
            val moved = trimmed.movedTo(shiftedStart)
            result += if (result.isEmpty()) moved else moved.withId(nextId())
        }
        return result
    }

    fun applyToScene(
        scene: Scene,
        layerId: Long,
        plan: TranscriptPlan,
        nextId: () -> Long = Layer::newId,
    ): Scene {
        val target = scene.layer(layerId) ?: return scene
        val mediaMs = target.mediaFill?.uri?.let(scene::media)?.duration
            ?.takeIf { it > 0L }
            ?.let { (it / 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt() }
            ?: target.node["src"]?.let(scene::media)?.duration
                ?.takeIf { it > 0L }
                ?.let { (it / 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt() }
            ?: Int.MAX_VALUE
        val pieces = applyToLayer(target, plan, mediaMs, nextId)
        val index = scene.layers.indexOfFirst { it.id == layerId }
        if (index < 0) return scene
        val updated = ArrayList(scene.layers)
        updated.removeAt(index)
        updated.addAll(index, pieces)
        return scene.withLayers(updated)
    }

    fun toChunks(words: List<TranscriptWord>, maxWords: Int = 4): List<Chunk> {
        val active = words.filterNot { it.deleted }.map { Word(it.text, it.startMs, it.endMs, it.glued) }
        if (active.isEmpty()) return emptyList()
        return chunkWords(active, maxWords)
    }
}
