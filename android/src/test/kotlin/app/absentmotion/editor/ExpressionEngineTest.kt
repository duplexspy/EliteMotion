package app.absentmotion.editor

import app.absentmotion.model.ExpressionPresets
import app.absentmotion.model.Keyframe
import app.absentmotion.model.Layer
import app.absentmotion.model.PropRef
import app.absentmotion.model.PropertyExpression
import app.absentmotion.model.XmlNode
import app.absentmotion.model.expression
import app.absentmotion.model.hasExpression
import app.absentmotion.model.withExpression
import app.absentmotion.model.withKeyframes
import app.absentmotion.model.withoutExpression
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs

class ExpressionEngineTest {
    private fun ctx(
        time: Double = 0.0,
        value: Double = 0.0,
        index: Int = 0,
        duration: Double = 1.0,
        keyframes: List<Keyframe> = emptyList(),
        seed: Int = 0,
        maxSteps: Int = ExpressionEngine.DEFAULT_MAX_STEPS,
        maxDepth: Int = ExpressionEngine.DEFAULT_MAX_DEPTH,
        valueAtTimeProvider: ((Double) -> Double)? = null,
    ) = ExpressionContext(
        time = time,
        value = value,
        index = index,
        duration = duration,
        keyframes = keyframes,
        seed = seed,
        maxSteps = maxSteps,
        maxDepth = maxDepth,
        valueAtTimeProvider = valueAtTimeProvider,
    )

    @Test fun evaluatesArithmeticPrecedenceAndVariables() {
        assertEquals(14.0, ExpressionEngine.evaluate("2 + 3 * 4", ctx()).value, 1e-6)
        assertEquals(20.0, ExpressionEngine.evaluate("(2 + 3) * 4", ctx()).value, 1e-6)
        assertEquals(512.0, ExpressionEngine.evaluate("2 ^ 3 ^ 2", ctx()).value, 1e-6)
        assertEquals(125.0, ExpressionEngine.evaluate("time * 50", ctx(time = 2.5)).value, 1e-6)
        assertEquals(27.0, ExpressionEngine.evaluate("value + index * duration", ctx(value = 15.0, index = 3, duration = 4.0)).value, 1e-6)
        assertEquals(-7.0, ExpressionEngine.evaluate("-(-3) + -10", ctx()).value, 1e-6)
    }

    @Test fun evaluatesComparisonsLogicAndTernary() {
        assertEquals(10.0, ExpressionEngine.evaluate("time > 1 ? 10 : 20", ctx(time = 2.0)).value, 1e-6)
        assertEquals(20.0, ExpressionEngine.evaluate("time > 1 ? 10 : 20", ctx(time = 0.5)).value, 1e-6)
        assertEquals(1.0, ExpressionEngine.evaluate("1 < 2 && 3 >= 3 && 4 != 5", ctx()).value, 1e-6)
        assertEquals(0.0, ExpressionEngine.evaluate("1 == 2 || !(2 < 3)", ctx()).value, 1e-6)
        assertEquals(5.0, ExpressionEngine.evaluate("false && (1 / 0) ? 99 : 5", ctx()).value, 1e-6)
    }

    @Test fun evaluatesMathHelpers() {
        assertEquals(10.0, ExpressionEngine.evaluate("clamp(15, 0, 10)", ctx()).value, 1e-6)
        assertEquals(0.0, ExpressionEngine.evaluate("clamp(-5, 0, 10)", ctx()).value, 1e-6)
        assertEquals(25.0, ExpressionEngine.evaluate("lerp(0, 100, 0.25)", ctx()).value, 1e-6)
        assertEquals(50.0, ExpressionEngine.evaluate("linear(0.5, 0, 1, 0, 100)", ctx()).value, 1e-6)
        assertEquals(50.0, ExpressionEngine.evaluate("ease(0.5, 0, 1, 0, 100)", ctx()).value, 1e-6)
        assertEquals(0.0, ExpressionEngine.evaluate("ease(0, 0, 1, 0, 100)", ctx()).value, 1e-6)
        assertEquals(100.0, ExpressionEngine.evaluate("ease(1, 0, 1, 0, 100)", ctx()).value, 1e-6)
        assertEquals(0.0, ExpressionEngine.evaluate("sin(0)", ctx()).value, 1e-6)
        assertEquals(1.0, ExpressionEngine.evaluate("sin(pi / 2)", ctx()).value, 1e-6)
        assertEquals(-1.0, ExpressionEngine.evaluate("cos($PI)", ctx()).value, 1e-6)
        assertEquals(0.0, ExpressionEngine.evaluate("tan(0)", ctx()).value, 1e-6)
        assertEquals(4.5, ExpressionEngine.evaluate("abs(-4.5)", ctx()).value, 1e-6)
        assertEquals(5.0, ExpressionEngine.evaluate("sqrt(25)", ctx()).value, 1e-6)
        assertEquals(0.0, ExpressionEngine.evaluate("sqrt(-9)", ctx()).value, 1e-6)
        assertEquals(8.0, ExpressionEngine.evaluate("pow(2, 3)", ctx()).value, 1e-6)
        assertEquals(2.0, ExpressionEngine.evaluate("min(9, 2, 5)", ctx()).value, 1e-6)
        assertEquals(9.0, ExpressionEngine.evaluate("max(9, 2, 5)", ctx()).value, 1e-6)
        assertEquals(3.0, ExpressionEngine.evaluate("floor(3.9)", ctx()).value, 1e-6)
        assertEquals(4.0, ExpressionEngine.evaluate("ceil(3.1)", ctx()).value, 1e-6)
        assertEquals(4.0, ExpressionEngine.evaluate("round(3.6)", ctx()).value, 1e-6)
    }

    @Test fun randomNoiseAndWiggleAreDeterministicAndBounded() {
        val r1 = ExpressionEngine.evaluate("random(10, 20)", ctx(time = 0.5, seed = 42)).value
        val r2 = ExpressionEngine.evaluate("random(10, 20)", ctx(time = 0.5, seed = 42)).value
        val r3 = ExpressionEngine.evaluate("random(10, 20)", ctx(time = 0.5, seed = 99)).value
        assertEquals(r1, r2, 0.0)
        assertNotEquals(r1, r3, 0.0)
        assertTrue(r1 in 10.0..20.0)

        val n1 = ExpressionEngine.evaluate("noise(1.25, 2.5, 7)", ctx()).value
        val n2 = ExpressionEngine.evaluate("noise(1.25, 2.5, 7)", ctx()).value
        assertEquals(n1, n2, 0.0)
        assertTrue(n1 in -1.0..1.0)

        val w1 = ExpressionEngine.evaluate("wiggle(2, 10, 5)", ctx(time = 0.35, value = 50.0)).value
        val w2 = ExpressionEngine.evaluate("wiggle(2, 10, 5)", ctx(time = 0.35, value = 50.0)).value
        val wOtherSeed = ExpressionEngine.evaluate("wiggle(2, 10, 19)", ctx(time = 0.35, value = 50.0)).value
        val wOtherTime = ExpressionEngine.evaluate("wiggle(2, 10, 5)", ctx(time = 0.85, value = 50.0)).value
        assertEquals(w1, w2, 0.0)
        assertNotEquals(w1, wOtherSeed, 0.0)
        assertNotEquals(w1, wOtherTime, 0.0)
        assertTrue(w1 in 40.0..60.0)
    }

    @Test fun loopOutSupportsCyclePingPongOffsetAndContinue() {
        val keys = listOf(Keyframe(0f, "0"), Keyframe(0.5f, "100"))
        val dur = 2.0
        assertEquals(25.0, ExpressionEngine.evaluate("loopOut(\"cycle\")", ctx(time = 1.25, duration = dur, keyframes = keys)).value, 1e-4)
        assertEquals(75.0, ExpressionEngine.evaluate("loopOut(\"pingpong\")", ctx(time = 1.25, duration = dur, keyframes = keys)).value, 1e-4)
        assertEquals(125.0, ExpressionEngine.evaluate("loopOut(\"offset\")", ctx(time = 1.25, duration = dur, keyframes = keys)).value, 1e-4)
        assertEquals(150.0, ExpressionEngine.evaluate("loopOut(\"continue\")", ctx(time = 1.5, duration = dur, keyframes = keys)).value, 1e-4)
        assertEquals(25.0, ExpressionEngine.evaluate("loopOut()", ctx(time = 1.25, duration = dur, keyframes = keys)).value, 1e-4)
    }

    @Test fun valueAtTimeUsesKeyframesOrProvider() {
        val keys = listOf(Keyframe(0f, "0"), Keyframe(1f, "200"))
        assertEquals(50.0, ExpressionEngine.evaluate("valueAtTime(time - 0.5)", ctx(time = 1.0, duration = 2.0, keyframes = keys)).value, 1e-4)
        assertEquals(42.0, ExpressionEngine.evaluate("valueAtTime(1.5)", ctx(time = 0.0, valueAtTimeProvider = { it * 28.0 })).value, 1e-6)
    }

    @Test fun divisionByZeroAndLimitsFailSafely() {
        val divZero = ExpressionEngine.evaluate("10 / 0", ctx())
        assertTrue(divZero.isOk)
        assertEquals(0.0, divZero.value, 0.0)
        val modZero = ExpressionEngine.evaluate("10 % 0", ctx())
        assertTrue(modZero.isOk)
        assertEquals(0.0, modZero.value, 0.0)

        val deep = "(".repeat(60) + "1" + ")".repeat(60)
        val deepResult = ExpressionEngine.evaluate(deep, ctx(maxDepth = 20))
        assertFalse(deepResult.isOk)
        assertNotNull(deepResult.error)

        val stepLimited = ExpressionEngine.evaluate("1 + 2 + 3 + 4 + 5", ctx(maxSteps = 3))
        assertFalse(stepLimited.isOk)
        assertNotNull(stepLimited.error)
    }

    @Test fun invalidSyntaxReportsErrors() {
        val bad = listOf(
            "",
            "1 +",
            "(1 + 2",
            "1 + 2)",
            "unknownFunc(1)",
            "unknownVar + 1",
            "sin(1, 2)",
            "clamp(1, 2)",
            "loopOut(\"bogus\")",
            "\"unterminated",
        )
        for (src in bad) {
            val err = ExpressionEngine.validate(src)
            assertNotNull("Expected error for: $src", err)
        }
    }

    @Test fun presetsAllValidateCleanly() {
        for (preset in ExpressionPresets.all) {
            assertNull("Preset ${preset.id} failed validation", ExpressionEngine.validate(preset.code))
        }
    }

    @Test fun xmlAndLayerExpressionRoundTrip() {
        val prop = XmlNode("opacity", mapOf("value" to "1")).withKeyframes(listOf(Keyframe(0f, "0"), Keyframe(1f, "100")))
            .withExpression(PropertyExpression("loopOut(\"pingpong\")", enabled = false))
        assertTrue(prop.hasExpression)
        val reloaded = XmlNode.parse(prop.toXml())
        assertEquals(PropertyExpression("loopOut(\"pingpong\")", enabled = false), reloaded.expression)
        val cleared = reloaded.withoutExpression()
        assertFalse(cleared.hasExpression)
        assertNull(cleared.expression)

        val layer = Layer(XmlNode("shape", linkedMapOf("id" to "1", "startTime" to "0", "endTime" to "2000")))
            .withExpression(PropRef.Rotation, PropertyExpression("time * 45"))
        assertEquals(PropertyExpression("time * 45", enabled = true), layer.expression(PropRef.Rotation))
        val evaluated = ExpressionEngine.evaluateNode(layer.element(PropRef.Rotation)!!, timeSec = 2.0, durationSec = 2.0)
        assertNotNull(evaluated)
        assertEquals(90.0, evaluated!!.value, 1e-6)
        assertTrue(abs(evaluated.value - 90.0) < 1e-6)
    }
}
