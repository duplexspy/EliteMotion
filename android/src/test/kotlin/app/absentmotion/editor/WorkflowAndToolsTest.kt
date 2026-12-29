package app.absentmotion.editor

import app.absentmotion.model.Layer
import app.absentmotion.model.XmlNode
import app.absentmotion.tools.StandaloneToolsCatalog
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkflowAndToolsTest {
    @Test
    fun slipEditKeepsTimelineBoundsConstant() {
        val layer = Layer(XmlNode("shape", mapOf("id" to "1", "startTime" to "500", "endTime" to "1500", "inTime" to "200", "outTime" to "1200")))
        val slipped = WorkflowHelpers.slipLayer(layer, deltaMs = 300, mediaDurationMs = 5000)
        assertEquals(500, slipped.startTime)
        assertEquals(1500, slipped.endTime)
        assertEquals("500", slipped.node["inTime"])
        assertEquals("1500", slipped.node["outTime"])
    }

    @Test
    fun staggerAndBatchRenameWork() {
        val layers = (1..3).map { i ->
            Layer(XmlNode("shape", mapOf("id" to "$i", "startTime" to "0", "endTime" to "1000")))
        }
        val staggered = WorkflowHelpers.staggerLayers(layers, stepMs = 200, order = StaggerOrder.FORWARD)
        assertEquals(listOf(0, 200, 400), staggered.map { it.startTime })

        val renamed = WorkflowHelpers.batchRename(layers, prefix = "Shot", startIndex = 1, padWidth = 2)
        assertEquals(listOf("Shot_01", "Shot_02", "Shot_03"), renamed.map { it.node["label"] })
    }

    @Test
    fun easeClipboardAndQuickDockEnforceLimits() {
        EaseClipboard.copy("cubicBezier(0.25, 0.1, 0.25, 1.0)")
        assertEquals("cubicBezier(0.25, 0.1, 0.25, 1.0)", EaseClipboard.paste())
        val dock = QuickActionDock(maxItems = 2)
        assertTrue(dock.pin(QuickDockItem("1", "Glow", "fx.glow")))
        assertTrue(dock.pin(QuickDockItem("2", "Split", "edit.split")))
        assertFalse(dock.pin(QuickDockItem("3", "Roto", "tool.roto")))
    }

    @Test
    fun standaloneToolsCatalogHasTenToolsAndHelpers() {
        assertEquals(10, StandaloneToolsCatalog.all.size)
        val pad = StandaloneToolsCatalog.computeBlurPadGeometry(1920, 1080, 1080, 1920)
        assertEquals(1080, pad.contentWidth)
        assertTrue(pad.contentY > 0)

        val gain = StandaloneToolsCatalog.loudnessGainLinear(measuredLufs = -20.0, targetLufs = -14.0)
        assertTrue(abs(gain - 1.995) < 0.02)

        val palette = StandaloneToolsCatalog.extractDominantHexPalette(intArrayOf(0xFFFF0000.toInt(), 0xFFFF0000.toInt(), 0xFF0000FF.toInt()), 2)
        assertEquals(2, palette.size)
        assertTrue(StandaloneToolsCatalog.exportGplPalette("Elite", palette).contains("GIMP Palette"))
        assertTrue(StandaloneToolsCatalog.generateIdentityCubeLut("Identity", 4).contains("LUT_3D_SIZE 4"))
    }
}
