package app.absentmotion.vfx

import app.absentmotion.model.XmlNode
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import kotlin.math.abs

class ParticleEngineTest {

    private fun unitCubeTriangles(): List<MeshTriangle> {
        val p000 = Vec3(-1f, -1f, -1f)
        val p100 = Vec3(1f, -1f, -1f)
        val p010 = Vec3(-1f, 1f, -1f)
        val p110 = Vec3(1f, 1f, -1f)
        val p001 = Vec3(-1f, -1f, 1f)
        val p101 = Vec3(1f, -1f, 1f)
        val p011 = Vec3(-1f, 1f, 1f)
        val p111 = Vec3(1f, 1f, 1f)
        return listOf(
            MeshTriangle(p001, p101, p111), MeshTriangle(p001, p111, p011),
            MeshTriangle(p100, p000, p010), MeshTriangle(p100, p010, p110),
            MeshTriangle(p000, p001, p011), MeshTriangle(p000, p011, p010),
            MeshTriangle(p101, p100, p110), MeshTriangle(p101, p110, p111),
            MeshTriangle(p011, p111, p110), MeshTriangle(p011, p110, p010),
            MeshTriangle(p000, p100, p101), MeshTriangle(p000, p101, p001),
        )
    }

    @Test
    fun allTenEmitterTypesProduceFiniteSamples() {
        val cube = unitCubeTriangles()
        val attached = AttachedTransformProvider { id, timeSec ->
            if (id == "rig_1") Mat4.translation(Vec3(timeSec * 2f, 3f, -1f)) else null
        }
        val keyframes = listOf(
            EmitterKeyframe(0f, Vec3(0f, 0f, 0f), Vec3.UP, ratePerSec = 40f, speed = 2f),
            EmitterKeyframe(2f, Vec3(4f, 0f, 0f), Vec3.RIGHT, ratePerSec = 80f, speed = 6f),
        )

        for (type in EmitterType.entries) {
            val cfg = EmitterConfig(
                type = type,
                origin = Vec3(1f, 2f, 3f),
                direction = Vec3.UP,
                boxHalfExtents = Vec3(1.5f, 0.5f, 1.0f),
                radius = 1.2f,
                innerRadius = 0.2f,
                height = 2.0f,
                coneAngleDeg = 30f,
                speedMin = 1f,
                speedMax = 3f,
                meshTriangles = cube,
                keyframes = keyframes,
                attachedTransformId = "rig_1",
            )
            val sampler = VfxEmitterSampler(cfg, attached)
            val rng = SeededRng(42L)
            for (i in 0 until 24) {
                val sample = sampler.sample(rng, 1f)
                assertTrue("non-finite pos for $type", sample.position.isFinite())
                assertTrue("non-finite dir for $type", sample.direction.isFinite())
                assertTrue("non-finite vel for $type", sample.velocity.isFinite())
                assertTrue("dir length not unit for $type", abs(sample.direction.length() - 1f) < 1e-2f)
            }
        }
    }

    @Test
    fun meshSurfaceAndVolumeStayWithinMeshBounds() {
        val cube = unitCubeTriangles()
        val surfaceSampler = VfxEmitterSampler(
            EmitterConfig(
                type = EmitterType.MESH_SURFACE,
                origin = Vec3.ZERO,
                meshTriangles = cube,
                spreadAngleDeg = 0f,
            ),
        )
        val rngS = SeededRng(101L)
        for (i in 0 until 50) {
            val p = surfaceSampler.sample(rngS, 0f).position
            val onFace = abs(abs(p.x) - 1f) < 1e-3f || abs(abs(p.y) - 1f) < 1e-3f || abs(abs(p.z) - 1f) < 1e-3f
            assertTrue("surface point $p should lie on unit cube face", onFace)
        }

        val volumeSampler = VfxEmitterSampler(
            EmitterConfig(
                type = EmitterType.MESH_VOLUME,
                origin = Vec3.ZERO,
                meshTriangles = cube,
                spreadAngleDeg = 0f,
            ),
        )
        val rngV = SeededRng(202L)
        var strictlyInterior = 0
        for (i in 0 until 50) {
            val p = volumeSampler.sample(rngV, 0f).position
            assertTrue("volume x out of bounds: $p", p.x in -1.001f..1.001f)
            assertTrue("volume y out of bounds: $p", p.y in -1.001f..1.001f)
            assertTrue("volume z out of bounds: $p", p.z in -1.001f..1.001f)
            if (abs(p.x) < 0.99f && abs(p.y) < 0.99f && abs(p.z) < 0.99f) {
                strictlyInterior++
            }
        }
        assertTrue("expected interior samples for closed cube mesh", strictlyInterior > 0)
    }

    @Test
    fun animatedAndObjectAttachedEmittersEvaluateTransforms() {
        val animated = VfxEmitterSampler(
            EmitterConfig(
                type = EmitterType.ANIMATED,
                keyframes = listOf(
                    EmitterKeyframe(0f, Vec3(0f, 0f, 0f), Vec3.UP, ratePerSec = 10f, speed = 2f),
                    EmitterKeyframe(2f, Vec3(10f, 4f, -2f), Vec3.RIGHT, ratePerSec = 50f, speed = 6f),
                ),
            ),
        )
        val mid = animated.evaluateFrame(1f)
        assertEquals(5f, mid.origin.x, 1e-3f)
        assertEquals(2f, mid.origin.y, 1e-3f)
        assertEquals(-1f, mid.origin.z, 1e-3f)
        assertEquals(30f, mid.ratePerSec, 1e-3f)

        val attached = VfxEmitterSampler(
            EmitterConfig(type = EmitterType.OBJECT_ATTACHED, attachedTransformId = "hand"),
            AttachedTransformProvider { id, t ->
                if (id == "hand") Mat4.translation(Vec3(3f, t, 7f)) else null
            },
        )
        val frame = attached.evaluateFrame(2.5f)
        assertEquals(3f, frame.origin.x, 1e-3f)
        assertEquals(2.5f, frame.origin.y, 1e-3f)
        assertEquals(7f, frame.origin.z, 1e-3f)
    }

    @Test
    fun presetsCoverAllTenCategoriesWithSixtyEntries() {
        val all = VfxPresets.all()
        assertEquals(60, all.size)
        assertEquals(10, VfxCategory.entries.size)
        assertEquals(VfxCategory.entries, VfxPresets.categories())

        val ids = all.map { it.id }.toSet()
        assertEquals(60, ids.size)

        for (category in VfxCategory.entries) {
            val inCat = VfxPresets.byCategory(category)
            assertTrue("category $category should have at least 1 preset", inCat.isNotEmpty())
        }

        assertNotNull(VfxPresets.byId("campfire"))
        assertNotNull(VfxPresets.byId("white_smoke"))
        assertNull(VfxPresets.byId("no_such_preset"))
        assertTrue(VfxPresets.search("smoke").any { it.id == "white_smoke" })
        assertEquals(60, VfxPresets.search("   ").size)
    }

    @Test
    fun poolingEnforcesHardParticleCap() {
        val cfg = VfxSimulationConfig(
            id = "cap_test",
            name = "Cap Test",
            category = VfxCategory.FIRE,
            quality = VfxQualityProfile.PREVIEW,
            maxParticles = 999999,
            emitter = EmitterConfig(
                type = EmitterType.POINT,
                ratePerSec = 5000f,
                burstCount = 2000,
                burstTimesSec = listOf(0f),
            ),
            properties = ParticleProperties(lifetimeMin = 5f, lifetimeMax = 5f),
        )
        val sim = ParticleSimulation(cfg)
        assertEquals(VfxQualityProfile.PREVIEW.maxParticles, sim.config.maxParticles)

        repeat(20) {
            sim.step(0.05f)
            assertTrue(
                "active count ${sim.activeCount} exceeded cap ${VfxQualityProfile.PREVIEW.maxParticles}",
                sim.activeCount <= VfxQualityProfile.PREVIEW.maxParticles,
            )
        }
        assertEquals(VfxQualityProfile.PREVIEW.maxParticles, sim.activeCount)
    }

    @Test
    fun subEmissionTriggersOnBirthDeathAndCollision() {
        val birthSim = ParticleSimulation(
            VfxSimulationConfig(
                id = "sub_birth",
                name = "Sub Birth",
                category = VfxCategory.EXPLOSION,
                emitter = EmitterConfig(ratePerSec = 0f, burstCount = 1, burstTimesSec = listOf(0f)),
                properties = ParticleProperties(lifetimeMin = 2f, lifetimeMax = 2f),
                subEmitters = listOf(
                    SubEmitterConfig("b1", SubEmitterTrigger.ON_BIRTH, count = 4, probability = 1f),
                ),
            ),
        )
        birthSim.step(0.02f)
        assertEquals(5, birthSim.activeCount)
        assertEquals(4, birthSim.activeParticles().count { it.parentId > 0L })

        val deathSim = ParticleSimulation(
            VfxSimulationConfig(
                id = "sub_death",
                name = "Sub Death",
                category = VfxCategory.EXPLOSION,
                emitter = EmitterConfig(ratePerSec = 0f, burstCount = 1, burstTimesSec = listOf(0f)),
                properties = ParticleProperties(lifetimeMin = 0.05f, lifetimeMax = 0.05f),
                subEmitters = listOf(
                    SubEmitterConfig("d1", SubEmitterTrigger.ON_DEATH, count = 3, probability = 1f, lifetimeScale = 4f),
                ),
            ),
        )
        deathSim.step(0.06f)
        assertEquals(3, deathSim.activeCount)
        assertTrue(deathSim.activeParticles().all { it.parentId > 0L })

        val collideHook = object : VfxStepHook {
            override fun onBeforeIntegrate(
                positionsX: FloatArray,
                positionsY: FloatArray,
                positionsZ: FloatArray,
                velocitiesX: FloatArray,
                velocitiesY: FloatArray,
                velocitiesZ: FloatArray,
                masses: FloatArray,
                temperatures: FloatArray,
                densities: FloatArray,
                count: Int,
                dt: Float,
                timeSec: Float,
            ) {}

            override fun onAfterIntegrate(
                positionsX: FloatArray,
                positionsY: FloatArray,
                positionsZ: FloatArray,
                velocitiesX: FloatArray,
                velocitiesY: FloatArray,
                velocitiesZ: FloatArray,
                collided: BooleanArray,
                count: Int,
                dt: Float,
                timeSec: Float,
            ) {
                for (i in 0 until count) {
                    collided[i] = true
                }
            }
        }
        val collideSim = ParticleSimulation(
            VfxSimulationConfig(
                id = "sub_collide",
                name = "Sub Collide",
                category = VfxCategory.WATER,
                emitter = EmitterConfig(ratePerSec = 0f, burstCount = 1, burstTimesSec = listOf(0f)),
                properties = ParticleProperties(lifetimeMin = 2f, lifetimeMax = 2f, collisionEnabled = true),
                subEmitters = listOf(
                    SubEmitterConfig("c1", SubEmitterTrigger.ON_COLLISION, count = 2, probability = 1f),
                ),
            ),
            stepHook = collideHook,
        )
        collideSim.step(0.02f)
        assertEquals(3, collideSim.activeCount)
        assertTrue(collideSim.activeParticles().any { it.collided })
    }

    @Test
    fun trailRingBufferRespectsCapacity() {
        val sim = ParticleSimulation(
            VfxSimulationConfig(
                id = "trail_test",
                name = "Trail Test",
                category = VfxCategory.FIRE,
                emitter = EmitterConfig(ratePerSec = 0f, burstCount = 1, burstTimesSec = listOf(0f), speedMin = 2f, speedMax = 2f),
                properties = ParticleProperties(
                    lifetimeMin = 3f,
                    lifetimeMax = 3f,
                    trailsEnabled = true,
                    trailLength = 4,
                    trailSampleIntervalSec = 0.01f,
                ),
            ),
        )
        repeat(10) { sim.step(0.02f) }
        val p = sim.activeParticles().single()
        assertTrue(p.trailId >= 0)
        val trail = sim.getTrail(p.trailId)
        assertEquals(4, trail.size)
        assertTrue(trail.last().age >= trail.first().age)
    }

    @Test
    fun depthSortingAndLodThinningWorkInSnapshot() {
        val cfg = VfxSimulationConfig(
            id = "sort_lod",
            name = "Sort LOD",
            category = VfxCategory.ATMOSPHERIC,
            quality = VfxQualityProfile.PREVIEW,
            emitter = EmitterConfig(
                type = EmitterType.BOX,
                boxHalfExtents = Vec3(5f, 5f, 5f),
                ratePerSec = 0f,
                burstCount = 20,
                burstTimesSec = listOf(0f),
            ),
            properties = ParticleProperties(lifetimeMin = 3f, lifetimeMax = 3f, depthSort = true),
        )
        val sim = ParticleSimulation(cfg)
        sim.step(0.02f)
        val cam = Vec3(0f, 0f, 10f)
        val snap = sim.buildRenderSnapshot(cameraPosition = cam)
        assertEquals(10, snap.count)

        var prevDistSq = Float.POSITIVE_INFINITY
        for (i in 0 until snap.count) {
            val o = i * 3
            val distSq = Vec3(snap.positions[o], snap.positions[o + 1], snap.positions[o + 2]).distanceSqTo(cam)
            assertTrue("expected descending depth order at $i", distSq <= prevDistSq + 1e-4f)
            prevDistSq = distSq
        }
        assertTrue(snap.batches.isNotEmpty())
        assertEquals(snap.count, snap.batches.sumOf { it.count })
    }

    @Test
    fun identicalSeedsReplayDeterministically() {
        val cfg = VfxSimulationConfig(
            id = "det",
            name = "Determinism",
            category = VfxCategory.ENERGY_SCIFI,
            seed = 987654L,
            emitter = EmitterConfig(type = EmitterType.SPHERE, radius = 0.8f, ratePerSec = 100f),
            properties = ParticleProperties(lifetimeMin = 1f, lifetimeMax = 2f, turbulenceStrength = 1.2f),
        )
        val a = ParticleSimulation(cfg)
        val b = ParticleSimulation(cfg)
        repeat(15) {
            a.step(0.03f)
            b.step(0.03f)
        }
        val sa = a.buildRenderSnapshot()
        val sb = b.buildRenderSnapshot()
        assertEquals(sa.count, sb.count)
        assertArrayEquals(sa.positions, sb.positions, 0f)
        assertArrayEquals(sa.velocities, sb.velocities, 0f)
        assertArrayEquals(sa.colorsArgb, sb.colorsArgb)
        assertArrayEquals(sa.sizes, sb.sizes, 0f)
        assertArrayEquals(sa.ages, sb.ages, 0f)
        assertArrayEquals(sa.opacities, sb.opacities, 0f)
        assertArrayEquals(sa.rotations, sb.rotations, 0f)
    }

    @Test
    fun particleCacheBinaryRoundTripAndLruEviction() {
        val count = 2000
        fun makeSnap(frame: Int): RenderSnapshot = RenderSnapshot(
            frameIndex = frame,
            timeSec = frame / 30f,
            count = count,
            positions = FloatArray(count * 3) { (it + frame).toFloat() * 0.1f },
            velocities = FloatArray(count * 3) { (it - frame).toFloat() * 0.05f },
            colorsArgb = IntArray(count) { 0xFF000000.toInt() or (it + frame) },
            sizes = FloatArray(count) { 0.25f + (it % 5) * 0.1f },
            ages = FloatArray(count) { frame * 0.033f },
            opacities = FloatArray(count) { 0.8f },
            rotations = FloatArray(count) { it * 0.01f },
        )

        val original = makeSnap(3)
        val encoded = ParticleCache.encodeSnapshot(original)
        val decoded = ParticleCache.decodeSnapshot(encoded)
        assertEquals(original, decoded)

        try {
            val corrupted = encoded.copyOf()
            corrupted[0] = 0x00
            ParticleCache.decodeSnapshot(corrupted)
            fail("expected exception on invalid magic")
        } catch (_: IllegalArgumentException) {
        }

        val cache = ParticleCache(budgetBytes = 256L * 1024L)
        val cfgHash = 12345
        val s0 = makeSnap(0)
        val s1 = makeSnap(1)
        val s2 = makeSnap(2)
        val s3 = makeSnap(3)
        val s4 = makeSnap(4)
        cache.put(cfgHash, s0)
        cache.put(cfgHash, s1)
        cache.put(cfgHash, s2)
        cache.put(cfgHash, s3)
        cache.put(cfgHash, s4)

        val status = cache.status()
        assertTrue("bytesUsed ${status.bytesUsed} should stay within budget ${status.budgetBytes}", status.bytesUsed <= status.budgetBytes)
        assertNull("oldest frame should be evicted under LRU budget", cache.get(cfgHash, 0))
        assertNotNull("most recent frame should stay cached", cache.get(cfgHash, 4))
        assertEquals(4, cache.nearestAtOrBefore(cfgHash, 10)?.frameIndex)
    }

    @Test
    fun particleXmlCodecRoundTripsIntoXmlNode() {
        val cfg = VfxSimulationConfig(
            id = "xml_sim_1",
            name = "XML Fire",
            category = VfxCategory.FIRE,
            presetId = "campfire",
            seed = 777L,
            quality = VfxQualityProfile.HIGH,
            maxParticles = 3000,
            startTimeSec = 1f,
            endTimeSec = 8f,
            fps = 60f,
            loop = false,
            emitter = EmitterConfig(
                type = EmitterType.MESH_SURFACE,
                origin = Vec3(1f, 2f, 3f),
                rotation = Quat.fromEuler(0.1f, 0.2f, 0.3f),
                direction = Vec3(0f, 1f, 0f),
                boxHalfExtents = Vec3(2f, 3f, 4f),
                radius = 1.5f,
                innerRadius = 0.3f,
                height = 2.5f,
                coneAngleDeg = 35f,
                shellOnly = true,
                ratePerSec = 120f,
                burstCount = 15,
                burstTimesSec = listOf(0.5f, 1.5f),
                speedMin = 2f,
                speedMax = 5f,
                spreadAngleDeg = 22f,
                velocityInheritance = 0.4f,
                meshTriangles = listOf(MeshTriangle(Vec3.ZERO, Vec3.RIGHT, Vec3.UP)),
                keyframes = listOf(EmitterKeyframe(0f, Vec3.ZERO, Vec3.UP, 50f, 3f)),
                attachedTransformId = "anchor_a",
            ),
            properties = ParticleProperties(
                lifetimeMin = 0.5f,
                lifetimeMax = 2.2f,
                sizeMin = 0.1f,
                sizeMax = 0.5f,
                massMin = 0.5f,
                massMax = 1.5f,
                density = 2.0f,
                initialTemperature = 450f,
                spinMinDeg = -90f,
                spinMaxDeg = 90f,
                drag = 0.3f,
                gravityScale = -0.2f,
                buoyancy = 1.4f,
                turbulenceStrength = 0.9f,
                viscosity = 0.25f,
                collisionEnabled = true,
                materialId = 7,
                shape = ParticleShapeKind.FLAME,
                blendMode = BlendModeVfx.ADDITIVE,
                trailsEnabled = true,
                trailLength = 12,
                trailSampleIntervalSec = 0.02f,
                glowIntensity = 1.5f,
                depthSort = false,
            ),
            subEmitters = listOf(
                SubEmitterConfig(
                    id = "sub_1",
                    trigger = SubEmitterTrigger.ON_DEATH,
                    presetId = "embers",
                    count = 5,
                    probability = 0.75f,
                    colorArgb = 0xFFFF8800.toInt(),
                ),
            ),
        )

        val layerNode = XmlNode("shape", attrs = mapOf("id" to "10"))
        val updatedLayer = ParticleXmlCodec.attachToLayer(layerNode, cfg)
        val decoded = ParticleXmlCodec.readFromLayer(updatedLayer)
        assertNotNull(decoded)
        assertEquals(cfg.id, decoded!!.id)
        assertEquals(cfg.name, decoded.name)
        assertEquals(cfg.category, decoded.category)
        assertEquals(cfg.presetId, decoded.presetId)
        assertEquals(cfg.seed, decoded.seed)
        assertEquals(cfg.quality, decoded.quality)
        assertEquals(cfg.maxParticles, decoded.maxParticles)
        assertEquals(cfg.fps, decoded.fps, 1e-4f)
        assertFalse(decoded.loop)
        assertEquals(EmitterType.MESH_SURFACE, decoded.emitter.type)
        assertEquals(listOf(0.5f, 1.5f), decoded.emitter.burstTimesSec)
        assertEquals(1, decoded.emitter.meshTriangles.size)
        assertEquals(1, decoded.emitter.keyframes.size)
        assertEquals("anchor_a", decoded.emitter.attachedTransformId)
        assertEquals(ParticleShapeKind.FLAME, decoded.properties.shape)
        assertEquals(BlendModeVfx.ADDITIVE, decoded.properties.blendMode)
        assertTrue(decoded.properties.trailsEnabled)
        assertEquals(12, decoded.properties.trailLength)
        assertEquals(1, decoded.subEmitters.size)
        assertEquals("sub_1", decoded.subEmitters[0].id)
        assertEquals(SubEmitterTrigger.ON_DEATH, decoded.subEmitters[0].trigger)
        assertEquals(0xFFFF8800.toInt(), decoded.subEmitters[0].colorArgb)
    }

    @Test
    fun vfxEngineLifecycleCreateStartPauseStepResetBakeRemove() {
        val engine = VfxEngine()
        val sim = engine.createFromPreset("white_smoke", id = "smoke_1", quality = VfxQualityProfile.PREVIEW, seed = 55L)
        assertNotNull(sim)
        assertEquals(1, engine.listSimulations().size)
        assertEquals(SimulationState.IDLE, sim!!.state)

        assertTrue(engine.start("smoke_1"))
        assertEquals(SimulationState.RUNNING, sim.state)

        val snap = engine.step("smoke_1", 1f / 30f)
        assertNotNull(snap)
        assertTrue(snap!!.frameIndex >= 1)

        assertTrue(engine.pause("smoke_1"))
        assertEquals(SimulationState.PAUSED, sim.state)

        assertTrue(engine.reset("smoke_1"))
        assertEquals(SimulationState.IDLE, sim.state)
        assertEquals(0, sim.activeCount)

        var progressCalls = 0
        val cacheStatus = engine.bake("smoke_1", startSec = 0f, endSec = 0.2f) { _, _ ->
            progressCalls++
        }
        assertNotNull(cacheStatus)
        assertEquals(SimulationState.BAKED, sim.state)
        assertTrue(progressCalls > 0)
        assertTrue(cacheStatus!!.cachedFrames > 0)

        val cached = engine.snapshotAt("smoke_1", 1)
        assertNotNull(cached)
        assertTrue((engine.cacheStatus("smoke_1")?.hitCount ?: 0L) >= 1L)

        assertTrue(engine.removeSimulation("smoke_1"))
        assertNull(engine.getSimulation("smoke_1"))
        assertTrue(engine.listSimulations().isEmpty())
    }
}
