package app.absentmotion.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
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
import app.absentmotion.fonts.MissingFontItem
import app.absentmotion.fonts.MissingFontsReport
import app.absentmotion.ui.AppDialog
import app.absentmotion.ui.home.DialogPill
import app.absentmotion.ui.theme.Am

@Composable
fun MissingFontsDialog(
    report: MissingFontsReport,
    onSearchUrl: (String) -> Unit,
    onReplaceAll: (Map<String, String>) -> Unit,
    onDismiss: () -> Unit,
) {
    val replacements = remember(report) { mutableStateMapOf<String, String>() }

    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Missing Fonts", color = Am.OnDark) },
        text = {
            Column(
                Modifier.heightIn(max = 440.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    if (report.isEmpty) "All fonts in this project are available."
                    else "${report.items.size} missing font(s) across ${report.totalUsages} layer(s).",
                    color = Am.OnDarkDim,
                    fontSize = 13.sp,
                )
                for (item in report.items) {
                    MissingFontCard(
                        item = item,
                        selectedReplacement = replacements[item.rawFont],
                        onSearchUrl = onSearchUrl,
                        onSelectReplacement = { target ->
                            if (replacements[item.rawFont] == target) replacements.remove(item.rawFont)
                            else replacements[item.rawFont] = target
                        },
                    )
                }
            }
        },
        confirmButton = {
            DialogPill("Replace (${replacements.size})", enabled = replacements.isNotEmpty()) {
                onReplaceAll(replacements.toMap())
            }
        },
        dismissButton = {
            DialogPill("Close", primary = false, editor = true, onClick = onDismiss)
        },
        containerColor = Am.Field,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun MissingFontCard(
    item: MissingFontItem,
    selectedReplacement: String?,
    onSearchUrl: (String) -> Unit,
    onSelectReplacement: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Am.PanelInset).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(item.family, color = Am.OnDark, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val style = buildString {
                    append(item.weight)
                    if (item.italic) append(" Italic")
                }
                Text(style, color = Am.OnDarkDim, fontSize = 12.sp)
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.clip(RoundedCornerShape(8.dp)).background(Am.Warning.copy(alpha = 0.2f)).padding(horizontal = 8.dp, vertical = 4.dp),
            ) {
                Text("${item.usageCount}x", color = Am.Warning, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            ActionChip("DaFont") { onSearchUrl(item.daFontUrl) }
            ActionChip("Google Fonts") { onSearchUrl(item.googleFontsUrl) }
            ActionChip("OpenFonts") { onSearchUrl(item.openFontsUrl) }
        }
        if (item.suggestions.isNotEmpty()) {
            Text("Local replacements", color = Am.OnDarkDim, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (alias in item.suggestions) {
                    val chosen = selectedReplacement == alias.targetXml
                    Box(
                        Modifier.clip(RoundedCornerShape(8.dp))
                            .background(if (chosen) Am.Accent else Am.FieldHi)
                            .clickable { onSelectReplacement(alias.targetXml) }
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Text(
                            alias.family,
                            color = if (chosen) Am.OnAccent else Am.OnDark,
                            fontSize = 12.sp,
                            fontWeight = if (chosen) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ActionChip(label: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(8.dp)).background(Am.Button).clickable(onClick = onClick).padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(label, color = Am.OnDark, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}
