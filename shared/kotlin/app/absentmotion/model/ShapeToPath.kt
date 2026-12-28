package app.absentmotion.model

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

const val CIRCLE_KAPPA = 0.55228475f

val SUPPORTED_SHAPE_IDS: Set<String> = setOf(
    ".rect",
    ".roundrect",
    ".circle",
    ".ellipse",
    ".triangle",
    ".star",
    ".polygon",
    ".poly",
)

private val CONVERTED_SHAPE_PROPS: Set<String> = setOf(
    "size",
    "cornerRadius",
    "roundCorners",
    "p1",
    "p2",
    "p3",
    "closed",
    "sideCount",
    "pointCount",
    "radius",
    "outerRadius",
    "innerRadius",
    "offsetAngle",
)

fun isConvertibleShape(shapeId: String?): Boolean = shapeId != null && shapeId in SUPPORTED_SHAPE_IDS

fun Layer.canConvertShapeToPath(): Boolean = kind == "shape" && isConvertibleShape(shape)

private fun XmlNode.shapePropText(name: String, t: Float): String? =
    children.firstOrNull { it.name == "property" && it["name"] == name }?.valueAt(t)

private fun XmlNode.shapeFloat(name: String, t: Float, fallback: Float): Float =
    shapePropText(name, t)?.substringBefore(',')?.trim()?.finiteFloat() ?: fallback

private fun XmlNode.shapePoint(name: String, t: Float, defaultX: Float, defaultY: Float): Pt {
    val raw = shapePropText(name, t) ?: return Pt(defaultX, defaultY)
    val parts = raw.split(',')
    val x = parts.getOrNull(0)?.trim()?.finiteFloat() ?: defaultX
    val y = parts.getOrNull(1)?.trim()?.finiteFloat() ?: defaultY
    return Pt(x, y)
}

private fun XmlNode.shapeCount(name: String, t: Float, fallback: Int): Int =
    shapeFloat(name, t, fallback.toFloat()).roundToInt().coerceIn(3, 360)

private fun XmlNode.shapeBool(name: String, t: Float, fallback: Boolean): Boolean {
    val raw = shapePropText(name, t)?.trim()?.lowercase() ?: return fallback
    return when (raw) {
        "true", "1" -> true
        "false", "0" -> false
        else -> (raw.finiteFloat() ?: if (fallback) 1f else 0f) != 0f
    }
}

private fun polar(radius: Float, degrees: Float): Pt {
    val rad = degrees * PI / 180.0
    return Pt((radius * cos(rad)).toFloat(), (-radius * sin(rad)).toFloat())
}

private fun rectContour(w: Float, h: Float): Contour = Contour(
    knots = listOf(
        Knot(Pt(-w, -h)),
        Knot(Pt(w, -h)),
        Knot(Pt(w, h)),
        Knot(Pt(-w, h)),
    ),
    closed = true,
)

private fun roundRectContour(w: Float, h: Float, radius: Float): Contour {
    val r = radius.coerceIn(0f, min(w, h))
    if (r <= 1e-4f) return rectContour(w, h)
    val k = r * CIRCLE_KAPPA
    return Contour(
        knots = listOf(
            Knot(Pt(-w + r, -h), inHandle = Pt(-w + r - k, -h)),
            Knot(Pt(w - r, -h), outHandle = Pt(w - r + k, -h)),
            Knot(Pt(w, -h + r), inHandle = Pt(w, -h + r - k)),
            Knot(Pt(w, h - r), outHandle = Pt(w, h - r + k)),
            Knot(Pt(w - r, h), inHandle = Pt(w - r + k, h)),
            Knot(Pt(-w + r, h), outHandle = Pt(-w + r - k, h)),
            Knot(Pt(-w, h - r), inHandle = Pt(-w, h - r + k)),
            Knot(Pt(-w, -h + r), outHandle = Pt(-w, -h + r - k)),
        ),
        closed = true,
    )
}

private fun ellipseContour(rx: Float, ry: Float): Contour {
    val kx = rx * CIRCLE_KAPPA
    val ky = ry * CIRCLE_KAPPA
    return Contour(
        knots = listOf(
            Knot(Pt(0f, -ry), inHandle = Pt(-kx, -ry), outHandle = Pt(kx, -ry)),
            Knot(Pt(rx, 0f), inHandle = Pt(rx, -ky), outHandle = Pt(rx, ky)),
            Knot(Pt(0f, ry), inHandle = Pt(kx, ry), outHandle = Pt(-kx, ry)),
            Knot(Pt(-rx, 0f), inHandle = Pt(-rx, ky), outHandle = Pt(-rx, -ky)),
        ),
        closed = true,
    )
}

private fun triangleContour(node: XmlNode, t: Float): Contour {
    val p1 = node.shapePoint("p1", t, -100f, 100f)
    val p2 = node.shapePoint("p2", t, 0f, -100f)
    val p3 = node.shapePoint("p3", t, 100f, 100f)
    val closed = node.shapeBool("closed", t, true)
    return Contour(knots = listOf(Knot(p1), Knot(p2), Knot(p3)), closed = closed)
}

private fun polygonContour(node: XmlNode, t: Float): Contour {
    val sides = node.shapeCount("sideCount", t, 6)
    val r = abs(node.shapeFloat("radius", t, 100f))
    val offset = node.shapeFloat("offsetAngle", t, 0f)
    val step = 360f / sides
    return Contour(
        knots = List(sides) { i -> Knot(polar(r, 90f + offset + i * step)) },
        closed = true,
    )
}

private fun starContour(node: XmlNode, t: Float): Contour {
    val points = node.shapeCount("pointCount", t, 5)
    val outer = abs(node.shapeFloat("outerRadius", t, 100f))
    val inner = abs(node.shapeFloat("innerRadius", t, 50f))
    val offset = node.shapeFloat("offsetAngle", t, 0f)
    val total = points * 2
    val step = 360f / total
    return Contour(
        knots = List(total) { i -> Knot(polar(if (i % 2 == 0) outer else inner, 90f + offset + i * step)) },
        closed = true,
    )
}

fun shapeToContours(shapeNode: XmlNode, t: Float = 0f): List<Contour>? {
    if (shapeNode.name != "shape") return null
    val shapeId = shapeNode["s"] ?: return null
    val size = shapeNode.shapePoint("size", t, 100f, 100f)
    val w = abs(size.x)
    val h = abs(size.y)
    val contour = when (shapeId) {
        ".rect" -> rectContour(w, h)
        ".roundrect" -> roundRectContour(w, h, shapeNode.shapeFloat("cornerRadius", t, 25f))
        ".circle", ".ellipse" -> ellipseContour(w, h)
        ".triangle" -> triangleContour(shapeNode, t)
        ".star" -> starContour(shapeNode, t)
        ".polygon", ".poly" -> polygonContour(shapeNode, t)
        else -> return null
    }
    return listOf(contour)
}

fun Layer.convertShapeToPath(): Layer? {
    if (!canConvertShapeToPath()) return null
    val converted = shapeToContours(node, t) ?: return null
    val keptAttrs = node.attrs - setOf("s", "outlineShape", "outlineMark")
    val keptChildren = node.children.filter { child ->
        child.name != "path" && !(child.name == "property" && child["name"] in CONVERTED_SHAPE_PROPS)
    }
    return copy(node = node.copy(attrs = keptAttrs, children = keptChildren)).withContours(converted)
}

fun Layer.toEditablePathXml(): String? = convertShapeToPath()?.node?.toXml()
