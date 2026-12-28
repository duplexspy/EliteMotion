package app.absentmotion.ui.adaptive

import android.content.SharedPreferences
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

private class InMemorySharedPreferences : SharedPreferences {
    private val data = HashMap<String, Any?>()

    override fun getAll(): MutableMap<String, *> = HashMap(data)
    override fun getString(key: String?, defValue: String?): String? = (data[key] as? String) ?: defValue
    @Suppress("UNCHECKED_CAST")
    override fun getStringSet(key: String?, defValues: MutableSet<String>?): MutableSet<String>? =
        (data[key] as? MutableSet<String>) ?: defValues
    override fun getInt(key: String?, defValue: Int): Int = (data[key] as? Int) ?: defValue
    override fun getLong(key: String?, defValue: Long): Long = (data[key] as? Long) ?: defValue
    override fun getFloat(key: String?, defValue: Float): Float = (data[key] as? Float) ?: defValue
    override fun getBoolean(key: String?, defValue: Boolean): Boolean = (data[key] as? Boolean) ?: defValue
    override fun contains(key: String?): Boolean = data.containsKey(key)
    override fun edit(): SharedPreferences.Editor = InMemoryEditor(data)
    override fun registerOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit
    override fun unregisterOnSharedPreferenceChangeListener(listener: SharedPreferences.OnSharedPreferenceChangeListener?) = Unit

    private class InMemoryEditor(private val target: HashMap<String, Any?>) : SharedPreferences.Editor {
        private val pending = HashMap<String, Any?>()
        private val removals = HashSet<String>()
        private var clearAll = false

        override fun putString(key: String?, value: String?): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
        override fun putStringSet(key: String?, values: MutableSet<String>?): SharedPreferences.Editor = apply {
            if (key != null) pending[key] = values?.toMutableSet()
        }
        override fun putInt(key: String?, value: Int): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
        override fun putLong(key: String?, value: Long): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
        override fun putFloat(key: String?, value: Float): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
        override fun putBoolean(key: String?, value: Boolean): SharedPreferences.Editor = apply { if (key != null) pending[key] = value }
        override fun remove(key: String?): SharedPreferences.Editor = apply { if (key != null) removals.add(key) }
        override fun clear(): SharedPreferences.Editor = apply { clearAll = true }
        override fun commit(): Boolean {
            apply()
            return true
        }
        override fun apply() {
            if (clearAll) target.clear()
            for (k in removals) target.remove(k)
            for ((k, v) in pending) {
                if (v == null) target.remove(k) else target[k] = v
            }
            pending.clear()
            removals.clear()
            clearAll = false
        }
    }
}

class LayoutAndTimelineConfigTest {

    @Test fun allLayoutPresetsAreValidAndDistinct() {
        for (preset in LayoutPreset.entries) {
            val cfg = LayoutConfig.forPreset(preset)
            assertEquals(preset, cfg.preset)
            assertEquals(cfg, cfg.validated())
            assertTrue(cfg.previewRatio in LayoutConfig.MIN_PREVIEW_RATIO..LayoutConfig.MAX_PREVIEW_RATIO)
            assertTrue(cfg.inspectorWidthRatio in LayoutConfig.MIN_INSPECTOR_WIDTH_RATIO..LayoutConfig.MAX_INSPECTOR_WIDTH_RATIO)
            assertTrue(cfg.timelineHeightRatio in LayoutConfig.MIN_TIMELINE_HEIGHT_RATIO..LayoutConfig.MAX_TIMELINE_HEIGHT_RATIO)
            assertTrue(cfg.toolbarScale in LayoutConfig.MIN_TOOLBAR_SCALE..LayoutConfig.MAX_TOOLBAR_SCALE)
            assertEquals(ToolbarAction.entries.size, cfg.toolbarItems.size)
            assertEquals(PanelSlot.entries.size, cfg.panelOrder.order.size)
        }
        assertTrue(LayoutConfig.forPreset(LayoutPreset.LAPTOP_LANDSCAPE).forceLandscapeLaptopMode)
        assertTrue(LayoutConfig.forPreset(LayoutPreset.STUDIO_WIDE).showSideRail)
        assertTrue(LayoutConfig.forPreset(LayoutPreset.LEFT_HANDED).sideRailOnRight)
        assertEquals(InspectorDock.LEFT, LayoutConfig.forPreset(LayoutPreset.LEFT_HANDED).inspectorDock)
        assertEquals(InspectorDock.HIDDEN, LayoutConfig.forPreset(LayoutPreset.COMPACT).inspectorDock)
        assertFalse(LayoutConfig.forPreset(LayoutPreset.COMPACT).showHeader)
        assertFalse(LayoutConfig.forPreset(LayoutPreset.COMPACT).showRuler)
    }

    @Test fun layoutValidationClampsExtremeAndNonFiniteRatios() {
        val dirty = LayoutConfig(
            previewRatio = -5f,
            inspectorWidthRatio = Float.POSITIVE_INFINITY,
            timelineHeightRatio = Float.NaN,
            toolbarScale = 9.9f,
            panelOrder = PanelOrder(listOf(PanelSlot.TIMELINE, PanelSlot.TIMELINE)),
            toolbarItems = listOf(ToolbarItem(ToolbarAction.EXPORT, visible = false), ToolbarItem(ToolbarAction.EXPORT, visible = true)),
        )
        val clean = dirty.validated()
        assertEquals(LayoutConfig.MIN_PREVIEW_RATIO, clean.previewRatio, 0.0001f)
        assertEquals(LayoutConfig.DEFAULT_INSPECTOR_WIDTH_RATIO, clean.inspectorWidthRatio, 0.0001f)
        assertEquals(LayoutConfig.DEFAULT_TIMELINE_HEIGHT_RATIO, clean.timelineHeightRatio, 0.0001f)
        assertEquals(LayoutConfig.MAX_TOOLBAR_SCALE, clean.toolbarScale, 0.0001f)
        assertEquals(PanelSlot.entries.size, clean.panelOrder.order.size)
        assertEquals(PanelSlot.TIMELINE, clean.panelOrder.order.first())
        assertEquals(ToolbarAction.entries.size, clean.toolbarItems.size)
        assertFalse(clean.toolbarItems.first { it.action == ToolbarAction.EXPORT }.visible)
    }

    @Test fun layoutJsonRoundTripAndMalformedFallback() {
        for (preset in LayoutPreset.entries) {
            val original = LayoutConfig.forPreset(preset)
            val decoded = LayoutStore.deserialize(LayoutStore.serialize(original))
            assertEquals(original, decoded)
        }

        val custom = LayoutConfig.forPreset(LayoutPreset.STUDIO_WIDE)
            .copy(
                preset = LayoutPreset.CUSTOM,
                previewDock = PreviewDock.FLOATING,
                inspectorDock = InspectorDock.LEFT,
                timelineDock = TimelineDock.TOP,
                previewRatio = 0.61f,
                inspectorWidthRatio = 0.33f,
                timelineHeightRatio = 0.27f,
                toolbarScale = 1.15f,
                showRuler = false,
                forceLandscapeLaptopMode = true,
            )
            .moveToolbarItem(ToolbarAction.EXPORT, -5)
            .withToolbarItemVisible(ToolbarAction.GRAPH, false)

        val roundTripped = LayoutStore.deserialize(LayoutStore.serialize(custom))
        assertEquals(custom, roundTripped)
        assertEquals(ToolbarAction.EXPORT, roundTripped.toolbarItems[5].action)
        assertFalse(roundTripped.toolbarItems.first { it.action == ToolbarAction.GRAPH }.visible)

        val fallback = LayoutConfig.forPreset(LayoutPreset.MOBILE_PORTRAIT)
        assertEquals(fallback, LayoutStore.deserialize(null))
        assertEquals(fallback, LayoutStore.deserialize(""))
        assertEquals(fallback, LayoutStore.deserialize("   "))
        assertEquals(fallback, LayoutStore.deserialize("{not valid json"))
        assertEquals(fallback, LayoutStore.deserialize("[1,2,3]"))

        val badFields = LayoutStore.deserialize(
            """{"preset":"unknown","previewDock":"invalid","inspectorDock":42,"previewRatio":"nope","timelineHeightRatio":99,"toolbarScale":-2}""",
        )
        assertEquals(LayoutPreset.MOBILE_PORTRAIT, badFields.preset)
        assertEquals(PreviewDock.TOP, badFields.previewDock)
        assertEquals(InspectorDock.BOTTOM, badFields.inspectorDock)
        assertEquals(LayoutConfig.MAX_TIMELINE_HEIGHT_RATIO, badFields.timelineHeightRatio, 0.0001f)
        assertEquals(LayoutConfig.MIN_TOOLBAR_SCALE, badFields.toolbarScale, 0.0001f)
    }

    @Test fun layoutStorePersistsToolbarReorderAndResetsToPreset() {
        val prefs = InMemorySharedPreferences()
        val initial = LayoutStore.load(prefs)
        assertEquals(LayoutPreset.MOBILE_PORTRAIT, initial.preset)

        val edited = initial
            .moveToolbarItem(ToolbarAction.SETTINGS, -1)
            .withToolbarItemVisible(ToolbarAction.SNAPPING, false)
        LayoutStore.save(prefs, edited)

        val loaded = LayoutStore.load(prefs)
        assertEquals(LayoutPreset.CUSTOM, loaded.preset)
        assertEquals(ToolbarAction.SETTINGS, loaded.toolbarItems[ToolbarAction.entries.size - 2].action)
        assertFalse(loaded.toolbarItems.first { it.action == ToolbarAction.SNAPPING }.visible)

        val reset = LayoutStore.resetToPreset(prefs, LayoutPreset.LAPTOP_LANDSCAPE)
        assertEquals(LayoutPreset.LAPTOP_LANDSCAPE, reset.preset)
        assertEquals(reset, LayoutStore.load(prefs))
    }

    @Test fun panelOrderMoveBounds() {
        val order = PanelOrder()
        assertEquals(PanelSlot.PREVIEW, order.move(PanelSlot.PREVIEW, -1).order.first())
        val movedDown = order.move(PanelSlot.PREVIEW, 2)
        assertEquals(PanelSlot.PREVIEW, movedDown.order[2])
        val movedEnd = order.move(PanelSlot.TOOL_RAIL, 5)
        assertEquals(PanelSlot.TOOL_RAIL, movedEnd.order.last())
    }

    @Test fun allTimelinePresetsValidateAndRoundTrip() {
        for (preset in TimelinePreset.entries) {
            val cfg = TimelineConfig.forPreset(preset)
            assertEquals(preset, cfg.preset)
            assertEquals(cfg, cfg.validated())
            assertTrue(cfg.trackHeightPx in TimelineConfig.MIN_TRACK_HEIGHT_PX..TimelineConfig.MAX_TRACK_HEIGHT_PX)
            assertTrue(cfg.keyframeDiamondSizeDp in TimelineConfig.MIN_KEYFRAME_DIAMOND_DP..TimelineConfig.MAX_KEYFRAME_DIAMOND_DP)
            assertTrue(cfg.thumbnailDensity in TimelineConfig.MIN_THUMBNAIL_DENSITY..TimelineConfig.MAX_THUMBNAIL_DENSITY)
            assertTrue(cfg.playheadWidthDp in TimelineConfig.MIN_PLAYHEAD_WIDTH_DP..TimelineConfig.MAX_PLAYHEAD_WIDTH_DP)
            assertTrue(cfg.pinchZoomSensitivity in TimelineConfig.MIN_ZOOM_SENSITIVITY..TimelineConfig.MAX_ZOOM_SENSITIVITY)
            assertTrue(TimelineConfig.isValidHexColor(cfg.playheadColorHex))
            assertEquals(cfg, TimelineConfigStore.deserialize(TimelineConfigStore.serialize(cfg)))
        }

        assertEquals(WaveformStyle.MIRROR, TimelineConfig.forPreset(TimelinePreset.AUDIO_SYNC).waveformStyle)
        assertEquals(RulerUnit.BEATS, TimelineConfig.forPreset(TimelinePreset.AUDIO_SYNC).rulerUnit)
        assertEquals(RulerUnit.FRAMES, TimelineConfig.forPreset(TimelinePreset.PRECISION_MOTION).rulerUnit)
        assertEquals(TimelineMode.TRACKS, TimelineConfig.forPreset(TimelinePreset.FAST_CUT).mode)
        assertEquals(WaveformStyle.NONE, TimelineConfig.forPreset(TimelinePreset.MINIMAL).waveformStyle)
    }

    @Test fun timelineValidationClampsAndSanitizesColors() {
        val dirty = TimelineConfig(
            trackHeightPx = 999,
            keyframeDiamondSizeDp = 1f,
            thumbnailDensity = Float.NaN,
            playheadColorHex = "not-a-color",
            playheadWidthDp = 100f,
            pinchZoomSensitivity = -3f,
            controls = listOf(TimelineControlItem(TimelineControl.MIXER, visible = false)),
        )
        val clean = dirty.validated()
        assertEquals(TimelineConfig.MAX_TRACK_HEIGHT_PX, clean.trackHeightPx)
        assertEquals(TimelineConfig.MIN_KEYFRAME_DIAMOND_DP, clean.keyframeDiamondSizeDp, 0.0001f)
        assertEquals(TimelineConfig.DEFAULT_THUMBNAIL_DENSITY, clean.thumbnailDensity, 0.0001f)
        assertEquals(TimelineConfig.DEFAULT_PLAYHEAD_COLOR_HEX, clean.playheadColorHex)
        assertEquals(TimelineConfig.MAX_PLAYHEAD_WIDTH_DP, clean.playheadWidthDp, 0.0001f)
        assertEquals(TimelineConfig.MIN_ZOOM_SENSITIVITY, clean.pinchZoomSensitivity, 0.0001f)
        assertEquals(TimelineControl.entries.size, clean.controls.size)
        assertFalse(clean.controls.first { it.control == TimelineControl.MIXER }.visible)

        assertTrue(TimelineConfig.isValidHexColor("#00ffa8"))
        assertTrue(TimelineConfig.isValidHexColor("#CC38BDF8"))
        assertFalse(TimelineConfig.isValidHexColor("38BDF8"))
        assertFalse(TimelineConfig.isValidHexColor("#12345"))
        assertFalse(TimelineConfig.isValidHexColor("#GGGGGG"))
    }

    @Test fun timelineStorePersistsReorderingSnapAndHandlesMalformedJson() {
        val prefs = InMemorySharedPreferences()
        val edited = TimelineConfig.forPreset(TimelinePreset.DEFAULT)
            .moveControl(TimelineControl.GRAPH, -3)
            .withControlVisible(TimelineControl.SCOPES, false)
            .toggleSnapMode(SnapMode.BEATS)
            .copy(playheadColorHex = "#38bdf8")

        TimelineConfigStore.save(prefs, edited)
        val loaded = TimelineConfigStore.load(prefs)
        assertEquals(edited.validated(), loaded)
        assertEquals("#38BDF8", loaded.playheadColorHex)
        assertTrue(SnapMode.BEATS in loaded.snapModes)
        assertFalse(loaded.controls.first { it.control == TimelineControl.SCOPES }.visible)

        val fallback = TimelineConfig.forPreset(TimelinePreset.DEFAULT)
        assertEquals(fallback, TimelineConfigStore.deserialize("{broken"))
        assertEquals(fallback, TimelineConfigStore.deserialize(null))

        val reset = TimelineConfigStore.resetToPreset(prefs, TimelinePreset.AUDIO_SYNC)
        assertEquals(TimelinePreset.AUDIO_SYNC, reset.preset)
        assertEquals(reset, TimelineConfigStore.load(prefs))
    }

    @Test fun resolveEffectiveLayoutCoversAllFormFactors() {
        val mobile = LayoutConfig.forPreset(LayoutPreset.MOBILE_PORTRAIT)

        val portraitPhone = resolveEffectiveLayout(mobile, widthDp = 390, heightDp = 844)
        assertEquals(EffectiveShellMode.MOBILE_PORTRAIT, portraitPhone.mode)
        assertEquals(PreviewDock.TOP, portraitPhone.effectivePreviewDock)
        assertEquals(InspectorDock.BOTTOM, portraitPhone.effectiveInspectorDock)
        assertFalse(portraitPhone.isAutoPromoted)

        val forcedOnPortrait = resolveEffectiveLayout(
            mobile.copy(forceLandscapeLaptopMode = true),
            widthDp = 390,
            heightDp = 844,
        )
        assertEquals(EffectiveShellMode.LAPTOP_LANDSCAPE, forcedOnPortrait.mode)
        assertEquals(PreviewDock.LEFT, forcedOnPortrait.effectivePreviewDock)
        assertEquals(InspectorDock.RIGHT, forcedOnPortrait.effectiveInspectorDock)
        assertFalse(forcedOnPortrait.isAutoPromoted)

        val landscapePhoneAuto = resolveEffectiveLayout(mobile, widthDp = 844, heightDp = 390)
        assertEquals(EffectiveShellMode.LAPTOP_LANDSCAPE, landscapePhoneAuto.mode)
        assertTrue(landscapePhoneAuto.isAutoPromoted)

        val laptopPresetOnNarrowLandscape = resolveEffectiveLayout(
            LayoutConfig.forPreset(LayoutPreset.LAPTOP_LANDSCAPE),
            widthDp = 700,
            heightDp = 380,
        )
        assertEquals(EffectiveShellMode.LAPTOP_LANDSCAPE, laptopPresetOnNarrowLandscape.mode)
        assertTrue(laptopPresetOnNarrowLandscape.showSideRail)

        val foldablePortrait = resolveEffectiveLayout(mobile, widthDp = 700, heightDp = 840)
        assertEquals(EffectiveShellMode.MOBILE_PORTRAIT, foldablePortrait.mode)

        val foldableLandscape = resolveEffectiveLayout(mobile, widthDp = 840, heightDp = 700)
        assertEquals(EffectiveShellMode.LAPTOP_LANDSCAPE, foldableLandscape.mode)
        assertTrue(foldableLandscape.isAutoPromoted)

        val tabletLandscape = resolveEffectiveLayout(mobile, widthDp = 1280, heightDp = 800)
        assertEquals(EffectiveShellMode.STUDIO_WIDE, tabletLandscape.mode)
        assertTrue(tabletLandscape.isAutoPromoted)
        assertTrue(tabletLandscape.showSideRail)

        val tabletPortrait = resolveEffectiveLayout(mobile, widthDp = 1024, heightDp = 1366)
        assertEquals(EffectiveShellMode.MOBILE_PORTRAIT, tabletPortrait.mode)

        val leftHanded = resolveEffectiveLayout(
            LayoutConfig.forPreset(LayoutPreset.LEFT_HANDED),
            widthDp = 844,
            heightDp = 390,
        )
        assertEquals(EffectiveShellMode.LAPTOP_LANDSCAPE, leftHanded.mode)
        assertEquals(PreviewDock.RIGHT, leftHanded.effectivePreviewDock)
        assertEquals(InspectorDock.LEFT, leftHanded.effectiveInspectorDock)
        assertTrue(leftHanded.config.sideRailOnRight)

        val compact = resolveEffectiveLayout(
            LayoutConfig.forPreset(LayoutPreset.COMPACT),
            widthDp = 900,
            heightDp = 420,
        )
        assertEquals(EffectiveShellMode.LAPTOP_LANDSCAPE, compact.mode)
        assertFalse(compact.showInspector)
        assertEquals(InspectorDock.HIDDEN, compact.effectiveInspectorDock)
    }

    @Test fun dividerDragMathClampsAndHandlesDegenerateSizes() {
        assertEquals(0.38f, dragHorizontalRatio(0.28f, deltaPx = 100f, totalWidthPx = 1000f, invert = false), 0.0001f)
        assertEquals(0.18f, dragHorizontalRatio(0.28f, deltaPx = 100f, totalWidthPx = 1000f, invert = true), 0.0001f)
        assertEquals(LayoutConfig.MAX_INSPECTOR_WIDTH_RATIO, dragHorizontalRatio(0.40f, deltaPx = 900f, totalWidthPx = 1000f, invert = false), 0.0001f)
        assertEquals(LayoutConfig.MIN_INSPECTOR_WIDTH_RATIO, dragHorizontalRatio(0.20f, deltaPx = -900f, totalWidthPx = 1000f, invert = false), 0.0001f)
        assertEquals(0.28f, dragHorizontalRatio(0.28f, deltaPx = 100f, totalWidthPx = 0f, invert = false), 0.0001f)
        assertEquals(0.28f, dragHorizontalRatio(0.28f, deltaPx = Float.NaN, totalWidthPx = 1000f, invert = false), 0.0001f)

        assertEquals(0.40f, dragVerticalRatio(0.30f, deltaPx = 80f, totalHeightPx = 800f, invert = false), 0.0001f)
        assertEquals(0.20f, dragVerticalRatio(0.30f, deltaPx = 80f, totalHeightPx = 800f, invert = true), 0.0001f)
        assertEquals(LayoutConfig.MAX_TIMELINE_HEIGHT_RATIO, dragVerticalRatio(0.50f, deltaPx = 900f, totalHeightPx = 800f, invert = false), 0.0001f)
        assertEquals(LayoutConfig.MIN_TIMELINE_HEIGHT_RATIO, dragVerticalRatio(0.20f, deltaPx = -900f, totalHeightPx = 800f, invert = false), 0.0001f)
        assertEquals(0.30f, dragVerticalRatio(0.30f, deltaPx = 50f, totalHeightPx = 0f, invert = false), 0.0001f)

        assertNotNull(parseHexColorSafe("#F07850", androidx.compose.ui.graphics.Color.White))
    }
}
