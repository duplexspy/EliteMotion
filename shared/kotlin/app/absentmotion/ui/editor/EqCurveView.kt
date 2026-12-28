package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.audio.AudioFx
import app.absentmotion.audio.EqBand
import app.absentmotion.audio.EqResponse
import app.absentmotion.ui.theme.Am
import java.util.Locale
import kotlin.math.hypot
import kotlin.math.roundToInt

private val FreqGridMarks = listOf(
    50.0 to "50",
    100.0 to "100",
    200.0 to "200",
    500.0 to "500",
    1000.0 to "1k",
    2000.0 to "2k",
    5000.0 to "5k",
    10000.0 to "10k",
)

private val GainGridMarks = listOf(-18.0, -12.0, -6.0, 0.0, 6.0, 12.0, 18.0)

@Composable
fun EqCurveView(
    fx: AudioFx,
    onChange: (AudioFx) -> Unit,
    modifier: Modifier = Modifier,
    displayRangeDb: Double = EqResponse.MAX_GAIN_DB,
    sampleRate: Double = EqResponse.DEFAULT_SAMPLE_RATE,
    onGestureEnd: () -> Unit = {},
) {
    val bands = remember(fx) { EqResponse.bandsFrom(fx) }
    var selected by remember { mutableIntStateOf(-1) }
    EqCurveView(
        bands = bands,
        onBandChange = { index, freq, gain ->
            val band = bands.getOrNull(index) ?: return@EqCurveView
            onChange(EqResponse.applyBand(fx, band, freq, gain))
        },
        modifier = modifier,
        selectedIndex = selected,
        onSelectBand = { selected = it },
        displayRangeDb = displayRangeDb,
        sampleRate = sampleRate,
        onGestureEnd = onGestureEnd,
    )
}

@Composable
fun EqCurveView(
    bands: List<EqBand>,
    onBandChange: (index: Int, freqHz: Double, gainDb: Double) -> Unit,
    modifier: Modifier = Modifier,
    selectedIndex: Int = -1,
    onSelectBand: (Int) -> Unit = {},
    displayRangeDb: Double = EqResponse.MAX_GAIN_DB,
    sampleRate: Double = EqResponse.DEFAULT_SAMPLE_RATE,
    onGestureEnd: () -> Unit = {},
) {
    val range = displayRangeDb.coerceAtLeast(3.0)
    val latestBands by rememberUpdatedState(bands)
    val latestChange by rememberUpdatedState(onBandChange)
    val latestSelect by rememberUpdatedState(onSelectBand)
    val latestEnd by rememberUpdatedState(onGestureEnd)

    val lineColor = Am.Line
    val faintColor = Am.Faint
    val accentColor = Am.Accent
    val accentLitColor = Am.AccentLit
    val onDarkColor = Am.OnDark
    val panelColor = Am.Panel

    val curveSamples = remember(bands, sampleRate) {
        EqResponse.sampleCurve(bands, points = 160, sampleRate = sampleRate)
    }

    BoxWithConstraints(
        modifier
            .height(180.dp)
            .clip(RoundedCornerShape(8.dp))
            .background(Am.Well)
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        val plotW = constraints.maxWidth.toFloat().coerceAtLeast(1f)
        val plotH = (constraints.maxHeight.toFloat() - 18f).coerceAtLeast(1f)

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(range) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        val h = (size.height.toFloat() - 18f).coerceAtLeast(1f)
                        val currentBands = latestBands
                        if (currentBands.isEmpty()) return@awaitEachGesture

                        var bestIndex = -1
                        var bestDist = 42.dp.toPx()
                        currentBands.forEachIndexed { index, band ->
                            val bx = EqResponse.freqToNormalized(band.freqHz) * w
                            val by = (1f - EqResponse.gainToNormalized(band.gainDb, -range, range)) * h
                            val d = hypot(down.position.x - bx, down.position.y - by)
                            if (d < bestDist) {
                                bestDist = d
                                bestIndex = index
                            }
                        }
                        if (bestIndex < 0) return@awaitEachGesture

                        down.consume()
                        latestSelect(bestIndex)

                        fun updateAt(pos: Offset) {
                            val target = latestBands.getOrNull(bestIndex) ?: return
                            val normX = (pos.x / w).coerceIn(0f, 1f)
                            val normY = 1f - (pos.y / h).coerceIn(0f, 1f)
                            val freq = EqResponse.normalizedToFreq(normX).coerceIn(target.minFreqHz, target.maxFreqHz)
                            val gain = EqResponse.normalizedToGain(normY, -range, range).coerceIn(target.minGainDb, target.maxGainDb)
                            latestChange(bestIndex, freq, gain)
                        }

                        updateAt(down.position)
                        try {
                            do {
                                val event = awaitPointerEvent()
                                val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                if (change.pressed) {
                                    change.consume()
                                    updateAt(change.position)
                                }
                            } while (event.changes.any { it.pressed })
                        } finally {
                            latestEnd()
                        }
                    }
                },
        ) {
            val w = size.width.coerceAtLeast(1f)
            val h = (size.height - 18f).coerceAtLeast(1f)
            val zeroY = h * 0.5f

            for ((freq, _) in FreqGridMarks) {
                val x = EqResponse.freqToNormalized(freq) * w
                drawLine(lineColor, Offset(x, 0f), Offset(x, h), strokeWidth = 1.dp.toPx())
            }

            for (db in GainGridMarks) {
                if (db < -range || db > range) continue
                val y = (1f - EqResponse.gainToNormalized(db, -range, range)) * h
                val strokeColor = if (db == 0.0) faintColor.copy(alpha = 0.65f) else lineColor
                val strokeW = if (db == 0.0) 1.5.dp.toPx() else 1.dp.toPx()
                drawLine(strokeColor, Offset(0f, y), Offset(w, y), strokeWidth = strokeW)
            }

            if (curveSamples.size >= 2) {
                val linePath = Path()
                val fillPath = Path()
                curveSamples.forEachIndexed { idx, db ->
                    val x = idx.toFloat() / (curveSamples.size - 1) * w
                    val y = (1f - EqResponse.gainToNormalized(db.toDouble(), -range, range)) * h
                    if (idx == 0) {
                        linePath.moveTo(x, y)
                        fillPath.moveTo(x, zeroY)
                        fillPath.lineTo(x, y)
                    } else {
                        linePath.lineTo(x, y)
                        fillPath.lineTo(x, y)
                    }
                }
                fillPath.lineTo(w, zeroY)
                fillPath.close()

                drawPath(fillPath, color = accentColor.copy(alpha = 0.2f))
                drawPath(
                    linePath,
                    color = accentLitColor,
                    style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            bands.forEachIndexed { index, band ->
                val x = EqResponse.freqToNormalized(band.freqHz) * w
                val y = (1f - EqResponse.gainToNormalized(band.gainDb, -range, range)) * h
                val active = index == selectedIndex
                val radius = if (active) 9.dp.toPx() else 7.dp.toPx()
                if (active) {
                    drawCircle(accentColor.copy(alpha = 0.28f), radius = 15.dp.toPx(), center = Offset(x, y))
                }
                drawCircle(panelColor, radius = radius, center = Offset(x, y))
                drawCircle(if (active) accentLitColor else accentColor, radius = radius, center = Offset(x, y), style = Stroke(2.dp.toPx()))
                drawCircle(onDarkColor, radius = 2.dp.toPx(), center = Offset(x, y))
            }
        }

        for ((freq, label) in FreqGridMarks) {
            val x = (EqResponse.freqToNormalized(freq) * plotW - 14f).roundToInt()
            Text(
                text = label,
                color = Am.Faint,
                fontSize = 9.sp,
                modifier = Modifier.offset { IntOffset(x.coerceIn(0, (plotW - 28f).roundToInt()), (plotH + 2f).roundToInt()) },
            )
        }

        if (selectedIndex in bands.indices) {
            val activeBand = bands[selectedIndex]
            val freqText = if (activeBand.freqHz >= 1000.0) {
                String.format(Locale.US, "%.2f kHz", activeBand.freqHz / 1000.0)
            } else {
                String.format(Locale.US, "%.0f Hz", activeBand.freqHz)
            }
            val gainText = String.format(Locale.US, "%+.1f dB", activeBand.gainDb)
            Text(
                text = "${activeBand.label}  $freqText  $gainText",
                color = Color.White,
                fontSize = 10.sp,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(Am.Panel.copy(alpha = 0.85f))
                    .padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}
