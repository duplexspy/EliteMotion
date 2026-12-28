package app.absentmotion.editor

import app.absentmotion.audio.soundUri
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.trimmedTo

object ExtendLayer {
    fun layerMediaMs(scene: Scene, layer: Layer): Int {
        val uri = layer.mediaFill?.takeIf { it.video }?.uri ?: layer.soundUri ?: return Int.MAX_VALUE
        val durationUs = scene.media(uri)?.duration ?: return Int.MAX_VALUE
        return if (durationUs > 0L) (durationUs / 1000L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt() else Int.MAX_VALUE
    }

    fun extendEndTo(layer: Layer, targetEndMs: Int, mediaMs: Int = Int.MAX_VALUE): Layer? {
        if (layer.timingLocked || targetEndMs <= layer.endTime) return null
        val extended = layer.trimmedTo(layer.startTime, targetEndMs, mediaMs)
        return extended.takeIf { it.endTime > layer.endTime }
    }

    fun extendStartTo(layer: Layer, targetStartMs: Int, mediaMs: Int = Int.MAX_VALUE): Layer? {
        if (layer.timingLocked) return null
        val clampedTarget = targetStartMs.coerceAtLeast(0)
        if (clampedTarget >= layer.startTime) return null
        val extended = layer.trimmedTo(clampedTarget, layer.endTime, mediaMs)
        return extended.takeIf { it.startTime < layer.startTime }
    }

    fun extendEndToPlayhead(scene: Scene, layerId: Long, frame: Int): Scene? =
        extendEndToPlayheadMs(scene, layerId, scene.frameEnd(frame))

    fun extendStartToPlayhead(scene: Scene, layerId: Long, frame: Int): Scene? =
        extendStartToPlayheadMs(scene, layerId, scene.frameStart(frame))

    fun extendEndToPlayheadMs(scene: Scene, layerId: Long, playheadMs: Int): Scene? {
        val layer = scene.layer(layerId) ?: return null
        val extended = extendEndTo(layer, playheadMs, layerMediaMs(scene, layer)) ?: return null
        return scene.update(layerId) { extended }
    }

    fun extendStartToPlayheadMs(scene: Scene, layerId: Long, playheadMs: Int): Scene? {
        val layer = scene.layer(layerId) ?: return null
        val extended = extendStartTo(layer, playheadMs, layerMediaMs(scene, layer)) ?: return null
        return scene.update(layerId) { extended }
    }
}

fun Layer.extendEndTo(targetEndMs: Int, mediaMs: Int = Int.MAX_VALUE): Layer? =
    ExtendLayer.extendEndTo(this, targetEndMs, mediaMs)

fun Layer.extendStartTo(targetStartMs: Int, mediaMs: Int = Int.MAX_VALUE): Layer? =
    ExtendLayer.extendStartTo(this, targetStartMs, mediaMs)

fun Scene.extendEndToPlayhead(layerId: Long, frame: Int): Scene? =
    ExtendLayer.extendEndToPlayhead(this, layerId, frame)

fun Scene.extendStartToPlayhead(layerId: Long, frame: Int): Scene? =
    ExtendLayer.extendStartToPlayhead(this, layerId, frame)
