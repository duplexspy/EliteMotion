package app.absentmotion.ui.adaptive

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

enum class TrackDensity(val id: String, val label: String, val defaultTrackHeightPx: Int) {
    COMPACT("compact", "Compact", 40),
    COMFORTABLE("comfortable", "Comfortable", 56),
    EXPANDED("expanded", "Expanded", 76),
    ;

    companion object {
        fun fromId(id: String?): TrackDensity = entries.firstOrNull { it.id == id } ?: COMFORTABLE
    }
}

enum class TimelineMode(val id: String, val label: String) {
    LAYERS("layers", "Layers"),
    TRACKS("tracks", "Tracks"),
    ;

    companion object {
        fun fromId(id: String?): TimelineMode = entries.firstOrNull { it.id == id } ?: LAYERS
    }
}

enum class WaveformStyle(val id: String, val label: String) {
    NONE("none", "None"),
    HALF("half", "Half"),
    FULL("full", "Full"),
    MIRROR("mirror", "Mirror"),
    ;

    companion object {
        fun fromId(id: String?): WaveformStyle = entries.firstOrNull { it.id == id } ?: HALF
    }
}

enum class SnapMode(val id: String, val label: String) {
    PLAYHEAD("playhead", "Playhead"),
    CLIPS("clips", "Clips"),
    MARKERS("markers", "Markers"),
    BEATS("beats", "Beats"),
    GRID("grid", "Grid"),
    ;

    companion object {
        fun fromId(id: String?): SnapMode? = entries.firstOrNull { it.id == id }
    }
}

enum class RulerUnit(val id: String, val label: String) {
    SECONDS("seconds", "Seconds"),
    TIMECODE("timecode", "Timecode"),
    FRAMES("frames", "Frames"),
    BEATS("beats", "Beats"),
    ;

    companion object {
        fun fromId(id: String?): RulerUnit = entries.firstOrNull { it.id == id } ?: SECONDS
    }
}

enum class TimelineControl(val id: String, val label: String) {
    PLAY_PAUSE("play_pause", "Play / Pause"),
    FRAME_STEP("frame_step", "Frame Step"),
    SPLIT("split", "Split"),
    TRIM("trim", "Trim"),
    EXTEND("extend", "Extend"),
    ADD_KEYFRAME("add_keyframe", "Add Keyframe"),
    GRAPH("graph", "Graph"),
    SNAP("snap", "Snap"),
    MARKERS("markers", "Markers"),
    UNDO_REDO("undo_redo", "Undo / Redo"),
    LOOP("loop", "Loop"),
    ZOOM("zoom", "Zoom"),
    MODE_TOGGLE("mode_toggle", "Layers / Tracks"),
    ONION_SKIN("onion_skin", "Onion Skin"),
    SCOPES("scopes", "Scopes"),
    MIXER("mixer", "Mixer"),
    ;

    companion object {
        fun fromId(id: String?): TimelineControl? = entries.firstOrNull { it.id == id }
    }
}

data class TimelineControlItem(val control: TimelineControl, val visible: Boolean = true)

enum class TimelinePreset(val id: String, val label: String) {
    DEFAULT("default", "Default"),
    PRECISION_MOTION("precision_motion", "Precision Motion"),
    FAST_CUT("fast_cut", "Fast Cut"),
    AUDIO_SYNC("audio_sync", "Audio Sync"),
    MINIMAL("minimal", "Minimal"),
    CUSTOM("custom", "Custom"),
    ;

    companion object {
        fun fromId(id: String?): TimelinePreset = entries.firstOrNull { it.id == id } ?: DEFAULT
    }
}

data class TimelineConfig(
    val preset: TimelinePreset = TimelinePreset.DEFAULT,
    val mode: TimelineMode = TimelineMode.LAYERS,
    val trackDensity: TrackDensity = TrackDensity.COMFORTABLE,
    val waveformStyle: WaveformStyle = WaveformStyle.HALF,
    val trackHeightPx: Int = DEFAULT_TRACK_HEIGHT_PX,
    val keyframeDiamondSizeDp: Float = DEFAULT_KEYFRAME_DIAMOND_DP,
    val snapModes: Set<SnapMode> = defaultSnapModes(),
    val thumbnailDensity: Float = DEFAULT_THUMBNAIL_DENSITY,
    val playheadColorHex: String = DEFAULT_PLAYHEAD_COLOR_HEX,
    val playheadWidthDp: Float = DEFAULT_PLAYHEAD_WIDTH_DP,
    val autoScrollPlayback: Boolean = true,
    val pinchZoomSensitivity: Float = DEFAULT_ZOOM_SENSITIVITY,
    val rulerUnit: RulerUnit = RulerUnit.SECONDS,
    val controls: List<TimelineControlItem> = defaultControls(),
    val version: Int = SCHEMA_VERSION,
) {
    fun validated(): TimelineConfig {
        val seen = LinkedHashSet<TimelineControl>()
        val normalizedControls = ArrayList<TimelineControlItem>(TimelineControl.entries.size)
        for (item in controls) {
            if (seen.add(item.control)) normalizedControls.add(item)
        }
        for (control in TimelineControl.entries) {
            if (seen.add(control)) normalizedControls.add(TimelineControlItem(control, visible = true))
        }
        val safeColor = normalizeHexColor(playheadColorHex) ?: DEFAULT_PLAYHEAD_COLOR_HEX
        return copy(
            trackHeightPx = trackHeightPx.coerceIn(MIN_TRACK_HEIGHT_PX, MAX_TRACK_HEIGHT_PX),
            keyframeDiamondSizeDp = sanitizeFloat(keyframeDiamondSizeDp, DEFAULT_KEYFRAME_DIAMOND_DP, MIN_KEYFRAME_DIAMOND_DP, MAX_KEYFRAME_DIAMOND_DP),
            thumbnailDensity = sanitizeFloat(thumbnailDensity, DEFAULT_THUMBNAIL_DENSITY, MIN_THUMBNAIL_DENSITY, MAX_THUMBNAIL_DENSITY),
            playheadColorHex = safeColor,
            playheadWidthDp = sanitizeFloat(playheadWidthDp, DEFAULT_PLAYHEAD_WIDTH_DP, MIN_PLAYHEAD_WIDTH_DP, MAX_PLAYHEAD_WIDTH_DP),
            pinchZoomSensitivity = sanitizeFloat(pinchZoomSensitivity, DEFAULT_ZOOM_SENSITIVITY, MIN_ZOOM_SENSITIVITY, MAX_ZOOM_SENSITIVITY),
            controls = normalizedControls,
            version = SCHEMA_VERSION,
        )
    }

    fun visibleControls(): List<TimelineControlItem> = validated().controls.filter { it.visible }

    fun withControlVisible(control: TimelineControl, visible: Boolean): TimelineConfig {
        val base = validated()
        return base.copy(
            preset = TimelinePreset.CUSTOM,
            controls = base.controls.map { if (it.control == control) it.copy(visible = visible) else it },
        )
    }

    fun moveControl(control: TimelineControl, delta: Int): TimelineConfig {
        val base = validated()
        val list = base.controls.toMutableList()
        val index = list.indexOfFirst { it.control == control }
        if (index < 0) return base
        val target = (index + delta).coerceIn(0, list.lastIndex)
        if (target == index) return base
        val item = list.removeAt(index)
        list.add(target, item)
        return base.copy(preset = TimelinePreset.CUSTOM, controls = list)
    }

    fun toggleSnapMode(mode: SnapMode): TimelineConfig {
        val next = if (mode in snapModes) snapModes - mode else snapModes + mode
        return validated().copy(preset = TimelinePreset.CUSTOM, snapModes = next)
    }

    fun toJson(): String {
        val v = validated()
        val root = JSONObject()
        root.put("version", v.version)
        root.put("preset", v.preset.id)
        root.put("mode", v.mode.id)
        root.put("trackDensity", v.trackDensity.id)
        root.put("waveformStyle", v.waveformStyle.id)
        root.put("trackHeightPx", v.trackHeightPx)
        root.put("keyframeDiamondSizeDp", v.keyframeDiamondSizeDp.toDouble())
        root.put("snapModes", JSONArray().apply { SnapMode.entries.filter { it in v.snapModes }.forEach { put(it.id) } })
        root.put("thumbnailDensity", v.thumbnailDensity.toDouble())
        root.put("playheadColorHex", v.playheadColorHex)
        root.put("playheadWidthDp", v.playheadWidthDp.toDouble())
        root.put("autoScrollPlayback", v.autoScrollPlayback)
        root.put("pinchZoomSensitivity", v.pinchZoomSensitivity.toDouble())
        root.put("rulerUnit", v.rulerUnit.id)
        root.put(
            "controls",
            JSONArray().apply {
                v.controls.forEach { item ->
                    put(JSONObject().put("control", item.control.id).put("visible", item.visible))
                }
            },
        )
        return root.toString()
    }

    companion object {
        const val SCHEMA_VERSION = 1
        const val DEFAULT_TRACK_HEIGHT_PX = 56
        const val MIN_TRACK_HEIGHT_PX = 28
        const val MAX_TRACK_HEIGHT_PX = 140
        const val DEFAULT_KEYFRAME_DIAMOND_DP = 9f
        const val MIN_KEYFRAME_DIAMOND_DP = 5f
        const val MAX_KEYFRAME_DIAMOND_DP = 18f
        const val DEFAULT_THUMBNAIL_DENSITY = 1.0f
        const val MIN_THUMBNAIL_DENSITY = 0.25f
        const val MAX_THUMBNAIL_DENSITY = 2.0f
        const val DEFAULT_PLAYHEAD_COLOR_HEX = "#F07850"
        const val DEFAULT_PLAYHEAD_WIDTH_DP = 2f
        const val MIN_PLAYHEAD_WIDTH_DP = 1f
        const val MAX_PLAYHEAD_WIDTH_DP = 6f
        const val DEFAULT_ZOOM_SENSITIVITY = 1.0f
        const val MIN_ZOOM_SENSITIVITY = 0.4f
        const val MAX_ZOOM_SENSITIVITY = 2.5f

        val PlayheadSwatches: List<String> = listOf(
            "#F07850",
            "#38BDF8",
            "#00FFA8",
            "#F2C14E",
            "#FF4D4D",
            "#FFFFFF",
        )

        fun defaultSnapModes(): Set<SnapMode> = setOf(SnapMode.PLAYHEAD, SnapMode.CLIPS, SnapMode.MARKERS)

        fun defaultControls(): List<TimelineControlItem> = TimelineControl.entries.map { TimelineControlItem(it, visible = true) }

        fun isValidHexColor(value: String?): Boolean = normalizeHexColor(value) != null

        fun normalizeHexColor(value: String?): String? {
            if (value == null) return null
            val trimmed = value.trim()
            if (!trimmed.startsWith('#')) return null
            val digits = trimmed.substring(1)
            if (digits.length != 6 && digits.length != 8) return null
            for (ch in digits) {
                val ok = ch in '0'..'9' || ch in 'a'..'f' || ch in 'A'..'F'
                if (!ok) return null
            }
            return "#" + digits.uppercase()
        }

        fun forPreset(preset: TimelinePreset): TimelineConfig = when (preset) {
            TimelinePreset.DEFAULT -> TimelineConfig(preset = TimelinePreset.DEFAULT)
            TimelinePreset.PRECISION_MOTION -> TimelineConfig(
                preset = TimelinePreset.PRECISION_MOTION,
                mode = TimelineMode.LAYERS,
                trackDensity = TrackDensity.EXPANDED,
                waveformStyle = WaveformStyle.HALF,
                trackHeightPx = 76,
                keyframeDiamondSizeDp = 12f,
                snapModes = setOf(SnapMode.PLAYHEAD, SnapMode.CLIPS, SnapMode.MARKERS, SnapMode.GRID),
                thumbnailDensity = 1.25f,
                playheadColorHex = "#38BDF8",
                playheadWidthDp = 2.5f,
                autoScrollPlayback = true,
                pinchZoomSensitivity = 0.8f,
                rulerUnit = RulerUnit.FRAMES,
                controls = controlsWithVisible(
                    setOf(
                        TimelineControl.PLAY_PAUSE,
                        TimelineControl.FRAME_STEP,
                        TimelineControl.ADD_KEYFRAME,
                        TimelineControl.GRAPH,
                        TimelineControl.SNAP,
                        TimelineControl.MARKERS,
                        TimelineControl.UNDO_REDO,
                        TimelineControl.ZOOM,
                        TimelineControl.ONION_SKIN,
                        TimelineControl.MODE_TOGGLE,
                    ),
                ),
            )
            TimelinePreset.FAST_CUT -> TimelineConfig(
                preset = TimelinePreset.FAST_CUT,
                mode = TimelineMode.TRACKS,
                trackDensity = TrackDensity.COMPACT,
                waveformStyle = WaveformStyle.FULL,
                trackHeightPx = 42,
                keyframeDiamondSizeDp = 7f,
                snapModes = setOf(SnapMode.PLAYHEAD, SnapMode.CLIPS),
                thumbnailDensity = 1.5f,
                playheadColorHex = "#F07850",
                playheadWidthDp = 2f,
                autoScrollPlayback = true,
                pinchZoomSensitivity = 1.4f,
                rulerUnit = RulerUnit.TIMECODE,
                controls = controlsWithVisible(
                    setOf(
                        TimelineControl.PLAY_PAUSE,
                        TimelineControl.SPLIT,
                        TimelineControl.TRIM,
                        TimelineControl.EXTEND,
                        TimelineControl.UNDO_REDO,
                        TimelineControl.SNAP,
                        TimelineControl.LOOP,
                        TimelineControl.ZOOM,
                        TimelineControl.MODE_TOGGLE,
                    ),
                ),
            )
            TimelinePreset.AUDIO_SYNC -> TimelineConfig(
                preset = TimelinePreset.AUDIO_SYNC,
                mode = TimelineMode.TRACKS,
                trackDensity = TrackDensity.EXPANDED,
                waveformStyle = WaveformStyle.MIRROR,
                trackHeightPx = 84,
                keyframeDiamondSizeDp = 9f,
                snapModes = setOf(SnapMode.PLAYHEAD, SnapMode.BEATS, SnapMode.MARKERS, SnapMode.CLIPS),
                thumbnailDensity = 0.75f,
                playheadColorHex = "#00FFA8",
                playheadWidthDp = 2.5f,
                autoScrollPlayback = true,
                pinchZoomSensitivity = 1.15f,
                rulerUnit = RulerUnit.BEATS,
                controls = controlsWithVisible(
                    setOf(
                        TimelineControl.PLAY_PAUSE,
                        TimelineControl.MARKERS,
                        TimelineControl.SNAP,
                        TimelineControl.SPLIT,
                        TimelineControl.MIXER,
                        TimelineControl.LOOP,
                        TimelineControl.UNDO_REDO,
                        TimelineControl.ZOOM,
                        TimelineControl.SCOPES,
                    ),
                ),
            )
            TimelinePreset.MINIMAL -> TimelineConfig(
                preset = TimelinePreset.MINIMAL,
                mode = TimelineMode.LAYERS,
                trackDensity = TrackDensity.COMPACT,
                waveformStyle = WaveformStyle.NONE,
                trackHeightPx = 36,
                keyframeDiamondSizeDp = 8f,
                snapModes = setOf(SnapMode.PLAYHEAD),
                thumbnailDensity = 0.5f,
                playheadColorHex = "#FFFFFF",
                playheadWidthDp = 1.5f,
                autoScrollPlayback = false,
                pinchZoomSensitivity = 1.0f,
                rulerUnit = RulerUnit.SECONDS,
                controls = controlsWithVisible(
                    setOf(
                        TimelineControl.PLAY_PAUSE,
                        TimelineControl.SPLIT,
                        TimelineControl.ADD_KEYFRAME,
                        TimelineControl.UNDO_REDO,
                        TimelineControl.ZOOM,
                    ),
                ),
            )
            TimelinePreset.CUSTOM -> TimelineConfig(preset = TimelinePreset.CUSTOM)
        }

        private fun controlsWithVisible(visible: Set<TimelineControl>): List<TimelineControlItem> {
            val ordered = ArrayList<TimelineControlItem>(TimelineControl.entries.size)
            for (control in TimelineControl.entries) {
                ordered.add(TimelineControlItem(control, visible = control in visible))
            }
            return ordered
        }

        fun fromJson(raw: String?): TimelineConfig {
            if (raw.isNullOrBlank()) return forPreset(TimelinePreset.DEFAULT)
            return try {
                val root = JSONObject(raw)
                val preset = TimelinePreset.fromId(root.optString("preset", TimelinePreset.DEFAULT.id))
                val defaults = forPreset(preset)
                val snapArray = root.optJSONArray("snapModes")
                val snapModes = if (snapArray != null) {
                    val parsed = LinkedHashSet<SnapMode>()
                    for (i in 0 until snapArray.length()) {
                        SnapMode.fromId(snapArray.optString(i, ""))?.let { parsed.add(it) }
                    }
                    parsed
                } else {
                    defaults.snapModes
                }
                val controlsList = ArrayList<TimelineControlItem>()
                val controlsArray = root.optJSONArray("controls")
                if (controlsArray != null) {
                    for (i in 0 until controlsArray.length()) {
                        val obj = controlsArray.optJSONObject(i) ?: continue
                        val control = TimelineControl.fromId(obj.optString("control", "")) ?: continue
                        controlsList.add(TimelineControlItem(control, obj.optBoolean("visible", true)))
                    }
                }
                val trackHeight = if (root.has("trackHeightPx") && !root.isNull("trackHeightPx")) {
                    val rawHeight = root.opt("trackHeightPx")
                    if (rawHeight is Number) {
                        rawHeight.toInt()
                    } else if (rawHeight is String) {
                        rawHeight.toIntOrNull() ?: defaults.trackHeightPx
                    } else {
                        defaults.trackHeightPx
                    }
                } else {
                    defaults.trackHeightPx
                }
                TimelineConfig(
                    preset = preset,
                    mode = if (root.has("mode") && !root.isNull("mode")) TimelineMode.fromId(root.optString("mode")) else defaults.mode,
                    trackDensity = if (root.has("trackDensity") && !root.isNull("trackDensity")) TrackDensity.fromId(root.optString("trackDensity")) else defaults.trackDensity,
                    waveformStyle = if (root.has("waveformStyle") && !root.isNull("waveformStyle")) WaveformStyle.fromId(root.optString("waveformStyle")) else defaults.waveformStyle,
                    trackHeightPx = trackHeight,
                    keyframeDiamondSizeDp = readFloat(root, "keyframeDiamondSizeDp", defaults.keyframeDiamondSizeDp),
                    snapModes = snapModes,
                    thumbnailDensity = readFloat(root, "thumbnailDensity", defaults.thumbnailDensity),
                    playheadColorHex = if (root.has("playheadColorHex") && !root.isNull("playheadColorHex")) root.optString("playheadColorHex") else defaults.playheadColorHex,
                    playheadWidthDp = readFloat(root, "playheadWidthDp", defaults.playheadWidthDp),
                    autoScrollPlayback = readBoolean(root, "autoScrollPlayback", defaults.autoScrollPlayback),
                    pinchZoomSensitivity = readFloat(root, "pinchZoomSensitivity", defaults.pinchZoomSensitivity),
                    rulerUnit = if (root.has("rulerUnit") && !root.isNull("rulerUnit")) RulerUnit.fromId(root.optString("rulerUnit")) else defaults.rulerUnit,
                    controls = if (controlsList.isEmpty()) defaults.controls else controlsList,
                    version = SCHEMA_VERSION,
                ).validated()
            } catch (_: Throwable) {
                forPreset(TimelinePreset.DEFAULT)
            }
        }
    }
}

object TimelineConfigStore {
    const val PREFS_NAME = "editor_timeline"
    const val KEY_CONFIG = "timeline_config_json"

    fun serialize(config: TimelineConfig): String = config.toJson()

    fun deserialize(raw: String?): TimelineConfig = TimelineConfig.fromJson(raw)

    fun load(prefs: SharedPreferences): TimelineConfig = deserialize(prefs.getString(KEY_CONFIG, null))

    fun save(prefs: SharedPreferences, config: TimelineConfig) {
        prefs.edit().putString(KEY_CONFIG, serialize(config)).apply()
    }

    fun resetToPreset(prefs: SharedPreferences, preset: TimelinePreset): TimelineConfig {
        val next = TimelineConfig.forPreset(preset)
        save(prefs, next)
        return next
    }
}
