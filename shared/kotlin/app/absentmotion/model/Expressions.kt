package app.absentmotion.model

const val EXPRESSION_ATTR = "expr"
const val EXPRESSION_ENABLED_ATTR = "exprEnabled"

data class PropertyExpression(
    val source: String,
    val enabled: Boolean = true,
)

data class ExpressionPreset(
    val id: String,
    val title: String,
    val category: String,
    val code: String,
    val description: String,
)

object ExpressionPresets {
    val all: List<ExpressionPreset> = listOf(
        ExpressionPreset(
            id = "wiggle_subtle",
            title = "Wiggle",
            category = "Motion",
            code = "wiggle(2, 20)",
            description = "Smooth random oscillation",
        ),
        ExpressionPreset(
            id = "wiggle_seeded",
            title = "Wiggle Seed",
            category = "Motion",
            code = "wiggle(3, 15, 7)",
            description = "Seeded smooth wiggle",
        ),
        ExpressionPreset(
            id = "loop_cycle",
            title = "Loop Cycle",
            category = "Loop",
            code = "loopOut(\"cycle\")",
            description = "Repeats keyframes from start",
        ),
        ExpressionPreset(
            id = "loop_pingpong",
            title = "Ping-Pong",
            category = "Loop",
            code = "loopOut(\"pingpong\")",
            description = "Bounces back and forth",
        ),
        ExpressionPreset(
            id = "loop_offset",
            title = "Loop Offset",
            category = "Loop",
            code = "loopOut(\"offset\")",
            description = "Continues accumulating delta",
        ),
        ExpressionPreset(
            id = "loop_continue",
            title = "Continue",
            category = "Loop",
            code = "loopOut(\"continue\")",
            description = "Continues ending velocity",
        ),
        ExpressionPreset(
            id = "spin",
            title = "Spin",
            category = "Time",
            code = "time * 90",
            description = "Constant rotation per second",
        ),
        ExpressionPreset(
            id = "sine_wave",
            title = "Sine Wave",
            category = "Math",
            code = "value + sin(time * 2 * pi) * 30",
            description = "Periodic smooth bob",
        ),
        ExpressionPreset(
            id = "delayed",
            title = "Delay",
            category = "Time",
            code = "valueAtTime(time - 0.2)",
            description = "Follows value 0.2s behind",
        ),
        ExpressionPreset(
            id = "clamped",
            title = "Clamp",
            category = "Math",
            code = "clamp(value, 0, 100)",
            description = "Limits output range",
        ),
        ExpressionPreset(
            id = "ease_in_out",
            title = "Ease Span",
            category = "Math",
            code = "ease(time, 0, duration, 0, 100)",
            description = "Smooth ramp over layer span",
        ),
    )
}

val XmlNode.expression: PropertyExpression?
    get() {
        val raw = this[EXPRESSION_ATTR]?.takeIf { it.isNotBlank() } ?: return null
        val enabled = this[EXPRESSION_ENABLED_ATTR] != "false"
        return PropertyExpression(source = raw, enabled = enabled)
    }

val XmlNode.hasExpression: Boolean
    get() = !this[EXPRESSION_ATTR].isNullOrBlank()

fun XmlNode.withExpression(expression: PropertyExpression?): XmlNode {
    if (expression == null || expression.source.isBlank()) {
        return with(EXPRESSION_ATTR, null).with(EXPRESSION_ENABLED_ATTR, null)
    }
    return with(EXPRESSION_ATTR, expression.source)
        .with(EXPRESSION_ENABLED_ATTR, if (expression.enabled) null else "false")
}

fun XmlNode.withExpressionSource(source: String?, enabled: Boolean = true): XmlNode =
    withExpression(source?.takeIf { it.isNotBlank() }?.let { PropertyExpression(it, enabled) })

fun XmlNode.withoutExpression(): XmlNode = withExpression(null)

fun XmlNode.withExpressionEnabled(enabled: Boolean): XmlNode {
    val current = expression ?: return this
    return withExpression(current.copy(enabled = enabled))
}

fun Layer.expression(ref: PropRef): PropertyExpression? = element(ref)?.expression

fun Layer.withExpression(ref: PropRef, expression: PropertyExpression?): Layer {
    val target = element(ref) ?: if (expression == null || expression.source.isBlank()) return this else XmlNode(ref.name)
    return withElement(ref, target.withExpression(expression))
}

fun Layer.withoutExpression(ref: PropRef): Layer = withExpression(ref, null)
