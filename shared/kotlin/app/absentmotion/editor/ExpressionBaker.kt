package app.absentmotion.editor

import app.absentmotion.model.EXPRESSION_ATTR
import app.absentmotion.model.EXPRESSION_ENABLED_ATTR
import app.absentmotion.model.Keyframe
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.expression
import app.absentmotion.model.finiteDouble
import app.absentmotion.model.keyframes
import app.absentmotion.model.valueAt
import app.absentmotion.model.withKeyframes
import kotlin.math.roundToInt

object ExpressionBaker {
    private const val MIN_SAMPLES = 8
    private const val MAX_SAMPLES = 240

    fun hasExpressions(node: XmlNode): Boolean {
        if (!node[EXPRESSION_ATTR].isNullOrBlank() && node[EXPRESSION_ENABLED_ATTR] != "false") return true
        for (child in node.children) {
            if (hasExpressions(child)) return true
        }
        return false
    }

    fun bakeScene(root: XmlNode): XmlNode {
        if (!hasExpressions(root)) return root
        val fps = root["fps"]?.toIntOrNull()?.coerceIn(1, 120) ?: 30
        return bakeSceneNode(root, fps)
    }

    private fun bakeSceneNode(sceneNode: XmlNode, fps: Int): XmlNode {
        var layerIndex = 0
        val nextChildren = sceneNode.children.map { child ->
            if (child.name in Scene.LAYER_TAGS) {
                val baked = bakeLayer(child, fps, layerIndex)
                layerIndex += 1
                baked
            } else {
                child
            }
        }
        return sceneNode.copy(children = nextChildren)
    }

    private fun bakeLayer(layerNode: XmlNode, fps: Int, layerIndex: Int): XmlNode {
        val start = layerNode["startTime"]?.toIntOrNull() ?: 0
        val end = layerNode["endTime"]?.toIntOrNull() ?: (start + 1000)
        val durationMs = (end - start).coerceAtLeast(1)
        val durationSec = durationMs / 1000.0
        val sampleCount = (durationSec * fps).roundToInt().coerceIn(MIN_SAMPLES, MAX_SAMPLES)
        val nextChildren = layerNode.children.map { child ->
            if (child.name == "scene") {
                val innerFps = child["fps"]?.toIntOrNull()?.coerceIn(1, 120) ?: fps
                bakeSceneNode(child, innerFps)
            } else {
                bakeSubtree(child, durationSec, sampleCount, layerIndex)
            }
        }
        return layerNode.copy(children = nextChildren)
    }

    private fun bakeSubtree(node: XmlNode, durationSec: Double, sampleCount: Int, layerIndex: Int): XmlNode {
        val expr = node.expression
        val withBakedChildren = if (node.children.isEmpty()) node else node.copy(
            children = node.children.map { child ->
                if (child.name == "kf") child else bakeSubtree(child, durationSec, sampleCount, layerIndex)
            },
        )
        if (expr == null || !expr.enabled) return withBakedChildren
        val parsed = ExpressionEngine.parse(expr.source)
        val ast = parsed.ast ?: return withBakedChildren.with(EXPRESSION_ATTR, null).with(EXPRESSION_ENABLED_ATTR, null)

        val originalKeys = withBakedChildren.keyframes
        val sampleRaw0 = withBakedChildren.valueAt(0f) ?: withBakedChildren["value"] ?: "0"
        val isVector = sampleRaw0.contains(',')
        val axisCount = if (isVector) sampleRaw0.split(',').size.coerceAtLeast(2) else 1
        val seedBase = layerIndex * 31 + node.name.hashCode()

        val bakedKeys = ArrayList<Keyframe>(sampleCount + 1)
        for (i in 0..sampleCount) {
            val u = i.toFloat() / sampleCount
            val timeSec = u * durationSec
            val baseStr = withBakedChildren.valueAt(u) ?: withBakedChildren["value"] ?: "0"
            val parts = if (isVector) baseStr.split(',').map { it.trim().finiteDouble() ?: 0.0 }
            else listOf(baseStr.trim().finiteDouble() ?: 0.0)
            val evaluated = DoubleArray(axisCount) { axis ->
                val axisBase = parts.getOrElse(axis) { parts.lastOrNull() ?: 0.0 }
                val provider: (Double) -> Double = { queryTime ->
                    val qu = (queryTime / durationSec).toFloat().coerceIn(0f, 1f)
                    val qStr = withBakedChildren.valueAt(qu) ?: withBakedChildren["value"] ?: "0"
                    val qParts = qStr.split(',')
                    qParts.getOrNull(axis)?.trim()?.finiteDouble() ?: axisBase
                }
                val ctx = ExpressionContext(
                    time = timeSec,
                    value = axisBase,
                    index = layerIndex,
                    duration = durationSec,
                    keyframes = originalKeys,
                    vectorValue = parts,
                    valueAtTimeProvider = provider,
                    seed = seedBase + axis * 101,
                )
                val res = ExpressionEngine.evaluate(ast, ctx)
                if (res.isOk && res.value.isFinite()) res.value else axisBase
            }
            val formatted = if (isVector) evaluated.joinToString(",") { formatCompact(it) }
            else formatCompact(evaluated[0])
            bakedKeys.add(Keyframe(t = u, v = formatted, e = null))
        }

        val cleaned = withBakedChildren
            .with(EXPRESSION_ATTR, null)
            .with(EXPRESSION_ENABLED_ATTR, null)
            .with("value", bakedKeys.firstOrNull()?.v)
        return cleaned.withKeyframes(bakedKeys)
    }

    private fun formatCompact(value: Double): String {
        val rounded = (value * 10000.0).roundToInt() / 10000.0
        val text = rounded.toString()
        return if (text.endsWith(".0")) text.dropLast(2) else text
    }
}
