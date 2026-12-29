package app.absentmotion.ui.vfx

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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.ui.theme.Am
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun VfxSimulationBrowser(
    state: VfxEditorState,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val presets = remember(state.activeCategory) {
        VfxPresetCatalog.forCategory(state.activeCategory)
    }
    Column(
        modifier = modifier
            .background(Am.Panel)
            .padding(vertical = 8.dp),
    ) {
        if (!compact) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "SIMULATIONS",
                    color = Am.Faint,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.sp,
                )
                Text(
                    text = "${VfxPresetCatalog.all.size} presets",
                    color = Am.OnDarkDim,
                    fontSize = 10.sp,
                )
            }
            Spacer(Modifier.height(4.dp))
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            VfxCategory.entries.forEach { category ->
                VfxCategoryChip(
                    category = category,
                    selected = category == state.activeCategory,
                    onClick = { state.activeCategory = category },
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        if (compact) {
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(presets, key = { it.id }) { preset ->
                    VfxPresetCard(
                        preset = preset,
                        selected = preset.id == state.selectedPreset.id,
                        compact = true,
                        onClick = { state.applyPreset(preset) },
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(presets, key = { it.id }) { preset ->
                    VfxPresetCard(
                        preset = preset,
                        selected = preset.id == state.selectedPreset.id,
                        compact = false,
                        onClick = { state.applyPreset(preset) },
                    )
                }
            }
        }
    }
}

@Composable
private fun VfxCategoryChip(
    category: VfxCategory,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val bg = if (selected) Am.AccentDeep else Am.Field
    val stroke = if (selected) Am.Accent else Am.Line
    val fg = if (selected) Am.AccentGlow else Am.OnDarkDim
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .border(1.dp, stroke, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 9.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        VfxCategoryGlyph(
            category = category,
            tint = if (selected) Am.Accent else Am.Caption,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = category.shortLabel,
            color = fg,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
            maxLines = 1,
        )
    }
}

@Composable
private fun VfxPresetCard(
    preset: VfxPresetItem,
    selected: Boolean,
    compact: Boolean,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(10.dp)
    val bg = if (selected) Am.Chosen else Am.PanelInset
    val borderColor = if (selected) Am.Accent else Am.Line
    val widthMod = if (compact) Modifier.width(172.dp) else Modifier.fillMaxWidth()
    Row(
        modifier = widthMod
            .clip(shape)
            .background(bg)
            .border(if (selected) 1.5.dp else 1.dp, borderColor, shape)
            .clickable(onClick = onClick)
            .padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(9.dp),
    ) {
        VfxPresetSwatch(
            preset = preset,
            modifier = Modifier
                .size(if (compact) 40.dp else 44.dp)
                .clip(RoundedCornerShape(8.dp)),
        )
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                Text(
                    text = preset.name,
                    color = Am.OnDark,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(4.dp))
                        .background(Am.Well)
                        .padding(horizontal = 4.dp, vertical = 1.dp),
                ) {
                    Text(
                        text = preset.solverBadge,
                        color = if (selected) Am.Accent else Am.Caption,
                        fontSize = 9.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
            Spacer(Modifier.height(2.dp))
            Text(
                text = preset.subtitle,
                color = Am.OnDarkDim,
                fontSize = 10.sp,
                lineHeight = 13.sp,
                maxLines = if (compact) 1 else 2,
                overflow = TextOverflow.Ellipsis,
            )
            if (!compact) {
                Spacer(Modifier.height(3.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = preset.emitterType.label,
                        color = Am.Faint,
                        fontSize = 9.sp,
                    )
                    Box(
                        modifier = Modifier
                            .size(3.dp)
                            .clip(CircleShape)
                            .background(Am.Inactive),
                    )
                    Text(
                        text = "${preset.emissionRate.toInt()}/s",
                        color = Am.Faint,
                        fontSize = 9.sp,
                    )
                }
            }
        }
    }
}

@Composable
private fun VfxPresetSwatch(
    preset: VfxPresetItem,
    modifier: Modifier = Modifier,
) {
    val c1 = Color(preset.primaryColorArgb)
    val c2 = Color(preset.secondaryColorArgb)
    val bgTop = Am.Deepest
    val bgBot = Am.PreviewBg
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.verticalGradient(listOf(bgTop, bgBot)),
        )
        val cx = size.width * 0.5f
        val cy = size.height * 0.54f
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(c1.copy(alpha = 0.45f), Color.Transparent),
                center = Offset(cx, cy),
                radius = size.minDimension * 0.58f,
            ),
            radius = size.minDimension * 0.58f,
            center = Offset(cx, cy),
        )
        val seed = preset.id.hashCode()
        for (i in 0 until 14) {
            val a = ((seed + i * 73) % 360) * (PI / 180.0).toFloat()
            val d = (((i * 29 + 11) % 100) / 100f) * size.minDimension * 0.38f
            val px = cx + cos(a) * d
            val py = cy + sin(a) * d * 0.85f
            val r = (1.6f + (i % 4) * 0.75f)
            val tint = if (i % 2 == 0) c1 else c2
            drawCircle(
                color = tint.copy(alpha = 0.85f - (i % 3) * 0.16f),
                radius = r,
                center = Offset(px, py),
            )
        }
    }
}

@Composable
private fun VfxCategoryGlyph(
    category: VfxCategory,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val stroke = Stroke(width = 1.4f.dp.toPx(), cap = StrokeCap.Round)
        when (category) {
            VfxCategory.WATER -> {
                val p = Path().apply {
                    moveTo(w * 0.5f, h * 0.12f)
                    cubicTo(w * 0.85f, h * 0.52f, w * 0.86f, h * 0.88f, w * 0.5f, h * 0.88f)
                    cubicTo(w * 0.14f, h * 0.88f, w * 0.15f, h * 0.52f, w * 0.5f, h * 0.12f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
            }
            VfxCategory.SMOKE -> {
                drawCircle(tint, radius = w * 0.2f, center = Offset(w * 0.36f, h * 0.58f), style = stroke)
                drawCircle(tint, radius = w * 0.22f, center = Offset(w * 0.62f, h * 0.44f), style = stroke)
                drawCircle(tint, radius = w * 0.14f, center = Offset(w * 0.46f, h * 0.28f), style = stroke)
            }
            VfxCategory.FIRE -> {
                val p = Path().apply {
                    moveTo(w * 0.5f, h * 0.1f)
                    cubicTo(w * 0.82f, h * 0.4f, w * 0.84f, h * 0.86f, w * 0.5f, h * 0.88f)
                    cubicTo(w * 0.16f, h * 0.86f, w * 0.2f, h * 0.48f, w * 0.5f, h * 0.1f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
            }
            VfxCategory.DUST_DEBRIS -> {
                drawCircle(tint, radius = w * 0.11f, center = Offset(w * 0.25f, h * 0.32f))
                drawCircle(tint, radius = w * 0.13f, center = Offset(w * 0.68f, h * 0.36f))
                drawCircle(tint, radius = w * 0.09f, center = Offset(w * 0.48f, h * 0.55f))
                drawCircle(tint, radius = w * 0.12f, center = Offset(w * 0.3f, h * 0.72f))
                drawCircle(tint, radius = w * 0.08f, center = Offset(w * 0.74f, h * 0.72f))
            }
            VfxCategory.EXPLOSION -> {
                val cx = w * 0.5f
                val cy = h * 0.5f
                for (i in 0 until 8) {
                    val a = i * (PI / 4.0).toFloat()
                    val r0 = w * 0.16f
                    val r1 = if (i % 2 == 0) w * 0.44f else w * 0.32f
                    drawLine(
                        color = tint,
                        start = Offset(cx + cos(a) * r0, cy + sin(a) * r0),
                        end = Offset(cx + cos(a) * r1, cy + sin(a) * r1),
                        strokeWidth = 1.4f.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                }
            }
            VfxCategory.WEATHER -> {
                drawLine(tint, Offset(w * 0.22f, h * 0.56f), Offset(w * 0.78f, h * 0.56f), strokeWidth = 1.4f.dp.toPx(), cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.32f, h * 0.7f), Offset(w * 0.24f, h * 0.88f), strokeWidth = 1.3f.dp.toPx(), cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.56f, h * 0.7f), Offset(w * 0.48f, h * 0.88f), strokeWidth = 1.3f.dp.toPx(), cap = StrokeCap.Round)
                drawCircle(tint, radius = w * 0.22f, center = Offset(w * 0.5f, h * 0.38f), style = stroke)
            }
            VfxCategory.ENERGY_SCIFI -> {
                val p = Path().apply {
                    moveTo(w * 0.58f, h * 0.1f)
                    lineTo(w * 0.24f, h * 0.54f)
                    lineTo(w * 0.52f, h * 0.54f)
                    lineTo(w * 0.42f, h * 0.9f)
                    lineTo(w * 0.76f, h * 0.44f)
                    lineTo(w * 0.48f, h * 0.44f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
            }
            VfxCategory.NATURE_ORGANIC -> {
                val p = Path().apply {
                    moveTo(w * 0.2f, h * 0.8f)
                    cubicTo(w * 0.2f, h * 0.25f, w * 0.65f, h * 0.16f, w * 0.82f, h * 0.18f)
                    cubicTo(w * 0.82f, h * 0.65f, w * 0.58f, h * 0.82f, w * 0.2f, h * 0.8f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
            }
            VfxCategory.MATERIAL_SURFACE -> {
                val p = Path().apply {
                    moveTo(w * 0.5f, h * 0.16f)
                    lineTo(w * 0.84f, h * 0.36f)
                    lineTo(w * 0.5f, h * 0.56f)
                    lineTo(w * 0.16f, h * 0.36f)
                    close()
                }
                drawPath(p, color = tint, style = stroke)
                drawLine(tint, Offset(w * 0.16f, h * 0.56f), Offset(w * 0.5f, h * 0.76f), strokeWidth = 1.3f.dp.toPx(), cap = StrokeCap.Round)
                drawLine(tint, Offset(w * 0.5f, h * 0.76f), Offset(w * 0.84f, h * 0.56f), strokeWidth = 1.3f.dp.toPx(), cap = StrokeCap.Round)
            }
            VfxCategory.ATMOSPHERIC -> {
                for (i in 0 until 3) {
                    val y = h * (0.28f + i * 0.22f)
                    val p = Path().apply {
                        moveTo(w * 0.14f, y)
                        cubicTo(w * 0.36f, y - h * 0.1f, w * 0.64f, y + h * 0.1f, w * 0.86f, y)
                    }
                    drawPath(p, color = tint, style = stroke)
                }
            }
        }
    }
}
