package app.absentmotion.ui.vfx

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.ui.theme.Am

private enum class VfxMobilePane(val label: String) {
    PRESETS("Presets"),
    INSPECTOR("Inspector"),
}

@Composable
fun VfxEditorScreen(
    state: VfxEditorState = remember { VfxEditorState() },
    modifier: Modifier = Modifier,
) {
    var mobilePane by remember { mutableStateOf(VfxMobilePane.PRESETS) }

    LaunchedEffect(state, state.playing, state.standalonePreview) {
        if (!state.standalonePreview || !state.playing) return@LaunchedEffect
        var lastNanos = 0L
        while (state.standalonePreview && state.playing) {
            withFrameNanos { now ->
                if (lastNanos == 0L) {
                    lastNanos = now
                } else {
                    val dtMs = ((now - lastNanos) / 1_000_000L).coerceIn(1L, 100L)
                    lastNanos = now
                    val span = (state.endMs - state.startMs).coerceAtLeast(1L)
                    val next = state.currentMs + dtMs
                    state.currentMs = if (next > state.endMs) {
                        if (state.looping) {
                            state.startMs + ((next - state.startMs) % span)
                        } else {
                            state.playing = false
                            state.endMs
                        }
                    } else {
                        next
                    }
                    state.fps = (1000f / dtMs.toFloat()).coerceIn(1f, 120f)
                    state.generatePreviewParticles()
                }
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(Am.Deepest)
            .systemBarsPadding(),
    ) {
        VfxEditorHeader(state = state)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
        ) {
            val isWide = maxWidth >= 760.dp
            if (isWide) {
                Row(modifier = Modifier.fillMaxSize()) {
                    VfxSimulationBrowser(
                        state = state,
                        compact = false,
                        modifier = Modifier
                            .width(248.dp)
                            .fillMaxHeight()
                            .border(1.dp, Am.Line),
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .background(Am.Deepest),
                    ) {
                        VfxViewport3D(
                            state = state,
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .padding(8.dp),
                        )
                        VfxTimelineBar(state = state)
                    }
                    VfxPropertiesPanel(
                        state = state,
                        modifier = Modifier
                            .width(296.dp)
                            .fillMaxHeight()
                            .border(1.dp, Am.Line),
                    )
                }
            } else {
                Column(modifier = Modifier.fillMaxSize()) {
                    VfxViewport3D(
                        state = state,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                    VfxTimelineBar(state = state)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Am.TopBar)
                            .border(1.dp, Am.Line)
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        VfxMobilePane.entries.forEach { pane ->
                            val selected = pane == mobilePane
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(7.dp))
                                    .background(if (selected) Am.AccentDeep else Am.Field)
                                    .border(1.dp, if (selected) Am.Accent else Am.Line, RoundedCornerShape(7.dp))
                                    .clickable { mobilePane = pane }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = pane.label,
                                    color = if (selected) Am.AccentGlow else Am.OnDarkDim,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(250.dp),
                    ) {
                        when (mobilePane) {
                            VfxMobilePane.PRESETS -> VfxSimulationBrowser(
                                state = state,
                                compact = false,
                                modifier = Modifier.fillMaxSize(),
                            )
                            VfxMobilePane.INSPECTOR -> VfxPropertiesPanel(
                                state = state,
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VfxEditorHeader(state: VfxEditorState) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .background(Am.TopBar)
            .border(1.dp, Am.Line)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Box(
            modifier = Modifier
                .size(30.dp)
                .clip(RoundedCornerShape(7.dp))
                .background(Am.Button)
                .border(1.dp, Am.Line, RoundedCornerShape(7.dp))
                .clickable { state.close() },
            contentAlignment = Alignment.Center,
        ) {
            VfxBackGlyph(Am.OnDark, Modifier.size(14.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = "3D VFX Studio",
                    color = Am.OnDark,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Am.Field)
                        .padding(horizontal = 5.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = state.selectedPreset.name,
                        color = Am.AccentLit,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            Text(
                text = "${state.activeCategory.label} · ${state.qualityProfile.label} (${formatFixed(state.memoryUsedMb, 1)}/${formatFixed(state.memoryBudgetMb, 0)} MB)",
                color = Am.OnDarkDim,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(7.dp))
                .background(Am.Field)
                .border(1.dp, Am.Line, RoundedCornerShape(7.dp))
                .clickable { state.activePropertyTab = VfxPropertyTab.QUALITY }
                .padding(horizontal = 8.dp, vertical = 6.dp),
        ) {
            Text(
                text = state.actualQualityLabel,
                color = Am.Caption,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }

        Spacer(Modifier.width(2.dp))

        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .background(Am.Accent)
                .clickable { state.saveToProject() }
                .padding(horizontal = 12.dp, vertical = 7.dp),
        ) {
            Text(
                text = "Save to Project",
                color = Am.OnAccent,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun VfxBackGlyph(
    color: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val sw = 1.8f.dp.toPx()
        drawLine(color, Offset(w * 0.65f, h * 0.2f), Offset(w * 0.3f, h * 0.5f), strokeWidth = sw, cap = StrokeCap.Round)
        drawLine(color, Offset(w * 0.3f, h * 0.5f), Offset(w * 0.65f, h * 0.8f), strokeWidth = sw, cap = StrokeCap.Round)
    }
}
