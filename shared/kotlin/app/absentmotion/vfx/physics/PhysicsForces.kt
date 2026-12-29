package app.absentmotion.vfx.physics

import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.sqrt

data class PhysVec3(val x: Float, val y: Float, val z: Float) {
    fun lengthSq(): Float = x * x + y * y + z * z
    fun length(): Float = sqrt(lengthSq())
    fun normalized(): PhysVec3 {
        val len = length()
        if (!len.isFinite() || len < 1e-6f) return ZERO
        val inv = 1f / len
        return PhysVec3(x * inv, y * inv, z * inv)
    }
    fun dot(other: PhysVec3): Float = x * other.x + y * other.y + z * other.z
    fun cross(other: PhysVec3): PhysVec3 = PhysVec3(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x,
    )
    operator fun plus(other: PhysVec3): PhysVec3 = PhysVec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: PhysVec3): PhysVec3 = PhysVec3(x - other.x, y - other.y, z - other.z)
    operator fun times(scalar: Float): PhysVec3 = PhysVec3(x * scalar, y * scalar, z * scalar)
    fun clampLength(maxLen: Float): PhysVec3 {
        val lenSq = lengthSq()
        if (!lenSq.isFinite()) return ZERO
        val m = maxLen.coerceAtLeast(0f)
        if (lenSq <= m * m || lenSq < 1e-12f) return this
        val scale = m / sqrt(lenSq)
        return PhysVec3(x * scale, y * scale, z * scale)
    }

    companion object {
        val ZERO = PhysVec3(0f, 0f, 0f)
    }
}

object ProceduralNoise3D {
    private fun hash(x: Int, y: Int, z: Int): Int {
        var h = x * 374761393 + y * 668265263 + z * 2147483647
        h = (h xor (h ushr 13)) * 1274126177
        return h xor (h ushr 16)
    }

    private fun hashFloat(x: Int, y: Int, z: Int): Float {
        return (hash(x, y, z) and 0x00FFFFFF).toFloat() / 8388607.5f - 1f
    }

    private fun fade(t: Float): Float = t * t * t * (t * (t * 6f - 15f) + 10f)

    private fun lerp(a: Float, b: Float, t: Float): Float = a + (b - a) * t

    fun valueNoise(x: Float, y: Float, z: Float): Float {
        val xi = floor(x).toInt()
        val yi = floor(y).toInt()
        val zi = floor(z).toInt()
        val xf = x - xi
        val yf = y - yi
        val zf = z - zi
        val u = fade(xf)
        val v = fade(yf)
        val w = fade(zf)

        val n000 = hashFloat(xi, yi, zi)
        val n100 = hashFloat(xi + 1, yi, zi)
        val n010 = hashFloat(xi, yi + 1, zi)
        val n110 = hashFloat(xi + 1, yi + 1, zi)
        val n001 = hashFloat(xi, yi, zi + 1)
        val n101 = hashFloat(xi + 1, yi, zi + 1)
        val n011 = hashFloat(xi, yi + 1, zi + 1)
        val n111 = hashFloat(xi + 1, yi + 1, zi + 1)

        val x00 = lerp(n000, n100, u)
        val x10 = lerp(n010, n110, u)
        val x01 = lerp(n001, n101, u)
        val x11 = lerp(n011, n111, u)

        val y0 = lerp(x00, x10, v)
        val y1 = lerp(x01, x11, v)
        return lerp(y0, y1, w)
    }

    fun fbm(x: Float, y: Float, z: Float, octaves: Int): Float {
        var sum = 0f
        var amp = 0.5f
        var freq = 1f
        var norm = 0f
        val count = octaves.coerceIn(1, 4)
        for (i in 0 until count) {
            sum += valueNoise(x * freq, y * freq, z * freq) * amp
            norm += amp
            amp *= 0.5f
            freq *= 2.03f
        }
        return if (norm > 0f) sum / norm else 0f
    }

    fun curlInto(
        x: Float,
        y: Float,
        z: Float,
        timeSec: Float,
        frequency: Float,
        octaves: Int,
        out: FloatArray,
        outOffset: Int = 0,
    ) {
        val f = frequency.coerceAtLeast(1e-4f)
        val sx = x * f
        val sy = y * f
        val sz = z * f + timeSec * 0.35f
        val eps = 0.05f
        val inv2e = 1f / (2f * eps)

        val p1y = fbm(sx, sy + eps, sz, octaves) - fbm(sx, sy - eps, sz, octaves)
        val p1z = fbm(sx, sy, sz + eps, octaves) - fbm(sx, sy, sz - eps, octaves)

        val ox = sx + 31.7f
        val oy = sy + 47.3f
        val oz = sz + 19.1f
        val p2x = fbm(ox + eps, oy, oz, octaves) - fbm(ox - eps, oy, oz, octaves)
        val p2z = fbm(ox, oy, oz + eps, octaves) - fbm(ox, oy, oz - eps, octaves)

        val qx = sx + 73.1f
        val qy = sy + 11.9f
        val qz = sz + 59.7f
        val p3x = fbm(qx + eps, qy, qz, octaves) - fbm(qx - eps, qy, qz, octaves)
        val p3y = fbm(qx, qy + eps, qz, octaves) - fbm(qx, qy - eps, qz, octaves)

        out[outOffset] = (p3y - p2z) * inv2e
        out[outOffset + 1] = (p1z - p3x) * inv2e
        out[outOffset + 2] = (p2x - p1y) * inv2e
    }
}

data class ForceParams(
    val gravityX: Float = 0f,
    val gravityY: Float = -9.81f,
    val gravityZ: Float = 0f,
    val buoyancy: Float = 0f,
    val ambientTemperature: Float = 20f,
    val ambientDensity: Float = 1f,
    val linearDrag: Float = 0.05f,
    val quadraticDrag: Float = 0.01f,
    val turbulenceStrength: Float = 0f,
    val turbulenceFrequency: Float = 0.5f,
    val turbulenceOctaves: Int = 2,
    val vorticityStrength: Float = 0f,
    val vorticityCenterX: Float = 0f,
    val vorticityCenterY: Float = 0f,
    val vorticityCenterZ: Float = 0f,
    val vorticityAxisX: Float = 0f,
    val vorticityAxisY: Float = 1f,
    val vorticityAxisZ: Float = 0f,
    val vorticityInwardPull: Float = 0.25f,
    val attractorStrength: Float = 0f,
    val attractorX: Float = 0f,
    val attractorY: Float = 0f,
    val attractorZ: Float = 0f,
    val attractorFalloff: Float = 1.5f,
    val attractorMinRadius: Float = 0.15f,
    val shockwaveStrength: Float = 0f,
    val shockwaveX: Float = 0f,
    val shockwaveY: Float = 0f,
    val shockwaveZ: Float = 0f,
    val shockwaveRadius: Float = 0f,
    val shockwaveThickness: Float = 0.8f,
    val shockwaveSpeed: Float = 8f,
    val shockwaveStartSec: Float = 0f,
    val viscousDamping: Float = 0f,
    val substeps: Int = 1,
    val maxVelocity: Float = 60f,
)

class PhysicsForces(var params: ForceParams = ForceParams()) {
    private val curlScratch = FloatArray(3)

    fun sanitizeFinite(value: Float, fallback: Float = 0f): Float {
        return if (value.isFinite()) value else fallback
    }

    fun applyForces(
        px: FloatArray,
        py: FloatArray,
        pz: FloatArray,
        vx: FloatArray,
        vy: FloatArray,
        vz: FloatArray,
        mass: FloatArray,
        temp: FloatArray,
        density: FloatArray,
        count: Int,
        dt: Float,
        timeSec: Float = 0f,
        extraAccelX: FloatArray? = null,
        extraAccelY: FloatArray? = null,
        extraAccelZ: FloatArray? = null,
    ) {
        if (count <= 0 || !dt.isFinite() || dt <= 0f) return
        val p = params
        val maxSteps = p.substeps.coerceIn(1, 8)
        val subDt = dt / maxSteps
        val maxVel = p.maxVelocity.coerceAtLeast(0.1f)
        val maxVelSq = maxVel * maxVel

        val axisLen = sqrt(
            p.vorticityAxisX * p.vorticityAxisX +
                p.vorticityAxisY * p.vorticityAxisY +
                p.vorticityAxisZ * p.vorticityAxisZ
        )
        val ax = if (axisLen > 1e-6f) p.vorticityAxisX / axisLen else 0f
        val ay = if (axisLen > 1e-6f) p.vorticityAxisY / axisLen else 1f
        val az = if (axisLen > 1e-6f) p.vorticityAxisZ / axisLen else 0f

        val shockActive = abs(p.shockwaveStrength) > 1e-6f && timeSec >= p.shockwaveStartSec
        val shockFront = if (shockActive) {
            p.shockwaveRadius + (timeSec - p.shockwaveStartSec) * p.shockwaveSpeed
        } else {
            0f
        }
        val shockHalf = (p.shockwaveThickness * 0.5f).coerceAtLeast(0.05f)

        val viscFactor = (1f - p.viscousDamping.coerceIn(0f, 1f) * subDt).coerceIn(0f, 1f)
        val linearDragC = p.linearDrag.coerceAtLeast(0f)
        val quadDragC = p.quadraticDrag.coerceAtLeast(0f)

        for (step in 0 until maxSteps) {
            val stepTime = timeSec + step * subDt
            for (i in 0 until count) {
                val x = sanitizeFinite(px[i])
                val y = sanitizeFinite(py[i])
                val z = sanitizeFinite(pz[i])
                var curVx = sanitizeFinite(vx[i])
                var curVy = sanitizeFinite(vy[i])
                var curVz = sanitizeFinite(vz[i])
                val m = sanitizeFinite(mass[i], 1f).coerceAtLeast(1e-4f)
                val invMass = 1f / m
                val t = sanitizeFinite(temp[i], p.ambientTemperature)
                val rho = sanitizeFinite(density[i], p.ambientDensity).coerceAtLeast(1e-4f)

                var fx = p.gravityX * m
                var fy = p.gravityY * m
                var fz = p.gravityZ * m

                if (abs(p.buoyancy) > 1e-6f) {
                    val tempDiff = t - p.ambientTemperature
                    val densityDiff = p.ambientDensity - rho
                    fy += p.buoyancy * (tempDiff * 0.1f + densityDiff) * m
                }

                if (extraAccelX != null && i < extraAccelX.size) fx += sanitizeFinite(extraAccelX[i]) * m
                if (extraAccelY != null && i < extraAccelY.size) fy += sanitizeFinite(extraAccelY[i]) * m
                if (extraAccelZ != null && i < extraAccelZ.size) fz += sanitizeFinite(extraAccelZ[i]) * m

                if (abs(p.turbulenceStrength) > 1e-6f) {
                    ProceduralNoise3D.curlInto(
                        x, y, z, stepTime, p.turbulenceFrequency, p.turbulenceOctaves, curlScratch, 0
                    )
                    fx += curlScratch[0] * p.turbulenceStrength * m
                    fy += curlScratch[1] * p.turbulenceStrength * m
                    fz += curlScratch[2] * p.turbulenceStrength * m
                }

                if (abs(p.vorticityStrength) > 1e-6f) {
                    val rx = x - p.vorticityCenterX
                    val ry = y - p.vorticityCenterY
                    val rz = z - p.vorticityCenterZ
                    val proj = rx * ax + ry * ay + rz * az
                    val pxRad = rx - ax * proj
                    val pyRad = ry - ay * proj
                    val pzRad = rz - az * proj
                    val radLen = sqrt(pxRad * pxRad + pyRad * pyRad + pzRad * pzRad)
                    if (radLen > 1e-4f) {
                        val invR = 1f / radLen
                        val nx = pxRad * invR
                        val ny = pyRad * invR
                        val nz = pzRad * invR
                        val tx = ay * nz - az * ny
                        val ty = az * nx - ax * nz
                        val tz = ax * ny - ay * nx
                        val falloff = 1f / (1f + radLen * 0.25f)
                        fx += (tx - nx * p.vorticityInwardPull) * p.vorticityStrength * falloff * m
                        fy += (ty - ny * p.vorticityInwardPull) * p.vorticityStrength * falloff * m
                        fz += (tz - nz * p.vorticityInwardPull) * p.vorticityStrength * falloff * m
                    }
                }

                if (abs(p.attractorStrength) > 1e-6f) {
                    val dx = p.attractorX - x
                    val dy = p.attractorY - y
                    val dz = p.attractorZ - z
                    val distSq = dx * dx + dy * dy + dz * dz
                    val minR = p.attractorMinRadius.coerceAtLeast(1e-3f)
                    val clampedSq = distSq.coerceAtLeast(minR * minR)
                    val dist = sqrt(clampedSq)
                    val invD = 1f / dist
                    val fall = when {
                        p.attractorFalloff <= 0f -> 1f
                        else -> 1f / (1f + dist * p.attractorFalloff)
                    }
                    val forceMag = p.attractorStrength * fall * m
                    fx += dx * invD * forceMag
                    fy += dy * invD * forceMag
                    fz += dz * invD * forceMag
                }

                if (shockActive) {
                    val sx = x - p.shockwaveX
                    val sy = y - p.shockwaveY
                    val sz = z - p.shockwaveZ
                    val dist = sqrt(sx * sx + sy * sy + sz * sz)
                    val delta = abs(dist - shockFront)
                    if (dist > 1e-4f && delta < shockHalf) {
                        val band = 1f - delta / shockHalf
                        val invD = 1f / dist
                        val impulse = p.shockwaveStrength * band * band
                        fx += sx * invD * impulse
                        fy += sy * invD * impulse
                        fz += sz * invD * impulse
                    }
                }

                val speedSq = curVx * curVx + curVy * curVy + curVz * curVz
                if (speedSq > 1e-8f) {
                    val speed = sqrt(speedSq)
                    val dragMag = linearDragC + quadDragC * speed
                    fx -= curVx * dragMag * m
                    fy -= curVy * dragMag * m
                    fz -= curVz * dragMag * m
                }

                curVx = (curVx + fx * invMass * subDt) * viscFactor
                curVy = (curVy + fy * invMass * subDt) * viscFactor
                curVz = (curVz + fz * invMass * subDt) * viscFactor

                curVx = sanitizeFinite(curVx)
                curVy = sanitizeFinite(curVy)
                curVz = sanitizeFinite(curVz)

                val newSpeedSq = curVx * curVx + curVy * curVy + curVz * curVz
                if (newSpeedSq > maxVelSq) {
                    val scale = maxVel / sqrt(newSpeedSq)
                    curVx *= scale
                    curVy *= scale
                    curVz *= scale
                }

                vx[i] = curVx
                vy[i] = curVy
                vz[i] = curVz
            }
        }
    }

    fun integratePositions(
        px: FloatArray,
        py: FloatArray,
        pz: FloatArray,
        vx: FloatArray,
        vy: FloatArray,
        vz: FloatArray,
        count: Int,
        dt: Float,
        maxVelocity: Float = params.maxVelocity,
    ) {
        if (count <= 0 || !dt.isFinite() || dt <= 0f) return
        val maxVel = maxVelocity.coerceAtLeast(0.1f)
        val maxVelSq = maxVel * maxVel
        for (i in 0 until count) {
            var curVx = sanitizeFinite(vx[i])
            var curVy = sanitizeFinite(vy[i])
            var curVz = sanitizeFinite(vz[i])
            val speedSq = curVx * curVx + curVy * curVy + curVz * curVz
            if (speedSq > maxVelSq) {
                val s = maxVel / sqrt(speedSq)
                curVx *= s
                curVy *= s
                curVz *= s
                vx[i] = curVx
                vy[i] = curVy
                vz[i] = curVz
            }
            px[i] = sanitizeFinite(px[i] + curVx * dt, px[i])
            py[i] = sanitizeFinite(py[i] + curVy * dt, py[i])
            pz[i] = sanitizeFinite(pz[i] + curVz * dt, pz[i])
        }
    }
}
