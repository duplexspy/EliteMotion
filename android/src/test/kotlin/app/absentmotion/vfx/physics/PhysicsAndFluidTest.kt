package app.absentmotion.vfx.physics

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class PhysicsAndFluidTest {

    @Test
    fun computeCapabilitiesHonestlyReportsKotlinCpuFallbackAndDowngrades() {
        val jvmCap = ComputeCapabilities.detectCapability(
            HardwareProbe(
                vulkanComputeVerified = true,
                glesComputeVerified = true,
                nativeCpuAvailable = false,
                cpuCores = 4,
                maxHeapBytes = 128L * 1024L * 1024L,
                isAndroidRuntime = false,
            ),
        )
        assertEquals(ComputeBackend.KOTLIN_CPU, jvmCap.selectedBackend)
        assertFalse(ComputeBackend.VULKAN_COMPUTE in jvmCap.availableBackends)
        assertFalse(ComputeBackend.GLES_COMPUTE in jvmCap.availableBackends)

        val memDowngrade = ComputeCapabilities.resolveQuality(
            requested = QualityTier.ULTRA,
            capability = jvmCap,
            estimatedBytes = jvmCap.memoryBudgetBytes + 1024L,
        )
        assertTrue(memDowngrade.downgraded)
        assertEquals(QualityTier.LOW, memDowngrade.actualQuality)
        assertTrue(memDowngrade.reason.contains("memory", ignoreCase = true))

        val lowCoreCap = ComputeCapabilities.detectCapability(
            HardwareProbe(
                cpuCores = 1,
                maxHeapBytes = 32L * 1024L * 1024L,
                isAndroidRuntime = true,
            ),
        )
        assertEquals(ComputeBackend.KOTLIN_CPU, lowCoreCap.selectedBackend)
        val coreDowngrade = ComputeCapabilities.resolveQuality(QualityTier.HIGH, lowCoreCap)
        assertTrue(coreDowngrade.downgraded)
        assertEquals(QualityTier.LOW, coreDowngrade.actualQuality)
    }

    @Test
    fun physicsForcesAppliesGravityBuoyancyDragTurbulenceShockwaveAndGuardsNaN() {
        val gravityForces = PhysicsForces(
            ForceParams(gravityY = -9.81f, linearDrag = 0f, quadraticDrag = 0f),
        )
        val px = floatArrayOf(0f, 0f)
        val py = floatArrayOf(5f, 5f)
        val pz = floatArrayOf(0f, 0f)
        val vx = floatArrayOf(0f, Float.NaN)
        val vy = floatArrayOf(0f, Float.POSITIVE_INFINITY)
        val vz = floatArrayOf(0f, 0f)
        val mass = floatArrayOf(1f, Float.NaN)
        val temp = floatArrayOf(20f, 20f)
        val density = floatArrayOf(1f, 1f)

        gravityForces.applyForces(px, py, pz, vx, vy, vz, mass, temp, density, 2, 0.1f, 0f)
        assertTrue(vy[0] < -0.9f)
        assertTrue(vx[1].isFinite() && vy[1].isFinite() && vz[1].isFinite())

        val buoyForces = PhysicsForces(
            ForceParams(gravityY = 0f, buoyancy = 5f, ambientTemperature = 20f, ambientDensity = 1f, linearDrag = 0f, quadraticDrag = 0f),
        )
        val bvy = floatArrayOf(0f)
        buoyForces.applyForces(
            floatArrayOf(0f), floatArrayOf(0f), floatArrayOf(0f),
            floatArrayOf(0f), bvy, floatArrayOf(0f),
            floatArrayOf(1f), floatArrayOf(100f), floatArrayOf(0.5f),
            1, 0.1f, 0f,
        )
        assertTrue("hot light particle should rise: ${bvy[0]}", bvy[0] > 0f)

        val dragForces = PhysicsForces(
            ForceParams(gravityY = 0f, linearDrag = 1f, quadraticDrag = 0.5f),
        )
        val dvx = floatArrayOf(10f)
        dragForces.applyForces(
            floatArrayOf(0f), floatArrayOf(0f), floatArrayOf(0f),
            dvx, floatArrayOf(0f), floatArrayOf(0f),
            floatArrayOf(1f), floatArrayOf(20f), floatArrayOf(1f),
            1, 0.05f, 0f,
        )
        assertTrue("drag should slow particle: ${dvx[0]}", dvx[0] < 10f && dvx[0] > 0f)

        val turbForces = PhysicsForces(
            ForceParams(gravityY = 0f, turbulenceStrength = 4f, linearDrag = 0f, quadraticDrag = 0f),
        )
        val tvx = floatArrayOf(0f)
        val tvy = floatArrayOf(0f)
        val tvz = floatArrayOf(0f)
        turbForces.applyForces(
            floatArrayOf(1.2f), floatArrayOf(0.7f), floatArrayOf(-0.4f),
            tvx, tvy, tvz,
            floatArrayOf(1f), floatArrayOf(20f), floatArrayOf(1f),
            1, 0.1f, 0.5f,
        )
        val tSpeed = sqrt(tvx[0] * tvx[0] + tvy[0] * tvy[0] + tvz[0] * tvz[0])
        assertTrue("turbulence should impart non-zero velocity", tSpeed > 1e-4f)

        val shockForces = PhysicsForces(
            ForceParams(
                gravityY = 0f,
                linearDrag = 0f,
                quadraticDrag = 0f,
                shockwaveStrength = 50f,
                shockwaveRadius = 1f,
                shockwaveThickness = 1f,
                shockwaveSpeed = 0f,
                shockwaveStartSec = 0f,
            ),
        )
        val svx = floatArrayOf(0f)
        shockForces.applyForces(
            floatArrayOf(1f), floatArrayOf(0f), floatArrayOf(0f),
            svx, floatArrayOf(0f), floatArrayOf(0f),
            floatArrayOf(1f), floatArrayOf(20f), floatArrayOf(1f),
            1, 0.05f, 0.1f,
        )
        assertTrue("shockwave should push radially outward: ${svx[0]}", svx[0] > 0f)
    }

    @Test
    fun windFieldSupportsAllModesGustZonesAndOcclusion() {
        val dirWind = WindField3D(WindConfig(mode = WindMode.DIRECTIONAL, dirX = 1f, speed = 5f))
        val d = dirWind.sample(0f, 0f, 0f, 0f)
        assertEquals(5f, d.x, 1e-3f)
        assertEquals(0f, d.y, 1e-3f)

        val radialWind = WindField3D(WindConfig(mode = WindMode.RADIAL, originX = 0f, originY = 0f, originZ = 0f, speed = 4f))
        val r = radialWind.sample(2f, 0f, 0f, 0f)
        assertEquals(4f, r.x, 1e-3f)

        val vortexWind = WindField3D(
            WindConfig(mode = WindMode.VORTEX, vortexAxisY = 1f, inwardPull = 0.2f, speed = 6f),
        )
        val v = vortexWind.sample(2f, 0f, 0f, 0f)
        assertTrue("vortex should have tangential z component", abs(v.z) > 1f)
        assertTrue("vortex should pull inward along x", v.x < 0f)

        val gustWind = WindField3D(
            WindConfig(mode = WindMode.DIRECTIONAL, dirX = 1f, speed = 10f, gustAmplitude = 0.5f, gustFrequency = 1f),
        )
        val g0 = gustWind.sample(0f, 0f, 0f, 0.25f)
        val g1 = gustWind.sample(0f, 0f, 0f, 0.75f)
        assertTrue("gust should modulate wind speed over time", abs(g1.x - g0.x) > 0.5f)

        val zoneWind = WindField3D(
            WindConfig(
                mode = WindMode.DIRECTIONAL,
                speed = 0f,
                zones = listOf(
                    WindZone(
                        id = "z1",
                        shape = WindZoneShape.SPHERE,
                        centerX = 5f,
                        radius = 3f,
                        falloff = 0.5f,
                        mode = WindMode.DIRECTIONAL,
                        dirX = 0f,
                        dirY = 1f,
                        speed = 8f,
                        strength = 1f,
                    ),
                ),
            ),
        )
        assertEquals(0f, zoneWind.sample(0f, 0f, 0f, 0f).y, 1e-3f)
        assertEquals(8f, zoneWind.sample(5f, 0f, 0f, 0f).y, 1e-3f)

        val occludedWind = WindField3D(
            WindConfig(
                mode = WindMode.DIRECTIONAL,
                dirX = 1f,
                speed = 10f,
                occluders = listOf(WindOccluder(centerX = 0f, centerY = 0f, centerZ = 0f, radius = 2f, attenuation = 0.8f)),
            ),
        )
        val behind = occludedWind.sample(5f, 0f, 0f, 0f)
        val clear = occludedWind.sample(5f, 10f, 0f, 0f)
        assertTrue("occluder should attenuate downwind speed: behind=${behind.x}, clear=${clear.x}", behind.x < clear.x)
    }

    @Test
    fun allFiveColliderTypesResolveWithFrictionRestitutionAndFlags() {
        val plane = PlaneCollider(pointY = 0f, normalY = 1f, friction = 0.5f, restitution = 0.5f)
        val pHit = plane.resolve(0f, -0.1f, 0f, 4f, -10f, 0f, radius = 0.1f, dt = 0.016f)
        assertTrue(pHit.hit)
        assertEquals(0.1f, pHit.correctedY, 1e-3f)
        assertEquals(5f, pHit.velY, 1e-3f)
        assertEquals(2f, pHit.velX, 1e-3f)

        val sphere = SphereCollider(centerX = 0f, centerY = 0f, centerZ = 0f, radius = 1f, restitution = 0.4f)
        val sHit = sphere.resolve(0.8f, 0f, 0f, -5f, 0f, 0f, radius = 0.1f, dt = 0.016f)
        assertTrue(sHit.hit)
        assertTrue(sHit.correctedX >= 1.09f)
        assertTrue(sHit.velX > 0f)

        val box = BoxCollider(halfExtentX = 1f, halfExtentY = 1f, halfExtentZ = 1f, restitution = 0.2f)
        val bHit = box.resolve(0f, 0.95f, 0f, 0f, -4f, 0f, radius = 0.1f, dt = 0.016f)
        assertTrue(bHit.hit)
        assertTrue(bHit.correctedY >= 1.09f)

        val mesh = MeshAabbCollider(listOf(MeshAabb(-1f, 0f, -1f, 1f, 2f, 1f)))
        val mHit = mesh.resolve(0f, 1.95f, 0f, 0f, -3f, 0f, radius = 0.1f, dt = 0.016f)
        assertTrue(mHit.hit)
        assertTrue(mHit.correctedY >= 2.09f)

        val bounds = BoundsCollider(minX = -2f, maxX = 2f, minY = 0f, maxY = 4f, minZ = -2f, maxZ = 2f, restitution = 0.5f)
        val bdHit = bounds.resolve(2.5f, 1f, 0f, 6f, 0f, 0f, radius = 0.1f, dt = 0.016f)
        assertTrue(bdHit.hit)
        assertEquals(1.9f, bdHit.correctedX, 1e-3f)
        assertTrue(bdHit.velX < 0f)

        val set = ColliderSet()
        set.add(plane)
        val px = floatArrayOf(0f, 0f)
        val py = floatArrayOf(-0.2f, 5f)
        val pz = floatArrayOf(0f, 0f)
        val vx = floatArrayOf(0f, 0f)
        val vy = floatArrayOf(-2f, 0f)
        val vz = floatArrayOf(0f, 0f)
        val flags = ByteArray(2)
        val hits = set.resolveAll(px, py, pz, vx, vy, vz, 2, 0.016f, particleRadius = 0.05f, collisionFlags = flags)
        assertEquals(1, hits)
        assertEquals(1.toByte(), flags[0])
        assertEquals(0.toByte(), flags[1])
    }

    @Test
    fun liquidSolverStaysFiniteBoundedAndRespectsCapacity() {
        val solver = LiquidSolver(
            qualityTier = QualityTier.LOW,
            params = LiquidParams(
                minX = -2f, maxX = 2f,
                minY = 0f, maxY = 5f,
                minZ = -2f, maxZ = 2f,
                smoothingRadius = 0.35f,
                restDensity = 10f,
                pbfIterations = 3,
            ),
        )
        assertEquals(ComputeCapabilities.budgetFor(QualityTier.LOW).maxLiquidParticles, solver.capacity)

        val count = solver.capacity + 50
        val px = FloatArray(count) { ((it % 6) - 2.5f) * 0.15f }
        val py = FloatArray(count) { 1f + ((it / 6) % 6) * 0.15f }
        val pz = FloatArray(count) { ((it / 36) % 6) * 0.15f }
        val vx = FloatArray(count)
        val vy = FloatArray(count)
        val vz = FloatArray(count)
        val mass = FloatArray(count) { 1f }
        val density = FloatArray(count)

        val stepped = solver.step(px, py, pz, vx, vy, vz, mass, density, count, 1f / 60f)
        assertEquals(solver.capacity, stepped)

        var anyPositiveDensity = false
        for (i in 0 until stepped) {
            assertTrue("non-finite liquid pos at $i", px[i].isFinite() && py[i].isFinite() && pz[i].isFinite())
            assertTrue("non-finite liquid vel at $i", vx[i].isFinite() && vy[i].isFinite() && vz[i].isFinite())
            assertTrue("liquid x out of bounds: ${px[i]}", px[i] in -2.01f..2.01f)
            assertTrue("liquid y out of bounds: ${py[i]}", py[i] in -0.01f..5.01f)
            assertTrue("liquid z out of bounds: ${pz[i]}", pz[i] in -2.01f..2.01f)
            if (density[i] > 0f) anyPositiveDensity = true
        }
        assertTrue("expected non-zero SPH density response", anyPositiveDensity)
    }

    @Test
    fun fluidSolverCombustsFuelAdvectsSmokeAndStaysFinite() {
        for (useMacCormack in listOf(false, true)) {
            val solver = FluidSolver(
                qualityTier = QualityTier.LOW,
                requestedParams = FluidParams(
                    nx = 12,
                    ny = 12,
                    nz = 12,
                    useMacCormack = useMacCormack,
                    vorticityStrength = 1.5f,
                    pressureIterations = 8,
                    fuelBurnRate = 2f,
                    fuelHeatYield = 60f,
                    fuelSmokeYield = 1.0f,
                ),
            )
            solver.injectSphere(6f, 3f, 6f, radius = 1.8f, addDensity = 0.2f, addTemp = 30f, addFuel = 1.0f, addVy = 1.5f)
            val initialFuel = solver.fuel.sum()
            val initialDensity = solver.density.sum()

            repeat(5) {
                solver.step(0.05f)
            }

            val finalFuel = solver.fuel.sum()
            val finalDensity = solver.density.sum()
            assertTrue("fuel should burn down (macCormack=$useMacCormack)", finalFuel < initialFuel)
            assertTrue("burning fuel should produce smoke density (macCormack=$useMacCormack)", finalDensity > initialDensity * 0.5f)
            assertTrue("smoke should advect upward", solver.sampleDensity(6f, 5f, 6f) > 0f)

            for (i in solver.u.indices) {
                assertTrue(solver.u[i].isFinite())
                assertTrue(solver.v[i].isFinite())
                assertTrue(solver.w[i].isFinite())
                assertTrue(solver.density[i].isFinite())
                assertTrue(solver.temperature[i].isFinite())
                assertTrue(solver.fuel[i].isFinite())
            }
        }
    }

    @Test
    fun physicsPipelineFixedTimestepDeterminismTelemetryAndPerfSample() {
        val count = 128
        fun runOnce(): Triple<FloatArray, FloatArray, PhysicsTelemetry> {
            val pipeline = PhysicsPipeline(
                PipelineConfig(
                    requestedQuality = QualityTier.MEDIUM,
                    fixedDt = 1f / 60f,
                    enableForces = true,
                    enableWind = true,
                    enableColliders = true,
                ),
            )
            pipeline.wind.config = WindConfig(mode = WindMode.DIRECTIONAL, dirX = 1f, speed = 3f)
            pipeline.colliders.add(PlaneCollider(pointY = 0f, normalY = 1f))
            val px = FloatArray(count) { (it % 16) * 0.2f }
            val py = FloatArray(count) { 1.5f + (it / 16) * 0.2f }
            val pz = FloatArray(count) { 0f }
            val vx = FloatArray(count)
            val vy = FloatArray(count)
            val vz = FloatArray(count)
            val mass = FloatArray(count) { 1f }
            val temp = FloatArray(count) { 25f }
            val density = FloatArray(count) { 1f }

            var tel = pipeline.lastTelemetry
            repeat(10) {
                tel = pipeline.step(px, py, pz, vx, vy, vz, mass, temp, density, count, 1f / 60f)
            }
            return Triple(py, vy, tel)
        }

        val (pyA, vyA, telA) = runOnce()
        val (pyB, vyB, telB) = runOnce()

        assertArrayEquals(pyA, pyB, 0f)
        assertArrayEquals(vyA, vyB, 0f)
        assertEquals(telA.actualBackend, telB.actualBackend)
        assertTrue(telA.activeParticles == count)
        assertTrue(telA.activeSubsteps >= 1)
        assertTrue(telA.memoryBytesUsed > 0L)
        println("PhysicsPipeline perf: ${telA.stepMs} ms/step for $count particles on ${telA.actualBackend} (${telA.actualQuality})")
    }
}
