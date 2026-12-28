package app.absentmotion.ui.adaptive

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.absentmotion.ui.theme.Am

enum class EffectiveShellMode {
    MOBILE_PORTRAIT,
    LAPTOP_LANDSCAPE,
    STUDIO_WIDE,
}

data class EffectiveLayout(
    val mode: EffectiveShellMode,
    val config: LayoutConfig,
    val isAutoPromoted: Boolean,
    val showSideRail: Boolean,
    val showInspector: Boolean,
    val effectivePreviewDock: PreviewDock,
    val effectiveInspectorDock: InspectorDock,
    val effectiveTimelineDock: TimelineDock,
)

const val LAPTOP_AUTO_WIDTH_DP = 760
const val STUDIO_AUTO_WIDTH_DP = 1100
const val LEFT_HANDED_LANDSCAPE_MIN_DP = 560

private val RailBaseWidth = 52.dp
private val DividerTouchThickness = 10.dp
private val DividerVisualThickness = 2.dp
private val FloatingPreviewWidth = 220.dp
private val FloatingPreviewHeight = 132.dp
private val HeaderBarHeight = 44.dp
private val RulerStripHeight = 20.dp

fun resolveEffectiveLayout(config: LayoutConfig, widthDp: Int, heightDp: Int): EffectiveLayout {
    val safe = config.validated()
    val safeWidth = widthDp.coerceAtLeast(0)
    val safeHeight = heightDp.coerceAtLeast(0)
    val isLandscape = safeWidth > safeHeight && safeWidth > 0 && safeHeight > 0
    val isPhoneLandscape = PhoneLandscape.isPhoneLandscape(safeWidth, safeHeight)

    val mode: EffectiveShellMode
    val autoPromoted: Boolean

    when {
        safe.forceLandscapeLaptopMode -> {
            mode = if (safe.preset == LayoutPreset.STUDIO_WIDE && safeWidth >= STUDIO_AUTO_WIDTH_DP) {
                EffectiveShellMode.STUDIO_WIDE
            } else {
                EffectiveShellMode.LAPTOP_LANDSCAPE
            }
            autoPromoted = false
        }
        isLandscape && safeWidth >= STUDIO_AUTO_WIDTH_DP -> {
            mode = EffectiveShellMode.STUDIO_WIDE
            autoPromoted = safe.preset != LayoutPreset.STUDIO_WIDE
        }
        isLandscape && safeWidth >= LAPTOP_AUTO_WIDTH_DP -> {
            mode = EffectiveShellMode.LAPTOP_LANDSCAPE
            autoPromoted = safe.preset != LayoutPreset.LAPTOP_LANDSCAPE && safe.preset != LayoutPreset.LEFT_HANDED
        }
        isPhoneLandscape && safe.preset == LayoutPreset.LAPTOP_LANDSCAPE -> {
            mode = EffectiveShellMode.LAPTOP_LANDSCAPE
            autoPromoted = false
        }
        isLandscape && safeWidth >= LEFT_HANDED_LANDSCAPE_MIN_DP && safe.preset == LayoutPreset.LEFT_HANDED -> {
            mode = EffectiveShellMode.LAPTOP_LANDSCAPE
            autoPromoted = false
        }
        else -> {
            mode = EffectiveShellMode.MOBILE_PORTRAIT
            autoPromoted = false
        }
    }

    val effectivePreviewDock: PreviewDock
    val effectiveInspectorDock: InspectorDock
    val showSideRail: Boolean

    if (mode == EffectiveShellMode.MOBILE_PORTRAIT) {
        effectivePreviewDock = if (safe.previewDock == PreviewDock.FLOATING) PreviewDock.FLOATING else PreviewDock.TOP
        effectiveInspectorDock = when (safe.inspectorDock) {
            InspectorDock.HIDDEN -> InspectorDock.HIDDEN
            else -> InspectorDock.BOTTOM
        }
        showSideRail = safe.showSideRail && safeWidth >= 520
    } else {
        effectivePreviewDock = when (safe.previewDock) {
            PreviewDock.FLOATING -> PreviewDock.FLOATING
            PreviewDock.RIGHT -> PreviewDock.RIGHT
            PreviewDock.LEFT -> PreviewDock.LEFT
            PreviewDock.TOP -> if (safe.inspectorDock == InspectorDock.LEFT) PreviewDock.RIGHT else PreviewDock.LEFT
        }
        effectiveInspectorDock = when {
            safe.inspectorDock == InspectorDock.HIDDEN -> InspectorDock.HIDDEN
            effectivePreviewDock == PreviewDock.RIGHT && safe.inspectorDock == InspectorDock.BOTTOM -> InspectorDock.LEFT
            effectivePreviewDock == PreviewDock.RIGHT && safe.inspectorDock == InspectorDock.RIGHT -> InspectorDock.LEFT
            effectivePreviewDock == PreviewDock.LEFT && safe.inspectorDock == InspectorDock.BOTTOM -> InspectorDock.RIGHT
            effectivePreviewDock == PreviewDock.LEFT && safe.inspectorDock == InspectorDock.LEFT -> InspectorDock.RIGHT
            effectivePreviewDock == PreviewDock.FLOATING && safe.inspectorDock == InspectorDock.BOTTOM -> InspectorDock.RIGHT
            else -> safe.inspectorDock
        }
        showSideRail = safe.showSideRail || (autoPromoted && mode == EffectiveShellMode.STUDIO_WIDE)
    }

    return EffectiveLayout(
        mode = mode,
        config = safe,
        isAutoPromoted = autoPromoted,
        showSideRail = showSideRail,
        showInspector = effectiveInspectorDock != InspectorDock.HIDDEN,
        effectivePreviewDock = effectivePreviewDock,
        effectiveInspectorDock = effectiveInspectorDock,
        effectiveTimelineDock = safe.timelineDock,
    )
}

fun dragHorizontalRatio(
    currentRatio: Float,
    deltaPx: Float,
    totalWidthPx: Float,
    invert: Boolean,
    min: Float = LayoutConfig.MIN_INSPECTOR_WIDTH_RATIO,
    max: Float = LayoutConfig.MAX_INSPECTOR_WIDTH_RATIO,
): Float {
    if (!totalWidthPx.isFinite() || totalWidthPx <= 1f || !deltaPx.isFinite()) return currentRatio.coerceIn(min, max)
    val signed = if (invert) -deltaPx else deltaPx
    return (currentRatio + signed / totalWidthPx).coerceIn(min, max)
}

fun dragVerticalRatio(
    currentRatio: Float,
    deltaPx: Float,
    totalHeightPx: Float,
    invert: Boolean,
    min: Float = LayoutConfig.MIN_TIMELINE_HEIGHT_RATIO,
    max: Float = LayoutConfig.MAX_TIMELINE_HEIGHT_RATIO,
): Float {
    if (!totalHeightPx.isFinite() || totalHeightPx <= 1f || !deltaPx.isFinite()) return currentRatio.coerceIn(min, max)
    val signed = if (invert) -deltaPx else deltaPx
    return (currentRatio + signed / totalHeightPx).coerceIn(min, max)
}

@Composable
fun LaptopLandscapeShell(
    layoutConfig: LayoutConfig,
    timelineConfig: TimelineConfig = TimelineConfig(),
    onLayoutConfigChange: (LayoutConfig) -> Unit = {},
    header: (@Composable () -> Unit)? = null,
    toolRail: (@Composable () -> Unit)? = null,
    preview: @Composable () -> Unit,
    inspector: (@Composable () -> Unit)? = null,
    timeline: @Composable () -> Unit,
    modifier: Modifier = Modifier,
) {
    val latestConfig by rememberUpdatedState(layoutConfig.validated())
    val latestCallback by rememberUpdatedState(onLayoutConfigChange)
    val safeTimeline = timelineConfig.validated()

    BoxWithConstraints(
        modifier
            .fillMaxSize()
            .background(Am.TopBar)
            .systemBarsPadding(),
    ) {
        val density = LocalDensity.current
        val widthDp = maxWidth.value.toInt()
        val heightDp = maxHeight.value.toInt()
        val resolved = remember(latestConfig, widthDp, heightDp) {
            resolveEffectiveLayout(latestConfig, widthDp, heightDp)
        }
        val totalWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
        val totalHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
        val densityExtra = when (safeTimeline.trackDensity) {
            TrackDensity.COMPACT -> 0.90f
            TrackDensity.COMFORTABLE -> 1.0f
            TrackDensity.EXPANDED -> 1.12f
        }
        val effectiveTimelineRatio = (resolved.config.timelineHeightRatio * densityExtra)
            .coerceIn(LayoutConfig.MIN_TIMELINE_HEIGHT_RATIO, LayoutConfig.MAX_TIMELINE_HEIGHT_RATIO)
        val timelineHeight = maxHeight * effectiveTimelineRatio
        val railWidth = (RailBaseWidth * resolved.config.toolbarScale).coerceIn(40.dp, 72.dp)
        val hasInspector = resolved.showInspector && inspector != null

        Column(Modifier.fillMaxSize()) {
            if (resolved.config.showHeader && header != null) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(HeaderBarHeight * resolved.config.toolbarScale.coerceIn(0.85f, 1.2f))
                        .background(Am.TopBar),
                ) {
                    header()
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(Am.Line))
            }

            if (resolved.effectiveTimelineDock == TimelineDock.TOP) {
                TimelineDockSection(
                    height = timelineHeight,
                    showRuler = resolved.config.showRuler,
                    timelineConfig = safeTimeline,
                    timeline = timeline,
                )
                HorizontalSplitDivider(
                    onDrag = { deltaPx ->
                        val next = dragVerticalRatio(
                            currentRatio = latestConfig.timelineHeightRatio,
                            deltaPx = deltaPx,
                            totalHeightPx = totalHeightPx,
                            invert = false,
                        )
                        latestCallback(latestConfig.copy(preset = LayoutPreset.CUSTOM, timelineHeightRatio = next))
                    },
                )
            }

            Box(Modifier.fillMaxWidth().weight(1f)) {
                if (resolved.mode == EffectiveShellMode.MOBILE_PORTRAIT) {
                    MobilePortraitWorkspace(
                        config = resolved.config,
                        hasInspector = hasInspector,
                        totalHeightPx = totalHeightPx,
                        preview = preview,
                        inspector = inspector,
                        onPreviewRatioChange = { next ->
                            latestCallback(latestConfig.copy(preset = LayoutPreset.CUSTOM, previewRatio = next))
                        },
                    )
                } else {
                    Row(Modifier.fillMaxSize()) {
                        if (resolved.showSideRail && !resolved.config.sideRailOnRight && toolRail != null) {
                            SideRailContainer(railWidth, toolRail)
                        }

                        Box(Modifier.weight(1f).fillMaxHeight()) {
                            LandscapeStageArea(
                                resolved = resolved,
                                hasInspector = hasInspector,
                                totalWidthPx = totalWidthPx,
                                preview = preview,
                                inspector = inspector,
                                onInspectorRatioChange = { next ->
                                    latestCallback(latestConfig.copy(preset = LayoutPreset.CUSTOM, inspectorWidthRatio = next))
                                },
                            )
                        }

                        if (resolved.showSideRail && resolved.config.sideRailOnRight && toolRail != null) {
                            SideRailContainer(railWidth, toolRail)
                        }
                    }
                }
            }

            if (resolved.effectiveTimelineDock == TimelineDock.BOTTOM) {
                HorizontalSplitDivider(
                    onDrag = { deltaPx ->
                        val next = dragVerticalRatio(
                            currentRatio = latestConfig.timelineHeightRatio,
                            deltaPx = deltaPx,
                            totalHeightPx = totalHeightPx,
                            invert = true,
                        )
                        latestCallback(latestConfig.copy(preset = LayoutPreset.CUSTOM, timelineHeightRatio = next))
                    },
                )
                TimelineDockSection(
                    height = timelineHeight,
                    showRuler = resolved.config.showRuler,
                    timelineConfig = safeTimeline,
                    timeline = timeline,
                )
            }
        }
    }
}

@Composable
private fun SideRailContainer(width: Dp, toolRail: @Composable () -> Unit) {
    Box(Modifier.width(width).fillMaxHeight().background(Am.Panel)) {
        toolRail()
    }
    Box(Modifier.fillMaxHeight().width(1.dp).background(Am.Line))
}

@Composable
private fun LandscapeStageArea(
    resolved: EffectiveLayout,
    hasInspector: Boolean,
    totalWidthPx: Float,
    preview: @Composable () -> Unit,
    inspector: (@Composable () -> Unit)?,
    onInspectorRatioChange: (Float) -> Unit,
) {
    val inspectorFraction = resolved.config.inspectorWidthRatio
        .coerceIn(LayoutConfig.MIN_INSPECTOR_WIDTH_RATIO, LayoutConfig.MAX_INSPECTOR_WIDTH_RATIO)
    val stageFraction = (1f - inspectorFraction).coerceAtLeast(0.35f)

    if (resolved.effectivePreviewDock == PreviewDock.FLOATING) {
        Box(Modifier.fillMaxSize().background(Am.PreviewBg)) {
            if (hasInspector && inspector != null) {
                Box(Modifier.fillMaxSize().background(Am.Panel)) { inspector() }
            }
            val corner = if (resolved.effectiveInspectorDock == InspectorDock.RIGHT) Alignment.TopStart else Alignment.TopEnd
            Box(
                Modifier
                    .align(corner)
                    .padding(12.dp)
                    .width(FloatingPreviewWidth)
                    .height(FloatingPreviewHeight)
                    .shadow(8.dp, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .background(Am.PreviewBg)
                    .border(1.5.dp, Am.SelectionBorder, RoundedCornerShape(10.dp)),
            ) {
                preview()
            }
        }
        return
    }

    if (!hasInspector || inspector == null) {
        Box(Modifier.fillMaxSize().background(Am.PreviewBg)) { preview() }
        return
    }

    val inspectorOnLeft = resolved.effectiveInspectorDock == InspectorDock.LEFT
    Row(Modifier.fillMaxSize()) {
        if (inspectorOnLeft) {
            Box(Modifier.fillMaxHeight().weight(inspectorFraction).background(Am.Panel)) {
                inspector()
            }
            VerticalSplitDivider(
                onDrag = { deltaPx ->
                    onInspectorRatioChange(
                        dragHorizontalRatio(
                            currentRatio = resolved.config.inspectorWidthRatio,
                            deltaPx = deltaPx,
                            totalWidthPx = totalWidthPx,
                            invert = false,
                        ),
                    )
                },
            )
            Box(Modifier.fillMaxHeight().weight(stageFraction).background(Am.PreviewBg)) {
                preview()
            }
        } else {
            Box(Modifier.fillMaxHeight().weight(stageFraction).background(Am.PreviewBg)) {
                preview()
            }
            VerticalSplitDivider(
                onDrag = { deltaPx ->
                    onInspectorRatioChange(
                        dragHorizontalRatio(
                            currentRatio = resolved.config.inspectorWidthRatio,
                            deltaPx = deltaPx,
                            totalWidthPx = totalWidthPx,
                            invert = true,
                        ),
                    )
                },
            )
            Box(Modifier.fillMaxHeight().weight(inspectorFraction).background(Am.Panel)) {
                inspector()
            }
        }
    }
}

@Composable
private fun MobilePortraitWorkspace(
    config: LayoutConfig,
    hasInspector: Boolean,
    totalHeightPx: Float,
    preview: @Composable () -> Unit,
    inspector: (@Composable () -> Unit)?,
    onPreviewRatioChange: (Float) -> Unit,
) {
    if (config.previewDock == PreviewDock.FLOATING) {
        Box(Modifier.fillMaxSize().background(Am.Panel)) {
            if (hasInspector && inspector != null) inspector()
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
                    .width(FloatingPreviewWidth * 0.85f)
                    .height(FloatingPreviewHeight * 0.85f)
                    .shadow(6.dp, RoundedCornerShape(10.dp))
                    .clip(RoundedCornerShape(10.dp))
                    .background(Am.PreviewBg)
                    .border(1.5.dp, Am.SelectionBorder, RoundedCornerShape(10.dp)),
            ) {
                preview()
            }
        }
        return
    }
    if (!hasInspector || inspector == null) {
        Box(Modifier.fillMaxSize().background(Am.PreviewBg)) { preview() }
        return
    }
    val previewWeight = config.previewRatio.coerceIn(LayoutConfig.MIN_PREVIEW_RATIO, LayoutConfig.MAX_PREVIEW_RATIO)
    val inspectorWeight = (1f - previewWeight).coerceAtLeast(0.2f)
    Column(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxWidth().weight(previewWeight).background(Am.PreviewBg)) { preview() }
        HorizontalSplitDivider(
            onDrag = { deltaPx ->
                onPreviewRatioChange(
                    dragVerticalRatio(
                        currentRatio = config.previewRatio,
                        deltaPx = deltaPx,
                        totalHeightPx = totalHeightPx * (1f - config.timelineHeightRatio),
                        invert = false,
                        min = LayoutConfig.MIN_PREVIEW_RATIO,
                        max = LayoutConfig.MAX_PREVIEW_RATIO,
                    ),
                )
            },
        )
        Box(Modifier.fillMaxWidth().weight(inspectorWeight).background(Am.Panel)) { inspector() }
    }
}

@Composable
private fun TimelineDockSection(
    height: Dp,
    showRuler: Boolean,
    timelineConfig: TimelineConfig,
    timeline: @Composable () -> Unit,
) {
    Column(Modifier.fillMaxWidth().height(height).background(Am.TimelineBg)) {
        if (showRuler) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(RulerStripHeight)
                    .background(Am.Well),
            ) {
                Box(
                    Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(parseHexColorSafe(timelineConfig.playheadColorHex, Am.Accent).copy(alpha = 0.45f)),
                )
            }
        }
        Box(Modifier.fillMaxWidth().weight(1f)) { timeline() }
    }
}

@Composable
private fun VerticalSplitDivider(onDrag: (Float) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    val dragCallback by rememberUpdatedState(onDrag)
    Box(
        Modifier
            .fillMaxHeight()
            .width(DividerTouchThickness)
            .background(if (dragging) Am.AccentDeep.copy(alpha = 0.35f) else Am.TopBar)
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        dragCallback(dragAmount)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .width(if (dragging) 3.dp else DividerVisualThickness)
                .fillMaxHeight(0.32f)
                .clip(RoundedCornerShape(2.dp))
                .background(if (dragging) Am.Accent else Am.Line),
        )
    }
}

@Composable
private fun HorizontalSplitDivider(onDrag: (Float) -> Unit) {
    var dragging by remember { mutableStateOf(false) }
    val dragCallback by rememberUpdatedState(onDrag)
    Box(
        Modifier
            .fillMaxWidth()
            .height(DividerTouchThickness)
            .background(if (dragging) Am.AccentDeep.copy(alpha = 0.35f) else Am.TopBar)
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragStart = { dragging = true },
                    onDragEnd = { dragging = false },
                    onDragCancel = { dragging = false },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        dragCallback(dragAmount)
                    },
                )
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .height(if (dragging) 3.dp else DividerVisualThickness)
                .fillMaxWidth(0.18f)
                .clip(RoundedCornerShape(2.dp))
                .background(if (dragging) Am.Accent else Am.Line),
        )
    }
}

internal fun parseHexColorSafe(hex: String, fallback: Color): Color {
    val normalized = TimelineConfig.normalizeHexColor(hex) ?: return fallback
    val digits = normalized.substring(1)
    return try {
        val value = digits.toLong(16)
        if (digits.length == 6) Color(0xFF000000L or value) else Color(value)
    } catch (_: Throwable) {
        fallback
    }
}
