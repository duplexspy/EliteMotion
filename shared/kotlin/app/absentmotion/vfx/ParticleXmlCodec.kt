package app.absentmotion.vfx

import app.absentmotion.model.XmlNode

object ParticleXmlCodec {
    const val TAG_VFX_SIM = "vfxSim"
    private const val TAG_EMITTER = "emitter"
    private const val TAG_PROPERTIES = "properties"
    private const val TAG_COLOR_STOP = "colorStop"
    private const val TAG_SIZE_KEY = "sizeKey"
    private const val TAG_OPACITY_KEY = "opacityKey"
    private const val TAG_SUB_EMITTER = "subEmitter"
    private const val TAG_KEYFRAME = "keyframe"
    private const val TAG_TRIANGLE = "tri"

    fun encode(config: VfxSimulationConfig): XmlNode {
        val emitterAttrs = linkedMapOf(
            "type" to config.emitter.type.name,
            "origin" to formatVec3(config.emitter.origin),
            "rotation" to formatQuat(config.emitter.rotation),
            "direction" to formatVec3(config.emitter.direction),
            "boxHalfExtents" to formatVec3(config.emitter.boxHalfExtents),
            "radius" to config.emitter.radius.toString(),
            "innerRadius" to config.emitter.innerRadius.toString(),
            "height" to config.emitter.height.toString(),
            "coneAngleDeg" to config.emitter.coneAngleDeg.toString(),
            "shellOnly" to config.emitter.shellOnly.toString(),
            "ratePerSec" to config.emitter.ratePerSec.toString(),
            "burstCount" to config.emitter.burstCount.toString(),
            "burstTimes" to config.emitter.burstTimesSec.joinToString(",") { it.toString() },
            "speedMin" to config.emitter.speedMin.toString(),
            "speedMax" to config.emitter.speedMax.toString(),
            "spreadAngleDeg" to config.emitter.spreadAngleDeg.toString(),
            "velocityInheritance" to config.emitter.velocityInheritance.toString(),
        )
        config.emitter.attachedTransformId?.let { emitterAttrs["attachedTransformId"] = it }

        val emitterChildren = ArrayList<XmlNode>()
        for (kf in config.emitter.keyframes) {
            emitterChildren.add(
                XmlNode(
                    TAG_KEYFRAME,
                    attrs = mapOf(
                        "t" to kf.timeSec.toString(),
                        "origin" to formatVec3(kf.origin),
                        "direction" to formatVec3(kf.direction),
                        "rate" to kf.ratePerSec.toString(),
                        "speed" to kf.speed.toString(),
                    ),
                ),
            )
        }
        for (tri in config.emitter.meshTriangles) {
            emitterChildren.add(
                XmlNode(
                    TAG_TRIANGLE,
                    attrs = mapOf(
                        "a" to formatVec3(tri.a),
                        "b" to formatVec3(tri.b),
                        "c" to formatVec3(tri.c),
                    ),
                ),
            )
        }

        val props = config.properties
        val propAttrs = linkedMapOf(
            "lifetimeMin" to props.lifetimeMin.toString(),
            "lifetimeMax" to props.lifetimeMax.toString(),
            "sizeMin" to props.sizeMin.toString(),
            "sizeMax" to props.sizeMax.toString(),
            "massMin" to props.massMin.toString(),
            "massMax" to props.massMax.toString(),
            "density" to props.density.toString(),
            "initialTemperature" to props.initialTemperature.toString(),
            "spinMinDeg" to props.spinMinDeg.toString(),
            "spinMaxDeg" to props.spinMaxDeg.toString(),
            "drag" to props.drag.toString(),
            "gravityScale" to props.gravityScale.toString(),
            "buoyancy" to props.buoyancy.toString(),
            "turbulenceStrength" to props.turbulenceStrength.toString(),
            "viscosity" to props.viscosity.toString(),
            "collisionEnabled" to props.collisionEnabled.toString(),
            "materialId" to props.materialId.toString(),
            "shape" to props.shape.name,
            "blendMode" to props.blendMode.name,
            "trailsEnabled" to props.trailsEnabled.toString(),
            "trailLength" to props.trailLength.toString(),
            "trailSampleIntervalSec" to props.trailSampleIntervalSec.toString(),
            "glowIntensity" to props.glowIntensity.toString(),
            "depthSort" to props.depthSort.toString(),
        )

        val propChildren = ArrayList<XmlNode>()
        for (stop in props.colorOverLife) {
            propChildren.add(
                XmlNode(TAG_COLOR_STOP, attrs = mapOf("t" to stop.t.toString(), "argb" to stop.argb.toString())),
            )
        }
        for (key in props.sizeOverLife) {
            propChildren.add(
                XmlNode(TAG_SIZE_KEY, attrs = mapOf("t" to key.t.toString(), "v" to key.value.toString())),
            )
        }
        for (key in props.opacityOverLife) {
            propChildren.add(
                XmlNode(TAG_OPACITY_KEY, attrs = mapOf("t" to key.t.toString(), "v" to key.value.toString())),
            )
        }

        val rootChildren = ArrayList<XmlNode>()
        rootChildren.add(XmlNode(TAG_EMITTER, attrs = emitterAttrs, children = emitterChildren))
        rootChildren.add(XmlNode(TAG_PROPERTIES, attrs = propAttrs, children = propChildren))
        for (sub in config.subEmitters) {
            val subAttrs = linkedMapOf(
                "id" to sub.id,
                "trigger" to sub.trigger.name,
                "count" to sub.count.toString(),
                "probability" to sub.probability.toString(),
                "inheritVelocity" to sub.inheritVelocity.toString(),
                "speedScale" to sub.speedScale.toString(),
                "sizeScale" to sub.sizeScale.toString(),
                "lifetimeScale" to sub.lifetimeScale.toString(),
                "spreadAngleDeg" to sub.spreadAngleDeg.toString(),
                "materialId" to sub.materialId.toString(),
            )
            sub.presetId?.let { subAttrs["presetId"] = it }
            sub.colorArgb?.let { subAttrs["colorArgb"] = it.toString() }
            rootChildren.add(XmlNode(TAG_SUB_EMITTER, attrs = subAttrs))
        }

        val rootAttrs = linkedMapOf(
            "id" to config.id,
            "name" to config.name,
            "category" to config.category.name,
            "seed" to config.seed.toString(),
            "quality" to config.quality.name,
            "maxParticles" to config.maxParticles.toString(),
            "startTimeSec" to config.startTimeSec.toString(),
            "endTimeSec" to config.endTimeSec.toString(),
            "fps" to config.fps.toString(),
            "loop" to config.loop.toString(),
        )
        config.presetId?.let { rootAttrs["presetId"] = it }

        return XmlNode(TAG_VFX_SIM, attrs = rootAttrs, children = rootChildren)
    }

    fun decode(node: XmlNode): VfxSimulationConfig {
        val category = parseEnum(node["category"], VfxCategory.entries, VfxCategory.FIRE)
        val quality = parseEnum(node["quality"], VfxQualityProfile.entries, VfxQualityProfile.BALANCED)
        val emitterNode = node.child(TAG_EMITTER)
        val propNode = node.child(TAG_PROPERTIES)

        val emitter = if (emitterNode != null) {
            val keyframes = emitterNode.children.filter { it.name == TAG_KEYFRAME }.map { kf ->
                EmitterKeyframe(
                    timeSec = kf["t"]?.toFloatOrNull() ?: 0f,
                    origin = parseVec3(kf["origin"], Vec3.ZERO),
                    direction = parseVec3(kf["direction"], Vec3.UP),
                    ratePerSec = kf["rate"]?.toFloatOrNull() ?: 0f,
                    speed = kf["speed"]?.toFloatOrNull() ?: 0f,
                )
            }
            val triangles = emitterNode.children.filter { it.name == TAG_TRIANGLE }.map { tri ->
                MeshTriangle(
                    a = parseVec3(tri["a"], Vec3.ZERO),
                    b = parseVec3(tri["b"], Vec3.RIGHT),
                    c = parseVec3(tri["c"], Vec3.UP),
                )
            }
            val burstTimes = emitterNode["burstTimes"]
                ?.split(',')
                ?.mapNotNull { it.trim().toFloatOrNull() }
                ?: emptyList()
            EmitterConfig(
                type = parseEnum(emitterNode["type"], EmitterType.entries, EmitterType.POINT),
                origin = parseVec3(emitterNode["origin"], Vec3.ZERO),
                rotation = parseQuat(emitterNode["rotation"], Quat.IDENTITY),
                direction = parseVec3(emitterNode["direction"], Vec3.UP),
                boxHalfExtents = parseVec3(emitterNode["boxHalfExtents"], Vec3(0.5f, 0.5f, 0.5f)),
                radius = emitterNode["radius"]?.toFloatOrNull() ?: 0.5f,
                innerRadius = emitterNode["innerRadius"]?.toFloatOrNull() ?: 0f,
                height = emitterNode["height"]?.toFloatOrNull() ?: 1f,
                coneAngleDeg = emitterNode["coneAngleDeg"]?.toFloatOrNull() ?: 25f,
                shellOnly = emitterNode["shellOnly"]?.toBooleanStrictOrNull() ?: false,
                ratePerSec = emitterNode["ratePerSec"]?.toFloatOrNull() ?: 60f,
                burstCount = emitterNode["burstCount"]?.toIntOrNull() ?: 0,
                burstTimesSec = burstTimes,
                speedMin = emitterNode["speedMin"]?.toFloatOrNull() ?: 1f,
                speedMax = emitterNode["speedMax"]?.toFloatOrNull() ?: 2f,
                spreadAngleDeg = emitterNode["spreadAngleDeg"]?.toFloatOrNull() ?: 15f,
                velocityInheritance = emitterNode["velocityInheritance"]?.toFloatOrNull() ?: 0f,
                meshTriangles = triangles,
                keyframes = keyframes,
                attachedTransformId = emitterNode["attachedTransformId"],
            )
        } else {
            EmitterConfig()
        }

        val properties = if (propNode != null) {
            val colors = propNode.children.filter { it.name == TAG_COLOR_STOP }.map { s ->
                VfxColorStop(s["t"]?.toFloatOrNull() ?: 0f, s["argb"]?.toIntOrNull() ?: 0xFFFFFFFF.toInt())
            }
            val sizeKeys = propNode.children.filter { it.name == TAG_SIZE_KEY }.map { k ->
                VfxCurveKey(k["t"]?.toFloatOrNull() ?: 0f, k["v"]?.toFloatOrNull() ?: 1f)
            }
            val opacityKeys = propNode.children.filter { it.name == TAG_OPACITY_KEY }.map { k ->
                VfxCurveKey(k["t"]?.toFloatOrNull() ?: 0f, k["v"]?.toFloatOrNull() ?: 1f)
            }
            ParticleProperties(
                lifetimeMin = propNode["lifetimeMin"]?.toFloatOrNull() ?: 1f,
                lifetimeMax = propNode["lifetimeMax"]?.toFloatOrNull() ?: 2.5f,
                sizeMin = propNode["sizeMin"]?.toFloatOrNull() ?: 0.08f,
                sizeMax = propNode["sizeMax"]?.toFloatOrNull() ?: 0.2f,
                massMin = propNode["massMin"]?.toFloatOrNull() ?: 0.8f,
                massMax = propNode["massMax"]?.toFloatOrNull() ?: 1.2f,
                density = propNode["density"]?.toFloatOrNull() ?: 1f,
                initialTemperature = propNode["initialTemperature"]?.toFloatOrNull() ?: 20f,
                spinMinDeg = propNode["spinMinDeg"]?.toFloatOrNull() ?: -45f,
                spinMaxDeg = propNode["spinMaxDeg"]?.toFloatOrNull() ?: 45f,
                drag = propNode["drag"]?.toFloatOrNull() ?: 0.1f,
                gravityScale = propNode["gravityScale"]?.toFloatOrNull() ?: 1f,
                buoyancy = propNode["buoyancy"]?.toFloatOrNull() ?: 0f,
                turbulenceStrength = propNode["turbulenceStrength"]?.toFloatOrNull() ?: 0f,
                viscosity = propNode["viscosity"]?.toFloatOrNull() ?: 0f,
                collisionEnabled = propNode["collisionEnabled"]?.toBooleanStrictOrNull() ?: false,
                materialId = propNode["materialId"]?.toIntOrNull() ?: 0,
                shape = parseEnum(propNode["shape"], ParticleShapeKind.entries, ParticleShapeKind.SOFT_DOT),
                blendMode = parseEnum(propNode["blendMode"], BlendModeVfx.entries, BlendModeVfx.ALPHA),
                colorOverLife = colors.ifEmpty {
                    listOf(VfxColorStop(0f, 0xFFFFFFFF.toInt()), VfxColorStop(1f, 0x00FFFFFF))
                },
                sizeOverLife = sizeKeys.ifEmpty {
                    listOf(VfxCurveKey(0f, 1f), VfxCurveKey(1f, 1f))
                },
                opacityOverLife = opacityKeys.ifEmpty {
                    listOf(VfxCurveKey(0f, 1f), VfxCurveKey(1f, 0f))
                },
                trailsEnabled = propNode["trailsEnabled"]?.toBooleanStrictOrNull() ?: false,
                trailLength = propNode["trailLength"]?.toIntOrNull() ?: 8,
                trailSampleIntervalSec = propNode["trailSampleIntervalSec"]?.toFloatOrNull() ?: 0.03f,
                glowIntensity = propNode["glowIntensity"]?.toFloatOrNull() ?: 0f,
                depthSort = propNode["depthSort"]?.toBooleanStrictOrNull() ?: true,
            )
        } else {
            ParticleProperties()
        }

        val subEmitters = node.children.filter { it.name == TAG_SUB_EMITTER }.map { sub ->
            SubEmitterConfig(
                id = sub["id"] ?: "sub",
                trigger = parseEnum(sub["trigger"], SubEmitterTrigger.entries, SubEmitterTrigger.ON_DEATH),
                presetId = sub["presetId"],
                count = sub["count"]?.toIntOrNull() ?: 3,
                probability = sub["probability"]?.toFloatOrNull() ?: 1f,
                inheritVelocity = sub["inheritVelocity"]?.toFloatOrNull() ?: 0.25f,
                speedScale = sub["speedScale"]?.toFloatOrNull() ?: 0.6f,
                sizeScale = sub["sizeScale"]?.toFloatOrNull() ?: 0.5f,
                lifetimeScale = sub["lifetimeScale"]?.toFloatOrNull() ?: 0.5f,
                spreadAngleDeg = sub["spreadAngleDeg"]?.toFloatOrNull() ?: 60f,
                colorArgb = sub["colorArgb"]?.toIntOrNull(),
                materialId = sub["materialId"]?.toIntOrNull() ?: 0,
            )
        }

        return VfxSimulationConfig(
            id = node["id"] ?: "vfx_sim",
            name = node["name"] ?: "VFX Simulation",
            category = category,
            presetId = node["presetId"],
            seed = node["seed"]?.toLongOrNull() ?: 1337L,
            quality = quality,
            maxParticles = node["maxParticles"]?.toIntOrNull() ?: quality.maxParticles,
            startTimeSec = node["startTimeSec"]?.toFloatOrNull() ?: 0f,
            endTimeSec = node["endTimeSec"]?.toFloatOrNull() ?: 10f,
            fps = node["fps"]?.toFloatOrNull() ?: 30f,
            loop = node["loop"]?.toBooleanStrictOrNull() ?: true,
            emitter = emitter,
            properties = properties,
            subEmitters = subEmitters,
        )
    }

    fun attachToLayer(layerNode: XmlNode, config: VfxSimulationConfig): XmlNode =
        layerNode.withChild(TAG_VFX_SIM, encode(config))

    fun readFromLayer(layerNode: XmlNode): VfxSimulationConfig? =
        layerNode.child(TAG_VFX_SIM)?.let { decode(it) }

    private fun formatVec3(v: Vec3): String = "${v.x},${v.y},${v.z}"

    private fun parseVec3(raw: String?, fallback: Vec3): Vec3 {
        if (raw.isNullOrBlank()) return fallback
        val parts = raw.split(',')
        if (parts.size != 3) return fallback
        val x = parts[0].trim().toFloatOrNull() ?: return fallback
        val y = parts[1].trim().toFloatOrNull() ?: return fallback
        val z = parts[2].trim().toFloatOrNull() ?: return fallback
        return Vec3(x, y, z)
    }

    private fun formatQuat(q: Quat): String = "${q.x},${q.y},${q.z},${q.w}"

    private fun parseQuat(raw: String?, fallback: Quat): Quat {
        if (raw.isNullOrBlank()) return fallback
        val parts = raw.split(',')
        if (parts.size != 4) return fallback
        val x = parts[0].trim().toFloatOrNull() ?: return fallback
        val y = parts[1].trim().toFloatOrNull() ?: return fallback
        val z = parts[2].trim().toFloatOrNull() ?: return fallback
        val w = parts[3].trim().toFloatOrNull() ?: return fallback
        return Quat(x, y, z, w)
    }

    private fun <E : Enum<E>> parseEnum(raw: String?, entries: List<E>, fallback: E): E =
        if (raw == null) fallback else entries.firstOrNull { it.name == raw } ?: fallback
}
