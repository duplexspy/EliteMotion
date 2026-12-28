package app.absentmotion.editor

import app.absentmotion.model.Easing
import app.absentmotion.model.KeyScope
import app.absentmotion.model.Keyframe
import app.absentmotion.model.Layer
import app.absentmotion.model.PropRef
import app.absentmotion.model.XmlNode
import app.absentmotion.model.keyframes
import app.absentmotion.model.reversed
import app.absentmotion.model.withKeyframes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyframeSelectionTest {
    private fun multiPropLayer(): Layer {
        val opacity = XmlNode("opacity").withKeyframes(
            listOf(
                Keyframe(0f, "0"),
                Keyframe(0.3f, "0.5", e = "cubicBezier 0.42 0 1 1"),
                Keyframe(0.8f, "1", e = "cubicBezier 0 0 0.58 1"),
            ),
        )
        val rotation = XmlNode("rotation").withKeyframes(
            listOf(
                Keyframe(0.2f, "0"),
                Keyframe(0.6f, "90", e = "bounce 0.3 0.8"),
            ),
        )
        val effectProp = XmlNode("property", linkedMapOf("name" to "strength")).withKeyframes(
            listOf(
                Keyframe(0.1f, "10"),
                Keyframe(0.9f, "50"),
            ),
        )
        val effect = XmlNode("effect", linkedMapOf("id" to "absent.blur"), listOf(effectProp))
        val speedMap = XmlNode("speedMap").withKeyframes(listOf(Keyframe(0.5f, "1")))
        return Layer(
            XmlNode(
                "shape",
                linkedMapOf("id" to "1", "startTime" to "0", "endTime" to "2000"),
                listOf(
                    XmlNode("transform", children = listOf(opacity, rotation)),
                    effect,
                    speedMap,
                ),
            ),
        )
    }

    @Test fun selectAllAndScopeCollectCorrectKeyframesAndSkipSpeedMap() {
        val layer = multiPropLayer()
        val all = layer.selectAllKeyframes()
        assertEquals(7, all.size)

        val opacityOnly = layer.selectAllKeyframes(KeyScope(ref = PropRef.Opacity))
        assertEquals(3, opacityOnly.size)

        val effectOnly = layer.selectAllKeyframes(KeyScope(effectIndex = 0))
        assertEquals(2, effectOnly.size)
    }

    @Test fun selectInRangeAndSelectionSetMutationsWork() {
        val layer = multiPropLayer()
        val range = layer.selectKeyframesInRange(0.2f, 0.6f)
        assertEquals(3, range.size)
        val reversedRange = layer.selectKeyframesInRange(0.6f, 0.2f)
        assertEquals(range, reversedRange)

        val first = range.items.first()
        assertFalse(range.toggle(first).contains(first.path, first.t))
        assertTrue(range.clear().isEmpty)
    }

    @Test fun shiftSelectedClampsAndHandlesCollisionLastWriteWins() {
        val layer = Layer(
            XmlNode(
                "shape",
                linkedMapOf("id" to "1"),
                listOf(
                    XmlNode(
                        "transform",
                        children = listOf(
                            XmlNode("opacity").withKeyframes(
                                listOf(Keyframe(0.1f, "0.1"), Keyframe(0.5f, "0.5"), Keyframe(0.9f, "0.9")),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val sel = layer.selectKeyframesInRange(0f, 0.2f, KeyScope(PropRef.Opacity))
        val (shifted, newSel) = layer.shiftSelectedKeyframes(sel, 0.4f)
        val keys = shifted.keyframes(PropRef.Opacity)
        assertEquals(2, keys.size)
        assertEquals(0.5f, keys[0].t, 1e-4f)
        assertEquals("0.1", keys[0].v)
        assertEquals(1, newSel.size)

        val (clamped, _) = shifted.shiftSelectedKeyframes(shifted.selectAllKeyframes(), 0.8f)
        assertEquals(listOf(1f), clamped.keyframes(PropRef.Opacity).map { it.t })
    }

    @Test fun scaleSelectedPreservesAnchorAndClampsAndIgnoresInvalidFactors() {
        val layer = Layer(
            XmlNode(
                "shape",
                linkedMapOf("id" to "1"),
                listOf(
                    XmlNode(
                        "transform",
                        children = listOf(
                            XmlNode("opacity").withKeyframes(
                                listOf(Keyframe(0.2f, "0"), Keyframe(0.4f, "0.5"), Keyframe(0.6f, "1")),
                            ),
                        ),
                    ),
                ),
            ),
        )
        val sel = layer.selectAllKeyframes(KeyScope(PropRef.Opacity))
        val (stretched, _) = layer.scaleSelectedKeyframes(sel, 2f, anchorT = 0.2f)
        assertEquals(listOf(0.2f, 0.6f, 1.0f), stretched.keyframes(PropRef.Opacity).map { it.t })

        val (clamped, _) = layer.scaleSelectedKeyframes(sel, 5f, anchorT = 0.2f)
        assertTrue(clamped.keyframes(PropRef.Opacity).all { it.t in 0f..1f })

        val (unchanged, sameSel) = layer.scaleSelectedKeyframes(sel, 0f)
        assertEquals(layer.keyframes(PropRef.Opacity), unchanged.keyframes(PropRef.Opacity))
        assertEquals(sel, sameSel)
    }

    @Test fun reverseSelectedMirrorsTimestampsAndEasingCurvesSymmetrically() {
        val layer = multiPropLayer()
        val opacitySel = layer.selectAllKeyframes(KeyScope(PropRef.Opacity))
        val reversed = layer.reverseSelectedKeyframes(opacitySel)
        val keys = reversed.keyframes(PropRef.Opacity)
        assertEquals(3, keys.size)
        assertEquals(0f, keys[0].t, 1e-4f)
        assertEquals("1", keys[0].v)
        assertNull(keys[0].e)

        assertEquals(0.5f, keys[1].t, 1e-4f)
        assertEquals("0.5", keys[1].v)
        val expectedMid = Easing.parse("cubicBezier 0 0 0.58 1").reversed()!!.toString()
        assertEquals(expectedMid, keys[1].e)

        assertEquals(0.8f, keys[2].t, 1e-4f)
        assertEquals("0", keys[2].v)
        val expectedEnd = Easing.parse("cubicBezier 0.42 0 1 1").reversed()!!.toString()
        assertEquals(expectedEnd, keys[2].e)

        val rotSel = layer.selectAllKeyframes(KeyScope(PropRef.Rotation))
        val revRot = layer.reverseSelectedKeyframes(rotSel).keyframes(PropRef.Rotation)
        assertEquals("90", revRot[0].v)
        assertEquals("0", revRot[1].v)
        assertTrue(revRot[1].e!!.startsWith("reverse "))
    }

    @Test fun deleteAndCopyPasteHandleFullRemovalAndCollisions() {
        val layer = multiPropLayer()
        val rotSel = layer.selectAllKeyframes(KeyScope(PropRef.Rotation))
        val afterDelete = layer.deleteSelectedKeyframes(rotSel)
        assertTrue(afterDelete.keyframes(PropRef.Rotation).isEmpty())
        assertEquals("0", afterDelete.element(PropRef.Rotation)?.get("value"))

        val opSel = layer.selectKeyframesInRange(0f, 0.3f, KeyScope(PropRef.Opacity))
        val copied = layer.copySelectedKeyframes(opSel)
        assertEquals(2, copied.size)
        val pasted = layer.pasteBatchKeyframes(copied, atT = 0.5f)
        val keys = pasted.keyframes(PropRef.Opacity)
        assertEquals("0", keys.first { kotlin.math.abs(it.t - 0.5f) < 1e-4f }.v)
        assertEquals("0.5", keys.first { kotlin.math.abs(it.t - 0.8f) < 1e-4f }.v)
    }
}
