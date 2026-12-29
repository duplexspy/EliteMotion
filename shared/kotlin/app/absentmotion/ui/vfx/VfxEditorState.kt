package app.absentmotion.ui.vfx

import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class VfxCategory(val label: String, val shortLabel: String) {
    WATER("Water", "Water"),
    SMOKE("Smoke", "Smoke"),
    FIRE("Fire", "Fire"),
    DUST_DEBRIS("Dust / Debris", "Dust"),
    EXPLOSION("Explosion", "Blast"),
    WEATHER("Weather", "Weather"),
    ENERGY_SCIFI("Energy / Sci-Fi", "Energy"),
    NATURE_ORGANIC("Nature / Organic", "Nature"),
    MATERIAL_SURFACE("Material / Surface", "Surface"),
    ATMOSPHERIC("Atmospheric", "Atmos"),
}

enum class VfxEmitterKind(val label: String) {
    POINT("Point"),
    LINE("Line"),
    SPHERE("Sphere"),
    BOX("Box"),
    CONE("Cone"),
    RING("Ring"),
}

enum class VfxBlendMode(val label: String) {
    NORMAL("Normal"),
    ADDITIVE("Additive"),
    SCREEN("Screen"),
    MULTIPLY("Multiply"),
}

enum class VfxQualityTier(
    val label: String,
    val maxParticles: Int,
    val substeps: Int,
    val fluidGridLabel: String,
    val memoryBudgetMb: Float,
) {
    PREVIEW("Preview", 500, 1, "16³", 4f),
    BALANCED("Balanced", 2500, 2, "24³", 12f),
    HIGH("High", 10000, 3, "32³", 32f),
    ULTRA("Ultra", 50000, 4, "48³", 64f),
}

enum class VfxCacheStatus(val label: String) {
    EMPTY("Empty"),
    LIVE("Live"),
    PARTIAL("Partial"),
    BAKING("Baking"),
    BAKED("Baked"),
}

enum class VfxPropertyTab(val label: String) {
    EMISSION("Emission"),
    PARTICLES("Particles"),
    PHYSICS("Physics"),
    WIND("Wind"),
    GRAVITY("Gravity"),
    COLLISION("Collision"),
    RENDERING("Rendering"),
    QUALITY("Quality"),
}

data class VfxPresetItem(
    val id: String,
    val name: String,
    val subtitle: String,
    val category: VfxCategory,
    val solverBadge: String,
    val emitterType: VfxEmitterKind,
    val primaryColorArgb: Int,
    val secondaryColorArgb: Int,
    val gravityY: Float = -9.81f,
    val windSpeed: Float = 0.5f,
    val windDirection: Float = 35f,
    val turbulence: Float = 0.8f,
    val drag: Float = 0.15f,
    val viscosity: Float = 0.1f,
    val temperature: Float = 0.2f,
    val buoyancy: Float = 0f,
    val emissionRate: Float = 120f,
    val initialSpeed: Float = 3.2f,
    val spreadAngleDeg: Float = 32f,
    val lifetimeSec: Float = 2.4f,
    val sizeStart: Float = 0.14f,
    val sizeEnd: Float = 0.04f,
    val glowIntensity: Float = 0.4f,
    val blendMode: VfxBlendMode = VfxBlendMode.NORMAL,
    val collisionEnabled: Boolean = true,
)

object VfxPresetCatalog {
    val all: List<VfxPresetItem> = listOf(
        VfxPresetItem(
            id = "liquid_splash",
            name = "Liquid Splash",
            subtitle = "Cohesive droplets with floor bounce",
            category = VfxCategory.WATER,
            solverBadge = "PBF",
            emitterType = VfxEmitterKind.CONE,
            primaryColorArgb = 0xFF4FB8FF.toInt(),
            secondaryColorArgb = 0xFFD9F3FF.toInt(),
            gravityY = -9.81f,
            windSpeed = 0.4f,
            turbulence = 0.5f,
            viscosity = 0.35f,
            emissionRate = 180f,
            initialSpeed = 4.4f,
            spreadAngleDeg = 42f,
            lifetimeSec = 2.2f,
            sizeStart = 0.11f,
            sizeEnd = 0.06f,
            glowIntensity = 0.25f,
        ),
        VfxPresetItem(
            id = "waterfall_mist",
            name = "Waterfall Mist",
            subtitle = "Cascading stream with soft spray",
            category = VfxCategory.WATER,
            solverBadge = "PBF",
            emitterType = VfxEmitterKind.LINE,
            primaryColorArgb = 0xFF6CCBFF.toInt(),
            secondaryColorArgb = 0xFFEBF9FF.toInt(),
            gravityY = -7.8f,
            windSpeed = 1.2f,
            turbulence = 0.9f,
            viscosity = 0.2f,
            emissionRate = 220f,
            initialSpeed = 2.1f,
            spreadAngleDeg = 18f,
            lifetimeSec = 2.8f,
            sizeStart = 0.15f,
            sizeEnd = 0.28f,
            glowIntensity = 0.3f,
        ),
        VfxPresetItem(
            id = "bubbles",
            name = "Rising Bubbles",
            subtitle = "Buoyant translucent spheres",
            category = VfxCategory.WATER,
            solverBadge = "Field",
            emitterType = VfxEmitterKind.SPHERE,
            primaryColorArgb = 0xFF8BE2FF.toInt(),
            secondaryColorArgb = 0xFFFFFFFF.toInt(),
            gravityY = 0f,
            buoyancy = 2.8f,
            turbulence = 1.1f,
            drag = 0.65f,
            emissionRate = 65f,
            initialSpeed = 0.9f,
            spreadAngleDeg = 28f,
            lifetimeSec = 3.5f,
            sizeStart = 0.08f,
            sizeEnd = 0.18f,
            glowIntensity = 0.45f,
            blendMode = VfxBlendMode.SCREEN,
            collisionEnabled = false,
        ),
        VfxPresetItem(
            id = "smoke_plume",
            name = "Smoke Plume",
            subtitle = "Buoyant billowing column",
            category = VfxCategory.SMOKE,
            solverBadge = "Fluid",
            emitterType = VfxEmitterKind.SPHERE,
            primaryColorArgb = 0xFF9EA6B2.toInt(),
            secondaryColorArgb = 0xFF3E434D.toInt(),
            gravityY = 0f,
            windSpeed = 1.4f,
            windDirection = 60f,
            turbulence = 1.6f,
            drag = 0.45f,
            temperature = 0.65f,
            buoyancy = 2.2f,
            emissionRate = 110f,
            initialSpeed = 1.5f,
            spreadAngleDeg = 24f,
            lifetimeSec = 4.0f,
            sizeStart = 0.2f,
            sizeEnd = 0.58f,
            glowIntensity = 0.12f,
            collisionEnabled = false,
        ),
        VfxPresetItem(
            id = "steam_vent",
            name = "Steam Vent",
            subtitle = "Pressurized white vapor jet",
            category = VfxCategory.SMOKE,
            solverBadge = "Fluid",
            emitterType = VfxEmitterKind.CONE,
            primaryColorArgb = 0xFFE6ECF2.toInt(),
            secondaryColorArgb = 0xFF96A0AD.toInt(),
            gravityY = 0f,
            windSpeed = 0.8f,
            turbulence = 1.2f,
            temperature = 0.85f,
            buoyancy = 3.1f,
            emissionRate = 150f,
            initialSpeed = 3.8f,
            spreadAngleDeg = 16f,
            lifetimeSec = 2.6f,
            sizeStart = 0.12f,
            sizeEnd = 0.44f,
            glowIntensity = 0.22f,
            collisionEnabled = false,
        ),
        VfxPresetItem(
            id = "fire_embers",
            name = "Fire & Embers",
            subtitle = "Hot rising flames with glowing sparks",
            category = VfxCategory.FIRE,
            solverBadge = "Fluid",
            emitterType = VfxEmitterKind.RING,
            primaryColorArgb = 0xFFFFB454.toInt(),
            secondaryColorArgb = 0xFFFF4D26.toInt(),
            gravityY = 0f,
            windSpeed = 0.9f,
            turbulence = 2.1f,
            temperature = 0.95f,
            buoyancy = 4.2f,
            emissionRate = 190f,
            initialSpeed = 2.6f,
            spreadAngleDeg = 22f,
            lifetimeSec = 1.8f,
            sizeStart = 0.18f,
            sizeEnd = 0.04f,
            glowIntensity = 0.9f,
            blendMode = VfxBlendMode.ADDITIVE,
            collisionEnabled = false,
        ),
        VfxPresetItem(
            id = "torch_flame",
            name = "Torch Flame",
            subtitle = "Focused flicker with wind response",
            category = VfxCategory.FIRE,
            solverBadge = "Fluid",
            emitterType = VfxEmitterKind.POINT,
            primaryColorArgb = 0xFFFFDF7A.toInt(),
            secondaryColorArgb = 0xFFFF5C1C.toInt(),
            gravityY = 0f,
            windSpeed = 1.6f,
            turbulence = 1.4f,
            temperature = 0.92f,
            buoyancy = 3.6f,
            emissionRate = 135f,
            initialSpeed = 2.0f,
            spreadAngleDeg = 14f,
            lifetimeSec = 1.2f,
            sizeStart = 0.16f,
            sizeEnd = 0.03f,
            glowIntensity = 0.95f,
            blendMode = VfxBlendMode.ADDITIVE,
            collisionEnabled = false,
        ),
        VfxPresetItem(
            id = "concrete_debris",
            name = "Dust & Debris",
            subtitle = "Heavy fragments with settling dust",
            category = VfxCategory.DUST_DEBRIS,
            solverBadge = "Rigid",
            emitterType = VfxEmitterKind.BOX,
            primaryColorArgb = 0xFFC2B7A8.toInt(),
            secondaryColorArgb = 0xFF6B6359.toInt(),
            gravityY = -12.4f,
            windSpeed = 0.7f,
            turbulence = 0.6f,
            drag = 0.12f,
            emissionRate = 95f,
            initialSpeed = 3.8f,
            spreadAngleDeg = 55f,
            lifetimeSec = 2.8f,
            sizeStart = 0.12f,
            sizeEnd = 0.08f,
            glowIntensity = 0.05f,
        ),
        VfxPresetItem(
            id = "magic_dust",
            name = "Floating Dust",
            subtitle = "Ambient sunlit motes in drift",
            category = VfxCategory.DUST_DEBRIS,
            solverBadge = "Field",
            emitterType = VfxEmitterKind.BOX,
            primaryColorArgb = 0xFFEADDC4.toInt(),
            secondaryColorArgb = 0xFFA69882.toInt(),
            gravityY = -0.25f,
            windSpeed = 0.55f,
            turbulence = 0.9f,
            drag = 0.55f,
            emissionRate = 75f,
            initialSpeed = 0.45f,
            spreadAngleDeg = 180f,
            lifetimeSec = 4.6f,
            sizeStart = 0.05f,
            sizeEnd = 0.03f,
            glowIntensity = 0.35f,
            collisionEnabled = false,
        ),
        VfxPresetItem(
            id = "shockwave",
            name = "Shockwave Blast",
            subtitle = "Radial burst ring with debris trail",
            category = VfxCategory.EXPLOSION,
            solverBadge = "Burst",
            emitterType = VfxEmitterKind.RING,
            primaryColorArgb = 0xFFFFD65C.toInt(),
            secondaryColorArgb = 0xFFFF5A36.toInt(),
            gravityY = -2.2f,
            windSpeed = 0f,
            turbulence = 2.4f,
            temperature = 1.0f,
            buoyancy = 1.2f,
            emissionRate = 260f,
            initialSpeed = 6.2f,
            spreadAngleDeg = 85f,
            lifetimeSec = 1.4f,
            sizeStart = 0.2f,
            sizeEnd = 0.05f,
            glowIntensity = 1.0f,
            blendMode = VfxBlendMode.ADDITIVE,
        ),
        VfxPresetItem(
            id = "sparks",
            name = "Welding Sparks",
            subtitle = "Fast ballistic embers with bounce",
            category = VfxCategory.EXPLOSION,
            solverBadge = "Rigid",
            emitterType = VfxEmitterKind.POINT,
            primaryColorArgb = 0xFFFFE599.toInt(),
            secondaryColorArgb = 0xFFFF7A29.toInt(),
            gravityY = -11.5f,
            windSpeed = 0.6f,
            turbulence = 0.7f,
            drag = 0.08f,
            emissionRate = 180f,
            initialSpeed = 5.8f,
            spreadAngleDeg = 48f,
            lifetimeSec = 1.3f,
            sizeStart = 0.06f,
            sizeEnd = 0.02f,
            glowIntensity = 0.95f,
            blendMode = VfxBlendMode.ADDITIVE,
        ),
        VfxPresetItem(
            id = "rain",
            name = "Heavy Rain",
            subtitle = "Angled streaks with ground impact",
            category = VfxCategory.WEATHER,
            solverBadge = "Field",
            emitterType = VfxEmitterKind.BOX,
            primaryColorArgb = 0xFF91C8F8.toInt(),
            secondaryColorArgb = 0xFFD9EEFF.toInt(),
            gravityY = -18.5f,
            windSpeed = 3.2f,
            windDirection = 25f,
            turbulence = 0.4f,
            drag = 0.04f,
            emissionRate = 240f,
            initialSpeed = 2.4f,
            spreadAngleDeg = 8f,
            lifetimeSec = 1.8f,
            sizeStart = 0.04f,
            sizeEnd = 0.03f,
            glowIntensity = 0.2f,
        ),
        VfxPresetItem(
            id = "snow",
            name = "Soft Snowfall",
            subtitle = "Drifting flakes with curl turbulence",
            category = VfxCategory.WEATHER,
            solverBadge = "Field",
            emitterType = VfxEmitterKind.BOX,
            primaryColorArgb = 0xFFF4F8FF.toInt(),
            secondaryColorArgb = 0xFFC7DCF5.toInt(),
            gravityY = -1.4f,
            windSpeed = 1.5f,
            windDirection = 45f,
            turbulence = 1.3f,
            drag = 0.8f,
            emissionRate = 120f,
            initialSpeed = 0.4f,
            spreadAngleDeg = 20f,
            lifetimeSec = 5.0f,
            sizeStart = 0.07f,
            sizeEnd = 0.06f,
            glowIntensity = 0.25f,
        ),
        VfxPresetItem(
            id = "plasma_vortex",
            name = "Plasma Vortex",
            subtitle = "Swirling sci-fi energy core",
            category = VfxCategory.ENERGY_SCIFI,
            solverBadge = "Vortex",
            emitterType = VfxEmitterKind.RING,
            primaryColorArgb = 0xFF6DB8FF.toInt(),
            secondaryColorArgb = 0xFF9B7BFF.toInt(),
            gravityY = 0f,
            windSpeed = 0f,
            turbulence = 1.8f,
            drag = 0.22f,
            emissionRate = 210f,
            initialSpeed = 3.4f,
            spreadAngleDeg = 26f,
            lifetimeSec = 2.0f,
            sizeStart = 0.11f,
            sizeEnd = 0.02f,
            glowIntensity = 1.0f,
            blendMode = VfxBlendMode.ADDITIVE,
            collisionEnabled = false,
        ),
        VfxPresetItem(
            id = "portal_arcs",
            name = "Portal Ring",
            subtitle = "Orbiting electric cyan stream",
            category = VfxCategory.ENERGY_SCIFI,
            solverBadge = "Vortex",
            emitterType = VfxEmitterKind.RING,
            primaryColorArgb = 0xFF5CE1C6.toInt(),
            secondaryColorArgb = 0xFF3A8BFF.toInt(),
            gravityY = 0f,
            turbulence = 1.1f,
            emissionRate = 180f,
            initialSpeed = 2.8f,
            spreadAngleDeg = 18f,
            lifetimeSec = 1.9f,
            sizeStart = 0.09f,
            sizeEnd = 0.03f,
            glowIntensity = 0.92f,
            blendMode = VfxBlendMode.ADDITIVE,
            collisionEnabled = false,
        ),
        VfxPresetItem(
            id = "petals",
            name = "Falling Petals",
            subtitle = "Gentle swaying blossom drift",
            category = VfxCategory.NATURE_ORGANIC,
            solverBadge = "Field",
            emitterType = VfxEmitterKind.BOX,
            primaryColorArgb = 0xFFF7A8C4.toInt(),
            secondaryColorArgb = 0xFFFDE2EC.toInt(),
            gravityY = -1.1f,
            windSpeed = 1.9f,
            windDirection = 120f,
            turbulence = 1.5f,
            drag = 0.9f,
            emissionRate = 60f,
            initialSpeed = 0.6f,
            spreadAngleDeg = 35f,
            lifetimeSec = 4.5f,
            sizeStart = 0.12f,
            sizeEnd = 0.11f,
            glowIntensity = 0.15f,
        ),
        VfxPresetItem(
            id = "fireflies",
            name = "Forest Fireflies",
            subtitle = "Wandering warm organic lights",
            category = VfxCategory.NATURE_ORGANIC,
            solverBadge = "Field",
            emitterType = VfxEmitterKind.SPHERE,
            primaryColorArgb = 0xFFFFE673.toInt(),
            secondaryColorArgb = 0xFF9DE66B.toInt(),
            gravityY = 0f,
            windSpeed = 0.35f,
            turbulence = 1.9f,
            drag = 0.7f,
            emissionRate = 48f,
            initialSpeed = 0.8f,
            spreadAngleDeg = 180f,
            lifetimeSec = 4.2f,
            sizeStart = 0.07f,
            sizeEnd = 0.03f,
            glowIntensity = 0.88f,
            blendMode = VfxBlendMode.ADDITIVE,
            collisionEnabled = false,
        ),
        VfxPresetItem(
            id = "confetti",
            name = "Foil Confetti",
            subtitle = "Tumbling celebration scatter",
            category = VfxCategory.MATERIAL_SURFACE,
            solverBadge = "Rigid",
            emitterType = VfxEmitterKind.CONE,
            primaryColorArgb = 0xFFFF8F66.toInt(),
            secondaryColorArgb = 0xFFFFD65C.toInt(),
            gravityY = -3.8f,
            windSpeed = 1.1f,
            turbulence = 1.2f,
            drag = 0.55f,
            emissionRate = 120f,
            initialSpeed = 4.6f,
            spreadAngleDeg = 46f,
            lifetimeSec = 3.2f,
            sizeStart = 0.11f,
            sizeEnd = 0.10f,
            glowIntensity = 0.2f,
        ),
        VfxPresetItem(
            id = "sand_drift",
            name = "Surface Sand",
            subtitle = "Skimming granules along wind",
            category = VfxCategory.MATERIAL_SURFACE,
            solverBadge = "Rigid",
            emitterType = VfxEmitterKind.LINE,
            primaryColorArgb = 0xFFDAB988.toInt(),
            secondaryColorArgb = 0xFFA68255.toInt(),
            gravityY = -6.5f,
            windSpeed = 4.2f,
            windDirection = 10f,
            turbulence = 1.4f,
            drag = 0.25f,
            emissionRate = 175f,
            initialSpeed = 2.6f,
            spreadAngleDeg = 20f,
            lifetimeSec = 2.4f,
            sizeStart = 0.05f,
            sizeEnd = 0.04f,
            glowIntensity = 0.08f,
        ),
        VfxPresetItem(
            id = "ground_fog",
            name = "Ground Fog",
            subtitle = "Low-lying atmospheric haze layer",
            category = VfxCategory.ATMOSPHERIC,
            solverBadge = "Fluid",
            emitterType = VfxEmitterKind.BOX,
            primaryColorArgb = 0xFFC2CDD9.toInt(),
            secondaryColorArgb = 0xFF5D6675.toInt(),
            gravityY = -0.15f,
            windSpeed = 0.85f,
            windDirection = 90f,
            turbulence = 0.65f,
            drag = 0.75f,
            buoyancy = 0.15f,
            emissionRate = 80f,
            initialSpeed = 0.55f,
            spreadAngleDeg = 90f,
            lifetimeSec = 5.5f,
            sizeStart = 0.34f,
            sizeEnd = 0.62f,
            glowIntensity = 0.18f,
            collisionEnabled = false,
        ),
        VfxPresetItem(
            id = "aurora_veil",
            name = "Aurora Veil",
            subtitle = "Ethereal luminous ribbon drift",
            category = VfxCategory.ATMOSPHERIC,
            solverBadge = "Field",
            emitterType = VfxEmitterKind.LINE,
            primaryColorArgb = 0xFF5BB4A0.toInt(),
            secondaryColorArgb = 0xFF6A58C8.toInt(),
            gravityY = 0f,
            windSpeed = 1.1f,
            windDirection = 15f,
            turbulence = 1.0f,
            buoyancy = 0.6f,
            emissionRate = 95f,
            initialSpeed = 0.8f,
            spreadAngleDeg = 22f,
            lifetimeSec = 4.2f,
            sizeStart = 0.24f,
            sizeEnd = 0.48f,
            glowIntensity = 0.72f,
            blendMode = VfxBlendMode.ADDITIVE,
            collisionEnabled = false,
        ),
    )

    fun forCategory(category: VfxCategory): List<VfxPresetItem> =
        all.filter { it.category == category }

    val defaultPreset: VfxPresetItem get() = all.first()
}

@Stable
class VfxEditorState(
    initialPreset: VfxPresetItem = VfxPresetCatalog.defaultPreset,
    initialQuality: VfxQualityTier = VfxQualityTier.BALANCED,
) {
    var activeCategory by mutableStateOf(initialPreset.category)
    var selectedPreset by mutableStateOf(initialPreset)
    var activePropertyTab by mutableStateOf(VfxPropertyTab.EMISSION)

    var emitterType by mutableStateOf(initialPreset.emitterType)
    var emissionRate by mutableFloatStateOf(initialPreset.emissionRate)
    var burstCount by mutableIntStateOf(60)
    var emitterRadius by mutableFloatStateOf(0.85f)
    var initialSpeed by mutableFloatStateOf(initialPreset.initialSpeed)
    var spreadAngleDeg by mutableFloatStateOf(initialPreset.spreadAngleDeg)
    var lifetimeSec by mutableFloatStateOf(initialPreset.lifetimeSec)

    var sizeStart by mutableFloatStateOf(initialPreset.sizeStart)
    var sizeEnd by mutableFloatStateOf(initialPreset.sizeEnd)
    var opacityStart by mutableFloatStateOf(0.92f)
    var opacityEnd by mutableFloatStateOf(0.0f)
    var primaryColorArgb by mutableIntStateOf(initialPreset.primaryColorArgb)
    var secondaryColorArgb by mutableIntStateOf(initialPreset.secondaryColorArgb)
    var glowIntensity by mutableFloatStateOf(initialPreset.glowIntensity)
    var softness by mutableFloatStateOf(0.55f)

    var gravity by mutableFloatStateOf(initialPreset.gravityY)
    var gravityX by mutableFloatStateOf(0f)
    var gravityZ by mutableFloatStateOf(0f)
    var windSpeed by mutableFloatStateOf(initialPreset.windSpeed)
    var windDirection by mutableFloatStateOf(initialPreset.windDirection)
    var windGust by mutableFloatStateOf(0.35f)
    var turbulence by mutableFloatStateOf(initialPreset.turbulence)
    var turbulenceFreq by mutableFloatStateOf(0.9f)
    var drag by mutableFloatStateOf(initialPreset.drag)
    var viscosity by mutableFloatStateOf(initialPreset.viscosity)
    var temperature by mutableFloatStateOf(initialPreset.temperature)
    var buoyancy by mutableFloatStateOf(initialPreset.buoyancy)
    var surfaceTension by mutableFloatStateOf(0.25f)
    var vortexStrength by mutableFloatStateOf(0f)

    var collisionEnabled by mutableStateOf(initialPreset.collisionEnabled)
    var floorBounce by mutableFloatStateOf(0.45f)
    var floorFriction by mutableFloatStateOf(0.32f)
    var sphereColliderEnabled by mutableStateOf(false)
    var sphereColliderRadius by mutableFloatStateOf(0.9f)

    var blendMode by mutableStateOf(initialPreset.blendMode)
    var showGrid by mutableStateOf(true)
    var showGizmo by mutableStateOf(true)
    var showBounds by mutableStateOf(false)
    var depthSort by mutableStateOf(true)
    var motionBlur by mutableStateOf(false)

    var qualityProfile by mutableStateOf(initialQuality)
    var actualBackendLabel by mutableStateOf("CPU (Kotlin)")
    var actualQualityLabel by mutableStateOf(initialQuality.label)
    var particleCount by mutableIntStateOf(0)
    var maxParticles by mutableIntStateOf(initialQuality.maxParticles)
    var memoryUsedMb by mutableFloatStateOf(0.8f)
    var memoryBudgetMb by mutableFloatStateOf(initialQuality.memoryBudgetMb)
    var fps by mutableFloatStateOf(60f)

    var startMs by mutableLongStateOf(0L)
    var endMs by mutableLongStateOf(5000L)
    var currentMs by mutableLongStateOf(0L)
    var playing by mutableStateOf(true)
    var looping by mutableStateOf(true)
    var baked by mutableStateOf(false)
    var bakeProgress by mutableFloatStateOf(0f)
    var cacheStatus by mutableStateOf(VfxCacheStatus.LIVE)
    var keyframeTimesMs by mutableStateOf<List<Long>>(listOf(0L, 1500L, 3500L))

    var cameraYawDeg by mutableFloatStateOf(32f)
    var cameraPitchDeg by mutableFloatStateOf(24f)
    var cameraZoom by mutableFloatStateOf(1.0f)
    var cameraPanX by mutableFloatStateOf(0f)
    var cameraPanY by mutableFloatStateOf(0f)

    val particleStride: Int = 8
    var particleSnapshot by mutableStateOf(FloatArray(0))
    var renderRevision by mutableIntStateOf(0)
    var standalonePreview by mutableStateOf(true)

    var onPlayToggle: (() -> Unit)? = null
    var onReset: (() -> Unit)? = null
    var onSeek: ((Long) -> Unit)? = null
    var onBake: (() -> Unit)? = null
    var onClearCache: (() -> Unit)? = null
    var onSaveToProject: (() -> Unit)? = null
    var onClose: (() -> Unit)? = null
    var onPresetSelected: ((VfxPresetItem) -> Unit)? = null
    var onQualityChanged: ((VfxQualityTier) -> Unit)? = null
    var onParamsChanged: (() -> Unit)? = null

    init {
        generatePreviewParticles()
    }

    fun applyPreset(preset: VfxPresetItem) {
        selectedPreset = preset
        activeCategory = preset.category
        emitterType = preset.emitterType
        emissionRate = preset.emissionRate
        initialSpeed = preset.initialSpeed
        spreadAngleDeg = preset.spreadAngleDeg
        lifetimeSec = preset.lifetimeSec
        sizeStart = preset.sizeStart
        sizeEnd = preset.sizeEnd
        primaryColorArgb = preset.primaryColorArgb
        secondaryColorArgb = preset.secondaryColorArgb
        glowIntensity = preset.glowIntensity
        gravity = preset.gravityY
        gravityX = 0f
        gravityZ = 0f
        windSpeed = preset.windSpeed
        windDirection = preset.windDirection
        turbulence = preset.turbulence
        drag = preset.drag
        viscosity = preset.viscosity
        temperature = preset.temperature
        buoyancy = preset.buoyancy
        blendMode = preset.blendMode
        collisionEnabled = preset.collisionEnabled
        vortexStrength = if (preset.solverBadge == "Vortex") 2.6f else 0f
        markDirty()
        onPresetSelected?.invoke(preset)
        if (standalonePreview) {
            generatePreviewParticles()
        }
    }

    fun selectQuality(tier: VfxQualityTier) {
        qualityProfile = tier
        actualQualityLabel = tier.label
        maxParticles = tier.maxParticles
        memoryBudgetMb = tier.memoryBudgetMb
        if (baked) {
            baked = false
            cacheStatus = VfxCacheStatus.PARTIAL
        }
        onQualityChanged?.invoke(tier)
        if (standalonePreview) {
            generatePreviewParticles()
        }
    }

    fun markDirty() {
        if (baked) {
            baked = false
            bakeProgress = 0f
            cacheStatus = VfxCacheStatus.LIVE
        }
        onParamsChanged?.invoke()
    }

    fun resetCamera() {
        cameraYawDeg = 32f
        cameraPitchDeg = 24f
        cameraZoom = 1.0f
        cameraPanX = 0f
        cameraPanY = 0f
    }

    fun togglePlay() {
        playing = !playing
        onPlayToggle?.invoke()
    }

    fun resetSimulation() {
        currentMs = startMs
        playing = false
        onReset?.invoke()
        if (standalonePreview) {
            generatePreviewParticles()
        }
    }

    fun seekTo(timeMs: Long) {
        currentMs = timeMs.coerceIn(startMs, endMs)
        onSeek?.invoke(currentMs)
        if (standalonePreview) {
            generatePreviewParticles()
        }
    }

    fun triggerBake() {
        if (onBake != null) {
            cacheStatus = VfxCacheStatus.BAKING
            onBake?.invoke()
        } else {
            baked = true
            bakeProgress = 1f
            cacheStatus = VfxCacheStatus.BAKED
        }
    }

    fun clearCache() {
        baked = false
        bakeProgress = 0f
        cacheStatus = VfxCacheStatus.EMPTY
        onClearCache?.invoke()
    }

    fun toggleKeyframeAtCurrent() {
        val snap = (currentMs / 50L) * 50L
        val existing = keyframeTimesMs.firstOrNull { abs(it - snap) < 60L }
        keyframeTimesMs = if (existing != null) {
            keyframeTimesMs.filterNot { it == existing }
        } else {
            (keyframeTimesMs + snap).sorted()
        }
    }

    fun updateSnapshot(
        data: FloatArray,
        count: Int,
        backendLabel: String = actualBackendLabel,
        qualityLabel: String = actualQualityLabel,
        memoryMb: Float = memoryUsedMb,
        fpsValue: Float = fps,
    ) {
        particleSnapshot = data
        particleCount = count.coerceAtLeast(0)
        actualBackendLabel = backendLabel
        actualQualityLabel = qualityLabel
        memoryUsedMb = memoryMb.coerceAtLeast(0f)
        fps = fpsValue.coerceAtLeast(0f)
        renderRevision += 1
    }

    fun saveToProject() {
        onSaveToProject?.invoke()
    }

    fun close() {
        onClose?.invoke()
    }

    fun generatePreviewParticles() {
        val targetCount = when (qualityProfile) {
            VfxQualityTier.PREVIEW -> 120
            VfxQualityTier.BALANCED -> 240
            VfxQualityTier.HIGH -> 360
            VfxQualityTier.ULTRA -> 480
        }.coerceAtMost(maxParticles)
        val buffer = FloatArray(targetCount * particleStride)
        val timeSec = (currentMs - startMs).coerceAtLeast(0L) / 1000f
        val life = lifetimeSec.coerceAtLeast(0.4f)
        val windRad = (windDirection * PI / 180.0).toFloat()
        val wx = cos(windRad) * windSpeed
        val wz = sin(windRad) * windSpeed
        val c1r = ((primaryColorArgb ushr 16) and 0xFF) / 255f
        val c1g = ((primaryColorArgb ushr 8) and 0xFF) / 255f
        val c1b = (primaryColorArgb and 0xFF) / 255f
        val c2r = ((secondaryColorArgb ushr 16) and 0xFF) / 255f
        val c2g = ((secondaryColorArgb ushr 8) and 0xFF) / 255f
        val c2b = (secondaryColorArgb and 0xFF) / 255f
        val spreadRad = (spreadAngleDeg * PI / 180.0).toFloat()

        for (i in 0 until targetCount) {
            val h1 = hashFloat(i * 17 + 3)
            val h2 = hashFloat(i * 31 + 11)
            val h3 = hashFloat(i * 47 + 23)
            val phase = ((timeSec / life) + h1) % 1f
            val age = phase * life
            val angle = h2 * (2f * PI.toFloat())
            val cone = h3 * spreadRad

            var ox = 0f
            var oy = 0.25f
            var oz = 0f
            when (emitterType) {
                VfxEmitterKind.POINT -> {
                    oy = if (selectedPreset.category == VfxCategory.WEATHER) 3.4f else 0.35f
                }
                VfxEmitterKind.LINE -> {
                    ox = (h2 - 0.5f) * emitterRadius * 3.2f
                    oy = if (selectedPreset.category == VfxCategory.ATMOSPHERIC) 1.6f else 2.2f
                }
                VfxEmitterKind.SPHERE -> {
                    val r = emitterRadius * (0.3f + 0.7f * h3)
                    ox = cos(angle) * r
                    oz = sin(angle) * r
                    oy = 0.9f + (h1 - 0.5f) * r
                }
                VfxEmitterKind.BOX -> {
                    ox = (h2 - 0.5f) * emitterRadius * 3.6f
                    oz = (h3 - 0.5f) * emitterRadius * 3.6f
                    oy = if (selectedPreset.category == VfxCategory.WEATHER) 3.6f else 1.2f
                }
                VfxEmitterKind.CONE -> {
                    ox = cos(angle) * emitterRadius * 0.25f
                    oz = sin(angle) * emitterRadius * 0.25f
                    oy = 0.1f
                }
                VfxEmitterKind.RING -> {
                    val r = emitterRadius * (0.85f + 0.3f * h3)
                    ox = cos(angle) * r
                    oz = sin(angle) * r
                    oy = if (vortexStrength > 0.1f) 1.2f else 0.12f
                }
            }

            val upBias = if (buoyancy > 0f) 1f else if (gravity < -1f) 0.7f else 0.35f
            val vx = sin(cone) * cos(angle) * initialSpeed * 0.55f + wx * 0.45f
            val vz = sin(cone) * sin(angle) * initialSpeed * 0.55f + wz * 0.45f
            val vy = cos(cone) * initialSpeed * upBias * (0.6f + 0.4f * h3)

            val damping = 1f / (1f + drag * age * 0.8f)
            var px = ox + vx * age * damping + sin(age * (1.8f + turbulenceFreq) + i * 0.7f) * turbulence * 0.14f
            var pz = oz + vz * age * damping + cos(age * (1.5f + turbulenceFreq) + i * 0.9f) * turbulence * 0.14f
            var py = oy + vy * age * damping + 0.5f * (gravity * 0.22f + buoyancy * 0.55f) * age * age

            if (vortexStrength > 0.1f) {
                val spin = age * vortexStrength * 1.35f
                val cs = cos(spin)
                val sn = sin(spin)
                val rx = px * cs - pz * sn
                val rz = px * sn + pz * cs
                px = rx
                pz = rz
            }

            if (collisionEnabled && py < 0.02f) {
                val over = -py
                py = 0.02f + over * floorBounce * 0.5f
                val radial = 1f + over * (1f - floorFriction) * 0.35f
                px *= radial
                pz *= radial
            }

            val size = (sizeStart + (sizeEnd - sizeStart) * phase).coerceAtLeast(0.015f)
            val fadeIn = (phase / 0.12f).coerceIn(0f, 1f)
            val fadeOut = ((1f - phase) / 0.28f).coerceIn(0f, 1f)
            val alpha = ((opacityStart + (opacityEnd - opacityStart) * phase) * fadeIn * fadeOut).coerceIn(0f, 1f)

            val idx = i * particleStride
            buffer[idx] = px
            buffer[idx + 1] = py
            buffer[idx + 2] = pz
            buffer[idx + 3] = size
            buffer[idx + 4] = c1r + (c2r - c1r) * phase
            buffer[idx + 5] = c1g + (c2g - c1g) * phase
            buffer[idx + 6] = c1b + (c2b - c1b) * phase
            buffer[idx + 7] = alpha
        }

        particleSnapshot = buffer
        particleCount = targetCount
        memoryUsedMb = ((targetCount * particleStride * 4) / 1048576f + 0.45f + (if (baked) 1.6f else 0f))
        renderRevision += 1
    }

    private fun hashFloat(seed: Int): Float {
        var x = seed * 374761393 + 668265263
        x = (x xor (x ushr 13)) * 1274126177
        x = x xor (x ushr 16)
        return ((x and 0x7FFFFFFF).toFloat() / 0x7FFFFFFF.toFloat())
    }
}

internal fun formatFixed(value: Float, decimals: Int): String {
    if (decimals <= 0) return value.roundToInt().toString()
    var scale = 1
    repeat(decimals) { scale *= 10 }
    val scaled = (value * scale).roundToInt()
    val sign = if (scaled < 0) "-" else ""
    val mag = abs(scaled)
    val whole = mag / scale
    val frac = (mag % scale).toString().padStart(decimals, '0')
    return "$sign$whole.$frac"
}

internal fun formatTimecode(ms: Long): String {
    val clamped = ms.coerceAtLeast(0L)
    val totalSec = clamped / 1000L
    val mins = totalSec / 60L
    val secs = totalSec % 60L
    val hundredths = (clamped % 1000L) / 10L
    val mm = mins.toString().padStart(2, '0')
    val ss = secs.toString().padStart(2, '0')
    val hh = hundredths.toString().padStart(2, '0')
    return "$mm:$ss.$hh"
}
