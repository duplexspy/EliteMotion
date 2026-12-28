package app.absentmotion.editor

import app.absentmotion.model.Scene
import app.absentmotion.model.effectProperty
import app.absentmotion.model.effects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AdjustmentLayerTest {
    @Test
    fun createsFullCanvasBackdropLayerMatchingSceneBoundsAndRange() {
        val layer = createAdjustmentLayer(
            width = 1080,
            height = 1920,
            startMs = 500,
            endMs = 2400,
            preset = AdjustmentPreset.Blank,
            id = 42L,
        )
        assertEquals(42L, layer.id)
        assertEquals("shape", layer.kind)
        assertEquals(".rect", layer.shape)
        assertEquals(500, layer.startTime)
        assertEquals(2400, layer.endTime)
        assertEquals("color", layer.fillType)
        assertEquals("true", layer.node[ADJUSTMENT_LAYER_ATTR])
        assertTrue(isAdjustmentLayer(layer))

        val loc = layer.location
        assertEquals(540f, loc[0], 1e-3f)
        assertEquals(960f, loc[1], 1e-3f)

        val bounds = adjustmentBounds(layer)
        assertNotNull(bounds)
        assertEquals(1080f, bounds!!.first, 1e-3f)
        assertEquals(1920f, bounds.second, 1e-3f)

        assertEquals(1, layer.effects.size)
        val backdrop = layer.effects.first()
        assertEquals(BACKDROP_EFFECT_ID, backdrop["id"])
        assertEquals("false", backdrop["hidden"])
        assertEquals(0f, backdrop.effectProperty("mix")!!["value"]!!.toFloat(), 1e-5f)
        assertEquals("true", backdrop.effectProperty("mask")!!["value"])
        assertEquals("false", backdrop.effectProperty("spill")!!["value"])
    }

    @Test
    fun presetsIncludeBackdropFirstAndExpectedEffects() {
        val expectedIds = mapOf(
            AdjustmentPreset.Blank to listOf("absent.backdrop"),
            AdjustmentPreset.CinematicGrade to listOf("absent.backdrop", "absent.coloradjust", "absent.vignette"),
            AdjustmentPreset.GlowBloom to listOf("absent.backdrop", "absent.softglow"),
            AdjustmentPreset.GlitchHit to listOf("absent.backdrop", "absent.glitch"),
            AdjustmentPreset.ShakeControl to listOf("absent.backdrop", "absent.autoshake"),
            AdjustmentPreset.BlurTransition to listOf("absent.backdrop", "absent.blur"),
        )
        for ((preset, ids) in expectedIds) {
            val layer = createAdjustmentLayer(1920, 1080, 0, 1000, preset = preset)
            assertEquals(preset.name, ids, layer.effects.map { it["id"] })
            assertTrue(isAdjustmentLayer(layer))
        }
        val shake = createAdjustmentLayer(1920, 1080, 0, 1000, preset = AdjustmentPreset.ShakeControl)
        assertEquals("true", shake.effects.first().effectProperty("spill")!!["value"])
        val blur = createAdjustmentLayer(1920, 1080, 0, 1000, preset = AdjustmentPreset.BlurTransition)
        assertEquals("true", blur.effects.first().effectProperty("spill")!!["value"])
    }

    @Test
    fun xmlRoundTripPreservesAdjustmentLayerAndEffects() {
        val scene = Scene.create("Test", 1280, 720, 30, 0xFF000000.toInt())
            .withAdjustmentLayer(
                preset = AdjustmentPreset.CinematicGrade,
                startMs = 250,
                endMs = 1750,
                label = "Grade Cut",
                id = 777L,
            )
        val xml = scene.toXml()
        val reloaded = Scene.parse(xml)
        val layer = reloaded.layer(777L)
        assertNotNull(layer)
        assertEquals("Grade Cut", layer!!.label)
        assertEquals(250, layer.startTime)
        assertEquals(1750, layer.endTime)
        assertEquals(1750, reloaded.totalTime)
        assertTrue(isAdjustmentLayer(layer))
        assertEquals(1280f to 720f, adjustmentBounds(layer))
        assertEquals(
            listOf("absent.backdrop", "absent.coloradjust", "absent.vignette"),
            layer.effects.map { it["id"] },
        )
    }

    @Test
    fun clampsDegenerateDimensionsAndRange() {
        val layer = createAdjustmentLayer(0, -100, -50, -200, preset = AdjustmentPreset.Blank)
        assertEquals(0, layer.startTime)
        assertEquals(0, layer.endTime)
        val bounds = adjustmentBounds(layer)!!
        assertEquals(1f, bounds.first, 1e-3f)
        assertEquals(1f, bounds.second, 1e-3f)
    }

    @Test
    fun plainShapeIsNotDetectedAsAdjustmentLayer() {
        val plainNode = app.absentmotion.model.XmlNode(
            "shape",
            linkedMapOf(
                "id" to "99",
                "label" to "Plain Rect",
                "startTime" to "0",
                "endTime" to "1000",
                "fillType" to "color",
                "s" to ".rect",
            ),
            listOf(
                app.absentmotion.model.XmlNode("property", linkedMapOf("name" to "size", "type" to "vec2", "value" to "50,50")),
            ),
        )
        val plainLayer = app.absentmotion.model.Layer(plainNode)
        assertFalse(isAdjustmentLayer(plainLayer))
    }
}
