package app.absentmotion.export

import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.formatColor
import app.absentmotion.model.mediaUris
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

data class LayerBounds(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = max(0f, right - left)
    val height: Float get() = max(0f, bottom - top)
    val isEmpty: Boolean get() = width <= 0f || height <= 0f

    fun clampedTo(canvasWidth: Int, canvasHeight: Int): LayerBounds {
        val cw = canvasWidth.coerceAtLeast(0).toFloat()
        val ch = canvasHeight.coerceAtLeast(0).toFloat()
        val l = left.coerceIn(0f, cw)
        val r = right.coerceIn(l, cw)
        val t = top.coerceIn(0f, ch)
        val b = bottom.coerceIn(t, ch)
        return LayerBounds(l, t, r, b)
    }

    fun pixelSize(even: Boolean = false): Pair<Int, Int> {
        var w = (ceil(right) - floor(left)).toInt().coerceAtLeast(if (even) 2 else 1)
        var h = (ceil(bottom) - floor(top)).toInt().coerceAtLeast(if (even) 2 else 1)
        if (even) {
            w = (w + 1) and 1.inv()
            h = (h + 1) and 1.inv()
        }
        return w to h
    }
}

enum class LayerExportMode(val label: String) {
    FreezeFramePng("Freeze Frame PNG"),
    SingleLayerPng("Layer PNG"),
    SingleLayerVideo("Layer Video"),
}

data class FreezeFramePlan(
    val scene: Scene,
    val timeMs: Int,
    val frameIndex: Int,
    val width: Int,
    val height: Int,
    val fileName: String,
    val transparent: Boolean,
)

data class LayerExportPlan(
    val scene: Scene,
    val layerId: Long,
    val layerName: String,
    val timeMs: Int,
    val frameIndex: Int,
    val width: Int,
    val height: Int,
    val fileName: String,
    val transparent: Boolean,
    val startTimeMs: Int,
    val endTimeMs: Int,
    val cropBounds: LayerBounds?,
)

object LayerExport {
    private val unsafeChars = Regex("""[^A-Za-z0-9_-]+""")
    private val repeatUnderscores = Regex("""_+""")
    private val droppedForIsolation = setOf("hidden", "clippingMask", "blending", "pathLayer", "link", "parent")

    fun sanitizeToken(value: String, fallback: String): String {
        val replaced = unsafeChars.replace(value.trim(), "_")
        val collapsed = repeatUnderscores.replace(replaced, "_").trim('_')
        return collapsed.take(64).ifEmpty { fallback }
    }

    fun formatFrameIndex(frameIndex: Int, padDigits: Int = 0): String {
        val safe = frameIndex.coerceAtLeast(0)
        return if (padDigits > 0) String.format(Locale.ROOT, "%0${padDigits}d", safe) else safe.toString()
    }

    fun freezeFrameFileName(
        projectTitle: String,
        frameIndex: Int,
        ext: String = "png",
        padDigits: Int = 0,
    ): String {
        val project = sanitizeToken(projectTitle, "project")
        val cleanExt = ext.trim().trimStart('.').lowercase(Locale.ROOT).ifEmpty { "png" }
        return "${project}_frame_f${formatFrameIndex(frameIndex, padDigits)}.$cleanExt"
    }

    fun layerFileName(
        projectTitle: String,
        layerLabel: String,
        frameIndex: Int,
        ext: String = "png",
        padDigits: Int = 0,
    ): String {
        val project = sanitizeToken(projectTitle, "project")
        val layer = sanitizeToken(layerLabel, "layer")
        val cleanExt = ext.trim().trimStart('.').lowercase(Locale.ROOT).ifEmpty { "png" }
        return "${project}_${layer}_f${formatFrameIndex(frameIndex, padDigits)}.$cleanExt"
    }

    fun findLayer(scene: Scene, layerId: Long): Layer? {
        fun walk(node: XmlNode): XmlNode? {
            for (child in node.children) {
                if (child.name in Scene.LAYER_TAGS && child["id"]?.toLongOrNull() == layerId) {
                    return child
                }
                if (child.name == "embedScene") {
                    child.child("scene")?.let { nested ->
                        walk(nested)?.let { return it }
                    }
                }
            }
            return null
        }
        return walk(scene.node)?.let(::Layer)
    }

    fun isolatedLayerScene(
        scene: Scene,
        layerId: Long,
        transparent: Boolean = true,
        preserveEffects: Boolean = true,
        preserveTransform: Boolean = true,
        includeReferencedMedia: Boolean = true,
    ): Scene? {
        val target = findLayer(scene, layerId) ?: return null
        val cleanedAttrs = LinkedHashMap<String, String>(target.node.attrs.filterKeys { it !in droppedForIsolation })
        val cleanedChildren = target.node.children.filter { child ->
            when (child.name) {
                "effect" -> preserveEffects
                "transform" -> preserveTransform
                else -> true
            }
        }
        val isolatedNode = target.node.copy(attrs = cleanedAttrs, children = cleanedChildren)
        val referenced = if (includeReferencedMedia) isolatedNode.mediaUris() else emptySet()
        val mediaNodes = if (includeReferencedMedia) {
            scene.media.filter { it.uri in referenced }.map { it.node }
        } else {
            emptyList()
        }

        val bg = if (transparent) 0 else scene.bgColor
        val base = Scene.create(
            title = scene.title.ifEmpty { "Layer" },
            width = scene.width.coerceAtLeast(1),
            height = scene.height.coerceAtLeast(1),
            fps = scene.fps.coerceAtLeast(1),
            bgColor = bg,
        )
        val total = max(scene.totalTime, target.endTime)
        val sceneNode = base.node
            .with("totalTime", "$total")
            .with("depthOrder", if (scene.depthOrder) "true" else "false")
            .with("bgcolor", formatColor(bg))
            .copy(children = mediaNodes + isolatedNode)
        return Scene(sceneNode)
    }

    fun estimateLayerBounds(scene: Scene, layer: Layer, timeMs: Int): LayerBounds {
        val sampled = layer.at(timeMs.coerceAtLeast(0), scene.fps)
        val hasLocation = sampled.node.child("transform")?.child("location") != null
        val loc = if (hasLocation) sampled.location else floatArrayOf(scene.width / 2f, scene.height / 2f, 0f)
        val cx = loc.getOrElse(0) { scene.width / 2f }
        val cy = loc.getOrElse(1) { scene.height / 2f }
        val scale = sampled.scale
        val sx = abs(scale.getOrElse(0) { 1f })
        val sy = abs(scale.getOrElse(1) { 1f })
        val sizeProp = sampled.prop("size")
        val baseHalfW = if (sizeProp != null && sizeProp.isNotEmpty()) abs(sizeProp[0]) else scene.width / 2f
        val baseHalfH = if (sizeProp != null && sizeProp.size >= 2) abs(sizeProp[1]) else scene.height / 2f
        val hw = baseHalfW * sx
        val hh = baseHalfH * sy
        val rad = Math.toRadians(sampled.rotation.toDouble())
        val absCos = abs(cos(rad)).toFloat()
        val absSin = abs(sin(rad)).toFloat()
        val rotHalfW = hw * absCos + hh * absSin
        val rotHalfH = hw * absSin + hh * absCos
        return LayerBounds(cx - rotHalfW, cy - rotHalfH, cx + rotHalfW, cy + rotHalfH)
    }

    fun planFreezeFrame(
        scene: Scene,
        timeMs: Int,
        transparent: Boolean = false,
        padDigits: Int = 0,
    ): FreezeFramePlan {
        val clampedMs = timeMs.coerceIn(0, scene.totalTime.coerceAtLeast(0))
        val frameIndex = scene.frameAt(clampedMs).coerceAtLeast(0)
        val plannedScene = if (transparent) {
            Scene(scene.node.with("bgcolor", formatColor(0)))
        } else {
            scene
        }
        return FreezeFramePlan(
            scene = plannedScene,
            timeMs = clampedMs,
            frameIndex = frameIndex,
            width = scene.width.coerceAtLeast(1),
            height = scene.height.coerceAtLeast(1),
            fileName = freezeFrameFileName(scene.title, frameIndex, "png", padDigits),
            transparent = transparent,
        )
    }

    fun planLayerExport(
        scene: Scene,
        layerId: Long,
        timeMs: Int,
        mode: LayerExportMode = LayerExportMode.SingleLayerPng,
        transparent: Boolean = true,
        preserveEffects: Boolean = true,
        preserveTransform: Boolean = true,
        cropToBounds: Boolean = false,
        padDigits: Int = 0,
    ): LayerExportPlan? {
        val layer = findLayer(scene, layerId) ?: return null
        val isolated = isolatedLayerScene(
            scene = scene,
            layerId = layerId,
            transparent = transparent,
            preserveEffects = preserveEffects,
            preserveTransform = preserveTransform,
        ) ?: return null

        val clampedMs = timeMs.coerceIn(0, max(scene.totalTime, layer.endTime).coerceAtLeast(0))
        val frameIndex = scene.frameAt(clampedMs).coerceAtLeast(0)
        val rawBounds = if (cropToBounds) estimateLayerBounds(scene, layer, clampedMs).clampedTo(scene.width, scene.height) else null
        val usableBounds = rawBounds?.takeIf { !it.isEmpty }
        val isVideo = mode == LayerExportMode.SingleLayerVideo
        val (outW, outH) = if (usableBounds != null) {
            usableBounds.pixelSize(even = isVideo)
        } else {
            val w = scene.width.coerceAtLeast(if (isVideo) 2 else 1)
            val h = scene.height.coerceAtLeast(if (isVideo) 2 else 1)
            if (isVideo) ((w + 1) and 1.inv()) to ((h + 1) and 1.inv()) else w to h
        }

        val finalScene = if (usableBounds != null) {
            val offsetX = usableBounds.left
            val offsetY = usableBounds.top
            val adjusted = isolated.layers.firstOrNull()?.let { isolatedLayer ->
                val sampled = isolatedLayer.at(clampedMs, scene.fps)
                val loc = if (isolatedLayer.node.child("transform")?.child("location") != null) sampled.location else floatArrayOf(scene.width / 2f, scene.height / 2f, 0f)
                if (preserveTransform) {
                    isolatedLayer.withTransform("location", loc.getOrElse(0) { 0f } - offsetX, loc.getOrElse(1) { 0f } - offsetY, loc.getOrElse(2) { 0f })
                } else isolatedLayer
            }
            val baseNode = isolated.node.with("width", "$outW").with("height", "$outH").with("exportWidth", "$outW").with("exportHeight", "$outH")
            if (adjusted != null) {
                Scene(baseNode.copy(children = baseNode.children.filterNot { it.name in Scene.LAYER_TAGS } + adjusted.node))
            } else Scene(baseNode)
        } else isolated

        val layerLabel = layer.label.ifBlank { "${layer.kind}_${layer.id}" }
        val ext = when (mode) {
            LayerExportMode.FreezeFramePng, LayerExportMode.SingleLayerPng -> "png"
            LayerExportMode.SingleLayerVideo -> if (transparent) "webm" else "mp4"
        }
        val fileName = if (mode == LayerExportMode.FreezeFramePng) {
            freezeFrameFileName(scene.title, frameIndex, ext, padDigits)
        } else {
            layerFileName(scene.title, layerLabel, frameIndex, ext, padDigits)
        }
        val start = min(layer.startTime, layer.endTime).coerceAtLeast(0)
        val end = max(layer.startTime, layer.endTime).coerceAtLeast(start)
        return LayerExportPlan(
            scene = finalScene,
            layerId = layer.id,
            layerName = layerLabel,
            timeMs = clampedMs,
            frameIndex = frameIndex,
            width = outW,
            height = outH,
            fileName = fileName,
            transparent = transparent,
            startTimeMs = start,
            endTimeMs = end,
            cropBounds = usableBounds,
        )
    }
}
