package app.absentmotion.ui.home

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.library.ColorLabel
import app.absentmotion.library.StoryboardFrame
import app.absentmotion.ui.theme.Am
import java.util.Locale

enum class StoryboardLayout {
    Strip,
    Grid,
}

fun formatStoryboardTime(timeMs: Int): String {
    val safe = timeMs.coerceAtLeast(0)
    val totalSeconds = safe / 1000
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    val tenths = (safe % 1000) / 100
    return String.format(Locale.US, "%d:%02d.%d", minutes, seconds, tenths)
}

@Composable
fun StoryboardView(
    frames: List<StoryboardFrame>,
    onSelectFrame: (StoryboardFrame) -> Unit,
    modifier: Modifier = Modifier,
    layout: StoryboardLayout = StoryboardLayout.Strip,
    colorLabel: ColorLabel = ColorLabel.None,
    thumbnail: ((StoryboardFrame) -> ImageBitmap?)? = null,
    onAddFrame: (() -> Unit)? = null,
    onRemoveFrame: ((StoryboardFrame) -> Unit)? = null,
) {
    val accent = if (colorLabel == ColorLabel.None) Am.HomeAccent else Color(colorLabel.argb)
    if (frames.isEmpty() && onAddFrame == null) return

    when (layout) {
        StoryboardLayout.Strip -> {
            LazyRow(
                modifier = modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(frames, key = { it.timeMs }) { frame ->
                    StoryboardCard(
                        frame = frame,
                        accent = accent,
                        bitmap = thumbnail?.invoke(frame),
                        onClick = { onSelectFrame(frame) },
                        onRemove = onRemoveFrame?.let { remove -> { remove(frame) } },
                        modifier = Modifier.width(136.dp),
                    )
                }
                if (onAddFrame != null) {
                    item(key = "add_storyboard_frame") {
                        AddStoryboardCard(onAddFrame, Modifier.width(104.dp))
                    }
                }
            }
        }
        StoryboardLayout.Grid -> {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 132.dp),
                modifier = modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(frames, key = { it.timeMs }) { frame ->
                    StoryboardCard(
                        frame = frame,
                        accent = accent,
                        bitmap = thumbnail?.invoke(frame),
                        onClick = { onSelectFrame(frame) },
                        onRemove = onRemoveFrame?.let { remove -> { remove(frame) } },
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (onAddFrame != null) {
                    item(key = "add_storyboard_frame") {
                        AddStoryboardCard(onAddFrame, Modifier.fillMaxWidth())
                    }
                }
            }
        }
    }
}

@Composable
private fun StoryboardCard(
    frame: StoryboardFrame,
    accent: Color,
    bitmap: ImageBitmap?,
    onClick: () -> Unit,
    onRemove: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier
            .clip(RoundedCornerShape(12.dp))
            .background(Am.Card)
            .border(1.dp, Am.HomeLine, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .aspectRatio(16f / 9f)
                .background(Am.HomeBg),
        ) {
            if (bitmap != null) {
                Image(bitmap, frame.label.ifEmpty { formatStoryboardTime(frame.timeMs) }, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            } else {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(formatStoryboardTime(frame.timeMs), color = Am.HomeDim, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
            Box(
                Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .height(3.dp)
                    .background(accent),
            )
            if (onRemove != null) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(20.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(Am.Card.copy(alpha = 0.85f))
                        .clickable(onClick = onRemove),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(HomeIcons.Close, "Remove frame", Modifier.size(11.dp), tint = Am.HomeInk)
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                formatStoryboardTime(frame.timeMs),
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
            )
            if (frame.label.isNotEmpty()) {
                Text(
                    frame.label,
                    color = Am.HomeInk,
                    fontSize = 11.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun AddStoryboardCard(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .aspectRatio(16f / 11f)
            .clip(RoundedCornerShape(12.dp))
            .background(Am.HomeBg)
            .border(1.dp, Am.HomeLine, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Icon(HomeIcons.Plus, "Add frame", Modifier.size(18.dp), tint = Am.HomeMid)
            Text("Add Frame", color = Am.HomeMid, fontSize = 11.sp, fontWeight = FontWeight.Medium)
        }
    }
}
