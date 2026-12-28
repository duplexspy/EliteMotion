package app.absentmotion.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.library.RelinkMatch
import app.absentmotion.library.SmartRelink
import app.absentmotion.library.SmartRelinkReport
import app.absentmotion.ui.AppDialog
import app.absentmotion.ui.home.DialogPill
import app.absentmotion.ui.theme.Am

@Composable
fun SmartRelinkDialog(
    report: SmartRelinkReport,
    folderLabel: String?,
    onPickFolder: () -> Unit,
    onApply: (Set<String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val selection = remember(report) {
        mutableStateMapOf<String, Boolean>().apply {
            report.matches.forEach { put(it.media.uri, !it.ambiguous) }
        }
    }
    val chosenUris = selection.filterValues { it }.keys

    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Smart Relink", color = Am.OnDark) },
        text = {
            Column(
                Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (!folderLabel.isNullOrBlank()) {
                    Text(folderLabel, color = Am.OnDarkDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${report.scannedFiles} scanned · ${report.matches.size} matched · ${report.unmatched.size} missing",
                        color = Am.OnDarkDim,
                        fontSize = 13.sp,
                    )
                    DialogPill("Folder", primary = false, editor = true, onClick = onPickFolder)
                }
                if (report.matches.isEmpty() && report.unmatched.isEmpty()) {
                    Text("No missing media to relink.", color = Am.OnDarkDim, fontSize = 14.sp)
                } else {
                    for (match in report.matches) {
                        val selected = selection[match.media.uri] == true
                        RelinkMatchRow(match, selected) {
                            selection[match.media.uri] = !selected
                        }
                    }
                    if (report.unmatched.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text("Unmatched", color = Am.Warning, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        for (missing in report.unmatched) {
                            val label = SmartRelink.baseName(missing.filename.ifEmpty { missing.title.ifEmpty { missing.uri } })
                            Box(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Am.PanelInset).padding(horizontal = 12.dp, vertical = 8.dp),
                            ) {
                                Text(label, color = Am.OnDarkDim, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            DialogPill("Relink (${chosenUris.size})", enabled = chosenUris.isNotEmpty()) {
                onApply(chosenUris.toSet())
            }
        },
        dismissButton = {
            DialogPill("Cancel", primary = false, editor = true, onClick = onDismiss)
        },
        containerColor = Am.Field,
    )
}

@Composable
private fun RelinkMatchRow(match: RelinkMatch, selected: Boolean, onToggle: () -> Unit) {
    val bg = if (selected) Am.FieldHi else Am.PanelInset
    val badgeColor = when {
        match.ambiguous -> Am.Warning
        match.confidence >= 90 -> Am.Cool
        match.confidence >= 75 -> Am.Accent
        else -> Am.Gold
    }
    val sourceName = SmartRelink.baseName(match.media.filename.ifEmpty { match.media.title.ifEmpty { match.media.uri } })
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(bg).clickable(onClick = onToggle).padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(sourceName, color = Am.OnDark, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(match.candidate.name, color = Am.OnDarkDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (match.ambiguous) "${match.tier.label} · ambiguous" else match.tier.label,
                color = if (match.ambiguous) Am.Warning else Am.OnDarkDim,
                fontSize = 11.sp,
            )
        }
        Spacer(Modifier.width(8.dp))
        Box(
            Modifier.clip(RoundedCornerShape(8.dp)).background(badgeColor.copy(alpha = 0.2f)).padding(horizontal = 8.dp, vertical = 4.dp),
        ) {
            Text("${match.confidence}%", color = badgeColor, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
