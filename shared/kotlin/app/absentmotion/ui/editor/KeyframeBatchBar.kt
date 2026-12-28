package app.absentmotion.ui.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.ui.theme.Am

private val BatchBarShape = RoundedCornerShape(10.dp)
private val BatchChipShape = RoundedCornerShape(6.dp)

@Composable
internal fun KeyframeBatchBar(
    selectedCount: Int,
    canPaste: Boolean,
    onSelectAll: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onReverse: () -> Unit,
    onScale: (Float) -> Unit,
    onDelete: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val hasSelection = selectedCount > 0
    Row(
        modifier
            .fillMaxWidth()
            .clip(BatchBarShape)
            .background(Am.Panel)
            .border(1.dp, Am.Line, BatchBarShape)
            .padding(horizontal = 8.dp, vertical = 6.dp)
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .height(28.dp)
                .clip(BatchChipShape)
                .background(if (hasSelection) Am.Accent.copy(alpha = 0.2f) else Am.Field)
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                "$selectedCount kf",
                color = if (hasSelection) Am.Accent else Am.OnDarkDim,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
            )
        }
        BatchChip("All", enabled = true, onClick = onSelectAll)
        BatchChip("Copy", enabled = hasSelection, onClick = onCopy)
        BatchChip("Paste", enabled = canPaste, onClick = onPaste)
        BatchChip("Reverse", enabled = hasSelection, onClick = onReverse)
        BatchChip("0.5x", enabled = hasSelection) { onScale(0.5f) }
        BatchChip("2x", enabled = hasSelection) { onScale(2f) }
        BatchChip("Delete", enabled = hasSelection, destructive = true, onClick = onDelete)
        BatchChip("Clear", enabled = hasSelection, onClick = onClear)
    }
}

@Composable
private fun BatchChip(
    label: String,
    enabled: Boolean,
    destructive: Boolean = false,
    onClick: () -> Unit,
) {
    val bg = when {
        !enabled -> Am.Field
        destructive -> Am.Warning.copy(alpha = 0.18f)
        else -> Am.FieldHi
    }
    val fg = when {
        !enabled -> Am.OnDarkDim
        destructive -> Am.Warning
        else -> Am.OnDark
    }
    Box(
        Modifier
            .height(28.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(BatchChipShape)
            .background(bg)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = fg,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}
