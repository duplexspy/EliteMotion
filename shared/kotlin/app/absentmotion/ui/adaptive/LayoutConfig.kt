package app.absentmotion.ui.adaptive

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

enum class LayoutPreset(val id: String, val label: String) {
    MOBILE_PORTRAIT("mobile_portrait", "Mobile"),
    LAPTOP_LANDSCAPE("laptop_landscape", "Laptop Landscape"),
    STUDIO_WIDE("studio_wide", "Studio Wide"),
    LEFT_HANDED("left_handed", "Left-Handed"),
    COMPACT("compact", "Compact"),
    CUSTOM("custom", "Custom"),
    ;

    companion object {
        fun fromId(id: String?): LayoutPreset = entries.firstOrNull { it.id == id } ?: MOBILE_PORTRAIT
    }
}

enum class PreviewDock(val id: String, val label: String) {
    TOP("top", "Top"),
    LEFT("left", "Left"),
    RIGHT("right", "Right"),
    FLOATING("floating", "Floating"),
    ;

    companion object {
        fun fromId(id: String?): PreviewDock = entries.firstOrNull { it.id == id } ?: TOP
    }
}

enum class InspectorDock(val id: String, val label: String) {
    BOTTOM("bottom", "Bottom"),
    LEFT("left", "Left"),
    RIGHT("right", "Right"),
    HIDDEN("hidden", "Hidden"),
    ;

    companion object {
        fun fromId(id: String?): InspectorDock = entries.firstOrNull { it.id == id } ?: BOTTOM
    }
}

enum class TimelineDock(val id: String, val label: String) {
    BOTTOM("bottom", "Bottom"),
    TOP("top", "Top"),
    ;

    companion object {
        fun fromId(id: String?): TimelineDock = entries.firstOrNull { it.id == id } ?: BOTTOM
    }
}

enum class PanelSlot(val id: String, val label: String) {
    PREVIEW("preview", "Preview"),
    INSPECTOR("inspector", "Inspector"),
    TIMELINE("timeline", "Timeline"),
    TOOL_RAIL("tool_rail", "Tool Rail"),
    ;

    companion object {
        fun fromId(id: String?): PanelSlot? = entries.firstOrNull { it.id == id }
    }
}

data class PanelOrder(val order: List<PanelSlot> = PanelSlot.entries) {
    fun normalized(): PanelOrder {
        val seen = LinkedHashSet<PanelSlot>()
        for (slot in order) seen.add(slot)
        for (slot in PanelSlot.entries) seen.add(slot)
        return PanelOrder(seen.toList())
    }

    fun move(slot: PanelSlot, delta: Int): PanelOrder {
        val list = normalized().order.toMutableList()
        val index = list.indexOf(slot)
        if (index < 0) return PanelOrder(list)
        val target = (index + delta).coerceIn(0, list.lastIndex)
        if (target == index) return PanelOrder(list)
        list.removeAt(index)
        list.add(target, slot)
        return PanelOrder(list)
    }
}

enum class ToolbarAction(val id: String, val label: String) {
    PLAY("play", "Play / Pause"),
    UNDO("undo", "Undo"),
    REDO("redo", "Redo"),
    SPLIT("split", "Split"),
    TRIM("trim", "Trim"),
    ADD_LAYER("add_layer", "Add Layer"),
    KEYFRAME("keyframe", "Keyframe"),
    GRAPH("graph", "Graph"),
    SNAPPING("snapping", "Snapping"),
    LAYOUT("layout", "Layout"),
    EXPORT("export", "Export"),
    SETTINGS("settings", "Settings"),
    ;

    companion object {
        fun fromId(id: String?): ToolbarAction? = entries.firstOrNull { it.id == id }
    }
}

data class ToolbarItem(val action: ToolbarAction, val visible: Boolean = true)

data class LayoutConfig(
    val preset: LayoutPreset = LayoutPreset.MOBILE_PORTRAIT,
    val previewDock: PreviewDock = PreviewDock.TOP,
    val inspectorDock: InspectorDock = InspectorDock.BOTTOM,
    val timelineDock: TimelineDock = TimelineDock.BOTTOM,
    val panelOrder: PanelOrder = PanelOrder(),
    val toolbarItems: List<ToolbarItem> = defaultToolbarItems(),
    val previewRatio: Float = DEFAULT_PREVIEW_RATIO,
    val inspectorWidthRatio: Float = DEFAULT_INSPECTOR_WIDTH_RATIO,
    val timelineHeightRatio: Float = DEFAULT_TIMELINE_HEIGHT_RATIO,
    val toolbarScale: Float = DEFAULT_TOOLBAR_SCALE,
    val showSideRail: Boolean = false,
    val showRuler: Boolean = true,
    val showHeader: Boolean = true,
    val forceLandscapeLaptopMode: Boolean = false,
    val sideRailOnRight: Boolean = false,
    val version: Int = SCHEMA_VERSION,
) {
    fun validated(): LayoutConfig {
        val seen = LinkedHashSet<ToolbarAction>()
        val normalizedToolbar = ArrayList<ToolbarItem>(ToolbarAction.entries.size)
        for (item in toolbarItems) {
            if (seen.add(item.action)) normalizedToolbar.add(item)
        }
        for (action in ToolbarAction.entries) {
            if (seen.add(action)) normalizedToolbar.add(ToolbarItem(action, visible = true))
        }
        return copy(
            panelOrder = panelOrder.normalized(),
            toolbarItems = normalizedToolbar,
            previewRatio = sanitizeFloat(previewRatio, DEFAULT_PREVIEW_RATIO, MIN_PREVIEW_RATIO, MAX_PREVIEW_RATIO),
            inspectorWidthRatio = sanitizeFloat(inspectorWidthRatio, DEFAULT_INSPECTOR_WIDTH_RATIO, MIN_INSPECTOR_WIDTH_RATIO, MAX_INSPECTOR_WIDTH_RATIO),
            timelineHeightRatio = sanitizeFloat(timelineHeightRatio, DEFAULT_TIMELINE_HEIGHT_RATIO, MIN_TIMELINE_HEIGHT_RATIO, MAX_TIMELINE_HEIGHT_RATIO),
            toolbarScale = sanitizeFloat(toolbarScale, DEFAULT_TOOLBAR_SCALE, MIN_TOOLBAR_SCALE, MAX_TOOLBAR_SCALE),
            version = SCHEMA_VERSION,
        )
    }

    fun visibleToolbarItems(): List<ToolbarItem> = validated().toolbarItems.filter { it.visible }

    fun withToolbarItemVisible(action: ToolbarAction, visible: Boolean): LayoutConfig {
        val base = validated()
        return base.copy(
            preset = LayoutPreset.CUSTOM,
            toolbarItems = base.toolbarItems.map { if (it.action == action) it.copy(visible = visible) else it },
        )
    }

    fun moveToolbarItem(action: ToolbarAction, delta: Int): LayoutConfig {
        val base = validated()
        val list = base.toolbarItems.toMutableList()
        val index = list.indexOfFirst { it.action == action }
        if (index < 0) return base
        val target = (index + delta).coerceIn(0, list.lastIndex)
        if (target == index) return base
        val item = list.removeAt(index)
        list.add(target, item)
        return base.copy(preset = LayoutPreset.CUSTOM, toolbarItems = list)
    }

    fun toJson(): String {
        val v = validated()
        val root = JSONObject()
        root.put("version", v.version)
        root.put("preset", v.preset.id)
        root.put("previewDock", v.previewDock.id)
        root.put("inspectorDock", v.inspectorDock.id)
        root.put("timelineDock", v.timelineDock.id)
        root.put("panelOrder", JSONArray().apply { v.panelOrder.order.forEach { put(it.id) } })
        root.put(
            "toolbarItems",
            JSONArray().apply {
                v.toolbarItems.forEach { item ->
                    put(JSONObject().put("action", item.action.id).put("visible", item.visible))
                }
            },
        )
        root.put("previewRatio", v.previewRatio.toDouble())
        root.put("inspectorWidthRatio", v.inspectorWidthRatio.toDouble())
        root.put("timelineHeightRatio", v.timelineHeightRatio.toDouble())
        root.put("toolbarScale", v.toolbarScale.toDouble())
        root.put("showSideRail", v.showSideRail)
        root.put("showRuler", v.showRuler)
        root.put("showHeader", v.showHeader)
        root.put("forceLandscapeLaptopMode", v.forceLandscapeLaptopMode)
        root.put("sideRailOnRight", v.sideRailOnRight)
        return root.toString()
    }

    companion object {
        const val SCHEMA_VERSION = 1
        const val DEFAULT_PREVIEW_RATIO = 0.56f
        const val MIN_PREVIEW_RATIO = 0.25f
        const val MAX_PREVIEW_RATIO = 0.80f
        const val DEFAULT_INSPECTOR_WIDTH_RATIO = 0.28f
        const val MIN_INSPECTOR_WIDTH_RATIO = 0.16f
        const val MAX_INSPECTOR_WIDTH_RATIO = 0.48f
        const val DEFAULT_TIMELINE_HEIGHT_RATIO = 0.30f
        const val MIN_TIMELINE_HEIGHT_RATIO = 0.15f
        const val MAX_TIMELINE_HEIGHT_RATIO = 0.55f
        const val DEFAULT_TOOLBAR_SCALE = 1.0f
        const val MIN_TOOLBAR_SCALE = 0.75f
        const val MAX_TOOLBAR_SCALE = 1.40f

        fun defaultToolbarItems(): List<ToolbarItem> = ToolbarAction.entries.map { ToolbarItem(it, visible = true) }

        fun forPreset(preset: LayoutPreset): LayoutConfig = when (preset) {
            LayoutPreset.MOBILE_PORTRAIT -> LayoutConfig(
                preset = LayoutPreset.MOBILE_PORTRAIT,
                previewDock = PreviewDock.TOP,
                inspectorDock = InspectorDock.BOTTOM,
                timelineDock = TimelineDock.BOTTOM,
                panelOrder = PanelOrder(listOf(PanelSlot.PREVIEW, PanelSlot.TIMELINE, PanelSlot.INSPECTOR, PanelSlot.TOOL_RAIL)),
                previewRatio = 0.56f,
                inspectorWidthRatio = 0.28f,
                timelineHeightRatio = 0.32f,
                toolbarScale = 1.0f,
                showSideRail = false,
                showRuler = true,
                showHeader = true,
                forceLandscapeLaptopMode = false,
                sideRailOnRight = false,
            )
            LayoutPreset.LAPTOP_LANDSCAPE -> LayoutConfig(
                preset = LayoutPreset.LAPTOP_LANDSCAPE,
                previewDock = PreviewDock.LEFT,
                inspectorDock = InspectorDock.RIGHT,
                timelineDock = TimelineDock.BOTTOM,
                panelOrder = PanelOrder(listOf(PanelSlot.TOOL_RAIL, PanelSlot.PREVIEW, PanelSlot.INSPECTOR, PanelSlot.TIMELINE)),
                previewRatio = 0.68f,
                inspectorWidthRatio = 0.30f,
                timelineHeightRatio = 0.30f,
                toolbarScale = 0.95f,
                showSideRail = true,
                showRuler = true,
                showHeader = true,
                forceLandscapeLaptopMode = true,
                sideRailOnRight = false,
            )
            LayoutPreset.STUDIO_WIDE -> LayoutConfig(
                preset = LayoutPreset.STUDIO_WIDE,
                previewDock = PreviewDock.LEFT,
                inspectorDock = InspectorDock.RIGHT,
                timelineDock = TimelineDock.BOTTOM,
                panelOrder = PanelOrder(listOf(PanelSlot.TOOL_RAIL, PanelSlot.PREVIEW, PanelSlot.INSPECTOR, PanelSlot.TIMELINE)),
                previewRatio = 0.64f,
                inspectorWidthRatio = 0.32f,
                timelineHeightRatio = 0.34f,
                toolbarScale = 1.0f,
                showSideRail = true,
                showRuler = true,
                showHeader = true,
                forceLandscapeLaptopMode = true,
                sideRailOnRight = false,
            )
            LayoutPreset.LEFT_HANDED -> LayoutConfig(
                preset = LayoutPreset.LEFT_HANDED,
                previewDock = PreviewDock.RIGHT,
                inspectorDock = InspectorDock.LEFT,
                timelineDock = TimelineDock.BOTTOM,
                panelOrder = PanelOrder(listOf(PanelSlot.INSPECTOR, PanelSlot.PREVIEW, PanelSlot.TOOL_RAIL, PanelSlot.TIMELINE)),
                previewRatio = 0.68f,
                inspectorWidthRatio = 0.28f,
                timelineHeightRatio = 0.30f,
                toolbarScale = 1.0f,
                showSideRail = true,
                showRuler = true,
                showHeader = true,
                forceLandscapeLaptopMode = false,
                sideRailOnRight = true,
            )
            LayoutPreset.COMPACT -> LayoutConfig(
                preset = LayoutPreset.COMPACT,
                previewDock = PreviewDock.LEFT,
                inspectorDock = InspectorDock.HIDDEN,
                timelineDock = TimelineDock.BOTTOM,
                panelOrder = PanelOrder(listOf(PanelSlot.PREVIEW, PanelSlot.TIMELINE, PanelSlot.INSPECTOR, PanelSlot.TOOL_RAIL)),
                toolbarItems = ToolbarAction.entries.map { action ->
                    ToolbarItem(
                        action,
                        visible = action in setOf(
                            ToolbarAction.PLAY,
                            ToolbarAction.UNDO,
                            ToolbarAction.REDO,
                            ToolbarAction.SPLIT,
                            ToolbarAction.KEYFRAME,
                            ToolbarAction.EXPORT,
                            ToolbarAction.SETTINGS,
                        ),
                    )
                },
                previewRatio = 0.72f,
                inspectorWidthRatio = 0.22f,
                timelineHeightRatio = 0.24f,
                toolbarScale = 0.85f,
                showSideRail = false,
                showRuler = false,
                showHeader = false,
                forceLandscapeLaptopMode = false,
                sideRailOnRight = false,
            )
            LayoutPreset.CUSTOM -> LayoutConfig(preset = LayoutPreset.CUSTOM)
        }

        fun fromJson(raw: String?): LayoutConfig {
            if (raw.isNullOrBlank()) return forPreset(LayoutPreset.MOBILE_PORTRAIT)
            return try {
                val root = JSONObject(raw)
                val panelOrderList = ArrayList<PanelSlot>()
                val orderArray = root.optJSONArray("panelOrder")
                if (orderArray != null) {
                    for (i in 0 until orderArray.length()) {
                        PanelSlot.fromId(orderArray.optString(i, ""))?.let { panelOrderList.add(it) }
                    }
                }
                val toolbarList = ArrayList<ToolbarItem>()
                val toolbarArray = root.optJSONArray("toolbarItems")
                if (toolbarArray != null) {
                    for (i in 0 until toolbarArray.length()) {
                        val obj = toolbarArray.optJSONObject(i) ?: continue
                        val action = ToolbarAction.fromId(obj.optString("action", "")) ?: continue
                        val visible = obj.optBoolean("visible", true)
                        toolbarList.add(ToolbarItem(action, visible))
                    }
                }
                val preset = LayoutPreset.fromId(root.optString("preset", LayoutPreset.MOBILE_PORTRAIT.id))
                val defaults = forPreset(preset)
                LayoutConfig(
                    preset = preset,
                    previewDock = if (root.has("previewDock") && !root.isNull("previewDock")) PreviewDock.fromId(root.optString("previewDock")) else defaults.previewDock,
                    inspectorDock = if (root.has("inspectorDock") && !root.isNull("inspectorDock")) InspectorDock.fromId(root.optString("inspectorDock")) else defaults.inspectorDock,
                    timelineDock = if (root.has("timelineDock") && !root.isNull("timelineDock")) TimelineDock.fromId(root.optString("timelineDock")) else defaults.timelineDock,
                    panelOrder = if (panelOrderList.isEmpty()) defaults.panelOrder else PanelOrder(panelOrderList),
                    toolbarItems = if (toolbarList.isEmpty()) defaults.toolbarItems else toolbarList,
                    previewRatio = readFloat(root, "previewRatio", defaults.previewRatio),
                    inspectorWidthRatio = readFloat(root, "inspectorWidthRatio", defaults.inspectorWidthRatio),
                    timelineHeightRatio = readFloat(root, "timelineHeightRatio", defaults.timelineHeightRatio),
                    toolbarScale = readFloat(root, "toolbarScale", defaults.toolbarScale),
                    showSideRail = readBoolean(root, "showSideRail", defaults.showSideRail),
                    showRuler = readBoolean(root, "showRuler", defaults.showRuler),
                    showHeader = readBoolean(root, "showHeader", defaults.showHeader),
                    forceLandscapeLaptopMode = readBoolean(root, "forceLandscapeLaptopMode", defaults.forceLandscapeLaptopMode),
                    sideRailOnRight = readBoolean(root, "sideRailOnRight", defaults.sideRailOnRight),
                    version = SCHEMA_VERSION,
                ).validated()
            } catch (_: Throwable) {
                forPreset(LayoutPreset.MOBILE_PORTRAIT)
            }
        }
    }
}

object LayoutStore {
    const val PREFS_NAME = "editor_layout"
    const val KEY_CONFIG = "layout_config_json"

    fun serialize(config: LayoutConfig): String = config.toJson()

    fun deserialize(raw: String?): LayoutConfig = LayoutConfig.fromJson(raw)

    fun load(prefs: SharedPreferences): LayoutConfig = deserialize(prefs.getString(KEY_CONFIG, null))

    fun save(prefs: SharedPreferences, config: LayoutConfig) {
        prefs.edit().putString(KEY_CONFIG, serialize(config)).apply()
    }

    fun resetToPreset(prefs: SharedPreferences, preset: LayoutPreset): LayoutConfig {
        val next = LayoutConfig.forPreset(preset)
        save(prefs, next)
        return next
    }
}

internal fun sanitizeFloat(value: Float, fallback: Float, min: Float, max: Float): Float {
    val safe = if (value.isFinite()) value else fallback
    return safe.coerceIn(min, max)
}

internal fun readFloat(obj: JSONObject, key: String, fallback: Float): Float {
    if (!obj.has(key) || obj.isNull(key)) return fallback
    val raw = obj.opt(key)
    val parsed = if (raw is Number) {
        raw.toFloat()
    } else if (raw is String) {
        raw.toFloatOrNull() ?: fallback
    } else {
        fallback
    }
    return if (parsed.isFinite()) parsed else fallback
}

internal fun readBoolean(obj: JSONObject, key: String, fallback: Boolean): Boolean {
    if (!obj.has(key) || obj.isNull(key)) return fallback
    val raw = obj.opt(key)
    return if (raw is Boolean) {
        raw
    } else if (raw is String) {
        raw.toBooleanStrictOrNull() ?: fallback
    } else {
        fallback
    }
}
