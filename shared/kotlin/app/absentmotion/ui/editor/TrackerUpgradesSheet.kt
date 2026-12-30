package app.absentmotion.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.media.OcclusionGuard
import app.absentmotion.media.TrackBinding
import app.absentmotion.media.TrackSample
import app.absentmotion.media.TrackTargetType
import app.absentmotion.media.TrackerUpgrades
import app.absentmotion.ui.AppDialog
import app.absentmotion.ui.home.DialogPill
import app.absentmotion.ui.theme.Am
import kotlin.math.roundToInt

data class TrackerUpgradeConfig(
    val smoothing: Float,
    val decimateEpsilon: Float,
    val occlusionThreshold: Float,
    val proxyScale: Float,
    val offsetX: Float,
    val offsetY: Float,
    val binding: TrackBinding,
)

@Composable
internal fun TrackerUpgradesSheet(
    sourceLayerId: Long,
    sourceLayerName: String,
    sceneWidth: Int,
    sceneHeight: Int,
    sceneFps: Int,
    targetCandidates: List<Pair<Long, String>>,
    samples: List<TrackSample> = emptyList(),
    onApply: (TrackerUpgradeConfig) -> Unit,
    onDismiss: () -> Unit,
) {
    var smoothing by remember { mutableFloatStateOf(0.35f) }
    var decimateEpsilon by remember { mutableFloatStateOf(1.5f) }
    var occlusionThreshold by remember { mutableFloatStateOf(0.6f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var targetType by remember { mutableStateOf(TrackTargetType.NULL_OBJECT) }
    var selectedTargetId by remember(targetCandidates, sourceLayerId) {
        mutableStateOf(targetCandidates.firstOrNull { it.first != sourceLayerId }?.first ?: sourceLayerId)
    }

    val proxyScale = remember(sceneWidth, sceneHeight) {
        TrackerUpgrades.proxyScaleFactor(sceneWidth, sceneHeight)
    }
    val processedPreview = remember(samples, smoothing, decimateEpsilon, offsetX, offsetY, sceneFps) {
        if (samples.isEmpty()) emptyList()
        else {
            val smoothed = TrackerUpgrades.smoothTrack(samples, smoothing, sceneFps.coerceAtLeast(1).toFloat())
            val decimated = TrackerUpgrades.decimateTrack(smoothed, decimateEpsilon)
            TrackerUpgrades.applyOffset(decimated, offsetX, offsetY)
        }
    }
    val confidenceState = remember(occlusionThreshold, samples) {
        val guard = OcclusionGuard(weakThreshold = occlusionThreshold, lostThreshold = (occlusionThreshold * 0.55f).coerceAtLeast(0.05f))
        val avgConf = if (samples.isEmpty()) 1f else samples.map { it.confidence }.average().toFloat()
        guard.evaluate(avgConf)
    }

    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Tracker Upgrades · $sourceLayerName", color = Am.OnDark, maxLines = 1) },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(8.dp))
                        .background(Am.PanelInset)
                        .padding(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "Proxy scale: ${(proxyScale * 100f).roundToInt()}% (${(sceneWidth * proxyScale).roundToInt()}x${(sceneHeight * proxyScale).roundToInt()})",
                            color = Am.OnDark,
                            fontSize = 12.sp,
                        )
                        val infoText = if (samples.isEmpty()) {
                            "Guard: ${confidenceState.name} · No active track samples"
                        } else {
                            "Guard: ${confidenceState.name} · Samples: ${samples.size} → ${processedPreview.size}"
                        }
                        Text(infoText, color = Am.OnDarkDim, fontSize = 11.sp)
                    }
                }

                Column {
                    Text("Smoothing ${(smoothing * 100f).roundToInt()}%", color = Am.OnDarkDim, fontSize = 12.sp)
                    Slider(value = smoothing, onValueChange = { smoothing = it }, valueRange = 0f..1f)
                }

                Column {
                    Text("Decimate epsilon ${String.format(java.util.Locale.US, "%.1f", decimateEpsilon)} px", color = Am.OnDarkDim, fontSize = 12.sp)
                    Slider(value = decimateEpsilon, onValueChange = { decimateEpsilon = it }, valueRange = 0f..10f)
                }

                Column {
                    Text("Occlusion threshold ${(occlusionThreshold * 100f).roundToInt()}%", color = Am.OnDarkDim, fontSize = 12.sp)
                    Slider(value = occlusionThreshold, onValueChange = { occlusionThreshold = it }, valueRange = 0.1f..0.95f)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Offset X ${offsetX.roundToInt()} px", color = Am.OnDarkDim, fontSize = 12.sp)
                        Slider(value = offsetX, onValueChange = { offsetX = it }, valueRange = -200f..200f)
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Offset Y ${offsetY.roundToInt()} px", color = Am.OnDarkDim, fontSize = 12.sp)
                        Slider(value = offsetY, onValueChange = { offsetY = it }, valueRange = -200f..200f)
                    }
                }

                Text("Track Target", color = Am.OnDark, fontSize = 12.sp)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    TrackTargetType.entries.forEach { entry ->
                        TrackerOptionChip(
                            label = entry.name.replace('_', ' '),
                            selected = targetType == entry,
                            onClick = { targetType = entry },
                        )
                    }
                }

                if (targetCandidates.isNotEmpty()) {
                    Text("Bind to layer", color = Am.OnDark, fontSize = 12.sp)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        targetCandidates.forEach { (id, name) ->
                            TrackerOptionChip(
                                label = name.ifBlank { "Layer $id" },
                                selected = selectedTargetId == id,
                                onClick = { selectedTargetId = id },
                            )
                        }
                    }
                }
            }
        },
        dismissButton = { DialogPill("Cancel", onClick = onDismiss) },
        confirmButton = {
            DialogPill("Apply") {
                val binding = TrackerUpgrades.createBinding(
                    sourceLayerId = sourceLayerId,
                    targetLayerId = selectedTargetId,
                    targetType = targetType,
                    offsetX = offsetX,
                    offsetY = offsetY,
                )
                onApply(
                    TrackerUpgradeConfig(
                        smoothing = smoothing,
                        decimateEpsilon = decimateEpsilon,
                        occlusionThreshold = occlusionThreshold,
                        proxyScale = proxyScale,
                        offsetX = offsetX,
                        offsetY = offsetY,
                        binding = binding,
                    ),
                )
            }
        },
        containerColor = Am.Field,
    )
}

@Composable
private fun TrackerOptionChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) Am.Accent else Am.Button)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Color.Black else Am.OnDark,
            fontSize = 11.sp,
            maxLines = 1,
        )
    }
}
