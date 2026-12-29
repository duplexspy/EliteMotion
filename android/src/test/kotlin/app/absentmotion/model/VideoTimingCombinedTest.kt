package app.absentmotion.model

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoTimingCombinedTest {
    private fun videoLayer(speedMap: XmlNode? = null, remap: XmlNode? = null, speed: String? = null): Layer {
        val attrs = mutableMapOf(
            "id" to "1",
            "startTime" to "0",
            "endTime" to "4000",
            "inTime" to "0",
            "outTime" to "4000",
        )
        if (speed != null) attrs["speed"] = speed
        val children = mutableListOf<XmlNode>()
        if (speedMap != null) children += speedMap
        if (remap != null) children += remap
        return Layer(XmlNode("shape", attrs, children))
    }

    @Test
    fun speedOnlyMatchesOriginalBehavior() {
        val layer = videoLayer(speed = "2")
        val timing = VideoTiming(layer)
        assertEquals(TimingMode.SPEED_ONLY, timing.mode)
        assertEquals(2000.0, timing.mediaMs(1000.0), 1.0)
        assertEquals(2f, timing.speed(1000.0), 0.01f)
        assertEquals(1000.0, timing.localMs(2000.0), 1.0)
    }

    @Test
    fun remapOnlyMatchesOriginalBehavior() {
        val remap = XmlNode("timeRemap").withKeyframes(
            listOf(Keyframe(0f, "4"), Keyframe(1f, "0")),
        )
        val layer = videoLayer(remap = remap)
        val timing = VideoTiming(layer)
        assertEquals(TimingMode.REMAP_ONLY, timing.mode)
        assertEquals(4000.0, timing.mediaMs(0.0), 1.0)
        assertEquals(2000.0, timing.mediaMs(2000.0), 1.0)
        assertEquals(0.0, timing.mediaMs(4000.0), 1.0)
        assertEquals(1f, timing.speed(2000.0), 0.05f)
    }

    @Test
    fun combinedComposesSpeedRampThroughReverseRemap() {
        val speedMap = XmlNode("speedMap").withKeyframes(
            listOf(Keyframe(0f, "2"), Keyframe(4_000_000_000f, "0.5")),
        )
        val remap = XmlNode("timeRemap").withKeyframes(
            listOf(Keyframe(0f, "4"), Keyframe(1f, "0")),
        )
        val layer = videoLayer(speedMap = speedMap, remap = remap)
        val timing = VideoTiming(layer)
        assertEquals(TimingMode.COMBINED, timing.mode)
        assertEquals(4000.0, timing.mediaMs(0.0), 5.0)
        assertEquals(0.0, timing.mediaMs(4000.0), 5.0)
        val midMedia = timing.mediaMs(2000.0)
        assertTrue("Fast start ramp should pass midpoint earlier than linear reverse: got $midMedia", midMedia < 2000.0)
        val earlySpeed = timing.speed(200.0)
        val lateSpeed = timing.speed(3800.0)
        assertTrue("Chain rule speed should be higher early ($earlySpeed) than late ($lateSpeed)", earlySpeed > lateSpeed)
        val inv = timing.localMs(midMedia)
        assertTrue("Inverse localMs should stay close to 2000ms: got $inv", abs(inv - 2000.0) < 30.0)
    }

    @Test
    fun withVideoSpeedMapPreservesTimeRemap() {
        val remap = XmlNode("timeRemap").withKeyframes(
            listOf(Keyframe(0f, "4"), Keyframe(0.5f, "1"), Keyframe(1f, "0")),
        )
        val layer = videoLayer(remap = remap)
        val updated = layer.withVideoSpeedMap(XmlNode("speedMap").withKeyframes(listOf(Keyframe(0f, "2"), Keyframe(4_000_000_000f, "0.5"))))
        val keptRemap = updated.node.child("timeRemap")
        assertEquals(3, keptRemap?.keyframes?.size)
        assertEquals(0.5f, keptRemap!!.keyframes[1].t, 0.001f)
        assertEquals(TimingMode.COMBINED, VideoTiming(updated).mode)
    }
}
