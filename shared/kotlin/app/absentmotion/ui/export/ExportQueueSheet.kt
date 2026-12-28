package app.absentmotion.ui.export

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.export.ExportJob
import app.absentmotion.export.ExportJobStatus
import app.absentmotion.export.ExportPreset
import app.absentmotion.ui.AppDialog
import app.absentmotion.ui.home.DialogPill
import app.absentmotion.ui.theme.Am

@Composable
fun ExportQueueSheet(
    jobs: List<ExportJob>,
    presets: List<ExportPreset>,
    onAddPreset: (ExportPreset) -> Unit,
    onStartNext: () -> Unit,
    onCancel: (String) -> Unit,
    onRetry: (String) -> Unit,
    onMoveUp: (String) -> Unit,
    onMoveDown: (String) -> Unit,
    onRemove: (String) -> Unit,
    onClearFinished: () -> Unit,
    onDismiss: () -> Unit,
) {
    val hasPending = jobs.any { it.status == ExportJobStatus.Pending }
    val hasRunning = jobs.any { it.status == ExportJobStatus.Running }
    val hasFinished = jobs.any { it.isFinished }

    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Export Queue", color = Am.OnDark) },
        text = {
            Column(
                Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Quick add preset", color = Am.OnDarkDim, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (preset in presets) {
                        Column(
                            Modifier.clip(RoundedCornerShape(10.dp))
                                .background(Am.Button)
                                .clickable { onAddPreset(preset) }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text(preset.name, color = Am.OnDark, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text("${preset.shortSide}p · ${preset.fps}fps", color = Am.OnDarkDim, fontSize = 11.sp, maxLines = 1)
                        }
                    }
                }

                if (jobs.isEmpty()) {
                    Text("Queue is empty. Tap a preset above to add a job.", color = Am.OnDarkDim, fontSize = 13.sp)
                } else {
                    for ((index, job) in jobs.withIndex()) {
                        ExportJobRow(
                            job = job,
                            canMoveUp = job.status == ExportJobStatus.Pending && index > 0,
                            canMoveDown = job.status == ExportJobStatus.Pending && index < jobs.lastIndex,
                            onCancel = { onCancel(job.id) },
                            onRetry = { onRetry(job.id) },
                            onMoveUp = { onMoveUp(job.id) },
                            onMoveDown = { onMoveDown(job.id) },
                            onRemove = { onRemove(job.id) },
                        )
                    }
                }
            }
        },
        confirmButton = {
            DialogPill("Start Next", enabled = hasPending && !hasRunning, onClick = onStartNext)
        },
        dismissButton = {
            if (hasFinished) {
                DialogPill("Clear Done", primary = false, editor = true, onClick = onClearFinished)
            } else {
                DialogPill("Close", primary = false, editor = true, onClick = onDismiss)
            }
        },
        containerColor = Am.Field,
        onClose = onDismiss,
    )
}

@Composable
private fun ExportJobRow(
    job: ExportJob,
    canMoveUp: Boolean,
    canMoveDown: Boolean,
    onCancel: () -> Unit,
    onRetry: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onRemove: () -> Unit,
) {
    val badgeColor = when (job.status) {
        ExportJobStatus.Pending -> Am.OnDarkDim
        ExportJobStatus.Running -> Am.Accent
        ExportJobStatus.Done -> Am.Cool
        ExportJobStatus.Failed -> Am.Warning
        ExportJobStatus.Cancelled -> Am.Gold
    }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Am.PanelInset).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(job.projectTitle, color = Am.OnDark, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(job.outputName, color = Am.OnDarkDim, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.width(8.dp))
            Box(
                Modifier.clip(RoundedCornerShape(8.dp)).background(badgeColor.copy(alpha = 0.2f)).padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
                Text(job.status.label, color = badgeColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        if (job.status == ExportJobStatus.Running) {
            Box(Modifier.fillMaxWidth().height(5.dp).clip(RoundedCornerShape(3.dp)).background(Am.FieldHi)) {
                Box(
                    Modifier.fillMaxWidth(job.progress.coerceIn(0f, 1f)).height(5.dp).clip(RoundedCornerShape(3.dp)).background(Am.Accent),
                )
            }
        }
        if (!job.error.isNullOrBlank()) {
            Text(job.error, color = Am.Warning, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            if (canMoveUp) MiniAction("Up", onMoveUp)
            if (canMoveDown) MiniAction("Down", onMoveDown)
            when (job.status) {
                ExportJobStatus.Pending, ExportJobStatus.Running -> MiniAction("Cancel", onCancel)
                ExportJobStatus.Failed, ExportJobStatus.Cancelled -> MiniAction("Retry", onRetry)
                ExportJobStatus.Done -> Unit
            }
            if (job.status != ExportJobStatus.Running) MiniAction("Remove", onRemove)
        }
    }
}

@Composable
private fun MiniAction(label: String, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(7.dp)).background(Am.Button).clickable(onClick = onClick).padding(horizontal = 8.dp, vertical = 4.dp),
    ) {
        Text(label, color = Am.OnDark, fontSize = 11.sp, fontWeight = FontWeight.Medium)
    }
}
