package app.absentmotion.vfx.physics

import kotlin.math.floor
import kotlin.math.sqrt

data class FluidParams(
    val nx: Int = 16,
    val ny: Int = 16,
    val nz: Int = 16,
    val cellSize: Float = 1f,
    val useMacCormack: Boolean = true,
    val vorticityStrength: Float = 1.5f,
    val pressureIterations: Int = 12,
    val buoyancyAlpha: Float = 0.15f,
    val buoyancyBeta: Float = 0.35f,
    val ambientTemp: Float = 20f,
    val fuelBurnRate: Float = 1.5f,
    val fuelHeatYield: Float = 45f,
    val fuelSmokeYield: Float = 0.8f,
    val densityDissipation: Float = 0.985f,
    val tempDissipation: Float = 0.96f,
    val fuelDissipation: Float = 0.94f,
    val velocityDissipation: Float = 0.99f,
    val diffusionRate: Float = 0f,
    val maxVelocity: Float = 25f,
)

class FluidSolver(
    qualityTier: QualityTier = QualityTier.MEDIUM,
    requestedParams: FluidParams = FluidParams(),
) {
    private val budget = ComputeCapabilities.budgetFor(qualityTier)
    val nx: Int = requestedParams.nx.coerceIn(4, budget.fluidGrid3D)
    val ny: Int = requestedParams.ny.coerceIn(4, budget.fluidGrid3D)
    val nz: Int = requestedParams.nz.coerceIn(4, budget.fluidGrid3D)
    private val totalCells: Int = nx * ny * nz
    private val strideY: Int = nx
    private val strideZ: Int = nx * ny

    var params: FluidParams = requestedParams.copy(
        nx = nx,
        ny = ny,
        nz = nz,
        pressureIterations = requestedParams.pressureIterations.coerceIn(2, budget.pressureIterations),
    )

    val u = FloatArray(totalCells)
    val v = FloatArray(totalCells)
    val w = FloatArray(totalCells)
    private val uPrev = FloatArray(totalCells)
    private val vPrev = FloatArray(totalCells)
    private val wPrev = FloatArray(totalCells)

    val density = FloatArray(totalCells)
    private val densityPrev = FloatArray(totalCells)
    val temperature = FloatArray(totalCells) { params.ambientTemp }
    private val temperaturePrev = FloatArray(totalCells) { params.ambientTemp }
    val fuel = FloatArray(totalCells)
    private val fuelPrev = FloatArray(totalCells)

    private val pressure = FloatArray(totalCells)
    private val divergence = FloatArray(totalCells)
    private val curlX = FloatArray(totalCells)
    private val curlY = FloatArray(totalCells)
    private val curlZ = FloatArray(totalCells)
    private val curlMag = FloatArray(totalCells)
    private val advectFwd = FloatArray(totalCells)
    private val advectBwd = FloatArray(totalCells)

    private fun idx(x: Int, y: Int, z: Int): Int = x + y * strideY + z * strideZ

    private fun sanitize(value: Float, fallback: Float = 0f): Float = if (value.isFinite()) value else fallback

    fun reset() {
        u.fill(0f)
        v.fill(0f)
        w.fill(0f)
        uPrev.fill(0f)
        vPrev.fill(0f)
        wPrev.fill(0f)
        density.fill(0f)
        densityPrev.fill(0f)
        temperature.fill(params.ambientTemp)
        temperaturePrev.fill(params.ambientTemp)
        fuel.fill(0f)
        fuelPrev.fill(0f)
        pressure.fill(0f)
        divergence.fill(0f)
        curlX.fill(0f)
        curlY.fill(0f)
        curlZ.fill(0f)
        curlMag.fill(0f)
    }

    fun injectCell(
        gx: Int,
        gy: Int,
        gz: Int,
        addDensity: Float = 0f,
        addTemp: Float = 0f,
        addFuel: Float = 0f,
        addVx: Float = 0f,
        addVy: Float = 0f,
        addVz: Float = 0f,
    ) {
        val x = gx.coerceIn(1, nx - 2)
        val y = gy.coerceIn(1, ny - 2)
        val z = gz.coerceIn(1, nz - 2)
        val i = idx(x, y, z)
        density[i] = sanitize(density[i] + addDensity).coerceAtLeast(0f)
        temperature[i] = sanitize(temperature[i] + addTemp, params.ambientTemp)
        fuel[i] = sanitize(fuel[i] + addFuel).coerceAtLeast(0f)
        u[i] = sanitize(u[i] + addVx)
        v[i] = sanitize(v[i] + addVy)
        w[i] = sanitize(w[i] + addVz)
    }

    fun injectSphere(
        centerX: Float,
        centerY: Float,
        centerZ: Float,
        radius: Float,
        addDensity: Float = 0f,
        addTemp: Float = 0f,
        addFuel: Float = 0f,
        addVx: Float = 0f,
        addVy: Float = 0f,
        addVz: Float = 0f,
    ) {
        val r = radius.coerceAtLeast(0.5f)
        val rSq = r * r
        val minX = floor(centerX - r).toInt().coerceIn(1, nx - 2)
        val maxX = floor(centerX + r).toInt().coerceIn(1, nx - 2)
        val minY = floor(centerY - r).toInt().coerceIn(1, ny - 2)
        val maxY = floor(centerY + r).toInt().coerceIn(1, ny - 2)
        val minZ = floor(centerZ - r).toInt().coerceIn(1, nz - 2)
        val maxZ = floor(centerZ + r).toInt().coerceIn(1, nz - 2)

        for (z in minZ..maxZ) {
            for (y in minY..maxY) {
                for (x in minX..maxX) {
                    val dx = x - centerX
                    val dy = y - centerY
                    val dz = z - centerZ
                    val dSq = dx * dx + dy * dy + dz * dz
                    if (dSq > rSq) continue
                    val falloff = 1f - sqrt(dSq) / r
                    injectCell(
                        x, y, z,
                        addDensity = addDensity * falloff,
                        addTemp = addTemp * falloff,
                        addFuel = addFuel * falloff,
                        addVx = addVx * falloff,
                        addVy = addVy * falloff,
                        addVz = addVz * falloff,
                    )
                }
            }
        }
    }

    private fun sampleTrilinear(field: FloatArray, x: Float, y: Float, z: Float): Float {
        val cx = x.coerceIn(0.5f, nx - 1.5f)
        val cy = y.coerceIn(0.5f, ny - 1.5f)
        val cz = z.coerceIn(0.5f, nz - 1.5f)

        val x0 = floor(cx).toInt()
        val y0 = floor(cy).toInt()
        val z0 = floor(cz).toInt()
        val x1 = (x0 + 1).coerceAtMost(nx - 1)
        val y1 = (y0 + 1).coerceAtMost(ny - 1)
        val z1 = (z0 + 1).coerceAtMost(nz - 1)

        val tx = cx - x0
        val ty = cy - y0
        val tz = cz - z0

        val c000 = field[idx(x0, y0, z0)]
        val c100 = field[idx(x1, y0, z0)]
        val c010 = field[idx(x0, y1, z0)]
        val c110 = field[idx(x1, y1, z0)]
        val c001 = field[idx(x0, y0, z1)]
        val c101 = field[idx(x1, y0, z1)]
        val c011 = field[idx(x0, y1, z1)]
        val c111 = field[idx(x1, y1, z1)]

        val c00 = c000 + (c100 - c000) * tx
        val c10 = c010 + (c110 - c010) * tx
        val c01 = c001 + (c101 - c001) * tx
        val c11 = c011 + (c111 - c011) * tx

        val c0 = c00 + (c10 - c00) * ty
        val c1 = c01 + (c11 - c01) * ty
        return sanitize(c0 + (c1 - c0) * tz)
    }

    fun sampleDensity(x: Float, y: Float, z: Float): Float = sampleTrilinear(density, x, y, z)

    fun sampleTemperature(x: Float, y: Float, z: Float): Float = sampleTrilinear(temperature, x, y, z)

    fun sampleVelocity(x: Float, y: Float, z: Float): PhysVec3 {
        return PhysVec3(
            sampleTrilinear(u, x, y, z),
            sampleTrilinear(v, x, y, z),
            sampleTrilinear(w, x, y, z),
        )
    }

    private fun setBoundary(b: Int, field: FloatArray) {
        for (z in 1 until nz - 1) {
            for (y in 1 until ny - 1) {
                field[idx(0, y, z)] = if (b == 1) -field[idx(1, y, z)] else field[idx(1, y, z)]
                field[idx(nx - 1, y, z)] = if (b == 1) -field[idx(nx - 2, y, z)] else field[idx(nx - 2, y, z)]
            }
        }
        for (z in 1 until nz - 1) {
            for (x in 1 until nx - 1) {
                field[idx(x, 0, z)] = if (b == 2) -field[idx(x, 1, z)] else field[idx(x, 1, z)]
                field[idx(x, ny - 1, z)] = if (b == 2) -field[idx(x, ny - 2, z)] else field[idx(x, ny - 2, z)]
            }
        }
        for (y in 1 until ny - 1) {
            for (x in 1 until nx - 1) {
                field[idx(x, y, 0)] = if (b == 3) -field[idx(x, y, 1)] else field[idx(x, y, 1)]
                field[idx(x, y, nz - 1)] = if (b == 3) -field[idx(x, y, nz - 2)] else field[idx(x, y, nz - 2)]
            }
        }
    }

    private fun applyCombustionAndBuoyancy(dt: Float) {
        val p = params
        for (z in 1 until nz - 1) {
            for (y in 1 until ny - 1) {
                for (x in 1 until nx - 1) {
                    val i = idx(x, y, z)
                    val curFuel = fuel[i]
                    if (curFuel > 1e-5f) {
                        val burned = minOf(curFuel, p.fuelBurnRate * curFuel * dt)
                        fuel[i] = (curFuel - burned).coerceAtLeast(0f)
                        temperature[i] = sanitize(temperature[i] + burned * p.fuelHeatYield, p.ambientTemp)
                        density[i] = sanitize(density[i] + burned * p.fuelSmokeYield).coerceAtLeast(0f)
                    }
                    val tempDiff = temperature[i] - p.ambientTemp
                    val buoy = (-p.buoyancyAlpha * density[i] + p.buoyancyBeta * tempDiff) * dt
                    v[i] = sanitize(v[i] + buoy)
                }
            }
        }
    }

    private fun applyVorticityConfinement(dt: Float) {
        val eps = params.vorticityStrength
        if (eps <= 1e-5f) return
        val h = params.cellSize.coerceAtLeast(1e-3f)
        val inv2h = 0.5f / h

        for (z in 1 until nz - 1) {
            for (y in 1 until ny - 1) {
                for (x in 1 until nx - 1) {
                    val i = idx(x, y, z)
                    val dwDy = (w[idx(x, y + 1, z)] - w[idx(x, y - 1, z)]) * inv2h
                    val dvDz = (v[idx(x, y, z + 1)] - v[idx(x, y, z - 1)]) * inv2h
                    val duDz = (u[idx(x, y, z + 1)] - u[idx(x, y, z - 1)]) * inv2h
                    val dwDx = (w[idx(x + 1, y, z)] - w[idx(x - 1, y, z)]) * inv2h
                    val dvDx = (v[idx(x + 1, y, z)] - v[idx(x - 1, y, z)]) * inv2h
                    val duDy = (u[idx(x, y + 1, z)] - u[idx(x, y - 1, z)]) * inv2h
                    val cx = dwDy - dvDz
                    val cy = duDz - dwDx
                    val cz = dvDx - duDy
                    curlX[i] = cx
                    curlY[i] = cy
                    curlZ[i] = cz
                    curlMag[i] = sqrt(cx * cx + cy * cy + cz * cz)
                }
            }
        }

        for (z in 1 until nz - 1) {
            for (y in 1 until ny - 1) {
                for (x in 1 until nx - 1) {
                    val i = idx(x, y, z)
                    var gx = (curlMag[idx(x + 1, y, z)] - curlMag[idx(x - 1, y, z)]) * inv2h
                    var gy = (curlMag[idx(x, y + 1, z)] - curlMag[idx(x, y - 1, z)]) * inv2h
                    var gz = (curlMag[idx(x, y, z + 1)] - curlMag[idx(x, y, z - 1)]) * inv2h
                    val len = sqrt(gx * gx + gy * gy + gz * gz)
                    if (len < 1e-5f) continue
                    val invL = 1f / len
                    gx *= invL
                    gy *= invL
                    gz *= invL
                    val wx = curlX[i]
                    val wy = curlY[i]
                    val wz = curlZ[i]
                    val fx = (gy * wz - gz * wy) * eps * h * dt
                    val fy = (gz * wx - gx * wz) * eps * h * dt
                    val fz = (gx * wy - gy * wx) * eps * h * dt
                    u[i] = sanitize(u[i] + fx)
                    v[i] = sanitize(v[i] + fy)
                    w[i] = sanitize(w[i] + fz)
                }
            }
        }
    }

    private fun diffuse(b: Int, dst: FloatArray, src: FloatArray, diff: Float, dt: Float) {
        if (diff <= 1e-7f) {
            src.copyInto(dst)
            return
        }
        val a = dt * diff * (nx * ny) * 0.25f
        val invC = 1f / (1f + 6f * a)
        dst.fill(0f)
        for (iter in 0 until 6) {
            for (z in 1 until nz - 1) {
                for (y in 1 until ny - 1) {
                    for (x in 1 until nx - 1) {
                        val i = idx(x, y, z)
                        val neighbors = dst[idx(x - 1, y, z)] + dst[idx(x + 1, y, z)] +
                            dst[idx(x, y - 1, z)] + dst[idx(x, y + 1, z)] +
                            dst[idx(x, y, z - 1)] + dst[idx(x, y, z + 1)]
                        dst[i] = sanitize((src[i] + a * neighbors) * invC)
                    }
                }
            }
            setBoundary(b, dst)
        }
    }

    private fun project() {
        val h = params.cellSize.coerceAtLeast(1e-3f)
        val halfH = 0.5f * h
        val invH = 1f / h

        for (z in 1 until nz - 1) {
            for (y in 1 until ny - 1) {
                for (x in 1 until nx - 1) {
                    val i = idx(x, y, z)
                    divergence[i] = -halfH * (
                        (u[idx(x + 1, y, z)] - u[idx(x - 1, y, z)]) +
                            (v[idx(x, y + 1, z)] - v[idx(x, y - 1, z)]) +
                            (w[idx(x, y, z + 1)] - w[idx(x, y, z - 1)])
                        )
                    pressure[i] = 0f
                }
            }
        }
        setBoundary(0, divergence)
        setBoundary(0, pressure)

        val iters = params.pressureIterations.coerceIn(2, budget.pressureIterations)
        for (k in 0 until iters) {
            for (z in 1 until nz - 1) {
                for (y in 1 until ny - 1) {
                    for (x in 1 until nx - 1) {
                        val i = idx(x, y, z)
                        val sum = pressure[idx(x - 1, y, z)] + pressure[idx(x + 1, y, z)] +
                            pressure[idx(x, y - 1, z)] + pressure[idx(x, y + 1, z)] +
                            pressure[idx(x, y, z - 1)] + pressure[idx(x, y, z + 1)]
                        pressure[i] = sanitize((divergence[i] + sum) / 6f)
                    }
                }
            }
            setBoundary(0, pressure)
        }

        val scale = 0.5f * invH
        for (z in 1 until nz - 1) {
            for (y in 1 until ny - 1) {
                for (x in 1 until nx - 1) {
                    val i = idx(x, y, z)
                    u[i] = sanitize(u[i] - scale * (pressure[idx(x + 1, y, z)] - pressure[idx(x - 1, y, z)]))
                    v[i] = sanitize(v[i] - scale * (pressure[idx(x, y + 1, z)] - pressure[idx(x, y - 1, z)]))
                    w[i] = sanitize(w[i] - scale * (pressure[idx(x, y, z + 1)] - pressure[idx(x, y, z - 1)]))
                }
            }
        }
        setBoundary(1, u)
        setBoundary(2, v)
        setBoundary(3, w)
    }

    private fun advectSemiLagrangian(
        b: Int,
        dst: FloatArray,
        src: FloatArray,
        velX: FloatArray,
        velY: FloatArray,
        velZ: FloatArray,
        dt: Float,
    ) {
        val invH = 1f / params.cellSize.coerceAtLeast(1e-3f)
        val dtScaled = dt * invH
        for (z in 1 until nz - 1) {
            for (y in 1 until ny - 1) {
                for (x in 1 until nx - 1) {
                    val i = idx(x, y, z)
                    val bx = x - dtScaled * velX[i]
                    val by = y - dtScaled * velY[i]
                    val bz = z - dtScaled * velZ[i]
                    dst[i] = sampleTrilinear(src, bx, by, bz)
                }
            }
        }
        setBoundary(b, dst)
    }

    private fun advectField(
        b: Int,
        dst: FloatArray,
        src: FloatArray,
        velX: FloatArray,
        velY: FloatArray,
        velZ: FloatArray,
        dt: Float,
    ) {
        if (!params.useMacCormack) {
            advectSemiLagrangian(b, dst, src, velX, velY, velZ, dt)
            return
        }

        advectSemiLagrangian(b, advectFwd, src, velX, velY, velZ, dt)
        advectSemiLagrangian(b, advectBwd, advectFwd, velX, velY, velZ, -dt)

        val invH = 1f / params.cellSize.coerceAtLeast(1e-3f)
        val dtScaled = dt * invH

        for (z in 1 until nz - 1) {
            for (y in 1 until ny - 1) {
                for (x in 1 until nx - 1) {
                    val i = idx(x, y, z)
                    val corrected = advectFwd[i] + 0.5f * (src[i] - advectBwd[i])

                    val bx = (x - dtScaled * velX[i]).coerceIn(0.5f, nx - 1.5f)
                    val by = (y - dtScaled * velY[i]).coerceIn(0.5f, ny - 1.5f)
                    val bz = (z - dtScaled * velZ[i]).coerceIn(0.5f, nz - 1.5f)

                    val x0 = floor(bx).toInt()
                    val y0 = floor(by).toInt()
                    val z0 = floor(bz).toInt()
                    val x1 = (x0 + 1).coerceAtMost(nx - 1)
                    val y1 = (y0 + 1).coerceAtMost(ny - 1)
                    val z1 = (z0 + 1).coerceAtMost(nz - 1)

                    var lo = src[idx(x0, y0, z0)]
                    var hi = lo
                    val c1 = src[idx(x1, y0, z0)]; if (c1 < lo) lo = c1; if (c1 > hi) hi = c1
                    val c2 = src[idx(x0, y1, z0)]; if (c2 < lo) lo = c2; if (c2 > hi) hi = c2
                    val c3 = src[idx(x1, y1, z0)]; if (c3 < lo) lo = c3; if (c3 > hi) hi = c3
                    val c4 = src[idx(x0, y0, z1)]; if (c4 < lo) lo = c4; if (c4 > hi) hi = c4
                    val c5 = src[idx(x1, y0, z1)]; if (c5 < lo) lo = c5; if (c5 > hi) hi = c5
                    val c6 = src[idx(x0, y1, z1)]; if (c6 < lo) lo = c6; if (c6 > hi) hi = c6
                    val c7 = src[idx(x1, y1, z1)]; if (c7 < lo) lo = c7; if (c7 > hi) hi = c7

                    dst[i] = sanitize(corrected.coerceIn(lo, hi))
                }
            }
        }
        setBoundary(b, dst)
    }

    fun step(dt: Float) {
        if (!dt.isFinite() || dt <= 0f) return
        val p = params
        val maxVel = p.maxVelocity.coerceAtLeast(0.5f)
        val cflDt = minOf(dt, (0.8f * p.cellSize.coerceAtLeast(0.05f)) / maxVel).coerceAtLeast(1e-4f)
        val substeps = maxOf(1, kotlin.math.ceil(dt / cflDt).toInt()).coerceAtMost(4)
        val hDt = dt / substeps

        for (s in 0 until substeps) {
            applyCombustionAndBuoyancy(hDt)
            applyVorticityConfinement(hDt)

            if (p.diffusionRate > 1e-7f) {
                diffuse(1, uPrev, u, p.diffusionRate, hDt)
                diffuse(2, vPrev, v, p.diffusionRate, hDt)
                diffuse(3, wPrev, w, p.diffusionRate, hDt)
                uPrev.copyInto(u)
                vPrev.copyInto(v)
                wPrev.copyInto(w)
            }

            project()

            u.copyInto(uPrev)
            v.copyInto(vPrev)
            w.copyInto(wPrev)
            advectField(1, u, uPrev, uPrev, vPrev, wPrev, hDt)
            advectField(2, v, vPrev, uPrev, vPrev, wPrev, hDt)
            advectField(3, w, wPrev, uPrev, vPrev, wPrev, hDt)
            project()

            density.copyInto(densityPrev)
            temperature.copyInto(temperaturePrev)
            fuel.copyInto(fuelPrev)
            advectField(0, density, densityPrev, u, v, w, hDt)
            advectField(0, temperature, temperaturePrev, u, v, w, hDt)
            advectField(0, fuel, fuelPrev, u, v, w, hDt)

            val densD = p.densityDissipation.coerceIn(0f, 1f)
            val tempD = p.tempDissipation.coerceIn(0f, 1f)
            val fuelD = p.fuelDissipation.coerceIn(0f, 1f)
            val velD = p.velocityDissipation.coerceIn(0f, 1f)
            val amb = p.ambientTemp
            val maxVelSq = maxVel * maxVel

            for (i in 0 until totalCells) {
                density[i] = sanitize(density[i] * densD).coerceAtLeast(0f)
                temperature[i] = sanitize(amb + (temperature[i] - amb) * tempD, amb)
                fuel[i] = sanitize(fuel[i] * fuelD).coerceAtLeast(0f)

                var ux = sanitize(u[i] * velD)
                var vy = sanitize(v[i] * velD)
                var wz = sanitize(w[i] * velD)
                val spdSq = ux * ux + vy * vy + wz * wz
                if (spdSq > maxVelSq) {
                    val scale = maxVel / sqrt(spdSq)
                    ux *= scale
                    vy *= scale
                    wz *= scale
                }
                u[i] = ux
                v[i] = vy
                w[i] = wz
            }
        }
    }

    fun applyToParticles(
        px: FloatArray,
        py: FloatArray,
        pz: FloatArray,
        vx: FloatArray,
        vy: FloatArray,
        vz: FloatArray,
        count: Int,
        dt: Float,
        coupling: Float = 1f,
    ) {
        if (count <= 0 || !dt.isFinite() || dt <= 0f || coupling <= 0f) return
        val k = coupling.coerceAtLeast(0f)
        val invH = 1f / params.cellSize.coerceAtLeast(1e-3f)
        val halfX = nx * 0.5f
        val halfZ = nz * 0.5f
        for (i in 0 until count) {
            val gx = px[i] * invH + halfX
            val gy = py[i] * invH
            val gz = pz[i] * invH + halfZ
            if (gx < 0f || gx > nx - 1f || gy < 0f || gy > ny - 1f || gz < 0f || gz > nz - 1f) continue
            val fv = sampleVelocity(gx, gy, gz)
            vx[i] = sanitize(vx[i] + (fv.x - vx[i]) * k * dt)
            vy[i] = sanitize(vy[i] + (fv.y - vy[i]) * k * dt)
            vz[i] = sanitize(vz[i] + (fv.z - vz[i]) * k * dt)
        }
    }

    fun memoryBytes(): Long {
        val arrayCount = 19L
        return totalCells.toLong() * arrayCount * 4L
    }
}
