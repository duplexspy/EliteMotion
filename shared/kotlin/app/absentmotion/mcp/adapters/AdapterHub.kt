package app.absentmotion.mcp.adapters

import app.absentmotion.model.Scene
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

class AdapterHub(val ctx: EngineContext) {
    val speedGraphAdapter = SpeedGraphAdapter(ctx)
    val effectCatalogAdapter = EffectCatalogAdapter(ctx)
    val aiEnginesAdapter = AiEnginesAdapter(ctx)
    val trackerAdapter = TrackerAdapter(ctx)
    val toolsAdapter = ToolsAdapter(ctx)
    val vfxAdapter = VfxAdapter(ctx)
    val projectTimelineAdapter = ProjectTimelineAdapter(ctx, speedGraphAdapter)

    private val transactions = ConcurrentHashMap<String, Scene?>()
    private val jobs = ConcurrentHashMap<String, JSONObject>()

    fun dispatch(rawCommand: String, args: JSONObject = JSONObject()): AdapterResult {
        val start = System.currentTimeMillis()
        val canonical = LegacyAliases[rawCommand] ?: rawCommand
        val txId = args.optStringOrNull("transactionId")
        val result = runCatching {
            when (canonical) {
                "app.status" -> appStatus(canonical)
                "app.capabilities" -> appCapabilities(canonical)
                "app.list_commands" -> listCommands(canonical, args)
                "app.describe_command" -> describeCommand(canonical, args)
                "app.batch" -> runBatch(canonical, args)
                "job.status" -> jobStatus(canonical, args)
                "job.list" -> jobList(canonical)
                "job.cancel" -> jobCancel(canonical, args)
                "tx.begin" -> txBegin(canonical)
                "tx.commit" -> txCommit(canonical, args)
                "tx.rollback" -> txRollback(canonical, args)
                else -> when {
                    canonical.startsWith("project.") ||
                        canonical.startsWith("layer.") ||
                        canonical.startsWith("timeline.") ||
                        canonical.startsWith("keyframe.") ||
                        canonical.startsWith("expression.") ||
                        canonical.startsWith("text.") ||
                        canonical.startsWith("shape.") ||
                        canonical.startsWith("vector.") ||
                        canonical.startsWith("audio.") ||
                        canonical.startsWith("preview.") ||
                        canonical.startsWith("export.") -> projectTimelineAdapter.execute(canonical, args)
                    canonical.startsWith("effect.") -> effectCatalogAdapter.execute(canonical, args)
                    canonical.startsWith("media.") -> trackerAdapter.execute(canonical, args)
                    canonical.startsWith("ai.") -> aiEnginesAdapter.execute(canonical, args)
                    canonical.startsWith("tool.") -> toolsAdapter.execute(canonical, args)
                    canonical.startsWith("vfx.") -> vfxAdapter.execute(canonical, args)
                    else -> AdapterResult.fail(
                        canonical,
                        AdapterErrorCode.UNKNOWN_COMMAND,
                        "Unknown command: $rawCommand",
                    )
                }
            }
        }.getOrElse { err ->
            AdapterResult.fail(
                canonical,
                AdapterErrorCode.INTERNAL_ERROR,
                err.message ?: err.javaClass.simpleName,
            )
        }
        val elapsed = (System.currentTimeMillis() - start).coerceAtLeast(0L)
        return result.withDuration(elapsed).withTransaction(txId ?: result.transactionId)
    }

    private fun appStatus(command: String): AdapterResult = AdapterResult.ok(
        command,
        JSONObject()
            .put("appVersion", ctx.appVersion)
            .put("allowRemoteEdits", ctx.allowRemoteEdits)
            .put("hasActiveProject", ctx.activeScene() != null)
            .put("activeProjectId", ctx.activeProjectId() ?: JSONObject.NULL)
            .put("playheadMs", ctx.activePlayheadMs())
            .put("undoCount", ctx.undoCount())
            .put("redoCount", ctx.redoCount())
            .put("commandCount", CanonicalCommands.size)
            .put("activeTransactions", transactions.size),
    )

    private fun appCapabilities(command: String): AdapterResult {
        val effectCatalogAvailable = effectCatalogAdapter.resolveCatalog() != null
        val vfxBridge = ctx.vfxBridge
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("realEngineRender", ctx.previewRenderer != null)
                .put("vulkanCompute", ctx.canExecuteGpuCompute())
                .put("nativeAi", ctx.canExecuteNativeAi() && ctx.androidContext != null)
                .put("androidContext", ctx.androidContext != null)
                .put("projectStore", ctx.projectStore != null)
                .put("exportEngine", ctx.exportBridge != null)
                .put("effectCatalog", effectCatalogAvailable)
                .put("customToolStore", ctx.customToolsRoot() != null || ctx.androidContext != null)
                .put("vfxCpuEngine", vfxBridge?.isAvailable == true)
                .put("vfxGpuCompute", vfxBridge?.gpuComputeAvailable == true),
        )
    }

    private fun listCommands(command: String, args: JSONObject): AdapterResult {
        val group = args.optStringOrNull("group")?.lowercase()
        val filtered = if (group != null) {
            CanonicalCommands.filter { it.startsWith("$group.") }
        } else {
            CanonicalCommands
        }
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("total", filtered.size)
                .put("commands", JSONArray(filtered)),
        )
    }

    private fun describeCommand(command: String, args: JSONObject): AdapterResult {
        val target = args.optStringOrNull("name") ?: args.optStringOrNull("command")
            ?: return AdapterResult.invalid(command, "command name is required.")
        val canonical = LegacyAliases[target] ?: target
        if (canonical !in CanonicalCommandSet) {
            return AdapterResult.notFound(command, "Command not registered: $target")
        }
        val group = canonical.substringBefore('.')
        val readOnly = canonical in ReadOnlyCommands
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("command", canonical)
                .put("group", group)
                .put("readOnly", readOnly)
                .put("schemaVersion", "1.0"),
        )
    }

    private fun runBatch(command: String, args: JSONObject): AdapterResult {
        val list = args.optJSONArray("commands")
            ?: return AdapterResult.invalid(command, "commands array is required.")
        val stopOnError = args.optBoolean("stopOnError", true)
        val results = JSONArray()
        var failures = 0
        for (i in 0 until list.length()) {
            val item = list.optJSONObject(i) ?: continue
            val name = item.optStringOrNull("command") ?: item.optStringOrNull("name") ?: continue
            val itemArgs = item.optJSONObject("args") ?: JSONObject()
            val res = dispatch(name, itemArgs)
            results.put(res.toEnvelopeJson())
            if (!res.ok) {
                failures++
                if (stopOnError) break
            }
        }
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("executed", results.length())
                .put("failures", failures)
                .put("results", results),
        )
    }

    private fun jobStatus(command: String, args: JSONObject): AdapterResult {
        val jobId = args.optStringOrNull("jobId")
            ?: return AdapterResult.invalid(command, "jobId is required.")
        val job = jobs[jobId]
            ?: return AdapterResult.notFound(command, "Job not found: $jobId")
        return AdapterResult.ok(command, JSONObject(job.toString()))
    }

    private fun jobList(command: String): AdapterResult {
        val arr = JSONArray()
        jobs.values.forEach { arr.put(JSONObject(it.toString())) }
        return AdapterResult.ok(command, JSONObject().put("jobs", arr).put("count", arr.length()))
    }

    private fun jobCancel(command: String, args: JSONObject): AdapterResult {
        val jobId = args.optStringOrNull("jobId")
            ?: return AdapterResult.invalid(command, "jobId is required.")
        val job = jobs[jobId]
            ?: return AdapterResult.notFound(command, "Job not found: $jobId")
        job.put("state", "CANCELLED")
        return AdapterResult.ok(command, JSONObject(job.toString()))
    }

    private fun txBegin(command: String): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val txId = "tx-" + UUID.randomUUID().toString().take(8)
        transactions[txId] = ctx.activeScene()
        return AdapterResult.ok(command, JSONObject().put("transactionId", txId).put("state", "OPEN"), transactionId = txId)
    }

    private fun txCommit(command: String, args: JSONObject): AdapterResult {
        val txId = args.optStringOrNull("transactionId")
            ?: return AdapterResult.invalid(command, "transactionId is required.")
        if (!transactions.containsKey(txId)) {
            return AdapterResult.fail(command, AdapterErrorCode.TRANSACTION_CONFLICT, "Transaction not found or already closed: $txId")
        }
        transactions.remove(txId)
        return AdapterResult.ok(command, JSONObject().put("transactionId", txId).put("state", "COMMITTED"), transactionId = txId)
    }

    private fun txRollback(command: String, args: JSONObject): AdapterResult {
        val txId = args.optStringOrNull("transactionId")
            ?: return AdapterResult.invalid(command, "transactionId is required.")
        if (!transactions.containsKey(txId)) {
            return AdapterResult.fail(command, AdapterErrorCode.TRANSACTION_CONFLICT, "Transaction not found or already closed: $txId")
        }
        val snapshot = transactions.remove(txId)
        if (snapshot != null && !ctx.setActiveScene(snapshot, "MCP rollback $txId")) {
            return AdapterResult.fail(command, AdapterErrorCode.INTERNAL_ERROR, "Host rejected transaction rollback.")
        }
        return AdapterResult.ok(command, JSONObject().put("transactionId", txId).put("state", "ROLLED_BACK"), transactionId = txId)
    }

    companion object {
        val CanonicalCommands: List<String> = listOf(
            "app.status", "app.capabilities", "app.list_commands", "app.describe_command", "app.batch",
            "job.status", "job.list", "job.cancel",
            "tx.begin", "tx.commit", "tx.rollback",

            "project.list", "project.open", "project.create", "project.duplicate", "project.delete",
            "project.info", "project.update_settings", "project.save", "project.export_xml", "project.import_xml",

            "layer.list", "layer.get", "layer.add", "layer.update", "layer.delete", "layer.duplicate",
            "layer.reorder", "layer.group", "layer.ungroup", "layer.set_parent", "layer.set_mask", "layer.set_blend_mode",

            "timeline.set_playhead", "timeline.get_playhead", "timeline.split_layer", "timeline.trim_layer",
            "timeline.shift_layer", "timeline.set_speed_curve", "timeline.add_bookmark", "timeline.remove_bookmark",
            "timeline.undo", "timeline.redo",

            "keyframe.list", "keyframe.set", "keyframe.delete", "keyframe.clear_property", "keyframe.set_easing",
            "keyframe.shift_range", "keyframe.copy_easing",
            "expression.apply", "expression.remove", "expression.validate",

            "effect.list_catalog", "effect.describe", "effect.list_layer", "effect.add", "effect.update",
            "effect.remove", "effect.reorder", "effect.toggle", "effect.list_favorites", "effect.toggle_favorite",

            "text.set_content", "text.set_style", "text.list_fonts",
            "shape.list_catalog", "shape.create", "shape.set_fill", "shape.set_stroke",
            "vector.get_path", "vector.set_path", "vector.import_svg",

            "media.list", "media.import", "media.replace", "media.remove", "media.info",
            "media.create_proxy", "media.import_3d_model", "media.detect_faces", "media.track_motion", "media.track_object",

            "ai.list_models", "ai.captions_generate", "ai.subtitles_export", "ai.cutout_apply", "ai.matte_refine",
            "ai.object_remove", "ai.depth_map", "ai.noise_reduce", "ai.sound_split", "ai.beat_detect",

            "audio.set_volume", "audio.set_fade", "audio.add_effect",
            "preview.render_frame", "preview.color_scopes",
            "export.list_presets", "export.video", "export.image", "export.status",

            "tool.list", "tool.describe", "tool.run", "tool.validate",
            "tool.install", "tool.uninstall", "tool.get_policy", "tool.update_policy",

            "vfx.list_presets", "vfx.create_system", "vfx.get_system", "vfx.update_emitter",
            "vfx.add_force", "vfx.remove_force", "vfx.add_collider", "vfx.remove_collider",
            "vfx.step_preview", "vfx.bake_cache",
        )

        private val CanonicalCommandSet: Set<String> = CanonicalCommands.toSet()

        private val ReadOnlyCommands: Set<String> = setOf(
            "app.status", "app.capabilities", "app.list_commands", "app.describe_command",
            "job.status", "job.list",
            "project.list", "project.info", "project.export_xml",
            "layer.list", "layer.get",
            "timeline.get_playhead",
            "keyframe.list", "keyframe.copy_easing", "expression.validate",
            "effect.list_catalog", "effect.describe", "effect.list_layer", "effect.list_favorites",
            "text.list_fonts", "shape.list_catalog", "vector.get_path",
            "media.list", "media.info", "media.detect_faces",
            "ai.list_models", "ai.subtitles_export", "ai.beat_detect",
            "preview.render_frame", "preview.color_scopes", "export.list_presets", "export.status",
            "tool.list", "tool.describe", "tool.validate", "tool.get_policy",
            "vfx.list_presets", "vfx.get_system", "vfx.step_preview",
        )

        val LegacyAliases: Map<String, String> = mapOf(
            "app_status" to "app.status",
            "list_projects" to "project.list",
            "open_project" to "project.open",
            "create_project" to "project.create",
            "get_project_info" to "project.info",
            "list_layers" to "layer.list",
            "add_layer" to "layer.add",
            "update_layer" to "layer.update",
            "delete_layer" to "layer.delete",
            "set_keyframe" to "keyframe.set",
            "add_effect" to "effect.add",
            "remove_effect" to "effect.remove",
            "apply_expression" to "expression.apply",
            "set_playhead" to "timeline.set_playhead",
            "undo" to "timeline.undo",
            "redo" to "timeline.redo",
            "export_preview" to "preview.render_frame",
            "run_tool" to "tool.run",
            "batch_commands" to "app.batch",
        )
    }
}
