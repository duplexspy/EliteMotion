package app.absentmotion.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.ai.SubtitleFormat
import app.absentmotion.ai.formatSubtitles
import app.absentmotion.editor.TranscriptEdit
import app.absentmotion.editor.TranscriptPlan
import app.absentmotion.editor.TranscriptWord
import app.absentmotion.ui.theme.Am
import java.util.Locale

private val WordShape = RoundedCornerShape(6.dp)
private val ButtonShape = RoundedCornerShape(6.dp)

@Composable
fun TranscriptSheet(
    words: List<TranscriptWord>,
    totalDurationMs: Int,
    onToggleWord: (Int) -> Unit,
    onRestoreAll: () -> Unit,
    onApplyCuts: (TranscriptPlan) -> Unit,
    onExport: (SubtitleFormat, String) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val plan = remember(words, totalDurationMs) { TranscriptEdit.planCuts(words, totalDurationMs) }
    val deletedCount = remember(words) { words.count { it.deleted } }

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
            .background(Am.Panel)
            .padding(14.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Transcript",
                color = Am.OnDark,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            if (deletedCount > 0) {
                Box(
                    Modifier
                        .clip(ButtonShape)
                        .background(Am.Warning.copy(alpha = 0.22f))
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                ) {
                    Text("$deletedCount cut", color = Am.Warning, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                }
                Box(
                    Modifier
                        .clip(ButtonShape)
                        .background(Am.Button)
                        .clickable(onClick = onRestoreAll)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text("Restore", color = Am.OnDark, fontSize = 12.sp)
                }
            }
            Box(
                Modifier
                    .size(32.dp)
                    .clip(ButtonShape)
                    .background(Am.Button)
                    .clickable(onClick = onClose),
                contentAlignment = Alignment.Center,
            ) {
                Text("×", color = Am.OnDark, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            text = formatSummary(plan),
            color = Am.OnDarkDim,
            fontSize = 12.sp,
        )
        Spacer(Modifier.height(10.dp))

        Box(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 120.dp, max = 280.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Am.Well)
                .padding(10.dp),
        ) {
            if (words.isEmpty()) {
                Text(
                    text = "No transcript words available.",
                    color = Am.OnDarkDim,
                    fontSize = 13.sp,
                )
            } else {
                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                    FlowRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        for (word in words) {
                            Box(
                                Modifier
                                    .clip(WordShape)
                                    .background(if (word.deleted) Am.Warning.copy(alpha = 0.2f) else Am.Field)
                                    .alpha(if (word.deleted) 0.55f else 1f)
                                    .clickable { onToggleWord(word.id) }
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                            ) {
                                Text(
                                    text = word.text,
                                    color = if (word.deleted) Am.Warning else Am.OnDark,
                                    fontSize = 13.sp,
                                    textDecoration = if (word.deleted) TextDecoration.LineThrough else TextDecoration.None,
                                )
                            }
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SheetButton("Export SRT", Modifier.weight(1f), enabled = words.any { !it.deleted }) {
                val cues = TranscriptEdit.toChunks(plan.remainingWords)
                onExport(SubtitleFormat.Srt, formatSubtitles(cues, SubtitleFormat.Srt))
            }
            SheetButton("Export VTT", Modifier.weight(1f), enabled = words.any { !it.deleted }) {
                val cues = TranscriptEdit.toChunks(plan.remainingWords)
                onExport(SubtitleFormat.Vtt, formatSubtitles(cues, SubtitleFormat.Vtt))
            }
            SheetButton("Apply Cuts", Modifier.weight(1f), primary = true, enabled = deletedCount > 0) {
                onApplyCuts(plan)
            }
        }
    }
}

@Composable
private fun SheetButton(
    label: String,
    modifier: Modifier,
    primary: Boolean = false,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .height(38.dp)
            .alpha(if (enabled) 1f else 0.4f)
            .clip(ButtonShape)
            .background(if (primary) Am.Accent else Am.Button)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = label,
            color = if (primary) Am.OnAccent else Am.OnDark,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
        )
    }
}

private fun formatSummary(plan: TranscriptPlan): String {
    val orig = formatSeconds(plan.totalOriginalMs)
    val next = formatSeconds(plan.totalOutputMs)
    return if (plan.removedMs > 0) {
        "$orig -> $next (-${formatSeconds(plan.removedMs)})"
    } else {
        "Duration: $orig · Tap words to cut"
    }
}

private fun formatSeconds(ms: Int): String = String.format(Locale.US, "%.1fs", ms.coerceAtLeast(0) / 1000.0)
