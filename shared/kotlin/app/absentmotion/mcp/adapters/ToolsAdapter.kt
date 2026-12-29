package app.absentmotion.mcp.adapters

import app.absentmotion.tools.custom.InstalledTool
import app.absentmotion.tools.custom.JsOutcome
import app.absentmotion.tools.custom.ToolJsHost
import app.absentmotion.tools.custom.ToolKeys
import app.absentmotion.tools.custom.ToolPolicy
import app.absentmotion.tools.custom.ToolRuntime
import app.absentmotion.tools.custom.ToolStore
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class ToolsAdapter(private val ctx: EngineContext) {
    private val builtInTools = listOf(
        JSONObject().put("id", "compress_video").put("name", "Compress Video").put("category", "builtin").put("requiresAndroid", true),
        JSONObject().put("id", "trim_video").put("name", "Trim Video").put("category", "builtin").put("requiresAndroid", true),
        JSONObject().put("id", "extract_audio").put("name", "Extract Audio").put("category", "builtin").put("requiresAndroid", true),
        JSONObject().put("id", "video_to_gif").put("name", "Video to GIF").put("category", "builtin").put("requiresAndroid", true),
    )

    private fun resolveStore(): ToolStore? {
        val policy = ctx.toolPolicy()
        ctx.customToolsRoot()?.let { root ->
            return ToolStore(root, Int.MAX_VALUE, ToolKeys, policy)
        }
        ctx.androidContext?.let { androidCtx ->
            return runCatching { ToolStore(androidCtx, policy) }.getOrNull()
        }
        return null
    }

    fun execute(command: String, args: JSONObject): AdapterResult = when (command) {
        "tool.list" -> listTools(command)
        "tool.describe" -> describeTool(command, args)
        "tool.run" -> runTool(command, args)
        "tool.validate" -> validateManifest(command, args)
        "tool.install" -> installTool(command, args)
        "tool.uninstall" -> uninstallTool(command, args)
        "tool.get_policy" -> getPolicy(command)
        "tool.update_policy" -> updatePolicy(command, args)
        else -> AdapterResult.fail(command, AdapterErrorCode.UNKNOWN_COMMAND, "Unhandled tool command: $command")
    }

    private fun listTools(command: String): AdapterResult {
        val policy = ctx.toolPolicy()
        val store = resolveStore()
        val customArr = JSONArray()
        val storeAvailable = store != null
        if (store != null) {
            store.list().forEach { customArr.put(toolSummaryJson(it, policy)) }
        }
        val builtInArr = JSONArray()
        builtInTools.forEach { builtInArr.put(JSONObject(it.toString())) }
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("storeAvailable", storeAvailable)
                .put("customTools", customArr)
                .put("builtInTools", builtInArr),
        )
    }

    private fun describeTool(command: String, args: JSONObject): AdapterResult {
        val toolId = args.optStringOrNull("toolId") ?: args.optStringOrNull("key") ?: args.optStringOrNull("id")
            ?: return AdapterResult.invalid(command, "toolId is required.")
        builtInTools.firstOrNull { it.optString("id") == toolId }?.let { builtIn ->
            return AdapterResult.ok(command, JSONObject(builtIn.toString()).put("usable", ctx.androidContext != null))
        }
        val store = resolveStore()
            ?: return AdapterResult.unavailable(command, "Custom ToolStore is not attached in this runtime.")
        val tool = findTool(store, toolId)
            ?: return AdapterResult.notFound(command, "Tool not found: $toolId")
        val policy = ctx.toolPolicy()
        return AdapterResult.ok(
            command,
            toolSummaryJson(tool, policy)
                .put("description", tool.manifest.description)
                .put("creator", tool.manifest.creator)
                .put("entry", tool.manifest.entry)
                .put("where", JSONArray(tool.manifest.where.toList()))
                .put("perms", JSONArray(tool.manifest.perms.map { it.id }))
                .put("approvedPerms", JSONArray(tool.approvedPerms.map { it.id }))
                .put("hosts", JSONArray(tool.manifest.hosts))
                .put("approvedHosts", JSONArray(tool.approvedHosts))
                .put("changed", tool.changed),
        )
    }

    private fun runTool(command: String, args: JSONObject): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits and tool execution are disabled by server policy.")
        }
        val toolId = args.optStringOrNull("toolId") ?: args.optStringOrNull("key") ?: args.optStringOrNull("id")
            ?: return AdapterResult.invalid(command, "toolId is required.")
        if (builtInTools.any { it.optString("id") == toolId }) {
            return AdapterResult.unavailable(
                command,
                "Built-in media tool '$toolId' requires an Android Context and media pipeline runner.",
            )
        }
        val store = resolveStore()
            ?: return AdapterResult.unavailable(command, "Custom ToolStore is not attached in this runtime.")
        val tool = findTool(store, toolId)
            ?: return AdapterResult.notFound(command, "Tool not found: $toolId")
        val policy = ctx.toolPolicy()
        if (!tool.usable(policy)) {
            return AdapterResult.forbidden(
                command,
                "Tool '${tool.key}' is not approved or usable under the active ToolPolicy (enabled=${tool.enabled}, revoked=${tool.revoked}, changed=${tool.changed}, signed=${tool.signed}).",
            )
        }
        val fn = args.optStringOrNull("function") ?: "run"
        val argsJson = args.optJSONArray("args")?.toString() ?: "[]"
        val runtime = ToolRuntime.resolveRuntime(tool.manifest)
        val logs = ArrayList<String>()
        val host = ToolJsHost(
            printed = { text ->
                if (logs.size < 64) logs.add(text)
            },
            answer = { _, _ ->
                "Ehost call disabled in MCP sandbox".toByteArray(Charsets.UTF_8)
            },
        )
        val outcome = runCatching {
            ToolRuntime.execute(
                tool = tool,
                function = fn,
                argsJson = argsJson,
                calls = emptyList(),
                host = host,
                policy = policy,
            )
        }.getOrElse { err ->
            return AdapterResult.unavailable(
                command,
                "Tool runtime '$runtime' is unavailable in this environment: ${err.message ?: err.javaClass.simpleName}",
            )
        }
        return when (outcome) {
            is JsOutcome.Done -> AdapterResult.ok(
                command,
                JSONObject()
                    .put("toolKey", tool.key)
                    .put("runtime", runtime)
                    .put("resultJson", outcome.json)
                    .put("logs", JSONArray(logs)),
            )
            is JsOutcome.Failed -> AdapterResult.fail(command, AdapterErrorCode.JOB_FAILED, outcome.message)
            is JsOutcome.Limit -> AdapterResult.fail(command, AdapterErrorCode.JOB_FAILED, outcome.message)
            JsOutcome.Stopped -> AdapterResult.fail(command, AdapterErrorCode.JOB_FAILED, "Tool execution stopped.")
        }
    }

    private fun validateManifest(command: String, args: JSONObject): AdapterResult {
        val manifest = args.optJSONObject("manifest")
            ?: return AdapterResult.invalid(command, "manifest object is required.")
        val errors = ArrayList<String>()
        val required = listOf("id", "name", "version", "creator")
        required.forEach { key ->
            if (!manifest.has(key) || manifest.isNull(key) || manifest.optString(key).isBlank()) {
                errors.add("Missing required field '$key'.")
            }
        }
        val runtime = manifest.optStringOrNull("runtime") ?: "js"
        if (runtime !in setOf("js", "wasm", "python", "shell", "command")) {
            errors.add("Unsupported runtime '$runtime'.")
        }
        val valid = errors.isEmpty()
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("valid", valid)
                .put("runtime", runtime)
                .put("errors", JSONArray(errors)),
        )
    }

    private fun installTool(command: String, args: JSONObject): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val path = args.optStringOrNull("path")
            ?: return AdapterResult.invalid(command, "path to tool package is required.")
        val file = File(path)
        if (!file.isFile) {
            return AdapterResult.notFound(command, "Tool package file not found: $path")
        }
        val store = resolveStore()
            ?: return AdapterResult.unavailable(command, "Custom ToolStore is not attached in this runtime.")
        return runCatching {
            val review = store.review(file, "mcp")
            if (review.added.isNotEmpty() || review.addedHosts.isNotEmpty()) {
                review.discard()
                return AdapterResult.forbidden(
                    command,
                    "Tool installation requires explicit user approval for new permissions/hosts.",
                    )
            }
            val installed = store.install(review)
            AdapterResult.ok(command, toolSummaryJson(installed, ctx.toolPolicy()).put("installed", true))
        }.getOrElse { err ->
            AdapterResult.fail(command, AdapterErrorCode.FORBIDDEN, err.message ?: "Tool package rejected by policy.")
        }
    }

    private fun uninstallTool(command: String, args: JSONObject): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val toolId = args.optStringOrNull("toolId") ?: args.optStringOrNull("key")
            ?: return AdapterResult.invalid(command, "toolId is required.")
        val store = resolveStore()
            ?: return AdapterResult.unavailable(command, "Custom ToolStore is not attached in this runtime.")
        val tool = findTool(store, toolId)
            ?: return AdapterResult.notFound(command, "Tool not found: $toolId")
        val dataRoot = ctx.customToolsRoot()?.parentFile?.let { File(it, "tool-data") }
            ?: ctx.androidContext?.filesDir?.let { File(it, "tool-data") }
            ?: return AdapterResult.unavailable(command, "No tool data root available for uninstall.")
        store.remove(tool, dataRoot)
        return AdapterResult.ok(command, JSONObject().put("toolKey", tool.key).put("uninstalled", true))
    }

    private fun getPolicy(command: String): AdapterResult =
        AdapterResult.ok(command, policyJson(ctx.toolPolicy()))

    private fun updatePolicy(command: String, args: JSONObject): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val current = ctx.toolPolicy()
        val updated = current.copy(
            allowUnsigned = args.optBoolean("allowUnsigned", current.allowUnsigned),
            allowAnyFiles = args.optBoolean("allowAnyFiles", current.allowAnyFiles),
            allowAllPerms = args.optBoolean("allowAllPerms", current.allowAllPerms),
            allowAnyHost = args.optBoolean("allowAnyHost", current.allowAnyHost),
            timeoutMs = args.optLongOrNull("timeoutMs")?.coerceAtLeast(0L) ?: current.timeoutMs,
            memoryMb = args.optIntOrNull("memoryMb")?.coerceAtLeast(0) ?: current.memoryMb,
        )
        if (!ctx.setToolPolicy(updated)) {
            return AdapterResult.unavailable(command, "Host does not allow mutating ToolPolicy via MCP.")
        }
        return AdapterResult.ok(command, policyJson(updated))
    }

    private fun findTool(store: ToolStore, idOrKey: String): InstalledTool? =
        store.find(idOrKey) ?: store.list().firstOrNull { it.manifest.id == idOrKey || it.key == idOrKey }

    private fun toolSummaryJson(tool: InstalledTool, policy: ToolPolicy): JSONObject = JSONObject()
        .put("key", tool.key)
        .put("id", tool.manifest.id)
        .put("name", tool.manifest.name)
        .put("version", tool.manifest.version)
        .put("versionName", tool.manifest.versionName)
        .put("runtime", ToolRuntime.resolveRuntime(tool.manifest))
        .put("signed", tool.signed)
        .put("enabled", tool.enabled)
        .put("revoked", tool.revoked)
        .put("usable", tool.usable(policy))

    private fun policyJson(policy: ToolPolicy): JSONObject = JSONObject()
        .put("unrestricted", policy.unrestricted)
        .put("allowUnsigned", policy.allowUnsigned)
        .put("allowAnyFiles", policy.allowAnyFiles)
        .put("allowAnyLogo", policy.allowAnyLogo)
        .put("allowAllPerms", policy.allowAllPerms)
        .put("allowAnyHost", policy.allowAnyHost)
        .put("disableRateLimits", policy.disableRateLimits)
        .put("jsUnrestricted", policy.jsUnrestricted)
        .put("wasmUnrestricted", policy.wasmUnrestricted)
        .put("timeoutMs", policy.timeoutMs)
        .put("memoryMb", policy.memoryMb)
        .put("wasmMemoryMb", policy.wasmMemoryMb)
        .put("wasmFuel", policy.wasmFuel)
        .put("maxFileBytes", policy.maxFileBytes)
}
