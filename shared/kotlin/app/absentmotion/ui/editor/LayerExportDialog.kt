package app.absentmotion.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.export.LayerExportMode
import app.absentmotion.ui.AppDialog
import app.absentmotion.ui.home.DialogPill
import app.absentmotion.ui.theme.Am

@Composable
fun LayerExportDialog(
    layerName: String,
    frameIndex: Int,
    hasVideoOption: Boolean = true,
    initialMode: LayerExportMode = LayerExportMode.SingleLayerPng,
    initialTransparent: Boolean = true,
    initialPreserveEffects: Boolean = true,
    initialCropToBounds: Boolean = false,
    fileNamePreview: (LayerExportMode, Boolean) -> String,
    onExport: (mode: LayerExportMode, transparent: Boolean, preserveEffects: Boolean, cropToBounds: Boolean) -> Unit,
    onDismiss: () -> Unit,
) {
    val modes = remember(hasVideoOption) {
        if (hasVideoOption) LayerExportMode.entries else listOf(LayerExportMode.FreezeFramePng, LayerExportMode.SingleLayerPng)
    }
    var mode by remember(initialMode, modes) { mutableStateOf(if (initialMode in modes) initialMode else modes.first()) }
    var transparent by remember(initialTransparent) { mutableStateOf(initialTransparent) }
    var preserveEffects by remember(initialPreserveEffects) { mutableStateOf(initialPreserveEffects) }
    var cropToBounds by remember(initialCropToBounds) { mutableStateOf(initialCropToBounds) }
    val previewName = fileNamePreview(mode, transparent)

    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export Frame / Layer", color = Am.OnDark) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("$layerName · Frame $frameIndex", color = Am.OnDarkDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (entry in modes) {
                        val selected = entry == mode
                        Box(
                            Modifier.weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (selected) Am.Accent else Am.Button)
                                .clickable { mode = entry }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                when (entry) {
                                    LayerExportMode.FreezeFramePng -> "Frame"
                                    LayerExportMode.SingleLayerPng -> "Layer PNG"
                                    LayerExportMode.SingleLayerVideo -> "Layer Video"
                                },
                                color = if (selected) Am.OnAccent else Am.OnDark,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                            )
                        }
                    }
                }

                ToggleRow("Transparent background", transparent) { transparent = it }
                if (mode != LayerExportMode.FreezeFramePng) {
                    ToggleRow("Preserve effects", preserveEffects) { preserveEffects = it }
                    ToggleRow("Crop to layer bounds", cropToBounds) { cropToBounds = it }
                }

                Column(
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Am.PanelInset).padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text("Output file", color = Am.OnDarkDim, fontSize = 11.sp)
                    Text(previewName, color = Am.OnDark, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
        },
        confirmButton = {
            DialogPill("Export") {
                onExport(mode, transparent, preserveEffects, cropToBounds)
            }
        },
        dismissButton = {
            DialogPill("Cancel", primary = false, editor = true, onClick = onDismiss)
        },
        containerColor = Am.Field,
    )
}

@Composable
private fun ToggleRow(label: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Am.PanelInset).clickable { onCheckedChange(!checked) }.padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, color = Am.OnDark, fontSize = 13.sp, modifier = Modifier.weight(1f))
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Am.OnAccent,
                checkedTrackColor = Am.Accent,
                uncheckedThumbColor = Am.Thumb,
                uncheckedTrackColor = Am.SwitchOff,
            ),
        )
    }
}
