package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import app.absentmotion.editor.MotionPathSample
import app.absentmotion.editor.OnionLayerSnapshot
import app.absentmotion.editor.OnionSkinConfig
import app.absentmotion.editor.TimingChartTick
import app.absentmotion.ui.theme.Am
import kotlin.math.abs

@Composable
internal fun OnionSkinOverlay(
    config: OnionSkinConfig,
    ghosts: List<OnionLayerSnapshot>,
    motionPath: List<MotionPathSample>,
    timingTicks: List<TimingChartTick>,
    canvasWidth: Int,
    canvasHeight: Int,
    scale: Float,
    offset: Offset,
    layerHalfWidth: Float = 80f,
    layerHalfHeight: Float = 80f,
    modifier: Modifier = Modifier,
) {
    if (!config.enabled || canvasWidth <= 0 || canvasHeight <= 0 || scale <= 0f) return
    val accent = Am.Accent
    val beforeColor = Color(config.beforeColorArgb)
    val afterColor = Color(config.afterColorArgb)
    Canvas(modifier.fillMaxSize()) {
        if (config.showMotionPath && motionPath.size >= 2) {
            drawMotionPath(motionPath, offset, scale, accent)
        }
        for (snapshot in ghosts) {
            drawGhostOutline(snapshot, offset, scale, layerHalfWidth, layerHalfHeight)
        }
        if (config.showTimingChart && timingTicks.isNotEmpty()) {
            drawTimingChart(
                ticks = timingTicks,
                left = 20.dp.toPx(),
                right = size.width - 20.dp.toPx(),
                centerY = size.height - 20.dp.toPx(),
                barHeight = 18.dp.toPx(),
                beforeColor = beforeColor,
                afterColor = afterColor,
                accentColor = accent,
            )
        }
    }
}

@Composable
internal fun TimingChartBar(
    ticks: List<TimingChartTick>,
    beforeColor: Color = Color(0xFFFF4D4F),
    afterColor: Color = Color(0xFF3B82F6),
    modifier: Modifier = Modifier,
) {
    val accent = Am.Accent
    Canvas(modifier.fillMaxWidth().height(28.dp)) {
        drawTimingChart(
            ticks = ticks,
            left = 8.dp.toPx(),
            right = size.width - 8.dp.toPx(),
            centerY = size.height / 2f,
            barHeight = 16.dp.toPx(),
            beforeColor = beforeColor,
            afterColor = afterColor,
            accentColor = accent,
        )
    }
}

private fun DrawScope.drawMotionPath(
    samples: List<MotionPathSample>,
    offset: Offset,
    scale: Float,
    accent: Color,
) {
    val path = Path()
    samples.forEachIndexed { i, sample ->
        val p = Offset(offset.x + sample.x * scale, offset.y + sample.y * scale)
        if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
    }
    drawPath(
        path = path,
        color = Color.White.copy(alpha = 0.5f),
        style = Stroke(
            width = 1.5.dp.toPx(),
            pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())),
        ),
    )
    for (sample in samples) {
        if (!sample.isKeyframe) continue
        val p = Offset(offset.x + sample.x * scale, offset.y + sample.y * scale)
        drawCircle(
            color = if (sample.isCurrent) accent else Color.White.copy(alpha = 0.85f),
            radius = if (sample.isCurrent) 4.dp.toPx() else 2.5.dp.toPx(),
            center = p,
        )
    }
}

private fun DrawScope.drawGhostOutline(
    snapshot: OnionLayerSnapshot,
    offset: Offset,
    scale: Float,
    halfW: Float,
    halfH: Float,
) {
    val ghost = snapshot.ghost
    val center = Offset(offset.x + snapshot.x * scale, offset.y + snapshot.y * scale)
    val w = maxOf(8f, abs(halfW * snapshot.scaleX) * 2f * scale)
    val h = maxOf(8f, abs(halfH * snapshot.scaleY) * 2f * scale)
    val tint = Color(ghost.colorArgb).copy(alpha = ghost.alpha.coerceIn(0f, 1f))
    val fillTint = Color(ghost.colorArgb).copy(alpha = (ghost.alpha * 0.2f).coerceIn(0f, 0.35f))
    val topLeft = Offset(center.x - w / 2f, center.y - h / 2f)
    val rectSize = Size(w, h)
    rotate(degrees = snapshot.rotationDeg, pivot = center) {
        drawRoundRect(
            color = fillTint,
            topLeft = topLeft,
            size = rectSize,
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
        )
        drawRoundRect(
            color = tint,
            topLeft = topLeft,
            size = rectSize,
            cornerRadius = CornerRadius(4.dp.toPx(), 4.dp.toPx()),
            style = Stroke(width = 1.5.dp.toPx()),
        )
        val cross = 5.dp.toPx()
        drawLine(tint, Offset(center.x - cross, center.y), Offset(center.x + cross, center.y), strokeWidth = 1.2.dp.toPx())
        drawLine(tint, Offset(center.x, center.y - cross), Offset(center.x, center.y + cross), strokeWidth = 1.2.dp.toPx())
    }
}

private fun DrawScope.drawTimingChart(
    ticks: List<TimingChartTick>,
    left: Float,
    right: Float,
    centerY: Float,
    barHeight: Float,
    beforeColor: Color,
    afterColor: Color,
    accentColor: Color,
) {
    val width = (right - left).coerceAtLeast(1f)
    drawRoundRect(
        color = Color(0x99000000),
        topLeft = Offset(left - 8.dp.toPx(), centerY - barHeight / 2f - 4.dp.toPx()),
        size = Size(width + 16.dp.toPx(), barHeight + 8.dp.toPx()),
        cornerRadius = CornerRadius(8.dp.toPx(), 8.dp.toPx()),
    )
    drawLine(
        color = Color.White.copy(alpha = 0.28f),
        start = Offset(left, centerY),
        end = Offset(right, centerY),
        strokeWidth = 1.dp.toPx(),
    )
    for (tick in ticks) {
        val x = left + tick.normalized.coerceIn(0f, 1f) * width
        val color = when {
            tick.isCurrent -> accentColor
            tick.isGhostBefore -> beforeColor
            tick.isGhostAfter -> afterColor
            else -> Color.White.copy(alpha = 0.7f)
        }
        val halfH = when {
            tick.isCurrent -> barHeight * 0.55f
            tick.isKeyframe -> barHeight * 0.42f
            else -> barHeight * 0.28f
        }
        val stroke = if (tick.isCurrent) 2.5.dp.toPx() else if (tick.isKeyframe) 1.8.dp.toPx() else 1.2.dp.toPx()
        drawLine(color, Offset(x, centerY - halfH), Offset(x, centerY + halfH), strokeWidth = stroke)
        if (tick.isKeyframe && !tick.isCurrent) {
            drawCircle(color, radius = 2.dp.toPx(), center = Offset(x, centerY - halfH - 2.dp.toPx()))
        }
    }
}
