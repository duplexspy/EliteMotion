package app.absentmotion.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs
import kotlin.math.hypot

class ShapeToPathTest {
    private fun prop(name: String, value: String) =
        XmlNode("property", linkedMapOf("name" to name, "type" to if (',' in value) "vec2" else "float", "value" to value))

    private fun shapeLayer(shapeId: String, vararg props: XmlNode): Layer = Layer(
        XmlNode(
            "shape",
            linkedMapOf("id" to "7", "label" to "Hero", "startTime" to "0", "endTime" to "1500", "fillType" to "color", "s" to shapeId),
            props.toList() + listOf(
                XmlNode("fillColor", mapOf("value" to "#ffff3366")),
                XmlNode("path-stroke", linkedMapOf("cap" to "round", "join" to "round"), listOf(XmlNode("size", mapOf("value" to "4.0")))),
                XmlNode("transform", children = listOf(XmlNode("location", mapOf("value" to "10,20,0")))),
            ),
        ),
    )

    private fun sampleContour(c: Contour, steps: Int = 16): List<Pt> {
        val out = ArrayList<Pt>()
        val n = c.knots.size
        val segs = if (c.closed) n else n - 1
        for (i in 0 until segs) {
            val a = c.knots[i]
            val b = c.knots[(i + 1) % n]
            val c1 = a.outHandle ?: a.p
            val c2 = b.inHandle ?: b.p
            for (s in 0 until steps) {
                val t = s.toFloat() / steps
                val u = 1f - t
                out += a.p * (u * u * u) + c1 * (3 * u * u * t) + c2 * (3 * u * t * t) + b.p * (t * t * t)
            }
        }
        return out
    }

    @Test fun rectConvertsToFourClosedKnotsAndPreservesStyle() {
        val layer = shapeLayer(".rect", prop("size", "120,80"))
        assertTrue(layer.canConvertShapeToPath())
        val converted = layer.convertShapeToPath()!!
        assertNull(converted.node["s"])
        assertEquals("color", converted.fillType)
        assertEquals(0xFFFF3366.toInt(), converted.fillColor)
        assertEquals(4f, converted.stroke.width, 1e-4f)
        assertEquals("Hero", converted.label)
        assertEquals(1500, converted.endTime)
        val contours = converted.contours!!
        assertEquals(1, contours.size)
        assertTrue(contours[0].closed)
        assertEquals(4, contours[0].knots.size)
        val pts = contours[0].knots.map { it.p }
        assertEquals(-120f, pts.minOf { it.x }, 1e-3f)
        assertEquals(120f, pts.maxOf { it.x }, 1e-3f)
        assertEquals(-80f, pts.minOf { it.y }, 1e-3f)
        assertEquals(80f, pts.maxOf { it.y }, 1e-3f)
    }

    @Test fun roundRectPreservesCornerRadiusAndBoundingBox() {
        val rounded = shapeLayer(".roundrect", prop("size", "100,60"), prop("cornerRadius", "20")).convertShapeToPath()!!
        val contour = rounded.contours!!.single()
        assertTrue(contour.closed)
        assertEquals(8, contour.knots.size)
        val sampled = sampleContour(contour)
        assertEquals(-100f, sampled.minOf { it.x }, 0.05f)
        assertEquals(100f, sampled.maxOf { it.x }, 0.05f)
        assertEquals(-60f, sampled.minOf { it.y }, 0.05f)
        assertEquals(60f, sampled.maxOf { it.y }, 0.05f)

        val clamped = shapeLayer(".roundrect", prop("size", "50,30"), prop("cornerRadius", "999")).convertShapeToPath()!!
        assertEquals(8, clamped.contours!!.single().knots.size)

        val sharp = shapeLayer(".roundrect", prop("size", "50,30"), prop("cornerRadius", "0")).convertShapeToPath()!!
        assertEquals(4, sharp.contours!!.single().knots.size)
    }

    @Test fun circleAndEllipseUseKappaBezierApproximation() {
        val circle = shapeLayer(".circle", prop("size", "100,100")).convertShapeToPath()!!
        val c = circle.contours!!.single()
        assertTrue(c.closed)
        assertEquals(4, c.knots.size)
        assertEquals(100f * CIRCLE_KAPPA, abs(c.knots[0].outHandle!!.x - c.knots[0].p.x), 0.01f)
        val sampled = sampleContour(c, steps = 32)
        for (pt in sampled) {
            assertEquals(100f, hypot(pt.x, pt.y), 0.05f)
        }

        val ellipse = shapeLayer(".ellipse", prop("size", "140,70")).convertShapeToPath()!!
        val e = ellipse.contours!!.single()
        assertTrue(e.closed)
        assertEquals(4, e.knots.size)
        assertEquals(140f * CIRCLE_KAPPA, abs(e.knots[0].outHandle!!.x), 0.01f)
        assertEquals(70f * CIRCLE_KAPPA, abs(e.knots[1].outHandle!!.y), 0.01f)
    }

    @Test fun triangleStarAndPolygonHaveExpectedVertexCounts() {
        val tri = shapeLayer(".triangle", prop("p1", "-50,40"), prop("p2", "0,-60"), prop("p3", "50,40")).convertShapeToPath()!!
        assertEquals(3, tri.contours!!.single().knots.size)
        assertTrue(tri.contours!!.single().closed)

        val star = shapeLayer(".star", prop("pointCount", "5"), prop("outerRadius", "100"), prop("innerRadius", "40")).convertShapeToPath()!!
        val starContour = star.contours!!.single()
        assertTrue(starContour.closed)
        assertEquals(10, starContour.knots.size)
        starContour.knots.forEachIndexed { idx, knot ->
            val expectedR = if (idx % 2 == 0) 100f else 40f
            assertEquals(expectedR, hypot(knot.p.x, knot.p.y), 0.01f)
        }

        val polygon = shapeLayer(".polygon", prop("sideCount", "6"), prop("radius", "80")).convertShapeToPath()!!
        assertEquals(6, polygon.contours!!.single().knots.size)
        assertTrue(polygon.contours!!.single().closed)

        val polyAlias = shapeLayer(".poly", prop("sideCount", "8"), prop("radius", "80")).convertShapeToPath()!!
        assertEquals(8, polyAlias.contours!!.single().knots.size)
    }

    @Test fun xmlRoundTripPreservesPathGeometryAndUnsupportedShapesReturnNull() {
        val xml = shapeLayer(".circle", prop("size", "90,90")).toEditablePathXml()
        assertNotNull(xml)
        val reloaded = Layer(XmlNode.parse(xml!!))
        assertNull(reloaded.node["s"])
        assertEquals(4, reloaded.contours!!.single().knots.size)
        assertTrue(reloaded.contours!!.single().closed)

        assertNull(shapeLayer(".moon").convertShapeToPath())
        val textLayer = Layer(XmlNode("text", mapOf("id" to "9")))
        assertFalse(textLayer.canConvertShapeToPath())
        assertNull(textLayer.convertShapeToPath())
    }
}
