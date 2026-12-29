package app.absentmotion.ui.vfx

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.ui.theme.Am
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

private class ProjectionScratch {
    var outX: Float = 0f
    var outY: Float = 0f
    var outDepth: Float = 0f
    var order: IntArray = IntArray(0)
    var depths: FloatArray = FloatArray(0)
    var sx: FloatArray = FloatArray(0)
    var sy: FloatArray = FloatArray(0)
    var sr: FloatArray = FloatArray(0)

    fun ensureCapacity(count: Int) {
        if (order.size < count) {
            order = IntArray(count)
            depths = FloatArray(count)
            sx = FloatArray(count)
            sy = FloatArray(count)
            sr = FloatArray(count)
        }
    }
}

@Composable
fun VfxViewport3D(
    state: VfxEditorState,
    modifier: Modifier = Modifier,
) {
    val scratch = remember { ProjectionScratch() }
    val bgCenter = Am.PreviewBg
    val bgEdge = Am.Deepest
    val gridMinor = Am.Line.copy(alpha = 0.65f)
    val gridMajor = Am.FieldHi.copy(alpha = 0.85f)
    val axisX = Am.Warning
    val axisY = Am.LayerBar
    val axisZ = Am.Cool
    val gizmoColor = Am.Accent.copy(alpha = 0.85f)
    val colliderColor = Am.Cool.copy(alpha = 0.45f)
    val windColor = Am.Gold.copy(alpha = 0.78f)
    val revision = state.renderRevision

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(bgEdge)
            .border(1.dp, Am.Line, RoundedCornerShape(10.dp)),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(state) {
                    detectTapGestures(onDoubleTap = { state.resetCamera() })
                }
                .pointerInput(state) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        if (zoom != 1f) {
                            state.cameraZoom = (state.cameraZoom * zoom).coerceIn(0.35f, 3.5f)
                            state.cameraPanX = (state.cameraPanX + pan.x * 0.005f).coerceIn(-3f, 3f)
                            state.cameraPanY = (state.cameraPanY - pan.y * 0.005f).coerceIn(-3f, 3f)
                        } else {
                            state.cameraYawDeg = (state.cameraYawDeg + pan.x * 0.45f) % 360f
                            state.cameraPitchDeg = (state.cameraPitchDeg + pan.y * 0.35f).coerceIn(-65f, 82f)
                        }
                    }
                },
        ) {
            revision.hashCode()
            val w = size.width
            val h = size.height
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(bgCenter, bgEdge),
                    center = Offset(w * 0.5f, h * 0.46f),
                    radius = max(w, h) * 0.78f,
                ),
            )

            val yawRad = (state.cameraYawDeg * PI / 180.0).toFloat()
            val pitchRad = (state.cameraPitchDeg * PI / 180.0).toFloat()
            val cosY = cos(yawRad)
            val sinY = sin(yawRad)
            val cosP = cos(pitchRad)
            val sinP = sin(pitchRad)
            val camDist = 6.2f / state.cameraZoom.coerceAtLeast(0.25f)
            val focal = minOf(w, h) * 0.92f
            val targetX = state.cameraPanX
            val targetY = 0.85f + state.cameraPanY
            val cx = w * 0.5f
            val cy = h * 0.54f

            fun project(px: Float, py: Float, pz: Float): Boolean {
                val dx = px - targetX
                val dy = py - targetY
                val dz = pz
                val rx = dx * cosY - dz * sinY
                val rz0 = dx * sinY + dz * cosY
                val ry = dy * cosP - rz0 * sinP
                val rz = dy * sinP + rz0 * cosP + camDist
                if (rz <= 0.25f) return false
                val inv = focal / rz
                scratch.outX = cx + rx * inv
                scratch.outY = cy - ry * inv
                scratch.outDepth = rz
                return true
            }

            if (state.showGrid) {
                val extent = 4
                for (i in -extent..extent) {
                    val col = if (i == 0) gridMajor else gridMinor
                    val strokeW = if (i == 0) 1.5f else 1f
                    drawProjectedLine(
                        i.toFloat(), 0f, -extent.toFloat(),
                        i.toFloat(), 0f, extent.toFloat(),
                        col, strokeW, scratch, ::project,
                    )
                    drawProjectedLine(
                        -extent.toFloat(), 0f, i.toFloat(),
                        extent.toFloat(), 0f, i.toFloat(),
                        col, strokeW, scratch, ::project,
                    )
                }
            }

            if (state.showGizmo) {
                val axisLen = 1.25f
                drawProjectedLine(0f, 0.01f, 0f, axisLen, 0.01f, 0f, axisX, 2.2f, scratch, ::project)
                drawProjectedLine(0f, 0.01f, 0f, 0f, axisLen, 0f, axisY, 2.2f, scratch, ::project)
                drawProjectedLine(0f, 0.01f, 0f, 0f, 0.01f, axisLen, axisZ, 2.2f, scratch, ::project)

                drawEmitterGizmo(state.emitterType, state.emitterRadius, gizmoColor, scratch, ::project)

                if (state.windSpeed > 0.1f) {
                    val wr = (state.windDirection * PI / 180.0).toFloat()
                    val len = (0.6f + state.windSpeed * 0.22f).coerceAtMost(2.2f)
                    val sx0 = -2.2f
                    val sz0 = 2.2f
                    val ex0 = sx0 + cos(wr) * len
                    val ez0 = sz0 + sin(wr) * len
                    drawProjectedLine(sx0, 0.08f, sz0, ex0, 0.08f, ez0, windColor, 2.2f, scratch, ::project)
                }
            }

            if (state.collisionEnabled && state.sphereColliderEnabled) {
                drawWireRing(0f, state.sphereColliderRadius, 0f, state.sphereColliderRadius, 0, colliderColor, scratch, ::project)
                drawWireRing(0f, state.sphereColliderRadius, 0f, state.sphereColliderRadius, 1, colliderColor, scratch, ::project)
                drawWireRing(0f, state.sphereColliderRadius, 0f, state.sphereColliderRadius, 2, colliderColor, scratch, ::project)
            }

            if (state.showBounds) {
                drawWireBox(0f, 1.5f, 0f, 2.2f, 1.5f, 2.2f, gizmoColor.copy(alpha = 0.32f), scratch, ::project)
            }

            val data = state.particleSnapshot
            val stride = state.particleStride
            val total = minOf(state.particleCount, data.size / stride)
            if (total > 0) {
                scratch.ensureCapacity(total)
                var visible = 0
                for (i in 0 until total) {
                    val idx = i * stride
                    if (project(data[idx], data[idx + 1], data[idx + 2])) {
                        scratch.order[visible] = idx
                        scratch.depths[visible] = scratch.outDepth
                        scratch.sx[visible] = scratch.outX
                        scratch.sy[visible] = scratch.outY
                        scratch.sr[visible] = (data[idx + 3] * focal / scratch.outDepth).coerceIn(1.2f, 44f)
                        visible += 1
                    }
                }
                if (state.depthSort && visible > 1) {
                    quickSortBackToFront(scratch, 0, visible - 1)
                }
                val glow = state.glowIntensity.coerceIn(0f, 1.5f)
                val composeBlend = when (state.blendMode) {
                    VfxBlendMode.ADDITIVE -> BlendMode.Plus
                    VfxBlendMode.SCREEN -> BlendMode.Screen
                    VfxBlendMode.MULTIPLY -> BlendMode.Multiply
                    VfxBlendMode.NORMAL -> BlendMode.SrcOver
                }
                for (k in 0 until visible) {
                    val idx = scratch.order[k]
                    val a = data[idx + 7].coerceIn(0f, 1f)
                    if (a <= 0.01f) continue
                    val r = data[idx + 4].coerceIn(0f, 1f)
                    val g = data[idx + 5].coerceIn(0f, 1f)
                    val b = data[idx + 6].coerceIn(0f, 1f)
                    val px = scratch.sx[k]
                    val py = scratch.sy[k]
                    val rad = scratch.sr[k]
                    val baseColor = Color(r, g, b, a)
                    if (glow > 0.05f && rad > 1.8f) {
                        val haloR = rad * (1.7f + glow * 1.1f)
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(baseColor.copy(alpha = (a * 0.45f * glow).coerceIn(0f, 0.7f)), Color.Transparent),
                                center = Offset(px, py),
                                radius = haloR,
                            ),
                            radius = haloR,
                            center = Offset(px, py),
                            blendMode = composeBlend,
                        )
                    }
                    drawCircle(
                        color = baseColor,
                        radius = rad,
                        center = Offset(px, py),
                        blendMode = composeBlend,
                    )
                }
            }
        }

        VfxStatusChip(
            state = state,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp),
        )

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp),
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            VfxViewportTogglePill("Grid", state.showGrid) { state.showGrid = !state.showGrid }
            VfxViewportTogglePill("Gizmo", state.showGizmo) { state.showGizmo = !state.showGizmo }
            VfxViewportTogglePill("Reset", false) { state.resetCamera() }
        }

        Row(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 8.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(Am.TopBar.copy(alpha = 0.86f))
                .border(1.dp, Am.Line, RoundedCornerShape(20.dp))
                .padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(26.dp)
                    .clip(CircleShape)
                    .background(Am.Button)
                    .clickable { state.resetSimulation() },
                contentAlignment = Alignment.Center,
            ) {
                VfxResetGlyph(Am.OnDark, Modifier.size(12.dp))
            }
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(Am.Accent)
                    .clickable { state.togglePlay() },
                contentAlignment = Alignment.Center,
            ) {
                if (state.playing) {
                    VfxPauseGlyph(Am.OnAccent, Modifier.size(11.dp))
                } else {
                    VfxPlayGlyph(Am.OnAccent, Modifier.size(11.dp))
                }
            }
            Text(
                text = formatTimecode(state.currentMs),
                color = Am.OnDark,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
            )
            Text(
                text = "Orbit · Pinch",
                color = Am.Faint,
                fontSize = 10.sp,
            )
        }
    }
}

@Composable
private fun VfxStatusChip(
    state: VfxEditorState,
    modifier: Modifier = Modifier,
) {
    val isCpu = state.actualBackendLabel.contains("CPU", ignoreCase = true)
    val badgeDot = if (isCpu) Am.Gold else Am.LayerBar
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Am.TopBar.copy(alpha = 0.86f))
            .border(1.dp, Am.Line, RoundedCornerShape(8.dp))
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(badgeDot),
        )
        Text(
            text = state.actualBackendLabel,
            color = Am.OnDark,
            fontSize = 10.sp,
            fontWeight = FontWeight.SemiBold,
        )
        Text(
            text = "·",
            color = Am.Faint,
            fontSize = 10.sp,
        )
        Text(
            text = state.actualQualityLabel,
            color = Am.AccentLit,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
        Text(
            text = "·",
            color = Am.Faint,
            fontSize = 10.sp,
        )
        Text(
            text = "${state.fps.toInt()} fps",
            color = Am.Caption,
            fontSize = 10.sp,
        )
        Text(
            text = "·",
            color = Am.Faint,
            fontSize = 10.sp,
        )
        Text(
            text = "${state.particleCount}/${state.maxParticles}",
            color = Am.OnDarkDim,
            fontSize = 10.sp,
        )
    }
}

@Composable
private fun VfxViewportTogglePill(
    label: String,
    active: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(6.dp))
            .background(if (active) Am.AccentDeep else Am.TopBar.copy(alpha = 0.82f))
            .border(1.dp, if (active) Am.Accent else Am.Line, RoundedCornerShape(6.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 7.dp, vertical = 4.dp),
    ) {
        Text(
            text = label,
            color = if (active) Am.AccentGlow else Am.OnDarkDim,
            fontSize = 10.sp,
            fontWeight = FontWeight.Medium,
        )
    }
}

private inline fun DrawScope.drawProjectedLine(
    x0: Float,
    y0: Float,
    z0: Float,
    x1: Float,
    y1: Float,
    z1: Float,
    color: Color,
    strokeWidth: Float,
    scratch: ProjectionScratch,
    project: (Float, Float, Float) -> Boolean,
) {
    if (!project(x0, y0, z0)) return
    val ax = scratch.outX
    val ay = scratch.outY
    if (!project(x1, y1, z1)) return
    drawLine(
        color = color,
        start = Offset(ax, ay),
        end = Offset(scratch.outX, scratch.outY),
        strokeWidth = strokeWidth,
        cap = StrokeCap.Round,
    )
}

private inline fun DrawScope.drawWireRing(
    cx: Float,
    cy: Float,
    cz: Float,
    radius: Float,
    plane: Int,
    color: Color,
    scratch: ProjectionScratch,
    project: (Float, Float, Float) -> Boolean,
) {
    val segs = 24
    for (i in 0 until segs) {
        val a0 = i * (2f * PI.toFloat() / segs)
        val a1 = (i + 1) * (2f * PI.toFloat() / segs)
        val c0 = cos(a0) * radius
        val s0 = sin(a0) * radius
        val c1 = cos(a1) * radius
        val s1 = sin(a1) * radius
        when (plane) {
            0 -> drawProjectedLine(cx + c0, cy, cz + s0, cx + c1, cy, cz + s1, color, 1.3f, scratch, project)
            1 -> drawProjectedLine(cx + c0, cy + s0, cz, cx + c1, cy + s1, cz, color, 1.3f, scratch, project)
            else -> drawProjectedLine(cx, cy + c0, cz + s0, cx, cy + c1, cz + s1, color, 1.3f, scratch, project)
        }
    }
}

private inline fun DrawScope.drawWireBox(
    cx: Float,
    cy: Float,
    cz: Float,
    hx: Float,
    hy: Float,
    hz: Float,
    color: Color,
    scratch: ProjectionScratch,
    project: (Float, Float, Float) -> Boolean,
) {
    val x0 = cx - hx
    val x1 = cx + hx
    val y0 = cy - hy
    val y1 = cy + hy
    val z0 = cz - hz
    val z1 = cz + hz
    drawProjectedLine(x0, y0, z0, x1, y0, z0, color, 1.2f, scratch, project)
    drawProjectedLine(x1, y0, z0, x1, y0, z1, color, 1.2f, scratch, project)
    drawProjectedLine(x1, y0, z1, x0, y0, z1, color, 1.2f, scratch, project)
    drawProjectedLine(x0, y0, z1, x0, y0, z0, color, 1.2f, scratch, project)
    drawProjectedLine(x0, y1, z0, x1, y1, z0, color, 1.2f, scratch, project)
    drawProjectedLine(x1, y1, z0, x1, y1, z1, color, 1.2f, scratch, project)
    drawProjectedLine(x1, y1, z1, x0, y1, z1, color, 1.2f, scratch, project)
    drawProjectedLine(x0, y1, z1, x0, y1, z0, color, 1.2f, scratch, project)
    drawProjectedLine(x0, y0, z0, x0, y1, z0, color, 1.2f, scratch, project)
    drawProjectedLine(x1, y0, z0, x1, y1, z0, color, 1.2f, scratch, project)
    drawProjectedLine(x1, y0, z1, x1, y1, z1, color, 1.2f, scratch, project)
    drawProjectedLine(x0, y0, z1, x0, y1, z1, color, 1.2f, scratch, project)
}

private inline fun DrawScope.drawEmitterGizmo(
    kind: VfxEmitterKind,
    radius: Float,
    color: Color,
    scratch: ProjectionScratch,
    project: (Float, Float, Float) -> Boolean,
) {
    when (kind) {
        VfxEmitterKind.POINT -> {
            drawProjectedLine(-0.18f, 0.35f, 0f, 0.18f, 0.35f, 0f, color, 1.8f, scratch, project)
            drawProjectedLine(0f, 0.17f, 0f, 0f, 0.53f, 0f, color, 1.8f, scratch, project)
            drawProjectedLine(0f, 0.35f, -0.18f, 0f, 0.35f, 0.18f, color, 1.8f, scratch, project)
        }
        VfxEmitterKind.LINE -> {
            drawProjectedLine(-radius * 1.6f, 1.8f, 0f, radius * 1.6f, 1.8f, 0f, color, 2f, scratch, project)
        }
        VfxEmitterKind.SPHERE -> {
            drawWireRing(0f, 0.9f, 0f, radius, 0, color, scratch, project)
            drawWireRing(0f, 0.9f, 0f, radius, 1, color, scratch, project)
        }
        VfxEmitterKind.BOX -> {
            drawWireBox(0f, 1.2f, 0f, radius * 1.6f, 0.35f, radius * 1.6f, color, scratch, project)
        }
        VfxEmitterKind.CONE -> {
            drawWireRing(0f, 0.85f, 0f, radius * 0.7f, 0, color, scratch, project)
            drawProjectedLine(0f, 0.05f, 0f, radius * 0.7f, 0.85f, 0f, color, 1.3f, scratch, project)
            drawProjectedLine(0f, 0.05f, 0f, -radius * 0.7f, 0.85f, 0f, color, 1.3f, scratch, project)
            drawProjectedLine(0f, 0.05f, 0f, 0f, 0.85f, radius * 0.7f, color, 1.3f, scratch, project)
            drawProjectedLine(0f, 0.05f, 0f, 0f, 0.85f, -radius * 0.7f, color, 1.3f, scratch, project)
        }
        VfxEmitterKind.RING -> {
            drawWireRing(0f, 0.12f, 0f, radius, 0, color, scratch, project)
        }
    }
}

private fun quickSortBackToFront(s: ProjectionScratch, low: Int, high: Int) {
    var i = low
    var j = high
    val pivot = s.depths[(low + high) ushr 1]
    while (i <= j) {
        while (s.depths[i] > pivot) i++
        while (s.depths[j] < pivot) j--
        if (i <= j) {
            val td = s.depths[i]; s.depths[i] = s.depths[j]; s.depths[j] = td
            val to = s.order[i]; s.order[i] = s.order[j]; s.order[j] = to
            val tx = s.sx[i]; s.sx[i] = s.sx[j]; s.sx[j] = tx
            val ty = s.sy[i]; s.sy[i] = s.sy[j]; s.sy[j] = ty
            val tr = s.sr[i]; s.sr[i] = s.sr[j]; s.sr[j] = tr
            i++
            j--
        }
    }
    if (low < j) quickSortBackToFront(s, low, j)
    if (i < high) quickSortBackToFront(s, i, high)
}

@Composable
internal fun VfxPlayGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val path = Path().apply {
            moveTo(w * 0.22f, h * 0.14f)
            lineTo(w * 0.88f, h * 0.5f)
            lineTo(w * 0.22f, h * 0.86f)
            close()
        }
        drawPath(path, color = color)
    }
}

@Composable
internal fun VfxPauseGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRect(color = color, topLeft = Offset(w * 0.2f, h * 0.14f), size = androidx.compose.ui.geometry.Size(w * 0.22f, h * 0.72f))
        drawRect(color = color, topLeft = Offset(w * 0.58f, h * 0.14f), size = androidx.compose.ui.geometry.Size(w * 0.22f, h * 0.72f))
    }
}

@Composable
internal fun VfxResetGlyph(color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        drawRect(color = color, topLeft = Offset(w * 0.14f, h * 0.18f), size = androidx.compose.ui.geometry.Size(w * 0.16f, h * 0.64f))
        val path = Path().apply {
            moveTo(w * 0.86f, h * 0.18f)
            lineTo(w * 0.34f, h * 0.5f)
            lineTo(w * 0.86f, h * 0.82f)
            close()
        }
        drawPath(path, color = color)
    }
}
