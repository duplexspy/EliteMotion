package app.absentmotion.vfx

enum class VfxCategory(val displayName: String) {
    WATER("Water"),
    SMOKE("Smoke"),
    FIRE("Fire"),
    DUST_DEBRIS("Dust & Debris"),
    EXPLOSION("Explosion"),
    WEATHER("Weather"),
    ENERGY_SCIFI("Energy & Sci-Fi"),
    NATURE_ORGANIC("Nature & Organic"),
    MATERIAL_SURFACE("Material & Surface"),
    ATMOSPHERIC("Atmospheric"),
}

enum class EmitterType {
    POINT,
    BOX,
    SPHERE,
    CONE,
    MESH_SURFACE,
    MESH_VOLUME,
    DIRECTIONAL,
    VOLUME,
    OBJECT_ATTACHED,
    ANIMATED,
}

enum class VfxQualityProfile(
    val displayName: String,
    val maxParticles: Int,
    val maxLiquidParticles: Int,
    val solverIterations: Int,
    val substeps: Int,
    val fluidGridRes: Int,
    val fluidGridRes2D: Int,
    val cacheBudgetBytes: Long,
    val lodKeepRatio: Float,
) {
    PREVIEW("Preview", 500, 250, 2, 1, 16, 32, 4L * 1024L * 1024L, 0.5f),
    BALANCED("Balanced", 2500, 1000, 3, 2, 24, 48, 12L * 1024L * 1024L, 0.75f),
    HIGH("High", 10000, 3000, 4, 3, 32, 64, 32L * 1024L * 1024L, 1.0f),
    ULTRA("Ultra", 50000, 8000, 6, 4, 48, 96, 64L * 1024L * 1024L, 1.0f),
}

enum class SimulationState {
    IDLE,
    RUNNING,
    PAUSED,
    BAKING,
    BAKED,
}

enum class SubEmitterTrigger {
    ON_BIRTH,
    ON_DEATH,
    ON_COLLISION,
}

enum class BlendModeVfx {
    ALPHA,
    ADDITIVE,
    MULTIPLY,
    SCREEN,
}

enum class ParticleShapeKind {
    SOFT_DOT,
    DISC,
    SPARK,
    STREAK,
    SMOKE_PUFF,
    FLAME,
    DROPLET,
    SHARD,
    LEAF,
    PETAL,
    RING,
    BOLT,
    BOKEH,
}

data class VfxColorStop(val t: Float, val argb: Int)

data class VfxCurveKey(val t: Float, val value: Float)

data class MeshTriangle(val a: Vec3, val b: Vec3, val c: Vec3) {
    fun area(): Float = 0.5f * (b - a).cross(c - a).length()

    fun normal(): Vec3 = (b - a).cross(c - a).normalized()
}

data class EmitterKeyframe(
    val timeSec: Float,
    val origin: Vec3,
    val direction: Vec3 = Vec3.UP,
    val ratePerSec: Float = 0f,
    val speed: Float = 0f,
)

data class TrailPoint(
    val position: Vec3,
    val colorArgb: Int,
    val opacity: Float,
    val width: Float,
    val age: Float,
)

data class VfxParticle(
    var id: Long = 0L,
    var position: Vec3 = Vec3.ZERO,
    var velocity: Vec3 = Vec3.ZERO,
    var acceleration: Vec3 = Vec3.ZERO,
    var mass: Float = 1f,
    var density: Float = 1f,
    var temperature: Float = 20f,
    var lifetime: Float = 1f,
    var age: Float = 0f,
    var size: Float = 1f,
    var baseSize: Float = 1f,
    var rotation: Float = 0f,
    var angularVelocity: Float = 0f,
    var colorArgb: Int = 0xFFFFFFFF.toInt(),
    var opacity: Float = 1f,
    var materialId: Int = 0,
    var collided: Boolean = false,
    var trailId: Int = -1,
    var parentId: Long = -1L,
    var alive: Boolean = false,
    var customAttrs: FloatArray = FloatArray(4),
) {
    val lifeRatio: Float get() = if (lifetime > 0f) (age / lifetime).coerceIn(0f, 1f) else 1f

    fun snapshot(): VfxParticle = copy(customAttrs = customAttrs.copyOf())

    fun reset() {
        id = 0L
        position = Vec3.ZERO
        velocity = Vec3.ZERO
        acceleration = Vec3.ZERO
        mass = 1f
        density = 1f
        temperature = 20f
        lifetime = 1f
        age = 0f
        size = 1f
        baseSize = 1f
        rotation = 0f
        angularVelocity = 0f
        colorArgb = 0xFFFFFFFF.toInt()
        opacity = 1f
        materialId = 0
        collided = false
        trailId = -1
        parentId = -1L
        alive = false
        for (i in customAttrs.indices) customAttrs[i] = 0f
    }
}

data class SubEmitterConfig(
    val id: String,
    val trigger: SubEmitterTrigger,
    val presetId: String? = null,
    val count: Int = 3,
    val probability: Float = 1f,
    val inheritVelocity: Float = 0.25f,
    val speedScale: Float = 0.6f,
    val sizeScale: Float = 0.5f,
    val lifetimeScale: Float = 0.5f,
    val spreadAngleDeg: Float = 60f,
    val colorArgb: Int? = null,
    val materialId: Int = 0,
)

data class EmitterConfig(
    val type: EmitterType = EmitterType.POINT,
    val origin: Vec3 = Vec3.ZERO,
    val rotation: Quat = Quat.IDENTITY,
    val direction: Vec3 = Vec3.UP,
    val boxHalfExtents: Vec3 = Vec3(0.5f, 0.5f, 0.5f),
    val radius: Float = 0.5f,
    val innerRadius: Float = 0f,
    val height: Float = 1f,
    val coneAngleDeg: Float = 25f,
    val shellOnly: Boolean = false,
    val ratePerSec: Float = 60f,
    val burstCount: Int = 0,
    val burstTimesSec: List<Float> = emptyList(),
    val speedMin: Float = 1f,
    val speedMax: Float = 2f,
    val spreadAngleDeg: Float = 15f,
    val velocityInheritance: Float = 0f,
    val emitterVelocity: Vec3 = Vec3.ZERO,
    val meshTriangles: List<MeshTriangle> = emptyList(),
    val keyframes: List<EmitterKeyframe> = emptyList(),
    val attachedTransformId: String? = null,
)

data class ParticleProperties(
    val lifetimeMin: Float = 1f,
    val lifetimeMax: Float = 2.5f,
    val sizeMin: Float = 0.08f,
    val sizeMax: Float = 0.2f,
    val massMin: Float = 0.8f,
    val massMax: Float = 1.2f,
    val density: Float = 1f,
    val initialTemperature: Float = 20f,
    val spinMinDeg: Float = -45f,
    val spinMaxDeg: Float = 45f,
    val drag: Float = 0.1f,
    val gravityScale: Float = 1f,
    val buoyancy: Float = 0f,
    val turbulenceStrength: Float = 0f,
    val viscosity: Float = 0f,
    val collisionEnabled: Boolean = false,
    val materialId: Int = 0,
    val shape: ParticleShapeKind = ParticleShapeKind.SOFT_DOT,
    val blendMode: BlendModeVfx = BlendModeVfx.ALPHA,
    val colorOverLife: List<VfxColorStop> = listOf(
        VfxColorStop(0f, 0xFFFFFFFF.toInt()),
        VfxColorStop(1f, 0x00FFFFFF),
    ),
    val sizeOverLife: List<VfxCurveKey> = listOf(
        VfxCurveKey(0f, 1f),
        VfxCurveKey(1f, 1f),
    ),
    val opacityOverLife: List<VfxCurveKey> = listOf(
        VfxCurveKey(0f, 1f),
        VfxCurveKey(1f, 0f),
    ),
    val trailsEnabled: Boolean = false,
    val trailLength: Int = 8,
    val trailSampleIntervalSec: Float = 0.03f,
    val glowIntensity: Float = 0f,
    val depthSort: Boolean = true,
)

data class VfxSimulationConfig(
    val id: String,
    val name: String,
    val category: VfxCategory,
    val presetId: String? = null,
    val seed: Long = 1337L,
    val quality: VfxQualityProfile = VfxQualityProfile.BALANCED,
    val maxParticles: Int = quality.maxParticles,
    val startTimeSec: Float = 0f,
    val endTimeSec: Float = 10f,
    val fps: Float = 30f,
    val loop: Boolean = true,
    val emitter: EmitterConfig = EmitterConfig(),
    val properties: ParticleProperties = ParticleProperties(),
    val subEmitters: List<SubEmitterConfig> = emptyList(),
)

data class InstancedBatchDescriptor(
    val materialId: Int,
    val shape: ParticleShapeKind,
    val blendMode: BlendModeVfx,
    val startIndex: Int,
    val count: Int,
    val glowIntensity: Float,
)

data class RenderSnapshot(
    val frameIndex: Int,
    val timeSec: Float,
    val count: Int,
    val positions: FloatArray,
    val velocities: FloatArray,
    val colorsArgb: IntArray,
    val sizes: FloatArray,
    val ages: FloatArray,
    val opacities: FloatArray,
    val rotations: FloatArray,
    val batches: List<InstancedBatchDescriptor> = emptyList(),
) {
    fun estimatedBytes(): Long =
        count.toLong() * (3L * 4L + 3L * 4L + 4L + 4L + 4L + 4L + 4L)

    override fun equals(other: Any?): Boolean =
        this === other || (other is RenderSnapshot &&
            frameIndex == other.frameIndex &&
            timeSec == other.timeSec &&
            count == other.count &&
            positions.contentEquals(other.positions) &&
            velocities.contentEquals(other.velocities) &&
            colorsArgb.contentEquals(other.colorsArgb) &&
            sizes.contentEquals(other.sizes) &&
            ages.contentEquals(other.ages) &&
            opacities.contentEquals(other.opacities) &&
            rotations.contentEquals(other.rotations))

    override fun hashCode(): Int {
        var h = frameIndex
        h = 31 * h + timeSec.hashCode()
        h = 31 * h + count
        h = 31 * h + positions.contentHashCode()
        h = 31 * h + colorsArgb.contentHashCode()
        return h
    }
}

data class VfxCacheStatus(
    val cachedFrames: Int,
    val totalBakeFrames: Int,
    val bytesUsed: Long,
    val budgetBytes: Long,
    val hitCount: Long,
    val missCount: Long,
    val diskBacked: Boolean,
)

interface VfxStepHook {
    fun onBeforeIntegrate(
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
    )

    fun onAfterIntegrate(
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
    ) {}
}

fun interface AttachedTransformProvider {
    fun transformFor(attachmentId: String, timeSec: Float): Mat4?
}
