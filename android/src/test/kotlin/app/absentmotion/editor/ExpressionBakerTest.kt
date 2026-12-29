package app.absentmotion.editor

import app.absentmotion.model.EXPRESSION_ATTR
import app.absentmotion.model.EXPRESSION_ENABLED_ATTR
import app.absentmotion.model.XmlNode
import app.absentmotion.model.keyframes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class ExpressionBakerTest {
    @Test
    fun noExpressionsReturnsSameInstance() {
        val scene = XmlNode(
            "scene",
            mapOf("fps" to "30"),
            listOf(XmlNode("shape", mapOf("id" to "1", "startTime" to "0", "endTime" to "1000"), listOf(XmlNode("rotation", mapOf("value" to "0"))))),
        )
        assertFalse(ExpressionBaker.hasExpressions(scene))
        assertSame(scene, ExpressionBaker.bakeScene(scene))
    }

    @Test
    fun bakesScalarRotationExpressionWithoutMutatingSource() {
        val rot = XmlNode("rotation", mapOf("value" to "0", EXPRESSION_ATTR to "time * 90"))
        val layer = XmlNode("shape", mapOf("id" to "1", "startTime" to "0", "endTime" to "2000"), listOf(rot))
        val scene = XmlNode("scene", mapOf("fps" to "30"), listOf(layer))
        val baked = ExpressionBaker.bakeScene(scene)
        val bakedRot = baked.children[0].children[0]
        assertNull(bakedRot[EXPRESSION_ATTR])
        val keys = bakedRot.keyframes
        assertTrue(keys.size >= 8)
        assertEquals(0.0, keys.first().v.toDouble(), 0.01)
        assertEquals(180.0, keys.last().v.toDouble(), 0.1)
        assertEquals("time * 90", rot[EXPRESSION_ATTR])
    }

    @Test
    fun bakesVectorLocationWiggleIndependently() {
        val loc = XmlNode("location", mapOf("value" to "100,200", EXPRESSION_ATTR to "wiggle(2, 20)"))
        val layer = XmlNode("shape", mapOf("id" to "1", "startTime" to "0", "endTime" to "1000"), listOf(loc))
        val scene = XmlNode("scene", mapOf("fps" to "30"), listOf(layer))
        val baked = ExpressionBaker.bakeScene(scene)
        val bakedLoc = baked.children[0].children[0]
        val keys = bakedLoc.keyframes
        assertTrue(keys.size >= 8)
        val xs = keys.map { it.v.substringBefore(',').toDouble() }
        val ys = keys.map { it.v.substringAfter(',').toDouble() }
        assertTrue(xs.max() - xs.min() > 0.1)
        assertTrue(ys.max() - ys.min() > 0.1)
        assertTrue(xs != ys)
    }

    @Test
    fun disabledExpressionIsSkipped() {
        val rot = XmlNode("rotation", mapOf("value" to "15", EXPRESSION_ATTR to "time * 90", EXPRESSION_ENABLED_ATTR to "false"))
        val layer = XmlNode("shape", mapOf("id" to "1", "startTime" to "0", "endTime" to "1000"), listOf(rot))
        val scene = XmlNode("scene", mapOf("fps" to "30"), listOf(layer))
        assertFalse(ExpressionBaker.hasExpressions(scene))
        assertSame(scene, ExpressionBaker.bakeScene(scene))
    }
}
