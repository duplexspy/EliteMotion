package app.absentmotion.vfx.physics

import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sqrt

data class LiquidParams(
    val smoothingRadius: Float = 0.25f,
    val restDensity: Float = 1000f,
    val pbfIterations: Int = 3,
    val xsphViscosity: Float = 0.08f,
    val surfaceTension: Float = 0.02f,
    val tensileCorrK: Float = 0.0001f,
    val tensileCorrN: Int = 4,
    val gravityX: Float = 0f,
    val gravityY: Float = -9.81f,
    val gravityZ: Float = 0f,
    val maxVelocity: Float = 20f,
    val relaxationEpsilon: Float = 1e-2f,
    val minX: Float = -5f,
    val maxX: Float = 5f,
    val minY: Float = 0f,
    val maxY: Float = 10f,
    val minZ: Float = -5f,
    val maxZ: Float = 5f,
    val damping: Float = 0.996f,
    val boundaryRestitution: Float = 0.2f,
    val maxNeighborsPerParticle: Int = 48,
)

class LiquidSolver(
    qualityTier: QualityTier = QualityTier.MEDIUM,
    var params: LiquidParams = LiquidParams(),
) {
    private val maxCapacity: Int = ComputeCapabilities.budgetFor(qualityTier).maxLiquidParticles
    private val hashTableSize: Int = nextPowerOfTwo(maxOf(256, maxCapacity * 2))
    private val hashMask: Int = hashTableSize - 1

    private val head = IntArray(hashTableSize)
    private val next = IntArray(maxCapacity)
    private val predX = FloatArray(maxCapacity)
    private val predY = FloatArray(maxCapacity)
    private val predZ = FloatArray(maxCapacity)
    private val deltaX = FloatArray(maxCapacity)
    private val deltaY = FloatArray(maxCapacity)
    private val deltaZ = FloatArray(maxCapacity)
    private val lambdas = FloatArray(maxCapacity)
    private val xsphX = FloatArray(maxCapacity)
    private val xsphY = FloatArray(maxCapacity)
    private val xsphZ = FloatArray(maxCapacity)
    private val surfX = FloatArray(maxCapacity)
    private val surfY = FloatArray(maxCapacity)
    private val surfZ = FloatArray(maxCapacity)

    val capacity: Int get() = maxCapacity

    private fun hashCell(cx: Int, cy: Int, cz: Int): Int {
        val h = (cx * 73856093) xor (cy * 19349663) xor (cz * 83492791)
        return h and hashMask
    }

    private fun poly6Coeff(h: Float): Float {
        val h9 = h.toDouble().pow(9.0)
        return (315.0 / (64.0 * PI * h9)).toFloat()
    }

    private fun spikyGradCoeff(h: Float): Float {
        val h6 = h.toDouble().pow(6.0)
        return (-45.0 / (PI * h6)).toFloat()
    }

    private fun sanitize(v: Float, fallback: Float = 0f): Float = if (v.isFinite()) v else fallback

    private fun clampBounds(idx: Int) {
        val p = params
        if (predX[idx] < p.minX) predX[idx] = p.minX
        else if (predX[idx] > p.maxX) predX[idx] = p.maxX
        if (predY[idx] < p.minY) predY[idx] = p.minY
        else if (predY[idx] > p.maxY) predY[idx] = p.maxY
        if (predZ[idx] < p.minZ) predZ[idx] = p.minZ
        else if (predZ[idx] > p.maxZ) predZ[idx] = p.maxZ
    }

    private fun rebuildHashGrid(count: Int, invCellSize: Float) {
        head.fill(-1)
        for (i in 0 until count) {
            val cx = floor(predX[i] * invCellSize).toInt()
            val cy = floor(predY[i] * invCellSize).toInt()
            val cz = floor(predZ[i] * invCellSize).toInt()
            val bucket = hashCell(cx, cy, cz)
            next[i] = head[bucket]
            head[bucket] = i
        }
    }

    fun step(
        px: FloatArray,
        py: FloatArray,
        pz: FloatArray,
        vx: FloatArray,
        vy: FloatArray,
        vz: FloatArray,
        mass: FloatArray,
        density: FloatArray,
        count: Int,
        dt: Float,
    ): Int {
        val n = minOf(count, maxCapacity, px.size, py.size, pz.size, vx.size, vy.size, vz.size)
        if (n <= 0 || !dt.isFinite() || dt <= 0f) return 0

        val p = params
        val h = p.smoothingRadius.coerceAtLeast(0.05f)
        val hSq = h * h
        val invH = 1f / h
        val restRho = p.restDensity.coerceAtLeast(1f)
        val invRestRho = 1f / restRho
        val maxVel = p.maxVelocity.coerceAtLeast(0.5f)
        val cflDt = minOf(dt, (0.4f * h) / maxVel).coerceAtLeast(1e-5f)
        val steps = maxOf(1, kotlin.math.ceil(dt / cflDt).toInt()).coerceAtMost(4)
        val subDt = dt / steps

        val wPoly6 = poly6Coeff(h)
        val wSpiky = spikyGradCoeff(h)
        val dq = 0.2f * h
        val wDqDiff = (hSq - dq * dq).coerceAtLeast(1e-8f)
        val wDq = wPoly6 * wDqDiff * wDqDiff * wDqDiff
        val invWDq = if (wDq > 1e-12f) 1f / wDq else 0f
        val iterations = p.pbfIterations.coerceIn(1, 8)
        val maxNeighbors = p.maxNeighborsPerParticle.coerceIn(8, 128)
        val eps = p.relaxationEpsilon.coerceAtLeast(1e-5f)

        for (stepIdx in 0 until steps) {
            for (i in 0 until n) {
                var curVx = sanitize(vx[i]) + p.gravityX * subDt
                var curVy = sanitize(vy[i]) + p.gravityY * subDt
                var curVz = sanitize(vz[i]) + p.gravityZ * subDt

                val speedSq = curVx * curVx + curVy * curVy + curVz * curVz
                if (speedSq > maxVel * maxVel) {
                    val s = maxVel / sqrt(speedSq)
                    curVx *= s
                    curVy *= s
                    curVz *= s
                }

                vx[i] = curVx
                vy[i] = curVy
                vz[i] = curVz

                predX[i] = sanitize(px[i]) + curVx * subDt
                predY[i] = sanitize(py[i]) + curVy * subDt
                predZ[i] = sanitize(pz[i]) + curVz * subDt
                clampBounds(i)
            }

            rebuildHashGrid(n, invH)

            for (iter in 0 until iterations) {
                for (i in 0 until n) {
                    val xi = predX[i]
                    val yi = predY[i]
                    val zi = predZ[i]
                    val cx = floor(xi * invH).toInt()
                    val cy = floor(yi * invH).toInt()
                    val cz = floor(zi * invH).toInt()

                    var rho = 0f
                    var gradISumX = 0f
                    var gradISumY = 0f
                    var gradISumZ = 0f
                    var sumGradSq = 0f
                    var neighbors = 0

                    for (ox in -1..1) {
                        for (oy in -1..1) {
                            for (oz in -1..1) {
                                var j = head[hashCell(cx + ox, cy + oy, cz + oz)]
                                while (j != -1 && neighbors < maxNeighbors) {
                                    val dx = xi - predX[j]
                                    val dy = yi - predY[j]
                                    val dz = zi - predZ[j]
                                    val rSq = dx * dx + dy * dy + dz * dz
                                    if (rSq < hSq) {
                                        val mj = if (j < mass.size) sanitize(mass[j], 1f).coerceAtLeast(1e-3f) else 1f
                                        val diff = hSq - rSq
                                        rho += mj * wPoly6 * diff * diff * diff
                                        if (j != i && rSq > 1e-10f) {
                                            val r = sqrt(rSq)
                                            val hr = h - r
                                            val gMag = wSpiky * hr * hr * mj * invRestRho
                                            val invR = 1f / r
                                            val gx = dx * invR * gMag
                                            val gy = dy * invR * gMag
                                            val gz = dz * invR * gMag
                                            gradISumX += gx
                                            gradISumY += gy
                                            gradISumZ += gz
                                            sumGradSq += gx * gx + gy * gy + gz * gz
                                        }
                                        neighbors++
                                    }
                                    j = next[j]
                                }
                            }
                        }
                    }

                    if (i < density.size) density[i] = sanitize(rho, restRho)
                    val constraint = (rho * invRestRho) - 1f
                    sumGradSq += gradISumX * gradISumX + gradISumY * gradISumY + gradISumZ * gradISumZ
                    lambdas[i] = if (constraint > 0f) -constraint / (sumGradSq + eps) else 0f
                }

                for (i in 0 until n) {
                    val xi = predX[i]
                    val yi = predY[i]
                    val zi = predZ[i]
                    val li = lambdas[i]
                    val cx = floor(xi * invH).toInt()
                    val cy = floor(yi * invH).toInt()
                    val cz = floor(zi * invH).toInt()

                    var dpx = 0f
                    var dpy = 0f
                    var dpz = 0f
                    var neighbors = 0

                    for (ox in -1..1) {
                        for (oy in -1..1) {
                            for (oz in -1..1) {
                                var j = head[hashCell(cx + ox, cy + oy, cz + oz)]
                                while (j != -1 && neighbors < maxNeighbors) {
                                    if (j != i) {
                                        val dx = xi - predX[j]
                                        val dy = yi - predY[j]
                                        val dz = zi - predZ[j]
                                        val rSq = dx * dx + dy * dy + dz * dz
                                        if (rSq > 1e-10f && rSq < hSq) {
                                            val r = sqrt(rSq)
                                            val hr = h - r
                                            val diff = hSq - rSq
                                            val w = wPoly6 * diff * diff * diff
                                            val ratio = w * invWDq
                                            val sCorr = if (p.tensileCorrK > 0f && invWDq > 0f) {
                                                -p.tensileCorrK * ratio.toDouble().pow(p.tensileCorrN.coerceIn(1, 6)).toFloat()
                                            } else {
                                                0f
                                            }
                                            val coeff = (li + lambdas[j] + sCorr) * invRestRho * wSpiky * hr * hr
                                            val invR = 1f / r
                                            dpx += dx * invR * coeff
                                            dpy += dy * invR * coeff
                                            dpz += dz * invR * coeff
                                            neighbors++
                                        }
                                    }
                                    j = next[j]
                                }
                            }
                        }
                    }

                    val maxDisp = 0.25f * h
                    val dSq = dpx * dpx + dpy * dpy + dpz * dpz
                    if (dSq > maxDisp * maxDisp) {
                        val s = maxDisp / sqrt(dSq)
                        dpx *= s
                        dpy *= s
                        dpz *= s
                    }
                    deltaX[i] = sanitize(dpx)
                    deltaY[i] = sanitize(dpy)
                    deltaZ[i] = sanitize(dpz)
                }

                for (i in 0 until n) {
                    predX[i] = sanitize(predX[i] + deltaX[i], px[i])
                    predY[i] = sanitize(predY[i] + deltaY[i], py[i])
                    predZ[i] = sanitize(predZ[i] + deltaZ[i], pz[i])
                    clampBounds(i)
                }
            }

            val invSubDt = 1f / subDt
            for (i in 0 until n) {
                var newVx = (predX[i] - px[i]) * invSubDt * p.damping
                var newVy = (predY[i] - py[i]) * invSubDt * p.damping
                var newVz = (predZ[i] - pz[i]) * invSubDt * p.damping

                if (predX[i] <= p.minX && newVx < 0f) newVx = -newVx * p.boundaryRestitution
                else if (predX[i] >= p.maxX && newVx > 0f) newVx = -newVx * p.boundaryRestitution
                if (predY[i] <= p.minY && newVy < 0f) newVy = -newVy * p.boundaryRestitution
                else if (predY[i] >= p.maxY && newVy > 0f) newVy = -newVy * p.boundaryRestitution
                if (predZ[i] <= p.minZ && newVz < 0f) newVz = -newVz * p.boundaryRestitution
                else if (predZ[i] >= p.maxZ && newVz > 0f) newVz = -newVz * p.boundaryRestitution

                vx[i] = sanitize(newVx)
                vy[i] = sanitize(newVy)
                vz[i] = sanitize(newVz)
            }

            if (p.xsphViscosity > 0f || p.surfaceTension > 0f) {
                for (i in 0 until n) {
                    val xi = predX[i]
                    val yi = predY[i]
                    val zi = predZ[i]
                    val cx = floor(xi * invH).toInt()
                    val cy = floor(yi * invH).toInt()
                    val cz = floor(zi * invH).toInt()

                    var vxAcc = 0f
                    var vyAcc = 0f
                    var vzAcc = 0f
                    var sxAcc = 0f
                    var syAcc = 0f
                    var szAcc = 0f
                    var neighbors = 0

                    for (ox in -1..1) {
                        for (oy in -1..1) {
                            for (oz in -1..1) {
                                var j = head[hashCell(cx + ox, cy + oy, cz + oz)]
                                while (j != -1 && neighbors < maxNeighbors) {
                                    if (j != i) {
                                        val dx = predX[j] - xi
                                        val dy = predY[j] - yi
                                        val dz = predZ[j] - zi
                                        val rSq = dx * dx + dy * dy + dz * dz
                                        if (rSq < hSq) {
                                            val diff = hSq - rSq
                                            val w = wPoly6 * diff * diff * diff
                                            val mj = if (j < mass.size) sanitize(mass[j], 1f).coerceAtLeast(1e-3f) else 1f
                                            val rhoj = if (j < density.size) sanitize(density[j], restRho).coerceAtLeast(1f) else restRho
                                            val factor = (mj / rhoj) * w
                                            vxAcc += (vx[j] - vx[i]) * factor
                                            vyAcc += (vy[j] - vy[i]) * factor
                                            vzAcc += (vz[j] - vz[i]) * factor
                                            sxAcc += dx * w
                                            syAcc += dy * w
                                            szAcc += dz * w
                                            neighbors++
                                        }
                                    }
                                    j = next[j]
                                }
                            }
                        }
                    }
                    xsphX[i] = vxAcc * p.xsphViscosity
                    xsphY[i] = vyAcc * p.xsphViscosity
                    xsphZ[i] = vzAcc * p.xsphViscosity
                    surfX[i] = sxAcc * p.surfaceTension * subDt
                    surfY[i] = syAcc * p.surfaceTension * subDt
                    surfZ[i] = szAcc * p.surfaceTension * subDt
                }

                for (i in 0 until n) {
                    var curVx = sanitize(vx[i] + xsphX[i] + surfX[i])
                    var curVy = sanitize(vy[i] + xsphY[i] + surfY[i])
                    var curVz = sanitize(vz[i] + xsphZ[i] + surfZ[i])
                    val speedSq = curVx * curVx + curVy * curVy + curVz * curVz
                    if (speedSq > maxVel * maxVel) {
                        val s = maxVel / sqrt(speedSq)
                        curVx *= s
                        curVy *= s
                        curVz *= s
                    }
                    vx[i] = curVx
                    vy[i] = curVy
                    vz[i] = curVz
                }
            }

            for (i in 0 until n) {
                px[i] = sanitize(predX[i], px[i])
                py[i] = sanitize(predY[i], py[i])
                pz[i] = sanitize(predZ[i], pz[i])
            }
        }

        return n
    }

    fun memoryBytes(): Long {
        val ints = hashTableSize.toLong() + maxCapacity.toLong()
        val floats = maxCapacity.toLong() * 16L
        return ints * 4L + floats * 4L
    }

    companion object {
        private fun nextPowerOfTwo(value: Int): Int {
            var v = value.coerceAtLeast(1) - 1
            v = v or (v ushr 1)
            v = v or (v ushr 2)
            v = v or (v ushr 4)
            v = v or (v ushr 8)
            v = v or (v ushr 16)
            return v + 1
        }
    }
}
