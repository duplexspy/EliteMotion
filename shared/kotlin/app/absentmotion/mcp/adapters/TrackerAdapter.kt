package app.absentmotion.mcp.adapters

import app.absentmotion.media.FaceDetector
import app.absentmotion.media.MotionTracker
import app.absentmotion.media.ObjectTracker
import app.absentmotion.model.MediaDeclaration
import app.absentmotion.model.XmlNode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class TrackerAdapter(private val ctx: EngineContext) {
    fun execute(command: String, args: JSONObject): AdapterResult = when (command) {
        "media.list" -> listMedia(command)
        "media.import" -> importMedia(command, args)
        "media.replace" -> replaceMedia(command, args)
        "media.remove" -> removeMedia(command, args)
        "media.info" -> mediaInfo(command, args)
        "media.create_proxy" -> AdapterResult.unavailable(
            command,
            "Video proxy transcoding requires an active Android MediaCodec/VideoProxies runtime.",
        )
        "media.import_3d_model" -> import3dModel(command, args)
        "media.detect_faces" -> requireTrackingAsset(
            command = command,
            feature = "Face detection (FaceDetector)",
            assetPaths = listOf(FaceDetector.MODEL),
        )
        "media.track_motion" -> requireTrackingAsset(
            command = command,
            feature = "Point motion tracking (MotionTracker)",
            assetPaths = listOf(MotionTracker.MODEL),
        )
        "media.track_object" -> requireTrackingAsset(
            command = command,
            feature = "Object tracking (ObjectTracker)",
            assetPaths = listOf(ObjectTracker.BACKBONE, ObjectTracker.HEAD),
        )
        else -> AdapterResult.fail(command, AdapterErrorCode.UNKNOWN_COMMAND, "Unhandled media/tracker command: $command")
    }

    private fun listMedia(command: String): AdapterResult {
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val items = JSONArray()
        scene.media.forEach { m ->
            val usageCount = scene.layers.count { it.mediaFill?.uri == m.uri }
            items.put(
                JSONObject()
                    .put("uri", m.uri)
                    .put("missing", scene.isMissing(m.uri))
                    .put("usageCount", usageCount)
                    .put("type", m.node["type"] ?: JSONObject.NULL)
                    .put("width", m.node["width"]?.toIntOrNull() ?: JSONObject.NULL)
                    .put("height", m.node["height"]?.toIntOrNull() ?: JSONObject.NULL)
                    .put("duration", m.node["duration"]?.toIntOrNull() ?: JSONObject.NULL),
            )
        }
        return AdapterResult.ok(command, JSONObject().put("media", items).put("count", items.length()))
    }

    private fun importMedia(command: String, args: JSONObject): AdapterResult {
        val path = args.optStringOrNull("path") ?: args.optStringOrNull("uri")
            ?: return AdapterResult.invalid(command, "path or uri is required.")
        if (path.startsWith("/") || path.startsWith("file:")) {
            val file = File(path.removePrefix("file://"))
            if (!file.isFile) {
                return AdapterResult.notFound(command, "Media file does not exist: ${file.path}")
            }
        }
        val attrs = linkedMapOf("uri" to path)
        args.optStringOrNull("type")?.let { attrs["type"] = it }
        args.optIntOrNull("width")?.let { attrs["width"] = it.toString() }
        args.optIntOrNull("height")?.let { attrs["height"] = it.toString() }
        args.optIntOrNull("durationMs")?.let { attrs["duration"] = it.toString() }
        val result = ctx.updateScene(command, "MCP import media") { s ->
            s.withMedia(MediaDeclaration(XmlNode("media", attrs)))
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("uri", path).put("imported", true))
    }

    private fun replaceMedia(command: String, args: JSONObject): AdapterResult {
        val oldUri = args.optStringOrNull("oldUri")
            ?: return AdapterResult.invalid(command, "oldUri is required.")
        val newUri = args.optStringOrNull("newUri")
            ?: return AdapterResult.invalid(command, "newUri is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        if (scene.media(oldUri) == null) {
            return AdapterResult.notFound(command, "Media URI not found in project: $oldUri")
        }
        val result = ctx.updateScene(command, "MCP replace media") { s ->
            val updatedChildren = s.node.children.map { child ->
                when {
                    child.name == "media" && child["uri"] == oldUri -> child.with("uri", newUri).with("missing", null)
                    child["fillImage"] == oldUri -> child.with("fillImage", newUri)
                    child["fillVideo"] == oldUri -> child.with("fillVideo", newUri)
                    else -> child
                }
            }
            app.absentmotion.model.Scene(s.node.copy(children = updatedChildren))
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("oldUri", oldUri).put("newUri", newUri))
    }

    private fun removeMedia(command: String, args: JSONObject): AdapterResult {
        val uri = args.optStringOrNull("uri")
            ?: return AdapterResult.invalid(command, "uri is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        if (scene.media(uri) == null) {
            return AdapterResult.notFound(command, "Media URI not found in project: $uri")
        }
        val inUse = scene.layers.any { it.mediaFill?.uri == uri }
        if (inUse) {
            return AdapterResult.invalid(command, "Media '$uri' is still referenced by one or more layers.")
        }
        val result = ctx.updateScene(command, "MCP remove media") { s ->
            app.absentmotion.model.Scene(
                s.node.copy(children = s.node.children.filterNot { it.name == "media" && it["uri"] == uri }),
            )
        }
        if (!result.ok) return result
        return AdapterResult.ok(command, JSONObject().put("uri", uri).put("removed", true))
    }

    private fun mediaInfo(command: String, args: JSONObject): AdapterResult {
        val uri = args.optStringOrNull("uri")
            ?: return AdapterResult.invalid(command, "uri is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val decl = scene.media(uri)
            ?: return AdapterResult.notFound(command, "Media URI not found in project: $uri")
        val file = if (uri.startsWith("/") || uri.startsWith("file:")) File(uri.removePrefix("file://")) else null
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("uri", uri)
                .put("missing", scene.isMissing(uri))
                .put("type", decl.node["type"] ?: JSONObject.NULL)
                .put("width", decl.node["width"]?.toIntOrNull() ?: JSONObject.NULL)
                .put("height", decl.node["height"]?.toIntOrNull() ?: JSONObject.NULL)
                .put("durationMs", decl.node["duration"]?.toIntOrNull() ?: JSONObject.NULL)
                .put("fileExists", file?.isFile ?: JSONObject.NULL)
                .put("fileBytes", if (file?.isFile == true) file.length() else JSONObject.NULL)
                .put("usageCount", scene.layers.count { it.mediaFill?.uri == uri }),
        )
    }

    private fun import3dModel(command: String, args: JSONObject): AdapterResult {
        val path = args.optStringOrNull("path")
            ?: return AdapterResult.invalid(command, "path to .obj or .gltf/.glb file is required.")
        val file = File(path)
        if (!file.isFile) {
            return AdapterResult.notFound(command, "3D model file not found: $path")
        }
        val ext = file.extension.lowercase()
        if (ext !in setOf("obj", "gltf", "glb")) {
            return AdapterResult.invalid(command, "Unsupported 3D model format '.$ext'. Expected obj, gltf, or glb.")
        }
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("path", file.absolutePath)
                .put("format", ext)
                .put("bytes", file.length())
                .put("parserAvailable", ext == "obj" || ext == "gltf" || ext == "glb")
                .put("note", "Validated model file on disk. GPU mesh upload requires active Skia/OpenGL engine."),
        )
    }

    private fun requireTrackingAsset(
        command: String,
        feature: String,
        assetPaths: List<String>,
    ): AdapterResult {
        val androidCtx = ctx.androidContext
            ?: return AdapterResult.unavailable(
                command,
                "$feature requires an Android Context and native tracking library (amengine).",
                JSONObject()
                    .put("feature", feature)
                    .put("requiredAssets", JSONArray(assetPaths)),
            )
        val missing = assetPaths.filter { assetPath ->
            runCatching { androidCtx.assets.open(assetPath).use { true } }.getOrDefault(false).not()
        }
        if (missing.isNotEmpty()) {
            return AdapterResult.modelRequired(
                command = command,
                modelId = missing.first(),
                reason = "$feature is missing required tracking model asset(s): ${missing.joinToString(", ")}.",
                details = JSONObject()
                    .put("feature", feature)
                    .put("missingAssets", JSONArray(missing)),
            )
        }
        return AdapterResult.unavailable(
            command,
            "$feature requires an active video frame decoder and native tracking session.",
            JSONObject()
                .put("feature", feature)
                .put("assetsPresent", true),
        )
    }
}
