package app.absentmotion.vfx.physics

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.sqrt

enum class WindMode {
    DIRECTIONAL,
    RADIAL,
    VORTEX,
    TURBULENT,
}

enum class WindZoneShape {
    AABB,
    SPHERE,
}

data class WindZone(
    val id: String,
    val shape: WindZoneShape = WindZoneShape.SPHERE,
    val centerX: Float = 0f,
    val centerY: Float = 0f,
    val centerZ: Float = 0f,
    val halfExtentX: Float = 1f,
    val halfExtentY: Float = 1f,
    val halfExtentZ: Float = 1f,
    val radius: Float = 2f,
    val falloff: Float = 0.5f,
    val mode: WindMode = WindMode.DIRECTIONAL,
    val dirX: Float = 1f,
    val dirY: Float = 0f,
    val dirZ: Float = 0f,
    val speed: Float = 2f,
    val strength: Float = 1f,
)

data class WindOccluder(
    val centerX: Float,
    val centerY: Float,
    val centerZ: Float,
    val radius: Float,
    val attenuation: Float = 0.75f,
)

data class WindConfig(
    val mode: WindMode = WindMode.DIRECTIONAL,
    val dirX: Float = 1f,
    val dirY: Float = 0f,
    val dirZ: Float = 0f,
    val speed: Float = 0f,
    val acceleration: Float = 0f,
    val gustAmplitude: Float = 0f,
    val gustFrequency: Float = 0.5f,
    val turbulenceStrength: Float = 0f,
    val turbulenceFrequency: Float = 0.6f,
    val turbulenceOctaves: Int = 2,
    val originX: Float = 0f,
    val originY: Float = 0f,
    val originZ: Float = 0f,
    val vortexAxisX: Float = 0f,
    val vortexAxisY: Float = 1f,
    val vortexAxisZ: Float = 0f,
    val inwardPull: Float = 0.25f,
    val zones: List<WindZone> = emptyList(),
    val occluders: List<WindOccluder> = emptyList(),
)

class WindField3D(var config: WindConfig = WindConfig()) {
    private val curlScratch = FloatArray(3)
    private val sampleScratch = FloatArray(3)

    private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
        if (edge1 <= edge0) return if (x >= edge1) 1f else 0f
        val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }

    private fun evaluateMode(
        mode: WindMode,
        x: Float,
        y: Float,
        z: Float,
        timeSec: Float,
        dirX: Float,
        dirY: Float,
        dirZ: Float,
        originX: Float,
        originY: Float,
        originZ: Float,
        axisX: Float,
        axisY: Float,
        axisZ: Float,
        inwardPull: Float,
        speed: Float,
        turbFreq: Float,
        turbOctaves: Int,
        out: FloatArray,
        offset: Int,
    ) {
        when (mode) {
            WindMode.DIRECTIONAL -> {
                val len = sqrt(dirX * dirX + dirY * dirY + dirZ * dirZ)
                val nx = if (len > 1e-6f) dirX / len else 1f
                val ny = if (len > 1e-6f) dirY / len else 0f
                val nz = if (len > 1e-6f) dirZ / len else 0f
                out[offset] = nx * speed
                out[offset + 1] = ny * speed
                out[offset + 2] = nz * speed
            }
            WindMode.RADIAL -> {
                val dx = x - originX
                val dy = y - originY
                val dz = z - originZ
                val dist = sqrt(dx * dx + dy * dy + dz * dz)
                if (dist > 1e-5f) {
                    val inv = speed / dist
                    out[offset] = dx * inv
                    out[offset + 1] = dy * inv
                    out[offset + 2] = dz * inv
                } else {
                    out[offset] = 0f
                    out[offset + 1] = 0f
                    out[offset + 2] = 0f
                }
            }
            WindMode.VORTEX -> {
                val aLen = sqrt(axisX * axisX + axisY * axisY + axisZ * axisZ)
                val ax = if (aLen > 1e-6f) axisX / aLen else 0f
                val ay = if (aLen > 1e-6f) axisY / aLen else 1f
                val az = if (aLen > 1e-6f) axisZ / aLen else 0f
                val rx = x - originX
                val ry = y - originY
                val rz = z - originZ
                val proj = rx * ax + ry * ay + rz * az
                val radX = rx - ax * proj
                val radY = ry - ay * proj
                val radZ = rz - az * proj
                val rLen = sqrt(radX * radX + radY * radY + radZ * radZ)
                if (rLen > 1e-5f) {
                    val invR = 1f / rLen
                    val nx = radX * invR
                    val ny = radY * invR
                    val nz = radZ * invR
                    val tx = ay * nz - az * ny
                    val ty = az * nx - ax * nz
                    val tz = ax * ny - ay * nx
                    out[offset] = (tx - nx * inwardPull) * speed
                    out[offset + 1] = (ty - ny * inwardPull) * speed
                    out[offset + 2] = (tz - nz * inwardPull) * speed
                } else {
                    out[offset] = 0f
                    out[offset + 1] = 0f
                    out[offset + 2] = 0f
                }
            }
            WindMode.TURBULENT -> {
                ProceduralNoise3D.curlInto(x, y, z, timeSec, turbFreq, turbOctaves, out, offset)
                out[offset] *= speed
                out[offset + 1] *= speed
                out[offset + 2] *= speed
            }
        }
    }

    private fun zoneWeight(zone: WindZone, x: Float, y: Float, z: Float): Float {
        val dx = x - zone.centerX
        val dy = y - zone.centerY
        val dz = z - zone.centerZ
        val fall = zone.falloff.coerceIn(0f, 1f)
        return when (zone.shape) {
            WindZoneShape.SPHERE -> {
                val r = zone.radius.coerceAtLeast(1e-4f)
                val dist = sqrt(dx * dx + dy * dy + dz * dz)
                if (dist >= r) return 0f
                val inner = r * (1f - fall)
                if (dist <= inner) 1f else 1f - smoothstep(inner, r, dist)
            }
            WindZoneShape.AABB -> {
                val hx = zone.halfExtentX.coerceAtLeast(1e-4f)
                val hy = zone.halfExtentY.coerceAtLeast(1e-4f)
                val hz = zone.halfExtentZ.coerceAtLeast(1e-4f)
                val nx = abs(dx) / hx
                val ny = abs(dy) / hy
                val nz = abs(dz) / hz
                val edge = maxOf(nx, maxOf(ny, nz))
                if (edge >= 1f) return 0f
                val inner = 1f - fall
                if (edge <= inner) 1f else 1f - smoothstep(inner, 1f, edge)
            }
        }
    }

    private fun occlusionFactor(x: Float, y: Float, z: Float, wx: Float, wy: Float, wz: Float): Float {
        val occluders = config.occluders
        if (occluders.isEmpty()) return 1f
        val wLen = sqrt(wx * wx + wy * wy + wz * wz)
        if (wLen < 1e-5f) return 1f
        val dx = -wx / wLen
        val dy = -wy / wLen
        val dz = -wz / wLen
        var factor = 1f
        for (i in occluders.indices) {
            val occ = occluders[i]
            val r = occ.radius.coerceAtLeast(0f)
            if (r <= 0f) continue
            val ox = occ.centerX - x
            val oy = occ.centerY - y
            val oz = occ.centerZ - z
            val t = ox * dx + oy * dy + oz * dz
            if (t <= 0f) continue
            val px = x + dx * t - occ.centerX
            val py = y + dy * t - occ.centerY
            val pz = z + dz * t - occ.centerZ
            val distSq = px * px + py * py + pz * pz
            if (distSq < r * r) {
                val atten = occ.attenuation.coerceIn(0f, 1f)
                factor *= (1f - atten)
            }
        }
        return factor.coerceIn(0f, 1f)
    }

    fun sampleInto(x: Float, y: Float, z: Float, timeSec: Float, out: FloatArray, outOffset: Int = 0) {
        val c = config
        val gustPhase = 2f * PI.toFloat() * c.gustFrequency * timeSec
        val gustEnvelope = if (abs(c.gustAmplitude) > 1e-6f) {
            1f + c.gustAmplitude * (0.65f * sin(gustPhase) + 0.35f * sin(gustPhase * 2.13f + 1.1f))
        } else {
            1f
        }
        val dynamicSpeed = (c.speed + c.acceleration * timeSec) * gustEnvelope

        evaluateMode(
            mode = c.mode,
            x = x,
            y = y,
            z = z,
            timeSec = timeSec,
            dirX = c.dirX,
            dirY = c.dirY,
            dirZ = c.dirZ,
            originX = c.originX,
            originY = c.originY,
            originZ = c.originZ,
            axisX = c.vortexAxisX,
            axisY = c.vortexAxisY,
            axisZ = c.vortexAxisZ,
            inwardPull = c.inwardPull,
            speed = dynamicSpeed,
            turbFreq = c.turbulenceFrequency,
            turbOctaves = c.turbulenceOctaves,
            out = out,
            offset = outOffset,
        )

        if (abs(c.turbulenceStrength) > 1e-6f && c.mode != WindMode.TURBULENT) {
            ProceduralNoise3D.curlInto(x, y, z, timeSec, c.turbulenceFrequency, c.turbulenceOctaves, curlScratch, 0)
            out[outOffset] += curlScratch[0] * c.turbulenceStrength
            out[outOffset + 1] += curlScratch[1] * c.turbulenceStrength
            out[outOffset + 2] += curlScratch[2] * c.turbulenceStrength
        }

        val zones = c.zones
        for (i in zones.indices) {
            val zItem = zones[i]
            val w = zoneWeight(zItem, x, y, z) * zItem.strength
            if (w <= 1e-5f) continue
            evaluateMode(
                mode = zItem.mode,
                x = x,
                y = y,
                z = z,
                timeSec = timeSec,
                dirX = zItem.dirX,
                dirY = zItem.dirY,
                dirZ = zItem.dirZ,
                originX = zItem.centerX,
                originY = zItem.centerY,
                originZ = zItem.centerZ,
                axisX = c.vortexAxisX,
                axisY = c.vortexAxisY,
                axisZ = c.vortexAxisZ,
                inwardPull = c.inwardPull,
                speed = zItem.speed * gustEnvelope,
                turbFreq = c.turbulenceFrequency,
                turbOctaves = c.turbulenceOctaves,
                out = curlScratch,
                offset = 0,
            )
            out[outOffset] += curlScratch[0] * w
            out[outOffset + 1] += curlScratch[1] * w
            out[outOffset + 2] += curlScratch[2] * w
        }

        val occ = occlusionFactor(x, y, z, out[outOffset], out[outOffset + 1], out[outOffset + 2])
        out[outOffset] *= occ
        out[outOffset + 1] *= occ
        out[outOffset + 2] *= occ

        if (!out[outOffset].isFinite()) out[outOffset] = 0f
        if (!out[outOffset + 1].isFinite()) out[outOffset + 1] = 0f
        if (!out[outOffset + 2].isFinite()) out[outOffset + 2] = 0f
    }

    fun sample(x: Float, y: Float, z: Float, timeSec: Float): PhysVec3 {
        sampleInto(x, y, z, timeSec, sampleScratch, 0)
        return PhysVec3(sampleScratch[0], sampleScratch[1], sampleScratch[2])
    }

    fun applyWind(
        px: FloatArray,
        py: FloatArray,
        pz: FloatArray,
        vx: FloatArray,
        vy: FloatArray,
        vz: FloatArray,
        mass: FloatArray,
        count: Int,
        dt: Float,
        timeSec: Float,
        coupling: Float = 1f,
    ) {
        if (count <= 0 || !dt.isFinite() || dt <= 0f || coupling <= 0f) return
        val k = coupling.coerceAtLeast(0f)
        for (i in 0 until count) {
            val m = mass[i].let { if (it.isFinite() && it > 1e-4f) it else 1f }
            sampleInto(px[i], py[i], pz[i], timeSec, sampleScratch, 0)
            val dvx = (sampleScratch[0] - vx[i]) * (k / m) * dt
            val dvy = (sampleScratch[1] - vy[i]) * (k / m) * dt
            val dvz = (sampleScratch[2] - vz[i]) * (k / m) * dt
            val nx = vx[i] + dvx
            val ny = vy[i] + dvy
            val nz = vz[i] + dvz
            vx[i] = if (nx.isFinite()) nx else 0f
            vy[i] = if (ny.isFinite()) ny else 0f
            vz[i] = if (nz.isFinite()) nz else 0f
        }
    }
}
