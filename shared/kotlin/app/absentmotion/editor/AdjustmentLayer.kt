package app.absentmotion.editor

import app.absentmotion.model.Layer
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.effects
import app.absentmotion.model.floats
import app.absentmotion.model.formatFloats

const val ADJUSTMENT_LAYER_ATTR = "adjustment"
const val BACKDROP_EFFECT_ID = "absent.backdrop"

enum class AdjustmentPreset(
    val id: String,
    val label: String,
    val description: String,
    val defaultSpill: Boolean = false,
) {
    Blank("blank", "Blank", "Empty adjustment layer ready for custom effects"),
    CinematicGrade("cinematic", "Cinematic Grade", "Balanced contrast, subtle warmth, and soft vignette"),
    GlowBloom("glow", "Glow Bloom", "Soft luminous highlight bloom over the scene"),
    GlitchHit("glitch", "Glitch Hit", "Short digital block displacement and RGB split"),
    ShakeControl("shake", "Shake Control", "Reusable camera-style shake block", defaultSpill = true),
    BlurTransition("blur", "Blur Transition", "Smooth background blur over a cut", defaultSpill = true),
}

data class AdjustmentPropertySpec(
    val name: String,
    val type: String,
    val value: String,
)

data class AdjustmentEffectSpec(
    val id: String,
    val properties: List<AdjustmentPropertySpec> = emptyList(),
)

fun adjustmentEffectNode(spec: AdjustmentEffectSpec): XmlNode = XmlNode(
    "effect",
    linkedMapOf("id" to spec.id, "hidden" to "false"),
    spec.properties.map { prop ->
        XmlNode("property", linkedMapOf("name" to prop.name, "type" to prop.type, "value" to prop.value))
    },
)

fun presetEffects(preset: AdjustmentPreset, spill: Boolean = preset.defaultSpill): List<AdjustmentEffectSpec> {
    val backdrop = AdjustmentEffectSpec(
        id = BACKDROP_EFFECT_ID,
        properties = listOf(
            AdjustmentPropertySpec("mix", "float", formatFloats(floatArrayOf(0f))),
            AdjustmentPropertySpec("mask", "bool", "true"),
            AdjustmentPropertySpec("spill", "bool", spill.toString()),
        ),
    )
    val extras = when (preset) {
        AdjustmentPreset.Blank -> emptyList()
        AdjustmentPreset.CinematicGrade -> listOf(
            AdjustmentEffectSpec(
                id = "absent.coloradjust",
                properties = listOf(
                    AdjustmentPropertySpec("brightness", "float", formatFloats(floatArrayOf(-0.03f))),
                    AdjustmentPropertySpec("contrast", "float", formatFloats(floatArrayOf(0.18f))),
                    AdjustmentPropertySpec("saturation", "float", formatFloats(floatArrayOf(0.9f))),
                    AdjustmentPropertySpec("vibrance", "float", formatFloats(floatArrayOf(0.15f))),
                ),
            ),
            AdjustmentEffectSpec(
                id = "absent.vignette",
                properties = listOf(
                    AdjustmentPropertySpec("extent", "float", formatFloats(floatArrayOf(0.95f))),
                    AdjustmentPropertySpec("rounding", "float", formatFloats(floatArrayOf(1.5f))),
                    AdjustmentPropertySpec("feather", "float", formatFloats(floatArrayOf(0.55f))),
                    AdjustmentPropertySpec("strength", "float", formatFloats(floatArrayOf(0.45f))),
                ),
            ),
        )
        AdjustmentPreset.GlowBloom -> listOf(
            AdjustmentEffectSpec(
                id = "absent.softglow",
                properties = listOf(
                    AdjustmentPropertySpec("diffusion", "float", formatFloats(floatArrayOf(0.18f))),
                    AdjustmentPropertySpec("brightness", "float", formatFloats(floatArrayOf(1.1f))),
                    AdjustmentPropertySpec("contrast", "float", formatFloats(floatArrayOf(0.25f))),
                    AdjustmentPropertySpec("highlights", "float", formatFloats(floatArrayOf(0.55f))),
                    AdjustmentPropertySpec("blend", "float", formatFloats(floatArrayOf(0.35f))),
                    AdjustmentPropertySpec("opacity", "float", formatFloats(floatArrayOf(0.85f))),
                ),
            ),
        )
        AdjustmentPreset.GlitchHit -> listOf(
            AdjustmentEffectSpec(
                id = "absent.glitch",
                properties = listOf(
                    AdjustmentPropertySpec("intensity", "float", formatFloats(floatArrayOf(0.55f))),
                    AdjustmentPropertySpec("blockHeight", "float", formatFloats(floatArrayOf(18f))),
                    AdjustmentPropertySpec("seed", "float", formatFloats(floatArrayOf(7f))),
                ),
            ),
        )
        AdjustmentPreset.ShakeControl -> listOf(
            AdjustmentEffectSpec(
                id = "absent.autoshake",
                properties = listOf(
                    AdjustmentPropertySpec("magnitude", "float", formatFloats(floatArrayOf(35f))),
                    AdjustmentPropertySpec("frequency", "float", formatFloats(floatArrayOf(3.5f))),
                    AdjustmentPropertySpec("angle", "float", formatFloats(floatArrayOf(45f))),
                    AdjustmentPropertySpec("slack", "float", formatFloats(floatArrayOf(0.25f))),
                ),
            ),
        )
        AdjustmentPreset.BlurTransition -> listOf(
            AdjustmentEffectSpec(
                id = "absent.blur",
                properties = listOf(
                    AdjustmentPropertySpec("strength", "float", formatFloats(floatArrayOf(24f))),
                    AdjustmentPropertySpec("shape", "float", formatFloats(floatArrayOf(0f))),
                ),
            ),
        )
    }
    return listOf(backdrop) + extras
}

fun createAdjustmentLayer(
    width: Int,
    height: Int,
    startMs: Int,
    endMs: Int,
    preset: AdjustmentPreset = AdjustmentPreset.Blank,
    id: Long = Layer.newId(),
    label: String? = null,
    spill: Boolean = preset.defaultSpill,
): Layer {
    val safeWidth = width.coerceAtLeast(1)
    val safeHeight = height.coerceAtLeast(1)
    val safeStart = startMs.coerceAtLeast(0)
    val safeEnd = maxOf(safeStart, endMs)
    val halfW = safeWidth / 2f
    val halfH = safeHeight / 2f
    val resolvedLabel = label?.takeIf { it.isNotBlank() }
        ?: if (preset == AdjustmentPreset.Blank) "Adjustment Layer" else "Adjustment: ${preset.label}"
    val attrs = linkedMapOf(
        "id" to "$id",
        "label" to resolvedLabel,
        "startTime" to "$safeStart",
        "endTime" to "$safeEnd",
        "fillType" to "color",
        "mediaFillMode" to "fill",
        "s" to ".rect",
        ADJUSTMENT_LAYER_ATTR to "true",
    )
    val children = buildList {
        add(
            XmlNode(
                "transform",
                children = listOf(
                    XmlNode("location", mapOf("value" to formatFloats(floatArrayOf(halfW, halfH, 0f)))),
                ),
            ),
        )
        add(
            XmlNode(
                "property",
                linkedMapOf("name" to "size", "type" to "vec2", "value" to formatFloats(floatArrayOf(halfW, halfH))),
            ),
        )
        add(XmlNode("fillColor", mapOf("value" to "#ffffffff")))
        presetEffects(preset, spill).forEach { add(adjustmentEffectNode(it)) }
    }
    return Layer(XmlNode("shape", attrs, children))
}

fun isAdjustmentLayer(layer: Layer): Boolean {
    if (layer.node[ADJUSTMENT_LAYER_ATTR] == "true") return true
    return layer.effects.any { it["id"] == BACKDROP_EFFECT_ID && it["hidden"] != "true" }
}

fun adjustmentBounds(layer: Layer): Pair<Float, Float>? {
    if (layer.shape != ".rect") return null
    val sizeNode = layer.node.children.firstOrNull { it.name == "property" && it["name"] == "size" } ?: return null
    val half = floats(sizeNode["value"], FloatArray(0))
    if (half.size < 2) return null
    return (half[0] * 2f) to (half[1] * 2f)
}

fun Scene.withAdjustmentLayer(
    preset: AdjustmentPreset = AdjustmentPreset.Blank,
    startMs: Int = 0,
    endMs: Int = totalTime.coerceAtLeast(1000),
    label: String? = null,
    id: Long = Layer.newId(),
    spill: Boolean = preset.defaultSpill,
): Scene = add(createAdjustmentLayer(width, height, startMs, endMs, preset, id, label, spill))

fun EditorState.addAdjustmentLayer(
    preset: AdjustmentPreset = AdjustmentPreset.Blank,
    startMs: Int = scene.frameStart(frame),
    endMs: Int = scene.endTimeFor(frame, settings.defaultLayerDuration * 1000),
    label: String? = null,
    spill: Boolean = preset.defaultSpill,
) {
    val id = Layer.newId()
    val layer = createAdjustmentLayer(
        width = scene.width,
        height = scene.height,
        startMs = startMs,
        endMs = endMs,
        preset = preset,
        id = id,
        label = label,
        spill = spill,
    )
    edit { it.add(layer) }
    selectedId = id
    panel = EditorPanel.Effects
}
