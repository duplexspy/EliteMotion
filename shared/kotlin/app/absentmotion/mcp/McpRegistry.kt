package app.absentmotion.mcp

import org.json.JSONArray
import org.json.JSONObject

enum class McpCommandGroup(val code: String, val title: String) {
    A("A", "App, Capabilities, Jobs & Transactions"),
    B("B", "Projects & Scene Settings"),
    C("C", "Layers & Hierarchy"),
    D("D", "Timeline, Playback & Bookmarks"),
    E("E", "Keyframes, Easing & Expressions"),
    F("F", "Effects & Presets"),
    G("G", "Text, Shapes & Vector Paths"),
    H("H", "Media, Proxies, 3D Models & Tracking"),
    I("I", "AI Features"),
    J("J", "Audio, Preview & Export"),
    K("K", "Custom Tools Runtime"),
    L("L", "3D Particle, Physics & VFX Engine"),
}

data class McpCommandDef(
    val name: String,
    val group: McpCommandGroup,
    val description: String,
    val inputSchema: JSONObject,
    val readOnly: Boolean = false,
    val destructive: Boolean = false,
    val async: Boolean = false,
    val requiredPermission: String? = null,
    val aliases: List<String> = emptyList(),
) {
    fun toToolDef(): McpToolDef = McpToolDef(
        name = name,
        description = description,
        inputSchema = inputSchema,
        readOnly = readOnly,
        destructive = destructive,
        idempotent = readOnly,
        openWorld = false,
    )

    fun toMetadataJson(): JSONObject {
        val aliasArray = JSONArray()
        for (alias in aliases) {
            aliasArray.put(alias)
        }
        return JSONObject()
            .put("name", name)
            .put("group", group.code)
            .put("group_title", group.title)
            .put("description", description)
            .put("read_only", readOnly)
            .put("destructive", destructive)
            .put("async", async)
            .put("required_permission", requiredPermission ?: JSONObject.NULL)
            .put("aliases", aliasArray)
            .put("input_schema", inputSchema)
    }
}

data class McpDispatchContext(
    val jobManager: McpJobManager? = null,
    val transactionManager: McpTransactionManager? = null,
    val capabilityProvider: CapabilityProvider? = null,
    val allowRemoteEdits: Boolean = true,
    val grantedPermissions: Set<String>? = null,
    val metadata: Map<String, String> = emptyMap(),
)

fun interface UniversalCommandExecutor {
    fun execute(command: String, args: JSONObject, context: McpDispatchContext): McpEnvelope
}

class McpRegistry(
    private val defaultExecutor: UniversalCommandExecutor? = null,
) {
    private val commandMap = LinkedHashMap<String, McpCommandDef>()
    private val aliasMap = HashMap<String, String>()
    private val boundExecutors = HashMap<String, UniversalCommandExecutor>()

    init {
        for (def in buildCanonicalCommands()) {
            register(def)
        }
    }

    fun register(def: McpCommandDef) {
        commandMap[def.name] = def
        for (alias in def.aliases) {
            aliasMap[alias] = def.name
        }
    }

    fun bindExecutor(commandName: String, executor: UniversalCommandExecutor) {
        val canonical = resolveName(commandName) ?: commandName
        boundExecutors[canonical] = executor
    }

    fun size(): Int = commandMap.size

    fun resolveName(name: String): String? =
        when {
            commandMap.containsKey(name) -> name
            aliasMap.containsKey(name) -> aliasMap[name]
            else -> null
        }

    fun describe(name: String): McpCommandDef? {
        val canonical = resolveName(name) ?: return null
        return commandMap[canonical]
    }

    fun listCommands(
        group: McpCommandGroup? = null,
        readOnlyOnly: Boolean = false,
        includeAsyncOnly: Boolean = false,
    ): List<McpCommandDef> = commandMap.values.filter { def ->
        (group == null || def.group == group) &&
            (!readOnlyOnly || def.readOnly) &&
            (!includeAsyncOnly || def.async)
    }

    fun countsByGroup(): Map<McpCommandGroup, Int> {
        val counts = LinkedHashMap<McpCommandGroup, Int>()
        for (group in McpCommandGroup.entries) {
            counts[group] = 0
        }
        for (def in commandMap.values) {
            counts[def.group] = (counts[def.group] ?: 0) + 1
        }
        return counts
    }

    fun toMcpToolDefs(
        group: McpCommandGroup? = null,
        readOnlyOnly: Boolean = false,
    ): List<McpToolDef> = listCommands(group, readOnlyOnly).map { it.toToolDef() }

    fun toMcpToolsJson(
        group: McpCommandGroup? = null,
        readOnlyOnly: Boolean = false,
    ): JSONArray {
        val arr = JSONArray()
        for (def in listCommands(group, readOnlyOnly)) {
            arr.put(def.toToolDef().toMcpJson())
        }
        return arr
    }

    fun toOpenAiToolsJson(
        group: McpCommandGroup? = null,
        readOnlyOnly: Boolean = false,
    ): JSONArray {
        val arr = JSONArray()
        for (def in listCommands(group, readOnlyOnly)) {
            arr.put(def.toToolDef().toOpenAiFunctionJson())
        }
        return arr
    }

    fun toGeminiFunctionsJson(
        group: McpCommandGroup? = null,
        readOnlyOnly: Boolean = false,
    ): JSONArray {
        val arr = JSONArray()
        for (def in listCommands(group, readOnlyOnly)) {
            arr.put(def.toToolDef().toGeminiFunctionJson())
        }
        return arr
    }

    fun dispatch(
        rawCommand: String,
        args: JSONObject = JSONObject(),
        context: McpDispatchContext = McpDispatchContext(),
    ): McpEnvelope {
        val started = System.currentTimeMillis()
        val canonical = resolveName(rawCommand)
            ?: return McpEnvelope.error(
                command = rawCommand,
                errorCode = McpErrorCode.UNKNOWN_COMMAND,
                error = "Unknown command '$rawCommand'",
                durationMs = System.currentTimeMillis() - started,
            )

        val def = commandMap[canonical]
            ?: return McpEnvelope.error(
                command = rawCommand,
                errorCode = McpErrorCode.UNKNOWN_COMMAND,
                error = "Unknown command '$rawCommand'",
                durationMs = System.currentTimeMillis() - started,
            )

        if (!def.readOnly && !context.allowRemoteEdits) {
            return McpEnvelope.error(
                command = canonical,
                errorCode = McpErrorCode.DISABLED,
                error = "Mutating command '$canonical' is disabled because allowRemoteEdits is false",
                destructive = def.destructive,
                durationMs = System.currentTimeMillis() - started,
            )
        }

        val requiredPerm = def.requiredPermission
        val granted = context.grantedPermissions
        if (requiredPerm != null && granted != null && !granted.contains(requiredPerm) && !granted.contains("*")) {
            return McpEnvelope.error(
                command = canonical,
                errorCode = McpErrorCode.PERMISSION_DENIED,
                error = "Missing required permission '$requiredPerm' for command '$canonical'",
                destructive = def.destructive,
                durationMs = System.currentTimeMillis() - started,
            )
        }

        val validation = McpSchemaValidator.validateArgs(def.inputSchema, args)
        if (!validation.valid) {
            return McpEnvelope.error(
                command = canonical,
                errorCode = McpErrorCode.INVALID_PARAMS,
                error = validation.summaryMessage(),
                result = validation.toJson(),
                destructive = def.destructive,
                durationMs = System.currentTimeMillis() - started,
            )
        }

        val txId = args.optString("transactionId", "").takeIf { it.isNotEmpty() }
            ?: args.optString("transaction_id", "").takeIf { it.isNotEmpty() }

        val executor = boundExecutors[canonical] ?: defaultExecutor
        val envelope = if (executor != null) {
            try {
                executor.execute(canonical, args, context)
            } catch (t: Throwable) {
                McpEnvelope.fromException(canonical, t, destructive = def.destructive)
            }
        } else {
            executeBuiltIn(canonical, args, context)
                ?: McpEnvelope.error(
                    command = canonical,
                    errorCode = McpErrorCode.CAPABILITY_UNAVAILABLE,
                    error = "No executor is bound for command '$canonical'",
                    destructive = def.destructive,
                )
        }

        if (txId != null && envelope.success && !def.readOnly && canonical != "tx.begin" && canonical != "tx.commit" && canonical != "tx.rollback") {
            context.transactionManager?.recordStep(txId, canonical, def.destructive)
        }

        val elapsed = (System.currentTimeMillis() - started).coerceAtLeast(0L)
        return envelope.copy(
            command = canonical,
            destructive = envelope.destructive || def.destructive,
            durationMs = if (envelope.durationMs > 0L) envelope.durationMs else elapsed,
            transactionId = envelope.transactionId ?: txId,
        )
    }

    private fun executeBuiltIn(
        command: String,
        args: JSONObject,
        context: McpDispatchContext,
    ): McpEnvelope? = when (command) {
        "app.capabilities" -> {
            val report = context.capabilityProvider?.report()
                ?: CapabilityReport.empty(
                    platform = "unconfigured",
                    missingDependencies = listOf("capability_provider"),
                )
            McpEnvelope.ok(command = command, result = report.toJson())
        }

        "app.list_commands" -> {
            val groupCode = args.optString("group", "").trim().uppercase()
            val group = if (groupCode.isEmpty()) null else McpCommandGroup.entries.firstOrNull { it.code == groupCode }
            val readOnlyOnly = args.optBoolean("readOnlyOnly", false) || args.optBoolean("read_only_only", false)
            val asyncOnly = args.optBoolean("asyncOnly", false) || args.optBoolean("async_only", false)
            val arr = JSONArray()
            for (def in listCommands(group, readOnlyOnly, asyncOnly)) {
                arr.put(def.toMetadataJson())
            }
            val countsJson = JSONObject()
            for ((g, count) in countsByGroup()) {
                countsJson.put(g.code, count)
            }
            McpEnvelope.ok(
                command = command,
                result = JSONObject()
                    .put("total", arr.length())
                    .put("counts_by_group", countsJson)
                    .put("commands", arr),
            )
        }

        "app.describe_command" -> {
            val target = args.optString("command", "")
            val def = describe(target)
                ?: return McpEnvelope.error(
                    command = command,
                    errorCode = McpErrorCode.NOT_FOUND,
                    error = "Command '$target' was not found",
                )
            McpEnvelope.ok(command = command, result = def.toMetadataJson())
        }

        "app.batch" -> {
            val txManager = context.transactionManager ?: McpTransactionManager()
            val stepsJson = args.optJSONArray("commands") ?: JSONArray()
            val stopOnError = args.optBoolean("stopOnError", true)
            val rollbackOnError = args.optBoolean("rollbackOnError", true)
            val steps = mutableListOf<McpBatchStep>()
            for (i in 0 until stepsJson.length()) {
                val item = stepsJson.optJSONObject(i) ?: continue
                val stepName = item.optString("command", "")
                val stepArgs = item.optJSONObject("args") ?: JSONObject()
                val stepDef = describe(stepName)
                steps.add(McpBatchStep(stepName, stepArgs, stepDef?.destructive ?: false))
            }
            txManager.executeBatch(steps, stopOnError, rollbackOnError) { step ->
                dispatch(step.command, step.args, context)
            }
        }

        "job.status" -> {
            val jm = context.jobManager
                ?: return McpEnvelope.error(command, McpErrorCode.CAPABILITY_UNAVAILABLE, "Job manager is not configured")
            val jobId = args.optString("jobId", args.optString("job_id", ""))
            val snapshot = jm.getStatus(jobId)
                ?: return McpEnvelope.error(command, McpErrorCode.NOT_FOUND, "Job '$jobId' was not found")
            McpEnvelope.ok(
                command = command,
                jobId = snapshot.jobId,
                status = when (snapshot.status) {
                    McpJobStatus.QUEUED -> McpCommandStatus.QUEUED
                    McpJobStatus.RUNNING -> McpCommandStatus.RUNNING
                    McpJobStatus.COMPLETED -> McpCommandStatus.COMPLETED
                    McpJobStatus.FAILED -> McpCommandStatus.FAILED
                    McpJobStatus.CANCELLED -> McpCommandStatus.CANCELLED
                },
                result = snapshot.toJson(),
                outputPath = snapshot.outputPath,
            )
        }

        "job.list" -> {
            val jm = context.jobManager
                ?: return McpEnvelope.error(command, McpErrorCode.CAPABILITY_UNAVAILABLE, "Job manager is not configured")
            val includeFinished = args.optBoolean("includeFinished", true)
            val limit = args.optInt("limit", 100)
            val jobs = jm.listJobsJson(includeFinished, limit)
            McpEnvelope.ok(
                command = command,
                result = JSONObject().put("total", jobs.length()).put("jobs", jobs),
            )
        }

        "job.cancel" -> {
            val jm = context.jobManager
                ?: return McpEnvelope.error(command, McpErrorCode.CAPABILITY_UNAVAILABLE, "Job manager is not configured")
            val jobId = args.optString("jobId", args.optString("job_id", ""))
            val snapshot = jm.cancel(jobId)
                ?: return McpEnvelope.error(command, McpErrorCode.NOT_FOUND, "Job '$jobId' was not found")
            McpEnvelope.ok(
                command = command,
                jobId = snapshot.jobId,
                status = if (snapshot.status == McpJobStatus.CANCELLED) McpCommandStatus.CANCELLED else McpCommandStatus.RUNNING,
                result = snapshot.toJson(),
            )
        }

        "tx.begin" -> {
            val tx = context.transactionManager
                ?: return McpEnvelope.error(command, McpErrorCode.CAPABILITY_UNAVAILABLE, "Transaction manager is not configured")
            val record = tx.begin(args.optString("label", "transaction"))
            McpEnvelope.ok(command = command, result = record.toJson(), transactionId = record.transactionId)
        }

        "tx.commit" -> {
            val tx = context.transactionManager
                ?: return McpEnvelope.error(command, McpErrorCode.CAPABILITY_UNAVAILABLE, "Transaction manager is not configured")
            val txId = args.optString("transactionId", args.optString("transaction_id", ""))
            tx.commit(txId)
        }

        "tx.rollback" -> {
            val tx = context.transactionManager
                ?: return McpEnvelope.error(command, McpErrorCode.CAPABILITY_UNAVAILABLE, "Transaction manager is not configured")
            val txId = args.optString("transactionId", args.optString("transaction_id", ""))
            tx.rollback(txId)
        }

        else -> null
    }

    companion object {
        private fun schema(
            properties: Map<String, JSONObject> = emptyMap(),
            required: List<String> = emptyList(),
            additionalProperties: Boolean = true,
        ): JSONObject {
            val propsObj = JSONObject()
            for ((k, v) in properties) {
                propsObj.put(k, v)
            }
            val obj = JSONObject()
                .put("type", "object")
                .put("properties", propsObj)
                .put("additionalProperties", additionalProperties)
            if (required.isNotEmpty()) {
                val reqArr = JSONArray()
                for (r in required) {
                    reqArr.put(r)
                }
                obj.put("required", reqArr)
            }
            return obj
        }

        private fun str(description: String, minLength: Int? = null, maxLength: Int? = null): JSONObject =
            JSONObject().put("type", "string").put("description", description).apply {
                if (minLength != null) put("minLength", minLength)
                if (maxLength != null) put("maxLength", maxLength)
            }

        private fun enumStr(description: String, values: List<String>): JSONObject =
            JSONObject().put("type", "string").put("description", description).put("enum", JSONArray(values))

        private fun num(description: String, min: Double? = null, max: Double? = null): JSONObject =
            JSONObject().put("type", "number").put("description", description).apply {
                if (min != null) put("minimum", min)
                if (max != null) put("maximum", max)
            }

        private fun intProp(description: String, min: Int? = null, max: Int? = null): JSONObject =
            JSONObject().put("type", "integer").put("description", description).apply {
                if (min != null) put("minimum", min)
                if (max != null) put("maximum", max)
            }

        private fun bool(description: String): JSONObject =
            JSONObject().put("type", "boolean").put("description", description)

        private fun arr(description: String, itemSchema: JSONObject? = null): JSONObject =
            JSONObject().put("type", "array").put("description", description).apply {
                if (itemSchema != null) put("items", itemSchema)
            }

        private fun obj(description: String): JSONObject =
            JSONObject().put("type", "object").put("description", description)

        private fun cmd(
            name: String,
            group: McpCommandGroup,
            description: String,
            schema: JSONObject = schema(),
            readOnly: Boolean = false,
            destructive: Boolean = false,
            async: Boolean = false,
            permission: String? = null,
            aliases: List<String> = emptyList(),
        ): McpCommandDef = McpCommandDef(
            name = name,
            group = group,
            description = description,
            inputSchema = schema,
            readOnly = readOnly,
            destructive = destructive,
            async = async,
            requiredPermission = permission ?: if (readOnly) null else "write",
            aliases = aliases,
        )

        fun buildCanonicalCommands(): List<McpCommandDef> = listOf(
            cmd("app.status", McpCommandGroup.A, "App version, active project, playhead, server config.", schema(), readOnly = true, aliases = listOf("app_status")),
            cmd("app.capabilities", McpCommandGroup.A, "Honest runtime capability report and limitations.", schema(), readOnly = true),
            cmd("app.list_commands", McpCommandGroup.A, "List registered commands filtered by group or capability.", schema(mapOf("group" to enumStr("Command group A-L", McpCommandGroup.entries.map { it.code }), "readOnlyOnly" to bool("Filter to read-only commands"), "asyncOnly" to bool("Filter to async commands"))), readOnly = true),
            cmd("app.describe_command", McpCommandGroup.A, "Return full JSON Schema and metadata for one command.", schema(mapOf("command" to str("Canonical command name or alias", minLength = 1)), required = listOf("command")), readOnly = true),
            cmd("app.batch", McpCommandGroup.A, "Execute ordered batch of commands with optional stopOnError and rollback.", schema(mapOf("commands" to arr("Ordered list of {command, args} steps", schema(mapOf("command" to str("Command name", minLength = 1), "args" to obj("Command arguments")), required = listOf("command"))), "stopOnError" to bool("Stop on first error"), "rollbackOnError" to bool("Rollback reversible state on error")), required = listOf("commands")), aliases = listOf("batch_commands")),
            cmd("job.status", McpCommandGroup.A, "Query status, progress, stage, and result of an async job.", schema(mapOf("jobId" to str("Job identifier", minLength = 1)), required = listOf("jobId")), readOnly = true),
            cmd("job.list", McpCommandGroup.A, "List recent and active background jobs.", schema(mapOf("includeFinished" to bool("Include completed/failed/cancelled jobs"), "limit" to intProp("Maximum jobs to return", 1, 500))), readOnly = true),
            cmd("job.cancel", McpCommandGroup.A, "Request cooperative cancellation of a background job.", schema(mapOf("jobId" to str("Job identifier", minLength = 1)), required = listOf("jobId"))),
            cmd("tx.begin", McpCommandGroup.A, "Start a rollback-capable edit transaction.", schema(mapOf("label" to str("Optional transaction label")))),
            cmd("tx.commit", McpCommandGroup.A, "Commit an active transaction.", schema(mapOf("transactionId" to str("Transaction ID", minLength = 1)), required = listOf("transactionId"))),
            cmd("tx.rollback", McpCommandGroup.A, "Revert state to transaction snapshot.", schema(mapOf("transactionId" to str("Transaction ID", minLength = 1)), required = listOf("transactionId"))),

            cmd("project.list", McpCommandGroup.B, "List stored projects.", schema(), readOnly = true, aliases = listOf("list_projects")),
            cmd("project.open", McpCommandGroup.B, "Open a project as the active target.", schema(mapOf("projectId" to str("Project ID", minLength = 1)), required = listOf("projectId")), aliases = listOf("open_project")),
            cmd("project.create", McpCommandGroup.B, "Create a new project.", schema(mapOf("title" to str("Project title", minLength = 1), "width" to intProp("Canvas width", 16, 8192), "height" to intProp("Canvas height", 16, 8192), "fps" to num("Frame rate", 1.0, 240.0), "durationMs" to intProp("Duration in milliseconds", 100), "background" to str("Background color hex")), required = listOf("title")), aliases = listOf("create_project")),
            cmd("project.duplicate", McpCommandGroup.B, "Duplicate an existing project.", schema(mapOf("projectId" to str("Source project ID", minLength = 1), "title" to str("Optional new title")), required = listOf("projectId"))),
            cmd("project.delete", McpCommandGroup.B, "Delete a project permanently.", schema(mapOf("projectId" to str("Project ID", minLength = 1)), required = listOf("projectId")), destructive = true),
            cmd("project.info", McpCommandGroup.B, "Return scene metadata, layer count, bookmarks, undo/redo counts.", schema(mapOf("projectId" to str("Optional project ID"))), readOnly = true, aliases = listOf("get_project_info")),
            cmd("project.update_settings", McpCommandGroup.B, "Update project resolution, fps, duration, background, or depthOrder.", schema(mapOf("width" to intProp("Width", 16, 8192), "height" to intProp("Height", 16, 8192), "fps" to num("Frame rate", 1.0, 240.0), "durationMs" to intProp("Duration in ms", 100), "background" to str("Background color"), "depthOrder" to str("Depth ordering mode")))),
            cmd("project.save", McpCommandGroup.B, "Persist current project XML to disk.", schema(mapOf("path" to str("Optional target path")))),
            cmd("project.export_xml", McpCommandGroup.B, "Export current scene as XML string.", schema(), readOnly = true),
            cmd("project.import_xml", McpCommandGroup.B, "Import and validate a scene XML string.", schema(mapOf("xml" to str("Scene XML content", minLength = 1)), required = listOf("xml"))),

            cmd("layer.list", McpCommandGroup.C, "List layers ordered bottom-to-top.", schema(), readOnly = true, aliases = listOf("list_layers")),
            cmd("layer.get", McpCommandGroup.C, "Return layer transform, properties, keyframes, effects, and expressions.", schema(mapOf("layerId" to str("Layer ID", minLength = 1)), required = listOf("layerId")), readOnly = true),
            cmd("layer.add", McpCommandGroup.C, "Add a new layer to the active scene.", schema(mapOf("type" to enumStr("Layer type", listOf("text", "shape", "image", "video", "audio", "null", "group", "vfx_particles")), "name" to str("Layer name"), "startMs" to intProp("Start time ms", 0), "endMs" to intProp("End time ms", 0), "parentId" to str("Optional parent layer ID"), "properties" to obj("Initial layer properties")), required = listOf("type")), aliases = listOf("add_layer")),
            cmd("layer.update", McpCommandGroup.C, "Update layer name, bounds, transform, opacity, blend, hidden, parent, or order.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "name" to str("New name"), "x" to num("X position"), "y" to num("Y position"), "scaleX" to num("Scale X"), "scaleY" to num("Scale Y"), "rotation" to num("Rotation degrees"), "opacity" to num("Opacity 0..1", 0.0, 1.0), "hidden" to bool("Hidden flag"), "blendMode" to str("Blend mode"), "parentId" to str("Parent layer ID")), required = listOf("layerId")), aliases = listOf("update_layer")),
            cmd("layer.delete", McpCommandGroup.C, "Delete a layer from the active scene.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "unparentChildren" to bool("Keep children unparented")), required = listOf("layerId")), destructive = true, aliases = listOf("delete_layer")),
            cmd("layer.duplicate", McpCommandGroup.C, "Duplicate a layer above the original.", schema(mapOf("layerId" to str("Layer ID", minLength = 1)), required = listOf("layerId"))),
            cmd("layer.reorder", McpCommandGroup.C, "Move a layer to a target z-index.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "index" to intProp("Target z-index", 0)), required = listOf("layerId", "index"))),
            cmd("layer.group", McpCommandGroup.C, "Nest selected layers into an embedScene group.", schema(mapOf("layerIds" to arr("Layer IDs to group", str("Layer ID")), "name" to str("Group name")), required = listOf("layerIds"))),
            cmd("layer.ungroup", McpCommandGroup.C, "Flatten a group layer back into the parent scene.", schema(mapOf("layerId" to str("Group layer ID", minLength = 1)), required = listOf("layerId"))),
            cmd("layer.set_parent", McpCommandGroup.C, "Set or clear a layer's parent ID.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "parentId" to str("Parent layer ID or empty to clear")), required = listOf("layerId"))),
            cmd("layer.set_mask", McpCommandGroup.C, "Configure layer matte or mask relationship.", schema(mapOf("layerId" to str("Target layer ID", minLength = 1), "maskLayerId" to str("Mask layer ID"), "mode" to enumStr("Mask mode", listOf("alpha", "alpha_inverted", "luma", "luma_inverted", "none"))), required = listOf("layerId"))),
            cmd("layer.set_blend_mode", McpCommandGroup.C, "Set layer compositing blend mode.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "blendMode" to str("Blend mode name", minLength = 1)), required = listOf("layerId", "blendMode"))),

            cmd("timeline.set_playhead", McpCommandGroup.D, "Seek playhead to timeMs.", schema(mapOf("timeMs" to intProp("Playhead timestamp in ms", 0)), required = listOf("timeMs")), aliases = listOf("set_playhead")),
            cmd("timeline.get_playhead", McpCommandGroup.D, "Read current playhead timestamp and frame index.", schema(), readOnly = true),
            cmd("timeline.split_layer", McpCommandGroup.D, "Split a layer at timeMs.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "timeMs" to intProp("Split time ms", 0)), required = listOf("layerId", "timeMs"))),
            cmd("timeline.trim_layer", McpCommandGroup.D, "Trim layer startMs and/or endMs.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "startMs" to intProp("New start ms", 0), "endMs" to intProp("New end ms", 0)), required = listOf("layerId"))),
            cmd("timeline.shift_layer", McpCommandGroup.D, "Shift layer timing by deltaMs.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "deltaMs" to intProp("Delta offset in ms")), required = listOf("layerId", "deltaMs"))),
            cmd("timeline.set_speed_curve", McpCommandGroup.D, "Apply SpeedCurve control points to a layer.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "points" to arr("Curve points", schema(mapOf("t" to num("Normalized time", 0.0, 1.0), "speed" to num("Speed multiplier", 0.0)), required = listOf("t", "speed")))), required = listOf("layerId", "points"))),
            cmd("timeline.add_bookmark", McpCommandGroup.D, "Add a timeline or beat marker.", schema(mapOf("timeMs" to intProp("Marker timestamp in ms", 0), "label" to str("Optional marker label")), required = listOf("timeMs"))),
            cmd("timeline.remove_bookmark", McpCommandGroup.D, "Remove a timeline marker at timestamp.", schema(mapOf("timeMs" to intProp("Marker timestamp in ms", 0)), required = listOf("timeMs")), destructive = true),
            cmd("timeline.undo", McpCommandGroup.D, "Undo the last project edit.", schema(), aliases = listOf("undo")),
            cmd("timeline.redo", McpCommandGroup.D, "Redo the last undone edit.", schema(), aliases = listOf("redo")),

            cmd("keyframe.list", McpCommandGroup.E, "List keyframes for a layer property.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "property" to str("Property path", minLength = 1)), required = listOf("layerId", "property")), readOnly = true),
            cmd("keyframe.set", McpCommandGroup.E, "Set or update a keyframe with value and optional easing.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "property" to str("Property path", minLength = 1), "timeMs" to intProp("Timestamp in ms", 0), "value" to str("Serialized value"), "easing" to str("Easing definition")), required = listOf("layerId", "property", "timeMs")), aliases = listOf("set_keyframe")),
            cmd("keyframe.delete", McpCommandGroup.E, "Delete a single keyframe at timeMs.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "property" to str("Property path", minLength = 1), "timeMs" to intProp("Timestamp in ms", 0)), required = listOf("layerId", "property", "timeMs")), destructive = true),
            cmd("keyframe.clear_property", McpCommandGroup.E, "Remove all keyframes on a layer property.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "property" to str("Property path", minLength = 1)), required = listOf("layerId", "property")), destructive = true),
            cmd("keyframe.set_easing", McpCommandGroup.E, "Update easing curve between keyframes.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "property" to str("Property path", minLength = 1), "timeMs" to intProp("Timestamp in ms", 0), "easing" to str("Easing curve specification", minLength = 1)), required = listOf("layerId", "property", "timeMs", "easing"))),
            cmd("keyframe.shift_range", McpCommandGroup.E, "Offset keyframes within a time range.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "property" to str("Property path", minLength = 1), "fromMs" to intProp("Range start ms", 0), "toMs" to intProp("Range end ms", 0), "deltaMs" to intProp("Offset in ms")), required = listOf("layerId", "property", "fromMs", "toMs", "deltaMs"))),
            cmd("keyframe.copy_easing", McpCommandGroup.E, "Copy easing definition from a keyframe.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "property" to str("Property path", minLength = 1), "timeMs" to intProp("Timestamp in ms", 0)), required = listOf("layerId", "property", "timeMs")), readOnly = true),
            cmd("expression.apply", McpCommandGroup.E, "Attach or replace a property expression.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "property" to str("Property path", minLength = 1), "expression" to str("Expression string", minLength = 1)), required = listOf("layerId", "property", "expression")), aliases = listOf("apply_expression")),
            cmd("expression.remove", McpCommandGroup.E, "Remove a property expression.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "property" to str("Property path", minLength = 1)), required = listOf("layerId", "property")), destructive = true),
            cmd("expression.validate", McpCommandGroup.E, "Syntax and safety check an expression string.", schema(mapOf("expression" to str("Expression string", minLength = 1)), required = listOf("expression")), readOnly = true),

            cmd("effect.list_catalog", McpCommandGroup.F, "Search and filter built-in effects by query or category.", schema(mapOf("query" to str("Search query"), "category" to str("Category filter"), "limit" to intProp("Max results", 1, 1000))), readOnly = true),
            cmd("effect.describe", McpCommandGroup.F, "Return parameter schema, defaults, and ranges for an effect.", schema(mapOf("effectId" to str("Effect ID", minLength = 1)), required = listOf("effectId")), readOnly = true),
            cmd("effect.list_layer", McpCommandGroup.F, "List effects attached to a layer.", schema(mapOf("layerId" to str("Layer ID", minLength = 1)), required = listOf("layerId")), readOnly = true),
            cmd("effect.add", McpCommandGroup.F, "Attach an effect to a layer with optional initial params.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "effectId" to str("Effect ID", minLength = 1), "params" to obj("Initial parameter map")), required = listOf("layerId", "effectId")), aliases = listOf("add_effect")),
            cmd("effect.update", McpCommandGroup.F, "Update effect parameter values or hidden flag.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "index" to intProp("Effect stack index", 0), "params" to obj("Updated parameter map"), "hidden" to bool("Hidden flag")), required = listOf("layerId", "index"))),
            cmd("effect.remove", McpCommandGroup.F, "Remove an effect from a layer by index.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "index" to intProp("Effect stack index", 0)), required = listOf("layerId", "index")), destructive = true, aliases = listOf("remove_effect")),
            cmd("effect.reorder", McpCommandGroup.F, "Move an effect within the layer stack.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "fromIndex" to intProp("Current index", 0), "toIndex" to intProp("Target index", 0)), required = listOf("layerId", "fromIndex", "toIndex"))),
            cmd("effect.toggle", McpCommandGroup.F, "Enable or disable an effect on a layer.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "index" to intProp("Effect stack index", 0), "enabled" to bool("Enabled state")), required = listOf("layerId", "index", "enabled"))),
            cmd("effect.list_favorites", McpCommandGroup.F, "List favorite effects and presets.", schema(), readOnly = true),
            cmd("effect.toggle_favorite", McpCommandGroup.F, "Add or remove an effect from favorites.", schema(mapOf("effectId" to str("Effect ID", minLength = 1)), required = listOf("effectId"))),

            cmd("text.set_content", McpCommandGroup.G, "Update text string on a text layer.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "text" to str("Text content")), required = listOf("layerId", "text"))),
            cmd("text.set_style", McpCommandGroup.G, "Update font family, size, color, alignment, spacing, and stroke.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "fontFamily" to str("Font family"), "fontSize" to num("Font size", 1.0, 2000.0), "color" to str("Color hex"), "alignment" to enumStr("Text alignment", listOf("left", "center", "right", "justify")), "lineSpacing" to num("Line spacing"), "letterSpacing" to num("Letter spacing")), required = listOf("layerId"))),
            cmd("text.list_fonts", McpCommandGroup.G, "List available font families.", schema(), readOnly = true),
            cmd("shape.list_catalog", McpCommandGroup.G, "List built-in shapes from ShapeCatalog.", schema(), readOnly = true),
            cmd("shape.create", McpCommandGroup.G, "Add a shape layer with dimensions, fill, and stroke.", schema(mapOf("shapeType" to str("Shape type ID", minLength = 1), "width" to num("Shape width", 1.0), "height" to num("Shape height", 1.0), "fill" to str("Fill color hex"), "stroke" to str("Stroke color hex")), required = listOf("shapeType"))),
            cmd("shape.set_fill", McpCommandGroup.G, "Update solid or gradient fill on a shape layer.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "color" to str("Fill color hex"), "gradient" to obj("Optional gradient definition")), required = listOf("layerId"))),
            cmd("shape.set_stroke", McpCommandGroup.G, "Update stroke color, width, cap, join, and dashes.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "color" to str("Stroke color hex"), "width" to num("Stroke width", 0.0), "cap" to enumStr("Line cap", listOf("butt", "round", "square")), "join" to enumStr("Line join", listOf("miter", "round", "bevel"))), required = listOf("layerId"))),
            cmd("vector.get_path", McpCommandGroup.G, "Inspect vector path points and curves.", schema(mapOf("layerId" to str("Layer ID", minLength = 1)), required = listOf("layerId")), readOnly = true),
            cmd("vector.set_path", McpCommandGroup.G, "Replace vector path geometry on a layer.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "pathData" to str("SVG path data", minLength = 1)), required = listOf("layerId", "pathData"))),
            cmd("vector.import_svg", McpCommandGroup.G, "Import an SVG string as vector layer(s).", schema(mapOf("svg" to str("SVG markup", minLength = 1), "name" to str("Optional layer name")), required = listOf("svg"))),

            cmd("media.list", McpCommandGroup.H, "List project media declarations and missing flags.", schema(), readOnly = true),
            cmd("media.import", McpCommandGroup.H, "Import image, video, or audio file by path.", schema(mapOf("path" to str("File path", minLength = 1), "addToTimeline" to bool("Add imported media as layer")), required = listOf("path")), permission = "storage"),
            cmd("media.replace", McpCommandGroup.H, "Replace media reference while keeping edits and effects.", schema(mapOf("mediaId" to str("Media ID", minLength = 1), "path" to str("Replacement file path", minLength = 1)), required = listOf("mediaId", "path")), permission = "storage"),
            cmd("media.remove", McpCommandGroup.H, "Remove an unused media declaration.", schema(mapOf("mediaId" to str("Media ID", minLength = 1)), required = listOf("mediaId")), destructive = true),
            cmd("media.info", McpCommandGroup.H, "Return resolution, duration, fps, and codec metadata.", schema(mapOf("mediaId" to str("Media ID", minLength = 1)), required = listOf("mediaId")), readOnly = true),
            cmd("media.create_proxy", McpCommandGroup.H, "Generate a lightweight playback proxy asynchronously.", schema(mapOf("mediaId" to str("Media ID", minLength = 1), "maxSide" to intProp("Proxy max dimension", 128, 1920)), required = listOf("mediaId")), async = true, permission = "storage"),
            cmd("media.import_3d_model", McpCommandGroup.H, "Import OBJ or GLTF 3D mesh metadata.", schema(mapOf("path" to str("3D model file path", minLength = 1), "format" to enumStr("Model format", listOf("obj", "gltf", "glb"))), required = listOf("path")), permission = "storage"),
            cmd("media.detect_faces", McpCommandGroup.H, "Detect faces in media or frame.", schema(mapOf("layerId" to str("Layer ID"), "mediaId" to str("Media ID"), "timeMs" to intProp("Sample timestamp ms", 0))), readOnly = true, async = true),
            cmd("media.track_motion", McpCommandGroup.H, "Run motion tracking job on a layer region.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "startMs" to intProp("Start ms", 0), "endMs" to intProp("End ms", 0), "roi" to obj("Tracking region of interest")), required = listOf("layerId")), async = true, permission = "ai"),
            cmd("media.track_object", McpCommandGroup.H, "Run object tracking job on a layer.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "startMs" to intProp("Start ms", 0), "endMs" to intProp("End ms", 0), "roi" to obj("Initial bounding box")), required = listOf("layerId")), async = true, permission = "ai"),

            cmd("ai.list_models", McpCommandGroup.I, "List bundled and downloaded AI models and availability status.", schema(), readOnly = true),
            cmd("ai.captions_generate", McpCommandGroup.I, "Transcribe speech to Word/Chunk captions.", schema(mapOf("layerId" to str("Audio or video layer ID", minLength = 1), "language" to str("Language code")), required = listOf("layerId")), async = true, permission = "ai"),
            cmd("ai.subtitles_export", McpCommandGroup.I, "Export captions as SRT or VTT.", schema(mapOf("format" to enumStr("Subtitle format", listOf("srt", "vtt")), "layerId" to str("Optional layer ID")), required = listOf("format")), readOnly = true),
            cmd("ai.cutout_apply", McpCommandGroup.I, "Apply AI subject cutout to a layer.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "quality" to enumStr("Quality preset", listOf("fast", "balanced", "best"))), required = listOf("layerId")), async = true, permission = "ai"),
            cmd("ai.matte_refine", McpCommandGroup.I, "Refine an existing cutout matte.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "feather" to num("Feather radius", 0.0, 50.0)), required = listOf("layerId")), async = true, permission = "ai"),
            cmd("ai.object_remove", McpCommandGroup.I, "Inpaint and remove a masked object from a layer.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "maskLayerId" to str("Optional mask layer ID"), "startMs" to intProp("Start ms", 0), "endMs" to intProp("End ms", 0)), required = listOf("layerId")), async = true, permission = "ai"),
            cmd("ai.depth_map", McpCommandGroup.I, "Estimate depth map for a frame or layer.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "timeMs" to intProp("Timestamp ms", 0)), required = listOf("layerId")), async = true, permission = "ai"),
            cmd("ai.noise_reduce", McpCommandGroup.I, "Reduce audio noise on a layer.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "strength" to num("Noise reduction strength", 0.0, 1.0)), required = listOf("layerId")), async = true, permission = "ai"),
            cmd("ai.sound_split", McpCommandGroup.I, "Separate audio into stems.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "stems" to arr("Requested stems", str("Stem name"))), required = listOf("layerId")), async = true, permission = "ai"),
            cmd("ai.beat_detect", McpCommandGroup.I, "Detect beat timestamps in audio.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "sensitivity" to num("Detection sensitivity", 0.0, 1.0)), required = listOf("layerId")), readOnly = true, async = true),

            cmd("audio.set_volume", McpCommandGroup.J, "Set audio layer gain and mute state.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "volume" to num("Linear volume gain", 0.0, 4.0), "muted" to bool("Mute flag")), required = listOf("layerId"))),
            cmd("audio.set_fade", McpCommandGroup.J, "Set audio fade-in and fade-out durations.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "fadeInMs" to intProp("Fade-in ms", 0), "fadeOutMs" to intProp("Fade-out ms", 0)), required = listOf("layerId"))),
            cmd("audio.add_effect", McpCommandGroup.J, "Attach an audio DSP effect.", schema(mapOf("layerId" to str("Layer ID", minLength = 1), "effectType" to enumStr("Audio effect", listOf("eq", "compressor", "reverb", "delay", "limiter")), "params" to obj("Effect parameters")), required = listOf("layerId", "effectType"))),
            cmd("preview.render_frame", McpCommandGroup.J, "Render frame as base64 image with honest placeholder flag.", schema(mapOf("timeMs" to intProp("Timestamp in ms", 0), "maxSide" to intProp("Max dimension", 64, 1920), "format" to enumStr("Image format", listOf("png", "jpeg", "webp")))), readOnly = true, aliases = listOf("export_preview")),
            cmd("preview.color_scopes", McpCommandGroup.J, "Return histogram and color scope summary if available.", schema(mapOf("timeMs" to intProp("Timestamp in ms", 0))), readOnly = true),
            cmd("export.list_presets", McpCommandGroup.J, "List available export codec, container, and resolution presets.", schema(), readOnly = true),
            cmd("export.video", McpCommandGroup.J, "Start an asynchronous video export job.", schema(mapOf("outputPath" to str("Output file path", minLength = 1), "presetId" to str("Export preset ID"), "width" to intProp("Width", 16, 8192), "height" to intProp("Height", 16, 8192), "fps" to num("FPS", 1.0, 240.0), "startMs" to intProp("Start ms", 0), "endMs" to intProp("End ms", 0)), required = listOf("outputPath")), async = true, permission = "export"),
            cmd("export.image", McpCommandGroup.J, "Export a still frame to PNG, JPEG, or WebP.", schema(mapOf("outputPath" to str("Output file path", minLength = 1), "timeMs" to intProp("Timestamp ms", 0), "format" to enumStr("Image format", listOf("png", "jpeg", "webp"))), required = listOf("outputPath")), async = true, permission = "export"),
            cmd("export.status", McpCommandGroup.J, "Poll export job status and output path.", schema(mapOf("jobId" to str("Export job ID", minLength = 1)), required = listOf("jobId")), readOnly = true),

            cmd("tool.list", McpCommandGroup.K, "List installed custom tools.", schema(), readOnly = true),
            cmd("tool.describe", McpCommandGroup.K, "Inspect custom tool manifest, permissions, runtime, and entry file.", schema(mapOf("toolId" to str("Tool ID", minLength = 1)), required = listOf("toolId")), readOnly = true),
            cmd("tool.run", McpCommandGroup.K, "Execute a tool respecting ToolPolicy.", schema(mapOf("toolId" to str("Tool ID", minLength = 1), "args" to obj("Tool arguments")), required = listOf("toolId")), async = true, permission = "tools.execute", aliases = listOf("run_tool")),
            cmd("tool.validate", McpCommandGroup.K, "Validate tool manifest and package structure.", schema(mapOf("path" to str("Tool package path"), "manifest" to obj("Manifest object"))), readOnly = true),
            cmd("tool.install", McpCommandGroup.K, "Install a custom tool package subject to ToolPolicy.", schema(mapOf("path" to str("Package path", minLength = 1)), required = listOf("path")), permission = "tools.install"),
            cmd("tool.uninstall", McpCommandGroup.K, "Remove an installed custom tool.", schema(mapOf("toolId" to str("Tool ID", minLength = 1)), required = listOf("toolId")), destructive = true, permission = "tools.install"),
            cmd("tool.get_policy", McpCommandGroup.K, "Inspect active ToolPolicy flags and resource limits.", schema(), readOnly = true),
            cmd("tool.update_policy", McpCommandGroup.K, "Update ToolPolicy settings.", schema(mapOf("allowExecution" to bool("Allow custom tool execution"), "maxRuntimeMs" to intProp("Max runtime ms", 100, 600000), "allowNetwork" to bool("Allow network access"))), permission = "policy.admin"),

            cmd("vfx.list_presets", McpCommandGroup.L, "List built-in 3D particle and fluid simulation presets.", schema(mapOf("category" to str("Optional preset category"))), readOnly = true),
            cmd("vfx.create_system", McpCommandGroup.L, "Create a new 3D particle system optionally from a preset.", schema(mapOf("name" to str("System name"), "presetId" to str("Preset ID"), "maxParticles" to intProp("Particle budget", 1, 2000000)))),
            cmd("vfx.get_system", McpCommandGroup.L, "Read full emitter, lifecycle, force, collider, and quality config.", schema(mapOf("systemId" to str("Particle system ID", minLength = 1)), required = listOf("systemId")), readOnly = true),
            cmd("vfx.update_emitter", McpCommandGroup.L, "Configure emitter shape, emission mode, rate, velocity, and spread.", schema(mapOf("systemId" to str("Particle system ID", minLength = 1), "shape" to str("Emitter shape"), "mode" to str("Emission mode"), "rate" to num("Emission rate", 0.0), "speed" to num("Initial speed", 0.0), "spread" to num("Spread angle degrees", 0.0, 180.0)), required = listOf("systemId"))),
            cmd("vfx.add_force", McpCommandGroup.L, "Add gravity, radial, vortex, drag, turbulence, or wind force field.", schema(mapOf("systemId" to str("Particle system ID", minLength = 1), "type" to enumStr("Force type", listOf("gravity", "radial", "vortex", "drag", "turbulence", "wind")), "strength" to num("Force strength"), "params" to obj("Additional force parameters")), required = listOf("systemId", "type"))),
            cmd("vfx.remove_force", McpCommandGroup.L, "Remove a force field by ID.", schema(mapOf("systemId" to str("Particle system ID", minLength = 1), "forceId" to str("Force ID", minLength = 1)), required = listOf("systemId", "forceId")), destructive = true),
            cmd("vfx.add_collider", McpCommandGroup.L, "Add a plane, sphere, box, or capsule collider.", schema(mapOf("systemId" to str("Particle system ID", minLength = 1), "type" to enumStr("Collider type", listOf("plane", "sphere", "box", "capsule")), "params" to obj("Collider geometry parameters")), required = listOf("systemId", "type"))),
            cmd("vfx.remove_collider", McpCommandGroup.L, "Remove a collider by ID.", schema(mapOf("systemId" to str("Particle system ID", minLength = 1), "colliderId" to str("Collider ID", minLength = 1)), required = listOf("systemId", "colliderId")), destructive = true),
            cmd("vfx.step_preview", McpCommandGroup.L, "Deterministically simulate to timeSec and return summary and sample particles.", schema(mapOf("systemId" to str("Particle system ID", minLength = 1), "timeSec" to num("Target simulation time in seconds", 0.0), "sampleCount" to intProp("Max sample particles returned", 0, 2000)), required = listOf("systemId", "timeSec")), readOnly = true),
            cmd("vfx.bake_cache", McpCommandGroup.L, "Bake frame range into ParticleCache with progress reporting.", schema(mapOf("systemId" to str("Particle system ID", minLength = 1), "startSec" to num("Start time sec", 0.0), "endSec" to num("End time sec", 0.0), "fps" to num("Cache FPS", 1.0, 240.0)), required = listOf("systemId", "startSec", "endSec")), async = true),
        )
    }
}
