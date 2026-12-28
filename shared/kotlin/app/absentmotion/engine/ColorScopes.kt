package app.absentmotion.engine

import kotlin.math.roundToInt

enum class ColorScopeMode(val label: String) {
    Histogram("Histogram"),
    Waveform("Waveform"),
    Parade("RGB Parade"),
    Vectorscope("Vectorscope"),
}

class HistogramData(
    val red: IntArray,
    val green: IntArray,
    val blue: IntArray,
    val luma: IntArray,
    val sampleCount: Int,
    val maxCount: Int,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is HistogramData) return false
        return sampleCount == other.sampleCount &&
            maxCount == other.maxCount &&
            red.contentEquals(other.red) &&
            green.contentEquals(other.green) &&
            blue.contentEquals(other.blue) &&
            luma.contentEquals(other.luma)
    }

    override fun hashCode(): Int {
        var h = sampleCount
        h = 31 * h + maxCount
        h = 31 * h + red.contentHashCode()
        h = 31 * h + green.contentHashCode()
        h = 31 * h + blue.contentHashCode()
        h = 31 * h + luma.contentHashCode()
        return h
    }
}

class WaveformData(
    val columns: Int,
    val rows: Int,
    val bins: IntArray,
    val maxCount: Int,
) {
    fun at(column: Int, row: Int): Int =
        if (column in 0 until columns && row in 0 until rows) bins[row * columns + column] else 0

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WaveformData) return false
        return columns == other.columns && rows == other.rows && maxCount == other.maxCount && bins.contentEquals(other.bins)
    }

    override fun hashCode(): Int = ((columns * 31 + rows) * 31 + maxCount) * 31 + bins.contentHashCode()
}

class ParadeData(
    val columns: Int,
    val rows: Int,
    val red: IntArray,
    val green: IntArray,
    val blue: IntArray,
    val maxCount: Int,
) {
    fun redAt(column: Int, row: Int): Int =
        if (column in 0 until columns && row in 0 until rows) red[row * columns + column] else 0

    fun greenAt(column: Int, row: Int): Int =
        if (column in 0 until columns && row in 0 until rows) green[row * columns + column] else 0

    fun blueAt(column: Int, row: Int): Int =
        if (column in 0 until columns && row in 0 until rows) blue[row * columns + column] else 0

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is ParadeData) return false
        return columns == other.columns &&
            rows == other.rows &&
            maxCount == other.maxCount &&
            red.contentEquals(other.red) &&
            green.contentEquals(other.green) &&
            blue.contentEquals(other.blue)
    }

    override fun hashCode(): Int {
        var h = columns
        h = 31 * h + rows
        h = 31 * h + maxCount
        h = 31 * h + red.contentHashCode()
        h = 31 * h + green.contentHashCode()
        h = 31 * h + blue.contentHashCode()
        return h
    }
}

class VectorscopeData(
    val size: Int,
    val bins: IntArray,
    val maxCount: Int,
) {
    fun at(x: Int, y: Int): Int =
        if (x in 0 until size && y in 0 until size) bins[y * size + x] else 0

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is VectorscopeData) return false
        return size == other.size && maxCount == other.maxCount && bins.contentEquals(other.bins)
    }

    override fun hashCode(): Int = (size * 31 + maxCount) * 31 + bins.contentHashCode()
}

data class ColorScopeSnapshot(
    val histogram: HistogramData,
    val waveform: WaveformData,
    val parade: ParadeData,
    val vectorscope: VectorscopeData,
)

object ColorScopes {
    const val SKIN_TONE_ANGLE_DEG = 123f

    fun lumaOf(r: Float, g: Float, b: Float): Float =
        (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceIn(0f, 1f)

    fun chromaOf(r: Float, g: Float, b: Float): Pair<Float, Float> {
        val y = lumaOf(r, g, b)
        val cb = ((b - y) / 1.8556f).coerceIn(-0.5f, 0.5f)
        val cr = ((r - y) / 1.5748f).coerceIn(-0.5f, 0.5f)
        return cb to cr
    }

    fun vectorscopeCoords(r: Float, g: Float, b: Float, size: Int): Pair<Int, Int> {
        val s = size.coerceAtLeast(1)
        val (cb, cr) = chromaOf(r, g, b)
        val x = ((cb + 0.5f) * (s - 1)).roundToInt().coerceIn(0, s - 1)
        val y = ((0.5f - cr) * (s - 1)).roundToInt().coerceIn(0, s - 1)
        return x to y
    }

    fun empty(
        waveformColumns: Int = 128,
        waveformRows: Int = 64,
        paradeColumns: Int = 64,
        vectorscopeSize: Int = 96,
    ): ColorScopeSnapshot {
        val wCols = waveformColumns.coerceAtLeast(1)
        val wRows = waveformRows.coerceAtLeast(1)
        val pCols = paradeColumns.coerceAtLeast(1)
        val vSize = vectorscopeSize.coerceAtLeast(1)
        return ColorScopeSnapshot(
            histogram = HistogramData(IntArray(256), IntArray(256), IntArray(256), IntArray(256), 0, 0),
            waveform = WaveformData(wCols, wRows, IntArray(wCols * wRows), 0),
            parade = ParadeData(pCols, wRows, IntArray(pCols * wRows), IntArray(pCols * wRows), IntArray(pCols * wRows), 0),
            vectorscope = VectorscopeData(vSize, IntArray(vSize * vSize), 0),
        )
    }

    fun analyzeRgba(
        pixels: ByteArray,
        width: Int,
        height: Int,
        stride: Int = 1,
        waveformColumns: Int = 128,
        waveformRows: Int = 64,
        paradeColumns: Int = 64,
        vectorscopeSize: Int = 96,
        premultiplied: Boolean = false,
    ): ColorScopeSnapshot {
        if (width <= 0 || height <= 0 || pixels.size < width * height * 4) {
            return empty(waveformColumns, waveformRows, paradeColumns, vectorscopeSize)
        }
        val step = stride.coerceAtLeast(1)
        val wCols = waveformColumns.coerceAtLeast(1)
        val wRows = waveformRows.coerceAtLeast(1)
        val pCols = paradeColumns.coerceAtLeast(1)
        val vSize = vectorscopeSize.coerceAtLeast(1)
        val histR = IntArray(256)
        val histG = IntArray(256)
        val histB = IntArray(256)
        val histY = IntArray(256)
        val wave = IntArray(wCols * wRows)
        val paradeR = IntArray(pCols * wRows)
        val paradeG = IntArray(pCols * wRows)
        val paradeB = IntArray(pCols * wRows)
        val scope = IntArray(vSize * vSize)
        var samples = 0
        var maxHist = 0
        var maxWave = 0
        var maxParade = 0
        var maxScope = 0
        val wMax = (width - 1).coerceAtLeast(1)
        val rScale = wRows - 1
        val vScale = vSize - 1

        var y = 0
        while (y < height) {
            val rowOffset = y * width * 4
            var x = 0
            while (x < width) {
                val i = rowOffset + x * 4
                val a = pixels[i + 3].toInt() and 0xFF
                if (a > 0) {
                    var r = pixels[i].toInt() and 0xFF
                    var g = pixels[i + 1].toInt() and 0xFF
                    var b = pixels[i + 2].toInt() and 0xFF
                    if (premultiplied && a < 255) {
                        r = ((r * 255 + a / 2) / a).coerceIn(0, 255)
                        g = ((g * 255 + a / 2) / a).coerceIn(0, 255)
                        b = ((b * 255 + a / 2) / a).coerceIn(0, 255)
                    }
                    val rf = r / 255f
                    val gf = g / 255f
                    val bf = b / 255f
                    val yf = lumaOf(rf, gf, bf)
                    val yi = (yf * 255f).roundToInt().coerceIn(0, 255)

                    val hr = ++histR[r]
                    val hg = ++histG[g]
                    val hb = ++histB[b]
                    val hy = ++histY[yi]
                    if (hr > maxHist) maxHist = hr
                    if (hg > maxHist) maxHist = hg
                    if (hb > maxHist) maxHist = hb
                    if (hy > maxHist) maxHist = hy

                    val wCol = if (width == 1) 0 else (x * (wCols - 1)) / wMax
                    val wRow = (yf * rScale).roundToInt().coerceIn(0, rScale)
                    val wVal = ++wave[wRow * wCols + wCol]
                    if (wVal > maxWave) maxWave = wVal

                    val pCol = if (width == 1) 0 else (x * (pCols - 1)) / wMax
                    val prRow = (rf * rScale).roundToInt().coerceIn(0, rScale)
                    val pgRow = (gf * rScale).roundToInt().coerceIn(0, rScale)
                    val pbRow = (bf * rScale).roundToInt().coerceIn(0, rScale)
                    val prVal = ++paradeR[prRow * pCols + pCol]
                    val pgVal = ++paradeG[pgRow * pCols + pCol]
                    val pbVal = ++paradeB[pbRow * pCols + pCol]
                    if (prVal > maxParade) maxParade = prVal
                    if (pgVal > maxParade) maxParade = pgVal
                    if (pbVal > maxParade) maxParade = pbVal

                    val (cb, cr) = chromaOf(rf, gf, bf)
                    val sx = ((cb + 0.5f) * vScale).roundToInt().coerceIn(0, vScale)
                    val sy = ((0.5f - cr) * vScale).roundToInt().coerceIn(0, vScale)
                    val sVal = ++scope[sy * vSize + sx]
                    if (sVal > maxScope) maxScope = sVal

                    samples++
                }
                x += step
            }
            y += step
        }

        return ColorScopeSnapshot(
            histogram = HistogramData(histR, histG, histB, histY, samples, maxHist),
            waveform = WaveformData(wCols, wRows, wave, maxWave),
            parade = ParadeData(pCols, wRows, paradeR, paradeG, paradeB, maxParade),
            vectorscope = VectorscopeData(vSize, scope, maxScope),
        )
    }

    fun analyzeArgb(
        pixels: IntArray,
        width: Int,
        height: Int,
        stride: Int = 1,
        waveformColumns: Int = 128,
        waveformRows: Int = 64,
        paradeColumns: Int = 64,
        vectorscopeSize: Int = 96,
        premultiplied: Boolean = false,
    ): ColorScopeSnapshot {
        if (width <= 0 || height <= 0 || pixels.size < width * height) {
            return empty(waveformColumns, waveformRows, paradeColumns, vectorscopeSize)
        }
        val rgba = ByteArray(width * height * 4)
        val count = width * height
        for (i in 0 until count) {
            val argb = pixels[i]
            val o = i * 4
            rgba[o] = ((argb ushr 16) and 0xFF).toByte()
            rgba[o + 1] = ((argb ushr 8) and 0xFF).toByte()
            rgba[o + 2] = (argb and 0xFF).toByte()
            rgba[o + 3] = ((argb ushr 24) and 0xFF).toByte()
        }
        return analyzeRgba(
            pixels = rgba,
            width = width,
            height = height,
            stride = stride,
            waveformColumns = waveformColumns,
            waveformRows = waveformRows,
            paradeColumns = paradeColumns,
            vectorscopeSize = vectorscopeSize,
            premultiplied = premultiplied,
        )
    }
}
