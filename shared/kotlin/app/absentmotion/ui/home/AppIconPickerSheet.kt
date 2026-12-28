package app.absentmotion.ui.home

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.library.APP_BRAND_NAME
import app.absentmotion.library.APP_TAGLINE
import app.absentmotion.library.AppIconPreset
import app.absentmotion.library.BrandingConfig
import app.absentmotion.library.CustomLogoSpec
import app.absentmotion.library.LogoShape
import app.absentmotion.ui.editor.panels.ThinSlider
import app.absentmotion.ui.theme.Am
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

private data class BadgePalette(
    val background: Color,
    val facet: Color,
    val shieldOuter: Color,
    val shieldFill: Color,
    val shieldBevel: Color,
    val wingPrimary: Color,
    val wingSecondary: Color,
    val helmet: Color,
    val helmetShade: Color,
    val visor: Color,
    val highlight: Color,
    val stripeTop: Color,
    val stripeBottom: Color,
)

private fun badgePaletteFor(preset: AppIconPreset): BadgePalette = when (preset) {
    AppIconPreset.STEALTH -> BadgePalette(
        background = Color(0xFF0A0A0C),
        facet = Color(0xFF141418),
        shieldOuter = Color(0xFFF1F5F9),
        shieldFill = Color(0xFF111216),
        shieldBevel = Color(0xFF3F4450),
        wingPrimary = Color(0xFF94A3B8),
        wingSecondary = Color(0xFF475569),
        helmet = Color(0xFF64748B),
        helmetShade = Color(0xFF475569),
        visor = Color(0xFFCBD5E1),
        highlight = Color(0xFFFFFFFF),
        stripeTop = Color(0xFF94A3B8),
        stripeBottom = Color(0xFFFFFFFF),
    )
    AppIconPreset.GOLD -> BadgePalette(
        background = Color(0xFF12110E),
        facet = Color(0xFF1F1C15),
        shieldOuter = Color(0xFFF2C14E),
        shieldFill = Color(0xFF181611),
        shieldBevel = Color(0xFF8F6D22),
        wingPrimary = Color(0xFFE3B23C),
        wingSecondary = Color(0xFFA67C1E),
        helmet = Color(0xFFF6D273),
        helmetShade = Color(0xFFC49630),
        visor = Color(0xFFF2C14E),
        highlight = Color(0xFFFFE082),
        stripeTop = Color(0xFFE3B23C),
        stripeBottom = Color(0xFFFFE082),
    )
    AppIconPreset.NEON -> BadgePalette(
        background = Color(0xFF070B1E),
        facet = Color(0xFF111938),
        shieldOuter = Color(0xFF38BDF8),
        shieldFill = Color(0xFF0C1430),
        shieldBevel = Color(0xFF7C3AED),
        wingPrimary = Color(0xFFA855F7),
        wingSecondary = Color(0xFF6366F1),
        helmet = Color(0xFFCBD5E1),
        helmetShade = Color(0xFF6366F1),
        visor = Color(0xFF38BDF8),
        highlight = Color(0xFFBAE6FD),
        stripeTop = Color(0xFFA855F7),
        stripeBottom = Color(0xFF38BDF8),
    )
    AppIconPreset.EMBER -> BadgePalette(
        background = Color(0xFF120A0C),
        facet = Color(0xFF211014),
        shieldOuter = Color(0xFFFF4D4D),
        shieldFill = Color(0xFF190C10),
        shieldBevel = Color(0xFF7F1D1D),
        wingPrimary = Color(0xFFF87171),
        wingSecondary = Color(0xFF991B1B),
        helmet = Color(0xFFE2E8F0),
        helmetShade = Color(0xFF991B1B),
        visor = Color(0xFFFF4D4D),
        highlight = Color(0xFFFF8A65),
        stripeTop = Color(0xFFF87171),
        stripeBottom = Color(0xFFFF8A65),
    )
    AppIconPreset.ELITE_BADGE, AppIconPreset.CUSTOM -> BadgePalette(
        background = Color(0xFF0B0D12),
        facet = Color(0xFF151A24),
        shieldOuter = Color(0xFFC7CEDB),
        shieldFill = Color(0xFF12161F),
        shieldBevel = Color(0xFF3A4354),
        wingPrimary = Color(0xFFCBD5E1),
        wingSecondary = Color(0xFF94A3B8),
        helmet = Color(0xFFE2E8F0),
        helmetShade = Color(0xFF94A3B8),
        visor = Color(0xFFF07850),
        highlight = Color(0xFFFFA07A),
        stripeTop = Color(0xFFCBD5E1),
        stripeBottom = Color(0xFFF07850),
    )
}

private val TintSwatches: List<Pair<String, String?>> = listOf(
    "None" to null,
    "Ember" to "#F07850",
    "Gold" to "#F2C14E",
    "Cyan" to "#38BDF8",
    "Crimson" to "#FF4D4D",
    "White" to "#FFFFFF",
)

@Composable
fun AppIconPickerSheet(
    config: BrandingConfig,
    customLogoBitmap: ImageBitmap? = null,
    onSelectPreset: (AppIconPreset) -> Unit,
    onPickCustomLogo: () -> Unit,
    onUpdateCustomLogo: (CustomLogoSpec) -> Unit,
    onClearCustomLogo: () -> Unit = {},
    onPinToHomeScreen: (label: String) -> Unit,
    onDisplayLabelChange: (String) -> Unit = {},
    onReset: () -> Unit,
    onClose: () -> Unit,
) {
    var displayLabel by remember { mutableStateOf(config.displayLabel) }
    var selectedShape by remember { mutableStateOf(config.customLogo?.cornerShape ?: LogoShape.SHIELD) }
    var paddingFraction by remember { mutableFloatStateOf(config.customLogo?.paddingFraction ?: BrandingConfig.DEFAULT_PADDING) }
    var tintHex by remember { mutableStateOf(config.customLogo?.tintHex) }

    LaunchedEffect(config.displayLabel) {
        if (config.displayLabel != displayLabel) displayLabel = config.displayLabel
    }
    LaunchedEffect(config.customLogo) {
        config.customLogo?.let { logo ->
            selectedShape = logo.cornerShape
            paddingFraction = logo.paddingFraction
            tintHex = logo.tintHex
        }
    }

    fun emitCustomUpdate(
        shape: LogoShape = selectedShape,
        padding: Float = paddingFraction,
        tint: String? = tintHex,
        label: String = displayLabel,
    ) {
        val currentPath = config.customLogo?.path ?: "branding/custom_logo.png"
        val updated = CustomLogoSpec(
            path = currentPath,
            label = BrandingConfig.sanitizeLabel(label, APP_BRAND_NAME),
            cornerShape = shape,
            paddingFraction = BrandingConfig.clampPadding(padding),
            tintHex = BrandingConfig.normalizeHex(tint),
        )
        onUpdateCustomLogo(updated)
    }

    val safeLabel = BrandingConfig.sanitizeLabel(displayLabel, APP_BRAND_NAME)
    val accentColor = parseComposeHex(config.activePreset.accentHex, Am.Accent)

    ToolSheet(
        title = "App Icon & Branding",
        onBack = onClose,
        closeButton = true,
        bottom = {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                BigButton(
                    label = "Reset",
                    modifier = Modifier.weight(1f),
                    primary = false,
                    onClick = onReset,
                )
                BigButton(
                    label = "Done",
                    modifier = Modifier.weight(1f),
                    primary = true,
                    onClick = onClose,
                )
            }
        },
    ) {
        Spacer(Modifier.height(8.dp))

        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(Color(0xFF0E1118))
                .border(1.dp, accentColor.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(72.dp),
                contentAlignment = Alignment.Center,
            ) {
                if (config.activePreset == AppIconPreset.CUSTOM && customLogoBitmap != null) {
                    CustomLogoMaskedPreview(
                        bitmap = customLogoBitmap,
                        shape = selectedShape,
                        paddingFraction = paddingFraction,
                        tintHex = tintHex,
                        size = 72.dp,
                    )
                } else {
                    EliteBadgePreview(
                        preset = config.activePreset,
                        size = 72.dp,
                        shape = RoundedCornerShape(18.dp),
                    )
                }
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    text = safeLabel,
                    color = Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = APP_TAGLINE,
                    color = Color(0xFF94A3B8),
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(accentColor.copy(alpha = 0.16f))
                        .border(1.dp, accentColor.copy(alpha = 0.5f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = config.activePreset.label.uppercase(),
                        color = accentColor,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 0.8.sp,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        SectionHeader("App Display Label", "Used on custom pinned shortcuts and preview header")
        Spacer(Modifier.height(8.dp))

        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(12.dp))
                .background(Am.Card)
                .border(1.dp, Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BasicTextField(
                value = displayLabel,
                onValueChange = { raw ->
                    val capped = if (raw.length > BrandingConfig.MAX_LABEL_LENGTH) raw.substring(0, BrandingConfig.MAX_LABEL_LENGTH) else raw
                    displayLabel = capped
                    val cleaned = BrandingConfig.sanitizeLabel(capped, APP_BRAND_NAME)
                    onDisplayLabelChange(cleaned)
                    if (config.customLogo != null) emitCustomUpdate(label = cleaned)
                },
                singleLine = true,
                modifier = Modifier.weight(1f),
                textStyle = TextStyle(color = Am.Navy, fontSize = 15.sp, fontWeight = FontWeight.Medium),
                cursorBrush = SolidColor(Am.Accent),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = "${displayLabel.length}/${BrandingConfig.MAX_LABEL_LENGTH}",
                color = Am.HomeDim,
                fontSize = 12.sp,
            )
        }

        Spacer(Modifier.height(20.dp))
        SectionHeader("Elite Soldier Badges", "Tap any emblem to switch your launcher icon")
        Spacer(Modifier.height(10.dp))

        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val columns = (maxWidth / 110.dp).toInt().coerceIn(3, 5)
            val rows = AppIconPreset.builtIn.chunked(columns)
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                for (rowItems in rows) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (preset in rowItems) {
                            val selected = config.activePreset == preset
                            PresetBadgeTile(
                                preset = preset,
                                selected = selected,
                                modifier = Modifier.weight(1f),
                                onClick = { onSelectPreset(preset) },
                            )
                        }
                        repeat(columns - rowItems.size) {
                            Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(22.dp))
        SectionHeader(
            "Custom Logo",
            "Upload your own PNG/WebP/SVG emblem and pin a live shortcut to your home screen",
        )
        Spacer(Modifier.height(10.dp))

        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Am.Card)
                .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                CustomLogoMaskedPreview(
                    bitmap = customLogoBitmap,
                    shape = selectedShape,
                    paddingFraction = paddingFraction,
                    tintHex = tintHex,
                    size = 76.dp,
                )
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Am.Navy)
                            .clickable(onClick = onPickCustomLogo)
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(HomeIcons.Upload, null, Modifier.size(16.dp), tint = Am.OnNavy)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (customLogoBitmap != null || config.customLogo != null) "Replace Logo" else "Upload Custom Logo",
                            color = Am.OnNavy,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                        )
                    }
                    if (customLogoBitmap != null || config.customLogo != null) {
                        Row(
                            Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            DialogPill(
                                text = "Use Custom",
                                modifier = Modifier.weight(1f),
                                primary = config.activePreset == AppIconPreset.CUSTOM,
                                onClick = { onSelectPreset(AppIconPreset.CUSTOM) },
                            )
                            DialogPill(
                                text = "Remove",
                                modifier = Modifier.weight(1f),
                                primary = false,
                                onClick = onClearCustomLogo,
                            )
                        }
                    }
                }
            }

            Text("Shape Mask", color = Am.Navy, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (shape in LogoShape.entries) {
                    val active = selectedShape == shape
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(if (active) Am.Navy else Am.SheetBg)
                            .border(
                                width = 1.dp,
                                color = if (active) Am.Navy else Am.HomeLine.copy(alpha = 0.6f),
                                shape = RoundedCornerShape(999.dp),
                            )
                            .clickable {
                                selectedShape = shape
                                if (config.customLogo != null) emitCustomUpdate(shape = shape)
                            }
                            .padding(horizontal = 12.dp, vertical = 7.dp),
                    ) {
                        Text(
                            text = shape.label,
                            color = if (active) Am.OnNavy else Am.HomeMid,
                            fontSize = 12.sp,
                            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                        )
                    }
                }
            }

            Column {
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("Inner Padding", color = Am.Navy, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${(paddingFraction * 100f).roundToInt()}%",
                        color = Am.HomeDim,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium,
                    )
                }
                ThinSlider(
                    value = paddingFraction,
                    onValueChange = { next ->
                        paddingFraction = BrandingConfig.clampPadding(next)
                    },
                    onValueChangeFinished = {
                        if (config.customLogo != null) emitCustomUpdate(padding = paddingFraction)
                    },
                    valueRange = BrandingConfig.MIN_PADDING..BrandingConfig.MAX_PADDING,
                    modifier = Modifier.fillMaxWidth(),
                    active = Am.HomeAccent,
                    inactive = Am.HomeLine.copy(alpha = 0.45f),
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Logo Tint", color = Am.Navy, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Row(
                    Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    for ((swatchName, hex) in TintSwatches) {
                        val active = BrandingConfig.normalizeHex(tintHex) == BrandingConfig.normalizeHex(hex)
                        Row(
                            Modifier.clip(RoundedCornerShape(999.dp))
                                .background(if (active) Am.Navy else Am.SheetBg)
                                .border(
                                    width = 1.dp,
                                    color = if (active) Am.Navy else Am.HomeLine.copy(alpha = 0.55f),
                                    shape = RoundedCornerShape(999.dp),
                                )
                                .clickable {
                                    tintHex = hex
                                    if (config.customLogo != null) emitCustomUpdate(tint = hex)
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            val swatchColor = if (hex == null) Color.Transparent else parseComposeHex(hex, Am.Accent)
                            Box(
                                Modifier.size(12.dp)
                                    .clip(CircleShape)
                                    .background(swatchColor)
                                    .border(1.dp, if (hex == null) Am.HomeDim else Color.White.copy(alpha = 0.4f), CircleShape),
                            )
                            Text(
                                text = swatchName,
                                color = if (active) Am.OnNavy else Am.HomeMid,
                                fontSize = 12.sp,
                                maxLines = 1,
                            )
                        }
                    }
                }
            }

            BigButton(
                label = "Pin to Home Screen",
                modifier = Modifier.fillMaxWidth(),
                primary = true,
                enabled = customLogoBitmap != null,
                onClick = { onPinToHomeScreen(safeLabel) },
            )
            Text(
                text = "Android prevents replacing compiled launcher resources at runtime, so custom logos pin directly as a real home-screen shortcut.",
                color = Am.HomeDim,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }

        Spacer(Modifier.height(16.dp))
    }
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(title, color = Am.Navy, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Text(subtitle, color = Am.HomeDim, fontSize = 12.sp)
    }
}

@Composable
private fun PresetBadgeTile(
    preset: AppIconPreset,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val accent = parseComposeHex(preset.accentHex, Am.Accent)
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (selected) accent.copy(alpha = 0.12f) else Am.Card)
            .border(
                width = if (selected) 2.dp else 1.dp,
                color = if (selected) accent else Am.HomeLine.copy(alpha = 0.4f),
                shape = RoundedCornerShape(14.dp),
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 10.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(contentAlignment = Alignment.TopEnd) {
            EliteBadgePreview(
                preset = preset,
                size = 56.dp,
                shape = RoundedCornerShape(14.dp),
            )
            if (selected) {
                Box(
                    Modifier.size(16.dp)
                        .clip(CircleShape)
                        .background(accent)
                        .border(1.5.dp, Color(0xFF0B0D12), CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = "✓",
                        color = Color(0xFF0B0D12),
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                    )
                }
            }
        }
        Text(
            text = preset.label,
            color = if (selected) Am.Navy else Am.HomeMid,
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CustomLogoMaskedPreview(
    bitmap: ImageBitmap?,
    shape: LogoShape,
    paddingFraction: Float,
    tintHex: String?,
    size: Dp,
) {
    val clipShape = remember(shape) { LogoComposeShape(shape) }
    val normalizedTint = BrandingConfig.normalizeHex(tintHex)
    val filter = remember(normalizedTint) {
        normalizedTint?.let { ColorFilter.tint(parseComposeHex(it, Color.White)) }
    }
    Box(
        Modifier.size(size)
            .clip(clipShape)
            .background(Color(0xFF0B0D12))
            .border(1.5.dp, Am.HomeAccent.copy(alpha = 0.65f), clipShape),
        contentAlignment = Alignment.Center,
    ) {
        if (bitmap != null) {
            val padDp = size * BrandingConfig.clampPadding(paddingFraction)
            Image(
                bitmap = bitmap,
                contentDescription = "Custom logo preview",
                modifier = Modifier.fillMaxSize().padding(padDp),
                contentScale = ContentScale.Crop,
                colorFilter = filter,
            )
        } else {
            EliteBadgePreview(
                preset = AppIconPreset.ELITE_BADGE,
                size = size * 0.72f,
                shape = RoundedCornerShape(10.dp),
            )
        }
    }
}

@Composable
fun EliteBadgePreview(
    preset: AppIconPreset,
    size: Dp,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(16.dp),
) {
    val colors = remember(preset) { badgePaletteFor(preset) }
    Canvas(modifier.size(size).clip(shape)) {
        val sx = this.size.width / 108f
        val sy = this.size.height / 108f
        fun p(vararg coords: Float): Path {
            val path = Path()
            if (coords.size >= 2) {
                path.moveTo(coords[0] * sx, coords[1] * sy)
                var i = 2
                while (i + 1 < coords.size) {
                    path.lineTo(coords[i] * sx, coords[i + 1] * sy)
                    i += 2
                }
                path.close()
            }
            return path
        }
        drawRoundRect(
            color = colors.background,
            topLeft = Offset.Zero,
            size = Size(this.size.width, this.size.height),
            cornerRadius = CornerRadius(0f, 0f),
        )
        drawPath(
            path = p(54f, 12f, 94f, 54f, 54f, 96f, 14f, 54f),
            color = colors.facet.copy(alpha = 0.7f),
        )
        drawPath(p(19f, 35f, 27f, 31f, 27.5f, 36.5f, 21f, 40f), color = colors.wingPrimary)
        drawPath(p(20.5f, 43f, 28f, 39.5f, 28.5f, 45f, 22.5f, 48f), color = colors.wingSecondary)
        drawPath(p(89f, 35f, 81f, 31f, 80.5f, 36.5f, 87f, 40f), color = colors.wingPrimary)
        drawPath(p(87.5f, 43f, 80f, 39.5f, 79.5f, 45f, 85.5f, 48f), color = colors.wingSecondary)
        drawPath(p(54f, 20f, 80f, 29f, 77f, 61f, 54f, 87f, 31f, 61f, 28f, 29f), color = colors.shieldOuter)
        drawPath(p(54f, 23.5f, 76.5f, 31.5f, 73.8f, 59.5f, 54f, 82.5f, 34.2f, 59.5f, 31.5f, 31.5f), color = colors.shieldFill)
        drawPath(
            path = p(54f, 26f, 74f, 33f, 71.6f, 58.2f, 54f, 79f, 36.4f, 58.2f, 34f, 33f),
            color = colors.shieldBevel,
            style = Stroke(width = 1.2f * sx),
        )
        drawPath(p(54f, 21.2f, 56.1f, 23.1f, 54f, 25f, 51.9f, 23.1f), color = colors.highlight)
        drawPath(
            p(54f, 28f, 66.5f, 33.5f, 68.5f, 43f, 62.5f, 40.5f, 54f, 39f, 45.5f, 40.5f, 39.5f, 43f, 41.5f, 33.5f),
            color = colors.helmet,
        )
        drawPath(p(54f, 28f, 57.5f, 34.5f, 54f, 38.5f, 50.5f, 34.5f), color = colors.helmetShade)
        drawPath(p(39.5f, 44.5f, 45f, 45.5f, 46.5f, 51.5f, 41f, 49.5f), color = colors.helmetShade)
        drawPath(p(68.5f, 44.5f, 63f, 45.5f, 61.5f, 51.5f, 67f, 49.5f), color = colors.helmetShade)
        drawPath(p(42f, 41.5f, 54f, 39.8f, 66f, 41.5f, 64.5f, 45.8f, 54f, 44.2f, 43.5f, 45.8f), color = colors.visor)
        drawPath(p(44.5f, 42.3f, 54f, 40.9f, 63.5f, 42.3f, 62.8f, 43.8f, 54f, 42.6f, 45.2f, 43.8f), color = colors.highlight)
        drawPath(p(47.5f, 50f, 64.5f, 58.5f, 47.5f, 67f), color = colors.visor)
        drawPath(p(47.5f, 50f, 64.5f, 58.5f, 47.5f, 58.5f), color = colors.highlight)
        drawPath(p(44f, 69.5f, 54f, 74.8f, 64f, 69.5f, 64f, 72.4f, 54f, 77.8f, 44f, 72.4f), color = colors.stripeTop)
        drawPath(p(48f, 75.2f, 54f, 78.5f, 60f, 75.2f, 60f, 77.3f, 54f, 80.8f, 48f, 77.3f), color = colors.stripeBottom)
    }
}

private class LogoComposeShape(private val logoShape: LogoShape) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        val cx = w / 2f
        val cy = h / 2f
        return when (logoShape) {
            LogoShape.SQUARE -> Outline.Rounded(
                androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, CornerRadius(w * 0.14f, h * 0.14f)),
            )
            LogoShape.SQUIRCLE -> Outline.Rounded(
                androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, CornerRadius(w * 0.28f, h * 0.28f)),
            )
            LogoShape.CIRCLE -> Outline.Rounded(
                androidx.compose.ui.geometry.RoundRect(0f, 0f, w, h, CornerRadius(cx, cy)),
            )
            LogoShape.HEXAGON -> Outline.Generic(
                Path().apply {
                    val radius = minOf(cx, cy) * 0.98f
                    for (i in 0 until 6) {
                        val angle = (60.0 * i - 90.0) * (kotlin.math.PI / 180.0)
                        val x = cx + (radius * cos(angle)).toFloat()
                        val y = cy + (radius * sin(angle)).toFloat()
                        if (i == 0) moveTo(x, y) else lineTo(x, y)
                    }
                    close()
                },
            )
            LogoShape.SHIELD -> Outline.Generic(
                Path().apply {
                    moveTo(w * 0.50f, h * 0.04f)
                    lineTo(w * 0.92f, h * 0.18f)
                    lineTo(w * 0.87f, h * 0.63f)
                    lineTo(w * 0.50f, h * 0.96f)
                    lineTo(w * 0.13f, h * 0.63f)
                    lineTo(w * 0.08f, h * 0.18f)
                    close()
                },
            )
        }
    }
}

private fun parseComposeHex(hex: String, fallback: Color): Color {
    val normalized = BrandingConfig.normalizeHex(hex) ?: return fallback
    val raw = normalized.substring(1)
    val argb = when (raw.length) {
        6 -> (0xFF000000L or (raw.toLongOrNull(16) ?: return fallback))
        8 -> (raw.toLongOrNull(16) ?: return fallback)
        else -> return fallback
    }
    return Color(argb)
}
