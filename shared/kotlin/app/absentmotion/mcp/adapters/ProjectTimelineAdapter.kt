package app.absentmotion.mcp.adapters

import app.absentmotion.model.Easing
import app.absentmotion.model.ExpressionPresets
import app.absentmotion.model.Keyframe
import app.absentmotion.model.Layer
import app.absentmotion.model.PropRef
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.addEffect
import app.absentmotion.model.blend
import app.absentmotion.model.content
import app.absentmotion.model.expression
import app.absentmotion.model.formatColor
import app.absentmotion.model.keyframes
import app.absentmotion.model.parseColor
import app.absentmotion.model.withBlend
import app.absentmotion.model.withContent
import app.absentmotion.model.withExpressionSource
import app.absentmotion.model.withFont
import app.absentmotion.model.withKeyframes
import app.absentmotion.model.withStrokeAttr
import app.absentmotion.model.withStrokeEnabled
import app.absentmotion.model.withTextAlign
import app.absentmotion.model.withTextSize
import app.absentmotion.model.withWrapWidth
import org.json.JSONArray
import org.json.JSONObject
import java.util.Base64

class ProjectTimelineAdapter(
    private val ctx: EngineContext,
    private val speedGraphAdapter: SpeedGraphAdapter,
) {
    fun execute(command: String, args: JSONObject): AdapterResult = when (command) {
        "project.list" -> projectList(command)
        "project.open" -> projectOpen(command, args)
        "project.create" -> projectCreate(command, args)
        "project.duplicate" -> projectDuplicate(command, args)
        "project.delete" -> projectDelete(command, args)
        "project.info" -> projectInfo(command)
        "project.update_settings" -> projectUpdateSettings(command, args)
        "project.save" -> projectSave(command)
        "project.export_xml" -> projectExportXml(command)
        "project.import_xml" -> projectImportXml(command, args)

        "layer.list" -> layerList(command)
        "layer.get" -> layerGet(command, args)
        "layer.add" -> layerAdd(command, args)
        "layer.update" -> layerUpdate(command, args)
        "layer.delete" -> layerDelete(command, args)
        "layer.duplicate" -> layerDuplicate(command, args)
        "layer.reorder" -> layerReorder(command, args)
        "layer.group" -> layerGroup(command, args)
        "layer.ungroup" -> layerUngroup(command, args)
        "layer.set_parent" -> layerSetParent(command, args)
        "layer.set_mask" -> layerSetMask(command, args)
        "layer.set_blend_mode" -> layerSetBlendMode(command, args)

        "timeline.set_playhead" -> setPlayhead(command, args)
        "timeline.get_playhead" -> getPlayhead(command)
        "timeline.split_layer" -> splitLayer(command, args)
        "timeline.trim_layer" -> trimLayer(command, args)
        "timeline.shift_layer" -> shiftLayer(command, args)
        "timeline.set_speed_curve" -> speedGraphAdapter.execute(command, args)
        "timeline.add_bookmark" -> addBookmark(command, args)
        "timeline.remove_bookmark" -> removeBookmark(command, args)
        "timeline.undo" -> undo(command)
        "timeline.redo" -> redo(command)

        "keyframe.list" -> keyframeList(command, args)
        "keyframe.set" -> keyframeSet(command, args)
        "keyframe.delete" -> keyframeDelete(command, args)
        "keyframe.clear_property" -> keyframeClear(command, args)
        "keyframe.set_easing" -> keyframeSetEasing(command, args)
        "keyframe.shift_range" -> keyframeShiftRange(command, args)
        "keyframe.copy_easing" -> keyframeCopyEasing(command, args)
        "expression.apply" -> expressionApply(command, args)
        "expression.remove" -> expressionRemove(command, args)
        "expression.validate" -> expressionValidate(command, args)

        "text.set_content" -> textSetContent(command, args)
        "text.set_style" -> textSetStyle(command, args)
        "text.list_fonts" -> textListFonts(command)
        "shape.list_catalog" -> shapeListCatalog(command)
        "shape.create" -> shapeCreate(command, args)
        "shape.set_fill" -> shapeSetFill(command, args)
        "shape.set_stroke" -> shapeSetStroke(command, args)
        "vector.get_path" -> vectorGetPath(command, args)
        "vector.set_path" -> vectorSetPath(command, args)
        "vector.import_svg" -> vectorImportSvg(command, args)

        "audio.set_volume" -> audioSetVolume(command, args)
        "audio.set_fade" -> audioSetFade(command, args)
        "audio.add_effect" -> audioAddEffect(command, args)
        "preview.render_frame" -> previewRenderFrame(command, args)
        "preview.color_scopes" -> previewColorScopes(command, args)
        "export.list_presets" -> exportListPresets(command)
        "export.video" -> exportVideo(command, args)
        "export.image" -> exportImage(command, args)
        "export.status" -> exportStatus(command, args)

        else -> AdapterResult.fail(command, AdapterErrorCode.UNKNOWN_COMMAND, "Unhandled project/timeline command: $command")
    }

    private fun projectList(command: String): AdapterResult {
        val store = ctx.projectStore
            ?: return AdapterResult.unavailable(command, "Project store bridge is not attached in this runtime.")
        return AdapterResult.ok(command, JSONObject().put("projects", store.listProjects()))
    }

    private fun projectOpen(command: String, args: JSONObject): AdapterResult {
        val id = args.optStringOrNull("projectId") ?: args.optStringOrNull("id")
            ?: return AdapterResult.invalid(command, "projectId is required.")
        val store = ctx.projectStore
            ?: return AdapterResult.unavailable(command, "Project store bridge is not attached in this runtime.")
        return store.openProject(id)
    }

    private fun projectCreate(command: String, args: JSONObject): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val title = args.optStringOrNull("title") ?: "Untitled"
        val width = (args.optIntOrNull("width") ?: 1080).coerceIn(16, 8192)
        val height = (args.optIntOrNull("height") ?: 1920).coerceIn(16, 8192)
        val fps = (args.optIntOrNull("fps") ?: 30).coerceIn(1, 240)
        val durationMs = (args.optIntOrNull("durationMs") ?: args.optIntOrNull("duration") ?: 5000).coerceAtLeast(100)
        val bgColor = parseColorArg(args, "background", "bgColor") ?: 0xFF000000.toInt()
        val store = ctx.projectStore
        if (store != null) {
            return store.createProject(title, width, height, fps, durationMs, bgColor)
        }
        val created = Scene.create(title, width, height, fps, bgColor)
        val sceneWithDuration = Scene(created.node.with("totalTime", "$durationMs"))
        if (!ctx.setActiveScene(sceneWithDuration, "MCP create project")) {
            return AdapterResult.unavailable(command, "No project store bridge or writable active scene host is attached.")
        }
        return AdapterResult.ok(command, sceneInfoJson(sceneWithDuration, ctx))
    }

    private fun projectDuplicate(command: String, args: JSONObject): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val id = args.optStringOrNull("projectId") ?: args.optStringOrNull("id")
            ?: return AdapterResult.invalid(command, "projectId is required.")
        val store = ctx.projectStore
            ?: return AdapterResult.unavailable(command, "Project store bridge is not attached in this runtime.")
        return store.duplicateProject(id, args.optStringOrNull("title"))
    }

    private fun projectDelete(command: String, args: JSONObject): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val id = args.optStringOrNull("projectId") ?: args.optStringOrNull("id")
            ?: return AdapterResult.invalid(command, "projectId is required.")
        val store = ctx.projectStore
            ?: return AdapterResult.unavailable(command, "Project store bridge is not attached in this runtime.")
        return store.deleteProject(id)
    }

    private fun projectInfo(command: String): AdapterResult {
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        return AdapterResult.ok(command, sceneInfoJson(scene, ctx))
    }

    private fun projectUpdateSettings(command: String, args: JSONObject): AdapterResult {
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val width = (args.optIntOrNull("width") ?: scene.width).coerceIn(16, 8192)
        val height = (args.optIntOrNull("height") ?: scene.height).coerceIn(16, 8192)
        val fps = (args.optIntOrNull("fps") ?: scene.fps).coerceIn(1, 240)
        val bgColor = parseColorArg(args, "background", "bgColor") ?: scene.bgColor
        val title = args.optStringOrNull("title")
        val depthOrder = if (args.has("depthOrder") && !args.isNull("depthOrder")) args.optBoolean("depthOrder") else null
        val durationMs = args.optIntOrNull("durationMs") ?: args.optIntOrNull("duration")
        val result = ctx.updateScene(command, "MCP update project settings") { s ->
            var next = s.withSettings(width, height, fps, bgColor)
            if (title != null) next = next.withTitle(title)
            if (depthOrder != null) next = next.withDepthOrder(depthOrder)
            if (durationMs != null && durationMs >= 1) next = Scene(next.node.with("totalTime", "$durationMs"))
            next
        }
        if (!result.ok) return result
        val updated = ctx.activeScene() ?: return result
        return AdapterResult.ok(command, sceneInfoJson(updated, ctx))
    }

    private fun projectSave(command: String): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val store = ctx.projectStore
            ?: return AdapterResult.unavailable(command, "Project store bridge is not attached for disk persistence.")
        return store.saveProject(ctx.activeProjectId(), scene)
    }

    private fun projectExportXml(command: String): AdapterResult {
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("title", scene.title)
                .put("xml", scene.toXml()),
        )
    }

    private fun projectImportXml(command: String, args: JSONObject): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val xml = args.optStringOrNull("xml")
            ?: return AdapterResult.invalid(command, "xml string is required.")
        val parsed = runCatching { Scene.parse(xml) }.getOrElse { err ->
            return AdapterResult.invalid(command, "Invalid scene XML: ${err.message ?: err.javaClass.simpleName}")
        }
        if (!ctx.setActiveScene(parsed, "MCP import XML")) {
            return AdapterResult.fail(command, AdapterErrorCode.INTERNAL_ERROR, "Host rejected imported scene XML.")
        }
        return AdapterResult.ok(command, sceneInfoJson(parsed, ctx))
    }

    private fun layerList(command: String): AdapterResult {
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val arr = JSONArray()
        scene.layers.forEachIndexed { idx, layer -> arr.put(layerSummaryJson(layer, idx)) }
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("count", arr.length())
                .put("selectedIds", JSONArray(ctx.selectedLayerIds().toList()))
                .put("layers", arr),
        )
    }

    private fun layerGet(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId") ?: args.optLongOrNull("id")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val idx = scene.layers.indexOfFirst { it.id == layerId }
        if (idx < 0) return AdapterResult.notFound(command, "Layer not found: $layerId")
        return AdapterResult.ok(command, layerDetailJson(scene.layers[idx], scene, idx))
    }

    private fun layerAdd(command: String, args: JSONObject): AdapterResult {
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val kindRaw = (args.optStringOrNull("kind") ?: args.optStringOrNull("type") ?: "shape").lowercase()
        val tag = when (kindRaw) {
            "text" -> "text"
            "shape", "image", "video", "vfx_particles" -> "shape"
            "audio" -> "audio"
            "null", "nullobj" -> "nullobj"
            "group", "embedscene" -> "embedScene"
            "camera" -> "camera"
            "light" -> "light"
            "drawing" -> "drawing"
            "model" -> "model"
            else -> return AdapterResult.invalid(command, "Unsupported layer kind '$kindRaw'.")
        }
        val id = scene.freeLayerId()
        val startMs = (args.optIntOrNull("startTimeMs") ?: args.optIntOrNull("startMs") ?: ctx.activePlayheadMs()).coerceAtLeast(0)
        val durationMs = (args.optIntOrNull("durationMs") ?: 3000).coerceAtLeast(100)
        val endMs = args.optIntOrNull("endTimeMs") ?: args.optIntOrNull("endMs") ?: (startMs + durationMs)
        val label = args.optStringOrNull("label") ?: args.optStringOrNull("name") ?: kindRaw.replaceFirstChar { it.uppercase() }
        val attrs = linkedMapOf(
            "id" to "$id",
            "label" to label,
            "startTime" to "$startMs",
            "endTime" to "${maxOf(startMs, endMs)}",
        )
        if (kindRaw == "shape") {
            attrs["s"] = args.optStringOrNull("shape") ?: ".rect"
            attrs["fillType"] = "color"
        }
        if (kindRaw == "vfx_particles") {
            attrs["s"] = ".rect"
            attrs["vfx"] = "particles"
        }
        args.optStringOrNull("mediaUri")?.let { uri ->
            attrs["fillType"] = "media"
            if (kindRaw == "video") attrs["fillVideo"] = uri else attrs["fillImage"] = uri
        }
        val children = ArrayList<XmlNode>()
        if (tag == "text") {
            children.add(XmlNode("content", text = args.optStringOrNull("text") ?: "Text"))
        }
        if (tag == "embedScene") {
            children.add(Scene.create(label, scene.width, scene.height, scene.fps, 0).node)
        }
        var layer = Layer(XmlNode(tag, attrs, children))
        if (kindRaw == "shape") {
            val fill = parseColorArg(args, "fillColor", "color") ?: 0xFF4FB3F6.toInt()
            layer = layer.withFill("color", fill)
        }
        val result = ctx.updateScene(command, "MCP add layer $label") { s -> s.add(layer) }
        if (!result.ok) return result
        ctx.selectLayers(setOf(id))
        val updated = ctx.activeScene() ?: return result
        val addedIdx = updated.layers.indexOfFirst { it.id == id }
        val addedLayer = updated.layer(id) ?: return result
        return AdapterResult.ok(command, layerDetailJson(addedLayer, updated, addedIdx))
    }

    private fun layerUpdate(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId") ?: args.optLongOrNull("id")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        if (scene.layer(layerId) == null) return AdapterResult.notFound(command, "Layer not found: $layerId")
        val result = ctx.updateScene(command, "MCP update layer") { s ->
            s.update(layerId) { l ->
                var next = l
                args.optStringOrNull("label")?.let { next = next.withLabel(it) }
                args.optStringOrNull("name")?.let { next = next.withLabel(it) }
                if (args.has("hidden") && !args.isNull("hidden")) {
                    next = next.withHidden(args.optBoolean("hidden"))
                }
                if (args.has("locked") && !args.isNull("locked")) {
                    next = next.withLock(if (args.optBoolean("locked")) "all" else null)
                }
                args.optStringOrNull("blend")?.let { next = next.withBlend(it) }
                args.optFloatOrNull("opacity")?.let { next = next.withTransform("opacity", it.coerceIn(0f, 1f)) }
                args.optFloatOrNull("rotation")?.let { next = next.withRotation(it) }
                args.optJSONArray("location")?.let { a ->
                    val x = a.optDouble(0, 0.0).toFloat()
                    val y = a.optDouble(1, 0.0).toFloat()
                    val z = a.optDouble(2, 0.0).toFloat()
                    next = next.withTransform("location", x, y, z)
                }
                args.optJSONArray("scale")?.let { a ->
                    val x = a.optDouble(0, 1.0).toFloat()
                    val y = a.optDouble(1, 1.0).toFloat()
                    next = next.withTransform("scale", x, y)
                }
                val start = args.optIntOrNull("startTimeMs") ?: args.optIntOrNull("startMs")
                val end = args.optIntOrNull("endTimeMs") ?: args.optIntOrNull("endMs")
                if (start != null || end != null) {
                    val ns = (start ?: next.startTime).coerceAtLeast(0)
                    val ne = maxOf(ns, end ?: next.endTime)
                    next = next.withTimes(ns, ne)
                }
                if (args.has("parentId")) {
                    val pid = args.optLongOrNull("parentId")
                    next = next.copy(node = next.node.with("parent", pid?.toString()))
                }
                next
            }
        }
        if (!result.ok) return result
        val updated = ctx.activeScene() ?: return result
        val idx = updated.layers.indexOfFirst { it.id == layerId }
        val layer = updated.layer(layerId) ?: return result
        return AdapterResult.ok(command, layerDetailJson(layer, updated, idx))
    }

    private fun layerDelete(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId") ?: args.optLongOrNull("id")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        if (scene.layer(layerId) == null) return AdapterResult.notFound(command, "Layer not found: $layerId")
        val unparent = args.optBoolean("unparentChildren", true)
        val result = ctx.updateScene(command, "MCP delete layer") { s ->
            var next = s.remove(layerId)
            if (unparent) {
                next = Scene(
                    next.node.copy(
                        children = next.node.children.map { c ->
                            if (c["parent"] == "$layerId") c.with("parent", null) else c
                        },
                    ),
                )
            }
            next
        }
        if (!result.ok) return result
        ctx.selectLayers(ctx.selectedLayerIds() - layerId)
        return AdapterResult.ok(command, JSONObject().put("deletedLayerId", layerId))
    }

    private fun layerDuplicate(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId") ?: args.optLongOrNull("id")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val orig = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        val copyId = scene.freeLayerId()
        val copy = orig.withId(copyId)
        val result = ctx.updateScene(command, "MCP duplicate layer") { s -> s.addAbove(copy, layerId) }
        if (!result.ok) return result
        val updated = ctx.activeScene() ?: return result
        val idx = updated.layers.indexOfFirst { it.id == copyId }
        val layer = updated.layer(copyId) ?: return result
        return AdapterResult.ok(command, layerDetailJson(layer, updated, idx))
    }

    private fun layerReorder(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId") ?: args.optLongOrNull("id")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val targetIndex = args.optIntOrNull("index") ?: args.optIntOrNull("toIndex")
            ?: return AdapterResult.invalid(command, "index is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        if (scene.layer(layerId) == null) return AdapterResult.notFound(command, "Layer not found: $layerId")
        val result = ctx.updateScene(command, "MCP reorder layer") { s -> s.reorder(layerId, targetIndex) }
        if (!result.ok) return result
        val updated = ctx.activeScene() ?: return result
        val finalIndex = updated.layers.indexOfFirst { it.id == layerId }
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("index", finalIndex))
    }

    private fun layerGroup(command: String, args: JSONObject): AdapterResult {
        val idsArr = args.optJSONArray("layerIds")
            ?: return AdapterResult.invalid(command, "layerIds array is required.")
        val ids = LinkedHashSet<Long>()
        for (i in 0 until idsArr.length()) {
            ids.add(idsArr.getLong(i))
        }
        if (ids.isEmpty()) return AdapterResult.invalid(command, "At least one layerId is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val chosen = scene.layers.filter { it.id in ids }
        if (chosen.isEmpty()) return AdapterResult.notFound(command, "None of the specified layers exist.")
        val groupId = scene.freeLayerId()
        val label = args.optStringOrNull("label") ?: "Group"
        val startMs = chosen.minOf { it.startTime }
        val endMs = chosen.maxOf { it.endTime }
        val innerScene = Scene.create(label, scene.width, scene.height, scene.fps, 0).let { base ->
            chosen.fold(base) { acc, layer -> acc.add(layer) }
        }
        val groupLayer = Layer(
            XmlNode(
                "embedScene",
                linkedMapOf("id" to "$groupId", "label" to label, "startTime" to "$startMs", "endTime" to "$endMs"),
                listOf(innerScene.node),
            ),
        )
        val result = ctx.updateScene(command, "MCP group layers") { s ->
            val without = chosen.fold(s) { acc, layer -> acc.remove(layer.id) }
            without.add(groupLayer)
        }
        if (!result.ok) return result
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("groupId", groupId)
                .put("groupedLayerIds", JSONArray(chosen.map { it.id })),
        )
    }

    private fun layerUngroup(command: String, args: JSONObject): AdapterResult {
        val groupId = args.optLongOrNull("layerId") ?: args.optLongOrNull("groupId")
            ?: return AdapterResult.invalid(command, "layerId (groupId) is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val group = scene.layer(groupId)
            ?: return AdapterResult.notFound(command, "Group layer not found: $groupId")
        val nested = group.nested
            ?: return AdapterResult.invalid(command, "Layer $groupId is not a group (embedScene).")
        val releasedIds = nested.layers.map { it.id }
        val result = ctx.updateScene(command, "MCP ungroup layer") { s ->
            val withoutGroup = s.remove(groupId)
            nested.layers.fold(withoutGroup) { acc, child -> acc.add(child) }
        }
        if (!result.ok) return result
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("ungroupedId", groupId)
                .put("releasedLayerIds", JSONArray(releasedIds)),
        )
    }

    private fun layerSetParent(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val parentId = args.optLongOrNull("parentId")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        if (scene.layer(layerId) == null) return AdapterResult.notFound(command, "Layer not found: $layerId")
        if (parentId != null) {
            if (parentId == layerId) return AdapterResult.invalid(command, "A layer cannot parent itself.")
            if (scene.layer(parentId) == null) return AdapterResult.notFound(command, "Parent layer not found: $parentId")
        }
        val result = ctx.updateScene(command, "MCP set parent") { s ->
            s.update(layerId) { l -> l.copy(node = l.node.with("parent", parentId?.toString())) }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("parentId", parentId ?: JSONObject.NULL))
    }

    private fun layerSetMask(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val enabled = args.optBoolean("enabled", true)
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        if (scene.layer(layerId) == null) return AdapterResult.notFound(command, "Layer not found: $layerId")
        val result = ctx.updateScene(command, "MCP set mask") { s ->
            s.update(layerId) { l -> l.copy(node = l.node.with("clippingMask", if (enabled) "true" else null)) }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("clippingMask", enabled))
    }

    private fun layerSetBlendMode(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val mode = args.optStringOrNull("blendMode") ?: args.optStringOrNull("mode")
            ?: return AdapterResult.invalid(command, "blendMode is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        if (scene.layer(layerId) == null) return AdapterResult.notFound(command, "Layer not found: $layerId")
        val result = ctx.updateScene(command, "MCP set blend mode") { s ->
            s.update(layerId) { it.withBlend(mode) }
        }
        if (!result.ok) return result
        val updated = ctx.activeScene()?.layer(layerId)
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("blend", updated?.blend ?: mode))
    }

    private fun setPlayhead(command: String, args: JSONObject): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val timeMs = (args.optIntOrNull("timeMs") ?: args.optIntOrNull("ms")
            ?: return AdapterResult.invalid(command, "timeMs is required.")).coerceAtLeast(0)
        ctx.setActivePlayheadMs(timeMs)
        val fps = ctx.activeScene()?.fps ?: 30
        val frame = ctx.activeScene()?.frameAt(timeMs) ?: (timeMs * fps / 1000)
        return AdapterResult.ok(command, JSONObject().put("timeMs", timeMs).put("frame", frame).put("fps", fps))
    }

    private fun getPlayhead(command: String): AdapterResult {
        val timeMs = ctx.activePlayheadMs()
        val fps = ctx.activeScene()?.fps ?: 30
        val frame = ctx.activeScene()?.frameAt(timeMs) ?: (timeMs * fps / 1000)
        return AdapterResult.ok(command, JSONObject().put("timeMs", timeMs).put("frame", frame).put("fps", fps))
    }

    private fun splitLayer(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val timeMs = args.optIntOrNull("timeMs") ?: ctx.activePlayheadMs()
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val orig = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        if (timeMs <= orig.startTime || timeMs >= orig.endTime) {
            return AdapterResult.invalid(command, "Split time $timeMs ms must be strictly inside (${orig.startTime}, ${orig.endTime}).")
        }
        val rightId = scene.freeLayerId()
        val left = orig.withTimes(orig.startTime, timeMs - 1)
        val right = orig.withId(rightId).withTimes(timeMs, orig.endTime)
        val result = ctx.updateScene(command, "MCP split layer") { s ->
            s.update(layerId) { left }.addAbove(right, layerId)
        }
        if (!result.ok) return result
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("leftLayerId", layerId)
                .put("rightLayerId", rightId)
                .put("splitTimeMs", timeMs),
        )
    }

    private fun trimLayer(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val orig = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        val startMs = (args.optIntOrNull("startMs") ?: args.optIntOrNull("startTimeMs") ?: orig.startTime).coerceAtLeast(0)
        val endMs = maxOf(startMs, args.optIntOrNull("endMs") ?: args.optIntOrNull("endTimeMs") ?: orig.endTime)
        val result = ctx.updateScene(command, "MCP trim layer") { s ->
            s.update(layerId) { it.withTimes(startMs, endMs) }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("startTimeMs", startMs).put("endTimeMs", endMs))
    }

    private fun shiftLayer(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val deltaMs = args.optIntOrNull("deltaMs")
            ?: return AdapterResult.invalid(command, "deltaMs is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val orig = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        val nextStart = (orig.startTime + deltaMs).coerceAtLeast(0)
        val result = ctx.updateScene(command, "MCP shift layer") { s ->
            s.update(layerId) { s.movedClip(it, nextStart) }
        }
        if (!result.ok) return result
        val updated = ctx.activeScene()?.layer(layerId)
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("layerId", layerId)
                .put("startTimeMs", updated?.startTime ?: nextStart)
                .put("endTimeMs", updated?.endTime ?: (nextStart + orig.endTime - orig.startTime)),
        )
    }

    private fun addBookmark(command: String, args: JSONObject): AdapterResult {
        val timeMs = (args.optIntOrNull("timeMs") ?: ctx.activePlayheadMs()).coerceAtLeast(0)
        val beat = args.optBoolean("beat", false)
        val name = args.optStringOrNull("name")
        val color = args.optStringOrNull("color")
        val result = ctx.updateScene(command, "MCP add bookmark") { s ->
            var next = s.withBookmarks(listOf(timeMs), beat = beat)
            if (name != null || color != null) {
                next = next.withBookmarkDetails(timeMs, name, color)
            }
            next
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("timeMs", timeMs).put("beat", beat))
    }

    private fun removeBookmark(command: String, args: JSONObject): AdapterResult {
        val timeMs = args.optIntOrNull("timeMs")
            ?: return AdapterResult.invalid(command, "timeMs is required.")
        val result = ctx.updateScene(command, "MCP remove bookmark") { s ->
            s.withBookmarkRemoved(timeMs)
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("removedTimeMs", timeMs))
    }

    private fun undo(command: String): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val ok = ctx.undo()
        return AdapterResult.ok(
            command,
            JSONObject().put("applied", ok).put("undoCount", ctx.undoCount()).put("redoCount", ctx.redoCount()),
        )
    }

    private fun redo(command: String): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val ok = ctx.redo()
        return AdapterResult.ok(
            command,
            JSONObject().put("applied", ok).put("undoCount", ctx.undoCount()).put("redoCount", ctx.redoCount()),
        )
    }

    private fun resolvePropRef(args: JSONObject): PropRef? {
        val propName = args.optStringOrNull("property") ?: args.optStringOrNull("prop") ?: return null
        val effectIndex = args.optIntOrNull("effectIndex") ?: -1
        if (effectIndex >= 0) return PropRef.effect(effectIndex, propName)
        return when (propName) {
            "location", "position" -> PropRef.Location
            "scale" -> PropRef.Scale
            "pivot" -> PropRef.Pivot
            "rotation" -> PropRef.Rotation
            "skew" -> PropRef.Skew
            "tilt" -> PropRef.Tilt
            "opacity" -> PropRef.Opacity
            "fillColor" -> PropRef.FillColor
            else -> PropRef.shape(propName)
        }
    }

    private fun keyframeList(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val ref = resolvePropRef(args)
            ?: return AdapterResult.invalid(command, "property is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val layer = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        val arr = JSONArray()
        layer.keyframes(ref).forEach { kf ->
            arr.put(JSONObject().put("t", kf.t.toDouble()).put("v", kf.v).put("e", kf.e ?: JSONObject.NULL))
        }
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("property", ref.name).put("keyframes", arr))
    }

    private fun keyframeSet(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val ref = resolvePropRef(args)
            ?: return AdapterResult.invalid(command, "property is required.")
        val t = args.optFloatOrNull("t") ?: return AdapterResult.invalid(command, "t (normalized 0..1) is required.")
        val value = args.opt("value")?.toString() ?: return AdapterResult.invalid(command, "value is required.")
        val easing = args.optStringOrNull("easing") ?: args.optStringOrNull("e")
        val result = ctx.updateScene(command, "MCP set keyframe") { s ->
            s.update(layerId) { l ->
                val el = l.element(ref) ?: XmlNode(ref.name)
                val existing = el.keyframes.filterNot { kotlin.math.abs(it.t - t) < 1e-4f }
                l.withElement(ref, el.withKeyframes(existing + Keyframe(t, value, easing)))
            }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("property", ref.name).put("t", t.toDouble()).put("value", value))
    }

    private fun keyframeDelete(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val ref = resolvePropRef(args)
            ?: return AdapterResult.invalid(command, "property is required.")
        val t = args.optFloatOrNull("t") ?: return AdapterResult.invalid(command, "t is required.")
        val tol = args.optFloatOrNull("tolerance") ?: 1e-3f
        val result = ctx.updateScene(command, "MCP delete keyframe") { s ->
            s.update(layerId) { l ->
                val el = l.element(ref) ?: return@update l
                val remaining = el.keyframes.filterNot { kotlin.math.abs(it.t - t) <= tol }
                l.withElement(ref, el.withKeyframes(remaining))
            }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("property", ref.name).put("deletedAtT", t.toDouble()))
    }

    private fun keyframeClear(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val ref = resolvePropRef(args)
            ?: return AdapterResult.invalid(command, "property is required.")
        val result = ctx.updateScene(command, "MCP clear keyframes") { s ->
            s.update(layerId) { it.withoutKeyframes(ref) }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("property", ref.name).put("cleared", true))
    }

    private fun keyframeSetEasing(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val ref = resolvePropRef(args)
            ?: return AdapterResult.invalid(command, "property is required.")
        val easingText = args.optStringOrNull("easing") ?: return AdapterResult.invalid(command, "easing is required.")
        val parsed = Easing.parse(easingText)
        val index = args.optIntOrNull("index")
        val result = ctx.updateScene(command, "MCP set easing") { s ->
            s.update(layerId) { l ->
                if (index != null) {
                    val el = l.element(ref) ?: return@update l
                    val keys = el.keyframes.toMutableList()
                    if (index in keys.indices) {
                        keys[index] = keys[index].copy(e = parsed.takeUnless { it.isLinear }?.toString())
                        l.withElement(ref, el.withKeyframes(keys))
                    } else {
                        l
                    }
                } else {
                    l.withEasingEverywhere(ref, parsed)
                }
            }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("property", ref.name).put("easing", parsed.toString()))
    }

    private fun keyframeShiftRange(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val ref = resolvePropRef(args)
            ?: return AdapterResult.invalid(command, "property is required.")
        val fromT = args.optFloatOrNull("fromT") ?: 0f
        val toT = args.optFloatOrNull("toT") ?: 1f
        val deltaT = args.optFloatOrNull("deltaT") ?: return AdapterResult.invalid(command, "deltaT is required.")
        val result = ctx.updateScene(command, "MCP shift keyframes") { s ->
            s.update(layerId) { l ->
                val el = l.element(ref) ?: return@update l
                val shifted = el.keyframes.map { kf ->
                    if (kf.t in fromT..toT) kf.copy(t = (kf.t + deltaT).coerceIn(0f, 1f)) else kf
                }
                l.withElement(ref, el.withKeyframes(shifted))
            }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("property", ref.name).put("deltaT", deltaT.toDouble()))
    }

    private fun keyframeCopyEasing(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val ref = resolvePropRef(args)
            ?: return AdapterResult.invalid(command, "property is required.")
        val index = args.optIntOrNull("index") ?: 1
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val layer = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        val kf = layer.keyframes(ref).getOrNull(index)
            ?: return AdapterResult.notFound(command, "Keyframe index $index not found.")
        val easing = Easing.parse(kf.e)
        return AdapterResult.ok(command, JSONObject().put("easing", easing.toString()).put("type", easing.type))
    }

    private fun expressionApply(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val ref = resolvePropRef(args)
            ?: return AdapterResult.invalid(command, "property is required.")
        val source = args.optStringOrNull("expression") ?: args.optStringOrNull("code")
            ?: return AdapterResult.invalid(command, "expression string is required.")
        val enabled = args.optBoolean("enabled", true)
        val result = ctx.updateScene(command, "MCP apply expression") { s ->
            s.update(layerId) { l ->
                val el = l.element(ref) ?: XmlNode(ref.name)
                l.withElement(ref, el.withExpressionSource(source, enabled))
            }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("property", ref.name).put("expression", source).put("enabled", enabled))
    }

    private fun expressionRemove(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val ref = resolvePropRef(args)
            ?: return AdapterResult.invalid(command, "property is required.")
        val result = ctx.updateScene(command, "MCP remove expression") { s ->
            s.update(layerId) { l ->
                val el = l.element(ref) ?: return@update l
                l.withElement(ref, el.withExpressionSource(null))
            }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("property", ref.name).put("removed", true))
    }

    private fun expressionValidate(command: String, args: JSONObject): AdapterResult {
        val source = args.optStringOrNull("expression") ?: args.optStringOrNull("code")
            ?: return AdapterResult.invalid(command, "expression string is required.")
        val issues = ArrayList<String>()
        var depth = 0
        for (ch in source) {
            if (ch == '(') depth++
            if (ch == ')') depth--
            if (depth < 0) {
                issues.add("Unmatched closing parenthesis ')'.")
                break
            }
        }
        if (depth > 0) issues.add("Unclosed parenthesis '('.")
        val presets = JSONArray()
        ExpressionPresets.all.forEach { p ->
            presets.put(JSONObject().put("id", p.id).put("title", p.title).put("code", p.code))
        }
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("valid", issues.isEmpty())
                .put("issues", JSONArray(issues))
                .put("presets", presets),
        )
    }

    private fun textSetContent(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val text = args.optString("text", "")
        val result = ctx.updateScene(command, "MCP set text content") { s ->
            s.update(layerId) { it.withContent(text) }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("text", text))
    }

    private fun textSetStyle(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val result = ctx.updateScene(command, "MCP set text style") { s ->
            s.update(layerId) { l ->
                var next = l
                args.optStringOrNull("font")?.let { next = next.withFont(it) }
                args.optFloatOrNull("size")?.let { next = next.withTextSize(it) }
                args.optStringOrNull("align")?.let { next = next.withTextAlign(it) }
                args.optIntOrNull("wrapWidth")?.let { next = next.withWrapWidth(it) }
                parseColorArg(args, "color", "fillColor")?.let { next = next.withFill("color", it) }
                next
            }
        }
        if (!result.ok) return result
        val content = ctx.activeScene()?.layer(layerId)?.content
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("text", content ?: JSONObject.NULL))
    }

    private fun textListFonts(command: String): AdapterResult {
        val fonts = ctx.availableFonts()
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("count", fonts.size)
                .put("fonts", JSONArray(fonts)),
        )
    }

    private fun shapeListCatalog(command: String): AdapterResult {
        val shapes = listOf(".rect", ".roundrect", ".circle", ".oval", ".triangle", ".polygon", ".star", ".arrow", ".heart", ".line")
        return AdapterResult.ok(command, JSONObject().put("shapes", JSONArray(shapes)))
    }

    private fun shapeCreate(command: String, args: JSONObject): AdapterResult {
        val copy = JSONObject(args.toString()).put("kind", "shape")
        return layerAdd(command, copy)
    }

    private fun shapeSetFill(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val type = args.optStringOrNull("fillType") ?: "color"
        val color = parseColorArg(args, "color", "fillColor")
        val result = ctx.updateScene(command, "MCP set shape fill") { s ->
            s.update(layerId) { it.withFill(type, color) }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("fillType", type).put("color", color?.let(::formatColor) ?: JSONObject.NULL))
    }

    private fun shapeSetStroke(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val enabled = args.optBoolean("enabled", true)
        val result = ctx.updateScene(command, "MCP set shape stroke") { s ->
            s.update(layerId) { l ->
                var next = l.withStrokeEnabled(enabled)
                args.optFloatOrNull("width")?.let { next = next.withStrokeAttr("size", it.toString()) }
                parseColorArg(args, "color", "strokeColor")?.let { next = next.withStrokeAttr("color", formatColor(it)) }
                next
            }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("enabled", enabled))
    }

    private fun vectorGetPath(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val layer = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        val pathNode = layer.node.child("path") ?: layer.node.child("shape")
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("layerId", layerId)
                .put("hasPath", pathNode != null)
                .put("xml", pathNode?.toXml() ?: JSONObject.NULL),
        )
    }

    private fun vectorSetPath(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val xml = args.optStringOrNull("xml")
            ?: return AdapterResult.invalid(command, "path XML is required.")
        val node = runCatching { XmlNode.parse(xml) }.getOrElse { err ->
            return AdapterResult.invalid(command, "Invalid path XML: ${err.message ?: err.javaClass.simpleName}")
        }
        val result = ctx.updateScene(command, "MCP set vector path") { s ->
            s.update(layerId) { l -> l.copy(node = l.node.withChild("path", node)) }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("updated", true))
    }

    private fun vectorImportSvg(command: String, args: JSONObject): AdapterResult {
        val svg = args.optStringOrNull("svg")
            ?: return AdapterResult.invalid(command, "svg string is required.")
        if (!svg.contains("<svg")) {
            return AdapterResult.invalid(command, "Input does not appear to be an SVG document.")
        }
        return AdapterResult.unavailable(
            command,
            "SVG vector import requires Android/editor SVG import pipeline context.",
        )
    }

    private fun audioSetVolume(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val volume = (args.optFloatOrNull("volume") ?: 1f).coerceIn(0f, 4f)
        val mute = if (args.has("muted") && !args.isNull("muted")) args.optBoolean("muted") else null
        val result = ctx.updateScene(command, "MCP set audio volume") { s ->
            s.update(layerId) { l ->
                var next = l.copy(node = l.node.with("volume", volume.toString()))
                if (mute != null) next = next.copy(node = next.node.with("mute", if (mute) "true" else null))
                next
            }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("volume", volume.toDouble()))
    }

    private fun audioSetFade(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val fadeInMs = args.optIntOrNull("fadeInMs")?.coerceAtLeast(0)
        val fadeOutMs = args.optIntOrNull("fadeOutMs")?.coerceAtLeast(0)
        val result = ctx.updateScene(command, "MCP set audio fade") { s ->
            s.update(layerId) { l ->
                var next = l.node
                if (fadeInMs != null) next = next.with("fadeIn", "$fadeInMs")
                if (fadeOutMs != null) next = next.with("fadeOut", "$fadeOutMs")
                l.copy(node = next)
            }
        }
        if (!result.ok) return result
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("layerId", layerId)
                .put("fadeInMs", fadeInMs ?: JSONObject.NULL)
                .put("fadeOutMs", fadeOutMs ?: JSONObject.NULL),
        )
    }

    private fun audioAddEffect(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val effectId = args.optStringOrNull("effectId")
            ?: return AdapterResult.invalid(command, "effectId is required.")
        val result = ctx.updateScene(command, "MCP add audio effect") { s ->
            s.update(layerId) { l -> l.addEffect(XmlNode("effect", mapOf("id" to effectId, "hidden" to "false"))) }
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("effectId", effectId))
    }

    private fun previewRenderFrame(command: String, args: JSONObject): AdapterResult {
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val renderer = ctx.previewRenderer
            ?: return AdapterResult.unavailable(
                command,
                "Real preview frame renderer is not attached. Placeholder TinyPng output is disabled.",
            )
        val timeMs = args.optIntOrNull("timeMs") ?: ctx.activePlayheadMs()
        val width = (args.optIntOrNull("width") ?: scene.width).coerceIn(16, 4096)
        val height = (args.optIntOrNull("height") ?: scene.height).coerceIn(16, 4096)
        val bytes = renderer.renderFrame(scene, timeMs, width, height)
            ?: return AdapterResult.unavailable(command, "Preview renderer returned no frame data for timeMs=$timeMs.")
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("timeMs", timeMs)
                .put("width", width)
                .put("height", height)
                .put("mimeType", "image/png")
                .put("isPlaceholder", false)
                .put("base64", Base64.getEncoder().encodeToString(bytes)),
        )
    }

    private fun previewColorScopes(command: String, args: JSONObject): AdapterResult {
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val renderer = ctx.previewRenderer
            ?: return AdapterResult.unavailable(command, "Color scopes require an active preview renderer.")
        val timeMs = args.optIntOrNull("timeMs") ?: ctx.activePlayheadMs()
        val scopes = renderer.colorScopes(scene, timeMs)
            ?: return AdapterResult.unavailable(command, "Color scope analysis is not supported by this renderer.")
        return AdapterResult.ok(command, scopes)
    }

    private fun exportListPresets(command: String): AdapterResult {
        val bridge = ctx.exportBridge
            ?: return AdapterResult.unavailable(command, "Export bridge is not attached in this runtime.")
        return AdapterResult.ok(command, JSONObject().put("presets", bridge.listPresets()))
    }

    private fun exportVideo(command: String, args: JSONObject): AdapterResult {
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val bridge = ctx.exportBridge
            ?: return AdapterResult.unavailable(command, "Video export requires an active Android/FFmpeg export engine.")
        return bridge.startVideoExport(scene, args)
    }

    private fun exportImage(command: String, args: JSONObject): AdapterResult {
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val bridge = ctx.exportBridge
            ?: return AdapterResult.unavailable(command, "Image export requires an active render/export engine.")
        return bridge.startImageExport(scene, args)
    }

    private fun exportStatus(command: String, args: JSONObject): AdapterResult {
        val jobId = args.optStringOrNull("jobId")
            ?: return AdapterResult.invalid(command, "jobId is required.")
        val bridge = ctx.exportBridge
            ?: return AdapterResult.unavailable(command, "Export bridge is not attached in this runtime.")
        return bridge.exportStatus(jobId)
    }

    private fun parseColorArg(args: JSONObject, vararg keys: String): Int? {
        for (key in keys) {
            if (!args.has(key) || args.isNull(key)) continue
            val raw = args.opt(key)
            if (raw is Number) return raw.toInt()
            val text = raw?.toString()?.trim().orEmpty()
            if (text.startsWith("#")) {
                val normalized = if (text.length == 7) "#ff" + text.drop(1) else text
                parseColor(normalized)?.let { return it }
            }
        }
        return null
    }
}
