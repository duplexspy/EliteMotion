package app.absentmotion.vfx

import java.io.File
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.roundToInt

data class VfxSimulationSummary(
    val id: String,
    val name: String,
    val category: VfxCategory,
    val presetId: String?,
    val state: SimulationState,
    val activeCount: Int,
    val maxParticles: Int,
    val quality: VfxQualityProfile,
    val currentTimeSec: Float,
    val currentFrameIndex: Int,
    val startTimeSec: Float,
    val endTimeSec: Float,
    val fps: Float,
)

class VfxEngine(
    private val cacheDir: File? = null,
    private val transformProvider: AttachedTransformProvider? = null,
    private val defaultStepHook: VfxStepHook? = null,
) {
    private val simulations = ConcurrentHashMap<String, ParticleSimulation>()
    private val caches = ConcurrentHashMap<String, ParticleCache>()
    private val idCounter = AtomicLong(1L)

    fun createSimulation(
        config: VfxSimulationConfig,
        stepHook: VfxStepHook? = defaultStepHook,
    ): ParticleSimulation {
        val resolvedId = config.id.ifBlank { "vfx_${idCounter.getAndIncrement()}" }
        val finalConfig = config.copy(id = resolvedId)
        val sim = ParticleSimulation(finalConfig, stepHook, transformProvider)
        simulations[resolvedId] = sim
        caches[resolvedId] = ParticleCache(finalConfig.quality.cacheBudgetBytes, cacheDir)
        return sim
    }

    fun createFromPreset(
        presetId: String,
        id: String? = null,
        quality: VfxQualityProfile = VfxQualityProfile.BALANCED,
        seed: Long = 1337L,
        stepHook: VfxStepHook? = defaultStepHook,
    ): ParticleSimulation? {
        val preset = VfxPresets.byId(presetId) ?: return null
        val simId = id ?: "${presetId}_${idCounter.getAndIncrement()}"
        val cfg = preset.config.copy(
            id = simId,
            quality = quality,
            maxParticles = quality.maxParticles,
            seed = seed,
        )
        return createSimulation(cfg, stepHook)
    }

    fun getSimulation(id: String): ParticleSimulation? = simulations[id]

    fun listSimulations(): List<VfxSimulationSummary> =
        simulations.values.map { sim ->
            val cfg = sim.config
            VfxSimulationSummary(
                id = cfg.id,
                name = cfg.name,
                category = cfg.category,
                presetId = cfg.presetId,
                state = sim.state,
                activeCount = sim.activeCount,
                maxParticles = cfg.maxParticles,
                quality = cfg.quality,
                currentTimeSec = sim.currentTimeSec,
                currentFrameIndex = sim.currentFrameIndex,
                startTimeSec = cfg.startTimeSec,
                endTimeSec = cfg.endTimeSec,
                fps = cfg.fps,
            )
        }.sortedBy { it.id }

    fun setStepHook(id: String, hook: VfxStepHook?): Boolean {
        val sim = simulations[id] ?: return false
        sim.setStepHook(hook)
        return true
    }

    fun updateEmitter(id: String, emitter: EmitterConfig): Boolean {
        val sim = simulations[id] ?: return false
        sim.updateEmitter(emitter)
        caches[id]?.clearForConfig(sim.config.hashCode())
        return true
    }

    fun updateProperties(id: String, properties: ParticleProperties): Boolean {
        val sim = simulations[id] ?: return false
        sim.updateProperties(properties)
        caches[id]?.clearForConfig(sim.config.hashCode())
        return true
    }

    fun updateQuality(id: String, quality: VfxQualityProfile): Boolean {
        val sim = simulations[id] ?: return false
        val newCfg = sim.config.copy(quality = quality, maxParticles = quality.maxParticles)
        sim.updateConfig(newCfg, preserveParticles = false)
        caches[id]?.setBudgetBytes(quality.cacheBudgetBytes)
        caches[id]?.clearAll()
        return true
    }

    fun start(id: String): Boolean {
        val sim = simulations[id] ?: return false
        sim.setState(SimulationState.RUNNING)
        return true
    }

    fun pause(id: String): Boolean {
        val sim = simulations[id] ?: return false
        sim.setState(SimulationState.PAUSED)
        return true
    }

    fun reset(id: String, seed: Long? = null): Boolean {
        val sim = simulations[id] ?: return false
        sim.reset(seed ?: sim.config.seed)
        caches[id]?.clearAll()
        return true
    }

    fun step(id: String, dt: Float): RenderSnapshot? {
        val sim = simulations[id] ?: return null
        sim.step(dt)
        val snap = sim.buildRenderSnapshot()
        caches[id]?.put(sim.config.hashCode(), snap)
        return snap
    }

    fun snapshotAt(id: String, frameIndex: Int, cameraPosition: Vec3 = Vec3(0f, 2f, 8f)): RenderSnapshot? {
        val sim = simulations[id] ?: return null
        val cache = caches[id]
        val hash = sim.config.hashCode()
        cache?.get(hash, frameIndex)?.let { return it }
        val targetTime = sim.config.startTimeSec + frameIndex / sim.config.fps.coerceAtLeast(1f)
        sim.seek(targetTime)
        val snap = sim.buildRenderSnapshot(cameraPosition, frameIndex)
        cache?.put(hash, snap)
        return snap
    }

    fun bake(
        id: String,
        startSec: Float? = null,
        endSec: Float? = null,
        persistToDisk: Boolean = false,
        cameraPosition: Vec3 = Vec3(0f, 2f, 8f),
        onProgress: ((currentFrame: Int, totalFrames: Int) -> Unit)? = null,
    ): VfxCacheStatus? {
        val sim = simulations[id] ?: return null
        val cache = caches[id] ?: ParticleCache(sim.config.quality.cacheBudgetBytes, cacheDir).also { caches[id] = it }
        val cfg = sim.config
        val fps = cfg.fps.coerceAtLeast(1f)
        val start = startSec ?: cfg.startTimeSec
        val end = (endSec ?: cfg.endTimeSec).coerceAtLeast(start)
        val dt = 1f / fps
        val totalFrames = ((end - start) * fps).roundToInt().coerceAtLeast(1)
        val hash = cfg.hashCode()

        sim.setState(SimulationState.BAKING)
        cache.clearAll()
        cache.setBudgetBytes(cfg.quality.cacheBudgetBytes)
        cache.setTotalBakeFrames(totalFrames)
        sim.reset(cfg.seed)
        sim.setState(SimulationState.BAKING)

        for (frame in 0 until totalFrames) {
            if (frame > 0) {
                sim.step(dt, start + frame * dt)
            }
            val snap = sim.buildRenderSnapshot(cameraPosition, frame)
            cache.put(hash, snap, persistToDisk = persistToDisk)
            onProgress?.invoke(frame + 1, totalFrames)
        }
        sim.setState(SimulationState.BAKED)
        return cache.status()
    }

    fun cacheStatus(id: String): VfxCacheStatus? = caches[id]?.status()

    fun removeSimulation(id: String): Boolean {
        val removed = simulations.remove(id) != null
        caches.remove(id)?.clearAll()
        return removed
    }

    fun clearAll() {
        simulations.clear()
        caches.values.forEach { it.clearAll() }
        caches.clear()
    }
}
