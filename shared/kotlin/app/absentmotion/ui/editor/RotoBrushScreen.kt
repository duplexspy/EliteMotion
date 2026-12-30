package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.platform.Bitmap
import app.absentmotion.platform.asImageBitmap
import app.absentmotion.roto.RotoEdgeSettings
import app.absentmotion.roto.RotoOutputMode
import app.absentmotion.roto.RotoOverlayMode
import app.absentmotion.roto.RotoPoint
import app.absentmotion.roto.RotoStroke
import app.absentmotion.roto.RotoTool
import app.absentmotion.ui.theme.Am
import kotlin.math.ceil

@Composable
fun RotoBrushScreen(
    layerName: String,
    currentFrame: Int,
    onApply: (strokes: List<RotoStroke>, edge: RotoEdgeSettings, output: RotoOutputMode) -> Unit,
    onFreeze: () -> Unit,
    onClose: () -> Unit,
    propagationProgress: Float = 0f,
    previewBitmap: Bitmap? = null,
    isLoadingFrame: Boolean = false,
    mediaLabel: String = "",
    modifier: Modifier = Modifier,
) {
    var activeTool by remember { mutableStateOf(RotoTool.FOREGROUND) }
    var overlayMode by remember { mutableStateOf(RotoOverlayMode.RED_TINT) }
    var outputMode by remember { mutableStateOf(RotoOutputMode.CUTOUT_LAYER) }
    var brushSize by remember { mutableFloatStateOf(24f) }
    var feather by remember { mutableFloatStateOf(1.5f) }
    var choke by remember { mutableFloatStateOf(0f) }
    var contrast by remember { mutableFloatStateOf(1f) }
    var frozen by remember { mutableStateOf(false) }
    var strokeTick by remember { mutableIntStateOf(0) }
    val strokes = remember { mutableStateListOf<RotoStroke>() }
    val activePoints = remember { mutableStateListOf<RotoPoint>() }
    val imageBitmap = remember(previewBitmap) { previewBitmap?.asImageBitmap() }
    val monochromeFilter = remember {
        ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })
    }

    Column(
        modifier
            .fillMaxSize()
            .background(Color(0xFF101216))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                if (mediaLabel.isNotBlank()) "Roto Brush · $layerName · $mediaLabel (F$currentFrame)"
                else "Roto Brush · $layerName (F$currentFrame)",
                color = Am.OnDark,
                fontSize = 15.sp,
                modifier = Modifier.weight(1f),
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                RotoActionChip(if (frozen) "Frozen" else "Freeze Span", frozen) {
                    frozen = true
                    onFreeze()
                }
                RotoActionChip("Apply", true) {
                    onApply(strokes.toList(), RotoEdgeSettings(feather, choke, contrast), outputMode)
                }
                RotoActionChip("Close", false, onClose)
            }
        }

        if (propagationProgress in 0.01f..0.99f) {
            LinearProgressIndicator(progress = { propagationProgress }, modifier = Modifier.fillMaxWidth())
        }

        Box(
            Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(10.dp))
                .background(
                    when (overlayMode) {
                        RotoOverlayMode.ON_CHECKER -> Color(0xFF2B2F36)
                        RotoOverlayMode.ALPHA_ONLY -> Color(0xFF0A0B0D)
                        else -> Color(0xFF1B1E24)
                    },
                )
                .pointerInput(activeTool, brushSize, currentFrame) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            activePoints.clear()
                            activePoints.add(RotoPoint(offset.x, offset.y))
                            strokeTick += 1
                        },
                        onDrag = { change, _ ->
                            activePoints.add(RotoPoint(change.position.x, change.position.y))
                            strokeTick += 1
                        },
                        onDragEnd = {
                            if (activePoints.isNotEmpty()) {
                                strokes.add(RotoStroke(currentFrame, activeTool, brushSize, 0.7f, activePoints.toList()))
                                activePoints.clear()
                                strokeTick += 1
                            }
                        },
                    )
                },
        ) {
            if (overlayMode == RotoOverlayMode.ON_CHECKER) {
                Canvas(Modifier.fillMaxSize()) {
                    drawCheckerboard(cellPx = 16.dp.toPx())
                }
            }

            if (imageBitmap != null) {
                Image(
                    bitmap = imageBitmap,
                    contentDescription = mediaLabel.ifBlank { layerName },
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    alpha = if (overlayMode == RotoOverlayMode.ALPHA_ONLY) 0.16f else 1f,
                    colorFilter = if (overlayMode == RotoOverlayMode.ALPHA_ONLY) monochromeFilter else null,
                )
            }

            Canvas(Modifier.fillMaxSize()) {
                if (overlayMode == RotoOverlayMode.RED_TINT && imageBitmap != null) {
                    drawRect(Color(0x38EF4444))
                }
                if (strokeTick >= 0) {
                    for (stroke in strokes) {
                        val color = strokeColor(stroke.tool, overlayMode, active = false)
                        drawRotoPath(stroke.points, color, stroke.radiusPx)
                    }
                    if (activePoints.isNotEmpty()) {
                        val color = strokeColor(activeTool, overlayMode, active = true)
                        drawRotoPath(activePoints, color, brushSize)
                    }
                }
            }

            if (isLoadingFrame) {
                Column(
                    Modifier
                        .align(Alignment.Center)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xCC101216))
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp), strokeWidth = 2.5.dp, color = Am.Accent)
                    Text("Loading frame...", color = Am.OnDark, fontSize = 12.sp)
                }
            } else if (imageBitmap == null) {
                Text(
                    "No video/image frame found for this layer — strokes still saved",
                    Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 24.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color(0xB3101216))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    color = Am.OnDarkDim,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                )
            }

            Text(
                "Overlay: ${overlayMode.name} · Output: ${outputMode.name} · Strokes: ${strokes.size}",
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(10.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color(0x99101216))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
                color = Am.OnDarkDim,
                fontSize = 11.sp,
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RotoActionChip("+ FG", activeTool == RotoTool.FOREGROUND) { activeTool = RotoTool.FOREGROUND }
            RotoActionChip("− BG", activeTool == RotoTool.BACKGROUND) { activeTool = RotoTool.BACKGROUND }
            RotoActionChip("Erase", activeTool == RotoTool.ERASE) { activeTool = RotoTool.ERASE }
            RotoActionChip("Refine", activeTool == RotoTool.REFINE_EDGE) { activeTool = RotoTool.REFINE_EDGE }
            RotoActionChip("Undo", false) {
                if (strokes.isNotEmpty()) {
                    strokes.removeAt(strokes.lastIndex)
                    strokeTick += 1
                }
            }
            RotoActionChip("Clear", false) {
                if (strokes.isNotEmpty() || activePoints.isNotEmpty()) {
                    strokes.clear()
                    activePoints.clear()
                    strokeTick += 1
                }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RotoOverlayMode.entries.forEach { mode ->
                RotoActionChip(mode.name.replace('_', ' '), overlayMode == mode) { overlayMode = mode }
            }
        }

        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Brush ${brushSize.toInt()}px", color = Am.OnDarkDim, fontSize = 11.sp)
                Slider(value = brushSize, onValueChange = { brushSize = it }, valueRange = 4f..96f)
            }
            Column(Modifier.weight(1f)) {
                Text("Feather ${feather.toInt()}px", color = Am.OnDarkDim, fontSize = 11.sp)
                Slider(value = feather, onValueChange = { feather = it }, valueRange = 0f..12f)
            }
            Column(Modifier.weight(1f)) {
                Text("Choke ${choke.toInt()}px", color = Am.OnDarkDim, fontSize = 11.sp)
                Slider(value = choke, onValueChange = { choke = it }, valueRange = -8f..8f)
            }
            Column(Modifier.weight(1f)) {
                Text("Contrast ${(contrast * 100).toInt()}%", color = Am.OnDarkDim, fontSize = 11.sp)
                Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.5f..3f)
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RotoOutputMode.entries.forEach { mode ->
                RotoActionChip(mode.name.replace('_', ' '), outputMode == mode) { outputMode = mode }
            }
        }
    }
}

private fun strokeColor(tool: RotoTool, overlayMode: RotoOverlayMode, active: Boolean): Color {
    if (overlayMode == RotoOverlayMode.ALPHA_ONLY) {
        return when (tool) {
            RotoTool.FOREGROUND -> if (active) Color.White else Color(0xE6FFFFFF)
            RotoTool.BACKGROUND -> if (active) Color(0xFF000000) else Color(0xCC000000)
            RotoTool.ERASE -> if (active) Color(0xFF4B5563) else Color(0xCC4B5563)
            RotoTool.REFINE_EDGE -> if (active) Color(0xFFD1D5DB) else Color(0xCCD1D5DB)
        }
    }
    return when (tool) {
        RotoTool.FOREGROUND -> if (active) Color(0xCC34D399) else Color(0xAA34D399)
        RotoTool.BACKGROUND -> if (active) Color(0xCCF87171) else Color(0xAAF87171)
        RotoTool.ERASE -> if (active) Color(0xCCFBBF24) else Color(0x99FBBF24)
        RotoTool.REFINE_EDGE -> if (active) Color(0xCC60A5FA) else Color(0xAA60A5FA)
    }
}

private fun DrawScope.drawCheckerboard(cellPx: Float) {
    if (cellPx <= 0f) return
    val light = Color(0xFF3B4048)
    val dark = Color(0xFF23272E)
    val cols = ceil(size.width / cellPx).toInt()
    val rows = ceil(size.height / cellPx).toInt()
    drawRect(dark)
    for (row in 0 until rows) {
        for (col in 0 until cols) {
            if ((row + col) % 2 == 0) {
                drawRect(
                    color = light,
                    topLeft = Offset(col * cellPx, row * cellPx),
                    size = Size(cellPx, cellPx),
                )
            }
        }
    }
}

private fun DrawScope.drawRotoPath(
    points: List<RotoPoint>,
    color: Color,
    width: Float,
) {
    if (points.size == 1) {
        drawCircle(color, radius = width / 2f, center = Offset(points[0].x, points[0].y))
        return
    }
    val path = Path().apply {
        moveTo(points[0].x, points[0].y)
        for (i in 1 until points.size) {
            lineTo(points[i].x, points[i].y)
        }
    }
    drawPath(path, color = color, style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round))
}

@Composable
private fun RotoActionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) Am.Accent else Am.Button)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = if (selected) Color.Black else Am.OnDark, fontSize = 11.sp, maxLines = 1)
    }
}
