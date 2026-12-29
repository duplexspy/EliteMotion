package app.absentmotion.vfx

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

class ParticleSimulation(
    initialConfig: VfxSimulationConfig,
    private var stepHook: VfxStepHook? = null,
    transformProvider: AttachedTransformProvider? = null,
) {
    var config: VfxSimulationConfig = sanitizeConfig(initialConfig)
        private set

    var state: SimulationState = SimulationState.IDLE
        private set

    var currentTimeSec: Float = config.startTimeSec
        private set

    var currentFrameIndex: Int = 0
        private set

    private val capacity: Int
        get() = pool.size

    private var pool: Array<VfxParticle> = Array(effectiveCapacity(config)) { VfxParticle() }
    private var activeIndices: IntArray = IntArray(effectiveCapacity(config))
    private var freeStack: IntArray = IntArray(effectiveCapacity(config))
    private var freeTop: Int = 0
    private var activeCountInternal: Int = 0

    private var posX: FloatArray = FloatArray(effectiveCapacity(config))
    private var posY: FloatArray = FloatArray(effectiveCapacity(config))
    private var posZ: FloatArray = FloatArray(effectiveCapacity(config))
    private var velX: FloatArray = FloatArray(effectiveCapacity(config))
    private var velY: FloatArray = FloatArray(effectiveCapacity(config))
    private var velZ: FloatArray = FloatArray(effectiveCapacity(config))
    private var masses: FloatArray = FloatArray(effectiveCapacity(config))
    private var temperatures: FloatArray = FloatArray(effectiveCapacity(config))
    private var densities: FloatArray = FloatArray(effectiveCapacity(config))
    private var collidedFlags: BooleanArray = BooleanArray(effectiveCapacity(config))

    private var trailBuffers: Array<TrailRingBuffer?> = Array(effectiveCapacity(config)) { null }
    private var trailSampleTimers: FloatArray = FloatArray(effectiveCapacity(config))

    private val rng = SeededRng(config.seed)
    private val emitterSampler = VfxEmitterSampler(config.emitter, transformProvider)

    private var spawnAccumulator: Float = 0f
    private var nextParticleId: Long = 1L
    private val firedBursts: MutableSet<Int> = HashSet()
    private val pendingSubSpawns: ArrayDeque<PendingSubSpawn> = ArrayDeque()

    val activeCount: Int get() = activeCountInternal

    init {
        resetPoolIndices()
    }

    fun setStepHook(hook: VfxStepHook?) {
        stepHook = hook
    }

    fun setState(newState: SimulationState) {
        state = newState
    }

    fun updateConfig(newConfig: VfxSimulationConfig, preserveParticles: Boolean = true) {
        val sanitized = sanitizeConfig(newConfig)
        val oldCap = capacity
        val newCap = effectiveCapacity(sanitized)
        config = sanitized
        emitterSampler.updateConfig(sanitized.emitter)
        if (!preserveParticles || newCap != oldCap) {
            reallocatePool(newCap)
            reset(sanitized.seed)
        }
    }

    fun updateEmitter(emitter: EmitterConfig) {
        config = config.copy(emitter = emitter)
        emitterSampler.updateConfig(emitter)
    }

    fun updateProperties(properties: ParticleProperties) {
        config = config.copy(properties = properties)
    }

    fun reset(seed: Long = config.seed) {
        config = config.copy(seed = seed)
        rng.reseed(seed)
        currentTimeSec = config.startTimeSec
        currentFrameIndex = 0
        spawnAccumulator = 0f
        nextParticleId = 1L
        firedBursts.clear()
        pendingSubSpawns.clear()
        activeCountInternal = 0
        resetPoolIndices()
        for (i in pool.indices) {
            pool[i].reset()
            trailBuffers[i]?.clear()
            trailSampleTimers[i] = 0f
        }
        state = SimulationState.IDLE
    }

    fun step(dt: Float, timeSec: Float = currentTimeSec + dt) {
        if (dt <= 0f || !dt.isFinite()) return
        val clampedDt = dt.coerceAtMost(0.1f)
        val nextTime = if (config.loop && config.endTimeSec > config.startTimeSec && timeSec > config.endTimeSec) {
            val duration = config.endTimeSec - config.startTimeSec
            firedBursts.clear()
            config.startTimeSec + ((timeSec - config.startTimeSec) % duration)
        } else {
            timeSec
        }
        val prevTime = currentTimeSec
        currentTimeSec = nextTime
        if (config.fps > 0f) {
            currentFrameIndex = ((nextTime - config.startTimeSec).coerceAtLeast(0f) * config.fps).roundToInt()
        }

        emitParticles(prevTime, nextTime, clampedDt)
        drainPendingSubSpawns()
        runStepHookAndIntegrate(clampedDt, nextTime)
        ageAndCullParticles(clampedDt)
        drainPendingSubSpawns()
        if (state == SimulationState.IDLE) {
            state = SimulationState.RUNNING
        }
    }

    fun seek(targetTimeSec: Float) {
        val start = config.startTimeSec
        val clampedTarget = targetTimeSec.coerceIn(start, config.endTimeSec.coerceAtLeast(start))
        if (clampedTarget < currentTimeSec - 1e-4f) {
            reset(config.seed)
        }
        val stepDt = if (config.fps > 0f) 1f / config.fps else 1f / 30f
        var steps = 0
        val maxSteps = 2400
        while (currentTimeSec + 1e-5f < clampedTarget && steps < maxSteps) {
            val dt = minOf(stepDt, clampedTarget - currentTimeSec)
            step(dt, currentTimeSec + dt)
            steps++
        }
    }

    fun activeParticles(): List<VfxParticle> {
        val out = ArrayList<VfxParticle>(activeCountInternal)
        for (i in 0 until activeCountInternal) {
            out.add(pool[activeIndices[i]].snapshot())
        }
        return out
    }

    fun getTrail(trailId: Int): List<TrailPoint> {
        if (trailId < 0 || trailId >= trailBuffers.size) return emptyList()
        return trailBuffers[trailId]?.toList() ?: emptyList()
    }

    fun buildRenderSnapshot(
        cameraPosition: Vec3 = Vec3(0f, 2f, 8f),
        frameIndex: Int = currentFrameIndex,
    ): RenderSnapshot {
        val n = activeCountInternal
        if (n == 0) {
            return RenderSnapshot(
                frameIndex = frameIndex,
                timeSec = currentTimeSec,
                count = 0,
                positions = FloatArray(0),
                velocities = FloatArray(0),
                colorsArgb = IntArray(0),
                sizes = FloatArray(0),
                ages = FloatArray(0),
                opacities = FloatArray(0),
                rotations = FloatArray(0),
                batches = emptyList(),
            )
        }

        val lodRatio = config.quality.lodKeepRatio.coerceIn(0.1f, 1f)
        val stride = if (lodRatio >= 0.999f) 1 else (1f / lodRatio).roundToInt().coerceAtLeast(1)
        val kept = ArrayList<Int>(n)
        for (i in 0 until n) {
            if (stride == 1 || i % stride == 0) {
                kept.add(activeIndices[i])
            }
        }

        if (config.properties.depthSort && kept.size > 1) {
            kept.sortByDescending { poolIndex ->
                pool[poolIndex].position.distanceSqTo(cameraPosition)
            }
        }

        val count = kept.size
        val positions = FloatArray(count * 3)
        val velocities = FloatArray(count * 3)
        val colors = IntArray(count)
        val sizes = FloatArray(count)
        val ages = FloatArray(count)
        val opacities = FloatArray(count)
        val rotations = FloatArray(count)

        for (i in 0 until count) {
            val p = pool[kept[i]]
            val o = i * 3
            positions[o] = p.position.x
            positions[o + 1] = p.position.y
            positions[o + 2] = p.position.z
            velocities[o] = p.velocity.x
            velocities[o + 1] = p.velocity.y
            velocities[o + 2] = p.velocity.z
            colors[i] = p.colorArgb
            sizes[i] = p.size
            ages[i] = p.age
            opacities[i] = p.opacity
            rotations[i] = p.rotation
        }

        val batches = buildBatches(kept)
        return RenderSnapshot(
            frameIndex = frameIndex,
            timeSec = currentTimeSec,
            count = count,
            positions = positions,
            velocities = velocities,
            colorsArgb = colors,
            sizes = sizes,
            ages = ages,
            opacities = opacities,
            rotations = rotations,
            batches = batches,
        )
    }

    private fun buildBatches(sortedPoolIndices: List<Int>): List<InstancedBatchDescriptor> {
        if (sortedPoolIndices.isEmpty()) return emptyList()
        val batches = ArrayList<InstancedBatchDescriptor>()
        val props = config.properties
        var runStart = 0
        var runMaterial = pool[sortedPoolIndices[0]].materialId
        for (i in 1 until sortedPoolIndices.size) {
            val mat = pool[sortedPoolIndices[i]].materialId
            if (mat != runMaterial) {
                batches.add(
                    InstancedBatchDescriptor(
                        materialId = runMaterial,
                        shape = props.shape,
                        blendMode = props.blendMode,
                        startIndex = runStart,
                        count = i - runStart,
                        glowIntensity = props.glowIntensity,
                    ),
                )
                runStart = i
                runMaterial = mat
            }
        }
        batches.add(
            InstancedBatchDescriptor(
                materialId = runMaterial,
                shape = props.shape,
                blendMode = props.blendMode,
                startIndex = runStart,
                count = sortedPoolIndices.size - runStart,
                glowIntensity = props.glowIntensity,
            ),
        )
        return batches
    }

    private fun emitParticles(prevTime: Float, nextTime: Float, dt: Float) {
        val frame = emitterSampler.evaluateFrame(nextTime)
        val rate = frame.ratePerSec.coerceAtLeast(0f)
        if (rate > 0f) {
            spawnAccumulator += rate * dt
            val count = spawnAccumulator.toInt()
            spawnAccumulator -= count
            for (i in 0 until count) {
                spawnFromEmitter(nextTime)
            }
        }

        val burstCount = config.emitter.burstCount
        if (burstCount > 0 && config.emitter.burstTimesSec.isNotEmpty()) {
            val localPrev = prevTime - config.startTimeSec
            val localNext = nextTime - config.startTimeSec
            for (bi in config.emitter.burstTimesSec.indices) {
                val bt = config.emitter.burstTimesSec[bi]
                if (bi !in firedBursts && bt >= localPrev - 1e-5f && bt <= localNext + 1e-5f) {
                    firedBursts.add(bi)
                    for (k in 0 until burstCount) {
                        spawnFromEmitter(nextTime)
                    }
                }
            }
        }
    }

    private fun spawnFromEmitter(timeSec: Float) {
        if (freeTop <= 0) return
        val poolIdx = freeStack[--freeTop]
        val p = pool[poolIdx]
        val props = config.properties
        val sample = emitterSampler.sample(rng, timeSec)
        val life = rng.nextFloat(props.lifetimeMin.coerceAtLeast(0.05f), props.lifetimeMax.coerceAtLeast(props.lifetimeMin.coerceAtLeast(0.05f)))
        val baseSize = rng.nextFloat(props.sizeMin.coerceAtLeast(0.005f), props.sizeMax.coerceAtLeast(props.sizeMin.coerceAtLeast(0.005f)))
        val mass = rng.nextFloat(props.massMin.coerceAtLeast(0.01f), props.massMax.coerceAtLeast(props.massMin.coerceAtLeast(0.01f)))
        val spinRad = rng.nextFloat(props.spinMinDeg, props.spinMaxDeg.coerceAtLeast(props.spinMinDeg)) * (PI.toFloat() / 180f)

        p.reset()
        p.id = nextParticleId++
        p.position = sample.position
        p.velocity = sample.velocity
        p.mass = mass
        p.density = props.density
        p.temperature = props.initialTemperature
        p.lifetime = life
        p.age = 0f
        p.baseSize = baseSize
        p.size = baseSize * VfxCurve.sample(props.sizeOverLife, 0f, 1f)
        p.rotation = rng.nextFloat(0f, 2f * PI.toFloat())
        p.angularVelocity = spinRad
        p.colorArgb = VfxColor.sampleGradient(props.colorOverLife, 0f)
        p.opacity = (VfxColor.alpha(p.colorArgb) / 255f) * VfxCurve.sample(props.opacityOverLife, 0f, 1f)
        p.materialId = props.materialId
        p.alive = true

        if (props.trailsEnabled && props.trailLength > 0) {
            val existing = trailBuffers[poolIdx]
            if (existing == null || existing.capacity != props.trailLength) {
                trailBuffers[poolIdx] = TrailRingBuffer(props.trailLength)
            } else {
                existing.clear()
            }
            trailBuffers[poolIdx]?.push(TrailPoint(p.position, p.colorArgb, p.opacity, p.size, 0f))
            p.trailId = poolIdx
            trailSampleTimers[poolIdx] = 0f
        }

        activeIndices[activeCountInternal++] = poolIdx
        enqueueSubEmitters(p, SubEmitterTrigger.ON_BIRTH)
    }

    private fun runStepHookAndIntegrate(dt: Float, timeSec: Float) {
        val count = activeCountInternal
        if (count == 0) return

        for (i in 0 until count) {
            val p = pool[activeIndices[i]]
            posX[i] = p.position.x
            posY[i] = p.position.y
            posZ[i] = p.position.z
            velX[i] = p.velocity.x
            velY[i] = p.velocity.y
            velZ[i] = p.velocity.z
            masses[i] = p.mass
            temperatures[i] = p.temperature
            densities[i] = p.density
            collidedFlags[i] = false
        }

        val hook = stepHook
        if (hook != null) {
            hook.onBeforeIntegrate(
                posX, posY, posZ,
                velX, velY, velZ,
                masses, temperatures, densities,
                count, dt, timeSec,
            )
        } else {
            val props = config.properties
            val gravityY = -9.81f * props.gravityScale + props.buoyancy * 2.5f
            val dragFactor = exp(-props.drag.coerceAtLeast(0f) * dt)
            for (i in 0 until count) {
                var vx = velX[i]
                var vy = velY[i] + gravityY * dt
                var vz = velZ[i]
                if (props.turbulenceStrength > 0f) {
                    val phase = timeSec * 2.1f + i * 0.73f
                    vx += sin(phase + posY[i] * 1.3f) * props.turbulenceStrength * dt
                    vy += cos(phase * 0.8f + posX[i] * 1.1f) * props.turbulenceStrength * 0.5f * dt
                    vz += sin(phase * 1.2f + posZ[i] * 1.5f) * props.turbulenceStrength * dt
                }
                velX[i] = vx * dragFactor
                velY[i] = vy * dragFactor
                velZ[i] = vz * dragFactor
            }
        }

        for (i in 0 until count) {
            val vx = sanitizeScalar(velX[i], 200f)
            val vy = sanitizeScalar(velY[i], 200f)
            val vz = sanitizeScalar(velZ[i], 200f)
            velX[i] = vx
            velY[i] = vy
            velZ[i] = vz
            posX[i] = sanitizeScalar(posX[i] + vx * dt, 10000f)
            posY[i] = sanitizeScalar(posY[i] + vy * dt, 10000f)
            posZ[i] = sanitizeScalar(posZ[i] + vz * dt, 10000f)
        }

        hook?.onAfterIntegrate(
            posX, posY, posZ,
            velX, velY, velZ,
            collidedFlags,
            count, dt, timeSec,
        )

        val props = config.properties
        for (i in 0 until count) {
            val p = pool[activeIndices[i]]
            val oldPos = p.position
            p.position = Vec3(posX[i], posY[i], posZ[i])
            p.velocity = Vec3(velX[i], velY[i], velZ[i])
            p.acceleration = (p.position - oldPos) / dt
            p.temperature = temperatures[i]
            p.density = densities[i]
            if (collidedFlags[i]) {
                p.collided = true
                enqueueSubEmitters(p, SubEmitterTrigger.ON_COLLISION)
            }
            if (props.trailsEnabled && p.trailId >= 0) {
                trailSampleTimers[p.trailId] += dt
                if (trailSampleTimers[p.trailId] >= props.trailSampleIntervalSec.coerceAtLeast(0.005f)) {
                    trailSampleTimers[p.trailId] = 0f
                    trailBuffers[p.trailId]?.push(TrailPoint(p.position, p.colorArgb, p.opacity, p.size, p.age))
                }
            }
        }
    }

    private fun ageAndCullParticles(dt: Float) {
        val props = config.properties
        var i = 0
        while (i < activeCountInternal) {
            val poolIdx = activeIndices[i]
            val p = pool[poolIdx]
            p.age += dt
            if (p.age >= p.lifetime) {
                enqueueSubEmitters(p, SubEmitterTrigger.ON_DEATH)
                p.alive = false
                trailBuffers[poolIdx]?.clear()
                freeStack[freeTop++] = poolIdx
                activeCountInternal--
                activeIndices[i] = activeIndices[activeCountInternal]
            } else {
                val u = p.lifeRatio
                p.rotation += p.angularVelocity * dt
                p.size = (p.baseSize * VfxCurve.sample(props.sizeOverLife, u, 1f)).coerceAtLeast(0.001f)
                p.colorArgb = VfxColor.sampleGradient(props.colorOverLife, u)
                val baseAlpha = VfxColor.alpha(p.colorArgb) / 255f
                p.opacity = (baseAlpha * VfxCurve.sample(props.opacityOverLife, u, 1f)).coerceIn(0f, 1f)
                i++
            }
        }
    }

    private fun enqueueSubEmitters(parent: VfxParticle, trigger: SubEmitterTrigger) {
        val subs = config.subEmitters
        if (subs.isEmpty()) return
        for (sub in subs) {
            if (sub.trigger != trigger) continue
            if (sub.probability < 1f && rng.nextFloat() > sub.probability) continue
            val count = sub.count.coerceIn(1, 32)
            for (k in 0 until count) {
                if (pendingSubSpawns.size >= 512) return
                pendingSubSpawns.addLast(
                    PendingSubSpawn(
                        parentId = parent.id,
                        position = parent.position,
                        parentVelocity = parent.velocity,
                        parentSize = parent.baseSize,
                        parentLifetime = parent.lifetime,
                        parentColor = parent.colorArgb,
                        config = sub,
                    ),
                )
            }
        }
    }

    private fun drainPendingSubSpawns() {
        while (pendingSubSpawns.isNotEmpty() && freeTop > 0) {
            val req = pendingSubSpawns.removeFirst()
            val poolIdx = freeStack[--freeTop]
            val p = pool[poolIdx]
            val sub = req.config
            val dir = rng.nextUnitVector()
            val baseSpeed = req.parentVelocity.length().coerceAtLeast(1.5f) * sub.speedScale
            val spreadRad = (sub.spreadAngleDeg.coerceIn(0f, 180f) * PI / 180.0).toFloat()
            val speedFactor = sqrt(1f - (spreadRad / PI.toFloat()).coerceIn(0f, 0.9f) * 0.3f)

            p.reset()
            p.id = nextParticleId++
            p.parentId = req.parentId
            p.position = req.position
            p.velocity = req.parentVelocity * sub.inheritVelocity + dir * (baseSpeed * speedFactor)
            p.lifetime = (req.parentLifetime * sub.lifetimeScale).coerceAtLeast(0.15f)
            p.baseSize = (req.parentSize * sub.sizeScale).coerceAtLeast(0.01f)
            p.size = p.baseSize
            p.colorArgb = sub.colorArgb ?: req.parentColor
            p.opacity = VfxColor.alpha(p.colorArgb) / 255f
            p.materialId = sub.materialId
            p.alive = true
            activeIndices[activeCountInternal++] = poolIdx
        }
        pendingSubSpawns.clear()
    }

    private fun reallocatePool(newCap: Int) {
        pool = Array(newCap) { VfxParticle() }
        activeIndices = IntArray(newCap)
        freeStack = IntArray(newCap)
        posX = FloatArray(newCap)
        posY = FloatArray(newCap)
        posZ = FloatArray(newCap)
        velX = FloatArray(newCap)
        velY = FloatArray(newCap)
        velZ = FloatArray(newCap)
        masses = FloatArray(newCap)
        temperatures = FloatArray(newCap)
        densities = FloatArray(newCap)
        collidedFlags = BooleanArray(newCap)
        trailBuffers = Array(newCap) { null }
        trailSampleTimers = FloatArray(newCap)
        resetPoolIndices()
    }

    private fun resetPoolIndices() {
        freeTop = capacity
        for (i in 0 until capacity) {
            freeStack[i] = capacity - 1 - i
        }
    }

    private fun sanitizeScalar(value: Float, limit: Float): Float =
        if (value.isFinite()) value.coerceIn(-limit, limit) else 0f

    private fun sanitizeConfig(cfg: VfxSimulationConfig): VfxSimulationConfig {
        val capped = cfg.maxParticles.coerceIn(1, cfg.quality.maxParticles)
        return cfg.copy(maxParticles = capped)
    }

    private fun effectiveCapacity(cfg: VfxSimulationConfig): Int =
        cfg.maxParticles.coerceIn(1, cfg.quality.maxParticles)

    private data class PendingSubSpawn(
        val parentId: Long,
        val position: Vec3,
        val parentVelocity: Vec3,
        val parentSize: Float,
        val parentLifetime: Float,
        val parentColor: Int,
        val config: SubEmitterConfig,
    )

    private class TrailRingBuffer(val capacity: Int) {
        private val ring = arrayOfNulls<TrailPoint>(capacity)
        private var head = 0
        private var count = 0

        fun push(point: TrailPoint) {
            ring[head] = point
            head = (head + 1) % capacity
            if (count < capacity) count++
        }

        fun clear() {
            head = 0
            count = 0
            for (i in ring.indices) ring[i] = null
        }

        fun toList(): List<TrailPoint> {
            val out = ArrayList<TrailPoint>(count)
            val start = (head - count + capacity) % capacity
            for (i in 0 until count) {
                val p = ring[(start + i) % capacity]
                if (p != null) out.add(p)
            }
            return out
        }
    }
}
