package app.absentmotion.mcp.adapters

import android.content.Context
import app.absentmotion.effects.EffectCatalog
import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.blend
import app.absentmotion.model.content
import app.absentmotion.model.effects
import app.absentmotion.model.expression
import app.absentmotion.model.keyframes
import app.absentmotion.tools.custom.ToolPolicy
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object AdapterErrorCode {
    const val INVALID_PARAMS = "INVALID_PARAMS"
    const val UNKNOWN_COMMAND = "UNKNOWN_COMMAND"
    const val NOT_FOUND = "NOT_FOUND"
    const val FORBIDDEN = "FORBIDDEN"
    const val DISABLED = "DISABLED"
    const val CAPABILITY_UNAVAILABLE = "CAPABILITY_UNAVAILABLE"
    const val MODEL_REQUIRED = "MODEL_REQUIRED"
    const val TRANSACTION_CONFLICT = "TRANSACTION_CONFLICT"
    const val JOB_FAILED = "JOB_FAILED"
    const val INTERNAL_ERROR = "INTERNAL_ERROR"
}

data class AdapterError(
    val code: String,
    val message: String,
    val retryable: Boolean = false,
    val details: JSONObject? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("code", code)
        .put("message", message)
        .put("retryable", retryable)
        .apply { if (details != null) put("details", details) }
}

data class AdapterResult(
    val ok: Boolean,
    val command: String,
    val data: JSONObject? = null,
    val error: AdapterError? = null,
    val warnings: List<String> = emptyList(),
    val jobId: String? = null,
    val transactionId: String? = null,
    val durationMs: Long = 0L,
) {
    fun toEnvelopeJson(): JSONObject = JSONObject()
        .put("ok", ok)
        .put("command", command)
        .put("schemaVersion", "1.0")
        .put("data", data ?: JSONObject.NULL)
        .put("error", error?.toJson() ?: JSONObject.NULL)
        .put(
            "meta",
            JSONObject()
                .put("durationMs", durationMs)
                .put("jobId", jobId ?: JSONObject.NULL)
                .put("transactionId", transactionId ?: JSONObject.NULL)
                .put("warnings", JSONArray(warnings)),
        )

    fun withDuration(ms: Long): AdapterResult = copy(durationMs = ms)

    fun withTransaction(txId: String?): AdapterResult = copy(transactionId = txId)

    companion object {
        fun ok(
            command: String,
            data: JSONObject = JSONObject(),
            warnings: List<String> = emptyList(),
            jobId: String? = null,
            transactionId: String? = null,
        ): AdapterResult = AdapterResult(
            ok = true,
            command = command,
            data = data,
            warnings = warnings,
            jobId = jobId,
            transactionId = transactionId,
        )

        fun fail(
            command: String,
            code: String,
            message: String,
            retryable: Boolean = false,
            details: JSONObject? = null,
        ): AdapterResult = AdapterResult(
            ok = false,
            command = command,
            error = AdapterError(code, message, retryable, details),
        )

        fun invalid(command: String, message: String): AdapterResult =
            fail(command, AdapterErrorCode.INVALID_PARAMS, message)

        fun notFound(command: String, message: String): AdapterResult =
            fail(command, AdapterErrorCode.NOT_FOUND, message)

        fun forbidden(command: String, message: String): AdapterResult =
            fail(command, AdapterErrorCode.FORBIDDEN, message)

        fun unavailable(command: String, message: String, details: JSONObject? = null): AdapterResult =
            fail(command, AdapterErrorCode.CAPABILITY_UNAVAILABLE, message, retryable = false, details = details)

        fun modelRequired(
            command: String,
            modelId: String,
            reason: String,
            details: JSONObject? = null,
        ): AdapterResult {
            val payload = (details ?: JSONObject()).put("modelId", modelId)
            return fail(command, AdapterErrorCode.MODEL_REQUIRED, reason, retryable = false, details = payload)
        }
    }
}

interface ProjectStoreBridge {
    fun listProjects(): JSONArray
    fun openProject(projectId: String): AdapterResult
    fun createProject(title: String, width: Int, height: Int, fps: Int, durationMs: Int, bgColor: Int): AdapterResult
    fun duplicateProject(projectId: String, newTitle: String?): AdapterResult
    fun deleteProject(projectId: String): AdapterResult
    fun saveProject(projectId: String?, scene: Scene): AdapterResult
}

interface PreviewRenderBridge {
    fun renderFrame(scene: Scene, timeMs: Int, width: Int, height: Int): ByteArray?
    fun colorScopes(scene: Scene, timeMs: Int): JSONObject?
}

interface ExportBridge {
    fun listPresets(): JSONArray
    fun startVideoExport(scene: Scene, args: JSONObject): AdapterResult
    fun startImageExport(scene: Scene, args: JSONObject): AdapterResult
    fun exportStatus(jobId: String): AdapterResult
}

interface VfxAdapterBridge {
    val isAvailable: Boolean
    val gpuComputeAvailable: Boolean
    fun listPresets(category: String?, query: String?): AdapterResult
    fun createSystem(args: JSONObject): AdapterResult
    fun getSystem(systemId: String): AdapterResult
    fun updateEmitter(systemId: String, args: JSONObject): AdapterResult
    fun addForce(systemId: String, args: JSONObject): AdapterResult
    fun removeForce(systemId: String, forceId: String): AdapterResult
    fun addCollider(systemId: String, args: JSONObject): AdapterResult
    fun removeCollider(systemId: String, colliderId: String): AdapterResult
    fun stepPreview(systemId: String, timeSec: Float, maxSamples: Int): AdapterResult
    fun bakeCache(systemId: String, args: JSONObject): AdapterResult
}

interface EngineContext {
    val appVersion: String get() = "6.0.0"
    val allowRemoteEdits: Boolean get() = true
    val androidContext: Context? get() = null
    val effectCatalog: EffectCatalog? get() = null
    val projectStore: ProjectStoreBridge? get() = null
    val previewRenderer: PreviewRenderBridge? get() = null
    val exportBridge: ExportBridge? get() = null
    val vfxBridge: VfxAdapterBridge? get() = null

    fun activeScene(): Scene?
    fun setActiveScene(scene: Scene, label: String): Boolean
    fun activeProjectId(): String? = null
    fun activePlayheadMs(): Int = 0
    fun setActivePlayheadMs(timeMs: Int) {}
    fun undoCount(): Int = 0
    fun redoCount(): Int = 0
    fun undo(): Boolean = false
    fun redo(): Boolean = false
    fun effectFavorites(): Set<String> = emptySet()
    fun setEffectFavorite(effectId: String, favorite: Boolean): Boolean = false
    fun availableFonts(): List<String> = emptyList()
    fun toolPolicy(): ToolPolicy = ToolPolicy.Strict
    fun setToolPolicy(policy: ToolPolicy): Boolean = false
    fun customToolsRoot(): File? = null
    fun modelDirectory(): File? = null
    fun canExecuteNativeAi(): Boolean = false
    fun canExecuteGpuCompute(): Boolean = false
    fun selectedLayerIds(): Set<Long> = emptySet()
    fun selectLayers(ids: Set<Long>) {}

    fun updateScene(command: String, label: String, change: (Scene) -> Scene): AdapterResult {
        if (!allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val current = activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val next = change(current)
        if (!setActiveScene(next, label)) {
            return AdapterResult.fail(command, AdapterErrorCode.INTERNAL_ERROR, "Host rejected scene update for $label.")
        }
        return AdapterResult.ok(command, JSONObject().put("updated", true).put("totalTimeMs", next.totalTime))
    }
}

class DefaultEngineContext(
    override val appVersion: String = "6.0.0",
    override val allowRemoteEdits: Boolean = true,
    override val androidContext: Context? = null,
    override val effectCatalog: EffectCatalog? = null,
    override val projectStore: ProjectStoreBridge? = null,
    override val previewRenderer: PreviewRenderBridge? = null,
    override val exportBridge: ExportBridge? = null,
    override val vfxBridge: VfxAdapterBridge? = null,
    private val sceneGetter: () -> Scene? = { null },
    private val sceneSetter: (Scene, String) -> Boolean = { _, _ -> false },
    private val projectIdGetter: () -> String? = { null },
    private val playheadGetter: () -> Int = { 0 },
    private val playheadSetter: (Int) -> Unit = {},
    private val undoCountGetter: () -> Int = { 0 },
    private val redoCountGetter: () -> Int = { 0 },
    private val undoAction: () -> Boolean = { false },
    private val redoAction: () -> Boolean = { false },
    private val favoritesGetter: () -> Set<String> = { emptySet() },
    private val favoriteSetter: (String, Boolean) -> Boolean = { _, _ -> false },
    private val fontsGetter: () -> List<String> = { emptyList() },
    private val policyGetter: () -> ToolPolicy = { ToolPolicy.Strict },
    private val policySetter: (ToolPolicy) -> Boolean = { false },
    private val toolsRootGetter: () -> File? = { null },
    private val modelDirGetter: () -> File? = { null },
    private val nativeAiFlag: () -> Boolean = { false },
    private val gpuComputeFlag: () -> Boolean = { false },
) : EngineContext {
    private var selected: Set<Long> = emptySet()

    override fun activeScene(): Scene? = sceneGetter()
    override fun setActiveScene(scene: Scene, label: String): Boolean = sceneSetter(scene, label)
    override fun activeProjectId(): String? = projectIdGetter()
    override fun activePlayheadMs(): Int = playheadGetter()
    override fun setActivePlayheadMs(timeMs: Int) = playheadSetter(timeMs)
    override fun undoCount(): Int = undoCountGetter()
    override fun redoCount(): Int = redoCountGetter()
    override fun undo(): Boolean = undoAction()
    override fun redo(): Boolean = redoAction()
    override fun effectFavorites(): Set<String> = favoritesGetter()
    override fun setEffectFavorite(effectId: String, favorite: Boolean): Boolean = favoriteSetter(effectId, favorite)
    override fun availableFonts(): List<String> = fontsGetter()
    override fun toolPolicy(): ToolPolicy = policyGetter()
    override fun setToolPolicy(policy: ToolPolicy): Boolean = policySetter(policy)
    override fun customToolsRoot(): File? = toolsRootGetter()
    override fun modelDirectory(): File? = modelDirGetter()
    override fun canExecuteNativeAi(): Boolean = nativeAiFlag()
    override fun canExecuteGpuCompute(): Boolean = gpuComputeFlag()
    override fun selectedLayerIds(): Set<Long> = selected
    override fun selectLayers(ids: Set<Long>) {
        selected = ids
    }
}

internal fun floatArrayToJson(values: FloatArray): JSONArray = JSONArray().apply {
    values.forEach { put(it.toDouble()) }
}

internal fun layerSummaryJson(layer: Layer, index: Int): JSONObject = JSONObject()
    .put("id", layer.id)
    .put("index", index)
    .put("kind", layer.kind)
    .put("label", layer.label)
    .put("startTimeMs", layer.startTime)
    .put("endTimeMs", layer.endTime)
    .put("hidden", layer.hidden)
    .put("locked", layer.locked)
    .put("blend", layer.blend)
    .put("parentId", layer.node["parent"]?.toLongOrNull() ?: JSONObject.NULL)
    .put("effectCount", layer.effects.size)

internal fun layerDetailJson(layer: Layer, scene: Scene, index: Int): JSONObject {
    val effectsArray = JSONArray()
    layer.effects.forEachIndexed { effectIdx, ef ->
        val props = JSONArray()
        ef.children.filter { it.name == "property" }.forEach { p ->
            props.put(
                JSONObject()
                    .put("name", p["name"].orEmpty())
                    .put("type", p["type"].orEmpty())
                    .put("value", p["value"] ?: JSONObject.NULL)
                    .put("keyframeCount", p.keyframes.size)
                    .put("expression", p.expression?.source ?: JSONObject.NULL),
            )
        }
        effectsArray.put(
            JSONObject()
                .put("index", effectIdx)
                .put("id", ef["id"].orEmpty())
                .put("hidden", ef["hidden"] == "true")
                .put("properties", props),
        )
    }
    val transform = JSONObject()
        .put("location", floatArrayToJson(layer.location))
        .put("pivot", floatArrayToJson(layer.pivot))
        .put("scale", floatArrayToJson(layer.scale))
        .put("rotation", layer.rotation.toDouble())
        .put("opacity", layer.opacity.toDouble())
        .put("skew", floatArrayToJson(layer.skew))
        .put("tilt", floatArrayToJson(layer.tilt))
    return layerSummaryJson(layer, index)
        .put("transform", transform)
        .put("fillType", layer.fillType)
        .put("fillColor", layer.fillColor)
        .put("shape", layer.shape)
        .put("text", if (layer.kind == "text") layer.content else JSONObject.NULL)
        .put("mediaUri", layer.mediaFill?.uri ?: JSONObject.NULL)
        .put("clippingMask", layer.node["clippingMask"] == "true")
        .put("effects", effectsArray)
        .put("fps", scene.fps)
}

internal fun sceneInfoJson(scene: Scene, ctx: EngineContext): JSONObject = JSONObject()
    .put("projectId", ctx.activeProjectId() ?: JSONObject.NULL)
    .put("title", scene.title)
    .put("width", scene.width)
    .put("height", scene.height)
    .put("fps", scene.fps)
    .put("totalTimeMs", scene.totalTime)
    .put("bgColor", scene.bgColor)
    .put("depthOrder", scene.depthOrder)
    .put("layerCount", scene.layers.size)
    .put("mediaCount", scene.media.size)
    .put("bookmarks", JSONArray(scene.bookmarks))
    .put("undoCount", ctx.undoCount())
    .put("redoCount", ctx.redoCount())
    .put("playheadMs", ctx.activePlayheadMs())

internal fun JSONObject.optLongOrNull(key: String): Long? =
    if (has(key) && !isNull(key)) runCatching { getLong(key) }.getOrNull() else null

internal fun JSONObject.optIntOrNull(key: String): Int? =
    if (has(key) && !isNull(key)) runCatching { getInt(key) }.getOrNull() else null

internal fun JSONObject.optFloatOrNull(key: String): Float? =
    if (has(key) && !isNull(key)) runCatching { getDouble(key).toFloat() }.getOrNull()?.takeIf { it.isFinite() } else null

internal fun JSONObject.optStringOrNull(key: String): String? =
    if (has(key) && !isNull(key)) optString(key).takeIf { it.isNotBlank() } else null
