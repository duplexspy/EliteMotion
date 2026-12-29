package app.absentmotion.ui.vfx

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.ui.theme.Am
import kotlin.math.abs

@Composable
fun VfxTimelineBar(
    state: VfxEditorState,
    modifier: Modifier = Modifier,
) {
    val span = (state.endMs - state.startMs).coerceAtLeast(1L)
    val progress = ((state.currentMs - state.startMs).toFloat() / span.toFloat()).coerceIn(0f, 1f)
    val keyAtNow = state.keyframeTimesMs.any { abs(it - state.currentMs) < 60L }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Am.TimelineBg)
            .border(1.dp, Am.Line)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Am.Button)
                    .clickable { state.resetSimulation() },
                contentAlignment = Alignment.Center,
            ) {
                VfxResetGlyph(Am.OnDark, Modifier.size(12.dp))
            }

            Box(
                modifier = Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Am.Accent)
                    .clickable { state.togglePlay() },
                contentAlignment = Alignment.Center,
            ) {
                if (state.playing) {
                    VfxPauseGlyph(Am.OnAccent, Modifier.size(11.dp))
                } else {
                    VfxPlayGlyph(Am.OnAccent, Modifier.size(11.dp))
                }
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (state.looping) Am.AccentDeep else Am.Field)
                    .border(1.dp, if (state.looping) Am.Accent else Am.Line, RoundedCornerShape(6.dp))
                    .clickable { state.looping = !state.looping }
                    .padding(horizontal = 7.dp, vertical = 5.dp),
            ) {
                Text(
                    text = "Loop",
                    color = if (state.looping) Am.AccentGlow else Am.OnDarkDim,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
            }

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (keyAtNow) Am.AccentDeep else Am.Field)
                    .border(1.dp, if (keyAtNow) Am.Gold else Am.Line, RoundedCornerShape(6.dp))
                    .clickable { state.toggleKeyframeAtCurrent() }
                    .padding(horizontal = 7.dp, vertical = 5.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    VfxDiamondGlyph(
                        color = if (keyAtNow) Am.Gold else Am.Caption,
                        modifier = Modifier.size(9.dp),
                    )
                    Text(
                        text = "${state.keyframeTimesMs.size}",
                        color = if (keyAtNow) Am.Gold else Am.OnDarkDim,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
            }

            Spacer(Modifier.weight(1f))

            Text(
                text = "${formatTimecode(state.currentMs)} / ${formatTimecode(state.endMs)}",
                color = Am.OnDark,
                fontSize = 10.sp,
                fontWeight = FontWeight.Medium,
            )

            Spacer(Modifier.width(4.dp))

            VfxCacheBadge(state.cacheStatus, state.bakeProgress)

            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .background(if (state.baked) Am.CoolDeep else Am.FieldHi)
                    .border(1.dp, if (state.baked) Am.Cool else Am.Line, RoundedCornerShape(6.dp))
                    .clickable {
                        if (state.baked) state.clearCache() else state.triggerBake()
                    }
                    .padding(horizontal = 9.dp, vertical = 5.dp),
            ) {
                Text(
                    text = when {
                        state.cacheStatus == VfxCacheStatus.BAKING -> "Baking…"
                        state.baked -> "Clear Cache"
                        else -> "Bake"
                    },
                    color = if (state.baked) Am.Cool else Am.OnDark,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }

        VfxScrubberTrack(
            progress = progress,
            baked = state.baked,
            bakeProgress = state.bakeProgress,
            startMs = state.startMs,
            endMs = state.endMs,
            keyframeTimesMs = state.keyframeTimesMs,
            onSeekFraction = { frac ->
                state.seekTo(state.startMs + (frac * span).toLong())
            },
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Start ${formatTimecode(state.startMs)}",
                color = Am.Faint,
                fontSize = 9.sp,
            )
            Text(
                text = "Sim Range ${formatFixed(span / 1000f, 1)}s",
                color = Am.Caption,
                fontSize = 9.sp,
            )
            Text(
                text = "End ${formatTimecode(state.endMs)}",
                color = Am.Faint,
                fontSize = 9.sp,
            )
        }
    }
}

@Composable
private fun VfxScrubberTrack(
    progress: Float,
    baked: Boolean,
    bakeProgress: Float,
    startMs: Long,
    endMs: Long,
    keyframeTimesMs: List<Long>,
    onSeekFraction: (Float) -> Unit,
) {
    var widthPx by remember { mutableIntStateOf(1) }
    val span = (endMs - startMs).coerceAtLeast(1L).toFloat()
    val well = Am.Well
    val cachedColor = Am.LayerBar.copy(alpha = 0.45f)
    val accent = Am.Accent
    val tickColor = Am.Line
    val diamondColor = Am.KeyDiamond
    val playheadColor = Am.OnDark

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(28.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(Am.Deepest)
            .border(1.dp, Am.Line, RoundedCornerShape(6.dp))
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(startMs, endMs) {
                detectTapGestures { offset ->
                    onSeekFraction((offset.x / widthPx.toFloat()).coerceIn(0f, 1f))
                }
            }
            .pointerInput(startMs, endMs) {
                detectHorizontalDragGestures { change, _ ->
                    change.consume()
                    onSeekFraction((change.position.x / widthPx.toFloat()).coerceIn(0f, 1f))
                }
            },
    ) {
        Canvas(modifier = Modifier.fillMaxWidth().fillMaxHeight()) {
            val w = size.width
            val h = size.height
            val trackTop = h * 0.46f
            val trackH = 5.dp.toPx()

            drawRoundRect(
                color = well,
                topLeft = Offset(0f, trackTop),
                size = Size(w, trackH),
                cornerRadius = CornerRadius(2.5f.dp.toPx()),
            )

            val tickCount = 20
            for (i in 1 until tickCount) {
                val tx = w * (i / tickCount.toFloat())
                val tall = i % 5 == 0
                drawLine(
                    color = tickColor,
                    start = Offset(tx, if (tall) 2.dp.toPx() else 5.dp.toPx()),
                    end = Offset(tx, if (tall) 10.dp.toPx() else 9.dp.toPx()),
                    strokeWidth = 1f,
                )
            }

            val cacheFrac = when {
                baked -> 1f
                bakeProgress > 0f -> bakeProgress.coerceIn(0f, 1f)
                else -> 0f
            }
            if (cacheFrac > 0f) {
                drawRoundRect(
                    color = cachedColor,
                    topLeft = Offset(0f, trackTop),
                    size = Size(w * cacheFrac, trackH),
                    cornerRadius = CornerRadius(2.5f.dp.toPx()),
                )
            }

            drawRoundRect(
                color = accent,
                topLeft = Offset(0f, trackTop),
                size = Size(w * progress.coerceIn(0f, 1f), trackH),
                cornerRadius = CornerRadius(2.5f.dp.toPx()),
            )

            keyframeTimesMs.forEach { kf ->
                val f = ((kf - startMs).toFloat() / span).coerceIn(0f, 1f)
                val kx = w * f
                val ky = trackTop + trackH * 0.5f
                val r = 4.5f.dp.toPx()
                val p = Path().apply {
                    moveTo(kx, ky - r)
                    lineTo(kx + r, ky)
                    lineTo(kx, ky + r)
                    lineTo(kx - r, ky)
                    close()
                }
                drawPath(p, color = diamondColor)
            }

            val px = (w * progress.coerceIn(0f, 1f)).coerceIn(3f, w - 3f)
            drawLine(
                color = playheadColor,
                start = Offset(px, 0f),
                end = Offset(px, h),
                strokeWidth = 2.dp.toPx(),
            )
            drawCircle(
                color = accent,
                radius = 4.5f.dp.toPx(),
                center = Offset(px, h * 0.22f),
            )
        }
    }
}

@Composable
private fun VfxCacheBadge(
    status: VfxCacheStatus,
    progress: Float,
) {
    val dotColor = when (status) {
        VfxCacheStatus.BAKED -> Am.LayerBar
        VfxCacheStatus.BAKING -> Am.Gold
        VfxCacheStatus.PARTIAL -> Am.Cool
        VfxCacheStatus.LIVE -> Am.Accent
        VfxCacheStatus.EMPTY -> Am.Inactive
    }
    val text = if (status == VfxCacheStatus.BAKING) {
        "${(progress * 100).toInt()}%"
    } else {
        status.label
    }
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(5.dp))
            .background(Am.Well)
            .border(1.dp, Am.Line, RoundedCornerShape(5.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(5.dp)
                .clip(CircleShape)
                .background(dotColor),
        )
        Text(
            text = text,
            color = Am.Caption,
            fontSize = 9.sp,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
private fun VfxDiamondGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val p = Path().apply {
            moveTo(w * 0.5f, 0f)
            lineTo(w, h * 0.5f)
            lineTo(w * 0.5f, h)
            lineTo(0f, h * 0.5f)
            close()
        }
        drawPath(p, color = color)
    }
}
