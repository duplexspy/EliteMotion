package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

internal class SafeZones(val covered: List<Rect>, val lines: List<Rect>)

internal object SafeZoneSelection {
    var preset by mutableStateOf<SafeZonePreset?>(null)
    var customAspect by mutableStateOf<CustomAspectRatio?>(null)
}

internal fun safeZones(width: Float, height: Float): SafeZones {
    if (width <= 0f || height <= 0f) return SafeZones(emptyList(), emptyList())
    if (height > width) return SafeZones(
        listOf(Rect(0f, 0f, width, height * 0.13f), Rect(0f, height * 0.78f, width, height), Rect(width * 0.88f, height * 0.45f, width, height * 0.78f)),
        emptyList(),
    )
    fun inset(share: Float) = Rect(width * share, height * share, width * (1 - share), height * (1 - share))
    return SafeZones(emptyList(), listOf(inset(0.05f), inset(0.1f)))
}

@Composable
internal fun SafeZoneOverlay(
    width: Int,
    height: Int,
    scale: Float,
    offset: Offset,
    preset: SafeZonePreset? = SafeZoneSelection.preset,
    customAspect: CustomAspectRatio? = SafeZoneSelection.customAspect,
) = Canvas(Modifier.fillMaxSize()) { drawSafeZones(width, height, scale, offset, preset, customAspect) }

internal fun DrawScope.drawSafeZones(
    width: Int,
    height: Int,
    scale: Float,
    offset: Offset,
    preset: SafeZonePreset? = null,
    customAspect: CustomAspectRatio? = null,
) {
    val w = width.toFloat()
    val h = height.toFloat()
    if (preset != null) {
        val spec = computeSafeZone(preset, w, h, customAspect)
        val stroke = Stroke(1.5.dp.toPx())
        fun placeNorm(r: NormRect) = Rect(
            offset.x + r.left * w * scale,
            offset.y + r.top * h * scale,
            offset.x + r.right * w * scale,
            offset.y + r.bottom * h * scale,
        )
        for (r in spec.letterbox) placeNorm(r).let { drawRect(Color(0x99000000), it.topLeft, it.size) }
        for (r in spec.covered) placeNorm(r).let { drawRect(Color(0x66FF3B30), it.topLeft, it.size) }
        for (r in spec.outlines) placeNorm(r).let { drawRect(Color.White.copy(alpha = 0.85f), it.topLeft, it.size, style = stroke) }
        for (line in spec.lines) {
            drawLine(
                Color.White.copy(alpha = 0.75f),
                Offset(offset.x + line.x1 * w * scale, offset.y + line.y1 * h * scale),
                Offset(offset.x + line.x2 * w * scale, offset.y + line.y2 * h * scale),
                1.dp.toPx(),
            )
        }
        return
    }
    val zones = safeZones(w, h)
    fun place(r: Rect) = Rect(offset + r.topLeft * scale, Size(r.width * scale, r.height * scale))
    for (r in zones.covered) place(r).let { drawRect(Color(0x66FF3B30), it.topLeft, it.size) }
    for (r in zones.lines) place(r).let { drawRect(Color.White.copy(alpha = 0.85f), it.topLeft, it.size, style = Stroke(1.5.dp.toPx())) }
}
