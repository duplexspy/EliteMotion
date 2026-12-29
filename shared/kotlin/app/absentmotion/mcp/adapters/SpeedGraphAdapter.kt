package app.absentmotion.mcp.adapters

import app.absentmotion.model.CURVE_FASTEST
import app.absentmotion.model.CURVE_MOST_POINTS
import app.absentmotion.model.CURVE_SLOWEST
import app.absentmotion.model.CurvePoint
import app.absentmotion.model.Easing
import app.absentmotion.model.Keyframe
import app.absentmotion.model.Layer
import app.absentmotion.model.keyframes
import app.absentmotion.model.withKeyframes
import app.absentmotion.model.RAMP_EASE
import app.absentmotion.model.SpeedTicks
import app.absentmotion.model.curveHeight
import app.absentmotion.model.curveSpan
import app.absentmotion.model.flatCurve
import app.absentmotion.model.layerSpeed
import app.absentmotion.model.lengthWithCurve
import app.absentmotion.model.moved
import app.absentmotion.model.ramp
import app.absentmotion.model.shapedByCurve
import app.absentmotion.model.speedAt
import app.absentmotion.model.speedCurve
import app.absentmotion.model.speedable
import app.absentmotion.model.steppedSpeed
import app.absentmotion.model.withLayerSpeed
import app.absentmotion.model.withNormalSpeed
import app.absentmotion.model.withPointNear
import app.absentmotion.model.withSpeedCurve
import app.absentmotion.model.without
import org.json.JSONArray
import org.json.JSONObject

class SpeedGraphAdapter(private val ctx: EngineContext) {
    fun execute(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val layer = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        val action = (args.optStringOrNull("action") ?: defaultAction(args)).lowercase()
        return when (action) {
            "read", "get" -> readCurve(command, layer)
            "set", "replace" -> setCurve(command, layer, args)
            "add_point", "add" -> addPoint(command, layer, args)
            "remove_point", "remove", "delete_point" -> removePoint(command, layer, args)
            "move_point", "move" -> movePoint(command, layer, args)
            "set_easing", "set_handles", "interpolation" -> setEasing(command, layer, args)
            "set_speed", "set_normal_speed" -> setNormalSpeed(command, layer, args)
            "reset" -> resetCurve(command, layer)
            "set_remap" -> setRemap(command, layer, args)
            "clear_remap" -> clearRemap(command, layer)
            else -> AdapterResult.invalid(
                command,
                "Unknown speed curve action '$action'. Use read, set, add_point, remove_point, move_point, set_easing, set_speed, reset, set_remap, or clear_remap.",
            )
        }
    }

    private fun defaultAction(args: JSONObject): String = when {
        args.has("points") -> "set"
        args.has("speed") -> "set_speed"
        else -> "read"
    }

    private fun safeReadSpeedCurve(layer: Layer): List<CurvePoint>? {
        return try {
            layer.speedCurve()
        } catch (_: Throwable) {
            val keys = layer.node.child("speedMap")?.keyframes.orEmpty()
                .distinctBy { it.t }
                .mapNotNull { k -> k.v.toFloatOrNull()?.let { v -> k to v } }
            if (keys.isEmpty()) return null
            val firstT = keys.first().first.t.toDouble()
            val lastT = keys.last().first.t.toDouble()
            val span = (lastT - firstT).coerceAtLeast(1.0)
            keys.mapIndexed { idx, (k, v) ->
                val u = if (keys.size == 1) 0f else ((k.t - firstT) / span).toFloat().coerceIn(0f, 1f)
                CurvePoint(u = u, speed = v, ease = if (idx == 0) null else k.e)
            }
        }
    }

    private fun safeWriteSpeedCurve(layer: Layer, points: List<CurvePoint>?): Layer {
        return try {
            layer.withSpeedCurve(points)
        } catch (_: Throwable) {
            val newMap = if (points == null || points.size < 2) {
                app.absentmotion.model.XmlNode("speedMap", mapOf("value" to "1"))
            } else {
                val spanMs = (layer.endTime - layer.startTime).coerceAtLeast(1).toDouble()
                val keys = points.mapIndexed { i, p ->
                    val speedText = p.speed.toBigDecimal().stripTrailingZeros().toPlainString()
                    Keyframe((p.u * spanMs * 1e6).toFloat(), speedText, p.ease.takeIf { i > 0 })
                }
                app.absentmotion.model.XmlNode("speedMap").withKeyframes(keys)
            }
            val nextChildren = layer.node.children.filterNot { it.name == "speedMap" } + newMap
            layer.copy(node = layer.node.copy(children = nextChildren))
        }
    }

    private fun readCurve(command: String, layer: Layer): AdapterResult {
        val points = safeReadSpeedCurve(layer)
        val span = runCatching { layer.curveSpan() }.getOrNull()
        val hasRemap = layer.node.child("timeRemap") != null
        val timingMode = runCatching { app.absentmotion.model.VideoTiming(layer).mode.name.lowercase() }
            .getOrDefault(if (hasRemap && !points.isNullOrEmpty()) "combined" else if (hasRemap) "remap_only" else "speed_only")
        val data = JSONObject()
            .put("layerId", layer.id)
            .put("speedable", layer.speedable)
            .put("timingMode", timingMode)
            .put("hasTimeRemap", hasRemap)
            .put("normalSpeed", runCatching { layer.layerSpeed().toDouble() }.getOrDefault(1.0))
            .put("durationMs", (layer.endTime - layer.startTime).coerceAtLeast(0))
            .put("shapedByCurve", layer.shapedByCurve)
            .put("minSpeed", CURVE_SLOWEST.toDouble())
            .put("maxSpeed", CURVE_FASTEST.toDouble())
            .put("maxPoints", CURVE_MOST_POINTS)
            .put("tickCount", SpeedTicks.size)
            .put("rampPreset", points?.ramp()?.name ?: JSONObject.NULL)
            .put("spanStartMs", span?.start ?: JSONObject.NULL)
            .put("spanEndMs", span?.endInclusive ?: JSONObject.NULL)
            .put("points", pointsToJson(points.orEmpty()))
            .put("samples", sampleCurve(points))
        return AdapterResult.ok(command, data)
    }

    private fun setRemap(command: String, layer: Layer, args: JSONObject): AdapterResult {
        val arr = args.optJSONArray("keyframes")
            ?: return AdapterResult.invalid(command, "keyframes array of {t, seconds} is required.")
        if (arr.length() < 2) {
            return AdapterResult.invalid(command, "At least 2 timeRemap keyframes are required.")
        }
        val keys = ArrayList<Keyframe>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i) ?: continue
            val t = obj.optFloatOrNull("t")?.coerceIn(0f, 1f) ?: continue
            val sec = obj.optFloatOrNull("seconds") ?: continue
            val ease = obj.optStringOrNull("ease")
            keys.add(Keyframe(t, sec.toBigDecimal().stripTrailingZeros().toPlainString(), if (i == 0) null else ease))
        }
        if (keys.size < 2) {
            return AdapterResult.invalid(command, "At least 2 valid timeRemap keyframes are required.")
        }
        val sorted = keys.sortedBy { it.t }
        val node = app.absentmotion.model.XmlNode("timeRemap").withKeyframes(sorted)
        val update = ctx.updateScene(command, "MCP set timeRemap") { s ->
            s.update(layer.id) { it.copy(node = it.node.withChild("timeRemap", node)) }
        }
        if (!update.ok) return update
        val updated = ctx.activeScene()?.layer(layer.id)
        val mode = updated?.let { runCatching { app.absentmotion.model.VideoTiming(it).mode.name.lowercase() }.getOrNull() } ?: "combined"
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("layerId", layer.id)
                .put("timingMode", mode)
                .put("hasTimeRemap", true)
                .put("keyframeCount", sorted.size),
        )
    }

    private fun clearRemap(command: String, layer: Layer): AdapterResult {
        val update = ctx.updateScene(command, "MCP clear timeRemap") { s ->
            s.update(layer.id) { it.copy(node = it.node.withChild("timeRemap", null)) }
        }
        if (!update.ok) return update
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("layerId", layer.id)
                .put("timingMode", "speed_only")
                .put("hasTimeRemap", false),
        )
    }

    private fun setCurve(command: String, layer: Layer, args: JSONObject): AdapterResult {
        if (!layer.speedable) {
            return AdapterResult.invalid(command, "Layer kind '${layer.kind}' does not support speed curves.")
        }
        val arr = args.optJSONArray("points")
            ?: return AdapterResult.invalid(command, "points array is required.")
        if (arr.length() < 2) {
            return AdapterResult.invalid(command, "At least 2 curve points are required.")
        }
        if (arr.length() > CURVE_MOST_POINTS) {
            return AdapterResult.invalid(command, "At most $CURVE_MOST_POINTS curve points are allowed.")
        }
        val parsed = ArrayList<CurvePoint>(arr.length())
        for (i in 0 until arr.length()) {
            val obj = arr.optJSONObject(i)
                ?: return AdapterResult.invalid(command, "Each point must be an object with u and speed.")
            val u = obj.optFloatOrNull("u")
                ?: return AdapterResult.invalid(command, "Point $i is missing numeric u (0..1).")
            val speed = obj.optFloatOrNull("speed")
                ?: return AdapterResult.invalid(command, "Point $i is missing numeric speed.")
            val ease = obj.optStringOrNull("ease") ?: if (i == 0) null else RAMP_EASE
            parsed.add(
                CurvePoint(
                    u = u.coerceIn(0f, 1f),
                    speed = speed.coerceIn(CURVE_SLOWEST, CURVE_FASTEST),
                    ease = if (i == 0) null else ease,
                ),
            )
        }
        val sorted = parsed.sortedBy { it.u }
        val normalized = sorted.mapIndexed { idx, p ->
            when (idx) {
                0 -> p.copy(u = 0f, ease = null)
                sorted.lastIndex -> p.copy(u = 1f)
                else -> p
            }
        }
        val nextDuration = runCatching { layer.lengthWithCurve(normalized) }.getOrElse { layer.endTime - layer.startTime }
        val update = ctx.updateScene(command, "MCP set speed curve") { s ->
            s.update(layer.id) { safeWriteSpeedCurve(it, normalized) }
        }
        if (!update.ok) return update
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("layerId", layer.id)
                .put("durationMs", nextDuration)
                .put("points", pointsToJson(normalized))
                .put("samples", sampleCurve(normalized)),
        )
    }

    private fun addPoint(command: String, layer: Layer, args: JSONObject): AdapterResult {
        val u = args.optFloatOrNull("u")
            ?: return AdapterResult.invalid(command, "u (0..1) is required to add a point.")
        val base = safeReadSpeedCurve(layer) ?: flatCurve(runCatching { layer.layerSpeed().coerceIn(CURVE_SLOWEST, CURVE_FASTEST) }.getOrDefault(1f), 2)
        val added = base.withPointNear(u)
            ?: return AdapterResult.invalid(command, "Cannot add point at u=$u (gap too small or max $CURVE_MOST_POINTS reached).")
        val (points, index) = added
        val adjusted = args.optFloatOrNull("speed")?.let { speed ->
            points.moved(index, points[index].u, speed.coerceIn(CURVE_SLOWEST, CURVE_FASTEST))
        } ?: points
        val update = ctx.updateScene(command, "MCP add speed curve point") { s ->
            s.update(layer.id) { safeWriteSpeedCurve(it, adjusted) }
        }
        if (!update.ok) return update
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("layerId", layer.id)
                .put("addedIndex", index)
                .put("points", pointsToJson(adjusted)),
        )
    }

    private fun removePoint(command: String, layer: Layer, args: JSONObject): AdapterResult {
        val index = args.optIntOrNull("index")
            ?: return AdapterResult.invalid(command, "index is required to remove a point.")
        val base = safeReadSpeedCurve(layer)
            ?: return AdapterResult.notFound(command, "Layer ${layer.id} has no speed curve.")
        if (index !in 1 until base.lastIndex) {
            return AdapterResult.invalid(command, "Only interior points (1..${base.lastIndex - 1}) can be removed.")
        }
        val next = base.without(index)
        val update = ctx.updateScene(command, "MCP remove speed curve point") { s ->
            s.update(layer.id) { safeWriteSpeedCurve(it, next) }
        }
        if (!update.ok) return update
        return AdapterResult.ok(
            command,
            JSONObject().put("layerId", layer.id).put("removedIndex", index).put("points", pointsToJson(next)),
        )
    }

    private fun movePoint(command: String, layer: Layer, args: JSONObject): AdapterResult {
        val index = args.optIntOrNull("index")
            ?: return AdapterResult.invalid(command, "index is required to move a point.")
        val base = safeReadSpeedCurve(layer) ?: flatCurve(runCatching { layer.layerSpeed().coerceIn(CURVE_SLOWEST, CURVE_FASTEST) }.getOrDefault(1f), 2)
        if (index !in base.indices) {
            return AdapterResult.invalid(command, "Point index $index out of range (0..${base.lastIndex}).")
        }
        val u = args.optFloatOrNull("u") ?: base[index].u
        val speed = (args.optFloatOrNull("speed") ?: base[index].speed).coerceIn(CURVE_SLOWEST, CURVE_FASTEST)
        val next = base.moved(index, u, speed)
        val update = ctx.updateScene(command, "MCP move speed curve point") { s ->
            s.update(layer.id) { safeWriteSpeedCurve(it, next) }
        }
        if (!update.ok) return update
        return AdapterResult.ok(
            command,
            JSONObject().put("layerId", layer.id).put("index", index).put("points", pointsToJson(next)),
        )
    }

    private fun setEasing(command: String, layer: Layer, args: JSONObject): AdapterResult {
        val index = args.optIntOrNull("index")
            ?: return AdapterResult.invalid(command, "index (segment end point >= 1) is required.")
        val base = safeReadSpeedCurve(layer) ?: flatCurve(runCatching { layer.layerSpeed().coerceIn(CURVE_SLOWEST, CURVE_FASTEST) }.getOrDefault(1f), 2)
        if (index !in 1..base.lastIndex) {
            return AdapterResult.invalid(command, "Point index $index must be in 1..${base.lastIndex}.")
        }
        val easeText = args.optStringOrNull("ease") ?: args.optJSONArray("handles")?.let { h ->
            if (h.length() < 4) null
            else "cubicBezier ${h.getDouble(0)} ${h.getDouble(1)} ${h.getDouble(2)} ${h.getDouble(3)}"
        } ?: return AdapterResult.invalid(command, "Provide ease string or handles [x1, y1, x2, y2].")
        val next = base.toMutableList().also { it[index] = it[index].copy(ease = easeText) }
        val update = ctx.updateScene(command, "MCP set speed curve easing") { s ->
            s.update(layer.id) { safeWriteSpeedCurve(it, next) }
        }
        if (!update.ok) return update
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("layerId", layer.id)
                .put("index", index)
                .put("ease", easeText)
                .put("points", pointsToJson(next)),
        )
    }

    private fun setNormalSpeed(command: String, layer: Layer, args: JSONObject): AdapterResult {
        val rawSpeed = args.optFloatOrNull("speed")
            ?: return AdapterResult.invalid(command, "speed is required.")
        val speed = steppedSpeed(rawSpeed)
        val update = ctx.updateScene(command, "MCP set speed") { s ->
            s.update(layer.id) { l ->
                if (l.kind == "video" || l.kind == "audio" || l.mediaFill?.video == true) {
                    l.withNormalSpeed(speed)
                } else {
                    l.withLayerSpeed(speed)
                }
            }
        }
        if (!update.ok) return update
        return AdapterResult.ok(
            command,
            JSONObject().put("layerId", layer.id).put("speed", speed.toDouble()),
        )
    }

    private fun resetCurve(command: String, layer: Layer): AdapterResult {
        val update = ctx.updateScene(command, "MCP reset speed curve") { s ->
            s.update(layer.id) { safeWriteSpeedCurve(it, null) }
        }
        if (!update.ok) return update
        return AdapterResult.ok(command, JSONObject().put("layerId", layer.id).put("speed", 1.0))
    }

    private fun pointsToJson(points: List<CurvePoint>): JSONArray = JSONArray().apply {
        points.forEachIndexed { i, p ->
            put(
                JSONObject()
                    .put("index", i)
                    .put("u", p.u.toDouble())
                    .put("speed", p.speed.toDouble())
                    .put("height", curveHeight(p.speed).toDouble())
                    .put("ease", p.ease ?: JSONObject.NULL),
            )
        }
    }

    private fun sampleCurve(points: List<CurvePoint>?, steps: Int = 24): JSONArray {
        val out = JSONArray()
        if (points == null || points.size < 2) return out
        for (i in 0..steps) {
            val u = i.toFloat() / steps
            val speed = runCatching { points.speedAt(u) }.getOrElse {
                val next = points.indexOfFirst { p -> p.u > u }.coerceAtLeast(1)
                val a = points[next - 1]
                val b = points[next]
                val local = if (b.u > a.u) (u - a.u) / (b.u - a.u) else 0f
                val easing = Easing.parse(b.ease)
                val factor = if (easing.type == "cubicBezier" || easing.isLinear) easing.at(local) else local
                a.speed + (b.speed - a.speed) * factor
            }
            out.put(JSONObject().put("u", u.toDouble()).put("speed", speed.toDouble()))
        }
        return out
    }
}
