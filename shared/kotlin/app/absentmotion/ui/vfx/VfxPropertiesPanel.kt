package app.absentmotion.ui.vfx

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import app.absentmotion.ui.theme.Am
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

private val SwatchPalette = listOf(
    0xFF4FB8FF.toInt(),
    0xFF5CE1C6.toInt(),
    0xFF9DE66B.toInt(),
    0xFFFFD65C.toInt(),
    0xFFFFB454.toInt(),
    0xFFFF8F66.toInt(),
    0xFFFF5A36.toInt(),
    0xFFF7A8C4.toInt(),
    0xFF9B7BFF.toInt(),
    0xFFF4F8FF.toInt(),
    0xFF9EA6B2.toInt(),
    0xFF3E434D.toInt(),
)

@Composable
fun VfxPropertiesPanel(
    state: VfxEditorState,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .background(Am.Panel)
            .padding(vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            VfxPropertyTab.entries.forEach { tab ->
                val selected = tab == state.activePropertyTab
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(7.dp))
                        .background(if (selected) Am.AccentDeep else Am.Field)
                        .border(1.dp, if (selected) Am.Accent else Am.Line, RoundedCornerShape(7.dp))
                        .clickable { state.activePropertyTab = tab }
                        .padding(horizontal = 9.dp, vertical = 5.dp),
                ) {
                    Text(
                        text = tab.label,
                        color = if (selected) Am.AccentGlow else Am.OnDarkDim,
                        fontSize = 11.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(Am.Line),
        )

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            when (state.activePropertyTab) {
                VfxPropertyTab.EMISSION -> EmissionSection(state)
                VfxPropertyTab.PARTICLES -> ParticlesSection(state)
                VfxPropertyTab.PHYSICS -> PhysicsSection(state)
                VfxPropertyTab.WIND -> WindSection(state)
                VfxPropertyTab.GRAVITY -> GravitySection(state)
                VfxPropertyTab.COLLISION -> CollisionSection(state)
                VfxPropertyTab.RENDERING -> RenderingSection(state)
                VfxPropertyTab.QUALITY -> QualitySection(state)
            }
        }
    }
}

@Composable
private fun EmissionSection(state: VfxEditorState) {
    VfxSectionLabel("Emitter Shape")
    VfxSegmentGrid(
        options = VfxEmitterKind.entries.map { it to it.label },
        selected = state.emitterType,
        columns = 3,
        onSelect = {
            state.emitterType = it
            state.markDirty()
            if (state.standalonePreview) state.generatePreviewParticles()
        },
    )
    VfxSliderRow("Rate", state.emissionRate, 5f, 400f, "${state.emissionRate.toInt()}/s") {
        state.emissionRate = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Burst Count", state.burstCount.toFloat(), 1f, 300f, "${state.burstCount}") {
        state.burstCount = it.toInt()
        state.markDirty()
    }
    VfxSliderRow("Emitter Radius", state.emitterRadius, 0.1f, 2.5f, "${formatFixed(state.emitterRadius, 2)} m") {
        state.emitterRadius = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Initial Speed", state.initialSpeed, 0f, 10f, "${formatFixed(state.initialSpeed, 1)} m/s") {
        state.initialSpeed = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Spread Angle", state.spreadAngleDeg, 0f, 180f, "${state.spreadAngleDeg.toInt()}°") {
        state.spreadAngleDeg = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Lifetime", state.lifetimeSec, 0.3f, 8f, "${formatFixed(state.lifetimeSec, 1)} s") {
        state.lifetimeSec = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
}

@Composable
private fun ParticlesSection(state: VfxEditorState) {
    VfxSectionLabel("Scale & Opacity")
    VfxSliderRow("Size Start", state.sizeStart, 0.02f, 0.6f, formatFixed(state.sizeStart, 2)) {
        state.sizeStart = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Size End", state.sizeEnd, 0.01f, 0.8f, formatFixed(state.sizeEnd, 2)) {
        state.sizeEnd = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Opacity Start", state.opacityStart, 0f, 1f, "${(state.opacityStart * 100).toInt()}%") {
        state.opacityStart = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Opacity End", state.opacityEnd, 0f, 1f, "${(state.opacityEnd * 100).toInt()}%") {
        state.opacityEnd = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSectionLabel("Primary Color")
    VfxColorSwatchRow(state.primaryColorArgb) {
        state.primaryColorArgb = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSectionLabel("Secondary Color")
    VfxColorSwatchRow(state.secondaryColorArgb) {
        state.secondaryColorArgb = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Glow", state.glowIntensity, 0f, 1.4f, "${(state.glowIntensity * 100).toInt()}%") {
        state.glowIntensity = it
        state.markDirty()
    }
    VfxSliderRow("Softness", state.softness, 0f, 1f, "${(state.softness * 100).toInt()}%") {
        state.softness = it
        state.markDirty()
    }
}

@Composable
private fun PhysicsSection(state: VfxEditorState) {
    VfxSectionLabel("Fluid & Field Dynamics")
    VfxSliderRow("Drag", state.drag, 0f, 2f, formatFixed(state.drag, 2)) {
        state.drag = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Viscosity", state.viscosity, 0f, 1f, formatFixed(state.viscosity, 2)) {
        state.viscosity = it
        state.markDirty()
    }
    VfxSliderRow("Temperature", state.temperature, 0f, 1.5f, formatFixed(state.temperature, 2)) {
        state.temperature = it
        state.markDirty()
    }
    VfxSliderRow("Buoyancy", state.buoyancy, -2f, 6f, formatFixed(state.buoyancy, 2)) {
        state.buoyancy = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Surface Tension", state.surfaceTension, 0f, 1f, formatFixed(state.surfaceTension, 2)) {
        state.surfaceTension = it
        state.markDirty()
    }
    VfxSliderRow("Vortex Spin", state.vortexStrength, -5f, 5f, formatFixed(state.vortexStrength, 2)) {
        state.vortexStrength = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
}

@Composable
private fun WindSection(state: VfxEditorState) {
    VfxSectionLabel("3D Wind Vector Field")
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .background(Am.PanelInset)
            .border(1.dp, Am.Line, RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        VfxWindCompass(
            angleDeg = state.windDirection,
            strength = state.windSpeed,
            modifier = Modifier.size(48.dp),
        )
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Azimuth ${state.windDirection.toInt()}°",
                color = Am.OnDark,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                text = "${formatFixed(state.windSpeed, 1)} m/s base · gust ${(state.windGust * 100).toInt()}%",
                color = Am.OnDarkDim,
                fontSize = 10.sp,
            )
        }
    }
    VfxSliderRow("Wind Speed", state.windSpeed, 0f, 8f, "${formatFixed(state.windSpeed, 1)} m/s") {
        state.windSpeed = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Direction", state.windDirection, 0f, 360f, "${state.windDirection.toInt()}°") {
        state.windDirection = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Gustiness", state.windGust, 0f, 1f, "${(state.windGust * 100).toInt()}%") {
        state.windGust = it
        state.markDirty()
    }
    VfxSliderRow("Turbulence", state.turbulence, 0f, 4f, formatFixed(state.turbulence, 2)) {
        state.turbulence = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Noise Freq", state.turbulenceFreq, 0.1f, 3f, formatFixed(state.turbulenceFreq, 2)) {
        state.turbulenceFreq = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
}

@Composable
private fun GravitySection(state: VfxEditorState) {
    VfxSectionLabel("Quick Presets")
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        listOf(
            "Zero-G" to 0f,
            "Moon" to -1.62f,
            "Earth" to -9.81f,
            "Heavy" to -20f,
        ).forEach { (label, g) ->
            val selected = kotlin.math.abs(state.gravity - g) < 0.2f
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(7.dp))
                    .background(if (selected) Am.AccentDeep else Am.Field)
                    .border(1.dp, if (selected) Am.Accent else Am.Line, RoundedCornerShape(7.dp))
                    .clickable {
                        state.gravity = g
                        state.markDirty()
                        if (state.standalonePreview) state.generatePreviewParticles()
                    }
                    .padding(vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = label,
                    color = if (selected) Am.AccentGlow else Am.OnDarkDim,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
    VfxSliderRow("Gravity Y", state.gravity, -24f, 12f, "${formatFixed(state.gravity, 2)} m/s²") {
        state.gravity = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Gravity X", state.gravityX, -10f, 10f, "${formatFixed(state.gravityX, 2)} m/s²") {
        state.gravityX = it
        state.markDirty()
    }
    VfxSliderRow("Gravity Z", state.gravityZ, -10f, 10f, "${formatFixed(state.gravityZ, 2)} m/s²") {
        state.gravityZ = it
        state.markDirty()
    }
}

@Composable
private fun CollisionSection(state: VfxEditorState) {
    VfxSectionLabel("World Colliders")
    VfxToggleRow("Enable Collision", "Floor plane & active shapes", state.collisionEnabled) {
        state.collisionEnabled = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Floor Bounce", state.floorBounce, 0f, 1f, "${(state.floorBounce * 100).toInt()}%") {
        state.floorBounce = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxSliderRow("Floor Friction", state.floorFriction, 0f, 1f, "${(state.floorFriction * 100).toInt()}%") {
        state.floorFriction = it
        state.markDirty()
        if (state.standalonePreview) state.generatePreviewParticles()
    }
    VfxToggleRow("Sphere Obstacle", "Central deflection sphere", state.sphereColliderEnabled) {
        state.sphereColliderEnabled = it
        state.markDirty()
    }
    VfxSliderRow("Sphere Radius", state.sphereColliderRadius, 0.2f, 2f, "${formatFixed(state.sphereColliderRadius, 2)} m") {
        state.sphereColliderRadius = it
        state.markDirty()
    }
}

@Composable
private fun RenderingSection(state: VfxEditorState) {
    VfxSectionLabel("Blend Mode")
    VfxSegmentGrid(
        options = VfxBlendMode.entries.map { it to it.label },
        selected = state.blendMode,
        columns = 2,
        onSelect = {
            state.blendMode = it
            state.markDirty()
        },
    )
    VfxSectionLabel("Viewport Overlays")
    VfxToggleRow("Depth Sort", "Back-to-front alpha blending", state.depthSort) { state.depthSort = it }
    VfxToggleRow("Motion Blur", "Velocity streak approximation", state.motionBlur) { state.motionBlur = it }
    VfxToggleRow("Show Floor Grid", "Perspective reference grid", state.showGrid) { state.showGrid = it }
    VfxToggleRow("Show Gizmo", "Axis & emitter shape overlay", state.showGizmo) { state.showGizmo = it }
    VfxToggleRow("Show Bounds", "Simulation container wireframe", state.showBounds) { state.showBounds = it }
}

@Composable
private fun QualitySection(state: VfxEditorState) {
    VfxSectionLabel("Quality Profile")
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        VfxQualityTier.entries.forEach { tier ->
            val selected = tier == state.qualityProfile
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(9.dp))
                    .background(if (selected) Am.Chosen else Am.PanelInset)
                    .border(if (selected) 1.5.dp else 1.dp, if (selected) Am.Accent else Am.Line, RoundedCornerShape(9.dp))
                    .clickable { state.selectQuality(tier) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column {
                    Text(
                        text = tier.label,
                        color = if (selected) Am.AccentGlow else Am.OnDark,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        text = "${tier.maxParticles} pts · ${tier.substeps} substeps · grid ${tier.fluidGridLabel}",
                        color = Am.OnDarkDim,
                        fontSize = 10.sp,
                    )
                }
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(5.dp))
                        .background(Am.Well)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                ) {
                    Text(
                        text = "${tier.memoryBudgetMb.toInt()} MB",
                        color = if (selected) Am.Accent else Am.Caption,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }

    VfxSectionLabel("Memory Budget")
    val ratio = (state.memoryUsedMb / state.memoryBudgetMb.coerceAtLeast(0.1f)).coerceIn(0f, 1f)
    val barColor = when {
        ratio >= 0.85f -> Am.Warning
        ratio >= 0.6f -> Am.Gold
        else -> Am.LayerBar
    }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(9.dp))
            .background(Am.PanelInset)
            .border(1.dp, Am.Line, RoundedCornerShape(9.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Cache & Buffers",
                color = Am.OnDarkDim,
                fontSize = 10.sp,
            )
            Text(
                text = "${formatFixed(state.memoryUsedMb, 1)} / ${formatFixed(state.memoryBudgetMb, 0)} MB",
                color = Am.OnDark,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(Am.Well),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(ratio.coerceAtLeast(0.03f))
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(3.dp))
                    .background(barColor),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "Backend: ${state.actualBackendLabel}",
                color = Am.Caption,
                fontSize = 10.sp,
            )
            Text(
                text = "Active: ${state.actualQualityLabel}",
                color = Am.AccentLit,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun VfxSectionLabel(text: String) {
    Text(
        text = text.uppercase(),
        color = Am.Faint,
        fontSize = 10.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = 0.8.sp,
    )
}

@Composable
private fun VfxSliderRow(
    label: String,
    value: Float,
    min: Float,
    max: Float,
    valueText: String,
    onChange: (Float) -> Unit,
) {
    var widthPx by remember { mutableIntStateOf(1) }
    val fraction = ((value - min) / (max - min).coerceAtLeast(0.0001f)).coerceIn(0f, 1f)
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(text = label, color = Am.OnDarkDim, fontSize = 11.sp)
            Text(
                text = valueText,
                color = Am.OnDark,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(22.dp)
                .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
                .pointerInput(min, max) {
                    detectTapGestures { offset ->
                        val f = (offset.x / widthPx.toFloat()).coerceIn(0f, 1f)
                        onChange(min + (max - min) * f)
                    }
                }
                .pointerInput(min, max) {
                    detectHorizontalDragGestures { change, _ ->
                        change.consume()
                        val f = (change.position.x / widthPx.toFloat()).coerceIn(0f, 1f)
                        onChange(min + (max - min) * f)
                    }
                },
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Am.Well),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(Am.Accent),
            )
            val thumbBias = (fraction * (widthPx - 14)).coerceAtLeast(0f)
            Canvas(modifier = Modifier.fillMaxWidth().height(16.dp)) {
                val x = (thumbBias + 7f).coerceIn(7f, size.width - 7f)
                drawCircle(color = Am.Deepest, radius = 7.dp.toPx(), center = Offset(x, size.height * 0.5f))
                drawCircle(color = Am.Thumb, radius = 5.5f.dp.toPx(), center = Offset(x, size.height * 0.5f))
            }
        }
    }
}

@Composable
private fun VfxToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(Am.PanelInset)
            .border(1.dp, Am.Line, RoundedCornerShape(8.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, color = Am.OnDark, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            Text(text = subtitle, color = Am.Faint, fontSize = 9.sp)
        }
        Spacer(Modifier.width(8.dp))
        Box(
            modifier = Modifier
                .width(34.dp)
                .height(18.dp)
                .clip(RoundedCornerShape(9.dp))
                .background(if (checked) Am.Accent else Am.Well)
                .padding(2.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(14.dp)
                    .clip(CircleShape)
                    .background(if (checked) Am.OnAccent else Am.Caption),
            )
        }
    }
}

@Composable
private fun <T> VfxSegmentGrid(
    options: List<Pair<T, String>>,
    selected: T,
    columns: Int,
    onSelect: (T) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
        options.chunked(columns).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
            ) {
                rowItems.forEach { (value, label) ->
                    val isSel = value == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(7.dp))
                            .background(if (isSel) Am.AccentDeep else Am.Field)
                            .border(1.dp, if (isSel) Am.Accent else Am.Line, RoundedCornerShape(7.dp))
                            .clickable { onSelect(value) }
                            .padding(vertical = 6.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = label,
                            color = if (isSel) Am.AccentGlow else Am.OnDarkDim,
                            fontSize = 10.sp,
                            fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Medium,
                        )
                    }
                }
                repeat(columns - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun VfxColorSwatchRow(
    selectedArgb: Int,
    onSelect: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        SwatchPalette.forEach { argb ->
            val isSel = argb == selectedArgb
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(argb))
                    .border(
                        width = if (isSel) 2.dp else 1.dp,
                        color = if (isSel) Am.OnDark else Am.Line,
                        shape = CircleShape,
                    )
                    .clickable { onSelect(argb) },
            )
        }
    }
}

@Composable
private fun VfxWindCompass(
    angleDeg: Float,
    strength: Float,
    modifier: Modifier = Modifier,
) {
    val ring = Am.Line
    val tick = Am.Faint
    val arrow = Am.Gold
    Canvas(modifier = modifier) {
        val cx = size.width * 0.5f
        val cy = size.height * 0.5f
        val r = size.minDimension * 0.44f
        drawCircle(color = ring, radius = r, center = Offset(cx, cy), style = Stroke(width = 1.5f.dp.toPx()))
        drawCircle(color = tick, radius = 2.dp.toPx(), center = Offset(cx, cy))
        val rad = (angleDeg * PI / 180.0).toFloat()
        val len = r * (0.35f + (strength / 8f).coerceIn(0f, 1f) * 0.55f)
        val ex = cx + cos(rad) * len
        val ey = cy + sin(rad) * len
        drawLine(color = arrow, start = Offset(cx, cy), end = Offset(ex, ey), strokeWidth = 2.2f.dp.toPx(), cap = StrokeCap.Round)
        drawCircle(color = arrow, radius = 2.8f.dp.toPx(), center = Offset(ex, ey))
    }
}
