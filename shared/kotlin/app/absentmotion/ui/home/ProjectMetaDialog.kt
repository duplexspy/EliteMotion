package app.absentmotion.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.library.ColorLabel
import app.absentmotion.library.ProjectMeta
import app.absentmotion.library.ProjectMetaStore
import app.absentmotion.ui.AppDialog
import app.absentmotion.ui.theme.Am

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ProjectMetaDialog(
    projectTitle: String,
    initial: ProjectMeta,
    suggestedTags: List<String> = emptyList(),
    onDismiss: () -> Unit,
    onSave: (ProjectMeta) -> Unit,
) {
    var pinned by remember(initial) { mutableStateOf(initial.pinned) }
    var colorLabel by remember(initial) { mutableStateOf(initial.colorLabel) }
    var tags by remember(initial) { mutableStateOf(initial.tags) }
    var tagInput by remember { mutableStateOf("") }
    var notes by remember(initial) { mutableStateOf(initial.notes) }

    val remainingSuggestions = remember(suggestedTags, tags) {
        suggestedTags.filter { it !in tags }.take(12)
    }

    AppDialog(
        onDismissRequest = onDismiss,
        onClose = onDismiss,
        title = {
            Text(
                projectTitle,
                color = Am.Navy,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
        },
        dismissButton = {
            Box(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Am.HomeBg)
                    .clickable(onClick = onDismiss)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text("Cancel", color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        },
        confirmButton = {
            Box(
                Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Am.HomeAccent)
                    .clickable {
                        val pending = ProjectMetaStore.normalizeTag(tagInput)
                        val finalTags = if (pending.isNotEmpty()) ProjectMetaStore.normalizeTags(tags + pending) else tags
                        onSave(
                            ProjectMetaStore.sanitize(
                                initial.copy(
                                    tags = finalTags,
                                    notes = notes,
                                    pinned = pinned,
                                    colorLabel = colorLabel,
                                ),
                            ),
                        )
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
            ) {
                Text("Save", color = Am.OnNavy, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }
        },
        text = {
            Column(
                Modifier.fillMaxWidth().heightIn(max = 420.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Pinned favorite", color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (pinned) Am.Favorite else Am.HomeBg)
                            .border(1.dp, if (pinned) Am.Favorite else Am.HomeLine, RoundedCornerShape(999.dp))
                            .clickable { pinned = !pinned }
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                    ) {
                        Text(
                            if (pinned) "Pinned" else "Pin",
                            color = if (pinned) Color.White else Am.HomeMid,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Color label", color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Row(
                        Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        for (label in ColorLabel.entries) {
                            val chosen = colorLabel == label
                            val swatch = if (label == ColorLabel.None) Am.HomeBg else Color(label.argb)
                            Box(
                                Modifier
                                    .size(28.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (chosen) 2.5.dp else 1.dp,
                                        color = if (chosen) Am.Navy else Am.HomeLine,
                                        shape = CircleShape,
                                    )
                                    .clickable { colorLabel = label },
                            )
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Tags", color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(10.dp))
                                .background(Am.HomeBg)
                                .border(1.dp, Am.HomeLine, RoundedCornerShape(10.dp))
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                        ) {
                            if (tagInput.isEmpty()) {
                                Text("Add tag (e.g. client, edit)", color = Am.HomeDim, fontSize = 12.sp)
                            }
                            BasicTextField(
                                value = tagInput,
                                onValueChange = { tagInput = it.take(ProjectMetaStore.MAX_TAG_LENGTH) },
                                singleLine = true,
                                textStyle = TextStyle(color = Am.HomeInk, fontSize = 12.sp),
                                cursorBrush = SolidColor(Am.HomeAccent),
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                        Box(
                            Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Am.HomeBg)
                                .border(1.dp, Am.HomeLine, RoundedCornerShape(10.dp))
                                .clickable {
                                    val clean = ProjectMetaStore.normalizeTag(tagInput)
                                    if (clean.isNotEmpty()) {
                                        tags = ProjectMetaStore.normalizeTags(tags + clean)
                                        tagInput = ""
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        ) {
                            Text("Add", color = Am.Navy, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (tags.isNotEmpty()) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (tag in tags) {
                                Row(
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Am.HomeAccent.copy(alpha = 0.14f))
                                        .clickable { tags = tags.filterNot { it == tag } }
                                        .padding(horizontal = 10.dp, vertical = 5.dp),
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text("#$tag", color = Am.HomeAccent, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                    Icon(HomeIcons.Close, "Remove tag", Modifier.size(10.dp), tint = Am.HomeAccent)
                                }
                            }
                        }
                    }
                    if (remainingSuggestions.isNotEmpty()) {
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            for (suggestion in remainingSuggestions) {
                                Box(
                                    Modifier
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(Am.HomeBg)
                                        .border(1.dp, Am.HomeLine, RoundedCornerShape(999.dp))
                                        .clickable { tags = ProjectMetaStore.normalizeTags(tags + suggestion) }
                                        .padding(horizontal = 8.dp, vertical = 4.dp),
                                ) {
                                    Text("+$suggestion", color = Am.HomeMid, fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("Notes", color = Am.HomeInk, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                        Text(
                            "${notes.length}/${ProjectMetaStore.MAX_NOTE_LENGTH}",
                            color = Am.HomeDim,
                            fontSize = 11.sp,
                        )
                    }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .heightIn(min = 96.dp, max = 160.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Am.HomeBg)
                            .border(1.dp, Am.HomeLine, RoundedCornerShape(10.dp))
                            .padding(10.dp),
                    ) {
                        if (notes.isEmpty()) {
                            Text("Revision notes, music credits, links...", color = Am.HomeDim, fontSize = 12.sp)
                        }
                        BasicTextField(
                            value = notes,
                            onValueChange = { notes = it.take(ProjectMetaStore.MAX_NOTE_LENGTH) },
                            textStyle = TextStyle(color = Am.HomeInk, fontSize = 12.sp),
                            cursorBrush = SolidColor(Am.HomeAccent),
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        },
    )
}
