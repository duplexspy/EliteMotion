package app.absentmotion.editor

import app.absentmotion.model.Easing
import app.absentmotion.model.KeyScope
import app.absentmotion.model.Keyframe
import app.absentmotion.model.Layer
import app.absentmotion.model.XmlNode
import app.absentmotion.model.effects
import app.absentmotion.model.keyframes
import app.absentmotion.model.reversed
import app.absentmotion.model.withKeyframes
import kotlin.math.abs

const val KEY_SELECT_EPSILON = 1e-4f

data class KeyframeId(val path: List<Int>, val names: List<String>, val t: Float)

data class KeyframeSelection(val items: Set<KeyframeId> = emptySet()) {
    val isEmpty: Boolean get() = items.isEmpty()
    val size: Int get() = items.size

    fun contains(path: List<Int>, t: Float, epsilon: Float = KEY_SELECT_EPSILON): Boolean =
        items.any { it.path == path && abs(it.t - t) <= epsilon }

    fun toggle(id: KeyframeId, epsilon: Float = KEY_SELECT_EPSILON): KeyframeSelection {
        val match = items.firstOrNull { it.path == id.path && abs(it.t - id.t) <= epsilon }
        return if (match != null) KeyframeSelection(items - match) else KeyframeSelection(items + id)
    }

    operator fun plus(ids: Collection<KeyframeId>): KeyframeSelection = KeyframeSelection(items + ids)

    operator fun minus(ids: Collection<KeyframeId>): KeyframeSelection = KeyframeSelection(items - ids.toSet())

    fun clear(): KeyframeSelection = KeyframeSelection()
}

data class CopiedBatchKey(
    val path: List<Int>,
    val names: List<String>,
    val key: Keyframe,
    val offsetFromFirst: Float,
    val leaf: XmlNode? = null,
)

private val XmlNode.batchTag: String get() = listOfNotNull(name, this["name"], this["id"]).joinToString(":")

private fun Layer.scopeRoot(scope: KeyScope?): XmlNode? =
    if (scope == null) node else scope.ref?.let(::element) ?: effects.getOrNull(scope.effectIndex)

private fun Layer.collectKeyframeIds(scope: KeyScope?, predicate: (Keyframe) -> Boolean): KeyframeSelection {
    val only = if (scope == null) null else scopeRoot(scope) ?: return KeyframeSelection()
    val out = LinkedHashSet<KeyframeId>()
    fun walk(n: XmlNode, path: List<Int>, names: List<String>, inside: Boolean) {
        if (n.name == "speedMap" || n.name == "scene") return
        val here = inside || n === only
        if (here) {
            for (k in n.keyframes) {
                if (predicate(k)) out += KeyframeId(path, names, k.t)
            }
        }
        n.children.forEachIndexed { i, child ->
            if (child.name != "kf") walk(child, path + i, names + child.batchTag, here)
        }
    }
    walk(node, emptyList(), emptyList(), only == null)
    return KeyframeSelection(out)
}

fun Layer.selectAllKeyframes(scope: KeyScope? = null): KeyframeSelection =
    collectKeyframeIds(scope) { true }

fun Layer.selectKeyframesInRange(
    fromT: Float,
    toT: Float,
    scope: KeyScope? = null,
    epsilon: Float = KEY_SELECT_EPSILON,
): KeyframeSelection {
    val lo = minOf(fromT, toT) - epsilon
    val hi = maxOf(fromT, toT) + epsilon
    return collectKeyframeIds(scope) { it.t in lo..hi }
}

private fun putLastWriteWins(list: MutableList<Keyframe>, incoming: Keyframe, epsilon: Float) {
    list.removeAll { abs(it.t - incoming.t) <= epsilon }
    list += incoming
}

private fun XmlNode.transformKeyframeNodes(
    selection: KeyframeSelection,
    epsilon: Float,
    transform: (path: List<Int>, names: List<String>, allKeys: List<Keyframe>, selectedIndices: List<Int>) -> List<Keyframe>,
): XmlNode {
    if (selection.isEmpty) return this
    val grouped = selection.items.groupBy { it.path }
    fun walk(n: XmlNode, path: List<Int>, names: List<String>): XmlNode {
        if (n.name == "speedMap" || n.name == "scene") return n
        var updated = n
        val targets = grouped[path]
        if (targets != null && n.keyframes.isNotEmpty()) {
            val all = n.keyframes
            val selectedIndices = all.indices.filter { idx ->
                targets.any { abs(it.t - all[idx].t) <= epsilon }
            }
            if (selectedIndices.isNotEmpty()) {
                val nextKeys = transform(path, names, all, selectedIndices)
                updated = if (nextKeys.isEmpty()) {
                    val fallbackValue = all[selectedIndices.first()].v
                    n.copy(children = n.children.filterNot { it.name == "kf" }).with("value", fallbackValue)
                } else {
                    n.withKeyframes(nextKeys)
                }
            }
        }
        val children = updated.children
        if (children.isEmpty()) return updated
        var changed = false
        val nextChildren = children.mapIndexed { i, child ->
            if (child.name == "kf") child else {
                val next = walk(child, path + i, names + child.batchTag)
                if (next !== child) changed = true
                next
            }
        }
        return if (changed) updated.copy(children = nextChildren) else updated
    }
    return walk(this, emptyList(), emptyList())
}

fun Layer.shiftSelectedKeyframes(
    selection: KeyframeSelection,
    deltaT: Float,
    epsilon: Float = KEY_SELECT_EPSILON,
): Pair<Layer, KeyframeSelection> {
    if (selection.isEmpty || !deltaT.isFinite() || deltaT == 0f) return this to selection
    val nextSelection = LinkedHashSet<KeyframeId>()
    val nextNode = node.transformKeyframeNodes(selection, epsilon) { path, names, all, selectedIndices ->
        val selectedSet = selectedIndices.toSet()
        val result = all.filterIndexed { i, _ -> i !in selectedSet }.toMutableList()
        val shifted = selectedIndices.map { all[it] }.sortedBy { it.t }
        for (key in shifted) {
            val newT = (key.t + deltaT).coerceIn(0f, 1f)
            putLastWriteWins(result, key.copy(t = newT), epsilon)
            nextSelection.removeAll { it.path == path && abs(it.t - newT) <= epsilon }
            nextSelection += KeyframeId(path, names, newT)
        }
        result.sortedBy { it.t }
    }
    return copy(node = nextNode) to KeyframeSelection(nextSelection)
}

fun Layer.scaleSelectedKeyframes(
    selection: KeyframeSelection,
    factor: Float,
    anchorT: Float? = null,
    epsilon: Float = KEY_SELECT_EPSILON,
): Pair<Layer, KeyframeSelection> {
    if (selection.isEmpty || !factor.isFinite() || factor <= 0f) return this to selection
    val anchor = (anchorT ?: selection.items.minOf { it.t }).coerceIn(0f, 1f)
    val nextSelection = LinkedHashSet<KeyframeId>()
    val nextNode = node.transformKeyframeNodes(selection, epsilon) { path, names, all, selectedIndices ->
        val selectedSet = selectedIndices.toSet()
        val result = all.filterIndexed { i, _ -> i !in selectedSet }.toMutableList()
        val scaled = selectedIndices.map { all[it] }.sortedBy { it.t }
        for (key in scaled) {
            val newT = (anchor + (key.t - anchor) * factor).coerceIn(0f, 1f)
            putLastWriteWins(result, key.copy(t = newT), epsilon)
            nextSelection.removeAll { it.path == path && abs(it.t - newT) <= epsilon }
            nextSelection += KeyframeId(path, names, newT)
        }
        result.sortedBy { it.t }
    }
    return copy(node = nextNode) to KeyframeSelection(nextSelection)
}

private fun reverseEasingText(raw: String?): String? {
    if (raw.isNullOrBlank()) return null
    val parsed = Easing.parse(raw)
    if (parsed.isLinear) return null
    return parsed.reversed()?.toString()
}

fun Layer.reverseSelectedKeyframes(
    selection: KeyframeSelection,
    epsilon: Float = KEY_SELECT_EPSILON,
): Layer {
    if (selection.isEmpty) return this
    val minT = selection.items.minOf { it.t }
    val maxT = selection.items.maxOf { it.t }
    val spanSum = minT + maxT
    val nextNode = node.transformKeyframeNodes(selection, epsilon) { _, _, all, selectedIndices ->
        val selectedSet = selectedIndices.toSet()
        val selected = selectedIndices.map { all[it] }.sortedBy { it.t }
        val result = all.filterIndexed { i, _ -> i !in selectedSet }.toMutableList()
        val lastIdx = selected.lastIndex
        for (j in 0..lastIdx) {
            val orig = selected[lastIdx - j]
            val newT = (spanSum - orig.t).coerceIn(0f, 1f)
            val newEasing = if (j == 0) selected[0].e else reverseEasingText(selected[lastIdx - j + 1].e)
            putLastWriteWins(result, orig.copy(t = newT, e = newEasing), epsilon)
        }
        result.sortedBy { it.t }
    }
    return copy(node = nextNode)
}

fun Layer.deleteSelectedKeyframes(
    selection: KeyframeSelection,
    epsilon: Float = KEY_SELECT_EPSILON,
): Layer {
    if (selection.isEmpty) return this
    val nextNode = node.transformKeyframeNodes(selection, epsilon) { _, _, all, selectedIndices ->
        val selectedSet = selectedIndices.toSet()
        all.filterIndexed { i, _ -> i !in selectedSet }
    }
    return copy(node = nextNode)
}

fun Layer.copySelectedKeyframes(
    selection: KeyframeSelection,
    epsilon: Float = KEY_SELECT_EPSILON,
): List<CopiedBatchKey> {
    if (selection.isEmpty) return emptyList()
    val minT = selection.items.minOf { it.t }
    val grouped = selection.items.groupBy { it.path }
    val out = ArrayList<CopiedBatchKey>()
    fun walk(n: XmlNode, path: List<Int>, names: List<String>) {
        if (n.name == "speedMap" || n.name == "scene") return
        val targets = grouped[path]
        if (targets != null) {
            val leaf = XmlNode(n.name, n.attrs.filterKeys { k -> k == "name" || k == "type" || k == "id" })
            for (k in n.keyframes) {
                if (targets.any { abs(it.t - k.t) <= epsilon }) {
                    out += CopiedBatchKey(path, names, k, k.t - minT, leaf)
                }
            }
        }
        n.children.forEachIndexed { i, child ->
            if (child.name != "kf") walk(child, path + i, names + child.batchTag)
        }
    }
    walk(node, emptyList(), emptyList())
    return out.sortedBy { it.offsetFromFirst }
}

fun Layer.pasteBatchKeyframes(
    keys: List<CopiedBatchKey>,
    atT: Float,
    epsilon: Float = KEY_SELECT_EPSILON,
): Layer {
    if (keys.isEmpty() || !atT.isFinite()) return this
    fun XmlNode.pasted(entry: CopiedBatchKey, depth: Int): XmlNode? {
        if (depth == entry.path.size) {
            val targetT = (atT + entry.offsetFromFirst).coerceIn(0f, 1f)
            val next = keyframes.toMutableList()
            putLastWriteWins(next, entry.key.copy(t = targetT), epsilon)
            return withKeyframes(next)
        }
        val tag = entry.names[depth]
        val index = entry.path[depth].takeIf { children.getOrNull(it)?.batchTag == tag }
            ?: children.indexOfFirst { it.batchTag == tag }
        if (index < 0) {
            return if (depth == entry.path.lastIndex && entry.leaf?.name != "timeRemap") {
                entry.leaf?.pasted(entry, depth + 1)?.let { copy(children = children + it) }
            } else {
                null
            }
        }
        val childNext = children[index].pasted(entry, depth + 1) ?: return null
        return copy(children = children.toMutableList().also { it[index] = childNext })
    }
    return copy(node = keys.fold(node) { acc, entry -> acc.pasted(entry, 0) ?: acc })
}
