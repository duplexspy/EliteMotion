package app.absentmotion.ui.editor

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.library.CurveCollection
import app.absentmotion.library.CurveEntry
import app.absentmotion.library.CurveLibrary
import app.absentmotion.model.Easing
import app.absentmotion.ui.home.HomeIcons
import app.absentmotion.ui.theme.Am

@Composable
fun CurveLibrarySheet(
    collections: List<CurveCollection>,
    onApply: (CurveEntry) -> Unit,
    onImport: () -> Unit,
    onExport: (CurveCollection?) -> Unit,
    onCreateCollection: (String) -> Unit,
    onDeleteCollection: (String) -> Unit,
    onDeleteCurve: (String, String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    activeEasing: String? = null,
) {
    var selectedCollectionId by remember(collections) {
        mutableStateOf(collections.firstOrNull()?.id)
    }
    var searchQuery by remember { mutableStateOf("") }
    var selectedTag by remember { mutableStateOf<String?>(null) }
    var showNewCollection by remember { mutableStateOf(false) }
    var newCollectionName by remember { mutableStateOf("") }

    val availableTags = remember(collections, selectedCollectionId) {
        CurveLibrary.allTags(collections, selectedCollectionId)
    }
    val matches = remember(collections, searchQuery, selectedCollectionId, selectedTag) {
        CurveLibrary.search(collections, searchQuery, selectedCollectionId, selectedTag)
    }
    val activeCollection = collections.firstOrNull { it.id == selectedCollectionId }

    Column(
        modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(Am.Panel)
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                "Curve Library",
                color = Am.OnDark,
                fontSize = 17.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CurveActionChip("Import", onClick = onImport)
                CurveActionChip("Export", onClick = { onExport(activeCollection) })
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Am.Button)
                        .clickable(onClick = onDismiss),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(HomeIcons.Close, "Close", Modifier.size(16.dp), tint = Am.OnDark)
                }
            }
        }

        Box(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Am.Field)
                .border(1.dp, Am.Line, RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 9.dp),
        ) {
            if (searchQuery.isEmpty()) {
                Text("Search curves, tags, or collections", color = Am.Caption, fontSize = 13.sp)
            }
            BasicTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                singleLine = true,
                textStyle = TextStyle(color = Am.OnDark, fontSize = 13.sp),
                cursorBrush = SolidColor(Am.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Row(
            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            CollectionTab(
                label = "All",
                selected = selectedCollectionId == null,
                onClick = { selectedCollectionId = null; selectedTag = null },
            )
            for (collection in collections) {
                CollectionTab(
                    label = "${collection.name} (${collection.curves.size})",
                    selected = selectedCollectionId == collection.id,
                    onClick = { selectedCollectionId = collection.id; selectedTag = null },
                )
            }
            Box(
                Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .background(Am.Button)
                    .clickable { showNewCollection = !showNewCollection }
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(HomeIcons.Plus, "New collection", Modifier.size(12.dp), tint = Am.OnDark)
                    Text("New", color = Am.OnDark, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        if (showNewCollection) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Am.Field)
                        .border(1.dp, Am.Line, RoundedCornerShape(8.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                ) {
                    if (newCollectionName.isEmpty()) {
                        Text("Collection name", color = Am.Caption, fontSize = 12.sp)
                    }
                    BasicTextField(
                        value = newCollectionName,
                        onValueChange = { newCollectionName = it.take(CurveLibrary.MAX_NAME) },
                        singleLine = true,
                        textStyle = TextStyle(color = Am.OnDark, fontSize = 12.sp),
                        cursorBrush = SolidColor(Am.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                CurveActionChip("Add", accent = true) {
                    val clean = CurveLibrary.cleanName(newCollectionName)
                    if (clean.isNotEmpty()) {
                        onCreateCollection(clean)
                        newCollectionName = ""
                        showNewCollection = false
                    }
                }
            }
        }

        if (availableTags.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (tag in availableTags) {
                    val chosen = selectedTag == tag
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(999.dp))
                            .background(if (chosen) Am.Accent.copy(alpha = 0.22f) else Am.PanelInset)
                            .border(1.dp, if (chosen) Am.Accent else Am.Line, RoundedCornerShape(999.dp))
                            .clickable { selectedTag = if (chosen) null else tag }
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        Text("#$tag", color = if (chosen) Am.Accent else Am.OnDarkDim, fontSize = 11.sp)
                    }
                }
            }
        }

        if (activeCollection != null && collections.size > 1) {
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
            ) {
                Text(
                    "Delete \"${activeCollection.name}\"",
                    color = Am.Warning,
                    fontSize = 11.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(6.dp))
                        .clickable {
                            val removedId = activeCollection.id
                            onDeleteCollection(removedId)
                            selectedCollectionId = collections.firstOrNull { it.id != removedId }?.id
                        }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
        }

        if (matches.isEmpty()) {
            Box(
                Modifier.fillMaxWidth().height(160.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text("No matching curves", color = Am.Caption, fontSize = 13.sp)
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 108.dp),
                modifier = Modifier.fillMaxWidth().height(260.dp),
                contentPadding = PaddingValues(bottom = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(matches, key = { (col, entry) -> "${col.id}:${entry.id}" }) { (col, entry) ->
                    val selected = activeEasing != null && CurveLibrary.normalizeEasing(activeEasing) == entry.easing
                    CurvePreviewCard(
                        collectionName = col.name,
                        entry = entry,
                        selected = selected,
                        showCollection = selectedCollectionId == null,
                        onClick = { onApply(entry) },
                        onDelete = { onDeleteCurve(col.id, entry.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun CurveActionChip(label: String, accent: Boolean = false, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (accent) Am.Accent else Am.Button)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (accent) Am.OnAccent else Am.OnDark,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun CollectionTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(if (selected) Am.Chosen else Am.PanelInset)
            .border(1.dp, if (selected) Am.Accent else Am.Line, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    ) {
        Text(
            label,
            color = if (selected) Am.OnDark else Am.OnDarkDim,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
        )
    }
}

@Composable
private fun CurvePreviewCard(
    collectionName: String,
    entry: CurveEntry,
    selected: Boolean,
    showCollection: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Am.PanelInset)
            .border(1.dp, if (selected) Am.Accent else Am.Line, RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(1.25f)
                .clip(RoundedCornerShape(6.dp))
                .background(Am.Field),
        ) {
            CurvePreviewCanvas(entry.easing, if (selected) Am.Accent else Am.OnDark, Modifier.fillMaxSize().padding(8.dp))
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(3.dp)
                    .size(18.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Am.Panel.copy(alpha = 0.85f))
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                Icon(HomeIcons.Close, "Remove curve", Modifier.size(10.dp), tint = Am.OnDarkDim)
            }
        }
        Text(
            entry.name,
            color = Am.OnDark,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (showCollection) {
            Text(
                collectionName,
                color = Am.Caption,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        } else if (entry.tags.isNotEmpty()) {
            Text(
                entry.tags.joinToString(" ") { "#$it" },
                color = Am.Caption,
                fontSize = 10.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun CurvePreviewCanvas(easingText: String, strokeColor: Color, modifier: Modifier = Modifier) {
    val samples = remember(easingText) {
        val parsed = Easing.parse(easingText)
        FloatArray(25) { i ->
            val u = i / 24f
            runCatching { parsed.at(u) }.getOrDefault(u)
        }
    }
    val guide = Am.Line
    Canvas(modifier) {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return@Canvas
        drawLine(guide, Offset(0f, h), Offset(w, 0f), strokeWidth = 1.dp.toPx())
        val path = Path()
        for (i in samples.indices) {
            val x = (i / (samples.size - 1).toFloat()) * w
            val y = h - samples[i].coerceIn(-0.25f, 1.25f) * h
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, strokeColor, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}
