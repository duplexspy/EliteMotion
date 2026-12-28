package app.absentmotion.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

enum class AudioFxCategory(val label: String) {
    EQ("EQ"),
    Dynamics("Dynamics"),
    Space("Space"),
    Pitch("Pitch"),
    Modulation("Modulation"),
}

val FxKind.category: AudioFxCategory
    get() = when (this) {
        FxKind.Eq, FxKind.LowPass, FxKind.HighPass, FxKind.BassTreble, FxKind.BassBoost -> AudioFxCategory.EQ
        FxKind.Compressor, FxKind.Gate, FxKind.Distortion -> AudioFxCategory.Dynamics
        FxKind.Reverb, FxKind.Echo, FxKind.Rotate8D -> AudioFxCategory.Space
        FxKind.HighPitch, FxKind.LowPitch, FxKind.Voice, FxKind.Harmony -> AudioFxCategory.Pitch
        FxKind.Vibrato, FxKind.RingModulator -> AudioFxCategory.Modulation
    }

fun fxKindsIn(category: AudioFxCategory): List<FxKind> = FxKind.entries.filter { it.category == category }

enum class EqBandKind { LowShelf, Peaking, HighShelf }

data class EqBand(
    val key: String,
    val label: String,
    val kind: EqBandKind,
    val freqKey: String,
    val gainKey: String,
    val qKey: String?,
    val freqHz: Double,
    val gainDb: Double,
    val q: Double = BUTTERWORTH_Q,
    val minFreqHz: Double = EqResponse.MIN_FREQ_HZ,
    val maxFreqHz: Double = EqResponse.MAX_FREQ_HZ,
    val minGainDb: Double = EqResponse.MIN_GAIN_DB,
    val maxGainDb: Double = EqResponse.MAX_GAIN_DB,
    val minQ: Double = 0.1,
    val maxQ: Double = 10.0,
) {
    companion object {
        const val BUTTERWORTH_Q = 0.7071067811865476
    }
}

data class BiquadCoeffs(
    val b0: Double,
    val b1: Double,
    val b2: Double,
    val a1: Double,
    val a2: Double,
) {
    companion object {
        val Identity = BiquadCoeffs(1.0, 0.0, 0.0, 0.0, 0.0)
    }
}

object EqResponse {
    const val MIN_FREQ_HZ = 20.0
    const val MAX_FREQ_HZ = 20_000.0
    const val MIN_GAIN_DB = -24.0
    const val MAX_GAIN_DB = 24.0
    const val DEFAULT_SAMPLE_RATE = 48_000.0

    fun biquad(band: EqBand, sampleRate: Double = DEFAULT_SAMPLE_RATE): BiquadCoeffs =
        biquad(band.kind, band.freqHz, band.gainDb, band.q, sampleRate)

    fun biquad(
        kind: EqBandKind,
        freqHz: Double,
        gainDb: Double,
        q: Double = EqBand.BUTTERWORTH_Q,
        sampleRate: Double = DEFAULT_SAMPLE_RATE,
    ): BiquadCoeffs {
        if (!gainDb.isFinite() || abs(gainDb) < 1e-9 || !sampleRate.isFinite() || sampleRate <= 0.0) {
            return BiquadCoeffs.Identity
        }
        val clampedFreq = freqHz.takeIf { it.isFinite() }?.coerceIn(1.0, sampleRate * 0.495) ?: 1000.0
        val clampedQ = q.takeIf { it.isFinite() }?.coerceIn(0.05, 40.0) ?: EqBand.BUTTERWORTH_Q
        val w0 = 2.0 * PI * clampedFreq / sampleRate
        val cosW = cos(w0)
        val sinW = sin(w0)
        val a = 10.0.pow(gainDb.coerceIn(-60.0, 60.0) / 40.0)
        val alpha = sinW / (2.0 * clampedQ)

        val rawB0: Double
        val rawB1: Double
        val rawB2: Double
        val rawA0: Double
        val rawA1: Double
        val rawA2: Double

        when (kind) {
            EqBandKind.Peaking -> {
                rawB0 = 1.0 + alpha * a
                rawB1 = -2.0 * cosW
                rawB2 = 1.0 - alpha * a
                rawA0 = 1.0 + alpha / a
                rawA1 = -2.0 * cosW
                rawA2 = 1.0 - alpha / a
            }
            EqBandKind.LowShelf -> {
                val shelfAlpha = sinW * sqrt(2.0) / 2.0
                val twoSqrtAAlpha = 2.0 * sqrt(a) * shelfAlpha
                rawB0 = a * ((a + 1.0) - (a - 1.0) * cosW + twoSqrtAAlpha)
                rawB1 = 2.0 * a * ((a - 1.0) - (a + 1.0) * cosW)
                rawB2 = a * ((a + 1.0) - (a - 1.0) * cosW - twoSqrtAAlpha)
                rawA0 = (a + 1.0) + (a - 1.0) * cosW + twoSqrtAAlpha
                rawA1 = -2.0 * ((a - 1.0) + (a + 1.0) * cosW)
                rawA2 = (a + 1.0) + (a - 1.0) * cosW - twoSqrtAAlpha
            }
            EqBandKind.HighShelf -> {
                val shelfAlpha = sinW * sqrt(2.0) / 2.0
                val twoSqrtAAlpha = 2.0 * sqrt(a) * shelfAlpha
                rawB0 = a * ((a + 1.0) + (a - 1.0) * cosW + twoSqrtAAlpha)
                rawB1 = -2.0 * a * ((a - 1.0) + (a + 1.0) * cosW)
                rawB2 = a * ((a + 1.0) + (a - 1.0) * cosW - twoSqrtAAlpha)
                rawA0 = (a + 1.0) - (a - 1.0) * cosW + twoSqrtAAlpha
                rawA1 = 2.0 * ((a - 1.0) - (a + 1.0) * cosW)
                rawA2 = (a + 1.0) - (a - 1.0) * cosW - twoSqrtAAlpha
            }
        }
        val invA0 = if (abs(rawA0) < 1e-18) 1.0 else 1.0 / rawA0
        return BiquadCoeffs(
            b0 = rawB0 * invA0,
            b1 = rawB1 * invA0,
            b2 = rawB2 * invA0,
            a1 = rawA1 * invA0,
            a2 = rawA2 * invA0,
        )
    }

    fun magnitudeDb(coeffs: BiquadCoeffs, freqHz: Double, sampleRate: Double = DEFAULT_SAMPLE_RATE): Double {
        if (!freqHz.isFinite() || !sampleRate.isFinite() || sampleRate <= 0.0) return 0.0
        val f = freqHz.coerceIn(0.0, sampleRate * 0.5)
        val w = 2.0 * PI * f / sampleRate
        val cosW = cos(w)
        val sinW = sin(w)
        val cos2W = cos(2.0 * w)
        val sin2W = sin(2.0 * w)
        val numRe = coeffs.b0 + coeffs.b1 * cosW + coeffs.b2 * cos2W
        val numIm = -(coeffs.b1 * sinW + coeffs.b2 * sin2W)
        val denRe = 1.0 + coeffs.a1 * cosW + coeffs.a2 * cos2W
        val denIm = -(coeffs.a1 * sinW + coeffs.a2 * sin2W)
        val denMagSq = denRe * denRe + denIm * denIm
        val numMagSq = numRe * numRe + numIm * numIm
        val magSq = numMagSq / denMagSq.coerceAtLeast(1e-30)
        return 10.0 * log10(magSq.coerceAtLeast(1e-30))
    }

    fun bandMagnitudeDb(band: EqBand, freqHz: Double, sampleRate: Double = DEFAULT_SAMPLE_RATE): Double =
        magnitudeDb(biquad(band, sampleRate), freqHz, sampleRate)

    fun totalMagnitudeDb(bands: List<EqBand>, freqHz: Double, sampleRate: Double = DEFAULT_SAMPLE_RATE): Double {
        var sum = 0.0
        for (band in bands) sum += magnitudeDb(biquad(band, sampleRate), freqHz, sampleRate)
        return sum
    }

    fun logFrequencies(
        count: Int,
        minFreqHz: Double = MIN_FREQ_HZ,
        maxFreqHz: Double = MAX_FREQ_HZ,
    ): DoubleArray {
        val safeCount = count.coerceAtLeast(0)
        if (safeCount == 0) return DoubleArray(0)
        if (safeCount == 1) return doubleArrayOf(minFreqHz)
        val lo = ln(minFreqHz.coerceAtLeast(1.0))
        val hi = ln(maxFreqHz.coerceAtLeast(minFreqHz.coerceAtLeast(1.0)))
        val span = hi - lo
        return DoubleArray(safeCount) { i ->
            kotlin.math.exp(lo + span * i / (safeCount - 1))
        }
    }

    fun sampleCurve(
        bands: List<EqBand>,
        points: Int = 128,
        minFreqHz: Double = MIN_FREQ_HZ,
        maxFreqHz: Double = MAX_FREQ_HZ,
        sampleRate: Double = DEFAULT_SAMPLE_RATE,
    ): FloatArray {
        val freqs = logFrequencies(points, minFreqHz, maxFreqHz)
        val coeffs = bands.map { biquad(it, sampleRate) }
        return FloatArray(freqs.size) { i ->
            val f = freqs[i]
            var sum = 0.0
            for (c in coeffs) sum += magnitudeDb(c, f, sampleRate)
            sum.toFloat()
        }
    }

    fun freqToNormalized(
        freqHz: Double,
        minFreqHz: Double = MIN_FREQ_HZ,
        maxFreqHz: Double = MAX_FREQ_HZ,
    ): Float {
        val safeMin = minFreqHz.coerceAtLeast(1.0)
        val safeMax = maxFreqHz.coerceAtLeast(safeMin + 1e-6)
        val clamped = freqHz.takeIf { it.isFinite() }?.coerceIn(safeMin, safeMax) ?: safeMin
        val span = ln(safeMax / safeMin)
        return (ln(clamped / safeMin) / span).toFloat().coerceIn(0f, 1f)
    }

    fun normalizedToFreq(
        norm: Float,
        minFreqHz: Double = MIN_FREQ_HZ,
        maxFreqHz: Double = MAX_FREQ_HZ,
    ): Double {
        val safeMin = minFreqHz.coerceAtLeast(1.0)
        val safeMax = maxFreqHz.coerceAtLeast(safeMin + 1e-6)
        val clamped = norm.takeIf { it.isFinite() }?.coerceIn(0f, 1f)?.toDouble() ?: 0.0
        return safeMin * (safeMax / safeMin).pow(clamped)
    }

    fun gainToNormalized(
        gainDb: Double,
        minGainDb: Double = MIN_GAIN_DB,
        maxGainDb: Double = MAX_GAIN_DB,
    ): Float {
        val span = (maxGainDb - minGainDb).coerceAtLeast(1e-6)
        val clamped = gainDb.takeIf { it.isFinite() }?.coerceIn(minGainDb, maxGainDb) ?: 0.0
        return ((clamped - minGainDb) / span).toFloat().coerceIn(0f, 1f)
    }

    fun normalizedToGain(
        norm: Float,
        minGainDb: Double = MIN_GAIN_DB,
        maxGainDb: Double = MAX_GAIN_DB,
    ): Double {
        val clamped = norm.takeIf { it.isFinite() }?.coerceIn(0f, 1f)?.toDouble() ?: 0.5
        return minGainDb + (maxGainDb - minGainDb) * clamped
    }

    fun defaultEqBands(): List<EqBand> = listOf(
        EqBand("low", "Low", EqBandKind.LowShelf, "lowFreq", "lowGain", null, 120.0, 0.0, minFreqHz = 20.0, maxFreqHz = 1000.0),
        EqBand("mid1", "M1", EqBandKind.Peaking, "mid1Freq", "mid1Gain", "mid1Q", 400.0, 0.0, 1.0),
        EqBand("mid2", "M2", EqBandKind.Peaking, "mid2Freq", "mid2Gain", "mid2Q", 1500.0, 0.0, 1.0),
        EqBand("mid3", "M3", EqBandKind.Peaking, "mid3Freq", "mid3Gain", "mid3Q", 5000.0, 0.0, 1.0),
        EqBand("high", "High", EqBandKind.HighShelf, "highFreq", "highGain", null, 10000.0, 0.0, minFreqHz = 1000.0, maxFreqHz = 20000.0),
    )

    fun bandsFrom(fx: AudioFx): List<EqBand> {
        val kind = fx.kind ?: return emptyList()
        fun value(key: String, fallback: Double): Double =
            kind.params.firstOrNull { it.key == key }?.let { fx[it].toDouble() } ?: fallback
        return when (kind) {
            FxKind.Eq -> listOf(
                EqBand("low", "Low", EqBandKind.LowShelf, "lowFreq", "lowGain", null, value("lowFreq", 120.0), value("lowGain", 0.0), minFreqHz = 20.0, maxFreqHz = 1000.0),
                EqBand("mid1", "M1", EqBandKind.Peaking, "mid1Freq", "mid1Gain", "mid1Q", value("mid1Freq", 400.0), value("mid1Gain", 0.0), value("mid1Q", 1.0)),
                EqBand("mid2", "M2", EqBandKind.Peaking, "mid2Freq", "mid2Gain", "mid2Q", value("mid2Freq", 1500.0), value("mid2Gain", 0.0), value("mid2Q", 1.0)),
                EqBand("mid3", "M3", EqBandKind.Peaking, "mid3Freq", "mid3Gain", "mid3Q", value("mid3Freq", 5000.0), value("mid3Gain", 0.0), value("mid3Q", 1.0)),
                EqBand("high", "High", EqBandKind.HighShelf, "highFreq", "highGain", null, value("highFreq", 10000.0), value("highGain", 0.0), minFreqHz = 1000.0, maxFreqHz = 20000.0),
            )
            FxKind.BassTreble -> listOf(
                EqBand("bass", "Bass", EqBandKind.LowShelf, "bassFreq", "bass", null, 150.0, value("bass", 0.0), minFreqHz = 150.0, maxFreqHz = 150.0, minGainDb = -12.0, maxGainDb = 12.0),
                EqBand("treble", "Treble", EqBandKind.HighShelf, "trebleFreq", "treble", null, 4500.0, value("treble", 0.0), minFreqHz = 4500.0, maxFreqHz = 4500.0, minGainDb = -12.0, maxGainDb = 12.0),
            )
            FxKind.BassBoost -> {
                val freq = value("freq", 110.0)
                val amount = value("amount", 8.0)
                listOf(
                    EqBand("low", "Bass", EqBandKind.LowShelf, "freq", "amount", null, freq, amount, minFreqHz = 40.0, maxFreqHz = 250.0, minGainDb = 0.0, maxGainDb = 18.0),
                    EqBand("punch", "Punch", EqBandKind.Peaking, "freq", "amount", null, freq * 1.6, amount * 0.6, 0.8, minFreqHz = 64.0, maxFreqHz = 400.0, minGainDb = 0.0, maxGainDb = 18.0),
                )
            }
            else -> emptyList()
        }
    }

    fun applyBand(
        fx: AudioFx,
        band: EqBand,
        freqHz: Double,
        gainDb: Double,
        q: Double = band.q,
    ): AudioFx {
        val kind = fx.kind ?: return fx
        var next = fx
        kind.params.firstOrNull { it.key == band.freqKey }?.let { param ->
            next = next.with(param, freqHz.coerceIn(param.min.toDouble(), param.max.toDouble()).toFloat())
        }
        kind.params.firstOrNull { it.key == band.gainKey }?.let { param ->
            next = next.with(param, gainDb.coerceIn(param.min.toDouble(), param.max.toDouble()).toFloat())
        }
        band.qKey?.let { key ->
            kind.params.firstOrNull { it.key == key }?.let { param ->
                next = next.with(param, q.coerceIn(param.min.toDouble(), param.max.toDouble()).toFloat())
            }
        }
        return next
    }
}
