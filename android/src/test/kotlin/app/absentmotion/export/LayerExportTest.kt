package app.absentmotion.export

import app.absentmotion.model.MediaDeclaration
import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.effects
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LayerExportTest {
    private fun sampleScene(): Scene {
        val m1 = MediaDeclaration(XmlNode("media", mapOf("uri" to "content://media/1", "filename" to "hero.png", "type" to "image/png")))
        val m2 = MediaDeclaration(XmlNode("media", mapOf("uri" to "content://media/2", "filename" to "bg.mp4", "type" to "video/mp4")))
        val sibling = XmlNode(
            "shape",
            mapOf("id" to "10", "label" to "Background", "startTime" to "0", "endTime" to "3000", "fillType" to "media", "fillVideo" to "content://media/2"),
        )
        val target = XmlNode(
            "shape",
            mapOf(
                "id" to "20",
                "label" to "Hero Card!",
                "startTime" to "500",
                "endTime" to "2500",
                "fillType" to "media",
                "fillImage" to "content://media/1",
                "hidden" to "true",
                "clippingMask" to "true",
                "blending" to "multiply",
            ),
            listOf(
                XmlNode(
                    "transform",
                    emptyMap(),
                    listOf(
                        XmlNode("location", mapOf("value" to "540.0,960.0,0.0")),
                        XmlNode("scale", mapOf("value" to "1.5,2.0")),
                        XmlNode("rotation", mapOf("value" to "-90.0")),
                    ),
                ),
                XmlNode(
                    "property",
                    mapOf("name" to "size", "type" to "vec2", "value" to "100.0,50.0"),
                ),
                XmlNode("effect", mapOf("id" to "absent.glow")),
            ),
        )
        val nested = XmlNode(
            "embedScene",
            mapOf("id" to "30", "label" to "Group"),
            listOf(
                XmlNode(
                    "scene",
                    emptyMap(),
                    listOf(XmlNode("text", mapOf("id" to "40", "label" to "Inner Title", "startTime" to "0", "endTime" to "1000"))),
                ),
            ),
        )
        val base = Scene.create("My Cool Edit", 1080, 1920, 30, 0xFF112233.toInt())
        return Scene(base.node.with("totalTime", "3000").copy(children = listOf(m1.node, m2.node, sibling, target, nested)))
    }

    @Test fun isolatesSingleLayerPreservingEffectsTransformAndTransparentBackground() {
        val scene = sampleScene()
        val isolated = LayerExport.isolatedLayerScene(scene, 20L, transparent = true)
        assertNotNull(isolated)
        isolated!!
        assertEquals(0, isolated.bgColor)
        assertEquals(1, isolated.layers.size)
        val layer = isolated.layers[0]
        assertEquals(20L, layer.id)
        assertEquals(1, layer.effects.size)
        assertEquals("absent.glow", layer.effects[0]["id"])
        assertEquals(540f, layer.location[0], 0.01f)
        assertEquals(960f, layer.location[1], 0.01f)
        assertNull(layer.node["hidden"])
        assertNull(layer.node["clippingMask"])
        assertNull(layer.node["blending"])
        assertEquals(1, isolated.media.size)
        assertEquals("content://media/1", isolated.media[0].uri)
    }

    @Test fun respectsOpaqueBackgroundAndStripFlags() {
        val scene = sampleScene()
        val isolated = LayerExport.isolatedLayerScene(
            scene,
            20L,
            transparent = false,
            preserveEffects = false,
            preserveTransform = false,
        )!!
        assertEquals(0xFF112233.toInt(), isolated.bgColor)
        assertTrue(isolated.layers[0].effects.isEmpty())
        assertNull(isolated.layers[0].node.child("transform"))
    }

    @Test fun findsAndIsolatesNestedLayerInsideEmbedScene() {
        val scene = sampleScene()
        val isolated = LayerExport.isolatedLayerScene(scene, 40L)
        assertNotNull(isolated)
        assertEquals(1, isolated!!.layers.size)
        assertEquals(40L, isolated.layers[0].id)
        assertTrue(isolated.media.isEmpty())
    }

    @Test fun estimatesRotatedAndScaledLayerBoundsAccurately() {
        val scene = sampleScene()
        val layer = LayerExport.findLayer(scene, 20L)!!
        val bounds = LayerExport.estimateLayerBounds(scene, layer, 1000)
        assertEquals(440f, bounds.left, 0.5f)
        assertEquals(640f, bounds.right, 0.5f)
        assertEquals(810f, bounds.top, 0.5f)
        assertEquals(1110f, bounds.bottom, 0.5f)

        val clipped = LayerBounds(-50f, -20f, 500f, 2000f).clampedTo(1080, 1920)
        assertEquals(0f, clipped.left, 0.01f)
        assertEquals(0f, clipped.top, 0.01f)
        assertEquals(500f, clipped.right, 0.01f)
        assertEquals(1920f, clipped.bottom, 0.01f)
    }

    @Test fun generatesDeterministicFileNamesAndPlansFreezeAndCroppedVideo() {
        assertEquals(
            "My_Cool_Edit_Hero_Card_f42.png",
            LayerExport.layerFileName("My Cool Edit", "Hero Card!", 42),
        )
        assertEquals(
            "project_layer_f00007.png",
            LayerExport.layerFileName("///", "   ", 7, padDigits = 5),
        )
        assertEquals(
            "My_Cool_Edit_frame_f90.png",
            LayerExport.freezeFrameFileName("My Cool Edit", 90),
        )

        val scene = sampleScene()
        val freeze = LayerExport.planFreezeFrame(scene, 99999, transparent = true)
        assertEquals(3000, freeze.timeMs)
        assertEquals(0, freeze.scene.bgColor)
        assertTrue(freeze.fileName.endsWith(".png"))

        val videoPlan = LayerExport.planLayerExport(
            scene = scene,
            layerId = 20L,
            timeMs = 1000,
            mode = LayerExportMode.SingleLayerVideo,
            transparent = true,
            cropToBounds = true,
        )!!
        assertEquals(0, videoPlan.width % 2)
        assertEquals(0, videoPlan.height % 2)
        assertTrue(videoPlan.fileName.endsWith(".webm"))
        assertEquals(500, videoPlan.startTimeMs)
        assertEquals(2500, videoPlan.endTimeMs)
        assertNotNull(videoPlan.cropBounds)
        assertEquals(200, videoPlan.width)
        assertEquals(300, videoPlan.height)
    }
}
