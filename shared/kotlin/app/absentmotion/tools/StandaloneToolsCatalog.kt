package app.absentmotion.tools

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt

enum class StandaloneToolId {
    VIDEO_MERGER,
    FRAME_GRABBER,
    BATCH_IMAGE_CONVERTER,
    ASPECT_BLUR_PAD,
    AUDIO_CONVERTER_NORMALIZER,
    SPEED_REVERSER,
    SPOT_WATERMARK_CLEANER,
    PALETTE_LUT_EXTRACTOR,
    METADATA_VFR_FIXER,
    THUMBNAIL_MAKER,
}

data class StandaloneToolSpec(
    val id: StandaloneToolId,
    val title: String,
    val subtitle: String,
    val category: String,
    val inputTypes: List<String>,
    val outputFormats: List<String>,
    val offlineReady: Boolean = true,
)

data class PadGeometry(
    val outWidth: Int,
    val outHeight: Int,
    val contentX: Int,
    val contentY: Int,
    val contentWidth: Int,
    val contentHeight: Int,
)

data class MediaProbeSummary(
    val width: Int,
    val height: Int,
    val nominalFps: Double,
    val minFrameDeltaMs: Double,
    val maxFrameDeltaMs: Double,
    val codec: String,
    val hdr: Boolean,
) {
    val isVfr: Boolean get() = maxFrameDeltaMs > 0.0 && minFrameDeltaMs > 0.0 && (maxFrameDeltaMs / minFrameDeltaMs) > 1.15
}

object StandaloneToolsCatalog {
    val all: List<StandaloneToolSpec> = listOf(
        StandaloneToolSpec(
            id = StandaloneToolId.VIDEO_MERGER,
            title = "Video Merger",
            subtitle = "Multi-clip stitch with reorder and stream copy or auto-match re-encode",
            category = "Video",
            inputTypes = listOf("mp4", "mov", "mkv", "webm"),
            outputFormats = listOf("mp4", "mkv"),
        ),
        StandaloneToolSpec(
            id = StandaloneToolId.FRAME_GRABBER,
            title = "Frame Grabber",
            subtitle = "Extract every Nth frame, exact timestamps, or contact sheets",
            category = "Video",
            inputTypes = listOf("mp4", "mov", "mkv", "webm"),
            outputFormats = listOf("png", "webp", "jpg"),
        ),
        StandaloneToolSpec(
            id = StandaloneToolId.BATCH_IMAGE_CONVERTER,
            title = "Batch Image Converter",
            subtitle = "Convert PNG/JPG/WebP/HEIC, resize, strip EXIF, bulk compress",
            category = "Image",
            inputTypes = listOf("png", "jpg", "jpeg", "webp", "heic"),
            outputFormats = listOf("png", "jpg", "webp"),
        ),
        StandaloneToolSpec(
            id = StandaloneToolId.ASPECT_BLUR_PAD,
            title = "Aspect Ratio & Blur Pad",
            subtitle = "Reframe 16:9, 9:16, 1:1, 4:5 with blurred fill or solid color",
            category = "Video",
            inputTypes = listOf("mp4", "mov", "png", "jpg"),
            outputFormats = listOf("mp4", "png"),
        ),
        StandaloneToolSpec(
            id = StandaloneToolId.AUDIO_CONVERTER_NORMALIZER,
            title = "Audio Normalizer",
            subtitle = "Convert, trim, fade, and normalize audio to -14 LUFS",
            category = "Audio",
            inputTypes = listOf("mp3", "wav", "m4a", "flac", "ogg"),
            outputFormats = listOf("wav", "flac", "m4a", "ogg", "mp3"),
        ),
        StandaloneToolSpec(
            id = StandaloneToolId.SPEED_REVERSER,
            title = "Speed & Reverser",
            subtitle = "Standalone slow-mo, timelapse, boomerang, or reverse clip",
            category = "Video",
            inputTypes = listOf("mp4", "mov", "mkv"),
            outputFormats = listOf("mp4"),
        ),
        StandaloneToolSpec(
            id = StandaloneToolId.SPOT_WATERMARK_CLEANER,
            title = "Spot & Watermark Cleaner",
            subtitle = "Brush static logos, timestamps, or blemishes cleanly",
            category = "Image",
            inputTypes = listOf("png", "jpg", "webp", "mp4"),
            outputFormats = listOf("png", "mp4"),
        ),
        StandaloneToolSpec(
            id = StandaloneToolId.PALETTE_LUT_EXTRACTOR,
            title = "Palette & LUT Extractor",
            subtitle = "Extract dominant hex palettes (.gpl) or reusable .cube LUTs",
            category = "Color",
            inputTypes = listOf("png", "jpg", "webp"),
            outputFormats = listOf("gpl", "cube", "png"),
        ),
        StandaloneToolSpec(
            id = StandaloneToolId.METADATA_VFR_FIXER,
            title = "Metadata & VFR Fixer",
            subtitle = "Inspect bitrate, codec, HDR, VFR vs CFR and convert VFR to CFR",
            category = "Utility",
            inputTypes = listOf("mp4", "mov", "mkv", "webm"),
            outputFormats = listOf("mp4"),
        ),
        StandaloneToolSpec(
            id = StandaloneToolId.THUMBNAIL_MAKER,
            title = "Thumbnail & Cover Maker",
            subtitle = "Auto-pick sharpest frame with safe-zone guides and title presets",
            category = "Image",
            inputTypes = listOf("mp4", "mov", "png", "jpg"),
            outputFormats = listOf("png", "jpg", "webp"),
        ),
    )

    fun computeBlurPadGeometry(
        srcWidth: Int,
        srcHeight: Int,
        targetWidth: Int,
        targetHeight: Int,
    ): PadGeometry {
        val sw = srcWidth.coerceAtLeast(1)
        val sh = srcHeight.coerceAtLeast(1)
        val tw = targetWidth.coerceAtLeast(1)
        val th = targetHeight.coerceAtLeast(1)
        val scale = min(tw.toFloat() / sw, th.toFloat() / sh)
        val cw = (sw * scale).roundToInt().coerceIn(1, tw)
        val ch = (sh * scale).roundToInt().coerceIn(1, th)
        return PadGeometry(
            outWidth = tw,
            outHeight = th,
            contentX = (tw - cw) / 2,
            contentY = (th - ch) / 2,
            contentWidth = cw,
            contentHeight = ch,
        )
    }

    fun frameGrabTimestampsMs(durationMs: Long, everyNFrames: Int, fps: Float): List<Long> {
        if (durationMs <= 0L || everyNFrames <= 0 || fps <= 0f) return emptyList()
        val stepMs = (1000.0 * everyNFrames / fps).coerceAtLeast(1.0)
        val out = mutableListOf<Long>()
        var t = 0.0
        while (t <= durationMs) {
            out.add(t.roundToInt().toLong())
            t += stepMs
        }
        return out
    }

    fun loudnessGainLinear(measuredLufs: Double, targetLufs: Double = -14.0): Double {
        val deltaDb = (targetLufs - measuredLufs).coerceIn(-24.0, 24.0)
        return 10.0.pow(deltaDb / 20.0)
    }

    fun extractDominantHexPalette(pixelsArgb: IntArray, count: Int = 6): List<String> {
        if (pixelsArgb.isEmpty() || count <= 0) return emptyList()
        val buckets = HashMap<Int, Int>()
        for (px in pixelsArgb) {
            val r = ((px shr 16) and 0xf0)
            val g = ((px shr 8) and 0xf0)
            val b = (px and 0xf0)
            val key = (r shl 16) or (g shl 8) or b
            buckets[key] = (buckets[key] ?: 0) + 1
        }
        return buckets.entries
            .sortedByDescending { it.value }
            .take(count)
            .map { "#%06X".format(it.key) }
    }

    fun exportGplPalette(name: String, hexColors: List<String>): String = buildString {
        appendLine("GIMP Palette")
        appendLine("Name: $name")
        appendLine("#")
        for (hex in hexColors) {
            val clean = hex.removePrefix("#")
            if (clean.length != 6) continue
            val r = clean.substring(0, 2).toInt(16)
            val g = clean.substring(2, 4).toInt(16)
            val b = clean.substring(4, 6).toInt(16)
            appendLine("${r.toString().padStart(3)} ${g.toString().padStart(3)} ${b.toString().padStart(3)}\t#$clean")
        }
    }

    fun generateIdentityCubeLut(title: String, size: Int = 17): String {
        val n = size.coerceIn(2, 33)
        return buildString {
            appendLine("TITLE \"$title\"")
            appendLine("LUT_3D_SIZE $n")
            val denom = (n - 1).toDouble()
            for (b in 0 until n) {
                for (g in 0 until n) {
                    for (r in 0 until n) {
                        appendLine("%.6f %.6f %.6f".format(r / denom, g / denom, b / denom))
                    }
                }
            }
        }
    }

    fun detectVfrFromDeltas(frameDeltasMs: List<Double>, nominalFps: Double, codec: String, width: Int, height: Int, hdr: Boolean = false): MediaProbeSummary {
        val valid = frameDeltasMs.filter { it > 0.0 && it.isFinite() }
        val minDelta = valid.minOrNull() ?: if (nominalFps > 0.0) 1000.0 / nominalFps else 0.0
        val maxDelta = valid.maxOrNull() ?: minDelta
        return MediaProbeSummary(
            width = max(1, width),
            height = max(1, height),
            nominalFps = if (abs(nominalFps) > 0.0) nominalFps else 30.0,
            minFrameDeltaMs = minDelta,
            maxFrameDeltaMs = maxDelta,
            codec = codec,
            hdr = hdr,
        )
    }
}
