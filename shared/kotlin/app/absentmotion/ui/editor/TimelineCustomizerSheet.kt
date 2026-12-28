package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.ui.adaptive.RulerUnit
import app.absentmotion.ui.adaptive.SnapMode
import app.absentmotion.ui.adaptive.TimelineConfig
import app.absentmotion.ui.adaptive.TimelineMode
import app.absentmotion.ui.adaptive.TimelinePreset
import app.absentmotion.ui.adaptive.TrackDensity
import app.absentmotion.ui.adaptive.WaveformStyle
import app.absentmotion.ui.adaptive.parseHexColorSafe
import app.absentmotion.ui.theme.Am
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private val TimelineSheetPresets = listOf(
    TimelinePreset.DEFAULT,
    TimelinePreset.PRECISION_MOTION,
    TimelinePreset.FAST_CUT,
    TimelinePreset.AUDIO_SYNC,
    TimelinePreset.MINIMAL,
)

@Composable
fun TimelineCustomizerSheet(
    config: TimelineConfig,
    onConfigChange: (TimelineConfig) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val safe = remember(config) { config.validated() }

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(Am.Panel)
            .border(1.dp, Am.Line, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)),
    ) {
        SheetTopBar(
            title = "Customize Timeline",
            subtitle = "Preset: ${safe.preset.label}",
            onReset = { onConfigChange(TimelineConfig.forPreset(TimelinePreset.DEFAULT)) },
            onClose = onDismiss,
        )

        Box(Modifier.fillMaxWidth().height(1.dp).background(Am.Line))

        Column(
            Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            TimelineMiniPreview(safe, Modifier.fillMaxWidth().height(126.dp))

            SectionBlock("Presets") {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (preset in TimelineSheetPresets) {
                        SelectChip(
                            label = preset.label,
                            selected = safe.preset == preset,
                            onClick = { onConfigChange(TimelineConfig.forPreset(preset)) },
                        )
                    }
                }
            }

            SectionBlock("Appearance") {
                DockSelectorRow(
                    label = "Timeline Mode",
                    options = TimelineMode.entries,
                    selected = safe.mode,
                    labelOf = { it.label },
                    onSelect = { onConfigChange(safe.copy(preset = TimelinePreset.CUSTOM, mode = it)) },
                )
                DockSelectorRow(
                    label = "Track Density",
                    options = TrackDensity.entries,
                    selected = safe.trackDensity,
                    labelOf = { it.label },
                    onSelect = { density ->
                        onConfigChange(
                            safe.copy(
                                preset = TimelinePreset.CUSTOM,
                                trackDensity = density,
                                trackHeightPx = density.defaultTrackHeightPx,
                            ),
                        )
                    },
                )
                DockSelectorRow(
                    label = "Waveform Style",
                    options = WaveformStyle.entries,
                    selected = safe.waveformStyle,
                    labelOf = { it.label },
                    onSelect = { onConfigChange(safe.copy(preset = TimelinePreset.CUSTOM, waveformStyle = it)) },
                )
            }

            SectionBlock("Ruler & Snapping") {
                DockSelectorRow(
                    label = "Ruler Unit",
                    options = RulerUnit.entries,
                    selected = safe.rulerUnit,
                    labelOf = { it.label },
                    onSelect = { onConfigChange(safe.copy(preset = TimelinePreset.CUSTOM, rulerUnit = it)) },
                )
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text("Snap Targets", color = Am.OnDarkDim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (mode in SnapMode.entries) {
                            SelectChip(
                                label = mode.label,
                                selected = mode in safe.snapModes,
                                onClick = { onConfigChange(safe.toggleSnapMode(mode)) },
                            )
                        }
                    }
                }
                ToggleOptionRow(
                    title = "Auto-Scroll Playback",
                    subtitle = "Keep playhead centered while previewing",
                    checked = safe.autoScrollPlayback,
                    onCheckedChange = { onConfigChange(safe.copy(preset = TimelinePreset.CUSTOM, autoScrollPlayback = it)) },
                )
            }

            SectionBlock("Playhead & Sizing") {
                PlayheadColorRow(
                    selectedHex = safe.playheadColorHex,
                    onSelect = { hex -> onConfigChange(safe.copy(preset = TimelinePreset.CUSTOM, playheadColorHex = hex)) },
                )
                RatioSliderRow(
                    label = "Playhead Width",
                    valueText = "${((safe.playheadWidthDp * 10f).roundToInt() / 10f)} dp",
                    value = safe.playheadWidthDp,
                    range = TimelineConfig.MIN_PLAYHEAD_WIDTH_DP..TimelineConfig.MAX_PLAYHEAD_WIDTH_DP,
                    onChange = { onConfigChange(safe.copy(preset = TimelinePreset.CUSTOM, playheadWidthDp = it)) },
                )
                RatioSliderRow(
                    label = "Track Height",
                    valueText = "${safe.trackHeightPx} px",
                    value = safe.trackHeightPx.toFloat(),
                    range = TimelineConfig.MIN_TRACK_HEIGHT_PX.toFloat()..TimelineConfig.MAX_TRACK_HEIGHT_PX.toFloat(),
                    onChange = { onConfigChange(safe.copy(preset = TimelinePreset.CUSTOM, trackHeightPx = it.roundToInt())) },
                )
                RatioSliderRow(
                    label = "Keyframe Diamond Size",
                    valueText = "${((safe.keyframeDiamondSizeDp * 10f).roundToInt() / 10f)} dp",
                    value = safe.keyframeDiamondSizeDp,
                    range = TimelineConfig.MIN_KEYFRAME_DIAMOND_DP..TimelineConfig.MAX_KEYFRAME_DIAMOND_DP,
                    onChange = { onConfigChange(safe.copy(preset = TimelinePreset.CUSTOM, keyframeDiamondSizeDp = it)) },
                )
                RatioSliderRow(
                    label = "Thumbnail Density",
                    valueText = "${(safe.thumbnailDensity * 100f).roundToInt()}%",
                    value = safe.thumbnailDensity,
                    range = TimelineConfig.MIN_THUMBNAIL_DENSITY..TimelineConfig.MAX_THUMBNAIL_DENSITY,
                    onChange = { onConfigChange(safe.copy(preset = TimelinePreset.CUSTOM, thumbnailDensity = it)) },
                )
                RatioSliderRow(
                    label = "Pinch-Zoom Sensitivity",
                    valueText = "${((safe.pinchZoomSensitivity * 100f).roundToInt() / 100f)}x",
                    value = safe.pinchZoomSensitivity,
                    range = TimelineConfig.MIN_ZOOM_SENSITIVITY..TimelineConfig.MAX_ZOOM_SENSITIVITY,
                    onChange = { onConfigChange(safe.copy(preset = TimelinePreset.CUSTOM, pinchZoomSensitivity = it)) },
                )
            }

            SectionBlock("Timeline Controls") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val items = safe.controls
                    items.forEachIndexed { index, item ->
                        ReorderToggleRow(
                            title = item.control.label,
                            visible = item.visible,
                            canMoveUp = index > 0,
                            canMoveDown = index < items.lastIndex,
                            onMoveUp = { onConfigChange(safe.moveControl(item.control, -1)) },
                            onMoveDown = { onConfigChange(safe.moveControl(item.control, 1)) },
                            onToggleVisible = { onConfigChange(safe.withControlVisible(item.control, it)) },
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            ActionPill(
                label = "Reset Timeline to Default",
                primary = false,
                modifier = Modifier.fillMaxWidth(),
                onClick = { onConfigChange(TimelineConfig.forPreset(TimelinePreset.DEFAULT)) },
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun PlayheadColorRow(selectedHex: String, onSelect: (String) -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Playhead Color", color = Am.OnDarkDim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            for (hex in TimelineConfig.PlayheadSwatches) {
                val color = parseHexColorSafe(hex, Am.Accent)
                val selected = hex.equals(selectedHex, ignoreCase = true)
                Box(
                    Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(color)
                        .border(if (selected) 2.5.dp else 1.dp, if (selected) Am.OnDark else Am.Line, CircleShape)
                        .clickable { onSelect(hex) },
                )
            }
        }
    }
}

@Composable
private fun TimelineMiniPreview(config: TimelineConfig, modifier: Modifier = Modifier) {
    val deepest = Am.Deepest
    val line = Am.Line
    val layerBar = Am.LayerBar
    val textBar = Am.TextBar
    val audioBar = Am.AudioBar
    val audioWave = Am.AudioWave
    val diamondColor = Am.KeyDiamond
    val playheadColor = parseHexColorSafe(config.playheadColorHex, Am.Accent)

    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(deepest)
            .border(1.dp, line, RoundedCornerShape(12.dp))
            .padding(10.dp),
    ) {
        Column(Modifier.fillMaxWidth().height(106.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "TIMELINE PREVIEW · ${config.rulerUnit.label.uppercase()}",
                    color = Am.Faint,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.7.sp,
                )
                Text(
                    text = "${config.trackHeightPx}px · ${config.mode.label}",
                    color = Am.AccentLit,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Canvas(Modifier.fillMaxWidth().weight(1f)) {
                val rulerH = 14.dp.toPx()
                drawRect(line.copy(alpha = 0.35f), Offset.Zero, Size(size.width, rulerH))
                val ticks = when (config.rulerUnit) {
                    RulerUnit.FRAMES -> 24
                    RulerUnit.BEATS -> 16
                    RulerUnit.TIMECODE -> 12
                    RulerUnit.SECONDS -> 10
                }
                val tickStep = size.width / ticks
                for (i in 0..ticks) {
                    val x = i * tickStep
                    val major = i % 4 == 0
                    val topY = if (major) 2.dp.toPx() else rulerH * 0.48f
                    drawLine(line, Offset(x, topY), Offset(x, rulerH), if (major) 1.4.dp.toPx() else 1.dp.toPx())
                }

                val laneH = (config.trackHeightPx / 3.2f).dp.toPx().coerceIn(13.dp.toPx(), 24.dp.toPx())
                val gap = 4.dp.toPx()
                val r = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                val y1 = rulerH + gap + 2.dp.toPx()
                val y2 = y1 + laneH + gap
                val y3 = y2 + laneH + gap

                drawRoundRect(layerBar, Offset(8.dp.toPx(), y1), Size(size.width * 0.62f, laneH), r)
                drawRoundRect(textBar, Offset(size.width * 0.24f, y2), Size(size.width * 0.66f, laneH), r)
                drawRoundRect(audioBar, Offset(12.dp.toPx(), y3), Size(size.width * 0.84f, laneH), r)

                if (config.waveformStyle != WaveformStyle.NONE) {
                    val startX = 18.dp.toPx()
                    val endX = startX + size.width * 0.78f
                    val step = 4.dp.toPx()
                    var x = startX
                    var idx = 0
                    while (x < endX) {
                        val amp = (0.25f + 0.70f * abs(sin(idx * 0.55)).toFloat())
                        when (config.waveformStyle) {
                            WaveformStyle.HALF -> {
                                val h = amp * laneH * 0.68f
                                drawLine(audioWave, Offset(x, y3 + laneH - 2.dp.toPx()), Offset(x, y3 + laneH - 2.dp.toPx() - h), 1.6.dp.toPx())
                            }
                            WaveformStyle.FULL -> {
                                val h = amp * laneH * 0.84f
                                drawLine(audioWave, Offset(x, y3 + (laneH - h) / 2f), Offset(x, y3 + (laneH + h) / 2f), 1.6.dp.toPx())
                            }
                            WaveformStyle.MIRROR -> {
                                val mid = y3 + laneH / 2f
                                val half = amp * laneH * 0.42f
                                drawLine(audioWave, Offset(x, mid - half), Offset(x, mid + half), 1.6.dp.toPx())
                                drawLine(audioWave.copy(alpha = 0.45f), Offset(x, mid), Offset(x, mid + half * 0.65f), 2.2.dp.toPx())
                            }
                            WaveformStyle.NONE -> Unit
                        }
                        x += step
                        idx++
                    }
                }

                val diamondR = (config.keyframeDiamondSizeDp * 0.55f).dp.toPx().coerceIn(3.dp.toPx(), 8.dp.toPx())
                drawDiamond(Offset(size.width * 0.22f, y1 + laneH / 2f), diamondR, diamondColor)
                drawDiamond(Offset(size.width * 0.48f, y1 + laneH / 2f), diamondR, diamondColor)
                drawDiamond(Offset(size.width * 0.40f, y2 + laneH / 2f), diamondR, diamondColor)
                drawDiamond(Offset(size.width * 0.72f, y2 + laneH / 2f), diamondR, diamondColor)

                val playX = size.width * 0.44f
                val playStroke = config.playheadWidthDp.dp.toPx().coerceIn(1.dp.toPx(), 5.dp.toPx())
                drawLine(playheadColor, Offset(playX, 0f), Offset(playX, size.height), playStroke)
                val cap = Path().apply {
                    moveTo(playX - 4.5.dp.toPx(), 0f)
                    lineTo(playX + 4.5.dp.toPx(), 0f)
                    lineTo(playX, 7.dp.toPx())
                    close()
                }
                drawPath(cap, playheadColor)
            }
        }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawDiamond(
    center: Offset,
    radius: Float,
    color: Color,
) {
    val path = Path().apply {
        moveTo(center.x, center.y - radius)
        lineTo(center.x + radius, center.y)
        lineTo(center.x, center.y + radius)
        lineTo(center.x - radius, center.y)
        close()
    }
    drawPath(path, color)
}
