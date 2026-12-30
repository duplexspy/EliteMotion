package app.absentmotion.ui.editor

import app.absentmotion.ui.editor.panels.textScale
import app.absentmotion.ui.editor.panels.buttonLabel
import app.absentmotion.ui.adaptive.deskLayout
import app.absentmotion.platform.Toast
import app.absentmotion.audio.MarkerFormats
import app.absentmotion.editor.StyleClipboard
import app.absentmotion.editor.canPasteStyle
import app.absentmotion.editor.extendEndToPlayhead
import app.absentmotion.editor.extendStartToPlayhead
import app.absentmotion.editor.pasteStyleOnChosen
import app.absentmotion.editor.selectAll
import app.absentmotion.editor.removeAllBookmarks
import app.absentmotion.export.LayerExport
import app.absentmotion.export.LayerExportMode
import app.absentmotion.model.CustomFps
import app.absentmotion.model.PropRef
import app.absentmotion.model.canConvertShapeToPath
import app.absentmotion.audio.audioMixerState
import app.absentmotion.audio.withAudioMixerState
import app.absentmotion.editor.KeyframeSelection
import app.absentmotion.editor.OnionSkinCalculator
import app.absentmotion.editor.OnionSkinConfig
import app.absentmotion.editor.TranscriptEdit
import app.absentmotion.editor.TranscriptWord
import app.absentmotion.editor.convertShapeToPath
import app.absentmotion.editor.copySelectedKeyframes
import app.absentmotion.editor.deleteSelectedKeyframes
import app.absentmotion.editor.pasteBatchKeyframes
import app.absentmotion.editor.reverseSelectedKeyframes
import app.absentmotion.editor.scaleSelectedKeyframes
import app.absentmotion.editor.selectAllKeyframes
import app.absentmotion.engine.ColorScopes
import app.absentmotion.export.ExportPresets
import app.absentmotion.export.ExportQueue
import app.absentmotion.fonts.MissingFonts
import app.absentmotion.library.CurveLibrary
import app.absentmotion.library.CurvePack
import app.absentmotion.library.SmartRelink
import androidx.compose.runtime.LaunchedEffect
import app.absentmotion.ui.AppDialog
import app.absentmotion.ui.editor.panels.ExpressionSheet
import app.absentmotion.ui.export.ExportQueueSheet
import app.absentmotion.ui.home.DialogPill
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.absentmotion.editor.AnchorPreset
import app.absentmotion.editor.EaseClipboard
import app.absentmotion.editor.QuickActionDock
import app.absentmotion.editor.QuickDockItem
import app.absentmotion.editor.StaggerOrder
import app.absentmotion.editor.WorkflowHelpers
import app.absentmotion.model.formatFloats
import app.absentmotion.model.keyframes
import app.absentmotion.roto.RotoBrushEngine
import app.absentmotion.roto.RotoFrameCache
import app.absentmotion.roto.RotoMask
import app.absentmotion.roto.RotoPropagator
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import app.absentmotion.library.PreviewQuality
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberCoroutineScope
import app.absentmotion.editor.MultiSelect
import app.absentmotion.editor.openCrop
import app.absentmotion.model.tracksTimeline
import app.absentmotion.model.withTracksTimeline
import app.absentmotion.model.remapped
import app.absentmotion.model.outlineShape
import app.absentmotion.editor.hasEmptyGaps
import app.absentmotion.editor.setRangeIn
import app.absentmotion.editor.setRangeOut
import app.absentmotion.editor.clearRange
import app.absentmotion.editor.removeEmptyGaps
import app.absentmotion.audio.soundUri
import app.absentmotion.editor.canClip
import app.absentmotion.editor.toggleClippingMask
import app.absentmotion.editor.toggleIgnoreCamera
import app.absentmotion.editor.canIgnoreCamera
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.absentmotion.media.VideoProxies
import app.absentmotion.media.videoUris
import app.absentmotion.editor.compositionArea
import app.absentmotion.editor.convertToOutline
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import app.absentmotion.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import app.absentmotion.editor.resetTransform
import app.absentmotion.ui.editor.panels.Turn
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.isPlainGroup
import app.absentmotion.editor.askUngroup
import app.absentmotion.editor.canUngroup
import app.absentmotion.editor.canPaste
import app.absentmotion.editor.canSavePreset
import app.absentmotion.editor.savePreset
import app.absentmotion.library.PresetStore
import app.absentmotion.library.SavedPreset
import app.absentmotion.editor.changeSettings
import app.absentmotion.editor.chosenLayers
import app.absentmotion.editor.duplicateChosen
import app.absentmotion.editor.pasteCount
import app.absentmotion.editor.copySelected
import app.absentmotion.editor.duplicateSelected
import app.absentmotion.editor.askExtractAudio
import app.absentmotion.editor.startTracking
import app.absentmotion.editor.markIntroEnd
import app.absentmotion.editor.markOutroStart
import app.absentmotion.editor.setElementOption
import app.absentmotion.editor.flip
import app.absentmotion.editor.pasteLayer
import app.absentmotion.model.LabelColour
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.Presence
import app.absentmotion.ui.theme.presence
import app.absentmotion.ui.theme.presenceScrim
import app.absentmotion.ui.theme.withUiFont
import kotlin.math.roundToInt
import androidx.annotation.StringRes
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import app.absentmotion.R
import app.absentmotion.ui.editor.panels.DoubleTapToType
import app.absentmotion.ui.HoldName

private val MenuBg get() = Am.Field
private val MenuLine get() = Am.MenuLine
private val ListLine get() = Am.Line
private val MenuShape = RoundedCornerShape(8.dp)
private val FieldShape = RoundedCornerShape(10.dp)

internal class RightEdge(private val top: (IntRect) -> Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
        IntOffset(endX(anchorBounds, windowSize, layoutDirection, popupContentSize), top(anchorBounds))
}

private fun endX(anchor: IntRect, window: IntSize, direction: LayoutDirection, popup: IntSize): Int =
    (if (direction == LayoutDirection.Rtl) anchor.left else anchor.right - popup.width).coerceIn(0, maxOf(0, window.width - popup.width))

@Composable
internal fun MenuPopup(
    position: PopupPositionProvider,
    onDismiss: () -> Unit,
    origin: TransformOrigin = TransformOrigin(1f, 0f),
    fit: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    val width = if (deskLayout) 240.dp else 250.dp
    Popup(position, onDismiss, PopupProperties(focusable = true)) {
        app.absentmotion.ui.editor.panels.NativeOverlayLayer {
            Column(Modifier.deskCursor().presence(scaleFrom = 0.92f, origin = origin).then(if (fit) Modifier.widthIn(min = width).width(IntrinsicSize.Max) else Modifier.width(width)).clip(MenuShape).background(MenuBg).then(if (deskLayout) Modifier.border(1.dp, ListLine, MenuShape) else Modifier).deskVerticalScroll(), content = content)
        }
    }
}

@Composable
internal fun MenuRow(
    text: String,
    enabled: Boolean = true,
    icon: ImageVector? = null,
    subText: String? = null,
    trailing: ImageVector? = null,
    divider: Boolean = false,
    busy: Boolean = false,
    trailingAction: (() -> Unit)? = null,
    trailingDescription: String? = null,
    trailingTag: String? = null,
    onClick: () -> Unit = {},
) {
    Box(
        Modifier.fillMaxWidth().heightIn(min = (if (deskLayout && subText == null) 36.dp else 40.dp) * textScale).height(IntrinsicSize.Min)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .drawBehind { if (divider) drawRect(MenuLine, size = Size(size.width, 1.dp.toPx())) },
    ) {
        Row(Modifier.fillMaxSize().alpha(if (enabled) 1f else DimAlpha), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) Box(Modifier.size(40.dp), Alignment.Center) { Icon(icon, null, Modifier.size(24.dp), tint = Am.OnDark) }
            Column(Modifier.weight(1f).padding(start = 14.dp), verticalArrangement = Arrangement.Center) {
                Text(text, color = Am.OnDark, fontSize = if (deskLayout) 14.sp else 15.sp, lineHeight = if (subText == null) 20.sp else 19.5.sp, maxLines = 2)
                if (subText != null) Text(subText, color = Am.OnDark, fontSize = deskSp(10f), lineHeight = 20.5.sp, maxLines = 2)
            }
            if (trailing != null) {
                if (trailingAction == null) Icon(trailing, null, Modifier.padding(end = 7.dp).size(24.dp), tint = Am.OnDark)
                else Box(
                    Modifier.size(40.dp)
                        .then(if (trailingTag != null) Modifier.testTag(trailingTag) else Modifier)
                        .then(if (enabled) Modifier.clickable(role = Role.Button, onClick = trailingAction) else Modifier),
                    Alignment.Center,
                ) { Icon(trailing, trailingDescription, Modifier.size(24.dp), tint = Am.OnDark) }
            }
            if (busy) CircularProgressIndicator(Modifier.padding(end = 14.dp).size(18.dp), color = Am.Accent, strokeWidth = 2.dp)
        }
    }
}

@Composable
internal fun LayerMenu(state: EditorState, position: PopupPositionProvider = RightEdge { it.bottom }, onDismiss: () -> Unit) {
    val scope = LocalEditorScope.current
    var mediaInfo by remember { mutableStateOf(false) }
    var layerExportOpen by remember { mutableStateOf(false) }
    var markerExportOpen by remember { mutableStateOf(false) }
    var exprOpen by remember { mutableStateOf(false) }
    var mixerOpen by remember { mutableStateOf(false) }
    var transcriptOpen by remember { mutableStateOf(false) }
    var relinkOpen by remember { mutableStateOf(false) }
    var missingFontsOpen by remember { mutableStateOf(false) }
    var exportQueueOpen by remember { mutableStateOf(false) }
    var scopesOpen by remember { mutableStateOf(false) }
    var onionOpen by remember { mutableStateOf(false) }
    var batchKfOpen by remember { mutableStateOf(false) }
    var curveLibOpen by remember { mutableStateOf(false) }
    var rotoOpen by remember { mutableStateOf(false) }
    var trackerUpgradesOpen by remember { mutableStateOf(false) }
    var quickActionsOpen by remember { mutableStateOf(false) }
    var smartAudioOpen by remember { mutableStateOf(false) }
    var powerToolsOpen by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val media = state.selectedLayer?.mediaFill
    val video = media?.takeIf { it.video }
    val mediaRecord = media?.let { state.scene.media(it.uri) }
    if (mediaInfo && mediaRecord != null) {
        MediaInfoDialog(mediaRecord, video != null, onReplace = { picked -> state.replaceMissing(context, sameNameMissing(state.scene, state.missingMedia, mediaRecord.uri), picked) }) { mediaInfo = false; onDismiss() }
        return
    }
    if (exprOpen && state.selectedLayer != null) {
        val targetLayer = state.selectedLayer!!
        val props = remember {
            listOf(
                Triple("Position", PropRef.Location, "location"),
                Triple("Scale", PropRef.Scale, "scale"),
                Triple("Rotation", PropRef.Rotation, "rotation"),
                Triple("Opacity", PropRef.Opacity, "opacity"),
                Triple("Anchor / Pivot", PropRef.Pivot, "pivot"),
                Triple("Skew", PropRef.Skew, "skew"),
            )
        }
        var pickedProp by remember(targetLayer.id) { mutableStateOf<Pair<String, PropRef>?>(null) }
        val activeProp = pickedProp
        if (activeProp == null) {
            AppDialog(
                onDismissRequest = { exprOpen = false; onDismiss() },
                title = { Text("Property Expressions", color = Am.OnDark) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        for ((label, propRef, _) in props) {
                            val hasExpr = !targetLayer.element(propRef)?.get(app.absentmotion.model.EXPRESSION_ATTR).isNullOrBlank()
                            MenuRow(if (hasExpr) "$label  (active)" else label, divider = true) {
                                pickedProp = label to propRef
                            }
                        }
                    }
                },
                confirmButton = { DialogPill("Close") { exprOpen = false; onDismiss() } },
                containerColor = Am.Field,
            )
        } else {
            ExpressionSheet(
                state = state,
                layer = targetLayer,
                ref = activeProp.second,
                propertyLabel = activeProp.first,
                onClose = { pickedProp = null; exprOpen = false; onDismiss() },
            )
        }
        return
    }
    if (mixerOpen) {
        var mixer by remember(state.scene) { mutableStateOf(state.scene.audioMixerState()) }
        AppDialog(
            onDismissRequest = { mixerOpen = false; onDismiss() },
            title = { Text("Audio Mixer", color = Am.OnDark) },
            text = {
                AudioMixerSheet(
                    state = mixer,
                    onStateChange = { updated ->
                        mixer = updated
                        state.edit { s -> s.withAudioMixerState(updated) }
                    },
                    onClose = { mixerOpen = false; onDismiss() },
                    modifier = Modifier.heightIn(max = 380.dp),
                )
            },
            confirmButton = { DialogPill("Done") { mixerOpen = false; onDismiss() } },
            containerColor = Am.Field,
        )
        return
    }
    if (transcriptOpen) {
        var words by remember(state.scene) {
            mutableStateOf(
                state.scene.layers.filter { it.kind == "text" }.mapIndexed { idx, l ->
                    TranscriptWord(
                        id = idx,
                        text = l.label.ifBlank { "Line ${idx + 1}" },
                        startMs = l.startTime,
                        endMs = l.endTime,
                    )
                },
            )
        }
        AppDialog(
            onDismissRequest = { transcriptOpen = false; onDismiss() },
            title = { Text("Transcript & Subtitles", color = Am.OnDark) },
            text = {
                TranscriptSheet(
                    words = words,
                    totalDurationMs = state.scene.totalTime.coerceAtLeast(1000),
                    onToggleWord = { idx -> words = TranscriptEdit.toggleWord(words, idx) },
                    onRestoreAll = { words = TranscriptEdit.restoreAll(words) },
                    onApplyCuts = { plan ->
                        val targetId = state.selectedLayer?.id
                        if (targetId != null) {
                            state.edit { s -> TranscriptEdit.applyToScene(s, targetId, plan) }
                        }
                        transcriptOpen = false
                        onDismiss()
                    },
                    onExport = { fmt, formatted ->
                        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                        clip?.setPrimaryClip(android.content.ClipData.newPlainText("Elite Motion ${fmt.name}", formatted))
                        Toast.makeText(context, "${fmt.name} copied", Toast.LENGTH_SHORT).show()
                    },
                    onClose = { transcriptOpen = false; onDismiss() },
                )
            },
            confirmButton = { DialogPill("Close") { transcriptOpen = false; onDismiss() } },
            containerColor = Am.Field,
        )
        return
    }
    if (relinkOpen) {
        val report = remember(state.scene) { SmartRelink.relinkFolder(state.scene, state.missingMedia, context.filesDir) }
        SmartRelinkDialog(
            report = report,
            folderLabel = null,
            onPickFolder = { Toast.makeText(context, "Select media folder from Missing Media", Toast.LENGTH_SHORT).show() },
            onApply = { chosen ->
                val next = report.applyTo(state.scene, chosen)
                state.edit { next }
                relinkOpen = false
                onDismiss()
            },
            onDismiss = { relinkOpen = false; onDismiss() },
        )
        return
    }
    if (missingFontsOpen) {
        val report = remember(state.scene) { MissingFonts.scan(state.scene.node) }
        MissingFontsDialog(
            report = report,
            onSearchUrl = { url ->
                val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                clip?.setPrimaryClip(android.content.ClipData.newPlainText("Font URL", url))
                Toast.makeText(context, "Font search URL copied", Toast.LENGTH_SHORT).show()
            },
            onReplaceAll = { mapping ->
                if (mapping.isNotEmpty()) {
                    state.edit { s -> app.absentmotion.model.Scene(MissingFonts.replaceFonts(s.node, mapping)) }
                }
                missingFontsOpen = false
                onDismiss()
            },
            onDismiss = { missingFontsOpen = false; onDismiss() },
        )
        return
    }
    if (exportQueueOpen) {
        val q = remember { ExportQueue() }
        val prefs = remember(context) { context.getSharedPreferences("export_queue", android.content.Context.MODE_PRIVATE) }
        var ver by remember { mutableStateOf(0) }
        LaunchedEffect(prefs) {
            prefs.getString("jobs", null)?.let { q.restore(it) }
            ver++
        }
        val jobs = remember(ver) { q.jobs }
        ExportQueueSheet(
            jobs = jobs,
            presets = ExportPresets.builtIn,
            onAddPreset = { preset ->
                q.enqueue("current", state.scene.title, preset)
                prefs.edit().putString("jobs", q.toJson()).apply()
                ver++
            },
            onStartNext = {
                q.startNext()
                prefs.edit().putString("jobs", q.toJson()).apply()
                ver++
                exportQueueOpen = false
                onDismiss()
            },
            onCancel = { id -> q.cancel(id); prefs.edit().putString("jobs", q.toJson()).apply(); ver++ },
            onRetry = { id -> q.retry(id); prefs.edit().putString("jobs", q.toJson()).apply(); ver++ },
            onMoveUp = { id -> q.moveUp(id); prefs.edit().putString("jobs", q.toJson()).apply(); ver++ },
            onMoveDown = { id -> q.moveDown(id); prefs.edit().putString("jobs", q.toJson()).apply(); ver++ },
            onRemove = { id -> q.remove(id); prefs.edit().putString("jobs", q.toJson()).apply(); ver++ },
            onClearFinished = { q.clearFinished(); prefs.edit().putString("jobs", q.toJson()).apply(); ver++ },
            onDismiss = { exportQueueOpen = false; onDismiss() },
        )
        return
    }
    if (scopesOpen) {
        AppDialog(
            onDismissRequest = { scopesOpen = false; onDismiss() },
            title = { Text("Color Scopes", color = Am.OnDark) },
            text = { ColorScopesOverlay(snapshot = ColorScopes.empty()) },
            confirmButton = { DialogPill("Close") { scopesOpen = false; onDismiss() } },
            containerColor = Am.Field,
        )
        return
    }
    if (onionOpen) {
        val cfg = remember { OnionSkinConfig(enabled = true) }
        val layer = state.selectedLayer
        val ticks = remember(cfg, state.sampleMs, state.scene.totalTime) {
            OnionSkinCalculator.computeTimingChart(state.sampleMs, state.scene.totalTime, state.scene.fps.coerceAtLeast(1), cfg)
        }
        AppDialog(
            onDismissRequest = { onionOpen = false; onDismiss() },
            title = { Text("Onion Skinning", color = Am.OnDark) },
            text = {
                Box(Modifier.fillMaxWidth().height(180.dp).background(Am.PanelInset)) {
                    OnionSkinOverlay(
                        config = cfg,
                        ghosts = emptyList(),
                        motionPath = emptyList(),
                        timingTicks = ticks,
                        canvasWidth = state.scene.width.coerceAtLeast(1),
                        canvasHeight = state.scene.height.coerceAtLeast(1),
                        scale = 1f,
                        offset = androidx.compose.ui.geometry.Offset.Zero,
                    )
                    if (layer == null) Text("Select a layer to inspect ghosts", color = Am.OnDarkDim, fontSize = 12.sp, modifier = Modifier.align(Alignment.Center))
                }
            },
            confirmButton = { DialogPill("Close") { onionOpen = false; onDismiss() } },
            containerColor = Am.Field,
        )
        return
    }
    if (batchKfOpen && state.selectedLayer != null) {
        val layer = state.selectedLayer!!
        var sel by remember(layer.id) { mutableStateOf(KeyframeSelection()) }
        var copied by remember { mutableStateOf(emptyList<app.absentmotion.editor.CopiedBatchKey>()) }
        AppDialog(
            onDismissRequest = { batchKfOpen = false; onDismiss() },
            title = { Text("Batch Keyframes", color = Am.OnDark) },
            text = {
                KeyframeBatchBar(
                    selectedCount = sel.size,
                    canPaste = copied.isNotEmpty(),
                    onSelectAll = { sel = layer.selectAllKeyframes() },
                    onCopy = { copied = layer.copySelectedKeyframes(sel) },
                    onPaste = { if (copied.isNotEmpty()) state.edit { s -> s.update(layer.id) { it.pasteBatchKeyframes(copied, state.sampleMs.toFloat()) } } },
                    onReverse = { state.edit { s -> s.update(layer.id) { it.reverseSelectedKeyframes(sel) } } },
                    onScale = { factor -> state.edit { s -> s.update(layer.id) { it.scaleSelectedKeyframes(sel, factor).first } } },
                    onDelete = { state.edit { s -> s.update(layer.id) { it.deleteSelectedKeyframes(sel) } }; sel = KeyframeSelection() },
                    onClear = { sel = KeyframeSelection() },
                )
            },
            confirmButton = { DialogPill("Done") { batchKfOpen = false; onDismiss() } },
            containerColor = Am.Field,
        )
        return
    }
    if (curveLibOpen) {
        val libFile = remember(context) { java.io.File(context.filesDir, CurveLibrary.FILE) }
        var cols by remember { mutableStateOf(CurveLibrary.load(libFile)) }
        AppDialog(
            onDismissRequest = { curveLibOpen = false; onDismiss() },
            title = { Text("Curve Library", color = Am.OnDark) },
            text = {
                CurveLibrarySheet(
                    collections = cols,
                    onApply = { entry ->
                        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                        clip?.setPrimaryClip(android.content.ClipData.newPlainText("Easing Curve", entry.easing))
                        Toast.makeText(context, "Copied curve: ${entry.name}", Toast.LENGTH_SHORT).show()
                    },
                    onImport = { Toast.makeText(context, "Use JSON pack import via Tools", Toast.LENGTH_SHORT).show() },
                    onExport = { col ->
                        val json = CurveLibrary.encodePack(CurvePack(name = "Elite Motion Curves", collections = col?.let { listOf(it) } ?: cols))
                        val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                        clip?.setPrimaryClip(android.content.ClipData.newPlainText("Elite Motion Curves", json))
                        Toast.makeText(context, "Curve pack JSON copied", Toast.LENGTH_SHORT).show()
                    },
                    onCreateCollection = { name ->
                        cols = CurveLibrary.createCollection(cols, name)
                        CurveLibrary.save(libFile, cols)
                    },
                    onDeleteCollection = { id ->
                        cols = CurveLibrary.deleteCollection(cols, id)
                        CurveLibrary.save(libFile, cols)
                    },
                    onDeleteCurve = { cid, eid ->
                        cols = CurveLibrary.deleteCurve(cols, cid, eid)
                        CurveLibrary.save(libFile, cols)
                    },
                    onDismiss = { curveLibOpen = false; onDismiss() },
                )
            },
            confirmButton = { DialogPill("Close") { curveLibOpen = false; onDismiss() } },
            containerColor = Am.Field,
        )
        return
    }
    val rotoLayer = state.selectedLayer
    if (rotoOpen && rotoLayer != null) {
        val cache = remember(context) { RotoFrameCache(context.cacheDir) }
        val maskW = state.scene.width.coerceIn(64, 512)
        val maskH = state.scene.height.coerceIn(64, 512)
        val fill = rotoLayer.mediaFill
        val isVideo = fill?.video == true
        val mediaUri = fill?.uri
        val localTimeMs = if (fill != null) {
            ((state.sampleMs - rotoLayer.startTime).coerceAtLeast(0) * fill.speed.coerceAtLeast(0.01f) + fill.inTime).toLong()
        } else {
            state.sampleMs.toLong()
        }
        val mediaLabel = fill?.let { f ->
            state.scene.media(f.uri)?.filename?.ifBlank { f.uri.substringAfterLast('/') } ?: f.uri.substringAfterLast('/')
        }.orEmpty()
        var previewBitmap by remember(rotoLayer.id, mediaUri, localTimeMs) { mutableStateOf<android.graphics.Bitmap?>(null) }
        var isLoadingFrame by remember(rotoLayer.id, mediaUri, localTimeMs) { mutableStateOf(!mediaUri.isNullOrBlank()) }
        LaunchedEffect(rotoLayer.id, state.sampleMs, mediaUri, isVideo) {
            if (mediaUri.isNullOrBlank()) {
                previewBitmap = null
                isLoadingFrame = false
            } else {
                isLoadingFrame = true
                previewBitmap = withContext(Dispatchers.IO) {
                    app.absentmotion.platform.RotoFrameLoader.loadFrameBitmap(
                        context = context,
                        uriString = mediaUri,
                        timeMs = localTimeMs,
                        isVideo = isVideo,
                    )
                }
                isLoadingFrame = false
            }
        }
        Dialog(
            onDismissRequest = { rotoOpen = false; onDismiss() },
            properties = DialogProperties(usePlatformDefaultWidth = false),
        ) {
            RotoBrushScreen(
                layerName = rotoLayer.label.ifBlank { rotoLayer.kind },
                currentFrame = state.frame,
                previewBitmap = previewBitmap,
                isLoadingFrame = isLoadingFrame,
                mediaLabel = mediaLabel,
                onApply = { strokes, edge, output ->
                    val base = cache.load(rotoLayer.id, state.frame) ?: RotoMask(maskW, maskH)
                    val refined = RotoBrushEngine.applyStrokes(base, strokes).refined(edge)
                    cache.save(rotoLayer.id, state.frame, refined)
                    state.edit { s ->
                        s.update(rotoLayer.id) { l ->
                            l.copy(
                                node = l.node
                                    .with("rotoOutput", output.name)
                                    .with("rotoFeather", edge.featherPx.toString())
                                    .with("rotoChoke", edge.chokePx.toString())
                                    .with("rotoContrast", edge.contrast.toString())
                                    .with("rotoStrokes", strokes.size.toString()),
                            )
                        }
                    }
                    Toast.makeText(context, "Roto mask saved (${cache.countCached(rotoLayer.id)} cached)", Toast.LENGTH_SHORT).show()
                    rotoOpen = false
                    onDismiss()
                },
                onFreeze = {
                    val seed = cache.load(rotoLayer.id, state.frame) ?: RotoMask(maskW, maskH)
                    val frozen = RotoPropagator.freezeToCache(cache, rotoLayer.id, mapOf(state.frame to seed))
                    Toast.makeText(context, "Frozen ${frozen.cachedFrames} roto frame(s)", Toast.LENGTH_SHORT).show()
                },
                onClose = { rotoOpen = false; onDismiss() },
            )
        }
        return
    }
    val trackLayer = state.selectedLayer
    if (trackerUpgradesOpen && trackLayer != null) {
        val candidates = remember(state.scene) {
            state.scene.layers.map { it.id to it.label.ifBlank { it.kind } }
        }
        TrackerUpgradesSheet(
            sourceLayerId = trackLayer.id,
            sourceLayerName = trackLayer.label.ifBlank { trackLayer.kind },
            sceneWidth = state.scene.width.coerceAtLeast(1),
            sceneHeight = state.scene.height.coerceAtLeast(1),
            sceneFps = state.scene.fps.coerceAtLeast(1),
            targetCandidates = candidates,
            onApply = { cfg ->
                state.edit { s ->
                    s.update(trackLayer.id) { l ->
                        l.copy(
                            node = l.node
                                .with("trackSmoothing", cfg.smoothing.toString())
                                .with("trackDecimate", cfg.decimateEpsilon.toString())
                                .with("trackOcclusion", cfg.occlusionThreshold.toString())
                                .with("trackTargetType", cfg.binding.targetType.name)
                                .with("trackTargetId", cfg.binding.targetLayerId.toString())
                                .with("trackOffsetX", cfg.offsetX.toString())
                                .with("trackOffsetY", cfg.offsetY.toString()),
                        )
                    }
                }
                Toast.makeText(context, "Tracker binding set: ${cfg.binding.targetType.name}", Toast.LENGTH_SHORT).show()
                trackerUpgradesOpen = false
                onDismiss()
            },
            onDismiss = { trackerUpgradesOpen = false; onDismiss() },
        )
        return
    }
    if (quickActionsOpen) {
        val catalog by state.engine.effects.collectAsState()
        val fxNames = remember(catalog) { catalog.definitions.map { it.name }.sorted() }
        var fxQuery by remember { mutableStateOf("") }
        var easeState by remember { mutableStateOf(EaseClipboard.paste()) }
        val dock = remember {
            QuickActionDock().apply {
                pin(QuickDockItem("slip", "Slip", "slip"))
                pin(QuickDockItem("anchor", "Anchor", "anchor"))
                pin(QuickDockItem("stagger", "Stagger", "stagger"))
                pin(QuickDockItem("rename", "Rename", "rename"))
            }
        }
        var dockCount by remember { mutableStateOf(dock.pinned().size) }
        val fxResults = remember(fxQuery, fxNames) {
            WorkflowHelpers.searchFxEntries(fxQuery, fxNames, limit = 8)
        }
        val activeLayer = state.selectedLayer
        val targetLayers = remember(state.scene, state.selectedLayer?.id) {
            val chosen = state.chosenLayers
            if (chosen.isNotEmpty()) chosen else state.scene.layers
        }
        AppDialog(
            onDismissRequest = { quickActionsOpen = false; onDismiss() },
            title = { Text("Workflow Quick Actions", color = Am.OnDark) },
            text = {
                Column(
                    Modifier.fillMaxWidth().heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text("Slip Edit (preserves start/end)", color = Am.OnDark, fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        QuickChip("-100ms", enabled = activeLayer != null) {
                            if (activeLayer != null) {
                                val maxDur = maxOf(state.scene.totalTime, activeLayer.endTime - activeLayer.startTime + 5000)
                                state.edit { s -> s.update(activeLayer.id) { WorkflowHelpers.slipLayer(it, -100, maxDur) } }
                                Toast.makeText(context, "Slipped -100ms", Toast.LENGTH_SHORT).show()
                            }
                        }
                        QuickChip("+100ms", enabled = activeLayer != null) {
                            if (activeLayer != null) {
                                val maxDur = maxOf(state.scene.totalTime, activeLayer.endTime - activeLayer.startTime + 5000)
                                state.edit { s -> s.update(activeLayer.id) { WorkflowHelpers.slipLayer(it, 100, maxDur) } }
                                Toast.makeText(context, "Slipped +100ms", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    Text("9-Point Anchor / Pivot", color = Am.OnDark, fontSize = 12.sp)
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        val rows = listOf(
                            listOf("TL" to AnchorPreset.TOP_LEFT, "TC" to AnchorPreset.TOP_CENTER, "TR" to AnchorPreset.TOP_RIGHT),
                            listOf("ML" to AnchorPreset.MIDDLE_LEFT, "C" to AnchorPreset.CENTER, "MR" to AnchorPreset.MIDDLE_RIGHT),
                            listOf("BL" to AnchorPreset.BOTTOM_LEFT, "BC" to AnchorPreset.BOTTOM_CENTER, "BR" to AnchorPreset.BOTTOM_RIGHT),
                        )
                        for (row in rows) {
                            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                for ((label, preset) in row) {
                                    Box(Modifier.weight(1f)) {
                                        QuickChip(label, enabled = activeLayer != null, fill = true) {
                                            if (activeLayer != null) {
                                                val (ax, ay) = WorkflowHelpers.anchorOffset(
                                                    state.scene.width.toFloat().coerceAtLeast(1f),
                                                    state.scene.height.toFloat().coerceAtLeast(1f),
                                                    preset,
                                                )
                                                val oldZ = activeLayer.pivot.getOrElse(2) { 0f }
                                                state.edit { s ->
                                                    s.update(activeLayer.id) { l ->
                                                        l.withValue(PropRef.Pivot, formatFloats(floatArrayOf(ax, ay, oldZ)))
                                                    }
                                                }
                                                Toast.makeText(context, "Anchor: ${preset.name}", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Text("Stagger / Sequence (${targetLayers.size} layer(s))", color = Am.OnDark, fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StaggerOrder.entries.forEach { order ->
                            QuickChip(order.name.replace('_', ' '), enabled = targetLayers.isNotEmpty()) {
                                val updated = WorkflowHelpers.staggerLayers(targetLayers, 100, order)
                                val byId = updated.associateBy { it.id }
                                state.edit { s -> s.updateAll(byId.keys) { byId[it.id] ?: it } }
                                Toast.makeText(context, "Staggered: ${order.name}", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }

                    Text("Batch Rename", color = Am.OnDark, fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        QuickChip("Rename Clip_01..", enabled = targetLayers.isNotEmpty()) {
                            val updated = WorkflowHelpers.batchRename(targetLayers, "Clip", 1, 2)
                            val byId = updated.associateBy { it.id }
                            state.edit { s -> s.updateAll(byId.keys) { byId[it.id] ?: it } }
                            Toast.makeText(context, "Renamed ${updated.size} layer(s)", Toast.LENGTH_SHORT).show()
                        }
                    }

                    Text("Ease Clipboard", color = Am.OnDark, fontSize = 12.sp)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        QuickChip("Copy Ease", enabled = activeLayer != null) {
                            val spec = activeLayer?.element(PropRef.Location)?.keyframes?.firstOrNull()?.e ?: "cubicBezier(0.42,0,0.58,1)"
                            EaseClipboard.copy(spec)
                            easeState = EaseClipboard.paste()
                            Toast.makeText(context, "Ease copied", Toast.LENGTH_SHORT).show()
                        }
                        QuickChip("Paste Ease", enabled = activeLayer != null && easeState != null) {
                            val spec = EaseClipboard.paste()
                            if (activeLayer != null && spec != null) {
                                state.edit { s -> s.update(activeLayer.id) { l -> l.copy(node = l.node.with("copiedEase", spec)) } }
                                Toast.makeText(context, "Ease pasted", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                    Text(easeState?.let { "Clipboard: $it" } ?: "Clipboard: empty", color = Am.OnDarkDim, fontSize = 11.sp, maxLines = 1)

                    Text("FX Console Quick Search", color = Am.OnDark, fontSize = 12.sp)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(FieldShape)
                            .background(Am.PanelInset)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        BasicTextField(
                            value = fxQuery,
                            onValueChange = { fxQuery = it },
                            singleLine = true,
                            textStyle = TextStyle(color = Am.OnDark, fontSize = 13.sp),
                            cursorBrush = SolidColor(Am.Accent),
                            modifier = Modifier.fillMaxWidth(),
                            decorationBox = { inner ->
                                if (fxQuery.isEmpty()) Text("Search effects...", color = Am.OnDarkDim, fontSize = 13.sp)
                                inner()
                            },
                        )
                    }
                    if (fxResults.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            fxResults.forEach { name ->
                                QuickChip(name, enabled = true) {
                                    fxQuery = name
                                    Toast.makeText(context, "Selected FX: $name", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    }

                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .background(Am.PanelInset)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                            Text("Quick-Action Dock: $dockCount / 8 pinned", color = Am.OnDarkDim, fontSize = 11.sp)
                            QuickChip("Pin FX", enabled = dockCount < 8) {
                                if (dock.pin(QuickDockItem("fx", "FX", "fx"))) {
                                    dockCount = dock.pinned().size
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { DialogPill("Close") { quickActionsOpen = false; onDismiss() } },
            containerColor = Am.Field,
        )
        return
    }
    if (smartAudioOpen) {
        SmartAudioToolsSheet(state = state) {
            smartAudioOpen = false
            onDismiss()
        }
        return
    }
    if (powerToolsOpen) {
        PowerToolsSheet(state = state) {
            powerToolsOpen = false
            onDismiss()
        }
        return
    }
    val exportLayer = state.selectedLayer
    if (layerExportOpen && exportLayer != null) {
        val layerName = exportLayer.label.ifBlank { exportLayer.kind }
        LayerExportDialog(
            layerName = layerName,
            frameIndex = state.frame,
            hasVideoOption = true,
            fileNamePreview = { mode, transparent ->
                if (mode == LayerExportMode.FreezeFramePng) LayerExport.freezeFrameFileName(state.scene.title, state.frame)
                else LayerExport.layerFileName(state.scene.title, layerName, state.frame, if (mode == LayerExportMode.SingleLayerVideo) { if (transparent) "webm" else "mp4" } else "png")
            },
            onExport = { mode, transparent, preserveEffects, cropToBounds ->
                layerExportOpen = false
                val host = state.scene
                val targetMs = state.sampleMs
                val layerId = exportLayer.id
                scope.launch {
                    val savedName = when (mode) {
                        LayerExportMode.FreezeFramePng -> {
                            val plan = LayerExport.planFreezeFrame(host, targetMs, transparent = transparent)
                            exportStillToFile(context, state, plan.scene, plan.timeMs, plan.width, plan.height, plan.fileName)
                        }
                        LayerExportMode.SingleLayerPng -> {
                            val plan = LayerExport.planLayerExport(host, layerId, targetMs, mode = mode, transparent = transparent, preserveEffects = preserveEffects, cropToBounds = cropToBounds)
                            if (plan != null) exportStillToFile(context, state, plan.scene, plan.timeMs, plan.width, plan.height, plan.fileName) else null
                        }
                        LayerExportMode.SingleLayerVideo -> {
                            val plan = LayerExport.planLayerExport(host, layerId, targetMs, mode = mode, transparent = transparent, preserveEffects = preserveEffects, cropToBounds = cropToBounds)
                            if (plan != null) {
                                withContext(Dispatchers.IO) {
                                    runCatching {
                                        val out = java.io.File(context.cacheDir, plan.fileName.substringBeforeLast('.') + ".xml")
                                        out.writeText(plan.scene.node.toXml())
                                        out.name
                                    }.getOrNull()
                                }
                            } else null
                        }
                    }
                    Toast.makeText(context, if (savedName != null) "Saved $savedName" else "Export failed", Toast.LENGTH_SHORT).show()
                }
                onDismiss()
            },
            onDismiss = { layerExportOpen = false; onDismiss() },
        )
        return
    }
    if (markerExportOpen) {
        MarkerExportDialog(state.scene.bookmarkMarks, context) { markerExportOpen = false; onDismiss() }
        return
    }
    val saveElement = rememberSaveToMyElements(state)
    MenuPopup(position, onDismiss) {
        if (state.selectedLayer?.link == null && !MultiSelect.active) MenuRow(stringResource(R.string.menu_save_to_my_assets)) { saveElement(onDismiss) }
        if (state.selectedLayer?.kind != "audio") {
            MenuRow(stringResource(R.string.menu_flip_horizontally)) {
                state.flip(horizontal = true)
                onDismiss()
            }
            MenuRow(stringResource(R.string.menu_flip_vertically)) {
                state.flip(horizontal = false)
                onDismiss()
            }
            if (media != null && !MultiSelect.active) MenuRow(stringResource(R.string.layer_tool_crop)) {
                onDismiss()
                state.openCrop()
            }
            MenuRow(stringResource(R.string.menu_fit_to_canvas)) { scope.launch { state.compositionArea("fit"); onDismiss() } }
            MenuRow(stringResource(R.string.menu_fill_the_canvas)) { scope.launch { state.compositionArea("fill"); onDismiss() } }
            MenuRow(stringResource(R.string.menu_stretch_to_canvas)) { scope.launch { state.compositionArea("stretch"); onDismiss() } }
            if (state.canIgnoreCamera && !MultiSelect.active) MenuRow(stringResource(if (state.selectedLayer?.node?.get("ignoreCamera") == "true") R.string.menu_follow_camera else R.string.menu_ignore_camera)) {
                state.toggleIgnoreCamera()
                onDismiss()
            }
            val group = state.selectedLayer?.isPlainGroup == true && !MultiSelect.active
            MenuRow(stringResource(if (state.selectedLayer?.node?.get("clippingMask") == "true") R.string.menu_release_clipping_mask else R.string.menu_create_clipping_mask), enabled = state.canClip, divider = !group) {
                state.toggleClippingMask()
                onDismiss()
            }
            if (group) MenuRow(stringResource(R.string.layer_tool_ungroup), enabled = state.selectedLayer?.canUngroup == true, divider = true) { onDismiss(); state.askUngroup() }
            MenuRow(stringResource(R.string.menu_convert_to_outline), enabled = state.selectedLayer?.let { it.kind == "text" || (it.kind == "shape" && (it.shape.isNotEmpty() || it.outlineShape != null)) } == true) {
                scope.launch { state.convertToOutline(); onDismiss() }
            }
        }
        val selectedLayer = state.selectedLayer
        if (selectedLayer != null && !MultiSelect.active) {
            val canExtendStart = state.scene.extendStartToPlayhead(selectedLayer.id, state.frame) != null
            val canExtendEnd = state.scene.extendEndToPlayhead(selectedLayer.id, state.frame) != null
            MenuRow("Extend start to playhead", enabled = canExtendStart, divider = true) {
                state.edit { s -> s.extendStartToPlayhead(selectedLayer.id, state.frame) ?: s }
                onDismiss()
            }
            MenuRow("Extend end to playhead", enabled = canExtendEnd) {
                state.edit { s -> s.extendEndToPlayhead(selectedLayer.id, state.frame) ?: s }
                onDismiss()
            }
            MenuRow("Export frame / layer") { layerExportOpen = true }
            if (selectedLayer.canConvertShapeToPath()) {
                MenuRow("Convert shape to path") {
                    state.convertShapeToPath()
                    onDismiss()
                }
            }
            MenuRow("Property Expressions", divider = true) { exprOpen = true }
            MenuRow("Batch Keyframes") { batchKfOpen = true }
            MenuRow("Roto Brush") { rotoOpen = true }
            MenuRow("Tracker Upgrades") { trackerUpgradesOpen = true }
        }
        MenuRow("Audio Mixer", divider = true) { mixerOpen = true }
        MenuRow("Transcript & SRT/VTT") { transcriptOpen = true }
        MenuRow("Curve Library") { curveLibOpen = true }
        MenuRow("Color Scopes") { scopesOpen = true }
        MenuRow("Onion Skinning") { onionOpen = true }
        MenuRow("Smart Media Relink") { relinkOpen = true }
        MenuRow("Missing Fonts") { missingFontsOpen = true }
        MenuRow("Export Queue") { exportQueueOpen = true }
        MenuRow("Workflow Quick Actions") { quickActionsOpen = true }
        MenuRow("Smart Audio Tools") { smartAudioOpen = true }
        MenuRow("Power Tools") { powerToolsOpen = true }
        if (video != null) {
            MenuRow(stringResource(R.string.menu_extract_audio), enabled = state.selectedLayer?.remapped != true) {
                scope.launch { state.askExtractAudio(context) }
                onDismiss()
            }
            if (!MultiSelect.active) MenuRow(stringResource(R.string.draw_title_track_motion)) {
                onDismiss()
                state.startTracking()
            }
            if (!MultiSelect.active) {
                val proxied = rememberProxied(video.uri)
                MenuRow(stringResource(if (proxied) R.string.menu_remove_proxy else R.string.menu_create_proxy), enabled = proxied || rememberProxyMakeable(video.uri)) {
                    toggleProxy(context, video.uri, proxied)
                    onDismiss()
                }
            }
        }
        val beatLayer = state.selectedLayer
        if (beatLayer?.soundUri != null && !MultiSelect.active) {
            MenuRow(stringResource(R.string.menu_mark_beats)) {
                state.playing = false
                state.beatMarkersOpen = true
                onDismiss()
            }
            MenuRow(stringResource(R.string.beat_link)) {
                state.playing = false
                state.beatLinkOpen = true
                onDismiss()
            }
        }
        if (state.scene.bookmarks.isNotEmpty() && !MultiSelect.active) {
            MenuRow("Export markers") { markerExportOpen = true }
            MenuRow(stringResource(R.string.menu_remove_all_bookmarks)) {
                state.removeAllBookmarks()
                onDismiss()
            }
        }
        if (mediaRecord != null) MenuRow(stringResource(R.string.media_info)) { mediaInfo = true }
        LabelColours(state, onDismiss)
        if (!MultiSelect.active && state.hasEmptyGaps) MenuRow(stringResource(R.string.menu_remove_empty_gaps)) {
            state.removeEmptyGaps()
            onDismiss()
        }
        MenuRow(stringResource(R.string.range_set_in)) { state.setRangeIn(); onDismiss() }
        MenuRow(stringResource(R.string.range_set_out)) { state.setRangeOut(); onDismiss() }
        if (app.absentmotion.export.ExportMarks.inMs != null || app.absentmotion.export.ExportMarks.outMs != null) MenuRow(stringResource(R.string.range_clear)) { state.clearRange(); onDismiss() }
        if (video != null && !MultiSelect.active) MenuRow(stringResource(R.string.reframe_title)) {
            state.playing = false
            state.reframeOpen = true
            onDismiss()
        }
        if (beatLayer?.soundUri != null && !MultiSelect.active) MenuRow(stringResource(R.string.midi_markers_title)) {
            state.playing = false
            state.midiMarkersOpen = true
            onDismiss()
        }
    }
}

@Composable
private fun QuickChip(
    label: String,
    enabled: Boolean,
    fill: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .then(if (fill) Modifier.fillMaxWidth() else Modifier)
            .height(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (enabled) Am.Button else Am.PanelInset)
            .alpha(if (enabled) 1f else 0.5f)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Am.OnDark, fontSize = 11.sp, maxLines = 1)
    }
}

internal object DropOrRise : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = IntOffset(
        endX(anchorBounds, windowSize, layoutDirection, popupContentSize),
        if (anchorBounds.bottom + popupContentSize.height <= windowSize.height) anchorBounds.bottom else (anchorBounds.top - popupContentSize.height).coerceAtLeast(0),
    )
}

internal class DropOrRiseSide(private val rose: androidx.compose.runtime.MutableState<Boolean>) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val drop = anchorBounds.bottom + popupContentSize.height <= windowSize.height
        if (rose.value == drop) rose.value = !drop
        return IntOffset(endX(anchorBounds, windowSize, layoutDirection, popupContentSize),
            if (drop) anchorBounds.bottom else (anchorBounds.top - popupContentSize.height).coerceAtLeast(0))
    }
}

internal object AboveLeft : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) =
        IntOffset(
            if (layoutDirection == LayoutDirection.Rtl) windowSize.width - popupContentSize.width - aboveLeftX(windowSize.width - anchorBounds.right, windowSize.width, popupContentSize.width, deskLayout)
            else aboveLeftX(anchorBounds.left, windowSize.width, popupContentSize.width, deskLayout),
            (anchorBounds.top - popupContentSize.height).coerceAtLeast(0),
        )
}

internal fun aboveLeftX(anchorLeft: Int, windowWidth: Int, popupWidth: Int, desktop: Boolean): Int =
    if (desktop) anchorLeft.coerceIn(0, maxOf(0, windowWidth - popupWidth)) else 0

@Composable
internal fun TransformMenu(state: EditorState, tab: Int, turn: Turn?, extra: (@Composable (close: () -> Unit) -> Unit)? = null, onDismiss: () -> Unit) {
    val resetName = if (!deskLayout && tab == ROTATE_TAB && turn != null) R.string.menu_reset_3d_rotation
        else listOf(R.string.menu_reset_location, R.string.menu_reset_rotation, R.string.menu_reset_scale, R.string.menu_reset_3d_rotation, R.string.menu_reset_skew, R.string.menu_reset_pivot)[tab]
    MenuPopup(AboveLeft, onDismiss, TransformOrigin(0f, 1f)) {
        extra?.invoke(onDismiss)
        MenuRow(stringResource(resetName)) {
            if (tab == ROTATE_TAB && turn != null) state.editSelected { turn.reset(it) } else state.resetTransform(listOf(tab))
            onDismiss()
        }
        MenuRow(stringResource(R.string.menu_reset_transform), divider = true) {
            state.resetTransform(listOf(0, 1, 2, 3, 4, 5))
            onDismiss()
        }
        if (deskLayout) {
            val basic = state.settings.basicTransform
            MenuRow(stringResource(if (basic) R.string.transform_advanced_controls else R.string.transform_basic_controls), divider = true) {
                state.settings.basicTransform = !basic
                onDismiss()
            }
        }
    }
}

@Composable
internal fun TransformControlsMenu(state: EditorState, onDone: (Boolean?) -> Unit) {
    MenuPopup(DropOrRise, { onDone(null) }) {
        for (basic in listOf(true, false)) {
            MenuRow(stringResource(if (basic) R.string.transform_basic_controls else R.string.transform_advanced_controls),
                trailing = if (state.settings.basicTransform == basic) PanelIcons.Check else null, divider = !basic) {
                state.settings.basicTransform = basic
                onDone(basic)
            }
        }
    }
}

@Composable
internal fun CopyPasteMenu(state: EditorState, below: Boolean = false, onDismiss: () -> Unit) {
    val drop = with(LocalDensity.current) { 33.dp.roundToPx() }
    val phone = remember(drop) { RightEdge { it.top + drop } }
    val position = if (below) DropOrRise else phone
    val layer = state.selectedLayer
    val count = state.chosenLayers.size
    var styleOpen by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<SavedPreset?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    saved?.let { PresetSavedDialog(it, PresetStore(context), onDismiss); return }
    val snapshot = StyleClipboard.snapshot
    MenuPopup(position, onDismiss) {
        if (styleOpen && snapshot != null) {
            PasteStylePanel(
                snapshot = snapshot,
                selected = StyleClipboard.selection,
                onToggle = StyleClipboard::toggle,
                onBack = { styleOpen = false },
                onCancel = onDismiss,
                onPaste = {
                    styleToast(context, state.pasteStyleOnChosen(StyleClipboard.activeSelection()))
                    onDismiss()
                },
            )
        } else {
            MenuRow(stringResource(R.string.menu_select_all_layers), enabled = state.scene.layers.isNotEmpty(), icon = ChromeIcons.SelectAll) {
                state.selectAll()
                onDismiss()
            }
            MenuRow(pluralStringResource(R.plurals.menu_duplicate_layers, count.coerceAtLeast(1), count.toString()), enabled = count > 0, icon = ChromeIcons.Duplicate) {
                state.duplicateChosen()
                onDismiss()
            }
            MenuRow(stringResource(R.string.menu_save_preset), enabled = layer != null && canSavePreset(layer), icon = ChromeIcons.SavePreset) {
                scope.launch {
                    saved = savePresetReported(state, PresetStore(context), context)
                    if (saved == null) onDismiss()
                }
            }
            MenuRow(
                pluralStringResource(R.plurals.menu_copy_layers, count.coerceAtLeast(1), count.toString()), enabled = count > 0, icon = ChromeIcons.Copy,
                subText = stringResource(R.string.menu_with_its_style),
            ) {
                state.copySelected()
                onDismiss()
            }
            MenuRow(pluralStringResource(R.plurals.menu_paste_layers, maxOf(1, state.pasteCount), maxOf(1, state.pasteCount).toString()), enabled = state.canPaste, icon = ChromeIcons.Paste) {
                state.pasteLayer()
                onDismiss()
            }
            val canPasteStyle = state.canPasteStyle
            MenuRow(
                stringResource(R.string.menu_paste_style),
                enabled = canPasteStyle,
                icon = ChromeIcons.PasteStyle,
                trailing = ChromeIcons.ChevronRight,
                trailingAction = if (canPasteStyle) ({ styleOpen = true }) else null,
                trailingDescription = stringResource(R.string.style_options),
                trailingTag = "paste-style-options",
            ) {
                styleToast(context, state.pasteStyleOnChosen())
                onDismiss()
            }
            if (state.scene.isElement || state.inGroup) {
                MenuRow(stringResource(R.string.menu_set_intro_end), divider = true) { state.markIntroEnd(); onDismiss() }
                MenuRow(stringResource(R.string.menu_set_outro_start)) { state.markOutroStart(); onDismiss() }
            }
            val videos = remember(state.project.node) { state.project.videoUris() }
            if (videos.isNotEmpty()) MenuRow(stringResource(R.string.menu_create_all_proxies), divider = true) {
                videos.forEach { VideoProxies.create(context, it) }
                onDismiss()
            }
        }
    }
}

@Composable
internal fun rememberProxied(uri: String): Boolean {
    val context = LocalContext.current
    val making by VideoProxies.progress.collectAsState()
    val revision by VideoProxies.revision.collectAsState()
    val ready by produceState(false, uri, revision) { value = withContext(Dispatchers.IO) { VideoProxies.has(context, uri) } }
    return ready || uri in making
}

@Composable
internal fun rememberProxyMakeable(uri: String): Boolean {
    val context = LocalContext.current
    return produceState(true, uri) { value = withContext(Dispatchers.IO) { VideoProxies.makeable(context, uri) } }.value
}

internal fun toggleProxy(context: android.content.Context, uri: String, proxied: Boolean) =
    if (proxied) VideoProxies.remove(context, uri) else VideoProxies.create(context, uri)

@Composable
private fun LabelColours(state: EditorState, onDismiss: () -> Unit) {
    val chosen = state.selectedLayer?.labelColour
    Row(
        Modifier.fillMaxWidth().height(40.dp).drawBehind { drawRect(MenuLine, size = Size(size.width, 1.dp.toPx())) }
            .horizontalScroll(rememberScrollState()).padding(start = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        for (colour in listOf(null) + LabelColour.entries) {
            Box(
                Modifier.width(34.dp).fillMaxHeight().buttonLabel(colour?.let { app.absentmotion.ui.editor.panels.colourText(it.start) } ?: stringResource(R.string.none)).clickable {
                    state.editSelected { it.withLabelColour(colour) }
                    onDismiss()
                },
                Alignment.Center,
            ) { LabelSwatch(colour, colour == chosen) }
        }
    }
}

@Composable
private fun LabelSwatch(colour: LabelColour?, chosen: Boolean) {
    Canvas(Modifier.size(24.dp)) {
        val dp = density
        val inset = if (chosen) 1.8f * dp else 0f
        val inner = Size(size.width - 2 * inset, size.height - 2 * inset)
        if (chosen) drawRoundRect(Am.OnDark, cornerRadius = CornerRadius(4f * dp))
        if (colour == null) {
            drawRoundRect(Am.Faint, Offset(inset, inset), inner, CornerRadius(2.5f * dp))
            val a = 3.8f * dp
            val b = size.width - a
            drawLine(Color.White, Offset(a, a), Offset(b, b), 1.3f * dp, StrokeCap.Round)
            drawLine(Color.White, Offset(b, a), Offset(a, b), 1.3f * dp, StrokeCap.Round)
        } else {
            drawRoundRect(Brush.linearGradient(listOf(Color(colour.start), Color(colour.end)), Offset(inset, inset), Offset(size.width - inset, size.height - inset)), Offset(inset, inset), inner, CornerRadius(if (chosen) 2.5f * dp else 3f * dp))
        }
    }
}

internal const val MIN_SIDE = 32
internal const val MAX_SIDE = 4096
internal const val CUSTOM = "custom"

internal val Resolutions = listOf(
    2160 to "2160p (4k)", 1440 to "1440p (QHD)", 1080 to "1080p (FHD)", 720 to "720p (HD)",
    540 to "540p (SD)", 360 to "360p", 270 to "270p", 180 to "180p",
)
internal val FrameRates = app.absentmotion.ui.home.FrameRates

internal class BackgroundChoice(@StringRes val name: Int, val argb: Int)

internal val Backgrounds = listOf(
    BackgroundChoice(R.string.menu_bg_black, 0xFF000000.toInt()), BackgroundChoice(R.string.menu_bg_white, 0xFFFFFFFF.toInt()),
    BackgroundChoice(R.string.menu_bg_light_grey, 0xFFD8D8D8.toInt()), BackgroundChoice(R.string.menu_bg_green, 0xFF00B140.toInt()),
    BackgroundChoice(R.string.menu_bg_blue, 0xFF0047BB.toInt()), BackgroundChoice(R.string.menu_bg_transparent, 0x00000000),
)

internal class Aspect(val key: String, val w: Int, val h: Int, val boxW: Dp, val boxH: Dp)

internal val Aspects = listOf(
    Aspect("16:9", 16, 9, 55.dp, 31.dp), Aspect("9:16", 9, 16, 31.dp, 55.dp), Aspect("4:5", 4, 5, 31.dp, 39.dp),
    Aspect("1:1", 1, 1, 31.dp, 31.dp), Aspect("4:3", 4, 3, 41.dp, 31.dp),
)

internal fun sizeFor(aspect: Aspect, resolution: Int): Pair<Int, Int> {
    val short = minOf(aspect.w, aspect.h)
    val long = maxOf(aspect.w, aspect.h)
    if (short == long) return resolution to resolution
    val res = minOf(resolution, MAX_SIDE * short / long)
    val side = ((res * long / short.toDouble()) / 2).roundToInt() * 2
    return if (aspect.w >= aspect.h) side to res else res to side
}

internal fun aspectOf(width: Int, height: Int): String =
    Aspects.firstOrNull { sizeFor(it, minOf(width, height)) == width to height }?.key ?: CUSTOM

private class FixedPosition(private val at: IntOffset) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize) = at
}

@Composable
internal fun ProjectSettingsPopup(state: EditorState, onDismiss: () -> Unit) {
    val density = LocalDensity.current
    val window = LocalWindowInfo.current.containerSize
    val top = WindowInsets.statusBars.getTop(density)
    val bottom = WindowInsets.navigationBars.getBottom(density)
    val area = with(density) { DpSize(window.width.toDp(), (window.height - top - bottom).toDp()) }
    val position = remember(top) { FixedPosition(IntOffset(0, top)) }
    Popup(position, onDismiss, PopupProperties(focusable = true)) {
        Box(Modifier.size(area).presenceScrim(Color.Black.copy(alpha = 0.3f)).pointerInput(Unit) { detectTapGestures { onDismiss() } }) {
            SettingsPanel(state, onDismiss, Modifier.align(Alignment.BottomCenter).heightIn(max = area.height).presence(slide = 1f, fade = false))
        }
    }
}

@Composable
private fun SettingsPanel(state: EditorState, onDismiss: () -> Unit, modifier: Modifier) {
    if (state.inGroup) {
        GroupSettingsPanel(state, onDismiss, modifier)
        return
    }
    val scene = state.scene
    val focus = LocalFocusManager.current
    val derived = aspectOf(scene.width, scene.height)
    var custom by remember { mutableStateOf(derived == CUSTOM) }
    val aspect = if (custom) CUSTOM else derived
    val resolution = minOf(scene.width, scene.height)
    fun change(width: Int = scene.width, height: Int = scene.height, fps: Int = scene.fps, bgColor: Int = scene.bgColor) =
        state.changeSettings(width, height, fps, bgColor)
    fun resize(ratio: Aspect, short: Int) {
        val (w, h) = sizeFor(ratio, short)
        change(width = w, height = h)
    }
    var advanced by remember { mutableStateOf(false) }
    var customFpsOpen by remember { mutableStateOf(false) }
    if (customFpsOpen) {
        CustomFpsDialog(
            currentFps = scene.fps,
            onApply = { fps -> change(fps = fps); customFpsOpen = false },
            onDismiss = { customFpsOpen = false },
        )
    }
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).animateContentSize(app.absentmotion.ui.theme.Motion.fast()).heightIn(min = if (scene.isElement) 503.dp else 433.dp).clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(MenuBg)
            .pointerInput(Unit) { detectTapGestures { } }
            .padding(horizontal = if (LocalWide.current) ((androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - 420.dp) / 2).coerceAtLeast(0.dp) else 0.dp),
    ) {
        Box(Modifier.size(40.dp).clickable(onClick = onDismiss), Alignment.Center) {
            Icon(ChromeIcons.Close, stringResource(R.string.action_close), Modifier.size(24.dp), tint = Am.OnDark)
            HoldName(stringResource(R.string.action_close))
        }
        AspectRow(
            aspect,
            onPick = {
                focus.clearFocus()
                custom = false
                resize(it, resolution)
            },
            onCustom = {
                focus.clearFocus()
                custom = true
            },
        )
        Spacer(Modifier.height(10.dp))
        SettingRow(stringResource(if (scene.isElement) R.string.menu_asset_resolution else R.string.menu_resolution)) {
            if (aspect == CUSTOM) {
                CustomSize(scene.width, scene.height, { w, h -> change(width = w, height = h) }) {
                    SavedSizesButton(state.settings, scene.width, scene.height) { w, h -> change(width = w, height = h) }
                }
            } else {
                val ratio = Aspects.first { it.key == aspect }
                Dropdown("${resolution}p") { close ->
                    Resolutions.forEachIndexed { i, (short, label) ->
                        PickRow(label, divider = i < Resolutions.lastIndex) { resize(ratio, short); close() }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        SettingRow(stringResource(R.string.menu_frame_rate)) {
            Dropdown("${scene.fps} fps") { close ->
                FrameRates.forEach { rate ->
                    PickRow("$rate fps", divider = true) { change(fps = rate); close() }
                }
                PickRow("Custom (1-240)", divider = false) { close(); customFpsOpen = true }
            }
        }
        Spacer(Modifier.height(10.dp))
        SettingRow(stringResource(R.string.menu_background)) {
            val shown = Backgrounds.firstOrNull { it.argb == scene.bgColor || (it.argb ushr 24 == 0 && scene.bgColor ushr 24 == 0) }
            Dropdown(stringResource(shown?.name ?: R.string.menu_custom), swatch = scene.bgColor) { close ->
                Backgrounds.forEachIndexed { i, choice ->
                    PickRow(stringResource(choice.name), swatch = choice.argb, divider = i < Backgrounds.lastIndex) { change(bgColor = choice.argb); close() }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        SettingRow(stringResource(R.string.version_history)) {
            Row(
                Modifier.fillMaxSize().clip(FieldShape).background(Am.Card).clickable { onDismiss(); state.historyOpen = true }.padding(start = 10.dp, end = 4.5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.earlier_versions), Modifier.weight(1f), color = Am.Navy, fontSize = 15.sp, maxLines = 1)
                Icon(ChromeIcons.ChevronRight, null, Modifier.size(24.dp), tint = Am.Navy)
            }
        }
        if (scene.isElement) {
            Spacer(Modifier.height(10.dp))
            SettingRow(stringResource(R.string.menu_precompose)) {
                Dropdown(stringResource(PrecomposeOptions.firstOrNull { it.first == scene.precompose }?.second ?: PrecomposeOptions[0].second)) { close ->
                    PrecomposeOptions.forEachIndexed { i, (value, label) ->
                        PickRow(stringResource(label), divider = i < PrecomposeOptions.lastIndex) { state.setElementOption("precompose", value); close() }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SettingRow(stringResource(R.string.menu_retiming)) {
                Dropdown(stringResource(RetimingOptions.firstOrNull { it.first == scene.retime }?.second ?: RetimingOptions[0].second)) { close ->
                    RetimingOptions.forEachIndexed { i, (value, label) ->
                        PickRow(stringResource(label), divider = i < RetimingOptions.lastIndex) { state.setElementOption("retime", value); close() }
                    }
                }
            }
        }
        AdvancedFold(advanced, { advanced = it }, stringResource(state.settings.previewQuality.label))
        if (advanced) {
            Spacer(Modifier.height(10.dp))
            SettingRow(stringResource(R.string.preview_quality)) {
                Dropdown(stringResource(state.settings.previewQuality.label)) { close ->
                    PreviewQuality.entries.forEachIndexed { i, quality ->
                        PickRow(stringResource(quality.label), divider = i < PreviewQuality.entries.lastIndex) { state.settings.previewQuality = quality; close() }
                    }
                }
            }
            if (deskLayout) {
                Spacer(Modifier.height(10.dp))
                SettingRow(stringResource(R.string.timeline_auto_scroll)) {
                    val on = state.settings.timelineAutoScroll
                    Dropdown(stringResource(if (on) R.string.audio_choice_on else R.string.audio_choice_off)) { close ->
                        PickRow(stringResource(R.string.audio_choice_on), divider = true) { state.settings.timelineAutoScroll = true; close() }
                        PickRow(stringResource(R.string.audio_choice_off), divider = false) { state.settings.timelineAutoScroll = false; close() }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SettingRow(stringResource(R.string.timeline_style)) {
                Dropdown(stringResource(if (scene.tracksTimeline) R.string.timeline_style_tracks else R.string.timeline_style_layers)) { close ->
                    PickRow(stringResource(R.string.timeline_style_layers), divider = true) { state.edit { it.withTracksTimeline(false) }; close() }
                    PickRow(stringResource(R.string.timeline_style_tracks), divider = false) { state.edit { it.withTracksTimeline(true) }; close() }
                }
            }
            Spacer(Modifier.height(10.dp))
            SettingRow(stringResource(R.string.settings_safe_zones)) {
                val activePreset = SafeZoneSelection.preset
                val safeLabel = when {
                    !state.settings.safeZones -> stringResource(R.string.audio_choice_off)
                    activePreset == null -> stringResource(R.string.audio_choice_on)
                    else -> activePreset.label
                }
                Dropdown(safeLabel) { close ->
                    PickRow(stringResource(R.string.audio_choice_off), divider = true) {
                        state.settings.safeZones = false
                        SafeZoneSelection.preset = null
                        close()
                    }
                    PickRow(stringResource(R.string.audio_choice_on), divider = true) {
                        state.settings.safeZones = true
                        SafeZoneSelection.preset = null
                        close()
                    }
                    val presets = SafeZonePreset.entries.filter { it != SafeZonePreset.None }
                    presets.forEachIndexed { i, preset ->
                        PickRow(preset.label, divider = i < presets.lastIndex) {
                            SafeZoneSelection.preset = preset
                            state.settings.safeZones = true
                            close()
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            SettingRow(stringResource(R.string.timeline_row_height)) {
                val choices = listOf(R.string.timeline_row_normal, R.string.timeline_row_tall, R.string.timeline_row_extra_tall)
                Dropdown(stringResource(choices[state.settings.timelineRows])) { close ->
                    choices.forEachIndexed { i, label -> PickRow(stringResource(label), divider = i < choices.lastIndex) { state.settings.timelineRows = i; close() } }
                }
            }
            Spacer(Modifier.height(10.dp))
            SettingRow(stringResource(R.string.preview_3d_space)) {
                Dropdown(stringResource(if (state.spaceView != null) R.string.audio_choice_on else R.string.audio_choice_off)) { close ->
                    PickRow(stringResource(R.string.audio_choice_on), divider = true) { if (state.spaceView == null) state.toggleSpaceView(); close() }
                    PickRow(stringResource(R.string.audio_choice_off), divider = false) { if (state.spaceView != null) state.toggleSpaceView(); close() }
                }
            }
            Spacer(Modifier.height(64.dp))
        }
    }
}

@Composable
private fun GroupSettingsPanel(state: EditorState, onDismiss: () -> Unit, modifier: Modifier) {
    val scene = state.scene
    val options = listOf("off" to R.string.group_retime_off) + RetimingOptions
    Column(
        modifier.fillMaxWidth().height(97.dp).clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp)).background(MenuBg)
            .pointerInput(Unit) { detectTapGestures { } },
    ) {
        Box(Modifier.size(40.dp).clickable(onClick = onDismiss), Alignment.Center) {
            Icon(ChromeIcons.Close, stringResource(R.string.action_close), Modifier.size(24.dp), tint = Am.OnDark)
            HoldName(stringResource(R.string.action_close))
        }
        SettingRow(stringResource(R.string.menu_retiming)) {
            Dropdown(stringResource(options.firstOrNull { it.first == scene.retime }?.second ?: options[0].second)) { close ->
                options.forEachIndexed { i, (value, label) ->
                    PickRow(stringResource(label), divider = i < options.lastIndex) { state.setElementOption("retime", value); close() }
                }
            }
        }
    }
}

@Composable
private fun AspectRow(selected: String, onPick: (Aspect) -> Unit, onCustom: () -> Unit) {
    Row(Modifier.padding(start = 22.dp).height(56.dp), verticalAlignment = Alignment.CenterVertically) {
        Aspects.forEach { a ->
            AspectButton(a.boxW, a.boxH, a.key == selected, onClick = { onPick(a) }) {
                Text(a.key, color = if (a.key == selected) Am.OnAccent else Am.Navy, fontSize = deskSp(10f), maxLines = 1)
            }
        }
        val custom = selected == CUSTOM
        AspectButton(31.dp, 31.dp, custom, stringResource(R.string.menu_custom_aspect_ratio), onCustom) {
            Icon(ChromeIcons.Pencil, stringResource(R.string.menu_custom_aspect_ratio), Modifier.size(16.dp), tint = if (custom) Am.OnAccent else Am.HomeDim)
        }
    }
}

@Composable
private fun AspectButton(w: Dp, h: Dp, selected: Boolean, name: String = "", onClick: () -> Unit, content: @Composable BoxScope.() -> Unit) {
    Box(Modifier.fillMaxHeight().clickable(onClick = onClick).padding(horizontal = 10.dp), Alignment.Center) {
        HoldName(name)
        val shape = RoundedCornerShape(2.dp)
        Box(
            Modifier.size(w, h).background(if (selected) Am.Accent else Am.Card, shape)
                .then(if (selected) Modifier.border(1.dp, Am.Navy, shape) else Modifier),
            Alignment.Center, content = content,
        )
    }
}

@Composable
private fun AdvancedFold(open: Boolean, onOpen: (Boolean) -> Unit, chosen: String) {
    val turn by androidx.compose.animation.core.animateFloatAsState(if (open) 180f else 0f, app.absentmotion.ui.theme.Motion.fast(), label = "fold")
    Row(
        Modifier.padding(start = 32.dp, end = 24.dp, top = 8.dp).fillMaxWidth().height(40.dp).clip(FieldShape).clickable { onOpen(!open) },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(stringResource(R.string.settings_section_advanced), color = Am.OnDark, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
        Box(Modifier.weight(1f).padding(horizontal = 12.dp).height(1.dp).background(MenuLine))
        if (!open) Text(chosen, color = Am.OnDarkDim, fontSize = 14.sp, maxLines = 1)
        Icon(ChromeIcons.ChevronDown, null, Modifier.padding(start = 6.dp).size(20.dp).graphicsLayer { rotationZ = turn }, tint = Am.OnDark)
    }
}

@Composable
private fun SettingRow(label: String, field: @Composable BoxScope.() -> Unit) {
    Row(Modifier.padding(start = 32.dp).height(37.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(140.dp).padding(end = 6.dp), color = Am.OnDark, maxLines = 2, lineHeight = 16.sp, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(10.sp, 15.sp, 0.5.sp))
        Box(Modifier.width(180.dp).fillMaxHeight(), content = field)
    }
}

private object DropdownPosition : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (anchorBounds.right - popupContentSize.width).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val fitsBelow = anchorBounds.bottom + popupContentSize.height <= windowSize.height
        val y = if (fitsBelow) anchorBounds.bottom else (anchorBounds.top - popupContentSize.height).coerceAtLeast(0)
        return IntOffset(x, y)
    }
}

@Composable
private fun Dropdown(text: String, swatch: Int? = null, options: @Composable ColumnScope.(close: () -> Unit) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    Box(Modifier.fillMaxSize()) {
        Row(
            Modifier.fillMaxSize().clip(FieldShape).background(Am.Card)
                .clickable {
                    focus.clearFocus()
                    open = true
                }
                .padding(start = if (swatch != null) 6.dp else 10.dp, end = 4.5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (swatch != null) {
                Swatch(swatch)
                Spacer(Modifier.width(5.dp))
            }
            Text(text, Modifier.weight(1f), color = Am.Navy, fontSize = 15.sp, maxLines = 1)
            Icon(ChromeIcons.ChevronDown, null, Modifier.size(24.dp), tint = Am.Navy)
        }
        Presence(open) {
            Popup(DropdownPosition, { open = false }, PopupProperties(focusable = true)) {
                Column(
                    Modifier.presence(scaleFrom = 0.94f, origin = TransformOrigin(1f, 0f)).width(180.dp).heightIn(max = 330.dp).clip(FieldShape).background(MenuBg)
                        .verticalScroll(rememberScrollState()),
                ) { options { open = false } }
            }
        }
    }
}

@Composable
private fun PickRow(text: String, swatch: Int? = null, divider: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().height(48.dp).clickable(onClick = onClick).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (swatch != null) {
            Swatch(swatch)
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = Am.OnDark, fontSize = 15.sp, maxLines = 1)
    }
    if (divider) Box(Modifier.fillMaxWidth().height(1.dp).background(ListLine))
}

@Composable
private fun Swatch(argb: Int) {
    val shape = RoundedCornerShape(5.dp)
    val fill = if (argb ushr 24 == 0) Modifier.checkerboard(3.dp) else Modifier.background(Color(argb))
    Box(Modifier.size(24.dp).clip(shape).then(fill).border(1.dp, Color(0x40808080), shape))
}

private fun Modifier.checkerboard(cell: Dp): Modifier = drawWithCache {
    val c = cell.toPx()
    val dark = Path()
    for (row in 0 until (size.height / c).toInt() + 1) {
        for (col in 0 until (size.width / c).toInt() + 1) {
            if ((row + col) % 2 == 0) dark.addRect(Rect(col * c, row * c, (col + 1) * c, (row + 1) * c))
        }
    }
    onDrawBehind {
        drawRect(Color(0xFFE5E5E5))
        drawPath(dark, Color(0xFFCCCCCC))
    }
}

@Composable
private fun CustomSize(width: Int, height: Int, onChange: (Int, Int) -> Unit, trailing: @Composable () -> Unit) {
    var w by remember(width) { mutableStateOf(width.toString()) }
    var h by remember(height) { mutableStateOf(height.toString()) }
    var dirty by remember { mutableStateOf(false) }
    val commit by rememberUpdatedState {
        val changed = dirty
        dirty = false
        val newW = w.toIntOrNull()?.coerceIn(MIN_SIDE, MAX_SIDE) ?: width
        val newH = h.toIntOrNull()?.coerceIn(MIN_SIDE, MAX_SIDE) ?: height
        w = newW.toString()
        h = newH.toString()
        if (changed && (newW != width || newH != height)) onChange(newW, newH)
    }
    DisposableEffect(Unit) { onDispose { commit() } }
    Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
        SizeField(w, { w = it.filter(Char::isDigit).take(4); dirty = true }, { commit() }, Modifier.weight(1f))
        Text("x", Modifier.padding(horizontal = 8.dp), color = Am.OnDark, fontSize = 15.sp)
        SizeField(h, { h = it.filter(Char::isDigit).take(4); dirty = true }, { commit() }, Modifier.weight(1f))
        trailing()
    }
}

@Composable
private fun SavedSizesButton(settings: app.absentmotion.library.AppSettings, width: Int, height: Int, onPick: (Int, Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var naming by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    val saved = settings.savedSizes
    Box(Modifier.padding(start = 6.dp).fillMaxHeight().width(37.dp)) {
        Box(Modifier.fillMaxSize().clip(FieldShape).background(Am.Card).clickable { focus.clearFocus(); open = true }, Alignment.Center) {
            Icon(ChromeIcons.SavePreset, stringResource(R.string.newproject_saved_sizes), Modifier.size(22.dp), tint = Am.Navy)
            HoldName(stringResource(R.string.newproject_saved_sizes))
        }
        Presence(open) {
            Popup(DropdownPosition, { open = false }, PopupProperties(focusable = true)) {
                Column(
                    Modifier.presence(scaleFrom = 0.94f, origin = TransformOrigin(1f, 0f)).width(240.dp).heightIn(max = 330.dp).clip(FieldShape).background(MenuBg)
                        .verticalScroll(rememberScrollState()),
                ) {
                    PickRow(stringResource(R.string.newproject_save_size_title), divider = saved.isNotEmpty()) { open = false; naming = true }
                    saved.forEachIndexed { i, size ->
                        PickRow("${size.name}  ${size.label}", divider = i < saved.lastIndex) { open = false; onPick(size.width, size.height) }
                    }
                }
            }
        }
    }
    if (naming) {
        app.absentmotion.ui.home.SizeNameDialog(stringResource(R.string.newproject_save_size_title), "", dark = true, onDismiss = { naming = false }, hint = stringResource(R.string.newproject_save_size_hint, "$width × $height")) { name ->
            naming = false
            settings.savedSizes = app.absentmotion.library.SavedSizes.with(settings.savedSizes, name, width, height)
        }
    }
}

@Composable
private fun SizeField(value: String, onValue: (String) -> Unit, onLeave: () -> Unit, modifier: Modifier) {
    var focused by remember { mutableStateOf(false) }
    val focus = LocalFocusManager.current
    DoubleTapToType(value, onValue, modifier.fillMaxHeight()) { gate, typed, onTyped ->
        BasicTextField(
            typed, onTyped,
            gate.clip(FieldShape).background(Am.Card).onFocusChanged {
                if (focused && !it.isFocused) onLeave()
                focused = it.isFocused
            },
            textStyle = TextStyle(color = Am.Navy, fontSize = 15.sp, textAlign = TextAlign.Center).withUiFont(),
            singleLine = true,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { focus.clearFocus() }),
            cursorBrush = SolidColor(Am.Navy),
            decorationBox = { inner -> Box(Modifier.fillMaxSize(), Alignment.Center) { inner() } },
        )
    }
}

private suspend fun exportStillToFile(
    context: android.content.Context,
    state: EditorState,
    scene: app.absentmotion.model.Scene,
    timeMs: Int,
    width: Int,
    height: Int,
    fileName: String,
): String? {
    val file = java.io.File(context.cacheDir, fileName)
    return try {
        val ok = state.engine.stillPng(scene, timeMs, width.coerceAtLeast(1), height.coerceAtLeast(1), file)
        if (ok) file.name else null
    } catch (e: CancellationException) {
        throw e
    } catch (_: Exception) {
        null
    }
}

@Composable
private fun CustomFpsDialog(currentFps: Int, onApply: (Int) -> Unit, onDismiss: () -> Unit) {
    var fpsText by remember(currentFps) { mutableStateOf(CustomFps.format(currentFps.toDouble())) }
    var bpmText by remember { mutableStateOf("") }
    val parsed = CustomFps.parse(fpsText)
    val invalid = fpsText.isNotBlank() && parsed == null
    val bpm = bpmText.trim().toDoubleOrNull()?.takeIf { it.isFinite() && it > 0.0 }
    val recommendation = remember(bpm, currentFps) {
        bpm?.let { CustomFps.nearestExactIntegerFps(it, currentFps.toDouble()) }
    }
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Custom frame rate", color = Am.OnDark) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                BasicTextField(
                    value = fpsText,
                    onValueChange = { raw -> fpsText = raw.filter { it.isDigit() || it == '.' }.take(6) },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Am.PanelInset).border(1.dp, if (invalid) Color(0xFFD93025) else Color.Transparent, RoundedCornerShape(8.dp)).padding(horizontal = 12.dp, vertical = 10.dp),
                    textStyle = TextStyle(color = Am.OnDark, fontSize = 15.sp).withUiFont(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    cursorBrush = SolidColor(Am.Accent),
                    decorationBox = { inner ->
                        Box {
                            if (fpsText.isEmpty()) Text("FPS (1-240)", color = Am.OnDarkDim, fontSize = 14.sp)
                            inner()
                        }
                    },
                )
                BasicTextField(
                    value = bpmText,
                    onValueChange = { raw -> bpmText = raw.filter { it.isDigit() || it == '.' }.take(6) },
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(Am.PanelInset).padding(horizontal = 12.dp, vertical = 10.dp),
                    textStyle = TextStyle(color = Am.OnDark, fontSize = 15.sp).withUiFont(),
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    cursorBrush = SolidColor(Am.Accent),
                    decorationBox = { inner ->
                        Box {
                            if (bpmText.isEmpty()) Text("BPM sync helper (optional)", color = Am.OnDarkDim, fontSize = 14.sp)
                            inner()
                        }
                    },
                )
                if (invalid) {
                    Text("Enter a frame rate between 1 and 240", color = Color(0xFFFF6B6B), fontSize = 12.sp)
                } else if (recommendation != null) {
                    val recFps = recommendation.fps.roundToInt()
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp)).background(Am.Button).clickable { fpsText = CustomFps.format(recFps.toDouble()) }.padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text("Use $recFps fps (${recommendation.framesPerBeat} fpb)", color = Am.Accent, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    }
                }
            }
        },
        confirmButton = {
            DialogPill("Apply") {
                val chosen = parsed?.roundToInt()?.coerceIn(CustomFps.MIN.toInt(), CustomFps.MAX.toInt()) ?: return@DialogPill
                onApply(chosen)
            }
        },
        dismissButton = { DialogPill("Cancel", primary = false, editor = true, onClick = onDismiss) },
        containerColor = Am.Field,
    )
}

@Composable
private fun MarkerExportDialog(marks: List<app.absentmotion.model.Scene.Mark>, context: android.content.Context, onDismiss: () -> Unit) {
    val markers = remember(marks) { MarkerFormats.fromSceneMarks(marks) }
    var format by remember { mutableStateOf(0) }
    val output = remember(markers, format) {
        when (format) {
            1 -> MarkerFormats.exportCsv(markers)
            2 -> MarkerFormats.exportAudacityLabels(markers)
            else -> MarkerFormats.exportYouTubeChapters(markers)
        }
    }
    val labels = listOf("YouTube", "CSV", "Audacity")
    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export markers", color = Am.OnDark) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    labels.forEachIndexed { idx, label ->
                        val selected = format == idx
                        Box(
                            Modifier.weight(1f).clip(RoundedCornerShape(8.dp)).background(if (selected) Am.Accent else Am.Button).clickable { format = idx }.padding(vertical = 8.dp),
                            Alignment.Center,
                        ) {
                            Text(label, color = if (selected) Am.OnAccent else Am.OnDark, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
                Box(Modifier.fillMaxWidth().heightIn(max = 180.dp).clip(RoundedCornerShape(8.dp)).background(Am.PanelInset).verticalScroll(rememberScrollState()).padding(10.dp)) {
                    Text(output.ifEmpty { "No markers" }, color = Am.OnDark, fontSize = 12.sp)
                }
            }
        },
        confirmButton = {
            DialogPill("Copy") {
                val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                clip?.setPrimaryClip(android.content.ClipData.newPlainText("Elite Motion Markers", output))
                Toast.makeText(context, "Markers copied", Toast.LENGTH_SHORT).show()
                onDismiss()
            }
        },
        dismissButton = { DialogPill("Close", primary = false, editor = true, onClick = onDismiss) },
        containerColor = Am.Field,
    )
}
