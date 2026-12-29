package app.absentmotion.mcp

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicLong
import java.util.zip.CRC32
import java.util.zip.Deflater
import kotlin.math.floor
import kotlin.math.roundToInt

class McpToolException(
    message: String,
    val code: Int = McpProtocolConstants.ERR_INVALID_PARAMS,
) : Exception(message)

class McpPreviewImage(
    val bytes: ByteArray,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val timeMs: Int = 0,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is McpPreviewImage) return false
        return mimeType == other.mimeType &&
            width == other.width &&
            height == other.height &&
            timeMs == other.timeMs &&
            bytes.contentEquals(other.bytes)
    }

    override fun hashCode(): Int {
        var result = bytes.contentHashCode()
        result = 31 * result + mimeType.hashCode()
        result = 31 * result + width
        result = 31 * result + height
        result = 31 * result + timeMs
        return result
    }
}

data class McpProjectSummary(
    val id: String,
    val title: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    val durationMs: Int,
    val layerCount: Int = 0,
    val modifiedMs: Long = 0L,
)

data class McpLayerSummary(
    val id: Long,
    val name: String,
    val kind: String,
    val order: Int,
    val startMs: Int,
    val endMs: Int,
    val hidden: Boolean,
    val parentId: Long = 0L,
    val effects: List<String> = emptyList(),
)

interface McpCommandHandler {
    fun appStatus(): JSONObject
    fun listProjects(): JSONArray
    fun openProject(projectId: String): JSONObject
    fun createProject(args: JSONObject): JSONObject
    fun getProjectInfo(projectId: String?): JSONObject
    fun listLayers(projectId: String?): JSONArray
    fun addLayer(args: JSONObject): JSONObject
    fun updateLayer(args: JSONObject): JSONObject
    fun deleteLayer(args: JSONObject): JSONObject
    fun setKeyframe(args: JSONObject): JSONObject
    fun addEffect(args: JSONObject): JSONObject
    fun removeEffect(args: JSONObject): JSONObject
    fun applyExpression(args: JSONObject): JSONObject
    fun setPlayhead(args: JSONObject): JSONObject
    fun undo(projectId: String?): JSONObject
    fun redo(projectId: String?): JSONObject
    fun exportPreview(args: JSONObject, maxSide: Int, quality: Int): McpPreviewImage
    fun runTool(args: JSONObject): JSONObject
    fun latestPreview(maxSide: Int, quality: Int): McpPreviewImage? =
        runCatching { exportPreview(JSONObject(), maxSide, quality) }.getOrNull()
}

object TinyPng {
    fun renderPlaceholder(width: Int, height: Int, seed: Int = 0): ByteArray {
        val w = width.coerceIn(16, 1280)
        val h = height.coerceIn(16, 1280)
        val raw = ByteArray((w * 3 + 1) * h)
        val accentR = (45 + (seed * 37)) and 0xFF
        val accentG = (95 + (seed * 73)) and 0xFF
        val accentB = (165 + (seed * 29)) and 0xFF
        var pos = 0
        for (y in 0 until h) {
            raw[pos++] = 0
            val fy = y.toFloat() / h.toFloat()
            val rowBand = (y / 32) % 2 == 0
            for (x in 0 until w) {
                val fx = x.toFloat() / w.toFloat()
                val grid = (x % 32 == 0) || (y % 32 == 0)
                val border = x < 3 || y < 3 || x >= w - 3 || y >= h - 3
                val r: Int
                val g: Int
                val b: Int
                if (border) {
                    r = accentR
                    g = accentG
                    b = accentB
                } else if (grid) {
                    r = 42
                    g = 52
                    b = 72
                } else {
                    val shift = if (rowBand) 8 else 0
                    r = (18 + (fx * 36f).roundToInt() + shift).coerceIn(0, 255)
                    g = (24 + (fy * 48f).roundToInt() + shift).coerceIn(0, 255)
                    b = (40 + ((fx + fy) * 42f).roundToInt() + shift).coerceIn(0, 255)
                }
                raw[pos++] = r.toByte()
                raw[pos++] = g.toByte()
                raw[pos++] = b.toByte()
            }
        }
        val deflater = Deflater(Deflater.BEST_SPEED)
        deflater.setInput(raw)
        deflater.finish()
        val compressed = ByteArrayOutputStream()
        val chunkBuf = ByteArray(8192)
        while (!deflater.finished()) {
            val count = deflater.deflate(chunkBuf)
            if (count > 0) compressed.write(chunkBuf, 0, count)
        }
        deflater.end()

        val ihdr = ByteArrayOutputStream(13)
        writeInt(ihdr, w)
        writeInt(ihdr, h)
        ihdr.write(8)
        ihdr.write(2)
        ihdr.write(0)
        ihdr.write(0)
        ihdr.write(0)

        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))
        writeChunk(out, "IHDR", ihdr.toByteArray())
        writeChunk(out, "IDAT", compressed.toByteArray())
        writeChunk(out, "IEND", ByteArray(0))
        return out.toByteArray()
    }

    private fun writeInt(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 24) and 0xFF)
        out.write((value ushr 16) and 0xFF)
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun writeChunk(out: ByteArrayOutputStream, type: String, data: ByteArray) {
        val typeBytes = type.toByteArray(Charsets.US_ASCII)
        writeInt(out, data.size)
        out.write(typeBytes)
        out.write(data)
        val crc = CRC32()
        crc.update(typeBytes)
        crc.update(data)
        writeInt(out, crc.value.toInt())
    }
}

class InMemoryMcpCommandHandler(seedSample: Boolean = true) : McpCommandHandler {
    private val nextLayerId = AtomicLong(100)
    private val nextProjectNum = AtomicLong(1)
    private val projects = LinkedHashMap<String, JSONObject>()
    private val undoStacks = HashMap<String, ArrayDeque<String>>()
    private val redoStacks = HashMap<String, ArrayDeque<String>>()
    private var activeProjectId: String? = null
    private var playheadMs: Int = 0
    private val toolLog = ArrayList<JSONObject>()

    init {
        if (seedSample) {
            val demo = JSONObject()
                .put("id", "demo")
                .put("title", "Demo Project")
                .put("width", 1080)
                .put("height", 1920)
                .put("fps", 30)
                .put("duration", 5000)
                .put("background", "#ff101420")
                .put("layers", JSONArray())
                .put("modified", System.currentTimeMillis())
            projects["demo"] = demo
            activeProjectId = "demo"
        }
    }

    private fun resolveProjectId(requested: String?): String {
        val id = requested?.takeIf { it.isNotBlank() } ?: activeProjectId
            ?: throw McpToolException("No active project. Create or open a project first.")
        if (!projects.containsKey(id)) {
            throw McpToolException("Project not found: $id")
        }
        return id
    }

    private fun snapshot(id: String) {
        val p = projects[id] ?: return
        val stack = undoStacks.getOrPut(id) { ArrayDeque() }
        stack.addLast(p.toString())
        while (stack.size > 50) stack.removeFirst()
        redoStacks[id]?.clear()
    }

    private fun findLayer(project: JSONObject, layerId: Long): Pair<Int, JSONObject> {
        val layers = project.getJSONArray("layers")
        for (i in 0 until layers.length()) {
            val item = layers.getJSONObject(i)
            if (item.getLong("id") == layerId) return i to item
        }
        throw McpToolException("Layer not found: $layerId")
    }

    @Synchronized
    override fun appStatus(): JSONObject = JSONObject()
        .put("app", "AbsentMotion")
        .put("platform", "android")
        .put("ready", true)
        .put("activeProject", activeProjectId ?: JSONObject.NULL)
        .put("projectCount", projects.size)
        .put("playheadMs", playheadMs)

    @Synchronized
    override fun listProjects(): JSONArray {
        val out = JSONArray()
        for (p in projects.values) {
            out.put(
                JSONObject()
                    .put("id", p.getString("id"))
                    .put("title", p.getString("title"))
                    .put("width", p.getInt("width"))
                    .put("height", p.getInt("height"))
                    .put("fps", p.getInt("fps"))
                    .put("duration", p.getInt("duration"))
                    .put("layerCount", p.getJSONArray("layers").length())
                    .put("modified", p.getLong("modified")),
            )
        }
        return out
    }

    @Synchronized
    override fun openProject(projectId: String): JSONObject {
        val id = resolveProjectId(projectId)
        activeProjectId = id
        return getProjectInfo(id)
    }

    @Synchronized
    override fun createProject(args: JSONObject): JSONObject {
        val title = args.optString("title", "Project").ifBlank { "Project" }
        val id = "proj-${nextProjectNum.getAndIncrement()}"
        val durationMs = ((args.optDouble("duration", 5.0)).coerceIn(0.1, 3600.0) * 1000.0).roundToInt()
        val project = JSONObject()
            .put("id", id)
            .put("title", title)
            .put("width", args.optInt("width", 1080).coerceIn(16, 8192))
            .put("height", args.optInt("height", 1920).coerceIn(16, 8192))
            .put("fps", args.optInt("fps", 30).coerceIn(1, 120))
            .put("duration", durationMs)
            .put("background", args.optString("background", "#ff000000"))
            .put("layers", JSONArray())
            .put("modified", System.currentTimeMillis())
        projects[id] = project
        activeProjectId = id
        return JSONObject().put("id", id).put("title", title).put("opened", true)
    }

    @Synchronized
    override fun getProjectInfo(projectId: String?): JSONObject {
        val id = resolveProjectId(projectId)
        val p = projects.getValue(id)
        return JSONObject(p.toString())
            .put("playheadMs", playheadMs)
            .put("undoAvailable", undoStacks[id]?.size ?: 0)
            .put("redoAvailable", redoStacks[id]?.size ?: 0)
    }

    @Synchronized
    override fun listLayers(projectId: String?): JSONArray {
        val id = resolveProjectId(projectId)
        val src = projects.getValue(id).getJSONArray("layers")
        return JSONArray(src.toString())
    }

    @Synchronized
    override fun addLayer(args: JSONObject): JSONObject {
        val id = resolveProjectId(args.optString("project", ""))
        val p = projects.getValue(id)
        snapshot(id)
        val kind = args.getString("kind")
        val layerId = nextLayerId.getAndIncrement()
        val start = args.optInt("start", 0)
        val end = args.optInt("end", p.getInt("duration"))
        if (end <= start) throw McpToolException("end must be after start.")
        val layer = JSONObject()
            .put("id", layerId)
            .put("name", args.optString("name", kind.replaceFirstChar { it.uppercase() }))
            .put("kind", kind)
            .put("start", start)
            .put("end", end)
            .put("hidden", false)
            .put("parent", 0L)
            .put("opacity", 1.0)
            .put("rotation", 0.0)
            .put("scale", JSONArray().put(1.0).put(1.0))
            .put("position", args.optJSONArray("position") ?: JSONArray().put(p.getInt("width") / 2.0).put(p.getInt("height") / 2.0))
            .put("keyframes", JSONObject())
            .put("effects", JSONArray())
            .put("expressions", JSONObject())
        if (args.has("text")) layer.put("text", args.getString("text"))
        if (args.has("color")) layer.put("color", args.getString("color"))
        if (args.has("shape")) layer.put("shape", args.getString("shape"))
        val layers = p.getJSONArray("layers")
        layer.put("order", layers.length())
        layers.put(layer)
        p.put("modified", System.currentTimeMillis())
        return JSONObject().put("project", id).put("layer", layerId).put("order", layers.length() - 1)
    }

    @Synchronized
    override fun updateLayer(args: JSONObject): JSONObject {
        val id = resolveProjectId(args.optString("project", ""))
        val p = projects.getValue(id)
        val layerId = args.getLong("layer")
        snapshot(id)
        val (_, layer) = findLayer(p, layerId)
        if (args.has("name")) layer.put("name", args.getString("name"))
        if (args.has("hidden")) layer.put("hidden", args.getBoolean("hidden"))
        if (args.has("start")) layer.put("start", args.getInt("start"))
        if (args.has("end")) layer.put("end", args.getInt("end"))
        if (args.has("position")) layer.put("position", args.get("position"))
        if (args.has("scale")) layer.put("scale", args.get("scale"))
        if (args.has("rotation")) layer.put("rotation", args.getDouble("rotation"))
        if (args.has("opacity")) layer.put("opacity", args.getDouble("opacity"))
        if (args.has("text")) layer.put("text", args.getString("text"))
        if (args.has("color")) layer.put("color", args.getString("color"))
        if (args.has("parent")) layer.put("parent", args.getLong("parent"))
        p.put("modified", System.currentTimeMillis())
        return JSONObject().put("ok", true).put("layer", layerId)
    }

    @Synchronized
    override fun deleteLayer(args: JSONObject): JSONObject {
        val id = resolveProjectId(args.optString("project", ""))
        val p = projects.getValue(id)
        val layerId = args.getLong("layer")
        snapshot(id)
        val (index, _) = findLayer(p, layerId)
        val layers = p.getJSONArray("layers")
        val updated = JSONArray()
        for (i in 0 until layers.length()) {
            if (i != index) updated.put(layers.getJSONObject(i).put("order", updated.length()))
        }
        p.put("layers", updated)
        p.put("modified", System.currentTimeMillis())
        return JSONObject().put("ok", true).put("deleted", layerId)
    }

    @Synchronized
    override fun setKeyframe(args: JSONObject): JSONObject {
        val id = resolveProjectId(args.optString("project", ""))
        val p = projects.getValue(id)
        val layerId = args.getLong("layer")
        snapshot(id)
        val (_, layer) = findLayer(p, layerId)
        val prop = args.getString("property")
        val time = args.getInt("time")
        val keyframes = layer.getJSONObject("keyframes")
        val list = if (keyframes.has(prop)) keyframes.getJSONArray(prop) else JSONArray().also { keyframes.put(prop, it) }
        val entry = JSONObject().put("time", time).put("value", args.get("value"))
        if (args.has("easing")) entry.put("easing", args.getString("easing"))
        list.put(entry)
        p.put("modified", System.currentTimeMillis())
        return JSONObject().put("ok", true).put("layer", layerId).put("property", prop).put("time", time)
    }

    @Synchronized
    override fun addEffect(args: JSONObject): JSONObject {
        val id = resolveProjectId(args.optString("project", ""))
        val p = projects.getValue(id)
        val layerId = args.getLong("layer")
        snapshot(id)
        val (_, layer) = findLayer(p, layerId)
        val effects = layer.getJSONArray("effects")
        val index = effects.length()
        val effectObj = JSONObject()
            .put("index", index)
            .put("id", args.getString("effect"))
            .put("values", args.optJSONObject("values") ?: JSONObject())
            .put("hidden", false)
        effects.put(effectObj)
        p.put("modified", System.currentTimeMillis())
        return JSONObject().put("ok", true).put("layer", layerId).put("index", index)
    }

    @Synchronized
    override fun removeEffect(args: JSONObject): JSONObject {
        val id = resolveProjectId(args.optString("project", ""))
        val p = projects.getValue(id)
        val layerId = args.getLong("layer")
        val index = args.getInt("index")
        snapshot(id)
        val (_, layer) = findLayer(p, layerId)
        val effects = layer.getJSONArray("effects")
        if (index !in 0 until effects.length()) throw McpToolException("Effect index out of range: $index")
        val next = JSONArray()
        for (i in 0 until effects.length()) {
            if (i != index) next.put(effects.getJSONObject(i).put("index", next.length()))
        }
        layer.put("effects", next)
        p.put("modified", System.currentTimeMillis())
        return JSONObject().put("ok", true).put("layer", layerId).put("removed", index)
    }

    @Synchronized
    override fun applyExpression(args: JSONObject): JSONObject {
        val id = resolveProjectId(args.optString("project", ""))
        val p = projects.getValue(id)
        val layerId = args.getLong("layer")
        val prop = args.getString("property")
        val expr = args.getString("expression")
        snapshot(id)
        val (_, layer) = findLayer(p, layerId)
        layer.getJSONObject("expressions").put(prop, expr)
        p.put("modified", System.currentTimeMillis())
        return JSONObject().put("ok", true).put("layer", layerId).put("property", prop)
    }

    @Synchronized
    override fun setPlayhead(args: JSONObject): JSONObject {
        val time = args.getInt("time").coerceAtLeast(0)
        val projectId = args.optString("project", "").takeIf { it.isNotBlank() } ?: activeProjectId
        val clamped = if (projectId != null && projects.containsKey(projectId)) {
            time.coerceAtMost(projects.getValue(projectId).getInt("duration"))
        } else {
            time
        }
        playheadMs = clamped
        return JSONObject().put("ok", true).put("playheadMs", playheadMs)
    }

    @Synchronized
    override fun undo(projectId: String?): JSONObject {
        val id = resolveProjectId(projectId)
        val stack = undoStacks[id]
        val previous = stack?.removeLastOrNull() ?: throw McpToolException("Nothing to undo.")
        val current = projects.getValue(id).toString()
        redoStacks.getOrPut(id) { ArrayDeque() }.addLast(current)
        projects[id] = JSONObject(previous)
        return JSONObject().put("ok", true).put("undoLeft", stack.size).put("redoLeft", redoStacks[id]?.size ?: 0)
    }

    @Synchronized
    override fun redo(projectId: String?): JSONObject {
        val id = resolveProjectId(projectId)
        val stack = redoStacks[id]
        val next = stack?.removeLastOrNull() ?: throw McpToolException("Nothing to redo.")
        val current = projects.getValue(id).toString()
        undoStacks.getOrPut(id) { ArrayDeque() }.addLast(current)
        projects[id] = JSONObject(next)
        return JSONObject().put("ok", true).put("undoLeft", undoStacks[id]?.size ?: 0).put("redoLeft", stack.size)
    }

    @Synchronized
    override fun exportPreview(args: JSONObject, maxSide: Int, quality: Int): McpPreviewImage {
        val id = args.optString("project", "").takeIf { it.isNotBlank() } ?: activeProjectId
        val project = if (id != null) projects[id] else null
        val srcW = project?.optInt("width", 1080) ?: 1080
        val srcH = project?.optInt("height", 1920) ?: 1920
        val timeMs = args.optInt("time", playheadMs).coerceAtLeast(0)
        val targetMax = maxSide.coerceIn(64, 1280)
        val scale = minOf(1.0, targetMax.toDouble() / maxOf(srcW, srcH, 1))
        val w = (srcW * scale).roundToInt().coerceAtLeast(16)
        val h = (srcH * scale).roundToInt().coerceAtLeast(16)
        val layerCount = project?.optJSONArray("layers")?.length() ?: 0
        val bytes = TinyPng.renderPlaceholder(w, h, seed = layerCount + (timeMs / 250))
        return McpPreviewImage(bytes = bytes, mimeType = "image/png", width = w, height = h, timeMs = timeMs)
    }

    @Synchronized
    override fun runTool(args: JSONObject): JSONObject {
        val toolId = args.getString("tool")
        val input = args.optJSONObject("input") ?: JSONObject()
        val entry = JSONObject().put("tool", toolId).put("input", input).put("ranAt", System.currentTimeMillis())
        toolLog.add(entry)
        return JSONObject().put("ok", true).put("tool", toolId).put("status", "executed")
    }
}

object AndroidMcpTools {
    private const val MAX_BATCH_COMMANDS = 50

    private fun field(type: Any, description: String): JSONObject = JSONObject()
        .put("type", (type as? List<*>)?.let { JSONArray(it) } ?: type)
        .put("description", description)

    private fun str(description: String, options: List<String>? = null, maxLength: Int = 4000): JSONObject =
        field("string", description)
            .put("maxLength", maxLength)
            .also { if (options != null) it.put("enum", JSONArray(options)) }

    private fun intField(description: String, min: Long, max: Long): JSONObject =
        field("integer", description).put("minimum", min).put("maximum", max)

    private fun numField(description: String, min: Double = -1e6, max: Double = 1e6): JSONObject =
        field("number", description).put("minimum", min).put("maximum", max)

    private fun boolField(description: String): JSONObject = field("boolean", description)

    private fun pairField(description: String): JSONObject =
        field("array", description)
            .put("items", JSONObject().put("type", "number").put("minimum", -1e6).put("maximum", 1e6))
            .put("minItems", 2)
            .put("maxItems", 2)

    private fun colorField(description: String): JSONObject =
        str("$description Written as #rrggbb or #aarrggbb.", maxLength = 9)
            .put("pattern", "#?([0-9a-fA-F]{6}|[0-9a-fA-F]{8})")

    private fun projectIdField(): JSONObject = str("Project id from list_projects. Defaults to active project.", maxLength = 64)
    private fun layerIdField(): JSONObject = intField("Layer id from get_project_info or list_layers.", 1, Long.MAX_VALUE / 2)
    private fun msField(description: String): JSONObject = intField(description, 0, 86_400_000)

    private fun objSchema(required: List<String>, vararg props: Pair<String, JSONObject>): JSONObject {
        val properties = JSONObject()
        for ((k, v) in props) properties.put(k, v)
        return JSONObject()
            .put("type", "object")
            .put("properties", properties)
            .put("required", JSONArray(required))
            .put("additionalProperties", false)
    }

    val all: List<McpToolDef> = listOf(
        McpToolDef(
            name = "app_status",
            description = "Return AbsentMotion app state, active project, project count, and playhead position.",
            inputSchema = objSchema(emptyList()),
            readOnly = true,
        ),
        McpToolDef(
            name = "list_projects",
            description = "List projects stored in AbsentMotion.",
            inputSchema = objSchema(emptyList()),
            readOnly = true,
        ),
        McpToolDef(
            name = "open_project",
            description = "Open a project by id and make it the active editing target.",
            inputSchema = objSchema(listOf("project"), "project" to projectIdField()),
            readOnly = false,
            idempotent = true,
        ),
        McpToolDef(
            name = "create_project",
            description = "Create a new empty project and open it.",
            inputSchema = objSchema(
                listOf("title"),
                "title" to str("Project title.", maxLength = 120),
                "width" to intField("Width in pixels.", 16, 8192),
                "height" to intField("Height in pixels.", 16, 8192),
                "fps" to intField("Frames per second.", 1, 120),
                "duration" to numField("Duration in seconds.", 0.1, 3600.0),
                "background" to colorField("Background color."),
            ),
            readOnly = false,
        ),
        McpToolDef(
            name = "get_project_info",
            description = "Return project settings, playhead, undo/redo availability, and layers.",
            inputSchema = objSchema(emptyList(), "project" to projectIdField()),
            readOnly = true,
        ),
        McpToolDef(
            name = "list_layers",
            description = "List layers in a project from bottom to top.",
            inputSchema = objSchema(emptyList(), "project" to projectIdField()),
            readOnly = true,
        ),
        McpToolDef(
            name = "add_layer",
            description = "Add a text, shape, image, video, audio, or null layer.",
            inputSchema = objSchema(
                listOf("kind"),
                "project" to projectIdField(),
                "kind" to str("Layer kind.", listOf("text", "shape", "image", "video", "audio", "null")),
                "name" to str("Layer display name.", maxLength = 120),
                "text" to str("Words for a text layer.", maxLength = 20000),
                "shape" to str("Shape name such as Circle, Rectangle, Star, or Heart.", maxLength = 60),
                "path" to str("Absolute media file path for image, video, or audio.", maxLength = 1000),
                "start" to msField("Start time in milliseconds."),
                "end" to msField("End time in milliseconds."),
                "position" to pairField("Center position [x, y] in project pixels."),
                "size" to pairField("Width and height [w, h] in pixels."),
                "color" to colorField("Fill color."),
                "font_size" to numField("Text font size in pixels.", 1.0, 5000.0),
            ),
            readOnly = false,
        ),
        McpToolDef(
            name = "update_layer",
            description = "Update properties of an existing layer.",
            inputSchema = objSchema(
                listOf("layer"),
                "project" to projectIdField(),
                "layer" to layerIdField(),
                "name" to str("Layer name.", maxLength = 120),
                "start" to msField("Start time in milliseconds."),
                "end" to msField("End time in milliseconds."),
                "position" to pairField("Center [x, y] in pixels."),
                "scale" to field(listOf("number", "array"), "Scale factor (1 = 100%). Number or [x, y].")
                    .put("minimum", -1000)
                    .put("maximum", 1000)
                    .put("items", JSONObject().put("type", "number").put("minimum", -1000).put("maximum", 1000))
                    .put("minItems", 1)
                    .put("maxItems", 2),
                "rotation" to numField("Rotation in degrees."),
                "opacity" to numField("Opacity from 0 to 1.", 0.0, 1.0),
                "text" to str("Words for a text layer.", maxLength = 20000),
                "color" to colorField("Fill color."),
                "hidden" to boolField("Hide or show the layer."),
                "parent" to intField("Parent layer id, or 0 to clear.", 0, Long.MAX_VALUE / 2),
                "order" to intField("Stack index (0 is bottom).", 0, 100_000),
            ),
            readOnly = false,
        ),
        McpToolDef(
            name = "delete_layer",
            description = "Delete a layer from a project.",
            inputSchema = objSchema(
                listOf("layer"),
                "project" to projectIdField(),
                "layer" to layerIdField(),
            ),
            readOnly = false,
            destructive = true,
        ),
        McpToolDef(
            name = "set_keyframe",
            description = "Set or update a keyframe value at a specific time in milliseconds.",
            inputSchema = objSchema(
                listOf("layer", "property", "time", "value"),
                "project" to projectIdField(),
                "layer" to layerIdField(),
                "property" to str("Property name such as position, scale, rotation, opacity, color, or effect:<index>:<param>.", maxLength = 100),
                "time" to msField("Time in milliseconds."),
                "value" to field(listOf("number", "string", "boolean", "array"), "Property value.")
                    .put("items", JSONObject().put("type", "number").put("minimum", -1e9).put("maximum", 1e9))
                    .put("minItems", 1)
                    .put("maxItems", 3),
                "easing" to str("Easing curve.", listOf("linear", "ease_in", "ease_out", "ease_in_out", "bounce", "elastic", "step")),
            ),
            readOnly = false,
        ),
        McpToolDef(
            name = "add_effect",
            description = "Attach an effect to a layer.",
            inputSchema = objSchema(
                listOf("layer", "effect"),
                "project" to projectIdField(),
                "layer" to layerIdField(),
                "effect" to str("Effect id.", maxLength = 100),
                "values" to field("object", "Effect parameter values.").put("additionalProperties", true),
            ),
            readOnly = false,
        ),
        McpToolDef(
            name = "remove_effect",
            description = "Remove an effect from a layer by index.",
            inputSchema = objSchema(
                listOf("layer", "index"),
                "project" to projectIdField(),
                "layer" to layerIdField(),
                "index" to intField("Effect index starting at 0.", 0, 10_000),
            ),
            readOnly = false,
            destructive = true,
        ),
        McpToolDef(
            name = "apply_expression",
            description = "Attach or replace a scripted expression on a layer property.",
            inputSchema = objSchema(
                listOf("layer", "property", "expression"),
                "project" to projectIdField(),
                "layer" to layerIdField(),
                "property" to str("Target property name.", maxLength = 100),
                "expression" to str("Expression formula or script.", maxLength = 4000),
            ),
            readOnly = false,
        ),
        McpToolDef(
            name = "set_playhead",
            description = "Move the timeline playhead to a timestamp in milliseconds.",
            inputSchema = objSchema(
                listOf("time"),
                "project" to projectIdField(),
                "time" to msField("Time in milliseconds."),
            ),
            readOnly = false,
            idempotent = true,
        ),
        McpToolDef(
            name = "undo",
            description = "Undo the last edit on the project.",
            inputSchema = objSchema(emptyList(), "project" to projectIdField()),
            readOnly = false,
            destructive = false,
        ),
        McpToolDef(
            name = "redo",
            description = "Redo the last undone edit on the project.",
            inputSchema = objSchema(emptyList(), "project" to projectIdField()),
            readOnly = false,
            destructive = false,
        ),
        McpToolDef(
            name = "export_preview",
            description = "Render a small preview frame and return it as a base64 image content block.",
            inputSchema = objSchema(
                emptyList(),
                "project" to projectIdField(),
                "time" to msField("Time in milliseconds. Defaults to current playhead."),
                "max_side" to intField("Maximum longest dimension in pixels.", 64, 1280),
                "quality" to intField("JPEG quality 10-100 when JPEG output is used.", 10, 100),
            ),
            readOnly = true,
        ),
        McpToolDef(
            name = "run_tool",
            description = "Invoke an installed AbsentMotion tool by id with JSON arguments.",
            inputSchema = objSchema(
                listOf("tool"),
                "tool" to str("Tool identifier.", maxLength = 120),
                "input" to field("object", "Tool input payload.").put("additionalProperties", true),
            ),
            readOnly = false,
        ),
        McpToolDef(
            name = "batch_commands",
            description = "Execute a sequence of MCP commands in order and return per-command results.",
            inputSchema = objSchema(
                listOf("commands"),
                "commands" to field("array", "Ordered list of commands to invoke.")
                    .put("minItems", 1)
                    .put("maxItems", MAX_BATCH_COMMANDS)
                    .put(
                        "items",
                        objSchema(
                            listOf("name"),
                            "name" to str("Tool name to execute.", maxLength = 80),
                            "arguments" to field("object", "Arguments for the tool.").put("additionalProperties", true),
                        ),
                    ),
                "stop_on_error" to boolField("Stop processing remaining commands when one fails. Defaults to true."),
            ),
            readOnly = false,
        ),
    )

    private val byName: Map<String, McpToolDef> = all.associateBy { it.name }

    fun find(name: String): McpToolDef? = byName[name]

    fun validate(schema: JSONObject, value: Any?, at: String = "") {
        val label = at.ifEmpty { "arguments" }
        val rawType = schema.opt("type")
        val types = if (rawType is JSONArray) {
            List(rawType.length()) { i -> rawType.getString(i) }
        } else {
            listOf(rawType as? String ?: "object")
        }
        fun matches(type: String): Boolean = when (type) {
            "string" -> value is String
            "boolean" -> value is Boolean
            "integer" -> value is Number && value.toDouble().let { it.isFinite() && it == floor(it) }
            "number" -> value is Number && value.toDouble().isFinite()
            "array" -> value is JSONArray
            else -> value is JSONObject
        }
        if (types.none(::matches)) {
            throw McpToolException("$label must be ${types.joinToString(" or ")}.")
        }
        if (value is Number) {
            val d = value.toDouble()
            if (schema.has("minimum") && d < schema.getDouble("minimum")) {
                throw McpToolException("$label must be at least ${schema.get("minimum")}.")
            }
            if (schema.has("maximum") && d > schema.getDouble("maximum")) {
                throw McpToolException("$label must be at most ${schema.get("maximum")}.")
            }
        }
        if (value is String) {
            if (value.length > schema.optInt("maxLength", 4000)) {
                throw McpToolException("$label is too long.")
            }
            val enumArr = schema.optJSONArray("enum")
            if (enumArr != null) {
                val options = List(enumArr.length()) { i -> enumArr.get(i) }
                if (options.none { it == value }) {
                    throw McpToolException("$label must be one of ${options.joinToString(", ")}.")
                }
            }
            val pattern = schema.optString("pattern", "")
            if (pattern.isNotEmpty() && !Regex(pattern).matches(value)) {
                throw McpToolException("$label is not in the expected form.")
            }
        }
        if (value is JSONArray) {
            val minItems = schema.optInt("minItems", 0)
            val maxItems = schema.optInt("maxItems", 1000)
            if (value.length() < minItems || value.length() > maxItems) {
                throw McpToolException("$label must have between $minItems and $maxItems items.")
            }
            val itemSchema = schema.optJSONObject("items")
            if (itemSchema != null) {
                for (i in 0 until value.length()) {
                    validate(itemSchema, value.get(i), "$label[$i]")
                }
            }
        }
        if (value is JSONObject) {
            val properties = schema.optJSONObject("properties") ?: JSONObject()
            if (schema.opt("additionalProperties") == false) {
                val keys = value.keys()
                while (keys.hasNext()) {
                    val key = keys.next()
                    if (!properties.has(key)) throw McpToolException("Unknown argument: $key.")
                }
            }
            val required = schema.optJSONArray("required")
            if (required != null) {
                for (i in 0 until required.length()) {
                    val req = required.getString(i)
                    if (!value.has(req)) throw McpToolException("Missing argument: $req.")
                }
            }
            val keys = value.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val propSchema = properties.optJSONObject(key)
                if (propSchema != null) {
                    validate(propSchema, value.get(key), if (at.isEmpty()) key else "$at.$key")
                }
            }
        }
    }

    fun exportMcpToolsJson(): JSONObject = JSONObject().put("tools", JSONArray().also { arr -> all.forEach { arr.put(it.toMcpJson()) } })

    fun exportOpenAiToolsJson(): JSONObject = JSONObject()
        .put("format", "openai-tools")
        .put("tools", JSONArray().also { arr -> all.forEach { arr.put(it.toOpenAiFunctionJson()) } })

    fun exportGeminiDeclarationsJson(): JSONObject = JSONObject()
        .put("format", "gemini-function-declarations")
        .put("functionDeclarations", JSONArray().also { arr -> all.forEach { arr.put(it.toGeminiFunctionJson()) } })

    fun exportOpenApiSchemaJson(serverUrl: String): JSONObject {
        val baseUrl = serverUrl.removeSuffix("/mcp").removeSuffix("/")
        val paths = JSONObject()
            .put(
                "/health",
                JSONObject().put(
                    "get",
                    JSONObject()
                        .put("operationId", "mcpHealth")
                        .put("summary", "Check MCP server health")
                        .put("responses", JSONObject().put("200", JSONObject().put("description", "Server is running"))),
                ),
            )
            .put(
                "/preview.png",
                JSONObject().put(
                    "get",
                    JSONObject()
                        .put("operationId", "mcpPreviewPng")
                        .put("summary", "Fetch compact PNG preview of current frame")
                        .put("security", JSONArray().put(JSONObject().put("bearerAuth", JSONArray())))
                        .put("responses", JSONObject().put("200", JSONObject().put("description", "PNG image preview"))),
                ),
            )
            .put(
                "/mcp",
                JSONObject().put(
                    "post",
                    JSONObject()
                        .put("operationId", "mcpJsonRpc")
                        .put("summary", "Execute an MCP JSON-RPC 2.0 request")
                        .put("security", JSONArray().put(JSONObject().put("bearerAuth", JSONArray())))
                        .put(
                            "requestBody",
                            JSONObject()
                                .put("required", true)
                                .put(
                                    "content",
                                    JSONObject().put(
                                        "application/json",
                                        JSONObject().put(
                                            "schema",
                                            JSONObject()
                                                .put("type", "object")
                                                .put(
                                                    "properties",
                                                    JSONObject()
                                                        .put("jsonrpc", JSONObject().put("type", "string").put("example", "2.0"))
                                                        .put("id", JSONObject().put("type", "integer").put("example", 1))
                                                        .put("method", JSONObject().put("type", "string").put("example", "tools/call"))
                                                        .put("params", JSONObject().put("type", "object")),
                                                )
                                                .put("required", JSONArray().put("jsonrpc").put("method")),
                                        ),
                                    ),
                                ),
                        )
                        .put("responses", JSONObject().put("200", JSONObject().put("description", "JSON-RPC 2.0 response"))),
                ),
            )
        return JSONObject()
            .put("openapi", "3.1.0")
            .put(
                "info",
                JSONObject()
                    .put("title", "AbsentMotion Android MCP Server")
                    .put("version", McpProtocolConstants.DEFAULT_SERVER_VERSION)
                    .put("description", "Control AbsentMotion on Android using MCP JSON-RPC 2.0 commands."),
            )
            .put("servers", JSONArray().put(JSONObject().put("url", baseUrl)))
            .put(
                "components",
                JSONObject().put(
                    "securitySchemes",
                    JSONObject().put(
                        "bearerAuth",
                        JSONObject()
                            .put("type", "http")
                            .put("scheme", "bearer"),
                    ),
                ),
            )
            .put("paths", paths)
    }

    fun exportCombinedSchemaJson(serverUrl: String): JSONObject = JSONObject()
        .put("serverName", McpProtocolConstants.SERVER_NAME)
        .put("protocolVersion", McpProtocolConstants.DEFAULT_VERSION)
        .put("endpoint", serverUrl)
        .put("mcp", exportMcpToolsJson())
        .put("openai", exportOpenAiToolsJson())
        .put("gemini", exportGeminiDeclarationsJson())
        .put("openapi", exportOpenApiSchemaJson(serverUrl))
}

class McpDispatcher(
    private val handler: McpCommandHandler,
    private val configProvider: () -> McpServerConfig,
    private val serverVersion: String = McpProtocolConstants.DEFAULT_SERVER_VERSION,
    private val maxLogEntries: Int = McpProtocolConstants.MAX_LOG_ENTRIES,
    private val onLogChange: ((List<McpCommandLogEntry>) -> Unit)? = null,
    private val universalRegistry: McpRegistry? = null,
    private val dispatchContextProvider: (() -> McpDispatchContext)? = null,
) {
    private val logSeq = AtomicLong(1)
    private val logLock = Any()
    private val logEntries = ArrayDeque<McpCommandLogEntry>()

    fun history(): List<McpCommandLogEntry> = synchronized(logLock) { logEntries.toList() }

    fun clearHistory() {
        val snapshot = synchronized(logLock) {
            logEntries.clear()
            emptyList<McpCommandLogEntry>()
        }
        onLogChange?.invoke(snapshot)
    }

    private fun recordLog(
        method: String,
        toolName: String?,
        argsSummary: String,
        client: String,
        ok: Boolean,
        durationMs: Long,
        detail: String,
    ) {
        val entry = McpCommandLogEntry(
            id = logSeq.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            method = method,
            toolName = toolName,
            argsSummary = argsSummary.take(180),
            client = client,
            ok = ok,
            durationMs = durationMs.coerceAtLeast(0L),
            detail = detail.take(240),
        )
        val snapshot = synchronized(logLock) {
            logEntries.addLast(entry)
            while (logEntries.size > maxLogEntries) logEntries.removeFirst()
            logEntries.toList()
        }
        onLogChange?.invoke(snapshot)
    }

    fun dispatchJson(rawJson: String, client: String = "local"): McpResponse? {
        val start = System.currentTimeMillis()
        return when (val parsed = McpJsonRpc.parse(rawJson)) {
            is McpJsonRpc.ParseResult.Failure -> {
                recordLog(
                    method = "parse_error",
                    toolName = null,
                    argsSummary = "",
                    client = client,
                    ok = false,
                    durationMs = System.currentTimeMillis() - start,
                    detail = parsed.response.error?.message.orEmpty(),
                )
                parsed.response
            }
            is McpJsonRpc.ParseResult.Success -> dispatchRequest(parsed.request, client)
        }
    }

    fun dispatchRequest(request: McpRequest, client: String = "local"): McpResponse? {
        val start = System.currentTimeMillis()
        if (request.isNotification) {
            recordLog(
                method = request.method,
                toolName = null,
                argsSummary = summarize(request.params),
                client = client,
                ok = true,
                durationMs = System.currentTimeMillis() - start,
                detail = "notification",
            )
            return null
        }
        val config = configProvider().sanitized()
        return when (request.method) {
            "initialize" -> {
                val res = McpJsonRpc.buildInitializeResult(request.params, serverVersion)
                recordLog("initialize", null, summarize(request.params), client, true, System.currentTimeMillis() - start, res.optString("protocolVersion"))
                McpResponse.ok(request.id, res)
            }
            "ping" -> {
                recordLog("ping", null, "", client, true, System.currentTimeMillis() - start, "pong")
                McpResponse.ok(request.id, JSONObject())
            }
            "tools/list" -> {
                val toolsArr = if (config.enabled) {
                    universalRegistry?.toMcpToolsJson() ?: JSONArray().also { arr ->
                        for (tool in AndroidMcpTools.all) arr.put(tool.toMcpJson())
                    }
                } else {
                    JSONArray()
                }
                val res = JSONObject().put("tools", toolsArr)
                recordLog("tools/list", null, "", client, true, System.currentTimeMillis() - start, "${toolsArr.length()} tools")
                McpResponse.ok(request.id, res)
            }
            "tools/call" -> {
                val toolName = request.params.opt("name") as? String
                if (toolName.isNullOrBlank()) {
                    recordLog("tools/call", null, summarize(request.params), client, false, System.currentTimeMillis() - start, "Missing tool name")
                    return McpResponse.fail(request.id, McpProtocolConstants.ERR_INVALID_PARAMS, "The tool name is missing.")
                }
                val args = if (request.params.has("arguments") && request.params.opt("arguments") !== JSONObject.NULL) {
                    request.params.optJSONObject("arguments") ?: run {
                        recordLog("tools/call", toolName, "", client, false, System.currentTimeMillis() - start, "Arguments must be an object")
                        return McpResponse.fail(request.id, McpProtocolConstants.ERR_INVALID_PARAMS, "The arguments must be an object.")
                    }
                } else {
                    JSONObject()
                }
                val knownInRegistry = universalRegistry?.resolveName(toolName) != null
                if (!knownInRegistry && AndroidMcpTools.find(toolName) == null) {
                    recordLog("tools/call", toolName, summarize(args), client, false, System.currentTimeMillis() - start, "Unknown tool")
                    return McpResponse.fail(request.id, McpProtocolConstants.ERR_INVALID_PARAMS, "Unknown tool: $toolName")
                }
                val toolResult = callTool(toolName, args, client = client, nestedDepth = 0)
                McpResponse.ok(request.id, toolResult.toJson())
            }
            else -> {
                recordLog(request.method, null, summarize(request.params), client, false, System.currentTimeMillis() - start, "Unknown method")
                McpResponse.fail(request.id, McpProtocolConstants.ERR_METHOD_NOT_FOUND, "Unknown method: ${request.method}")
            }
        }
    }

    fun callTool(
        name: String,
        arguments: JSONObject,
        client: String = "local",
        nestedDepth: Int = 0,
    ): McpToolResult {
        val start = System.currentTimeMillis()
        val config = configProvider().sanitized()
        val registry = universalRegistry
        if (registry != null && registry.resolveName(name) != null) {
            val result = try {
                if (!config.enabled) {
                    McpEnvelope.error(name, McpErrorCode.DISABLED, "MCP server is disabled.").toMcpToolResult()
                } else {
                    val baseCtx = dispatchContextProvider?.invoke() ?: McpDispatchContext()
                    val ctx = baseCtx.copy(allowRemoteEdits = baseCtx.allowRemoteEdits && config.allowRemoteEdits)
                    registry.dispatch(name, arguments, ctx).toMcpToolResult()
                }
            } catch (e: OutOfMemoryError) {
                McpEnvelope.error(name, McpErrorCode.INTERNAL_ERROR, "The device ran out of memory.").toMcpToolResult()
            } catch (e: Throwable) {
                McpEnvelope.fromException(name, e).toMcpToolResult()
            }
            val detail = if (result.isError) {
                (result.content.firstOrNull() as? McpContent.Text)?.text ?: "error"
            } else {
                "ok"
            }
            recordLog(
                method = "tools/call",
                toolName = name,
                argsSummary = summarize(arguments),
                client = client,
                ok = !result.isError,
                durationMs = System.currentTimeMillis() - start,
                detail = detail,
            )
            return result
        }
        val tool = AndroidMcpTools.find(name)
            ?: return McpToolResult.error("Unknown tool: $name")
        val result = try {
            if (!config.enabled) {
                throw McpToolException("MCP server is disabled.", McpProtocolConstants.ERR_DISABLED)
            }
            if (!tool.readOnly && !config.allowRemoteEdits) {
                throw McpToolException("Remote edits are disabled in MCP settings.", McpProtocolConstants.ERR_FORBIDDEN)
            }
            AndroidMcpTools.validate(tool.inputSchema, arguments)
            executeTool(name, arguments, config, client, nestedDepth)
        } catch (e: McpToolException) {
            McpToolResult.error(e.message ?: "Command failed.")
        } catch (e: OutOfMemoryError) {
            McpToolResult.error("The device ran out of memory.")
        } catch (e: Throwable) {
            McpToolResult.error("Tool failed: ${e.message ?: e.javaClass.simpleName}")
        }
        val detail = if (result.isError) {
            (result.content.firstOrNull() as? McpContent.Text)?.text ?: "error"
        } else {
            val hasImage = result.content.any { it is McpContent.Image }
            if (hasImage) "image preview" else "ok"
        }
        recordLog(
            method = "tools/call",
            toolName = name,
            argsSummary = summarize(arguments),
            client = client,
            ok = !result.isError,
            durationMs = System.currentTimeMillis() - start,
            detail = detail,
        )
        return result
    }

    private fun executeTool(
        name: String,
        args: JSONObject,
        config: McpServerConfig,
        client: String,
        nestedDepth: Int,
    ): McpToolResult = when (name) {
        "app_status" -> McpToolResult.json(handler.appStatus())
        "list_projects" -> McpToolResult.json(handler.listProjects())
        "open_project" -> McpToolResult.json(handler.openProject(args.getString("project")))
        "create_project" -> McpToolResult.json(handler.createProject(args))
        "get_project_info" -> McpToolResult.json(handler.getProjectInfo(args.optString("project", "").takeIf { it.isNotBlank() }))
        "list_layers" -> McpToolResult.json(handler.listLayers(args.optString("project", "").takeIf { it.isNotBlank() }))
        "add_layer" -> McpToolResult.json(handler.addLayer(args))
        "update_layer" -> McpToolResult.json(handler.updateLayer(args))
        "delete_layer" -> McpToolResult.json(handler.deleteLayer(args))
        "set_keyframe" -> McpToolResult.json(handler.setKeyframe(args))
        "add_effect" -> McpToolResult.json(handler.addEffect(args))
        "remove_effect" -> McpToolResult.json(handler.removeEffect(args))
        "apply_expression" -> McpToolResult.json(handler.applyExpression(args))
        "set_playhead" -> McpToolResult.json(handler.setPlayhead(args))
        "undo" -> McpToolResult.json(handler.undo(args.optString("project", "").takeIf { it.isNotBlank() }))
        "redo" -> McpToolResult.json(handler.redo(args.optString("project", "").takeIf { it.isNotBlank() }))
        "export_preview" -> {
            val requestedSide = if (args.has("max_side")) args.getInt("max_side") else config.previewMaxSide
            val effectiveSide = requestedSide.coerceIn(64, config.previewMaxSide)
            val requestedQuality = if (args.has("quality")) args.getInt("quality") else config.previewQuality
            val effectiveQuality = requestedQuality.coerceIn(10, 100)
            val image = handler.exportPreview(args, effectiveSide, effectiveQuality)
            McpToolResult.preview(
                bytes = image.bytes,
                mimeType = image.mimeType,
                caption = "Preview at ${image.timeMs} ms, ${image.width}x${image.height} (${image.bytes.size} bytes).",
                width = image.width,
                height = image.height,
            )
        }
        "run_tool" -> McpToolResult.json(handler.runTool(args))
        "batch_commands" -> executeBatch(args, client, nestedDepth)
        else -> throw McpToolException("Unknown tool: $name")
    }

    private fun executeBatch(args: JSONObject, client: String, nestedDepth: Int): McpToolResult {
        if (nestedDepth > 0) {
            throw McpToolException("Nested batch_commands calls are not allowed.")
        }
        val commands = args.getJSONArray("commands")
        val stopOnError = args.optBoolean("stop_on_error", true)
        val results = JSONArray()
        var succeeded = 0
        var failed = 0
        for (i in 0 until commands.length()) {
            val cmd = commands.getJSONObject(i)
            val cmdName = cmd.getString("name")
            if (cmdName == "batch_commands") {
                failed++
                results.put(
                    JSONObject()
                        .put("index", i)
                        .put("name", cmdName)
                        .put("ok", false)
                        .put("error", "Nested batch_commands calls are not allowed."),
                )
                if (stopOnError) break
                continue
            }
            val cmdArgs = cmd.optJSONObject("arguments") ?: JSONObject()
            val stepResult = callTool(cmdName, cmdArgs, client = client, nestedDepth = nestedDepth + 1)
            val ok = !stepResult.isError
            if (ok) succeeded++ else failed++
            val stepJson = JSONObject()
                .put("index", i)
                .put("name", cmdName)
                .put("ok", ok)
                .put("result", stepResult.toJson())
            results.put(stepJson)
            if (!ok && stopOnError) break
        }
        return McpToolResult.json(
            JSONObject()
                .put("total", commands.length())
                .put("executed", results.length())
                .put("succeeded", succeeded)
                .put("failed", failed)
                .put("results", results),
        )
    }

    fun latestPreviewPng(): ByteArray? {
        val config = configProvider().sanitized()
        return handler.latestPreview(config.previewMaxSide, config.previewQuality)?.bytes
    }

    fun schemaJson(serverUrl: String, format: String? = null): JSONObject {
        val registry = universalRegistry
        if (registry != null) {
            return when (format?.lowercase()) {
                "openai" -> JSONObject()
                    .put("format", "openai-tools")
                    .put("tools", registry.toOpenAiToolsJson())
                "gemini" -> JSONObject()
                    .put("format", "gemini-function-declarations")
                    .put("functionDeclarations", registry.toGeminiFunctionsJson())
                "openapi" -> AndroidMcpTools.exportOpenApiSchemaJson(serverUrl)
                "mcp" -> JSONObject().put("tools", registry.toMcpToolsJson())
                else -> JSONObject()
                    .put("serverName", McpProtocolConstants.SERVER_NAME)
                    .put("protocolVersion", McpProtocolConstants.DEFAULT_VERSION)
                    .put("endpoint", serverUrl)
                    .put("commandCount", registry.size())
                    .put("mcp", JSONObject().put("tools", registry.toMcpToolsJson()))
                    .put("openai", JSONObject().put("format", "openai-tools").put("tools", registry.toOpenAiToolsJson()))
                    .put("gemini", JSONObject().put("format", "gemini-function-declarations").put("functionDeclarations", registry.toGeminiFunctionsJson()))
                    .put("openapi", AndroidMcpTools.exportOpenApiSchemaJson(serverUrl))
            }
        }
        return when (format?.lowercase()) {
            "openai" -> AndroidMcpTools.exportOpenAiToolsJson()
            "gemini" -> AndroidMcpTools.exportGeminiDeclarationsJson()
            "openapi" -> AndroidMcpTools.exportOpenApiSchemaJson(serverUrl)
            "mcp" -> AndroidMcpTools.exportMcpToolsJson()
            else -> AndroidMcpTools.exportCombinedSchemaJson(serverUrl)
        }
    }

    private fun summarize(obj: JSONObject): String {
        if (obj.length() == 0) return ""
        val raw = obj.toString()
        return if (raw.length > 140) raw.take(137) + "..." else raw
    }
}
