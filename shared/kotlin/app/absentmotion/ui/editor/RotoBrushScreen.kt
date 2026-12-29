package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.roto.RotoEdgeSettings
import app.absentmotion.roto.RotoOutputMode
import app.absentmotion.roto.RotoOverlayMode
import app.absentmotion.roto.RotoPoint
import app.absentmotion.roto.RotoStroke
import app.absentmotion.roto.RotoTool
import app.absentmotion.ui.theme.Am

@Composable
fun RotoBrushScreen(
    layerName: String,
    currentFrame: Int,
    onApply: (strokes: List<RotoStroke>, edge: RotoEdgeSettings, output: RotoOutputMode) -> Unit,
    onFreeze: () -> Unit,
    onClose: () -> Unit,
    propagationProgress: Float = 0f,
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

    Column(
        modifier
            .fillMaxSize()
            .background(Color(0xFF101216))
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Text("Roto Brush · $layerName (F$currentFrame)", color = Am.OnDark, fontSize = 15.sp)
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
                .background(if (overlayMode == RotoOverlayMode.ON_CHECKER) Color(0xFF2B2F36) else Color(0xFF1B1E24))
                .pointerInput(activeTool, brushSize, currentFrame) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            activePoints.clear()
                            activePoints.add(RotoPoint(offset.x, offset.y))
                        },
                        onDrag = { change, _ ->
                            activePoints.add(RotoPoint(change.position.x, change.position.y))
                            strokeTick += 1
                        },
                        onDragEnd = {
                            if (activePoints.isNotEmpty()) {
                                strokes.add(RotoStroke(currentFrame, activeTool, brushSize, 0.7f, activePoints.toList()))
                                activePoints.clear()
                            }
                        },
                    )
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val _tick = strokeTick
                if (_tick >= 0) {
                    for (stroke in strokes) {
                        val color = when (stroke.tool) {
                            RotoTool.FOREGROUND -> Color(0xAA34D399)
                            RotoTool.BACKGROUND -> Color(0xAAF87171)
                            RotoTool.ERASE -> Color(0x99FBBF24)
                            RotoTool.REFINE_EDGE -> Color(0xAA60A5FA)
                        }
                        drawRotoPath(stroke.points, color, stroke.radiusPx)
                    }
                    if (activePoints.isNotEmpty()) {
                        val color = when (activeTool) {
                            RotoTool.FOREGROUND -> Color(0xCC34D399)
                            RotoTool.BACKGROUND -> Color(0xCCF87171)
                            RotoTool.ERASE -> Color(0xCCFBBF24)
                            RotoTool.REFINE_EDGE -> Color(0xCC60A5FA)
                        }
                        drawRotoPath(activePoints, color, brushSize)
                    }
                }
            }
            Text(
                "Overlay: ${overlayMode.name} · Output: ${outputMode.name} · Strokes: ${strokes.size}",
                Modifier.align(Alignment.BottomStart).padding(10.dp),
                color = Am.OnDarkDim,
                fontSize = 11.sp,
            )
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RotoActionChip("+ FG", activeTool == RotoTool.FOREGROUND) { activeTool = RotoTool.FOREGROUND }
            RotoActionChip("− BG", activeTool == RotoTool.BACKGROUND) { activeTool = RotoTool.BACKGROUND }
            RotoActionChip("Erase", activeTool == RotoTool.ERASE) { activeTool = RotoTool.ERASE }
            RotoActionChip("Refine", activeTool == RotoTool.REFINE_EDGE) { activeTool = RotoTool.REFINE_EDGE }
            RotoActionChip("Undo", false) { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            RotoOverlayMode.entries.forEach { mode ->
                RotoActionChip(mode.name.replace('_', ' '), overlayMode == mode) { overlayMode = mode }
            }
        }

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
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

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawRotoPath(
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
