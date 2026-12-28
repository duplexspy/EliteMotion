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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.ui.adaptive.EffectiveShellMode
import app.absentmotion.ui.adaptive.InspectorDock
import app.absentmotion.ui.adaptive.LayoutConfig
import app.absentmotion.ui.adaptive.LayoutPreset
import app.absentmotion.ui.adaptive.LayoutStore
import app.absentmotion.ui.adaptive.PreviewDock
import app.absentmotion.ui.adaptive.TimelineDock
import app.absentmotion.ui.adaptive.resolveEffectiveLayout
import app.absentmotion.ui.editor.panels.ThinSlider
import app.absentmotion.ui.editor.panels.ThinSwitch
import app.absentmotion.ui.theme.Am
import kotlin.math.roundToInt

private val SheetPresets = listOf(
    LayoutPreset.MOBILE_PORTRAIT,
    LayoutPreset.LAPTOP_LANDSCAPE,
    LayoutPreset.STUDIO_WIDE,
    LayoutPreset.LEFT_HANDED,
    LayoutPreset.COMPACT,
)

@Composable
fun LayoutCustomizerSheet(
    config: LayoutConfig,
    onConfigChange: (LayoutConfig) -> Unit,
    onDismiss: () -> Unit,
    onExportJson: ((String) -> Unit)? = null,
    onImportJson: ((String) -> LayoutConfig?)? = null,
    modifier: Modifier = Modifier,
) {
    val safe = remember(config) { config.validated() }
    var jsonDrawerOpen by remember { mutableStateOf(false) }
    var jsonText by remember { mutableStateOf("") }
    var jsonStatus by remember { mutableStateOf<String?>(null) }

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp))
            .background(Am.Panel)
            .border(1.dp, Am.Line, RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp)),
    ) {
        SheetTopBar(
            title = "Customize Layout",
            subtitle = "Active preset: ${safe.preset.label}",
            onReset = {
                jsonStatus = null
                onConfigChange(LayoutConfig.forPreset(LayoutPreset.MOBILE_PORTRAIT))
            },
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
            LayoutWireframePreview(safe, Modifier.fillMaxWidth().height(148.dp))

            SectionBlock("Presets") {
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (preset in SheetPresets) {
                        SelectChip(
                            label = preset.label,
                            selected = safe.preset == preset,
                            onClick = { onConfigChange(LayoutConfig.forPreset(preset)) },
                        )
                    }
                }
            }

            SectionBlock("Workspace Mode") {
                ToggleOptionRow(
                    title = "Laptop Landscape Mode",
                    subtitle = "Force side-by-side preview, inspector, and bottom timeline",
                    checked = safe.forceLandscapeLaptopMode,
                    onCheckedChange = { onConfigChange(safe.copy(preset = LayoutPreset.CUSTOM, forceLandscapeLaptopMode = it)) },
                )
                ToggleOptionRow(
                    title = "Side Tool Rail",
                    subtitle = "Show vertical quick-tool strip alongside the canvas",
                    checked = safe.showSideRail,
                    onCheckedChange = { onConfigChange(safe.copy(preset = LayoutPreset.CUSTOM, showSideRail = it)) },
                )
                ToggleOptionRow(
                    title = "Rail on Right Edge",
                    subtitle = "Flip tool rail to right side for left-handed grip",
                    checked = safe.sideRailOnRight,
                    onCheckedChange = { onConfigChange(safe.copy(preset = LayoutPreset.CUSTOM, sideRailOnRight = it)) },
                )
                ToggleOptionRow(
                    title = "Timeline Ruler",
                    subtitle = "Display time markings above the tracks",
                    checked = safe.showRuler,
                    onCheckedChange = { onConfigChange(safe.copy(preset = LayoutPreset.CUSTOM, showRuler = it)) },
                )
                ToggleOptionRow(
                    title = "Editor Header",
                    subtitle = "Show top project title and export bar",
                    checked = safe.showHeader,
                    onCheckedChange = { onConfigChange(safe.copy(preset = LayoutPreset.CUSTOM, showHeader = it)) },
                )
            }

            SectionBlock("Panel Docking") {
                DockSelectorRow(
                    label = "Preview",
                    options = PreviewDock.entries,
                    selected = safe.previewDock,
                    labelOf = { it.label },
                    onSelect = { onConfigChange(safe.copy(preset = LayoutPreset.CUSTOM, previewDock = it)) },
                )
                DockSelectorRow(
                    label = "Inspector",
                    options = InspectorDock.entries,
                    selected = safe.inspectorDock,
                    labelOf = { it.label },
                    onSelect = { onConfigChange(safe.copy(preset = LayoutPreset.CUSTOM, inspectorDock = it)) },
                )
                DockSelectorRow(
                    label = "Timeline",
                    options = TimelineDock.entries,
                    selected = safe.timelineDock,
                    labelOf = { it.label },
                    onSelect = { onConfigChange(safe.copy(preset = LayoutPreset.CUSTOM, timelineDock = it)) },
                )
            }

            SectionBlock("Split Ratios") {
                RatioSliderRow(
                    label = "Preview Size",
                    valueText = "${(safe.previewRatio * 100f).roundToInt()}%",
                    value = safe.previewRatio,
                    range = LayoutConfig.MIN_PREVIEW_RATIO..LayoutConfig.MAX_PREVIEW_RATIO,
                    onChange = { onConfigChange(safe.copy(preset = LayoutPreset.CUSTOM, previewRatio = it)) },
                )
                RatioSliderRow(
                    label = "Inspector Width",
                    valueText = "${(safe.inspectorWidthRatio * 100f).roundToInt()}%",
                    value = safe.inspectorWidthRatio,
                    range = LayoutConfig.MIN_INSPECTOR_WIDTH_RATIO..LayoutConfig.MAX_INSPECTOR_WIDTH_RATIO,
                    onChange = { onConfigChange(safe.copy(preset = LayoutPreset.CUSTOM, inspectorWidthRatio = it)) },
                )
                RatioSliderRow(
                    label = "Timeline Height",
                    valueText = "${(safe.timelineHeightRatio * 100f).roundToInt()}%",
                    value = safe.timelineHeightRatio,
                    range = LayoutConfig.MIN_TIMELINE_HEIGHT_RATIO..LayoutConfig.MAX_TIMELINE_HEIGHT_RATIO,
                    onChange = { onConfigChange(safe.copy(preset = LayoutPreset.CUSTOM, timelineHeightRatio = it)) },
                )
                RatioSliderRow(
                    label = "Toolbar Scale",
                    valueText = "${(safe.toolbarScale * 100f).roundToInt()}%",
                    value = safe.toolbarScale,
                    range = LayoutConfig.MIN_TOOLBAR_SCALE..LayoutConfig.MAX_TOOLBAR_SCALE,
                    onChange = { onConfigChange(safe.copy(preset = LayoutPreset.CUSTOM, toolbarScale = it)) },
                )
            }

            SectionBlock("Toolbar Buttons") {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    val items = safe.toolbarItems
                    items.forEachIndexed { index, item ->
                        ReorderToggleRow(
                            title = item.action.label,
                            visible = item.visible,
                            canMoveUp = index > 0,
                            canMoveDown = index < items.lastIndex,
                            onMoveUp = { onConfigChange(safe.moveToolbarItem(item.action, -1)) },
                            onMoveDown = { onConfigChange(safe.moveToolbarItem(item.action, 1)) },
                            onToggleVisible = { onConfigChange(safe.withToolbarItemVisible(item.action, it)) },
                        )
                    }
                }
            }

            SectionBlock("Import / Export JSON") {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ActionPill(
                        label = "Export JSON",
                        primary = true,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val encoded = LayoutStore.serialize(safe)
                            jsonText = encoded
                            jsonDrawerOpen = true
                            jsonStatus = "Exported current layout JSON"
                            onExportJson?.invoke(encoded)
                        },
                    )
                    ActionPill(
                        label = if (jsonDrawerOpen) "Hide Editor" else "Import JSON",
                        primary = false,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            jsonDrawerOpen = !jsonDrawerOpen
                            jsonStatus = null
                        },
                    )
                }

                if (jsonDrawerOpen) {
                    Spacer(Modifier.height(6.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp, max = 168.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Am.Deepest)
                            .border(1.dp, Am.Line, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                    ) {
                        BasicTextField(
                            value = jsonText,
                            onValueChange = { jsonText = it },
                            textStyle = TextStyle(
                                color = Am.OnDark,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            ),
                            cursorBrush = SolidColor(Am.Accent),
                            modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = jsonStatus ?: "Paste layout JSON and tap Apply",
                            color = Am.Caption,
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f).padding(end = 8.dp),
                        )
                        ActionPill(
                            label = "Apply JSON",
                            primary = true,
                            onClick = {
                                val trimmed = jsonText.trim()
                                if (trimmed.isEmpty() || !trimmed.startsWith("{")) {
                                    jsonStatus = "Invalid JSON object"
                                } else {
                                    val imported = onImportJson?.invoke(trimmed) ?: LayoutStore.deserialize(trimmed)
                                    onConfigChange(imported)
                                    jsonStatus = "Applied layout (${imported.preset.label})"
                                }
                            },
                        )
                    }
                }
            }

            Spacer(Modifier.height(4.dp))
            ActionPill(
                label = "Reset to Mobile Default",
                primary = false,
                modifier = Modifier.fillMaxWidth(),
                onClick = {
                    jsonStatus = null
                    onConfigChange(LayoutConfig.forPreset(LayoutPreset.MOBILE_PORTRAIT))
                },
            )
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun LayoutWireframePreview(config: LayoutConfig, modifier: Modifier = Modifier) {
    val resolved = remember(config) {
        val sampleWidth = if (config.forceLandscapeLaptopMode || config.preset == LayoutPreset.LAPTOP_LANDSCAPE || config.preset == LayoutPreset.STUDIO_WIDE) 1024 else 412
        val sampleHeight = if (sampleWidth >= 1000) 640 else 860
        resolveEffectiveLayout(config, sampleWidth, sampleHeight)
    }
    val deepest = Am.Deepest
    val line = Am.Line
    val headerBg = Am.TopBar
    val railBg = Am.Button
    val previewBg = Am.PreviewBg
    val inspectorBg = Am.PanelInset
    val timelineBg = Am.TimelineBg
    val accent = Am.Accent
    val accentLit = Am.AccentLit

    Box(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(deepest)
            .border(1.dp, line, RoundedCornerShape(12.dp))
            .padding(10.dp),
    ) {
        Column(Modifier.fillMaxWidth().height(128.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "LIVE PREVIEW",
                    color = Am.Faint,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                )
                Text(
                    text = when (resolved.mode) {
                        EffectiveShellMode.STUDIO_WIDE -> "Studio Wide"
                        EffectiveShellMode.LAPTOP_LANDSCAPE -> "Laptop Landscape"
                        EffectiveShellMode.MOBILE_PORTRAIT -> "Portrait"
                    },
                    color = accentLit,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
            Canvas(Modifier.fillMaxWidth().weight(1f)) {
                val pad = 3.dp.toPx()
                val gap = 3.dp.toPx()
                val radius = CornerRadius(4.dp.toPx(), 4.dp.toPx())
                var top = pad
                var bottom = size.height - pad
                val left = pad
                val right = size.width - pad

                if (config.showHeader) {
                    val h = (size.height * 0.12f).coerceAtLeast(8.dp.toPx())
                    drawRoundRect(headerBg, Offset(left, top), Size(right - left, h), radius)
                    drawRoundRect(accent.copy(alpha = 0.65f), Offset(left + 6.dp.toPx(), top + h * 0.35f), Size(20.dp.toPx(), h * 0.3f), CornerRadius(2.dp.toPx()))
                    top += h + gap
                }

                val availableH = (bottom - top).coerceAtLeast(24.dp.toPx())
                val timelineH = (availableH * config.timelineHeightRatio).coerceIn(14.dp.toPx(), availableH * 0.55f)
                val timelineTop: Float
                if (config.timelineDock == TimelineDock.TOP) {
                    timelineTop = top
                    top += timelineH + gap
                } else {
                    timelineTop = bottom - timelineH
                    bottom = timelineTop - gap
                }

                drawRoundRect(timelineBg, Offset(left, timelineTop), Size(right - left, timelineH), radius)
                if (config.showRuler) {
                    drawRect(line, Offset(left + 4.dp.toPx(), timelineTop + 3.dp.toPx()), Size((right - left - 8.dp.toPx()).coerceAtLeast(4f), 2.dp.toPx()))
                }
                val barY = timelineTop + timelineH * 0.48f
                drawRoundRect(accent.copy(alpha = 0.55f), Offset(left + 6.dp.toPx(), barY), Size((right - left) * 0.42f, 4.dp.toPx()), CornerRadius(2.dp.toPx()))
                drawRoundRect(accentLit.copy(alpha = 0.35f), Offset(left + (right - left) * 0.32f, barY + 6.dp.toPx()), Size((right - left) * 0.52f, 4.dp.toPx()), CornerRadius(2.dp.toPx()))

                var workLeft = left
                var workRight = right
                val workH = (bottom - top).coerceAtLeast(16.dp.toPx())
                if (resolved.showSideRail) {
                    val railW = (size.width * 0.065f).coerceAtLeast(10.dp.toPx())
                    val railX = if (config.sideRailOnRight) workRight - railW else workLeft
                    drawRoundRect(railBg, Offset(railX, top), Size(railW, workH), radius)
                    if (config.sideRailOnRight) workRight -= railW + gap else workLeft += railW + gap
                }

                val workW = (workRight - workLeft).coerceAtLeast(16.dp.toPx())
                val inspectorHidden = !resolved.showInspector

                if (resolved.effectivePreviewDock == PreviewDock.FLOATING) {
                    drawRoundRect(if (inspectorHidden) previewBg else inspectorBg, Offset(workLeft, top), Size(workW, workH), radius)
                    val pipW = (workW * 0.36f).coerceAtLeast(22.dp.toPx())
                    val pipH = (workH * 0.56f).coerceAtLeast(16.dp.toPx())
                    val pipX = if (resolved.effectiveInspectorDock == InspectorDock.RIGHT) workLeft + 5.dp.toPx() else workRight - pipW - 5.dp.toPx()
                    val pipY = top + 5.dp.toPx()
                    drawRoundRect(previewBg, Offset(pipX, pipY), Size(pipW, pipH), radius)
                    drawRoundRect(accent, Offset(pipX, pipY), Size(pipW, pipH), radius, style = Stroke(1.2.dp.toPx()))
                } else if (inspectorHidden) {
                    drawRoundRect(previewBg, Offset(workLeft, top), Size(workW, workH), radius)
                    drawRoundRect(accent.copy(alpha = 0.5f), Offset(workLeft, top), Size(workW, workH), radius, style = Stroke(1.dp.toPx()))
                } else if (resolved.mode == EffectiveShellMode.MOBILE_PORTRAIT) {
                    val previewH = (workH * config.previewRatio).coerceIn(12.dp.toPx(), workH - 12.dp.toPx())
                    drawRoundRect(previewBg, Offset(workLeft, top), Size(workW, previewH), radius)
                    drawRoundRect(accent.copy(alpha = 0.5f), Offset(workLeft, top), Size(workW, previewH), radius, style = Stroke(1.dp.toPx()))
                    val inspY = top + previewH + gap
                    val inspH = (workH - previewH - gap).coerceAtLeast(6.dp.toPx())
                    drawRoundRect(inspectorBg, Offset(workLeft, inspY), Size(workW, inspH), radius)
                } else {
                    val inspW = (workW * config.inspectorWidthRatio).coerceIn(16.dp.toPx(), workW - 20.dp.toPx())
                    val prevW = (workW - inspW - gap).coerceAtLeast(16.dp.toPx())
                    val inspOnLeft = resolved.effectiveInspectorDock == InspectorDock.LEFT
                    val prevX = if (inspOnLeft) workLeft + inspW + gap else workLeft
                    val inspX = if (inspOnLeft) workLeft else workLeft + prevW + gap
                    drawRoundRect(previewBg, Offset(prevX, top), Size(prevW, workH), radius)
                    drawRoundRect(accent.copy(alpha = 0.5f), Offset(prevX, top), Size(prevW, workH), radius, style = Stroke(1.dp.toPx()))
                    drawRoundRect(inspectorBg, Offset(inspX, top), Size(inspW, workH), radius)
                }
            }
        }
    }
}

@Composable
internal fun SheetTopBar(
    title: String,
    subtitle: String,
    onReset: () -> Unit,
    onClose: () -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(Am.CardHeader)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                color = Am.OnDark,
                fontSize = 16.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = subtitle,
                color = Am.Caption,
                fontSize = 11.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        ActionPill(label = "Reset", primary = false, onClick = onReset)
        ActionPill(label = "Done", primary = true, onClick = onClose)
    }
}

@Composable
internal fun SectionBlock(title: String, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = title.uppercase(),
            color = Am.Faint,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.8.sp,
        )
        content()
    }
}

@Composable
internal fun SelectChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(9.dp)
    val bg = if (selected) Am.AccentDeep else Am.PanelInset
    val borderColor = if (selected) Am.Accent else Am.Line
    val textColor = if (selected) Am.AccentLit else Am.OnDarkDim
    Box(
        modifier
            .heightIn(min = 34.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = textColor,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
internal fun ActionPill(
    label: String,
    primary: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(9.dp)
    val bg = if (primary) Am.Accent else Am.Button
    val fg = if (primary) Am.OnAccent else Am.OnDark
    Box(
        modifier
            .heightIn(min = 36.dp)
            .clip(shape)
            .background(bg)
            .then(if (!primary) Modifier.border(1.dp, Am.Line, shape) else Modifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
    }
}

@Composable
internal fun ToggleOptionRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Am.PanelInset)
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 12.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = Am.OnDark, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            Text(subtitle, color = Am.Caption, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        ThinSwitch(on = checked, onChange = onCheckedChange)
    }
}

@Composable
internal fun <T> DockSelectorRow(
    label: String,
    options: List<T>,
    selected: T,
    labelOf: (T) -> String,
    onSelect: (T) -> Unit,
) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Text(label, color = Am.OnDarkDim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            for (option in options) {
                SelectChip(
                    label = labelOf(option),
                    selected = option == selected,
                    onClick = { onSelect(option) },
                )
            }
        }
    }
}

@Composable
internal fun RatioSliderRow(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Am.PanelInset)
            .padding(horizontal = 12.dp, vertical = 8.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, color = Am.OnDark, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            Text(valueText, color = Am.AccentLit, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
        ThinSlider(
            value = value.coerceIn(range),
            onValueChange = onChange,
            valueRange = range,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
internal fun ReorderToggleRow(
    title: String,
    visible: Boolean,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onToggleVisible: (Boolean) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Am.PanelInset)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(
            text = title,
            color = if (visible) Am.OnDark else Am.Faint,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f).padding(start = 2.dp),
        )
        ChevronButton(up = true, enabled = canMoveUp, onClick = onMoveUp)
        ChevronButton(up = false, enabled = canMoveDown, onClick = onMoveDown)
        Spacer(Modifier.width(2.dp))
        ThinSwitch(on = visible, onChange = onToggleVisible)
    }
}

@Composable
private fun ChevronButton(up: Boolean, enabled: Boolean, onClick: () -> Unit) {
    val strokeColor: Color = if (enabled) Am.OnDark else Am.Inactive
    Box(
        Modifier
            .size(34.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Am.Button)
            .alpha(if (enabled) 1f else 0.45f)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(Modifier.size(12.dp)) {
            val path = Path()
            if (up) {
                path.moveTo(size.width * 0.15f, size.height * 0.68f)
                path.lineTo(size.width * 0.5f, size.height * 0.30f)
                path.lineTo(size.width * 0.85f, size.height * 0.68f)
            } else {
                path.moveTo(size.width * 0.15f, size.height * 0.32f)
                path.lineTo(size.width * 0.5f, size.height * 0.70f)
                path.lineTo(size.width * 0.85f, size.height * 0.32f)
            }
            drawPath(
                path = path,
                color = strokeColor,
                style = Stroke(width = 1.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
            )
        }
    }
}
