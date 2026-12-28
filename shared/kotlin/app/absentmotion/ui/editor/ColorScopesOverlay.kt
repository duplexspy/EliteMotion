package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.engine.ColorScopeMode
import app.absentmotion.engine.ColorScopeSnapshot
import app.absentmotion.engine.ColorScopes
import app.absentmotion.engine.HistogramData
import app.absentmotion.engine.ParadeData
import app.absentmotion.engine.VectorscopeData
import app.absentmotion.engine.WaveformData
import app.absentmotion.ui.theme.Am
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

@Composable
fun ColorScopesOverlay(
    snapshot: ColorScopeSnapshot,
    modifier: Modifier = Modifier,
    initialMode: ColorScopeMode = ColorScopeMode.Waveform,
    onModeChange: ((ColorScopeMode) -> Unit)? = null,
    onClose: (() -> Unit)? = null,
) {
    var mode by remember { mutableStateOf(initialMode) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    val shape = RoundedCornerShape(12.dp)

    Column(
        modifier
            .offset { IntOffset(offsetX.roundToInt(), offsetY.roundToInt()) }
            .width(268.dp)
            .clip(shape)
            .background(Am.Panel.copy(alpha = 0.94f))
            .border(1.dp, Am.Line, shape)
            .padding(8.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .pointerInput(Unit) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        offsetX += dragAmount.x
                        offsetY += dragAmount.y
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "Scopes",
                color = Am.OnDark,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            if (onClose != null) {
                Text(
                    "Close",
                    color = Am.Caption,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onClose)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            ColorScopeMode.entries.forEach { entry ->
                val selected = entry == mode
                val tabLabel = when (entry) {
                    ColorScopeMode.Histogram -> "Hist"
                    ColorScopeMode.Waveform -> "Wave"
                    ColorScopeMode.Parade -> "RGB"
                    ColorScopeMode.Vectorscope -> "Vec"
                }
                Text(
                    tabLabel,
                    color = if (selected) Am.OnAccent else Am.OnDarkDim,
                    fontSize = 10.sp,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(6.dp))
                        .background(if (selected) Am.Accent else Am.Field)
                        .clickable {
                            mode = entry
                            onModeChange?.invoke(entry)
                        }
                        .padding(vertical = 4.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(144.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Am.Deepest),
        ) {
            when (mode) {
                ColorScopeMode.Histogram -> drawHistogram(snapshot.histogram)
                ColorScopeMode.Waveform -> drawWaveform(snapshot.waveform)
                ColorScopeMode.Parade -> drawParade(snapshot.parade)
                ColorScopeMode.Vectorscope -> drawVectorscope(snapshot.vectorscope)
            }
        }
    }
}

private fun DrawScope.drawIreGraticule() {
    val gridColor = Color.White.copy(alpha = 0.14f)
    for (step in 1..3) {
        val y = size.height * (step / 4f)
        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
    }
}

private fun DrawScope.drawHistogram(data: HistogramData) {
    drawIreGraticule()
    if (data.maxCount <= 0) return
    val max = data.maxCount.toFloat()
    drawHistogramChannel(data.red, max, Color(0xFFFF453A).copy(alpha = 0.42f))
    drawHistogramChannel(data.green, max, Color(0xFF32D74B).copy(alpha = 0.42f))
    drawHistogramChannel(data.blue, max, Color(0xFF0A84FF).copy(alpha = 0.42f))
    drawHistogramStroke(data.luma, max, Color.White.copy(alpha = 0.9f))
}

private fun DrawScope.drawHistogramChannel(bins: IntArray, max: Float, color: Color) {
    val path = Path().apply {
        moveTo(0f, size.height)
        for (i in 0 until 256) {
            val x = size.width * (i / 255f)
            val y = size.height * (1f - (bins[i] / max).coerceIn(0f, 1f))
            lineTo(x, y)
        }
        lineTo(size.width, size.height)
        close()
    }
    drawPath(path, color)
}

private fun DrawScope.drawHistogramStroke(bins: IntArray, max: Float, color: Color) {
    val path = Path().apply {
        for (i in 0 until 256) {
            val x = size.width * (i / 255f)
            val y = size.height * (1f - (bins[i] / max).coerceIn(0f, 1f))
            if (i == 0) moveTo(x, y) else lineTo(x, y)
        }
    }
    drawPath(path, color, style = Stroke(width = 1.5f))
}

private fun DrawScope.drawWaveform(data: WaveformData) {
    drawIreGraticule()
    if (data.maxCount <= 0) return
    val cellW = size.width / data.columns
    val cellH = size.height / data.rows
    val max = data.maxCount.toFloat()
    for (row in 0 until data.rows) {
        val y = size.height - (row + 1) * cellH
        for (col in 0 until data.columns) {
            val count = data.at(col, row)
            if (count > 0) {
                val intensity = sqrt((count / max).coerceIn(0f, 1f))
                drawRect(
                    color = Color(0xFF4CD964).copy(alpha = (0.2f + intensity * 0.8f).coerceIn(0f, 1f)),
                    topLeft = Offset(col * cellW, y),
                    size = Size(cellW + 0.5f, cellH + 0.5f),
                )
            }
        }
    }
}

private fun DrawScope.drawParade(data: ParadeData) {
    drawIreGraticule()
    val third = size.width / 3f
    val divider = Color.White.copy(alpha = 0.22f)
    drawLine(divider, Offset(third, 0f), Offset(third, size.height), strokeWidth = 1f)
    drawLine(divider, Offset(third * 2f, 0f), Offset(third * 2f, size.height), strokeWidth = 1f)
    if (data.maxCount <= 0) return
    val max = data.maxCount.toFloat()
    drawParadeChannel(data.red, data.columns, data.rows, max, 0f, third, Color(0xFFFF453A))
    drawParadeChannel(data.green, data.columns, data.rows, max, third, third, Color(0xFF32D74B))
    drawParadeChannel(data.blue, data.columns, data.rows, max, third * 2f, third, Color(0xFF0A84FF))
}

private fun DrawScope.drawParadeChannel(
    bins: IntArray,
    columns: Int,
    rows: Int,
    max: Float,
    startX: Float,
    width: Float,
    tint: Color,
) {
    val cellW = width / columns
    val cellH = size.height / rows
    for (row in 0 until rows) {
        val y = size.height - (row + 1) * cellH
        for (col in 0 until columns) {
            val count = bins[row * columns + col]
            if (count > 0) {
                val intensity = sqrt((count / max).coerceIn(0f, 1f))
                drawRect(
                    color = tint.copy(alpha = (0.2f + intensity * 0.8f).coerceIn(0f, 1f)),
                    topLeft = Offset(startX + col * cellW, y),
                    size = Size(cellW + 0.5f, cellH + 0.5f),
                )
            }
        }
    }
}

private fun DrawScope.drawVectorscope(data: VectorscopeData) {
    val radius = minOf(size.width, size.height) * 0.44f
    val center = Offset(size.width * 0.5f, size.height * 0.5f)
    val grid = Color.White.copy(alpha = 0.16f)
    drawCircle(grid, radius = radius, center = center, style = Stroke(width = 1f))
    drawCircle(grid, radius = radius * 0.5f, center = center, style = Stroke(width = 1f))
    drawLine(grid, Offset(center.x - radius, center.y), Offset(center.x + radius, center.y), strokeWidth = 1f)
    drawLine(grid, Offset(center.x, center.y - radius), Offset(center.x, center.y + radius), strokeWidth = 1f)

    val skinRad = ColorScopes.SKIN_TONE_ANGLE_DEG * (PI / 180.0)
    val skinEnd = Offset(
        center.x + (cos(skinRad) * radius).toFloat(),
        center.y - (sin(skinRad) * radius).toFloat(),
    )
    drawLine(Color(0xFFFFB86C).copy(alpha = 0.45f), center, skinEnd, strokeWidth = 1.25f)

    val targets = listOf(
        Triple(1f, 0f, 0f) to Color(0xFFFF453A),
        Triple(0f, 1f, 0f) to Color(0xFF32D74B),
        Triple(0f, 0f, 1f) to Color(0xFF0A84FF),
        Triple(1f, 1f, 0f) to Color(0xFFFFD60A),
        Triple(0f, 1f, 1f) to Color(0xFF64D2FF),
        Triple(1f, 0f, 1f) to Color(0xFFFF375F),
    )
    for ((rgb, col) in targets) {
        val (cb, cr) = ColorScopes.chromaOf(rgb.first, rgb.second, rgb.third)
        val p = Offset(center.x + cb * radius * 2f, center.y - cr * radius * 2f)
        drawRect(col.copy(alpha = 0.7f), Offset(p.x - 3f, p.y - 3f), Size(6f, 6f), style = Stroke(width = 1f))
    }

    if (data.maxCount <= 0) return
    val max = data.maxCount.toFloat()
    val scale = radius * 2f / data.size
    val originX = center.x - radius
    val originY = center.y - radius
    for (y in 0 until data.size) {
        for (x in 0 until data.size) {
            val count = data.at(x, y)
            if (count > 0) {
                val intensity = sqrt((count / max).coerceIn(0f, 1f))
                drawRect(
                    color = Color(0xFF7CE8FF).copy(alpha = (0.25f + intensity * 0.75f).coerceIn(0f, 1f)),
                    topLeft = Offset(originX + x * scale, originY + y * scale),
                    size = Size(maxOf(scale, 1.5f), maxOf(scale, 1.5f)),
                )
            }
        }
    }
}
