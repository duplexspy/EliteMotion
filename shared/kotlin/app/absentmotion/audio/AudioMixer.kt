package app.absentmotion.audio

import app.absentmotion.model.Scene
import app.absentmotion.model.XmlNode
import app.absentmotion.model.shownName
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.sin

data class PanGains(val left: Float, val right: Float)

data class MixerTrack(
    val id: Long,
    val name: String,
    val volume: Float = 1f,
    val pan: Float = 0f,
    val muted: Boolean = false,
    val solo: Boolean = false,
    val peakHold: Float = 0f,
    val currentPeak: Float = 0f,
)

data class MixerState(
    val tracks: List<MixerTrack> = emptyList(),
    val masterVolume: Float = 1f,
    val masterMuted: Boolean = false,
    val masterPeakLeft: Float = 0f,
    val masterPeakRight: Float = 0f,
    val masterPeakHold: Float = 0f,
    val masterLufs: Double? = null,
) {
    val hasSolo: Boolean get() = tracks.any { it.solo }

    fun isAudible(track: MixerTrack): Boolean = !masterMuted && !track.muted && (!hasSolo || track.solo)

    fun effectivePanGains(track: MixerTrack): PanGains {
        if (!isAudible(track)) return PanGains(0f, 0f)
        val unit = AudioMixer.panGains(track.pan)
        val scale = track.volume.coerceIn(0f, MAX_GAIN) * masterVolume.coerceIn(0f, MAX_GAIN)
        return PanGains(unit.left * scale, unit.right * scale)
    }

    fun withTrackUpdated(id: Long, change: (MixerTrack) -> MixerTrack): MixerState =
        copy(tracks = tracks.map { if (it.id == id) change(it) else it })

    fun withVolume(id: Long, volume: Float): MixerState =
        withTrackUpdated(id) { it.copy(volume = volume.takeIf(Float::isFinite)?.coerceIn(0f, MAX_GAIN) ?: it.volume) }

    fun withPan(id: Long, pan: Float): MixerState =
        withTrackUpdated(id) { it.copy(pan = pan.takeIf(Float::isFinite)?.coerceIn(-1f, 1f) ?: it.pan) }

    fun withMuted(id: Long, muted: Boolean): MixerState =
        withTrackUpdated(id) { it.copy(muted = muted) }

    fun withSolo(id: Long, solo: Boolean): MixerState =
        withTrackUpdated(id) { it.copy(solo = solo) }

    fun withMasterVolume(volume: Float): MixerState =
        copy(masterVolume = volume.takeIf(Float::isFinite)?.coerceIn(0f, MAX_GAIN) ?: masterVolume)

    fun withMasterMuted(muted: Boolean): MixerState = copy(masterMuted = muted)

    fun clearSolos(): MixerState = copy(tracks = tracks.map { it.copy(solo = false) })

    fun clearMutes(): MixerState = copy(masterMuted = false, tracks = tracks.map { it.copy(muted = false) })

    fun resetPeaks(): MixerState = copy(
        tracks = tracks.map { it.copy(peakHold = 0f, currentPeak = 0f) },
        masterPeakLeft = 0f,
        masterPeakRight = 0f,
        masterPeakHold = 0f,
        masterLufs = null,
    )

    fun withMeasuredPeaks(
        trackPeaks: Map<Long, Float>,
        stereoPeakLeft: Float = masterPeakLeft,
        stereoPeakRight: Float = masterPeakRight,
        lufs: Double? = masterLufs,
    ): MixerState {
        val nextLeft = stereoPeakLeft.coerceAtLeast(0f)
        val nextRight = stereoPeakRight.coerceAtLeast(0f)
        val nextHold = max(masterPeakHold, max(nextLeft, nextRight))
        return copy(
            tracks = tracks.map { track ->
                val p = (trackPeaks[track.id] ?: 0f).coerceAtLeast(0f)
                track.copy(currentPeak = p, peakHold = max(track.peakHold, p))
            },
            masterPeakLeft = nextLeft,
            masterPeakRight = nextRight,
            masterPeakHold = nextHold,
            masterLufs = lufs,
        )
    }

    fun toXmlNode(): XmlNode = XmlNode(
        AudioMixer.XML_TAG,
        linkedMapOf(
            "masterVolume" to AudioMixer.formatNumber(masterVolume.coerceIn(0f, MAX_GAIN)),
            "masterMuted" to masterMuted.toString(),
        ),
        tracks.map { track ->
            XmlNode(
                TRACK_TAG,
                linkedMapOf(
                    "id" to track.id.toString(),
                    "name" to track.name,
                    "volume" to AudioMixer.formatNumber(track.volume.coerceIn(0f, MAX_GAIN)),
                    "pan" to AudioMixer.formatNumber(track.pan.coerceIn(-1f, 1f)),
                    "muted" to track.muted.toString(),
                    "solo" to track.solo.toString(),
                ),
            )
        },
    )

    companion object {
        private const val TRACK_TAG = "track"

        fun fromXmlNode(node: XmlNode): MixerState {
            val masterVol = node["masterVolume"]?.toFloatOrNull()?.takeIf(Float::isFinite)?.coerceIn(0f, MAX_GAIN) ?: 1f
            val masterMuted = node["masterMuted"] == "true"
            val parsedTracks = node.children.filter { it.name == TRACK_TAG }.mapNotNull { child ->
                val id = child["id"]?.toLongOrNull() ?: return@mapNotNull null
                val name = child["name"].orEmpty()
                val vol = child["volume"]?.toFloatOrNull()?.takeIf(Float::isFinite)?.coerceIn(0f, MAX_GAIN) ?: 1f
                val pan = child["pan"]?.toFloatOrNull()?.takeIf(Float::isFinite)?.coerceIn(-1f, 1f) ?: 0f
                val muted = child["muted"] == "true"
                val solo = child["solo"] == "true"
                MixerTrack(id = id, name = name, volume = vol, pan = pan, muted = muted, solo = solo)
            }
            return MixerState(tracks = parsedTracks, masterVolume = masterVol, masterMuted = masterMuted)
        }
    }
}

object AudioMixer {
    const val XML_TAG = "audioMixer"

    internal fun formatNumber(value: Float): String = String.format(Locale.US, "%.4f", value)

    fun panGains(pan: Float): PanGains {
        val clamped = pan.takeIf(Float::isFinite)?.coerceIn(-1f, 1f) ?: 0f
        val angle = (clamped + 1f) * (PI / 4.0)
        return PanGains(
            left = cos(angle).toFloat(),
            right = sin(angle).toFloat(),
        )
    }

    fun gainToDb(gain: Float): Double {
        if (!gain.isFinite() || gain <= 0f) return Double.NEGATIVE_INFINITY
        return 20.0 * log10(gain.toDouble())
    }

    fun dbToGain(db: Double): Float {
        if (!db.isFinite()) return if (db > 0) MAX_GAIN else 0f
        if (db <= -96.0) return 0f
        return 10.0.pow(db / 20.0).toFloat().coerceIn(0f, MAX_GAIN)
    }

    fun formatDb(gain: Float): String {
        val db = gainToDb(gain)
        if (!db.isFinite() || db < -60.0) return "-∞ dB"
        return String.format(Locale.US, "%+.1f dB", db)
    }

    fun peakOf(samples: FloatArray): Float {
        var peak = 0f
        for (sample in samples) {
            val a = abs(sample)
            if (a > peak) peak = a
        }
        return peak
    }

    fun mixStereoBlock(state: MixerState, trackSamples: Map<Long, FloatArray>): FloatArray {
        val maxSize = trackSamples.values.maxOfOrNull { it.size } ?: 0
        val frames = maxSize / 2
        if (frames <= 0) return FloatArray(0)
        val out = FloatArray(frames * 2)
        if (state.masterMuted) return out

        for (track in state.tracks) {
            val src = trackSamples[track.id] ?: continue
            val gains = state.effectivePanGains(track)
            if (gains.left == 0f && gains.right == 0f) continue
            val count = minOf(frames, src.size / 2)
            for (i in 0 until count) {
                val idx = i * 2
                out[idx] += src[idx] * gains.left
                out[idx + 1] += src[idx + 1] * gains.right
            }
        }
        return out
    }

    fun estimateIntegratedLufs(interleavedStereo: FloatArray, sampleRate: Int = 48_000): Double? {
        if (interleavedStereo.size < 2 || sampleRate <= 0) return null
        val meter = Loudness(sampleRate)
        meter.add(interleavedStereo)
        return meter.lufs()
    }

    fun estimateShortLufs(interleavedStereo: FloatArray): Double? {
        val frames = interleavedStereo.size / 2
        if (frames <= 0) return null
        var sumSq = 0.0
        for (i in 0 until frames * 2) {
            val x = interleavedStereo[i].toDouble()
            sumSq += x * x
        }
        val meanPower = sumSq / frames.toDouble()
        if (meanPower <= 1e-12) return null
        return -0.691 + 10.0 * log10(meanPower)
    }

    fun mixAndUpdateMeters(
        state: MixerState,
        trackSamples: Map<Long, FloatArray>,
        sampleRate: Int = 48_000,
    ): Pair<FloatArray, MixerState> {
        val mixed = mixStereoBlock(state, trackSamples)
        val trackPeaks = HashMap<Long, Float>(state.tracks.size)
        for (track in state.tracks) {
            val src = trackSamples[track.id]
            val gains = state.effectivePanGains(track)
            val rawPeak = if (src == null) 0f else peakOf(src)
            trackPeaks[track.id] = rawPeak * max(gains.left, gains.right)
        }
        var peakL = 0f
        var peakR = 0f
        val frames = mixed.size / 2
        for (i in 0 until frames) {
            val l = abs(mixed[i * 2])
            val r = abs(mixed[i * 2 + 1])
            if (l > peakL) peakL = l
            if (r > peakR) peakR = r
        }
        val lufs = estimateIntegratedLufs(mixed, sampleRate) ?: estimateShortLufs(mixed)
        return mixed to state.withMeasuredPeaks(trackPeaks, peakL, peakR, lufs)
    }
}

fun Scene.audioMixerState(): MixerState {
    val saved = node.child(AudioMixer.XML_TAG)?.let(MixerState::fromXmlNode)
    val byId = saved?.tracks?.associateBy { it.id }.orEmpty()
    val tracks = layers.filter { it.soundUri != null }.map { layer ->
        val existing = byId[layer.id]
        val title = layer.label.ifBlank { layer.soundUri?.let(::media)?.title.orEmpty() }.ifBlank { layer.shownName() }
        existing?.copy(name = title) ?: MixerTrack(id = layer.id, name = title)
    }
    return MixerState(
        tracks = tracks,
        masterVolume = saved?.masterVolume ?: 1f,
        masterMuted = saved?.masterMuted ?: false,
    )
}

fun Scene.withAudioMixerState(state: MixerState): Scene =
    Scene(node.withChild(AudioMixer.XML_TAG, state.toXmlNode()))
