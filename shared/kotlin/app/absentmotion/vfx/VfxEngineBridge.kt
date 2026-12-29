package app.absentmotion.vfx

import app.absentmotion.mcp.adapters.AdapterResult
import app.absentmotion.mcp.adapters.VfxAdapterBridge
import app.absentmotion.vfx.physics.BoxCollider
import app.absentmotion.vfx.physics.ComputeBackend
import app.absentmotion.vfx.physics.ComputeCapabilities
import app.absentmotion.vfx.physics.ComputeCapability
import app.absentmotion.vfx.physics.FluidParams
import app.absentmotion.vfx.physics.ForceParams
import app.absentmotion.vfx.physics.HardwareProbe
import app.absentmotion.vfx.physics.LiquidParams
import app.absentmotion.vfx.physics.PhysicsPipeline
import app.absentmotion.vfx.physics.PipelineConfig
import app.absentmotion.vfx.physics.PlaneCollider
import app.absentmotion.vfx.physics.QualityTier
import app.absentmotion.vfx.physics.SphereCollider
import app.absentmotion.vfx.physics.VfxCollider
import app.absentmotion.vfx.physics.WindConfig
import app.absentmotion.vfx.physics.WindMode
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

class PhysicsPipelineStepHook(
    val pipeline: PhysicsPipeline,
    @Volatile var particleRadius: Float = 0.05f,
) : VfxStepHook {
    private var collisionFlags = ByteArray(0)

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
    ) {
        if (count <= 0 || !dt.isFinite() || dt <= 0f) return
        val capped = minOf(count, pipeline.qualityResolution.budget.maxParticles)
        if (pipeline.config.enableForces) {
            pipeline.forces.applyForces(
                positionsX, positionsY, positionsZ,
                velocitiesX, velocitiesY, velocitiesZ,
                masses, temperatures, densities,
                capped, dt, timeSec,
            )
        }
        if (pipeline.config.enableWind) {
            pipeline.wind.applyWind(
                positionsX, positionsY, positionsZ,
                velocitiesX, velocitiesY, velocitiesZ,
                masses, capped, dt, timeSec, pipeline.config.windCoupling,
            )
        }
        if (pipeline.config.enableFluid) {
            val fluid = pipeline.fluidSolver
            if (fluid != null) {
                fluid.step(dt)
                fluid.applyToParticles(
                    positionsX, positionsY, positionsZ,
                    velocitiesX, velocitiesY, velocitiesZ,
                    capped, dt, pipeline.config.fluidCoupling,
                )
            }
        }
    }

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
        if (count <= 0 || !dt.isFinite() || dt <= 0f) return
        val capped = minOf(count, pipeline.qualityResolution.budget.maxParticles)
        if (pipeline.config.enableLiquid) {
            val liquid = pipeline.liquidSolver
            if (liquid != null) {
                val massScratch = FloatArray(capped) { 1f }
                val densityScratch = FloatArray(capped) { 1000f }
                val liquidCap = minOf(capped, pipeline.qualityResolution.budget.maxLiquidParticles)
                liquid.step(
                    positionsX, positionsY, positionsZ,
                    velocitiesX, velocitiesY, velocitiesZ,
                    massScratch, densityScratch,
                    liquidCap, dt,
                )
            }
        }
        if (pipeline.config.enableColliders) {
            if (collisionFlags.size < count) {
                collisionFlags = ByteArray(count)
            } else {
                for (i in 0 until count) collisionFlags[i] = 0
            }
            pipeline.colliders.resolveAll(
                positionsX, positionsY, positionsZ,
                velocitiesX, velocitiesY, velocitiesZ,
                capped, dt, particleRadius, collisionFlags,
            )
            for (i in 0 until capped) {
                if (collisionFlags[i].toInt() != 0) {
                    collided[i] = true
                }
            }
        }
    }
}

private data class ForceEntry(
    val id: String,
    val type: String,
    val strength: Float,
    val params: JSONObject,
)

private data class ColliderEntry(
    val id: String,
    val type: String,
    val collider: VfxCollider,
    val params: JSONObject,
)

private class ManagedVfxSystem(
    val id: String,
    val pipeline: PhysicsPipeline,
    val hook: PhysicsPipelineStepHook,
    val forces: LinkedHashMap<String, ForceEntry> = LinkedHashMap(),
    val colliders: LinkedHashMap<String, ColliderEntry> = LinkedHashMap(),
)

class VfxEngineBridge(
    cacheDir: File? = null,
    private val probe: HardwareProbe = HardwareProbe(),
) : VfxAdapterBridge {
    val engine: VfxEngine = VfxEngine(cacheDir = cacheDir)
    val capability: ComputeCapability = ComputeCapabilities.detectCapability(probe)

    private val systems = ConcurrentHashMap<String, ManagedVfxSystem>()
    private val forceIdSeq = AtomicLong(1L)
    private val colliderIdSeq = AtomicLong(1L)

    override val isAvailable: Boolean = true

    override val gpuComputeAvailable: Boolean
        get() = capability.selectedBackend == ComputeBackend.VULKAN_COMPUTE ||
            capability.selectedBackend == ComputeBackend.GLES_COMPUTE

    override fun listPresets(category: String?, query: String?): AdapterResult {
        val normalizedCategory = category?.trim()?.uppercase(Locale.US)?.takeIf { it.isNotEmpty() }
        val normalizedQuery = query?.trim()?.lowercase(Locale.US)?.takeIf { it.isNotEmpty() }
        val matched = VfxPresets.all().filter { preset ->
            val catOk = normalizedCategory == null ||
                preset.category.name == normalizedCategory ||
                preset.category.displayName.uppercase(Locale.US) == normalizedCategory
            val queryOk = normalizedQuery == null ||
                preset.id.lowercase(Locale.US).contains(normalizedQuery) ||
                preset.name.lowercase(Locale.US).contains(normalizedQuery) ||
                preset.description.lowercase(Locale.US).contains(normalizedQuery) ||
                preset.category.displayName.lowercase(Locale.US).contains(normalizedQuery)
            catOk && queryOk
        }
        val array = JSONArray()
        for (preset in matched) {
            array.put(
                JSONObject()
                    .put("id", preset.id)
                    .put("name", preset.name)
                    .put("category", preset.category.name)
                    .put("categoryLabel", preset.category.displayName)
                    .put("description", preset.description)
                    .put("emitterType", preset.config.emitter.type.name)
                    .put("defaultMaxParticles", preset.config.maxParticles),
            )
        }
        return AdapterResult.ok(
            "vfx.list_presets",
            JSONObject()
                .put("total", matched.size)
                .put("backend", capability.selectedBackend.displayName)
                .put("gpuComputeAvailable", gpuComputeAvailable)
                .put("presets", array),
        )
    }

    override fun createSystem(args: JSONObject): AdapterResult {
        val presetId = args.optString("presetId", "").trim().takeIf { it.isNotEmpty() }
        val name = args.optString("name", "").trim()
        val quality = parseQualityProfile(args.optString("quality", ""))
        val tier = toPhysicsQualityTier(quality)
        val seed = if (args.has("seed")) args.optLong("seed", 1337L) else 1337L

        val baseConfig = if (presetId != null) {
            val preset = VfxPresets.byId(presetId)
                ?: return AdapterResult.notFound("vfx.create_system", "VFX preset not found: $presetId")
            preset.config
        } else {
            VfxSimulationConfig(
                id = "",
                name = name.ifEmpty { "Particle System" },
                category = parseCategory(args.optString("category", "")),
                quality = quality,
                maxParticles = quality.maxParticles,
                seed = seed,
            )
        }

        val requestedMax = if (args.has("maxParticles")) {
            args.optInt("maxParticles", baseConfig.maxParticles).coerceIn(1, 200_000)
        } else {
            quality.maxParticles
        }
        val enableLiquid = if (args.has("enableLiquid")) {
            args.optBoolean("enableLiquid", false)
        } else {
            baseConfig.category == VfxCategory.WATER
        }
        val enableFluid = if (args.has("enableFluid")) {
            args.optBoolean("enableFluid", false)
        } else {
            baseConfig.category == VfxCategory.SMOKE || baseConfig.category == VfxCategory.FIRE
        }

        val pipeline = PhysicsPipeline(
            config = PipelineConfig(
                requestedQuality = tier,
                enableForces = true,
                enableWind = true,
                enableColliders = true,
                enableLiquid = enableLiquid,
                enableFluid = enableFluid,
            ),
            probe = probe,
        )
        val baseProps = baseConfig.properties
        pipeline.forces.params = ForceParams(
            gravityY = -9.81f * baseProps.gravityScale,
            buoyancy = baseProps.buoyancy,
            linearDrag = baseProps.drag,
            turbulenceStrength = baseProps.turbulenceStrength,
        )
        val hook = PhysicsPipelineStepHook(pipeline)
        val simConfig = baseConfig.copy(
            id = "",
            name = name.ifEmpty { baseConfig.name },
            quality = quality,
            maxParticles = minOf(requestedMax, pipeline.qualityResolution.budget.maxParticles),
            seed = seed,
        )
        val sim = engine.createSimulation(simConfig, stepHook = hook)
        val managed = ManagedVfxSystem(sim.config.id, pipeline, hook)
        if (baseProps.collisionEnabled) {
            val floor = PlaneCollider(pointY = 0f, normalY = 1f, friction = 0.25f, restitution = 0.35f)
            val cid = "col_floor_${colliderIdSeq.getAndIncrement()}"
            managed.colliders[cid] = ColliderEntry(cid, "plane", floor, JSONObject().put("pointY", 0.0))
            pipeline.colliders.add(floor)
        }
        systems[sim.config.id] = managed

        return AdapterResult.ok(
            "vfx.create_system",
            systemSummaryJson(sim, managed),
        )
    }

    override fun getSystem(systemId: String): AdapterResult {
        val sim = engine.getSimulation(systemId)
            ?: return AdapterResult.notFound("vfx.get_system", "VFX system not found: $systemId")
        val managed = systems[systemId]
            ?: return AdapterResult.notFound("vfx.get_system", "VFX physics pipeline not found: $systemId")
        return AdapterResult.ok("vfx.get_system", systemDetailJson(sim, managed))
    }

    override fun updateEmitter(systemId: String, args: JSONObject): AdapterResult {
        val sim = engine.getSimulation(systemId)
            ?: return AdapterResult.notFound("vfx.update_emitter", "VFX system not found: $systemId")
        val current = sim.config.emitter
        val shapeStr = args.optString("shape", "").trim().ifEmpty { args.optString("type", "").trim() }
        val newType = if (shapeStr.isNotEmpty()) parseEmitterType(shapeStr, current.type) else current.type
        val rate = if (args.has("rate")) {
            args.optDouble("rate", current.ratePerSec.toDouble()).toFloat().coerceAtLeast(0f)
        } else {
            current.ratePerSec
        }
        val speedMin: Float
        val speedMax: Float
        if (args.has("speed")) {
            val s = args.optDouble("speed", current.speedMax.toDouble()).toFloat().coerceAtLeast(0f)
            speedMin = (s * 0.7f).coerceAtLeast(0f)
            speedMax = s
        } else {
            speedMin = current.speedMin
            speedMax = current.speedMax
        }
        val spread = if (args.has("spread")) {
            args.optDouble("spread", current.spreadAngleDeg.toDouble()).toFloat().coerceIn(0f, 180f)
        } else {
            current.spreadAngleDeg
        }
        val radius = if (args.has("radius")) {
            args.optDouble("radius", current.radius.toDouble()).toFloat().coerceAtLeast(0.01f)
        } else {
            current.radius
        }
        val origin = args.optJSONArray("origin")?.takeIf { it.length() >= 3 }?.let { arr ->
            Vec3(
                arr.optDouble(0, current.origin.x.toDouble()).toFloat(),
                arr.optDouble(1, current.origin.y.toDouble()).toFloat(),
                arr.optDouble(2, current.origin.z.toDouble()).toFloat(),
            )
        } ?: current.origin
        val direction = args.optJSONArray("direction")?.takeIf { it.length() >= 3 }?.let { arr ->
            Vec3(
                arr.optDouble(0, current.direction.x.toDouble()).toFloat(),
                arr.optDouble(1, current.direction.y.toDouble()).toFloat(),
                arr.optDouble(2, current.direction.z.toDouble()).toFloat(),
            ).normalized()
        } ?: current.direction
        val updated = current.copy(
            type = newType,
            ratePerSec = rate,
            speedMin = speedMin,
            speedMax = speedMax,
            spreadAngleDeg = spread,
            radius = radius,
            origin = origin,
            direction = direction,
        )
        engine.updateEmitter(systemId, updated)
        return AdapterResult.ok(
            "vfx.update_emitter",
            JSONObject()
                .put("systemId", systemId)
                .put("emitter", emitterJson(updated)),
        )
    }

    override fun addForce(systemId: String, args: JSONObject): AdapterResult {
        val managed = systems[systemId]
            ?: return AdapterResult.notFound("vfx.add_force", "VFX system not found: $systemId")
        val type = args.optString("type", "").trim().lowercase(Locale.US)
        if (type !in SUPPORTED_FORCES) {
            return AdapterResult.invalid("vfx.add_force", "Unsupported force type: $type")
        }
        val strength = args.optDouble("strength", 1.0).toFloat()
        val params = args.optJSONObject("params") ?: JSONObject()
        val forceId = "force_${forceIdSeq.getAndIncrement()}"
        synchronized(managed) {
            managed.forces[forceId] = ForceEntry(forceId, type, strength, JSONObject(params.toString()))
            rebuildForces(managed)
        }
        return AdapterResult.ok(
            "vfx.add_force",
            JSONObject()
                .put("systemId", systemId)
                .put("forceId", forceId)
                .put("type", type)
                .put("strength", strength.toDouble())
                .put("forceCount", managed.forces.size),
        )
    }

    override fun removeForce(systemId: String, forceId: String): AdapterResult {
        val managed = systems[systemId]
            ?: return AdapterResult.notFound("vfx.remove_force", "VFX system not found: $systemId")
        val removed = synchronized(managed) {
            val item = managed.forces.remove(forceId)
            if (item != null) rebuildForces(managed)
            item != null
        }
        if (!removed) {
            return AdapterResult.notFound("vfx.remove_force", "Force not found: $forceId")
        }
        return AdapterResult.ok(
            "vfx.remove_force",
            JSONObject()
                .put("systemId", systemId)
                .put("removedForceId", forceId)
                .put("forceCount", managed.forces.size),
        )
    }

    override fun addCollider(systemId: String, args: JSONObject): AdapterResult {
        val managed = systems[systemId]
            ?: return AdapterResult.notFound("vfx.add_collider", "VFX system not found: $systemId")
        val type = args.optString("type", "").trim().lowercase(Locale.US)
        val params = args.optJSONObject("params") ?: JSONObject()
        val warnings = ArrayList<String>()
        val collider: VfxCollider = when (type) {
            "plane" -> PlaneCollider(
                pointX = params.optDouble("pointX", 0.0).toFloat(),
                pointY = params.optDouble("pointY", 0.0).toFloat(),
                pointZ = params.optDouble("pointZ", 0.0).toFloat(),
                normalX = params.optDouble("normalX", 0.0).toFloat(),
                normalY = params.optDouble("normalY", 1.0).toFloat(),
                normalZ = params.optDouble("normalZ", 0.0).toFloat(),
                friction = params.optDouble("friction", 0.25).toFloat(),
                restitution = params.optDouble("restitution", 0.35).toFloat(),
            )
            "sphere" -> SphereCollider(
                centerX = params.optDouble("centerX", 0.0).toFloat(),
                centerY = params.optDouble("centerY", 0.0).toFloat(),
                centerZ = params.optDouble("centerZ", 0.0).toFloat(),
                radius = params.optDouble("radius", 1.0).toFloat().coerceAtLeast(0.05f),
                friction = params.optDouble("friction", 0.2).toFloat(),
                restitution = params.optDouble("restitution", 0.4).toFloat(),
            )
            "box" -> BoxCollider(
                centerX = params.optDouble("centerX", 0.0).toFloat(),
                centerY = params.optDouble("centerY", 0.0).toFloat(),
                centerZ = params.optDouble("centerZ", 0.0).toFloat(),
                halfExtentX = params.optDouble("halfExtentX", 1.0).toFloat().coerceAtLeast(0.05f),
                halfExtentY = params.optDouble("halfExtentY", 1.0).toFloat().coerceAtLeast(0.05f),
                halfExtentZ = params.optDouble("halfExtentZ", 1.0).toFloat().coerceAtLeast(0.05f),
                friction = params.optDouble("friction", 0.2).toFloat(),
                restitution = params.optDouble("restitution", 0.35).toFloat(),
            )
            "capsule" -> {
                warnings.add("Capsule collider approximated with bounding BoxCollider in CPU physics pipeline.")
                val r = params.optDouble("radius", 0.5).toFloat().coerceAtLeast(0.05f)
                val h = params.optDouble("height", 2.0).toFloat().coerceAtLeast(0.1f)
                BoxCollider(
                    centerX = params.optDouble("centerX", 0.0).toFloat(),
                    centerY = params.optDouble("centerY", 0.0).toFloat(),
                    centerZ = params.optDouble("centerZ", 0.0).toFloat(),
                    halfExtentX = r,
                    halfExtentY = h * 0.5f,
                    halfExtentZ = r,
                    friction = params.optDouble("friction", 0.2).toFloat(),
                    restitution = params.optDouble("restitution", 0.35).toFloat(),
                )
            }
            else -> return AdapterResult.invalid("vfx.add_collider", "Unsupported collider type: $type")
        }
        val colliderId = "col_${colliderIdSeq.getAndIncrement()}"
        synchronized(managed) {
            managed.colliders[colliderId] = ColliderEntry(colliderId, type, collider, JSONObject(params.toString()))
            rebuildColliders(managed)
        }
        return AdapterResult.ok(
            "vfx.add_collider",
            JSONObject()
                .put("systemId", systemId)
                .put("colliderId", colliderId)
                .put("type", type)
                .put("colliderCount", managed.colliders.size),
            warnings = warnings,
        )
    }

    override fun removeCollider(systemId: String, colliderId: String): AdapterResult {
        val managed = systems[systemId]
            ?: return AdapterResult.notFound("vfx.remove_collider", "VFX system not found: $systemId")
        val removed = synchronized(managed) {
            val item = managed.colliders.remove(colliderId)
            if (item != null) rebuildColliders(managed)
            item != null
        }
        if (!removed) {
            return AdapterResult.notFound("vfx.remove_collider", "Collider not found: $colliderId")
        }
        return AdapterResult.ok(
            "vfx.remove_collider",
            JSONObject()
                .put("systemId", systemId)
                .put("removedColliderId", colliderId)
                .put("colliderCount", managed.colliders.size),
        )
    }

    override fun stepPreview(systemId: String, timeSec: Float, maxSamples: Int): AdapterResult {
        val sim = engine.getSimulation(systemId)
            ?: return AdapterResult.notFound("vfx.step_preview", "VFX system not found: $systemId")
        val managed = systems[systemId]
            ?: return AdapterResult.notFound("vfx.step_preview", "VFX physics pipeline not found: $systemId")
        val targetTime = if (timeSec.isFinite()) timeSec.coerceAtLeast(0f) else 0f
        sim.seek(targetTime)
        val snap = sim.buildRenderSnapshot()
        val limit = maxSamples.coerceIn(0, 2000).coerceAtMost(snap.count)
        val samples = JSONArray()
        for (i in 0 until limit) {
            val b = i * 3
            samples.put(
                JSONObject()
                    .put("x", snap.positions[b].toDouble())
                    .put("y", snap.positions[b + 1].toDouble())
                    .put("z", snap.positions[b + 2].toDouble())
                    .put("vx", snap.velocities[b].toDouble())
                    .put("vy", snap.velocities[b + 1].toDouble())
                    .put("vz", snap.velocities[b + 2].toDouble())
                    .put("size", snap.sizes[i].toDouble())
                    .put("opacity", snap.opacities[i].toDouble())
                    .put("age", snap.ages[i].toDouble())
                    .put("colorArgb", snap.colorsArgb[i]),
            )
        }
        val telemetry = managed.pipeline.lastTelemetry
        return AdapterResult.ok(
            "vfx.step_preview",
            JSONObject()
                .put("systemId", systemId)
                .put("timeSec", snap.timeSec.toDouble())
                .put("frameIndex", snap.frameIndex)
                .put("activeCount", snap.count)
                .put("sampledCount", limit)
                .put("backend", telemetry.actualBackend.displayName)
                .put("actualQuality", telemetry.actualQuality.displayName)
                .put("downgraded", telemetry.downgraded)
                .put("samples", samples),
        )
    }

    override fun bakeCache(systemId: String, args: JSONObject): AdapterResult {
        val sim = engine.getSimulation(systemId)
            ?: return AdapterResult.notFound("vfx.bake_cache", "VFX system not found: $systemId")
        val startSec = if (args.has("startSec")) args.optDouble("startSec", 0.0).toFloat() else sim.config.startTimeSec
        val endSec = if (args.has("endSec")) args.optDouble("endSec", sim.config.endTimeSec.toDouble()).toFloat() else sim.config.endTimeSec
        if (endSec < startSec) {
            return AdapterResult.invalid("vfx.bake_cache", "endSec must be >= startSec.")
        }
        val persistToDisk = args.optBoolean("persistToDisk", false)
        val status = engine.bake(systemId, startSec = startSec, endSec = endSec, persistToDisk = persistToDisk)
            ?: return AdapterResult.fail("vfx.bake_cache", "INTERNAL_ERROR", "Failed to bake VFX cache.")
        return AdapterResult.ok(
            "vfx.bake_cache",
            JSONObject()
                .put("systemId", systemId)
                .put("cachedFrames", status.cachedFrames)
                .put("totalBakeFrames", status.totalBakeFrames)
                .put("bytesUsed", status.bytesUsed)
                .put("budgetBytes", status.budgetBytes)
                .put("diskBacked", status.diskBacked),
        )
    }

    private fun rebuildForces(managed: ManagedVfxSystem) {
        var gx = 0f
        var gy = 0f
        var gz = 0f
        var linearDrag = 0f
        var turbulence = 0f
        var vorticity = 0f
        var attractor = 0f
        var attractorX = 0f
        var attractorY = 0f
        var attractorZ = 0f
        var windSpeed = 0f
        var windDx = 1f
        var windDy = 0f
        var windDz = 0f
        var windTurb = 0f

        for (entry in managed.forces.values) {
            val p = entry.params
            when (entry.type) {
                "gravity" -> {
                    gx += p.optDouble("x", 0.0).toFloat()
                    gy += p.optDouble("y", -9.81 * entry.strength).toFloat()
                    gz += p.optDouble("z", 0.0).toFloat()
                }
                "drag" -> linearDrag += entry.strength.coerceAtLeast(0f)
                "turbulence" -> turbulence += entry.strength.coerceAtLeast(0f)
                "vortex" -> vorticity += entry.strength
                "radial" -> {
                    attractor += entry.strength
                    attractorX = p.optDouble("x", 0.0).toFloat()
                    attractorY = p.optDouble("y", 0.0).toFloat()
                    attractorZ = p.optDouble("z", 0.0).toFloat()
                }
                "wind" -> {
                    windSpeed += entry.strength
                    windDx = p.optDouble("x", 1.0).toFloat()
                    windDy = p.optDouble("y", 0.0).toFloat()
                    windDz = p.optDouble("z", 0.0).toFloat()
                    windTurb += p.optDouble("turbulence", 0.0).toFloat()
                }
            }
        }
        managed.pipeline.forces.params = ForceParams(
            gravityX = gx,
            gravityY = gy,
            gravityZ = gz,
            linearDrag = linearDrag,
            turbulenceStrength = turbulence,
            vorticityStrength = vorticity,
            attractorStrength = attractor,
            attractorX = attractorX,
            attractorY = attractorY,
            attractorZ = attractorZ,
        )
        managed.pipeline.wind.config = WindConfig(
            mode = WindMode.DIRECTIONAL,
            dirX = windDx,
            dirY = windDy,
            dirZ = windDz,
            speed = windSpeed,
            turbulenceStrength = windTurb,
        )
    }

    private fun rebuildColliders(managed: ManagedVfxSystem) {
        managed.pipeline.colliders.clear()
        for (entry in managed.colliders.values) {
            managed.pipeline.colliders.add(entry.collider)
        }
    }

    private fun systemSummaryJson(sim: ParticleSimulation, managed: ManagedVfxSystem): JSONObject {
        val cfg = sim.config
        val res = managed.pipeline.qualityResolution
        return JSONObject()
            .put("systemId", cfg.id)
            .put("name", cfg.name)
            .put("category", cfg.category.name)
            .put("presetId", cfg.presetId ?: JSONObject.NULL)
            .put("state", sim.state.name)
            .put("activeCount", sim.activeCount)
            .put("maxParticles", cfg.maxParticles)
            .put("requestedQuality", cfg.quality.displayName)
            .put("actualQuality", res.actualQuality.displayName)
            .put("actualBackend", res.actualBackend.displayName)
            .put("downgraded", res.downgraded)
            .put("statusReason", res.reason)
            .put("liquidEnabled", managed.pipeline.config.enableLiquid)
            .put("fluidEnabled", managed.pipeline.config.enableFluid)
    }

    private fun systemDetailJson(sim: ParticleSimulation, managed: ManagedVfxSystem): JSONObject {
        val forcesArr = JSONArray()
        for (f in managed.forces.values) {
            forcesArr.put(
                JSONObject()
                    .put("forceId", f.id)
                    .put("type", f.type)
                    .put("strength", f.strength.toDouble())
                    .put("params", f.params),
            )
        }
        val colsArr = JSONArray()
        for (c in managed.colliders.values) {
            colsArr.put(
                JSONObject()
                    .put("colliderId", c.id)
                    .put("type", c.type)
                    .put("params", c.params),
            )
        }
        val t = managed.pipeline.lastTelemetry
        val cache = engine.cacheStatus(sim.config.id)
        return systemSummaryJson(sim, managed)
            .put("emitter", emitterJson(sim.config.emitter))
            .put("forces", forcesArr)
            .put("colliders", colsArr)
            .put(
                "telemetry",
                JSONObject()
                    .put("stepMs", t.stepMs.toDouble())
                    .put("actualBackend", t.actualBackend.displayName)
                    .put("actualQuality", t.actualQuality.displayName)
                    .put("downgraded", t.downgraded)
                    .put("memoryBytesUsed", t.memoryBytesUsed)
                    .put("activeParticles", t.activeParticles)
                    .put("activeLiquidParticles", t.activeLiquidParticles)
                    .put("collisionCount", t.collisionCount),
            )
            .put(
                "cache",
                if (cache != null) {
                    JSONObject()
                        .put("cachedFrames", cache.cachedFrames)
                        .put("totalBakeFrames", cache.totalBakeFrames)
                        .put("bytesUsed", cache.bytesUsed)
                        .put("budgetBytes", cache.budgetBytes)
                } else {
                    JSONObject.NULL
                },
            )
    }

    private fun emitterJson(e: EmitterConfig): JSONObject = JSONObject()
        .put("type", e.type.name)
        .put("ratePerSec", e.ratePerSec.toDouble())
        .put("speedMin", e.speedMin.toDouble())
        .put("speedMax", e.speedMax.toDouble())
        .put("spreadAngleDeg", e.spreadAngleDeg.toDouble())
        .put("radius", e.radius.toDouble())
        .put("origin", JSONArray().put(e.origin.x).put(e.origin.y).put(e.origin.z))
        .put("direction", JSONArray().put(e.direction.x).put(e.direction.y).put(e.direction.z))

    private fun parseQualityProfile(raw: String): VfxQualityProfile =
        when (raw.trim().uppercase(Locale.US)) {
            "PREVIEW", "LOW" -> VfxQualityProfile.PREVIEW
            "HIGH" -> VfxQualityProfile.HIGH
            "ULTRA" -> VfxQualityProfile.ULTRA
            else -> VfxQualityProfile.BALANCED
        }

    private fun toPhysicsQualityTier(profile: VfxQualityProfile): QualityTier =
        when (profile) {
            VfxQualityProfile.PREVIEW -> QualityTier.LOW
            VfxQualityProfile.BALANCED -> QualityTier.MEDIUM
            VfxQualityProfile.HIGH -> QualityTier.HIGH
            VfxQualityProfile.ULTRA -> QualityTier.ULTRA
        }

    private fun parseCategory(raw: String): VfxCategory {
        val norm = raw.trim().uppercase(Locale.US)
        return VfxCategory.entries.firstOrNull { it.name == norm } ?: VfxCategory.ENERGY_SCIFI
    }

    private fun parseEmitterType(raw: String, fallback: EmitterType): EmitterType {
        val norm = raw.trim().uppercase(Locale.US)
        return EmitterType.entries.firstOrNull { it.name == norm } ?: fallback
    }

    companion object {
        private val SUPPORTED_FORCES = setOf("gravity", "radial", "vortex", "drag", "turbulence", "wind")

        fun packSnapshotForViewport(snapshot: RenderSnapshot, reuse: FloatArray? = null): FloatArray {
            val stride = 8
            val needed = snapshot.count * stride
            val out = if (reuse != null && reuse.size >= needed) reuse else FloatArray(needed)
            for (i in 0 until snapshot.count) {
                val pBase = i * 3
                val oBase = i * stride
                val argb = snapshot.colorsArgb[i]
                out[oBase] = snapshot.positions[pBase]
                out[oBase + 1] = snapshot.positions[pBase + 1]
                out[oBase + 2] = snapshot.positions[pBase + 2]
                out[oBase + 3] = snapshot.sizes[i]
                out[oBase + 4] = ((argb ushr 16) and 0xFF) / 255f
                out[oBase + 5] = ((argb ushr 8) and 0xFF) / 255f
                out[oBase + 6] = (argb and 0xFF) / 255f
                out[oBase + 7] = snapshot.opacities[i].coerceIn(0f, 1f)
            }
            return out
        }
    }
}
