package app.absentmotion.vfx

data class VfxPreset(
    val id: String,
    val name: String,
    val category: VfxCategory,
    val description: String,
    val config: VfxSimulationConfig,
)

object VfxPresets {
    private val presets: List<VfxPreset> = buildList {
        add(
            preset(
                id = "ocean_waves",
                name = "Ocean Waves",
                category = VfxCategory.WATER,
                description = "Rolling sea spray and crests across a wide surface",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(0f, 0f, 0f),
                    direction = Vec3(0.4f, 1f, 0f).normalized(),
                    boxHalfExtents = Vec3(6f, 0.25f, 3f),
                    ratePerSec = 180f,
                    speedMin = 0.8f,
                    speedMax = 2.4f,
                    spreadAngleDeg = 28f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 1.6f,
                    lifetimeMax = 3.2f,
                    sizeMin = 0.14f,
                    sizeMax = 0.42f,
                    density = 1000f,
                    drag = 0.25f,
                    gravityScale = 0.7f,
                    turbulenceStrength = 0.9f,
                    viscosity = 0.15f,
                    shape = ParticleShapeKind.DROPLET,
                    blendMode = BlendModeVfx.ALPHA,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xCC1E6D96.toInt()),
                        VfxColorStop(0.5f, 0xBB4BA3C7.toInt()),
                        VfxColorStop(1f, 0x00E6F7FF),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "waterfall",
                name = "Waterfall",
                category = VfxCategory.WATER,
                description = "Cascading sheet of water with mist spray",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(0f, 4f, 0f),
                    direction = Vec3(0f, -1f, 0.25f).normalized(),
                    boxHalfExtents = Vec3(1.8f, 0.1f, 0.2f),
                    ratePerSec = 260f,
                    speedMin = 1.5f,
                    speedMax = 3.0f,
                    spreadAngleDeg = 10f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 1.2f,
                    lifetimeMax = 2.0f,
                    sizeMin = 0.08f,
                    sizeMax = 0.24f,
                    density = 1000f,
                    drag = 0.05f,
                    gravityScale = 1.4f,
                    viscosity = 0.1f,
                    collisionEnabled = true,
                    shape = ParticleShapeKind.STREAK,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xD98BD3F7.toInt()),
                        VfxColorStop(0.7f, 0xCCF2FAFF.toInt()),
                        VfxColorStop(1f, 0x00FFFFFF),
                    ),
                ),
                subEmitters = listOf(
                    SubEmitterConfig("wf_mist", SubEmitterTrigger.ON_COLLISION, count = 3, speedScale = 0.4f, sizeScale = 1.8f),
                ),
            ),
        )
        add(
            preset(
                id = "fountain",
                name = "Fountain",
                category = VfxCategory.WATER,
                description = "Upward pressurized water arc with splash droplets",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    origin = Vec3(0f, 0f, 0f),
                    direction = Vec3.UP,
                    radius = 0.18f,
                    coneAngleDeg = 16f,
                    ratePerSec = 220f,
                    speedMin = 4.2f,
                    speedMax = 6.2f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 1.4f,
                    lifetimeMax = 2.2f,
                    sizeMin = 0.06f,
                    sizeMax = 0.15f,
                    density = 1000f,
                    drag = 0.08f,
                    gravityScale = 1.2f,
                    collisionEnabled = true,
                    shape = ParticleShapeKind.DROPLET,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xE6C6ECFF.toInt()),
                        VfxColorStop(1f, 0x00FFFFFF),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "splash",
                name = "Water Splash",
                category = VfxCategory.WATER,
                description = "High-energy radial burst of liquid droplets",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    direction = Vec3.UP,
                    radius = 0.3f,
                    coneAngleDeg = 55f,
                    ratePerSec = 0f,
                    burstCount = 180,
                    burstTimesSec = listOf(0f, 2f),
                    speedMin = 3f,
                    speedMax = 7.5f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 0.7f,
                    lifetimeMax = 1.4f,
                    sizeMin = 0.05f,
                    sizeMax = 0.18f,
                    density = 1000f,
                    drag = 0.12f,
                    gravityScale = 1.5f,
                    shape = ParticleShapeKind.DROPLET,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFEAF7FF.toInt()),
                        VfxColorStop(1f, 0x00B3E5FC),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "droplets",
                name = "Droplets",
                category = VfxCategory.WATER,
                description = "Slow dripping beads falling cleanly under gravity",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(0f, 3f, 0f),
                    direction = Vec3.DOWN,
                    boxHalfExtents = Vec3(1.5f, 0.05f, 1.5f),
                    ratePerSec = 24f,
                    speedMin = 0.1f,
                    speedMax = 0.4f,
                    spreadAngleDeg = 4f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 1.6f,
                    lifetimeMax = 2.4f,
                    sizeMin = 0.07f,
                    sizeMax = 0.13f,
                    density = 1000f,
                    gravityScale = 1.2f,
                    collisionEnabled = true,
                    shape = ParticleShapeKind.DROPLET,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xEEB8E5FF.toInt()),
                        VfxColorStop(1f, 0x33B8E5FF),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "rain_accumulation",
                name = "Rain Accumulation",
                category = VfxCategory.WATER,
                description = "Falling rain creating spreading surface splashes",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(0f, 5f, 0f),
                    direction = Vec3(0.08f, -1f, 0f).normalized(),
                    boxHalfExtents = Vec3(4.5f, 0.1f, 4.5f),
                    ratePerSec = 320f,
                    speedMin = 7f,
                    speedMax = 10f,
                    spreadAngleDeg = 3f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 0.7f,
                    lifetimeMax = 1.2f,
                    sizeMin = 0.03f,
                    sizeMax = 0.06f,
                    collisionEnabled = true,
                    shape = ParticleShapeKind.STREAK,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xAACFE9FF.toInt()),
                        VfxColorStop(1f, 0x22CFE9FF),
                    ),
                ),
                subEmitters = listOf(
                    SubEmitterConfig("rain_ripple", SubEmitterTrigger.ON_COLLISION, count = 2, speedScale = 0.25f, sizeScale = 2.2f),
                ),
            ),
        )
        add(
            preset(
                id = "pouring",
                name = "Pouring Liquid",
                category = VfxCategory.WATER,
                description = "Cohesive laminar stream pouring from a nozzle",
                emitter = EmitterConfig(
                    type = EmitterType.DIRECTIONAL,
                    origin = Vec3(0f, 2.5f, 0f),
                    direction = Vec3(0.3f, -1f, 0f).normalized(),
                    radius = 0.08f,
                    ratePerSec = 240f,
                    speedMin = 2.0f,
                    speedMax = 2.8f,
                    spreadAngleDeg = 4f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 1.0f,
                    lifetimeMax = 1.6f,
                    sizeMin = 0.08f,
                    sizeMax = 0.14f,
                    density = 1000f,
                    viscosity = 0.35f,
                    collisionEnabled = true,
                    shape = ParticleShapeKind.DROPLET,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xE69EDFFF.toInt()),
                        VfxColorStop(1f, 0x0080CCFF),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "water_jet",
                name = "Water Jet",
                category = VfxCategory.WATER,
                description = "High-velocity pressurized spray jet",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    direction = Vec3(1f, 0.2f, 0f).normalized(),
                    radius = 0.05f,
                    coneAngleDeg = 7f,
                    ratePerSec = 300f,
                    speedMin = 10f,
                    speedMax = 14f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 0.6f,
                    lifetimeMax = 1.1f,
                    sizeMin = 0.05f,
                    sizeMax = 0.18f,
                    drag = 0.2f,
                    gravityScale = 0.9f,
                    shape = ParticleShapeKind.STREAK,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xF0FFFFFF.toInt()),
                        VfxColorStop(1f, 0x00B3E5FC),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "bubbles",
                name = "Bubbles",
                category = VfxCategory.WATER,
                description = "Buoyant rising iridescent bubbles",
                emitter = EmitterConfig(
                    type = EmitterType.SPHERE,
                    radius = 1.2f,
                    direction = Vec3.UP,
                    ratePerSec = 45f,
                    speedMin = 0.4f,
                    speedMax = 1.0f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 2.5f,
                    lifetimeMax = 5.0f,
                    sizeMin = 0.06f,
                    sizeMax = 0.22f,
                    drag = 0.6f,
                    gravityScale = -0.35f,
                    buoyancy = 0.8f,
                    turbulenceStrength = 0.6f,
                    shape = ParticleShapeKind.RING,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0x99D8F6FF.toInt()),
                        VfxColorStop(0.5f, 0xBBF4E8FF.toInt()),
                        VfxColorStop(1f, 0x00FFFFFF),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "mist",
                name = "Mist",
                category = VfxCategory.WATER,
                description = "Soft drifting water vapor layer",
                emitter = EmitterConfig(
                    type = EmitterType.VOLUME,
                    boxHalfExtents = Vec3(4f, 0.8f, 4f),
                    ratePerSec = 35f,
                    speedMin = 0.1f,
                    speedMax = 0.4f,
                    spreadAngleDeg = 180f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 4f,
                    lifetimeMax = 7f,
                    sizeMin = 0.6f,
                    sizeMax = 1.6f,
                    drag = 0.8f,
                    gravityScale = -0.02f,
                    turbulenceStrength = 0.35f,
                    shape = ParticleShapeKind.SMOKE_PUFF,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0x00E8F6FF),
                        VfxColorStop(0.35f, 0x44E8F6FF),
                        VfxColorStop(1f, 0x00FFFFFF),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "ripples",
                name = "Water Ripples",
                category = VfxCategory.WATER,
                description = "Expanding concentric surface ripple rings",
                emitter = EmitterConfig(
                    type = EmitterType.POINT,
                    origin = Vec3.ZERO,
                    direction = Vec3.UP,
                    ratePerSec = 4f,
                    speedMin = 0f,
                    speedMax = 0f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 2.0f,
                    lifetimeMax = 2.6f,
                    sizeMin = 0.25f,
                    sizeMax = 0.35f,
                    gravityScale = 0f,
                    shape = ParticleShapeKind.RING,
                    sizeOverLife = listOf(VfxCurveKey(0f, 0.3f), VfxCurveKey(1f, 6.0f)),
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xCCD2F1FF.toInt()),
                        VfxColorStop(1f, 0x00FFFFFF),
                    ),
                ),
            ),
        )

        add(
            preset(
                id = "white_smoke",
                name = "White Smoke",
                category = VfxCategory.SMOKE,
                description = "Billowing clean white smoke plume",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    radius = 0.25f,
                    coneAngleDeg = 18f,
                    ratePerSec = 42f,
                    speedMin = 0.8f,
                    speedMax = 1.6f,
                ),
                properties = smokeProps(0xD0ECEFF1.toInt(), 0x80CFD8DC.toInt(), 0x00B0BEC5, 0.55f),
            ),
        )
        add(
            preset(
                id = "black_smoke",
                name = "Black Smoke",
                category = VfxCategory.SMOKE,
                description = "Heavy dark oil or tire smoke rising steadily",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    radius = 0.35f,
                    coneAngleDeg = 22f,
                    ratePerSec = 55f,
                    speedMin = 1.0f,
                    speedMax = 2.2f,
                ),
                properties = smokeProps(0xEE1E2124.toInt(), 0xAA2F3438.toInt(), 0x00454A4F, 0.7f),
            ),
        )
        add(
            preset(
                id = "colored_smoke",
                name = "Colored Smoke",
                category = VfxCategory.SMOKE,
                description = "Vibrant signal smoke flare plume",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    radius = 0.2f,
                    coneAngleDeg = 14f,
                    ratePerSec = 60f,
                    speedMin = 1.4f,
                    speedMax = 2.6f,
                ),
                properties = smokeProps(0xE0FF4081.toInt(), 0xB07C4DFF.toInt(), 0x00448AFF, 0.6f),
            ),
        )
        add(
            preset(
                id = "ground_fog",
                name = "Ground Fog",
                category = VfxCategory.SMOKE,
                description = "Low-hugging atmospheric floor fog",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(0f, 0.2f, 0f),
                    boxHalfExtents = Vec3(5f, 0.3f, 5f),
                    ratePerSec = 28f,
                    speedMin = 0.1f,
                    speedMax = 0.35f,
                    spreadAngleDeg = 180f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 5f,
                    lifetimeMax = 8f,
                    sizeMin = 1.0f,
                    sizeMax = 2.2f,
                    drag = 0.9f,
                    gravityScale = 0.02f,
                    buoyancy = 0.05f,
                    turbulenceStrength = 0.25f,
                    shape = ParticleShapeKind.SMOKE_PUFF,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0x00DCE4E8),
                        VfxColorStop(0.4f, 0x55DCE4E8),
                        VfxColorStop(1f, 0x00CFD8DC),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "steam",
                name = "Steam",
                category = VfxCategory.SMOKE,
                description = "Hot translucent steam wisps dissipating quickly",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    radius = 0.2f,
                    coneAngleDeg = 12f,
                    ratePerSec = 50f,
                    speedMin = 1.2f,
                    speedMax = 2.0f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 1.2f,
                    lifetimeMax = 2.2f,
                    sizeMin = 0.22f,
                    sizeMax = 0.55f,
                    initialTemperature = 110f,
                    drag = 0.55f,
                    gravityScale = -0.35f,
                    buoyancy = 1.1f,
                    turbulenceStrength = 0.6f,
                    shape = ParticleShapeKind.SMOKE_PUFF,
                    sizeOverLife = listOf(VfxCurveKey(0f, 0.5f), VfxCurveKey(1f, 2.4f)),
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0x88FFFFFF.toInt()),
                        VfxColorStop(1f, 0x00FFFFFF),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "smoke_rings",
                name = "Smoke Rings",
                category = VfxCategory.SMOKE,
                description = "Expanding buoyant vortex smoke rings",
                emitter = EmitterConfig(
                    type = EmitterType.POINT,
                    direction = Vec3.UP,
                    ratePerSec = 1.8f,
                    speedMin = 1.8f,
                    speedMax = 2.2f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 3.0f,
                    lifetimeMax = 4.2f,
                    sizeMin = 0.35f,
                    sizeMax = 0.45f,
                    drag = 0.4f,
                    gravityScale = -0.15f,
                    buoyancy = 0.3f,
                    shape = ParticleShapeKind.RING,
                    sizeOverLife = listOf(VfxCurveKey(0f, 0.6f), VfxCurveKey(1f, 3.8f)),
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xD0E0E0E0.toInt()),
                        VfxColorStop(1f, 0x00BDBDBD),
                    ),
                ),
            ),
        )

        add(
            preset(
                id = "campfire",
                name = "Campfire",
                category = VfxCategory.FIRE,
                description = "Warm crackling campfire flames with rising embers",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    radius = 0.4f,
                    coneAngleDeg = 18f,
                    ratePerSec = 120f,
                    speedMin = 1.0f,
                    speedMax = 2.4f,
                ),
                properties = fireProps(
                    0xFFFFF59D.toInt(),
                    0xFFFF9800.toInt(),
                    0x00BF360C,
                    480f,
                    1.4f,
                ),
                subEmitters = listOf(
                    SubEmitterConfig("cf_ember", SubEmitterTrigger.ON_BIRTH, count = 1, probability = 0.25f, speedScale = 1.3f, sizeScale = 0.18f),
                ),
            ),
        )
        add(
            preset(
                id = "candle",
                name = "Candle Flame",
                category = VfxCategory.FIRE,
                description = "Small gentle flickering candle flame",
                emitter = EmitterConfig(
                    type = EmitterType.POINT,
                    direction = Vec3.UP,
                    ratePerSec = 45f,
                    speedMin = 0.3f,
                    speedMax = 0.6f,
                    spreadAngleDeg = 8f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 0.35f,
                    lifetimeMax = 0.65f,
                    sizeMin = 0.05f,
                    sizeMax = 0.12f,
                    initialTemperature = 420f,
                    gravityScale = -0.3f,
                    buoyancy = 0.9f,
                    turbulenceStrength = 0.2f,
                    shape = ParticleShapeKind.FLAME,
                    blendMode = BlendModeVfx.ADDITIVE,
                    glowIntensity = 0.9f,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFFFFDE7.toInt()),
                        VfxColorStop(0.4f, 0xFFFFB300.toInt()),
                        VfxColorStop(1f, 0x00E65100),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "torch",
                name = "Torch",
                category = VfxCategory.FIRE,
                description = "Wind-whipped blazing torch flame",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    radius = 0.12f,
                    coneAngleDeg = 16f,
                    ratePerSec = 95f,
                    speedMin = 1.6f,
                    speedMax = 3.2f,
                ),
                properties = fireProps(0xFFFFFFB0.toInt(), 0xFFFF6D00.toInt(), 0x00B71C1C, 540f, 1.7f),
            ),
        )
        add(
            preset(
                id = "fireball",
                name = "Fireball",
                category = VfxCategory.FIRE,
                description = "Roaring spherical ball of superheated fire",
                emitter = EmitterConfig(
                    type = EmitterType.SPHERE,
                    radius = 0.6f,
                    shellOnly = false,
                    ratePerSec = 220f,
                    speedMin = 1.5f,
                    speedMax = 3.5f,
                ),
                properties = fireProps(0xFFFFFFFF.toInt(), 0xFFFF7043.toInt(), 0x003E2723, 750f, 1.2f).copy(
                    sizeMin = 0.25f,
                    sizeMax = 0.65f,
                ),
            ),
        )
        add(
            preset(
                id = "embers",
                name = "Embers",
                category = VfxCategory.FIRE,
                description = "Glowing orange embers drifting upward on heat currents",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    boxHalfExtents = Vec3(1.2f, 0.2f, 1.2f),
                    ratePerSec = 70f,
                    speedMin = 0.6f,
                    speedMax = 1.8f,
                    spreadAngleDeg = 35f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 2.0f,
                    lifetimeMax = 4.0f,
                    sizeMin = 0.025f,
                    sizeMax = 0.06f,
                    initialTemperature = 600f,
                    drag = 0.35f,
                    gravityScale = -0.25f,
                    buoyancy = 0.8f,
                    turbulenceStrength = 1.2f,
                    shape = ParticleShapeKind.SPARK,
                    blendMode = BlendModeVfx.ADDITIVE,
                    glowIntensity = 1.0f,
                    trailsEnabled = true,
                    trailLength = 6,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFFFE082.toInt()),
                        VfxColorStop(0.5f, 0xFFFF6D00.toInt()),
                        VfxColorStop(1f, 0x00BF360C),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "sparks",
                name = "Sparks",
                category = VfxCategory.FIRE,
                description = "Fast ballistic metallic welding sparks",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    direction = Vec3(0.4f, 1f, 0f).normalized(),
                    coneAngleDeg = 38f,
                    ratePerSec = 180f,
                    speedMin = 4.5f,
                    speedMax = 11.0f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 0.4f,
                    lifetimeMax = 1.1f,
                    sizeMin = 0.02f,
                    sizeMax = 0.05f,
                    drag = 0.12f,
                    gravityScale = 1.4f,
                    collisionEnabled = true,
                    shape = ParticleShapeKind.STREAK,
                    blendMode = BlendModeVfx.ADDITIVE,
                    glowIntensity = 1.2f,
                    trailsEnabled = true,
                    trailLength = 8,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFFFFFFF.toInt()),
                        VfxColorStop(0.35f, 0xFFFFD54F.toInt()),
                        VfxColorStop(1f, 0x00FF3D00),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "blue_fire",
                name = "Blue Fire",
                category = VfxCategory.FIRE,
                description = "High-temperature cyan-blue plasma flame",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    radius = 0.25f,
                    coneAngleDeg = 14f,
                    ratePerSec = 130f,
                    speedMin = 1.5f,
                    speedMax = 3.0f,
                ),
                properties = fireProps(0xFFE0F7FA.toInt(), 0xFF00B0FF.toInt(), 0x001A237E, 950f, 1.8f),
            ),
        )
        add(
            preset(
                id = "magical_fire",
                name = "Magical Fire",
                category = VfxCategory.FIRE,
                description = "Arcane violet-emerald swirling flame",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    radius = 0.3f,
                    coneAngleDeg = 22f,
                    ratePerSec = 110f,
                    speedMin = 1.1f,
                    speedMax = 2.6f,
                ),
                properties = fireProps(0xFFE040FB.toInt(), 0xFF00E676.toInt(), 0x00311B92, 620f, 1.3f).copy(
                    turbulenceStrength = 1.4f,
                ),
            ),
        )

        add(
            preset(
                id = "dust_cloud",
                name = "Dust Cloud",
                category = VfxCategory.DUST_DEBRIS,
                description = "Soft billowing earthy dust plume",
                emitter = EmitterConfig(
                    type = EmitterType.SPHERE,
                    radius = 0.8f,
                    ratePerSec = 45f,
                    speedMin = 0.5f,
                    speedMax = 1.6f,
                ),
                properties = smokeProps(0xCCC4A882.toInt(), 0x88A68B6A.toInt(), 0x007A6248, 0.1f),
            ),
        )
        add(
            preset(
                id = "sandstorm",
                name = "Sandstorm",
                category = VfxCategory.DUST_DEBRIS,
                description = "Wind-driven desert sand sweeping across frame",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(-6f, 2f, 0f),
                    direction = Vec3.RIGHT,
                    boxHalfExtents = Vec3(0.4f, 3.0f, 4.0f),
                    ratePerSec = 320f,
                    speedMin = 7f,
                    speedMax = 13f,
                    spreadAngleDeg = 12f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 1.4f,
                    lifetimeMax = 2.4f,
                    sizeMin = 0.04f,
                    sizeMax = 0.25f,
                    drag = 0.15f,
                    gravityScale = 0.15f,
                    turbulenceStrength = 1.6f,
                    shape = ParticleShapeKind.SOFT_DOT,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0x00D8B888),
                        VfxColorStop(0.25f, 0xBBCCA470.toInt()),
                        VfxColorStop(1f, 0x00B8905E),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "gravel",
                name = "Gravel",
                category = VfxCategory.DUST_DEBRIS,
                description = "Tumbling stone pellets with ground bounce",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    coneAngleDeg = 35f,
                    ratePerSec = 0f,
                    burstCount = 140,
                    burstTimesSec = listOf(0f),
                    speedMin = 3f,
                    speedMax = 8f,
                ),
                properties = debrisProps(0xFF7D7872.toInt(), 0.05f, 0.12f, 2.2f),
            ),
        )
        add(
            preset(
                id = "debris",
                name = "Debris",
                category = VfxCategory.DUST_DEBRIS,
                description = "Mixed impact chunks tumbling outward",
                emitter = EmitterConfig(
                    type = EmitterType.SPHERE,
                    radius = 0.4f,
                    ratePerSec = 0f,
                    burstCount = 120,
                    burstTimesSec = listOf(0f),
                    speedMin = 4f,
                    speedMax = 10f,
                ),
                properties = debrisProps(0xFF635A52.toInt(), 0.08f, 0.24f, 2.0f),
            ),
        )
        add(
            preset(
                id = "glass_fragments",
                name = "Glass Fragments",
                category = VfxCategory.DUST_DEBRIS,
                description = "Sharp glistening glass shards shattering outward",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    boxHalfExtents = Vec3(0.8f, 0.8f, 0.05f),
                    direction = Vec3.FORWARD,
                    ratePerSec = 0f,
                    burstCount = 130,
                    burstTimesSec = listOf(0f),
                    speedMin = 3f,
                    speedMax = 9f,
                    spreadAngleDeg = 35f,
                ),
                properties = debrisProps(0xCCE0F7FA.toInt(), 0.06f, 0.2f, 1.8f).copy(glowIntensity = 0.35f),
            ),
        )
        add(
            preset(
                id = "wood_fragments",
                name = "Wood Fragments",
                category = VfxCategory.DUST_DEBRIS,
                description = "Spinning splintered timber shards",
                emitter = EmitterConfig(
                    type = EmitterType.SPHERE,
                    radius = 0.3f,
                    ratePerSec = 0f,
                    burstCount = 100,
                    burstTimesSec = listOf(0f),
                    speedMin = 2.5f,
                    speedMax = 7.5f,
                ),
                properties = debrisProps(0xFF8D6E63.toInt(), 0.07f, 0.22f, 1.5f),
            ),
        )
        add(
            preset(
                id = "metal_fragments",
                name = "Metal Fragments",
                category = VfxCategory.DUST_DEBRIS,
                description = "Heavy ricocheting steel shrapnel",
                emitter = EmitterConfig(
                    type = EmitterType.SPHERE,
                    radius = 0.2f,
                    ratePerSec = 0f,
                    burstCount = 110,
                    burstTimesSec = listOf(0f),
                    speedMin = 5f,
                    speedMax = 13f,
                ),
                properties = debrisProps(0xFF90A4AE.toInt(), 0.05f, 0.16f, 3.0f),
            ),
        )
        add(
            preset(
                id = "falling_leaves",
                name = "Falling Leaves",
                category = VfxCategory.DUST_DEBRIS,
                description = "Autumn leaves fluttering softly downward",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(0f, 5f, 0f),
                    direction = Vec3.DOWN,
                    boxHalfExtents = Vec3(4f, 0.4f, 4f),
                    ratePerSec = 26f,
                    speedMin = 0.4f,
                    speedMax = 1.0f,
                    spreadAngleDeg = 35f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 4f,
                    lifetimeMax = 7f,
                    sizeMin = 0.12f,
                    sizeMax = 0.22f,
                    spinMinDeg = -120f,
                    spinMaxDeg = 120f,
                    drag = 0.9f,
                    gravityScale = 0.22f,
                    turbulenceStrength = 1.1f,
                    shape = ParticleShapeKind.LEAF,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFE65100.toInt()),
                        VfxColorStop(0.5f, 0xFFF9A825.toInt()),
                        VfxColorStop(1f, 0x33795548),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "ash",
                name = "Ash",
                category = VfxCategory.DUST_DEBRIS,
                description = "Slow-drifting gray volcanic ash flakes",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(0f, 4.5f, 0f),
                    direction = Vec3.DOWN,
                    boxHalfExtents = Vec3(5f, 1f, 5f),
                    ratePerSec = 55f,
                    speedMin = 0.2f,
                    speedMax = 0.8f,
                    spreadAngleDeg = 50f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 4f,
                    lifetimeMax = 8f,
                    sizeMin = 0.04f,
                    sizeMax = 0.1f,
                    drag = 0.85f,
                    gravityScale = 0.12f,
                    turbulenceStrength = 0.9f,
                    shape = ParticleShapeKind.SHARD,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xCC9E9E9E.toInt()),
                        VfxColorStop(1f, 0x00616161),
                    ),
                ),
            ),
        )

        add(
            preset(
                id = "cinematic_explosion",
                name = "Cinematic Explosion",
                category = VfxCategory.EXPLOSION,
                description = "Multi-stage blast with flash, fireball, sparks, and smoke",
                emitter = EmitterConfig(
                    type = EmitterType.SPHERE,
                    radius = 0.45f,
                    ratePerSec = 0f,
                    burstCount = 320,
                    burstTimesSec = listOf(0f),
                    speedMin = 3f,
                    speedMax = 14f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 0.9f,
                    lifetimeMax = 2.6f,
                    sizeMin = 0.25f,
                    sizeMax = 0.95f,
                    initialTemperature = 1200f,
                    drag = 1.1f,
                    gravityScale = -0.15f,
                    buoyancy = 1.2f,
                    turbulenceStrength = 1.4f,
                    shape = ParticleShapeKind.SMOKE_PUFF,
                    blendMode = BlendModeVfx.ADDITIVE,
                    glowIntensity = 1.3f,
                    sizeOverLife = listOf(VfxCurveKey(0f, 0.4f), VfxCurveKey(0.4f, 1.8f), VfxCurveKey(1f, 2.8f)),
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFFFFFFF.toInt()),
                        VfxColorStop(0.18f, 0xFFFFD54F.toInt()),
                        VfxColorStop(0.45f, 0xFFFF5722.toInt()),
                        VfxColorStop(0.75f, 0xCC424242.toInt()),
                        VfxColorStop(1f, 0x00212121),
                    ),
                ),
                subEmitters = listOf(
                    SubEmitterConfig("exp_sparks", SubEmitterTrigger.ON_BIRTH, count = 2, probability = 0.35f, speedScale = 1.6f, sizeScale = 0.15f),
                ),
            ),
        )
        add(
            preset(
                id = "shockwave",
                name = "Shockwave",
                category = VfxCategory.EXPLOSION,
                description = "Rapidly expanding pressure ring blast wave",
                emitter = EmitterConfig(
                    type = EmitterType.POINT,
                    direction = Vec3.UP,
                    ratePerSec = 0f,
                    burstCount = 3,
                    burstTimesSec = listOf(0f, 1.5f),
                    speedMin = 0f,
                    speedMax = 0f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 0.7f,
                    lifetimeMax = 0.9f,
                    sizeMin = 0.4f,
                    sizeMax = 0.6f,
                    gravityScale = 0f,
                    shape = ParticleShapeKind.RING,
                    blendMode = BlendModeVfx.ADDITIVE,
                    glowIntensity = 1.0f,
                    sizeOverLife = listOf(VfxCurveKey(0f, 0.5f), VfxCurveKey(1f, 14f)),
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFFFFFFF.toInt()),
                        VfxColorStop(0.5f, 0xAAFFCC80.toInt()),
                        VfxColorStop(1f, 0x00FFFFFF),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "meteor",
                name = "Meteor",
                category = VfxCategory.EXPLOSION,
                description = "Blazing atmospheric entry meteor streak",
                emitter = EmitterConfig(
                    type = EmitterType.ANIMATED,
                    direction = Vec3(-1f, 0.6f, 0f).normalized(),
                    radius = 0.25f,
                    ratePerSec = 240f,
                    speedMin = 2.0f,
                    speedMax = 5.0f,
                    keyframes = listOf(
                        EmitterKeyframe(0f, Vec3(-6f, 5f, 0f), Vec3(-1f, 0.6f, 0f)),
                        EmitterKeyframe(3f, Vec3(6f, -2f, 0f), Vec3(-1f, 0.6f, 0f)),
                    ),
                ),
                properties = fireProps(0xFFFFFFFF.toInt(), 0xFFFF9100.toInt(), 0x004E342E, 1400f, 0.9f).copy(
                    trailsEnabled = true,
                    trailLength = 12,
                ),
            ),
        )

        add(
            preset(
                id = "rain",
                name = "Rain",
                category = VfxCategory.WEATHER,
                description = "Steady angled rainfall across the scene",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(0f, 6f, 0f),
                    direction = Vec3(0.12f, -1f, 0f).normalized(),
                    boxHalfExtents = Vec3(6f, 0.2f, 4f),
                    ratePerSec = 360f,
                    speedMin = 9f,
                    speedMax = 13f,
                    spreadAngleDeg = 2f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 0.8f,
                    lifetimeMax = 1.3f,
                    sizeMin = 0.025f,
                    sizeMax = 0.05f,
                    gravityScale = 1.2f,
                    shape = ParticleShapeKind.STREAK,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0x99CFE9FF.toInt()),
                        VfxColorStop(1f, 0x22CFE9FF),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "snow",
                name = "Snow",
                category = VfxCategory.WEATHER,
                description = "Gentle swirling winter snowfall",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(0f, 5.5f, 0f),
                    direction = Vec3.DOWN,
                    boxHalfExtents = Vec3(6f, 0.3f, 5f),
                    ratePerSec = 140f,
                    speedMin = 0.6f,
                    speedMax = 1.3f,
                    spreadAngleDeg = 20f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 4.5f,
                    lifetimeMax = 7.5f,
                    sizeMin = 0.04f,
                    sizeMax = 0.11f,
                    drag = 0.8f,
                    gravityScale = 0.12f,
                    turbulenceStrength = 0.65f,
                    shape = ParticleShapeKind.SOFT_DOT,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFFFFFFF.toInt()),
                        VfxColorStop(0.85f, 0xEEFFFFFF.toInt()),
                        VfxColorStop(1f, 0x00FFFFFF),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "hail",
                name = "Hail",
                category = VfxCategory.WEATHER,
                description = "Hard bouncing ice pellets falling fast",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(0f, 6f, 0f),
                    direction = Vec3(0.08f, -1f, 0f).normalized(),
                    boxHalfExtents = Vec3(5f, 0.2f, 5f),
                    ratePerSec = 200f,
                    speedMin = 8f,
                    speedMax = 12f,
                    spreadAngleDeg = 5f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 1.0f,
                    lifetimeMax = 1.8f,
                    sizeMin = 0.05f,
                    sizeMax = 0.1f,
                    gravityScale = 1.8f,
                    collisionEnabled = true,
                    shape = ParticleShapeKind.DISC,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFE3F2FD.toInt()),
                        VfxColorStop(1f, 0x66BBDEFB),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "blizzard",
                name = "Blizzard",
                category = VfxCategory.WEATHER,
                description = "Fierce horizontal snow gale with whiteout gusts",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(-6f, 3f, 0f),
                    direction = Vec3(1f, -0.25f, 0f).normalized(),
                    boxHalfExtents = Vec3(0.5f, 4f, 5f),
                    ratePerSec = 380f,
                    speedMin = 9f,
                    speedMax = 16f,
                    spreadAngleDeg = 14f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 1.4f,
                    lifetimeMax = 2.6f,
                    sizeMin = 0.04f,
                    sizeMax = 0.14f,
                    drag = 0.25f,
                    gravityScale = 0.15f,
                    turbulenceStrength = 2.0f,
                    shape = ParticleShapeKind.STREAK,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0x00FFFFFF),
                        VfxColorStop(0.2f, 0xDDF0F8FF.toInt()),
                        VfxColorStop(1f, 0x00FFFFFF),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "thunderstorm",
                name = "Thunderstorm",
                category = VfxCategory.WEATHER,
                description = "Storm rain combined with periodic lightning flashes",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(0f, 6f, 0f),
                    direction = Vec3(0.2f, -1f, 0f).normalized(),
                    boxHalfExtents = Vec3(6f, 0.2f, 5f),
                    ratePerSec = 420f,
                    speedMin = 11f,
                    speedMax = 15f,
                    spreadAngleDeg = 4f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 0.7f,
                    lifetimeMax = 1.1f,
                    sizeMin = 0.03f,
                    sizeMax = 0.06f,
                    gravityScale = 1.4f,
                    shape = ParticleShapeKind.STREAK,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xBBB0D4F1.toInt()),
                        VfxColorStop(1f, 0x2290A4AE),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "lightning_arc",
                name = "Lightning Arc",
                category = VfxCategory.WEATHER,
                description = "High-voltage branching electrical bolt discharge",
                emitter = EmitterConfig(
                    type = EmitterType.DIRECTIONAL,
                    origin = Vec3(0f, 4f, 0f),
                    direction = Vec3.DOWN,
                    radius = 0.08f,
                    ratePerSec = 0f,
                    burstCount = 35,
                    burstTimesSec = listOf(0f, 0.8f, 2.2f),
                    speedMin = 10f,
                    speedMax = 20f,
                    spreadAngleDeg = 18f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 0.08f,
                    lifetimeMax = 0.22f,
                    sizeMin = 0.08f,
                    sizeMax = 0.22f,
                    gravityScale = 0f,
                    turbulenceStrength = 4.0f,
                    shape = ParticleShapeKind.BOLT,
                    blendMode = BlendModeVfx.ADDITIVE,
                    glowIntensity = 2.0f,
                    trailsEnabled = true,
                    trailLength = 10,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFFFFFFF.toInt()),
                        VfxColorStop(0.5f, 0xFF80D8FF.toInt()),
                        VfxColorStop(1f, 0x00448AFF),
                    ),
                ),
            ),
        )

        add(
            preset(
                id = "plasma",
                name = "Plasma",
                category = VfxCategory.ENERGY_SCIFI,
                description = "Crackling ionized plasma field",
                emitter = EmitterConfig(
                    type = EmitterType.SPHERE,
                    radius = 1.0f,
                    shellOnly = true,
                    ratePerSec = 140f,
                    speedMin = 0.8f,
                    speedMax = 2.4f,
                ),
                properties = energyProps(0xFFE040FB.toInt(), 0xFF00E5FF.toInt(), ParticleShapeKind.SPARK),
            ),
        )
        add(
            preset(
                id = "energy_beam",
                name = "Energy Beam",
                category = VfxCategory.ENERGY_SCIFI,
                description = "Focused high-intensity sci-fi energy stream",
                emitter = EmitterConfig(
                    type = EmitterType.DIRECTIONAL,
                    origin = Vec3(-3f, 0f, 0f),
                    direction = Vec3.RIGHT,
                    radius = 0.12f,
                    ratePerSec = 260f,
                    speedMin = 12f,
                    speedMax = 16f,
                    spreadAngleDeg = 2f,
                ),
                properties = energyProps(0xFFFFFFFF.toInt(), 0xFF00E5FF.toInt(), ParticleShapeKind.STREAK),
            ),
        )
        add(
            preset(
                id = "energy_orb",
                name = "Energy Orb",
                category = VfxCategory.ENERGY_SCIFI,
                description = "Radiant pulsing energy sphere",
                emitter = EmitterConfig(
                    type = EmitterType.SPHERE,
                    radius = 0.55f,
                    shellOnly = true,
                    ratePerSec = 180f,
                    speedMin = 0.2f,
                    speedMax = 0.8f,
                ),
                properties = energyProps(0xFFFFFFFF.toInt(), 0xFF7C4DFF.toInt(), ParticleShapeKind.SOFT_DOT),
            ),
        )
        add(
            preset(
                id = "magic_dust",
                name = "Magic Dust",
                category = VfxCategory.ENERGY_SCIFI,
                description = "Shimmering golden fairy dust trail",
                emitter = EmitterConfig(
                    type = EmitterType.SPHERE,
                    radius = 0.9f,
                    ratePerSec = 95f,
                    speedMin = 0.2f,
                    speedMax = 0.9f,
                ),
                properties = energyProps(0xFFFFF8E1.toInt(), 0xFFFFD54F.toInt(), ParticleShapeKind.SPARK).copy(
                    lifetimeMin = 1.4f,
                    lifetimeMax = 3.0f,
                    turbulenceStrength = 1.0f,
                ),
            ),
        )
        add(
            preset(
                id = "portal",
                name = "Portal",
                category = VfxCategory.ENERGY_SCIFI,
                description = "Swirling dimensional ring vortex",
                emitter = EmitterConfig(
                    type = EmitterType.CONE,
                    radius = 1.5f,
                    shellOnly = true,
                    coneAngleDeg = 2f,
                    ratePerSec = 200f,
                    speedMin = 0.5f,
                    speedMax = 1.2f,
                ),
                properties = energyProps(0xFF00E5FF.toInt(), 0xFF651FFF.toInt(), ParticleShapeKind.SPARK).copy(
                    spinMinDeg = -220f,
                    spinMaxDeg = 220f,
                    trailsEnabled = true,
                    trailLength = 8,
                ),
            ),
        )
        add(
            preset(
                id = "cosmos",
                name = "Cosmos",
                category = VfxCategory.ENERGY_SCIFI,
                description = "Deep-space starfield and nebula dust",
                emitter = EmitterConfig(
                    type = EmitterType.VOLUME,
                    boxHalfExtents = Vec3(8f, 5f, 8f),
                    ratePerSec = 80f,
                    speedMin = 0.05f,
                    speedMax = 0.2f,
                    spreadAngleDeg = 180f,
                ),
                properties = energyProps(0xFFFFFFFF.toInt(), 0xFF7986CB.toInt(), ParticleShapeKind.SOFT_DOT).copy(
                    lifetimeMin = 5f,
                    lifetimeMax = 10f,
                    sizeMin = 0.04f,
                    sizeMax = 0.16f,
                ),
            ),
        )

        add(
            preset(
                id = "flower_petals",
                name = "Flower Petals",
                category = VfxCategory.NATURE_ORGANIC,
                description = "Soft sakura petals drifting on a breeze",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(0f, 5f, 0f),
                    direction = Vec3(0.25f, -1f, 0f).normalized(),
                    boxHalfExtents = Vec3(5f, 0.4f, 4f),
                    ratePerSec = 32f,
                    speedMin = 0.4f,
                    speedMax = 1.1f,
                    spreadAngleDeg = 30f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 4f,
                    lifetimeMax = 7.5f,
                    sizeMin = 0.09f,
                    sizeMax = 0.18f,
                    spinMinDeg = -90f,
                    spinMaxDeg = 90f,
                    drag = 0.85f,
                    gravityScale = 0.15f,
                    turbulenceStrength = 0.9f,
                    shape = ParticleShapeKind.PETAL,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFFFCDD2.toInt()),
                        VfxColorStop(0.6f, 0xFFF48FB1.toInt()),
                        VfxColorStop(1f, 0x00FCE4EC),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "fireflies",
                name = "Fireflies",
                category = VfxCategory.NATURE_ORGANIC,
                description = "Warm pulsing night fireflies meandering gently",
                emitter = EmitterConfig(
                    type = EmitterType.VOLUME,
                    boxHalfExtents = Vec3(4.5f, 2.5f, 4.5f),
                    ratePerSec = 18f,
                    speedMin = 0.2f,
                    speedMax = 0.6f,
                    spreadAngleDeg = 180f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 4f,
                    lifetimeMax = 8f,
                    sizeMin = 0.05f,
                    sizeMax = 0.11f,
                    drag = 0.6f,
                    gravityScale = 0f,
                    turbulenceStrength = 0.8f,
                    shape = ParticleShapeKind.SOFT_DOT,
                    blendMode = BlendModeVfx.ADDITIVE,
                    glowIntensity = 1.5f,
                    opacityOverLife = listOf(
                        VfxCurveKey(0f, 0f),
                        VfxCurveKey(0.25f, 1f),
                        VfxCurveKey(0.5f, 0.2f),
                        VfxCurveKey(0.75f, 1f),
                        VfxCurveKey(1f, 0f),
                    ),
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFFFF59D.toInt()),
                        VfxColorStop(1f, 0xFFC6FF00.toInt()),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "spores",
                name = "Spores",
                category = VfxCategory.NATURE_ORGANIC,
                description = "Glowing forest spores floating weightlessly",
                emitter = EmitterConfig(
                    type = EmitterType.VOLUME,
                    boxHalfExtents = Vec3(4f, 2f, 4f),
                    ratePerSec = 30f,
                    speedMin = 0.1f,
                    speedMax = 0.35f,
                    spreadAngleDeg = 180f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 5f,
                    lifetimeMax = 9f,
                    sizeMin = 0.04f,
                    sizeMax = 0.1f,
                    drag = 0.9f,
                    gravityScale = -0.04f,
                    turbulenceStrength = 0.5f,
                    shape = ParticleShapeKind.SOFT_DOT,
                    blendMode = BlendModeVfx.ADDITIVE,
                    glowIntensity = 0.8f,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0x00C8E6C9),
                        VfxColorStop(0.4f, 0xCCA5D6A7.toInt()),
                        VfxColorStop(1f, 0x00E8F5E9),
                    ),
                ),
            ),
        )

        add(
            preset(
                id = "molten_metal",
                name = "Molten Metal",
                category = VfxCategory.MATERIAL_SURFACE,
                description = "Heavy incandescent molten metal stream",
                emitter = EmitterConfig(
                    type = EmitterType.DIRECTIONAL,
                    origin = Vec3(0f, 3f, 0f),
                    direction = Vec3.DOWN,
                    radius = 0.1f,
                    ratePerSec = 180f,
                    speedMin = 1.5f,
                    speedMax = 3.0f,
                    spreadAngleDeg = 6f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 1.4f,
                    lifetimeMax = 2.4f,
                    sizeMin = 0.09f,
                    sizeMax = 0.2f,
                    density = 7200f,
                    initialTemperature = 1400f,
                    viscosity = 0.55f,
                    gravityScale = 1.5f,
                    collisionEnabled = true,
                    shape = ParticleShapeKind.DROPLET,
                    blendMode = BlendModeVfx.ADDITIVE,
                    glowIntensity = 1.4f,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFFFF8E1.toInt()),
                        VfxColorStop(0.4f, 0xFFFFAB00.toInt()),
                        VfxColorStop(0.8f, 0xFFFF3D00.toInt()),
                        VfxColorStop(1f, 0x003E2723),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "lava",
                name = "Lava",
                category = VfxCategory.MATERIAL_SURFACE,
                description = "Viscous volcanic lava bubbles and splatters",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    boxHalfExtents = Vec3(2f, 0.2f, 2f),
                    direction = Vec3.UP,
                    ratePerSec = 85f,
                    speedMin = 0.6f,
                    speedMax = 2.2f,
                    spreadAngleDeg = 35f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 1.2f,
                    lifetimeMax = 2.4f,
                    sizeMin = 0.16f,
                    sizeMax = 0.36f,
                    density = 2700f,
                    initialTemperature = 1100f,
                    viscosity = 0.85f,
                    gravityScale = 1.1f,
                    collisionEnabled = true,
                    shape = ParticleShapeKind.DROPLET,
                    glowIntensity = 1.1f,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFFFD600.toInt()),
                        VfxColorStop(0.5f, 0xFFFF6D00.toInt()),
                        VfxColorStop(0.85f, 0xFFBF360C.toInt()),
                        VfxColorStop(1f, 0x00261714),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "paint_splash",
                name = "Paint Splash",
                category = VfxCategory.MATERIAL_SURFACE,
                description = "Thick colorful acrylic paint splatter",
                emitter = EmitterConfig(
                    type = EmitterType.SPHERE,
                    radius = 0.25f,
                    ratePerSec = 0f,
                    burstCount = 160,
                    burstTimesSec = listOf(0f),
                    speedMin = 3f,
                    speedMax = 9f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 1.2f,
                    lifetimeMax = 2.2f,
                    sizeMin = 0.08f,
                    sizeMax = 0.24f,
                    viscosity = 0.6f,
                    drag = 0.25f,
                    gravityScale = 1.3f,
                    collisionEnabled = true,
                    shape = ParticleShapeKind.DROPLET,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xFFFF1744.toInt()),
                        VfxColorStop(0.5f, 0xFFD500F9.toInt()),
                        VfxColorStop(1f, 0xCC00B0FF.toInt()),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "foam",
                name = "Foam",
                category = VfxCategory.MATERIAL_SURFACE,
                description = "Light frothy sea foam clusters",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    boxHalfExtents = Vec3(3f, 0.1f, 1.5f),
                    direction = Vec3.UP,
                    ratePerSec = 90f,
                    speedMin = 0.2f,
                    speedMax = 0.7f,
                    spreadAngleDeg = 40f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 2.0f,
                    lifetimeMax = 4.0f,
                    sizeMin = 0.12f,
                    sizeMax = 0.3f,
                    drag = 0.8f,
                    gravityScale = 0.2f,
                    viscosity = 0.5f,
                    shape = ParticleShapeKind.SMOKE_PUFF,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0xEEFFFFFF.toInt()),
                        VfxColorStop(1f, 0x00E0F7FA),
                    ),
                ),
            ),
        )

        add(
            preset(
                id = "god_rays",
                name = "God Rays",
                category = VfxCategory.ATMOSPHERIC,
                description = "Volumetric diagonal sunbeams through dust",
                emitter = EmitterConfig(
                    type = EmitterType.BOX,
                    origin = Vec3(-3f, 5f, 0f),
                    direction = Vec3(0.45f, -1f, 0f).normalized(),
                    boxHalfExtents = Vec3(3.5f, 0.2f, 1.5f),
                    ratePerSec = 16f,
                    speedMin = 0.4f,
                    speedMax = 0.9f,
                    spreadAngleDeg = 3f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 3.5f,
                    lifetimeMax = 5.5f,
                    sizeMin = 0.8f,
                    sizeMax = 1.8f,
                    gravityScale = 0f,
                    shape = ParticleShapeKind.STREAK,
                    blendMode = BlendModeVfx.ADDITIVE,
                    glowIntensity = 0.5f,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0x00FFF8E1),
                        VfxColorStop(0.4f, 0x33FFF8E1),
                        VfxColorStop(1f, 0x00FFE082),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "lens_dust",
                name = "Lens Dust",
                category = VfxCategory.ATMOSPHERIC,
                description = "Subtle floating dust motes catching light",
                emitter = EmitterConfig(
                    type = EmitterType.VOLUME,
                    boxHalfExtents = Vec3(5f, 3f, 5f),
                    ratePerSec = 24f,
                    speedMin = 0.05f,
                    speedMax = 0.2f,
                    spreadAngleDeg = 180f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 5f,
                    lifetimeMax = 10f,
                    sizeMin = 0.03f,
                    sizeMax = 0.14f,
                    gravityScale = 0f,
                    turbulenceStrength = 0.25f,
                    shape = ParticleShapeKind.BOKEH,
                    blendMode = BlendModeVfx.ADDITIVE,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0x00FFFFFF),
                        VfxColorStop(0.5f, 0x44FFFDE7),
                        VfxColorStop(1f, 0x00FFFFFF),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "bokeh",
                name = "Bokeh",
                category = VfxCategory.ATMOSPHERIC,
                description = "Dreamy out-of-focus cinematic light discs",
                emitter = EmitterConfig(
                    type = EmitterType.VOLUME,
                    boxHalfExtents = Vec3(6f, 4f, 4f),
                    ratePerSec = 14f,
                    speedMin = 0.08f,
                    speedMax = 0.25f,
                    spreadAngleDeg = 180f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 4.5f,
                    lifetimeMax = 8.5f,
                    sizeMin = 0.28f,
                    sizeMax = 0.72f,
                    gravityScale = 0f,
                    turbulenceStrength = 0.18f,
                    shape = ParticleShapeKind.BOKEH,
                    blendMode = BlendModeVfx.ADDITIVE,
                    glowIntensity = 0.6f,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0x00FFE0B2),
                        VfxColorStop(0.5f, 0x55FFE0B2),
                        VfxColorStop(1f, 0x00B3E5FC),
                    ),
                ),
            ),
        )
        add(
            preset(
                id = "haze",
                name = "Haze",
                category = VfxCategory.ATMOSPHERIC,
                description = "Soft volumetric horizon depth haze",
                emitter = EmitterConfig(
                    type = EmitterType.VOLUME,
                    boxHalfExtents = Vec3(7f, 3f, 6f),
                    ratePerSec = 12f,
                    speedMin = 0.04f,
                    speedMax = 0.15f,
                    spreadAngleDeg = 180f,
                ),
                properties = ParticleProperties(
                    lifetimeMin = 6f,
                    lifetimeMax = 10f,
                    sizeMin = 1.4f,
                    sizeMax = 2.8f,
                    gravityScale = 0f,
                    turbulenceStrength = 0.12f,
                    shape = ParticleShapeKind.SMOKE_PUFF,
                    colorOverLife = listOf(
                        VfxColorStop(0f, 0x00B0BEC5),
                        VfxColorStop(0.5f, 0x26CFD8DC),
                        VfxColorStop(1f, 0x0090A4AE),
                    ),
                ),
            ),
        )
    }

    private val byId: Map<String, VfxPreset> = presets.associateBy { it.id }

    fun all(): List<VfxPreset> = presets

    fun byId(id: String): VfxPreset? = byId[id]

    fun byCategory(category: VfxCategory): List<VfxPreset> =
        presets.filter { it.category == category }

    fun categories(): List<VfxCategory> = VfxCategory.entries

    fun search(query: String): List<VfxPreset> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return presets
        return presets.filter {
            it.id.lowercase().contains(q) ||
                it.name.lowercase().contains(q) ||
                it.description.lowercase().contains(q) ||
                it.category.displayName.lowercase().contains(q)
        }
    }

    private fun preset(
        id: String,
        name: String,
        category: VfxCategory,
        description: String,
        emitter: EmitterConfig,
        properties: ParticleProperties,
        subEmitters: List<SubEmitterConfig> = emptyList(),
    ): VfxPreset = VfxPreset(
        id = id,
        name = name,
        category = category,
        description = description,
        config = VfxSimulationConfig(
            id = "preset_$id",
            name = name,
            category = category,
            presetId = id,
            emitter = emitter,
            properties = properties,
            subEmitters = subEmitters,
        ),
    )

    private fun smokeProps(startColor: Int, midColor: Int, endColor: Int, buoyancy: Float): ParticleProperties =
        ParticleProperties(
            lifetimeMin = 2.6f,
            lifetimeMax = 4.6f,
            sizeMin = 0.35f,
            sizeMax = 0.75f,
            drag = 0.55f,
            gravityScale = -0.18f,
            buoyancy = buoyancy,
            turbulenceStrength = 0.7f,
            shape = ParticleShapeKind.SMOKE_PUFF,
            sizeOverLife = listOf(VfxCurveKey(0f, 0.5f), VfxCurveKey(1f, 2.8f)),
            colorOverLife = listOf(
                VfxColorStop(0f, startColor),
                VfxColorStop(0.5f, midColor),
                VfxColorStop(1f, endColor),
            ),
        )

    private fun fireProps(
        coreColor: Int,
        midColor: Int,
        endColor: Int,
        temp: Float,
        buoyancy: Float,
    ): ParticleProperties = ParticleProperties(
        lifetimeMin = 0.5f,
        lifetimeMax = 1.2f,
        sizeMin = 0.16f,
        sizeMax = 0.42f,
        initialTemperature = temp,
        drag = 0.35f,
        gravityScale = -0.4f,
        buoyancy = buoyancy,
        turbulenceStrength = 0.9f,
        shape = ParticleShapeKind.FLAME,
        blendMode = BlendModeVfx.ADDITIVE,
        glowIntensity = 1.2f,
        sizeOverLife = listOf(VfxCurveKey(0f, 0.6f), VfxCurveKey(0.4f, 1.2f), VfxCurveKey(1f, 0.25f)),
        colorOverLife = listOf(
            VfxColorStop(0f, coreColor),
            VfxColorStop(0.45f, midColor),
            VfxColorStop(1f, endColor),
        ),
    )

    private fun debrisProps(colorArgb: Int, minSize: Float, maxSize: Float, gravity: Float): ParticleProperties =
        ParticleProperties(
            lifetimeMin = 1.8f,
            lifetimeMax = 3.2f,
            sizeMin = minSize,
            sizeMax = maxSize,
            spinMinDeg = -360f,
            spinMaxDeg = 360f,
            drag = 0.12f,
            gravityScale = gravity,
            collisionEnabled = true,
            shape = ParticleShapeKind.SHARD,
            colorOverLife = listOf(
                VfxColorStop(0f, colorArgb),
                VfxColorStop(0.8f, colorArgb),
                VfxColorStop(1f, colorArgb and 0x00FFFFFF),
            ),
        )

    private fun energyProps(c0: Int, c1: Int, shape: ParticleShapeKind): ParticleProperties =
        ParticleProperties(
            lifetimeMin = 0.9f,
            lifetimeMax = 2.0f,
            sizeMin = 0.08f,
            sizeMax = 0.22f,
            drag = 0.35f,
            gravityScale = 0f,
            turbulenceStrength = 1.1f,
            shape = shape,
            blendMode = BlendModeVfx.ADDITIVE,
            glowIntensity = 1.4f,
            colorOverLife = listOf(
                VfxColorStop(0f, c0),
                VfxColorStop(0.5f, c1),
                VfxColorStop(1f, c1 and 0x00FFFFFF),
            ),
        )
}
