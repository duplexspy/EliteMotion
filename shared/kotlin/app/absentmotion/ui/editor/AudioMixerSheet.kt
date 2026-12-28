package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.audio.AudioMixer
import app.absentmotion.audio.MAX_GAIN
import app.absentmotion.audio.MixerState
import app.absentmotion.audio.MixerTrack
import app.absentmotion.ui.theme.Am
import java.util.Locale

private val StripShape = RoundedCornerShape(8.dp)
private val ControlShape = RoundedCornerShape(5.dp)

@Composable
fun AudioMixerSheet(
    state: MixerState,
    onStateChange: (MixerState) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
            .background(Am.Panel)
            .padding(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Audio Mixer",
                color = Am.OnDark,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            ChipAction("Reset Peaks") { onStateChange(state.resetPeaks()) }
            ChipAction("Clear M/S") { onStateChange(state.clearMutes().clearSolos()) }
            Box(
                Modifier
                    .size(32.dp)
                    .clip(ControlShape)
                    .background(Am.Button)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Text("×", color = Am.OnDark, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }

        Row(
            Modifier.fillMaxWidth().height(256.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (state.tracks.isEmpty()) {
                Box(
                    Modifier.weight(1f).fillMaxHeight().clip(StripShape).background(Am.Field),
                    contentAlignment = Alignment.Center,
                ) {
                    Text("No audio tracks in scene", color = Am.OnDarkDim, fontSize = 13.sp)
                }
            } else {
                Row(
                    Modifier.weight(1f).fillMaxHeight().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    for (track in state.tracks) {
                        val audible = state.isAudible(track)
                        MixerChannelStrip(
                            track = track,
                            audible = audible,
                            onVolumeChange = { v -> onStateChange(state.withVolume(track.id, v)) },
                            onPanChange = { p -> onStateChange(state.withPan(track.id, p)) },
                            onToggleMute = { onStateChange(state.withMuted(track.id, !track.muted)) },
                            onToggleSolo = { onStateChange(state.withSolo(track.id, !track.solo)) },
                        )
                    }
                }
            }

            Box(Modifier.width(1.dp).fillMaxHeight().background(Am.Line))

            MasterChannelStrip(
                state = state,
                onVolumeChange = { v -> onStateChange(state.withMasterVolume(v)) },
                onToggleMute = { onStateChange(state.withMasterMuted(!state.masterMuted)) },
            )
        }
    }
}

@Composable
private fun MixerChannelStrip(
    track: MixerTrack,
    audible: Boolean,
    onVolumeChange: (Float) -> Unit,
    onPanChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
    onToggleSolo: () -> Unit,
) {
    Column(
        Modifier
            .width(78.dp)
            .fillMaxHeight()
            .clip(StripShape)
            .background(Am.Field)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = track.name.ifBlank { "Track ${track.id}" },
            color = if (audible) Am.OnDark else Am.OnDarkDim,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(4.dp))
        PanControl(pan = track.pan, onPanChange = onPanChange)
        Spacer(Modifier.height(6.dp))
        VerticalFaderWithMeter(
            volume = track.volume,
            peakLeft = track.currentPeak,
            peakRight = track.currentPeak,
            peakHold = track.peakHold,
            dualMeter = false,
            modifier = Modifier.weight(1f).fillMaxWidth().alpha(if (audible) 1f else 0.45f),
            onVolumeChange = onVolumeChange,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = AudioMixer.formatDb(track.volume),
            color = Am.OnDarkDim,
            fontSize = 10.sp,
            maxLines = 1,
        )
        Spacer(Modifier.height(6.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ToggleBadge("M", track.muted, Am.Warning, Modifier.weight(1f), onToggleMute)
            ToggleBadge("S", track.solo, Am.Gold, Modifier.weight(1f), onToggleSolo)
        }
    }
}

@Composable
private fun MasterChannelStrip(
    state: MixerState,
    onVolumeChange: (Float) -> Unit,
    onToggleMute: () -> Unit,
) {
    Column(
        Modifier
            .width(96.dp)
            .fillMaxHeight()
            .clip(StripShape)
            .background(Am.FieldHi)
            .padding(6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = "Master",
            color = Am.OnDark,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
        Spacer(Modifier.height(4.dp))
        val lufsText = state.masterLufs?.let { String.format(Locale.US, "%.1f LUFS", it) } ?: "-- LUFS"
        Text(
            text = lufsText,
            color = Am.AccentLit,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
        )
        Spacer(Modifier.height(6.dp))
        VerticalFaderWithMeter(
            volume = state.masterVolume,
            peakLeft = state.masterPeakLeft,
            peakRight = state.masterPeakRight,
            peakHold = state.masterPeakHold,
            dualMeter = true,
            modifier = Modifier.weight(1f).fillMaxWidth().alpha(if (state.masterMuted) 0.45f else 1f),
            onVolumeChange = onVolumeChange,
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = "${AudioMixer.formatDb(state.masterVolume)} / pk ${AudioMixer.formatDb(state.masterPeakHold)}",
            color = Am.OnDarkDim,
            fontSize = 9.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.height(6.dp))
        ToggleBadge("M", state.masterMuted, Am.Warning, Modifier.fillMaxWidth(), onToggleMute)
    }
}

@Composable
private fun PanControl(pan: Float, onPanChange: (Float) -> Unit) {
    val latestChange by rememberUpdatedState(onPanChange)
    val well = Am.Well
    val accent = Am.Accent
    val onDark = Am.OnDark
    val label = when {
        pan <= -0.05f -> String.format(Locale.US, "L%.0f", -pan * 100f)
        pan >= 0.05f -> String.format(Locale.US, "R%.0f", pan * 100f)
        else -> "C"
    }
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Canvas(
            Modifier
                .fillMaxWidth()
                .height(16.dp)
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val w = size.width.toFloat().coerceAtLeast(1f)
                        fun setAt(x: Float) = latestChange(((x / w) * 2f - 1f).coerceIn(-1f, 1f))
                        setAt(down.position.x)
                        do {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (change.pressed) {
                                change.consume()
                                setAt(change.position.x)
                            }
                        } while (event.changes.any { it.pressed })
                    }
                },
        ) {
            val y = size.height * 0.5f
            val center = size.width * 0.5f
            val knobX = (pan.coerceIn(-1f, 1f) + 1f) * 0.5f * size.width
            drawLine(well, Offset(4f, y), Offset(size.width - 4f, y), strokeWidth = 3.dp.toPx())
            drawLine(accent, Offset(center, y), Offset(knobX, y), strokeWidth = 3.dp.toPx())
            drawCircle(onDark, radius = 5.dp.toPx(), center = Offset(knobX.coerceIn(5.dp.toPx(), size.width - 5.dp.toPx()), y))
        }
        Text(
            text = label,
            color = Am.OnDarkDim,
            fontSize = 9.sp,
            modifier = Modifier.clickable { onPanChange(0f) },
        )
    }
}

@Composable
private fun VerticalFaderWithMeter(
    volume: Float,
    peakLeft: Float,
    peakRight: Float,
    peakHold: Float,
    dualMeter: Boolean,
    modifier: Modifier,
    onVolumeChange: (Float) -> Unit,
) {
    val latestChange by rememberUpdatedState(onVolumeChange)
    val well = Am.Well
    val line = Am.Line
    val accent = Am.Accent
    val accentLit = Am.AccentLit
    val warn = Am.Warning
    val onDark = Am.OnDark

    Canvas(
        modifier.pointerInput(Unit) {
            awaitEachGesture {
                val down = awaitFirstDown()
                down.consume()
                val h = size.height.toFloat().coerceAtLeast(1f)
                fun setAt(y: Float) {
                    val norm = (1f - y / h).coerceIn(0f, 1f)
                    latestChange((norm * norm * MAX_GAIN).coerceIn(0f, MAX_GAIN))
                }
                setAt(down.position.y)
                do {
                    val event = awaitPointerEvent()
                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                    if (change.pressed) {
                        change.consume()
                        setAt(change.position.y)
                    }
                } while (event.changes.any { it.pressed })
            }
        },
    ) {
        val h = size.height.coerceAtLeast(1f)
        val w = size.width.coerceAtLeast(1f)
        val trackX = w * 0.34f
        val trackW = 6.dp.toPx()

        drawRoundRect(well, Offset(trackX - trackW * 0.5f, 0f), Size(trackW, h), CornerRadius(3.dp.toPx()))
        val norm = kotlin.math.sqrt((volume.coerceIn(0f, MAX_GAIN) / MAX_GAIN)).coerceIn(0f, 1f)
        val unityNorm = kotlin.math.sqrt(1f / MAX_GAIN)
        val unityY = h * (1f - unityNorm)
        drawLine(line, Offset(trackX - 10.dp.toPx(), unityY), Offset(trackX + 10.dp.toPx(), unityY), strokeWidth = 1.dp.toPx())

        val knobY = (h * (1f - norm)).coerceIn(6.dp.toPx(), h - 6.dp.toPx())
        drawRoundRect(accent, Offset(trackX - trackW * 0.5f, knobY), Size(trackW, (h - knobY).coerceAtLeast(0f)), CornerRadius(3.dp.toPx()))
        drawRoundRect(onDark, Offset(trackX - 12.dp.toPx(), knobY - 5.dp.toPx()), Size(24.dp.toPx(), 10.dp.toPx()), CornerRadius(3.dp.toPx()))

        fun drawMeter(x: Float, barW: Float, level: Float) {
            val clamped = level.coerceIn(0f, 1.25f) / 1.25f
            val fillH = clamped * h
            drawRoundRect(well, Offset(x, 0f), Size(barW, h), CornerRadius(2.dp.toPx()))
            if (fillH > 0f) {
                val color = if (level > 1f) warn else accentLit
                drawRoundRect(color, Offset(x, h - fillH), Size(barW, fillH), CornerRadius(2.dp.toPx()))
            }
            val holdNorm = (peakHold.coerceIn(0f, 1.25f) / 1.25f)
            if (holdNorm > 0f) {
                val hy = h * (1f - holdNorm)
                drawLine(if (peakHold > 1f) warn else onDark, Offset(x, hy), Offset(x + barW, hy), strokeWidth = 2.dp.toPx())
            }
        }

        if (dualMeter) {
            val barW = 7.dp.toPx()
            drawMeter(w * 0.68f, barW, peakLeft)
            drawMeter(w * 0.68f + barW + 3.dp.toPx(), barW, peakRight)
        } else {
            drawMeter(w * 0.72f, 8.dp.toPx(), peakLeft)
        }
    }
}

@Composable
private fun ToggleBadge(
    label: String,
    active: Boolean,
    activeColor: androidx.compose.ui.graphics.Color,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .height(26.dp)
            .clip(ControlShape)
            .background(if (active) activeColor else Am.Button)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (active) Am.OnAccent else Am.OnDark,
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
        )
    }
}

@Composable
private fun ChipAction(label: String, onClick: () -> Unit) {
    Box(
        Modifier
            .height(30.dp)
            .clip(ControlShape)
            .background(Am.Button)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, color = Am.OnDark, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1)
    }
}
