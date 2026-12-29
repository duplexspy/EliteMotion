package app.absentmotion.vfx.physics

data class PhysicsTelemetry(
    val stepMs: Float,
    val actualBackend: ComputeBackend,
    val actualQuality: QualityTier,
    val requestedQuality: QualityTier,
    val downgraded: Boolean,
    val activeSubsteps: Int,
    val memoryBytesUsed: Long,
    val activeParticles: Int,
    val activeLiquidParticles: Int,
    val collisionCount: Int,
    val statusReason: String,
)

data class PipelineConfig(
    val requestedQuality: QualityTier = QualityTier.MEDIUM,
    val fixedDt: Float = 1f / 60f,
    val maxAccumulatedDt: Float = 0.1f,
    val maxSubsteps: Int = 4,
    val enableForces: Boolean = true,
    val enableWind: Boolean = true,
    val enableColliders: Boolean = true,
    val enableLiquid: Boolean = false,
    val enableFluid: Boolean = false,
    val particleRadius: Float = 0.05f,
    val windCoupling: Float = 1f,
    val fluidCoupling: Float = 1f,
)

class PhysicsPipeline(
    var config: PipelineConfig = PipelineConfig(),
    probe: HardwareProbe = HardwareProbe(),
) {
    val capability: ComputeCapability = ComputeCapabilities.detectCapability(probe)
    var qualityResolution: QualityResolution = ComputeCapabilities.resolveQuality(config.requestedQuality, capability)
        private set

    val forces: PhysicsForces = PhysicsForces()
    val wind: WindField3D = WindField3D()
    val colliders: ColliderSet = ColliderSet()
    var liquidSolver: LiquidSolver? = if (config.enableLiquid) LiquidSolver(qualityResolution.actualQuality) else null
        private set
    var fluidSolver: FluidSolver? = if (config.enableFluid) FluidSolver(qualityResolution.actualQuality) else null
        private set

    private var accumulatorSec: Float = 0f
    private var simTimeSec: Float = 0f

    var lastTelemetry: PhysicsTelemetry = PhysicsTelemetry(
        stepMs = 0f,
        actualBackend = capability.selectedBackend,
        actualQuality = qualityResolution.actualQuality,
        requestedQuality = config.requestedQuality,
        downgraded = qualityResolution.downgraded,
        activeSubsteps = 0,
        memoryBytesUsed = currentMemoryBytes(0),
        activeParticles = 0,
        activeLiquidParticles = 0,
        collisionCount = 0,
        statusReason = qualityResolution.reason,
    )
        private set

    fun updateRequestedQuality(tier: QualityTier) {
        config = config.copy(requestedQuality = tier)
        val estimated = currentMemoryBytes(0)
        qualityResolution = ComputeCapabilities.resolveQuality(tier, capability, estimated)
        if (liquidSolver != null) {
            val prevParams = liquidSolver?.params ?: LiquidParams()
            liquidSolver = LiquidSolver(qualityResolution.actualQuality, prevParams)
        }
        if (fluidSolver != null) {
            val prevParams = fluidSolver?.params ?: FluidParams()
            fluidSolver = FluidSolver(qualityResolution.actualQuality, prevParams)
        }
    }

    fun enableLiquid(params: LiquidParams = LiquidParams()): LiquidSolver {
        config = config.copy(enableLiquid = true)
        val solver = LiquidSolver(qualityResolution.actualQuality, params)
        liquidSolver = solver
        return solver
    }

    fun disableLiquid() {
        config = config.copy(enableLiquid = false)
        liquidSolver = null
    }

    fun enableFluid(params: FluidParams = FluidParams()): FluidSolver {
        config = config.copy(enableFluid = true)
        val solver = FluidSolver(qualityResolution.actualQuality, params)
        fluidSolver = solver
        return solver
    }

    fun disableFluid() {
        config = config.copy(enableFluid = false)
        fluidSolver = null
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
    ) {
        val capped = minOf(count, qualityResolution.budget.maxParticles)
        if (capped <= 0 || !dt.isFinite() || dt <= 0f) return
        forces.applyForces(px, py, pz, vx, vy, vz, mass, temp, density, capped, dt, simTimeSec)
        if (config.enableWind) {
            wind.applyWind(px, py, pz, vx, vy, vz, mass, capped, dt, simTimeSec, config.windCoupling)
        }
    }

    fun stepLiquid(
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
        val solver = liquidSolver ?: return 0
        val capped = minOf(count, qualityResolution.budget.maxLiquidParticles)
        return solver.step(px, py, pz, vx, vy, vz, mass, density, capped, dt)
    }

    fun stepFluid(dt: Float) {
        fluidSolver?.step(dt)
    }

    private fun currentMemoryBytes(particleCount: Int): Long {
        val particleBytes = particleCount.coerceAtLeast(0).toLong() * 40L
        val liquidBytes = liquidSolver?.memoryBytes() ?: 0L
        val fluidBytes = fluidSolver?.memoryBytes() ?: 0L
        return particleBytes + liquidBytes + fluidBytes
    }

    fun step(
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
        frameDt: Float,
        collisionFlags: ByteArray? = null,
    ): PhysicsTelemetry {
        val startNanos = System.nanoTime()
        val budget = qualityResolution.budget
        val activeCount = minOf(count.coerceAtLeast(0), budget.maxParticles)
        val safeDt = if (frameDt.isFinite() && frameDt > 0f) frameDt else 0f
        val fixedDt = config.fixedDt.coerceIn(1f / 240f, 1f / 10f)
        val maxSubsteps = minOf(config.maxSubsteps.coerceIn(1, 8), budget.substeps)

        accumulatorSec = (accumulatorSec + safeDt).coerceAtMost(config.maxAccumulatedDt.coerceAtLeast(fixedDt))
        var substepsRun = 0
        var totalCollisions = 0
        var activeLiquid = 0

        while (accumulatorSec >= fixedDt && substepsRun < maxSubsteps) {
            if (config.enableForces && activeCount > 0) {
                forces.applyForces(px, py, pz, vx, vy, vz, mass, temp, density, activeCount, fixedDt, simTimeSec)
            }
            if (config.enableWind && activeCount > 0) {
                wind.applyWind(px, py, pz, vx, vy, vz, mass, activeCount, fixedDt, simTimeSec, config.windCoupling)
            }
            if (config.enableFluid) {
                val fSolver = fluidSolver
                if (fSolver != null) {
                    fSolver.step(fixedDt)
                    if (activeCount > 0) {
                        fSolver.applyToParticles(px, py, pz, vx, vy, vz, activeCount, fixedDt, config.fluidCoupling)
                    }
                }
            }
            if (config.enableLiquid) {
                val lSolver = liquidSolver
                if (lSolver != null && activeCount > 0) {
                    activeLiquid = lSolver.step(px, py, pz, vx, vy, vz, mass, density, activeCount, fixedDt)
                }
            } else if (activeCount > 0) {
                forces.integratePositions(px, py, pz, vx, vy, vz, activeCount, fixedDt)
            }
            if (config.enableColliders && activeCount > 0) {
                totalCollisions += colliders.resolveAll(
                    px, py, pz, vx, vy, vz, activeCount, fixedDt, config.particleRadius, collisionFlags
                )
            }

            simTimeSec += fixedDt
            accumulatorSec -= fixedDt
            substepsRun++
        }

        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000f
        val telemetry = PhysicsTelemetry(
            stepMs = elapsedMs,
            actualBackend = capability.selectedBackend,
            actualQuality = qualityResolution.actualQuality,
            requestedQuality = config.requestedQuality,
            downgraded = qualityResolution.downgraded,
            activeSubsteps = substepsRun,
            memoryBytesUsed = currentMemoryBytes(activeCount),
            activeParticles = activeCount,
            activeLiquidParticles = activeLiquid,
            collisionCount = totalCollisions,
            statusReason = qualityResolution.reason,
        )
        lastTelemetry = telemetry
        return telemetry
    }

    fun reset() {
        accumulatorSec = 0f
        simTimeSec = 0f
        fluidSolver?.reset()
        lastTelemetry = lastTelemetry.copy(
            stepMs = 0f,
            activeSubsteps = 0,
            activeLiquidParticles = 0,
            collisionCount = 0,
        )
    }
}
