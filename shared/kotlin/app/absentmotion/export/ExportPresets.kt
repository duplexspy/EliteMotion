package app.absentmotion.export

import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.Locale

enum class PresetPlatform(val label: String) {
    Custom("Custom"),
    TikTok("TikTok"),
    InstagramReels("Instagram Reels"),
    YouTubeShorts("YouTube Shorts"),
    YouTube1080p("YouTube 1080p"),
    YouTube4K("YouTube 4K"),
    LosslessAlpha("Lossless Alpha"),
}

data class ExportPreset(
    val id: String,
    val name: String,
    val platform: PresetPlatform = PresetPlatform.Custom,
    val shortSide: Int,
    val fps: Int,
    val codec: Codec = Codec.H264,
    val container: Container = Container.Mp4,
    val quality: Float = 0.65f,
    val bitrate: Int = 0,
    val audioCodec: AudioCodec = AudioCodec.Aac,
    val audioBitrateKbps: Int = 192,
    val audioSampleRate: Int = 48000,
    val transparent: Boolean = false,
    val targetAspect: String? = null,
    val maxDurationSec: Int? = null,
    val builtIn: Boolean = false,
) {
    fun toExportSettings(): ExportSettings = ExportSettings(
        shortSide = shortSide,
        fps = fps,
        codec = codec,
        quality = quality.coerceIn(0f, 1f),
        container = container,
        audio = AudioSettings(
            codec = audioCodec,
            bitrateKbps = audioBitrateKbps.coerceIn(32, 512),
            sampleRate = if (audioSampleRate in AudioSampleRates) audioSampleRate else 48000,
            channels = 2,
        ),
        bitrate = bitrate.coerceAtLeast(0),
        transparent = transparent,
    )

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("name", name)
        put("platform", platform.name)
        put("shortSide", shortSide)
        put("fps", fps)
        put("codec", codec.name)
        put("container", container.name)
        put("quality", quality.coerceIn(0f, 1f).toDouble())
        put("bitrate", bitrate.coerceAtLeast(0))
        put("audioCodec", audioCodec.name)
        put("audioBitrateKbps", audioBitrateKbps.coerceIn(32, 512))
        put("audioSampleRate", audioSampleRate)
        put("transparent", transparent)
        if (targetAspect != null) put("targetAspect", targetAspect)
        if (maxDurationSec != null) put("maxDurationSec", maxDurationSec)
    }

    companion object {
        fun fromJson(obj: JSONObject): ExportPreset? {
            val id = obj.optString("id").trim().takeIf { it.isNotEmpty() } ?: return null
            val name = obj.optString("name").trim().takeIf { it.isNotEmpty() } ?: return null
            val shortSide = obj.optInt("shortSide", 0).takeIf { it in 16..8640 } ?: return null
            val fps = obj.optInt("fps", 0).takeIf { it in 1..240 } ?: return null
            val codecName = obj.optString("codec")
            val codec = Codec.entries.firstOrNull { it.name == codecName } ?: return null
            val containerName = obj.optString("container")
            val container = Container.entries.firstOrNull { it.name == containerName } ?: return null
            val audioCodecName = obj.optString("audioCodec", AudioCodec.Aac.name)
            val audioCodec = AudioCodec.entries.firstOrNull { it.name == audioCodecName } ?: AudioCodec.Aac
            val platformName = obj.optString("platform", PresetPlatform.Custom.name)
            val platform = PresetPlatform.entries.firstOrNull { it.name == platformName } ?: PresetPlatform.Custom
            val quality = obj.optDouble("quality", 0.65).let { if (it.isFinite()) it.toFloat().coerceIn(0f, 1f) else 0.65f }
            val bitrate = obj.optInt("bitrate", 0).coerceAtLeast(0)
            val audioBitrateKbps = obj.optInt("audioBitrateKbps", 192).coerceIn(32, 512)
            val audioSampleRate = obj.optInt("audioSampleRate", 48000)
            val transparent = obj.optBoolean("transparent", false)
            val aspect = obj.optString("targetAspect").trim().takeIf { it.isNotEmpty() }
            val maxDur = if (obj.has("maxDurationSec") && !obj.isNull("maxDurationSec")) {
                obj.optInt("maxDurationSec", 0).takeIf { it > 0 }
            } else null

            return ExportPreset(
                id = id,
                name = name,
                platform = platform,
                shortSide = shortSide,
                fps = fps,
                codec = codec,
                container = container,
                quality = quality,
                bitrate = bitrate,
                audioCodec = audioCodec,
                audioBitrateKbps = audioBitrateKbps,
                audioSampleRate = audioSampleRate,
                transparent = transparent,
                targetAspect = aspect,
                maxDurationSec = maxDur,
                builtIn = false,
            )
        }
    }
}

data class PresetValidationIssue(val message: String, val fatal: Boolean)

data class PresetValidationResult(
    val preset: ExportPreset,
    val issues: List<PresetValidationIssue>,
    val fallback: ExportPreset? = null,
) {
    val valid: Boolean get() = issues.none { it.fatal }
}

object ExportPresets {
    val TikTok = ExportPreset(
        id = "tiktok",
        name = "TikTok",
        platform = PresetPlatform.TikTok,
        shortSide = 1080,
        fps = 30,
        codec = Codec.H264,
        container = Container.Mp4,
        quality = 0.7f,
        bitrate = 12_000_000,
        audioCodec = AudioCodec.Aac,
        audioBitrateKbps = 192,
        audioSampleRate = 48000,
        targetAspect = "9:16",
        maxDurationSec = 600,
        builtIn = true,
    )

    val InstagramReels = ExportPreset(
        id = "instagram_reels",
        name = "IG Reels",
        platform = PresetPlatform.InstagramReels,
        shortSide = 1080,
        fps = 30,
        codec = Codec.H264,
        container = Container.Mp4,
        quality = 0.65f,
        bitrate = 10_000_000,
        audioCodec = AudioCodec.Aac,
        audioBitrateKbps = 128,
        audioSampleRate = 48000,
        targetAspect = "9:16",
        maxDurationSec = 90,
        builtIn = true,
    )

    val YouTubeShorts = ExportPreset(
        id = "youtube_shorts",
        name = "YT Shorts",
        platform = PresetPlatform.YouTubeShorts,
        shortSide = 1080,
        fps = 60,
        codec = Codec.H264,
        container = Container.Mp4,
        quality = 0.75f,
        bitrate = 15_000_000,
        audioCodec = AudioCodec.Aac,
        audioBitrateKbps = 192,
        audioSampleRate = 48000,
        targetAspect = "9:16",
        maxDurationSec = 180,
        builtIn = true,
    )

    val YouTube1080p = ExportPreset(
        id = "youtube_1080p",
        name = "YouTube 1080p",
        platform = PresetPlatform.YouTube1080p,
        shortSide = 1080,
        fps = 60,
        codec = Codec.H264,
        container = Container.Mp4,
        quality = 0.75f,
        bitrate = 16_000_000,
        audioCodec = AudioCodec.Aac,
        audioBitrateKbps = 192,
        audioSampleRate = 48000,
        targetAspect = "16:9",
        builtIn = true,
    )

    val YouTube4K = ExportPreset(
        id = "youtube_4k",
        name = "YouTube 4K",
        platform = PresetPlatform.YouTube4K,
        shortSide = 2160,
        fps = 60,
        codec = Codec.Hevc,
        container = Container.Mp4,
        quality = 0.85f,
        bitrate = 45_000_000,
        audioCodec = AudioCodec.Aac,
        audioBitrateKbps = 320,
        audioSampleRate = 48000,
        targetAspect = "16:9",
        builtIn = true,
    )

    val LosslessAlphaWebM = ExportPreset(
        id = "lossless_alpha_webm",
        name = "Alpha WebM",
        platform = PresetPlatform.LosslessAlpha,
        shortSide = 1080,
        fps = 60,
        codec = Codec.Vp9,
        container = Container.WebM,
        quality = 1.0f,
        bitrate = 0,
        audioCodec = AudioCodec.Opus,
        audioBitrateKbps = 192,
        audioSampleRate = 48000,
        transparent = true,
        builtIn = true,
    )

    val builtIn: List<ExportPreset> = listOf(
        TikTok,
        InstagramReels,
        YouTubeShorts,
        YouTube1080p,
        YouTube4K,
        LosslessAlphaWebM,
    )

    fun byId(id: String, custom: List<ExportPreset> = emptyList()): ExportPreset? =
        (builtIn + custom).firstOrNull { it.id == id }

    fun encodeCustom(presets: List<ExportPreset>): String {
        val array = JSONArray()
        presets.filterNot { it.builtIn }.distinctBy { it.id }.forEach { array.put(it.toJson()) }
        return array.toString()
    }

    fun decodeCustom(json: String): List<ExportPreset> {
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return emptyList()
        val seen = HashSet<String>()
        val result = ArrayList<ExportPreset>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val preset = ExportPreset.fromJson(obj) ?: continue
            if (seen.add(preset.id.lowercase(Locale.ROOT))) {
                result += preset
            }
        }
        return result
    }

    fun loadCustom(file: File): List<ExportPreset> =
        if (!file.isFile) emptyList() else runCatching { decodeCustom(file.readText()) }.getOrDefault(emptyList())

    fun saveCustom(file: File, presets: List<ExportPreset>) {
        file.parentFile?.mkdirs()
        file.writeText(encodeCustom(presets))
    }

    fun validate(
        preset: ExportPreset,
        report: DeviceReport? = null,
        sdk: Int = report?.sdk ?: Int.MAX_VALUE,
        hasAudio: Boolean = true,
        width: Int = 0,
        height: Int = 0,
    ): PresetValidationResult {
        val issues = ArrayList<PresetValidationIssue>()

        if (preset.shortSide <= 0) {
            issues += PresetValidationIssue("Invalid resolution: ${preset.shortSide}p", fatal = true)
        }
        if (preset.fps !in 1..240) {
            issues += PresetValidationIssue("Invalid frame rate: ${preset.fps} fps", fatal = true)
        }
        if (preset.codec !in videoCodecsFor(preset.container)) {
            issues += PresetValidationIssue("${preset.codec.label} is not supported in ${preset.container.label}", fatal = true)
        }
        val minSdk = platformAndroid(preset.container, preset.codec)
        if (sdk < minSdk) {
            issues += PresetValidationIssue("${preset.codec.label} in ${preset.container.label} requires Android API $minSdk", fatal = true)
        }
        if (hasAudio && preset.audioCodec !in audioCodecsFor(preset.container)) {
            issues += PresetValidationIssue("${preset.audioCodec.label} is not supported in ${preset.container.label}", fatal = true)
        }
        if (preset.audioBitrateKbps !in 32..512) {
            issues += PresetValidationIssue("Audio bitrate must be 32-512 kbps", fatal = true)
        }
        if (preset.audioSampleRate !in AudioSampleRates) {
            issues += PresetValidationIssue("Unsupported audio sample rate: ${preset.audioSampleRate} Hz", fatal = true)
        }
        if (preset.transparent && !canBeClear(preset.container, preset.codec)) {
            issues += PresetValidationIssue("${preset.codec.label} in ${preset.container.label} does not support transparency", fatal = true)
        }

        if (report != null) {
            val encoders = report.encodersFor(preset.codec.mime)
            if (encoders.isEmpty()) {
                issues += PresetValidationIssue("No ${preset.codec.label} encoder available on this device", fatal = true)
            } else {
                val targetW = if (width > 0) width else preset.shortSide
                val targetH = if (height > 0) height else (preset.shortSide * 16 / 9)
                val canRotate = targetW < targetH && (preset.container == Container.Mp4 || preset.container == Container.Mov)
                val fitting = encoders.filter { it.fitsExport(targetW, targetH, preset.fps) || (canRotate && it.fitsExport(targetH, targetW, preset.fps)) }
                if (fitting.isEmpty()) {
                    val fitsSize = encoders.any { it.fitsExport(targetW, targetH) || (canRotate && it.fitsExport(targetH, targetW)) }
                    val msg = if (fitsSize) {
                        "No ${preset.codec.label} encoder supports ${targetW}x${targetH} at ${preset.fps} fps"
                    } else {
                        "No ${preset.codec.label} encoder supports ${targetW}x${targetH}"
                    }
                    issues += PresetValidationIssue(msg, fatal = true)
                } else if (fitting.none { it.hardware }) {
                    issues += PresetValidationIssue("${preset.codec.label} will use slower software encoding", fatal = false)
                }
            }
        }

        val fallback = if (issues.any { it.fatal }) buildFallback(preset, report, sdk) else null
        return PresetValidationResult(preset, issues, fallback)
    }

    private fun buildFallback(preset: ExportPreset, report: DeviceReport?, sdk: Int): ExportPreset {
        val fixed = preset.toExportSettings().fixedFormat(sdk)
        val useH264 = report != null && report.encodersFor(fixed.codec.mime).isEmpty() && report.encodersFor(Codec.H264.mime).isNotEmpty()
        val codec = if (useH264) Codec.H264 else fixed.codec
        val container = if (useH264) Container.Mp4 else fixed.container
        val audioCodec = if (fixed.audio.codec in audioCodecsFor(container)) fixed.audio.codec else audioCodecsFor(container).first()
        return preset.copy(
            id = "${preset.id}_safe",
            name = "${preset.name} (Compatible)",
            platform = PresetPlatform.Custom,
            shortSide = preset.shortSide.coerceAtMost(1080).coerceAtLeast(360),
            fps = preset.fps.coerceIn(15, 60),
            codec = codec,
            container = container,
            audioCodec = audioCodec,
            audioSampleRate = if (preset.audioSampleRate in AudioSampleRates) preset.audioSampleRate else 48000,
            audioBitrateKbps = preset.audioBitrateKbps.coerceIn(64, 320),
            transparent = preset.transparent && canBeClear(container, codec),
            builtIn = false,
        )
    }
}
