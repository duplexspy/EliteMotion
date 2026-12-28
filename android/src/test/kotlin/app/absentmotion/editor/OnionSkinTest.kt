package app.absentmotion.editor

import app.absentmotion.model.Keyframe
import app.absentmotion.model.Layer
import app.absentmotion.model.XmlNode
import app.absentmotion.model.withKeyframes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OnionSkinTest {
    private fun animatedLayer(): Layer {
        val location = XmlNode("location").withKeyframes(
            listOf(
                Keyframe(0f, "0,0"),
                Keyframe(0.5f, "100,50"),
                Keyframe(1f, "200,0"),
            ),
        )
        return Layer(
            XmlNode(
                "shape",
                linkedMapOf("id" to "1", "startTime" to "0", "endTime" to "1000"),
                listOf(XmlNode("transform", children = listOf(location))),
            ),
        )
    }

    @Test fun disabledConfigReturnsEmptyOutputs() {
        val config = OnionSkinConfig(enabled = false)
        assertTrue(OnionSkinCalculator.computeGhosts(500, 1000, 30, config).isEmpty())
        assertTrue(OnionSkinCalculator.computeTimingChart(500, 1000, 30, config).isEmpty())
    }

    @Test fun frameModeClampsAndDeduplicatesAtTimelineBoundaries() {
        val config = OnionSkinConfig(enabled = true, mode = OnionMode.Frames, beforeCount = 3, afterCount = 3, frameStep = 2)
        val atStart = OnionSkinCalculator.computeGhosts(0, 1000, 30, config)
        assertTrue(atStart.none { it.isBefore })
        assertTrue(atStart.all { it.timeMs in 0..1000 })
        assertEquals(3, atStart.size)

        val atEnd = OnionSkinCalculator.computeGhosts(1000, 1000, 30, config)
        assertTrue(atEnd.none { !it.isBefore })
        assertTrue(atEnd.all { it.timeMs in 0..1000 })
        assertEquals(3, atEnd.size)
    }

    @Test fun alphaFalloffIsMonotonicAcrossNeighbors() {
        val config = OnionSkinConfig(enabled = true, beforeCount = 4, afterCount = 4, maxAlpha = 0.6f, minAlpha = 0.1f, frameStep = 1)
        val ghosts = OnionSkinCalculator.computeGhosts(500, 1000, 30, config)
        val before = ghosts.filter { it.isBefore }.sortedBy { it.stepIndex }
        val after = ghosts.filter { !it.isBefore }.sortedBy { it.stepIndex }
        assertEquals(4, before.size)
        assertEquals(4, after.size)
        for (i in 0 until before.lastIndex) {
            assertTrue(before[i].alpha > before[i + 1].alpha)
            assertTrue(after[i].alpha > after[i + 1].alpha)
        }
        assertEquals(config.beforeColorArgb, before.first().colorArgb)
        assertEquals(config.afterColorArgb, after.first().colorArgb)
        assertEquals(0.6f, before.first().alpha, 1e-5f)
        assertEquals(0.1f, before.last().alpha, 1e-5f)
    }

    @Test fun keyframeModeSnapsToNearestKeyframes() {
        val config = OnionSkinConfig(enabled = true, mode = OnionMode.Keyframes, beforeCount = 2, afterCount = 2)
        val keys = listOf(100, 250, 400, 500, 700, 900)
        val ghosts = OnionSkinCalculator.computeGhosts(500, 1000, 30, config, keyframeTimesMs = keys)
        assertEquals(listOf(250, 400, 700, 900), ghosts.map { it.timeMs })
        assertTrue(OnionSkinCalculator.computeGhosts(500, 1000, 30, config, keyframeTimesMs = emptyList()).isEmpty())
    }

    @Test fun timingChartContainsNormalizedTicksAndFlags() {
        val config = OnionSkinConfig(enabled = true, mode = OnionMode.Keyframes, beforeCount = 1, afterCount = 1)
        val chart = OnionSkinCalculator.computeTimingChart(500, 1000, 30, config, listOf(0, 500, 1000))
        assertEquals(listOf(0f, 0.5f, 1f), chart.map { it.normalized })
        assertTrue(chart[0].isGhostBefore && chart[0].isKeyframe)
        assertTrue(chart[1].isCurrent && chart[1].isKeyframe)
        assertTrue(chart[2].isGhostAfter && chart[2].isKeyframe)
    }

    @Test fun layerSnapshotsAndMotionPathReflectAnimatedLocation() {
        val layer = animatedLayer()
        val config = OnionSkinConfig(enabled = true, mode = OnionMode.Keyframes, beforeCount = 1, afterCount = 1)
        val ghosts = OnionSkinCalculator.computeGhosts(500, 1000, 30, config, layer.keyframeTimes())
        val snapshots = OnionSkinCalculator.sampleLayerGhostRects(layer, ghosts, 30)
        assertEquals(2, snapshots.size)
        assertEquals(0f, snapshots[0].x, 1f)
        assertEquals(200f, snapshots[1].x, 1f)

        val path = OnionSkinCalculator.sampleMotionPath(layer, 500, 1000, 30, samples = 5)
        assertEquals(5, path.size)
        assertEquals(0f, path.first().x, 1f)
        assertEquals(100f, path.first { it.timeMs == 500 }.x, 1f)
        assertEquals(50f, path.first { it.timeMs == 500 }.y, 1f)
        assertEquals(200f, path.last().x, 1f)
    }
}
