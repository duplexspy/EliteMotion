package app.absentmotion.tools

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

data class SuiteToolResult(
    val ok: Boolean,
    val summary: String,
    val files: List<File> = emptyList(),
    val details: List<String> = emptyList(),
)

object SuiteToolRunner {
    fun outputDir(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, "EliteMotionTools").apply { mkdirs() }

    private fun timestampTag(): String = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.ROOT).format(Date())

    private fun formatSize(bytes: Long): String {
        val kb = bytes / 1024.0
        if (kb < 1024.0) return String.format(Locale.ROOT, "%.1f KB", kb)
        val mb = kb / 1024.0
        return String.format(Locale.ROOT, "%.2f MB", mb)
    }

    @Suppress("DEPRECATION")
    private fun legacyWebpFormat(): Bitmap.CompressFormat = Bitmap.CompressFormat.WEBP

    private fun compressFormatFor(format: String): Pair<Bitmap.CompressFormat, String> =
        when (format.lowercase(Locale.ROOT)) {
            "jpg", "jpeg" -> Bitmap.CompressFormat.JPEG to "jpg"
            "webp" -> {
                val fmt = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    Bitmap.CompressFormat.WEBP_LOSSY
                } else {
                    legacyWebpFormat()
                }
                fmt to "webp"
            }
            else -> Bitmap.CompressFormat.PNG to "png"
        }

    private fun saveBitmap(bitmap: Bitmap, file: File, format: String, quality: Int): Boolean {
        val (compressFormat, _) = compressFormatFor(format)
        val q = quality.coerceIn(1, 100)
        return file.outputStream().use { out -> bitmap.compress(compressFormat, q, out) }
    }

    private fun isVideoUri(context: Context, uri: Uri): Boolean {
        val mime = runCatching { context.contentResolver.getType(uri) }.getOrNull().orEmpty()
        if (mime.startsWith("video/", ignoreCase = true)) return true
        val lower = uri.toString().lowercase(Locale.ROOT)
        return lower.endsWith(".mp4") || lower.endsWith(".mov") || lower.endsWith(".mkv") || lower.endsWith(".webm")
    }

    private fun calculateInSampleSize(rawW: Int, rawH: Int, maxDim: Int): Int {
        var sample = 1
        val largest = max(rawW, rawH)
        while (largest / sample > maxDim * 2 && sample < 64) {
            sample *= 2
        }
        return sample
    }

    private fun decodeImage(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
        }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        val opts = BitmapFactory.Options().apply {
            inSampleSize = calculateInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val decoded = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }.getOrNull() ?: return null
        val largest = max(decoded.width, decoded.height)
        if (largest <= maxDim) return decoded
        val scale = maxDim.toFloat() / largest.toFloat()
        val nw = max(1, (decoded.width * scale).roundToInt())
        val nh = max(1, (decoded.height * scale).roundToInt())
        val scaled = Bitmap.createScaledBitmap(decoded, nw, nh, true)
        if (scaled !== decoded) decoded.recycle()
        return scaled
    }

    private fun extractVideoFrame(context: Context, uri: Uri, timeMs: Long): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val us = timeMs.coerceAtLeast(0L) * 1000L
            retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.frameAtTime
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun loadImageOrFirstFrame(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val first = if (isVideoUri(context, uri)) {
            extractVideoFrame(context, uri, 0L)
        } else {
            decodeImage(context, uri, maxDim) ?: extractVideoFrame(context, uri, 0L)
        } ?: return null
        val largest = max(first.width, first.height)
        if (largest <= maxDim) return first
        val scale = maxDim.toFloat() / largest.toFloat()
        val nw = max(1, (first.width * scale).roundToInt())
        val nh = max(1, (first.height * scale).roundToInt())
        val scaled = Bitmap.createScaledBitmap(first, nw, nh, true)
        if (scaled !== first) first.recycle()
        return scaled
    }

    private fun fastBoxBlur(src: Bitmap, radius: Int): Bitmap {
        val r = radius.coerceIn(1, 20)
        val w = src.width
        val h = src.height
        val pix = IntArray(w * h)
        src.getPixels(pix, 0, w, 0, 0, w, h)
        val tmp = IntArray(w * h)
        val div = r * 2 + 1
        repeat(2) {
            for (y in 0 until h) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                val rowOff = y * w
                for (dx in -r..r) {
                    val x = dx.coerceIn(0, w - 1)
                    val c = pix[rowOff + x]
                    rSum += (c shr 16) and 0xFF
                    gSum += (c shr 8) and 0xFF
                    bSum += c and 0xFF
                }
                for (x in 0 until w) {
                    tmp[rowOff + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val removeX = (x - r).coerceIn(0, w - 1)
                    val addX = (x + r + 1).coerceIn(0, w - 1)
                    val cRem = pix[rowOff + removeX]
                    val cAdd = pix[rowOff + addX]
                    rSum += ((cAdd shr 16) and 0xFF) - ((cRem shr 16) and 0xFF)
                    gSum += ((cAdd shr 8) and 0xFF) - ((cRem shr 8) and 0xFF)
                    bSum += (cAdd and 0xFF) - (cRem and 0xFF)
                }
            }
            for (x in 0 until w) {
                var rSum = 0
                var gSum = 0
                var bSum = 0
                for (dy in -r..r) {
                    val y = dy.coerceIn(0, h - 1)
                    val c = tmp[y * w + x]
                    rSum += (c shr 16) and 0xFF
                    gSum += (c shr 8) and 0xFF
                    bSum += c and 0xFF
                }
                for (y in 0 until h) {
                    pix[y * w + x] = (0xFF shl 24) or ((rSum / div) shl 16) or ((gSum / div) shl 8) or (bSum / div)
                    val removeY = (y - r).coerceIn(0, h - 1)
                    val addY = (y + r + 1).coerceIn(0, h - 1)
                    val cRem = tmp[removeY * w + x]
                    val cAdd = tmp[addY * w + x]
                    rSum += ((cAdd shr 16) and 0xFF) - ((cRem shr 16) and 0xFF)
                    gSum += ((cAdd shr 8) and 0xFF) - ((cRem shr 8) and 0xFF)
                    bSum += (cAdd and 0xFF) - (cRem and 0xFF)
                }
            }
        }
        return Bitmap.createBitmap(pix, w, h, Bitmap.Config.ARGB_8888)
    }

    fun runFrameGrabber(
        context: Context,
        uri: Uri,
        everyNFrames: Int,
        maxFrames: Int = 12,
        format: String = "png",
    ): SuiteToolResult {
        val dir = outputDir(context)
        val tag = timestampTag()
        val (_, ext) = compressFormatFor(format)
        val retriever = MediaMetadataRetriever()
        val saved = mutableListOf<File>()
        val details = mutableListOf<String>()
        return try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (durationMs <= 0L) {
                return SuiteToolResult(false, "Could not read video duration from selected file.")
            }
            val fps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                ?.toFloatOrNull()?.takeIf { it > 0f } ?: 30f
            val stamps = StandaloneToolsCatalog
                .frameGrabTimestampsMs(durationMs, everyNFrames.coerceAtLeast(1), fps)
                .ifEmpty { listOf(0L) }
                .take(maxFrames.coerceAtLeast(1))
            var totalBytes = 0L
            stamps.forEachIndexed { idx, tMs ->
                val us = tMs * 1000L
                val bmp = retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(us, MediaMetadataRetriever.OPTION_CLOSEST)
                if (bmp != null) {
                    val file = File(dir, "frame_${tag}_${idx + 1}.$ext")
                    val wrote = saveBitmap(bmp, file, format, 92)
                    bmp.recycle()
                    if (wrote && file.exists()) {
                        saved.add(file)
                        totalBytes += file.length()
                    }
                }
            }
            if (saved.isEmpty()) {
                SuiteToolResult(false, "No frames could be decoded from this video.")
            } else {
                details.add("Duration: ${durationMs} ms · FPS est: ${String.format(Locale.ROOT, "%.1f", fps)}")
                details.add("Extracted ${saved.size} frame(s) · Total size: ${formatSize(totalBytes)}")
                SuiteToolResult(true, "Saved ${saved.size} .$ext frame(s)", saved, details)
            }
        } catch (t: Throwable) {
            SuiteToolResult(false, "Frame grab failed: ${t.message ?: t::class.java.simpleName}")
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun runBatchImageConverter(
        context: Context,
        uris: List<Uri>,
        format: String,
        maxSizePx: Int,
        quality: Int,
    ): SuiteToolResult {
        if (uris.isEmpty()) {
            return SuiteToolResult(false, "Pick one or more images to convert.")
        }
        val dir = outputDir(context)
        val tag = timestampTag()
        val (_, ext) = compressFormatFor(format)
        val saved = mutableListOf<File>()
        val failed = mutableListOf<String>()
        var totalBytes = 0L
        uris.forEachIndexed { idx, uri ->
            val bmp = decodeImage(context, uri, maxSizePx.coerceIn(64, 4096))
            if (bmp == null) {
                failed.add("Item ${idx + 1}: could not decode image")
            } else {
                val file = File(dir, "converted_${tag}_${idx + 1}.$ext")
                val wrote = runCatching { saveBitmap(bmp, file, format, quality) }.getOrDefault(false)
                bmp.recycle()
                if (wrote && file.exists()) {
                    saved.add(file)
                    totalBytes += file.length()
                } else {
                    failed.add("Item ${idx + 1}: write failed")
                }
            }
        }
        if (saved.isEmpty()) {
            return SuiteToolResult(false, "No images were converted.", details = failed)
        }
        val details = buildList {
            add("Format: ${ext.uppercase(Locale.ROOT)} · Max side: ${maxSizePx}px · Quality: $quality")
            add("Converted ${saved.size}/${uris.size} · Total: ${formatSize(totalBytes)}")
            addAll(failed)
        }
        return SuiteToolResult(true, "Converted ${saved.size} image(s) to .$ext", saved, details)
    }

    fun runAspectBlurPad(
        context: Context,
        uri: Uri,
        targetW: Int,
        targetH: Int,
    ): SuiteToolResult {
        val src = loadImageOrFirstFrame(context, uri, 2048)
            ?: return SuiteToolResult(false, "Could not load image or video frame.")
        return try {
            val geo = StandaloneToolsCatalog.computeBlurPadGeometry(src.width, src.height, targetW, targetH)
            val tw = geo.outWidth
            val th = geo.outHeight
            val out = Bitmap.createBitmap(tw, th, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            val smallW = max(16, min(140, tw / 8))
            val smallH = max(16, min(140, th / 8))
            val small = Bitmap.createScaledBitmap(src, smallW, smallH, true)
            val blurred = fastBoxBlur(small, 6)
            small.recycle()
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            val coverScale = max(tw.toFloat() / blurred.width, th.toFloat() / blurred.height)
            val bw = (blurred.width * coverScale).roundToInt()
            val bh = (blurred.height * coverScale).roundToInt()
            val bx = (tw - bw) / 2
            val by = (th - bh) / 2
            canvas.drawBitmap(blurred, null, Rect(bx, by, bx + bw, by + bh), paint)
            blurred.recycle()
            val scrim = Paint().apply { color = Color.argb(56, 0, 0, 0) }
            canvas.drawRect(0f, 0f, tw.toFloat(), th.toFloat(), scrim)
            val fgRect = Rect(geo.contentX, geo.contentY, geo.contentX + geo.contentWidth, geo.contentY + geo.contentHeight)
            canvas.drawBitmap(src, null, fgRect, paint)
            val file = File(outputDir(context), "blurpad_${tw}x${th}_${timestampTag()}.png")
            val wrote = saveBitmap(out, file, "png", 100)
            out.recycle()
            if (!wrote || !file.exists()) {
                SuiteToolResult(false, "Failed to save blur-padded PNG.")
            } else {
                val details = listOf(
                    "Source: ${src.width}x${src.height}",
                    "Canvas: ${tw}x${th} · Foreground: ${geo.contentWidth}x${geo.contentHeight} at (${geo.contentX}, ${geo.contentY})",
                    "Size: ${formatSize(file.length())}",
                )
                SuiteToolResult(true, "Saved ${tw}x${th} blur-padded PNG", listOf(file), details)
            }
        } catch (t: Throwable) {
            SuiteToolResult(false, "Aspect blur pad failed: ${t.message ?: t::class.java.simpleName}")
        } finally {
            src.recycle()
        }
    }

    fun runPaletteLutExtractor(context: Context, uri: Uri): SuiteToolResult {
        val src = loadImageOrFirstFrame(context, uri, 256)
            ?: return SuiteToolResult(false, "Could not decode image or video frame.")
        return try {
            val pixels = IntArray(src.width * src.height)
            src.getPixels(pixels, 0, src.width, 0, 0, src.width, src.height)
            val hexColors = StandaloneToolsCatalog.extractDominantHexPalette(pixels, count = 8)
            if (hexColors.isEmpty()) {
                return SuiteToolResult(false, "No dominant colors extracted.")
            }
            val tag = timestampTag()
            val dir = outputDir(context)
            val gplFile = File(dir, "palette_$tag.gpl")
            val cubeFile = File(dir, "palette_$tag.cube")
            gplFile.writeText(StandaloneToolsCatalog.exportGplPalette("EliteMotion Palette", hexColors))
            cubeFile.writeText(StandaloneToolsCatalog.generateIdentityCubeLut("EliteMotion Base LUT", 17))
            val details = listOf(
                "Dominant colors (${hexColors.size}): ${hexColors.joinToString(" ")}",
                ".gpl: ${formatSize(gplFile.length())} · .cube: ${formatSize(cubeFile.length())}",
            )
            SuiteToolResult(true, "Saved .gpl palette and .cube LUT", listOf(gplFile, cubeFile), details)
        } catch (t: Throwable) {
            SuiteToolResult(false, "Palette extraction failed: ${t.message ?: t::class.java.simpleName}")
        } finally {
            src.recycle()
        }
    }

    fun runMetadataVfrProbe(context: Context, uri: Uri): SuiteToolResult {
        val retriever = MediaMetadataRetriever()
        val extractor = MediaExtractor()
        return try {
            retriever.setDataSource(context, uri)
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val mimeMeta = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
            var codec = mimeMeta.ifEmpty { "unknown" }
            var fps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toDoubleOrNull() ?: 0.0
            var hdr = false
            val deltasMs = mutableListOf<Double>()
            runCatching {
                extractor.setDataSource(context, uri, null)
                var videoTrack = -1
                for (i in 0 until extractor.trackCount) {
                    val fmt = extractor.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/")) {
                        videoTrack = i
                        codec = mime
                        if (fps <= 0.0 && fmt.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                            fps = fmt.getInteger(MediaFormat.KEY_FRAME_RATE).toDouble()
                        }
                        if (fmt.containsKey(MediaFormat.KEY_COLOR_TRANSFER)) {
                            val transfer = fmt.getInteger(MediaFormat.KEY_COLOR_TRANSFER)
                            hdr = transfer == MediaFormat.COLOR_TRANSFER_ST2084 || transfer == MediaFormat.COLOR_TRANSFER_HLG
                        }
                        break
                    }
                }
                if (videoTrack >= 0) {
                    extractor.selectTrack(videoTrack)
                    val timestamps = ArrayList<Long>(180)
                    var count = 0
                    while (count < 180) {
                        val ts = extractor.sampleTime
                        if (ts < 0L) break
                        timestamps.add(ts)
                        count++
                        if (!extractor.advance()) break
                    }
                    timestamps.sort()
                    for (i in 1 until timestamps.size) {
                        val diffMs = (timestamps[i] - timestamps[i - 1]) / 1000.0
                        if (diffMs > 0.1 && diffMs < 1000.0) deltasMs.add(diffMs)
                    }
                }
            }
            if (fps <= 0.0 && deltasMs.isNotEmpty()) {
                val avg = deltasMs.average()
                if (avg > 0.0) fps = 1000.0 / avg
            }
            val probe = StandaloneToolsCatalog.detectVfrFromDeltas(
                frameDeltasMs = deltasMs,
                nominalFps = if (fps > 0.0) fps else 30.0,
                codec = codec,
                width = max(1, width),
                height = max(1, height),
                hdr = hdr,
            )
            val bitrateText = if (bitrate > 0L) String.format(Locale.ROOT, "%.2f Mbps", bitrate / 1_000_000.0) else "n/a"
            val lines = listOf(
                "Codec: ${probe.codec}",
                "Resolution: ${width}x${height} · Rotation: $rotation°",
                "Duration: ${durationMs} ms · Bitrate: $bitrateText",
                "Nominal FPS: ${String.format(Locale.ROOT, "%.2f", probe.nominalFps)} · HDR: ${if (probe.hdr) "Yes" else "No"}",
                "Sampled deltas (${deltasMs.size}): ${String.format(Locale.ROOT, "%.1f – %.1f ms", probe.minFrameDeltaMs, probe.maxFrameDeltaMs)}",
                "Timing: ${if (probe.isVfr) "VFR detected (recommend CFR convert in project export)" else "CFR (constant frame rate)"}",
            )
            val reportFile = File(outputDir(context), "probe_${timestampTag()}.txt")
            reportFile.writeText(lines.joinToString("\n"))
            SuiteToolResult(
                ok = true,
                summary = if (probe.isVfr) "VFR video detected (${probe.codec})" else "CFR video (${probe.codec})",
                files = listOf(reportFile),
                details = lines,
            )
        } catch (t: Throwable) {
            SuiteToolResult(false, "Probe failed: ${t.message ?: t::class.java.simpleName}")
        } finally {
            runCatching { retriever.release() }
            runCatching { extractor.release() }
        }
    }

    fun runThumbnailMaker(context: Context, uri: Uri, titleText: String): SuiteToolResult {
        val base = if (isVideoUri(context, uri)) {
            val retriever = MediaMetadataRetriever()
            val dur = runCatching {
                retriever.setDataSource(context, uri)
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            }.getOrDefault(0L)
            runCatching { retriever.release() }
            extractVideoFrame(context, uri, (dur * 0.2).toLong()) ?: loadImageOrFirstFrame(context, uri, 1280)
        } else {
            loadImageOrFirstFrame(context, uri, 1280)
        } ?: return SuiteToolResult(false, "Could not load image or video frame.")
        return try {
            val maxW = 1280
            val src = if (base.width > maxW) {
                val ratio = maxW.toFloat() / base.width.toFloat()
                val scaled = Bitmap.createScaledBitmap(base, maxW, max(1, (base.height * ratio).roundToInt()), true)
                if (scaled !== base) base.recycle()
                scaled
            } else {
                base
            }
            val out = src.copy(Bitmap.Config.ARGB_8888, true)
            if (out !== src) src.recycle()
            val canvas = Canvas(out)
            val w = out.width.toFloat()
            val h = out.height.toFloat()
            val scrim = Paint().apply {
                shader = LinearGradient(
                    0f,
                    h * 0.55f,
                    0f,
                    h,
                    Color.TRANSPARENT,
                    Color.argb(215, 10, 12, 18),
                    Shader.TileMode.CLAMP,
                )
            }
            canvas.drawRect(0f, h * 0.55f, w, h, scrim)
            val label = titleText.trim().ifEmpty { "Elite Motion Thumbnail" }
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = (h * 0.085f).coerceIn(28f, 96f)
                setShadowLayer(8f, 0f, 3f, Color.argb(200, 0, 0, 0))
            }
            val padX = w * 0.055f
            val maxLineW = w - padX * 2f
            val wrapped = wrapText(label, textPaint, maxLineW, maxLines = 2)
            val lineH = textPaint.textSize * 1.18f
            var y = h - (h * 0.06f) - (wrapped.size - 1) * lineH
            wrapped.forEach { line ->
                canvas.drawText(line, padX, y, textPaint)
                y += lineH
            }
            val file = File(outputDir(context), "thumbnail_${timestampTag()}.png")
            val wrote = saveBitmap(out, file, "png", 100)
            out.recycle()
            if (!wrote || !file.exists()) {
                SuiteToolResult(false, "Failed to write thumbnail PNG.")
            } else {
                SuiteToolResult(
                    true,
                    "Saved PNG thumbnail (${file.name})",
                    listOf(file),
                    listOf("Size: ${formatSize(file.length())}", "Title: $label"),
                )
            }
        } catch (t: Throwable) {
            SuiteToolResult(false, "Thumbnail maker failed: ${t.message ?: t::class.java.simpleName}")
        }
    }

    private fun wrapText(text: String, paint: Paint, maxWidth: Float, maxLines: Int): List<String> {
        val words = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf(text)
        val lines = mutableListOf<String>()
        var current = StringBuilder()
        for (word in words) {
            val candidate = if (current.isEmpty()) word else "$current $word"
            if (paint.measureText(candidate) <= maxWidth || current.isEmpty()) {
                current = StringBuilder(candidate)
            } else {
                lines.add(current.toString())
                if (lines.size >= maxLines) return lines
                current = StringBuilder(word)
            }
        }
        if (current.isNotEmpty() && lines.size < maxLines) lines.add(current.toString())
        return lines
    }

    fun runVideoMerger(context: Context, uris: List<Uri>): SuiteToolResult {
        if (uris.size < 2) {
            return SuiteToolResult(false, "Pick at least 2 compatible MP4 videos to merge.")
        }
        data class ClipTrackInfo(
            val uri: Uri,
            val videoIndex: Int,
            val videoFormat: MediaFormat,
            val audioIndex: Int,
            val audioFormat: MediaFormat?,
            val durationUs: Long,
        )
        val infos = mutableListOf<ClipTrackInfo>()
        for ((idx, uri) in uris.withIndex()) {
            val ex = MediaExtractor()
            try {
                ex.setDataSource(context, uri, null)
                var vIdx = -1
                var vFmt: MediaFormat? = null
                var aIdx = -1
                var aFmt: MediaFormat? = null
                var dur = 0L
                for (i in 0 until ex.trackCount) {
                    val fmt = ex.getTrackFormat(i)
                    val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                    if (mime.startsWith("video/") && vIdx < 0) {
                        vIdx = i
                        vFmt = fmt
                        if (fmt.containsKey(MediaFormat.KEY_DURATION)) dur = max(dur, fmt.getLong(MediaFormat.KEY_DURATION))
                    } else if (mime.startsWith("audio/") && aIdx < 0) {
                        aIdx = i
                        aFmt = fmt
                        if (fmt.containsKey(MediaFormat.KEY_DURATION)) dur = max(dur, fmt.getLong(MediaFormat.KEY_DURATION))
                    }
                }
                if (vIdx < 0 || vFmt == null) {
                    return SuiteToolResult(false, "Clip ${idx + 1} has no video track.")
                }
                infos.add(ClipTrackInfo(uri, vIdx, vFmt, aIdx, aFmt, dur))
            } catch (t: Throwable) {
                return SuiteToolResult(false, "Cannot read clip ${idx + 1}: ${t.message ?: t::class.java.simpleName}")
            } finally {
                runCatching { ex.release() }
            }
        }
        val firstV = infos.first().videoFormat
        val refMime = firstV.getString(MediaFormat.KEY_MIME).orEmpty()
        val refW = if (firstV.containsKey(MediaFormat.KEY_WIDTH)) firstV.getInteger(MediaFormat.KEY_WIDTH) else 0
        val refH = if (firstV.containsKey(MediaFormat.KEY_HEIGHT)) firstV.getInteger(MediaFormat.KEY_HEIGHT) else 0
        for ((idx, info) in infos.withIndex()) {
            val mime = info.videoFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val w = if (info.videoFormat.containsKey(MediaFormat.KEY_WIDTH)) info.videoFormat.getInteger(MediaFormat.KEY_WIDTH) else 0
            val h = if (info.videoFormat.containsKey(MediaFormat.KEY_HEIGHT)) info.videoFormat.getInteger(MediaFormat.KEY_HEIGHT) else 0
            if (mime != refMime || w != refW || h != refH) {
                return SuiteToolResult(
                    ok = false,
                    summary = "Incompatible clips for lossless stream merge.",
                    details = listOf(
                        "Clip 1: $refMime ${refW}x${refH}",
                        "Clip ${idx + 1}: $mime ${w}x${h}",
                        "Stream-copy merge requires matching video codec and resolution.",
                    ),
                )
            }
        }
        val firstA = infos.first().audioFormat
        val mergeAudioFormat = firstA?.takeIf { ref ->
            infos.all { clip ->
                val af = clip.audioFormat ?: return@all false
                af.getString(MediaFormat.KEY_MIME) == ref.getString(MediaFormat.KEY_MIME) &&
                    (if (af.containsKey(MediaFormat.KEY_SAMPLE_RATE)) af.getInteger(MediaFormat.KEY_SAMPLE_RATE) else -1) ==
                    (if (ref.containsKey(MediaFormat.KEY_SAMPLE_RATE)) ref.getInteger(MediaFormat.KEY_SAMPLE_RATE) else -1) &&
                    (if (af.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) af.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else -1) ==
                    (if (ref.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) ref.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else -1)
            }
        }
        val mergeAudio = mergeAudioFormat != null
        val outFile = File(outputDir(context), "merged_${timestampTag()}.mp4")
        var muxer: MediaMuxer? = null
        return try {
            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxVideo = muxer.addTrack(firstV)
            val muxAudio = if (mergeAudioFormat != null) muxer.addTrack(mergeAudioFormat) else -1
            muxer.start()
            val buf = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            var offsetUs = 0L
            for (clip in infos) {
                val ex = MediaExtractor()
                var maxSeenUs = 0L
                try {
                    ex.setDataSource(context, clip.uri, null)
                    ex.selectTrack(clip.videoIndex)
                    while (true) {
                        buf.clear()
                        val sampleSize = ex.readSampleData(buf, 0)
                        if (sampleSize < 0) break
                        val pts = ex.sampleTime
                        if (pts >= 0L) {
                            info.offset = 0
                            info.size = sampleSize
                            info.presentationTimeUs = offsetUs + pts
                            info.flags = if ((ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0
                            muxer.writeSampleData(muxVideo, buf, info)
                            maxSeenUs = max(maxSeenUs, pts)
                        }
                        ex.advance()
                    }
                    ex.unselectTrack(clip.videoIndex)
                    if (muxAudio >= 0 && clip.audioIndex >= 0) {
                        ex.selectTrack(clip.audioIndex)
                        while (true) {
                            buf.clear()
                            val sampleSize = ex.readSampleData(buf, 0)
                            if (sampleSize < 0) break
                            val pts = ex.sampleTime
                            if (pts >= 0L) {
                                info.offset = 0
                                info.size = sampleSize
                                info.presentationTimeUs = offsetUs + pts
                                info.flags = 0
                                muxer.writeSampleData(muxAudio, buf, info)
                                maxSeenUs = max(maxSeenUs, pts)
                            }
                            ex.advance()
                        }
                    }
                } finally {
                    runCatching { ex.release() }
                }
                offsetUs += max(clip.durationUs, maxSeenUs + 33_333L)
            }
            muxer.stop()
            muxer.release()
            muxer = null
            SuiteToolResult(
                ok = true,
                summary = "Merged ${infos.size} clip(s) to MP4",
                files = listOf(outFile),
                details = listOf(
                    "Video: $refMime ${refW}x${refH}",
                    "Audio: ${if (mergeAudio) "Merged" else "Skipped (missing or mismatched tracks)"}",
                    "Duration: ${offsetUs / 1000L} ms · Size: ${formatSize(outFile.length())}",
                ),
            )
        } catch (t: Throwable) {
            runCatching { muxer?.release() }
            runCatching { if (outFile.exists()) outFile.delete() }
            SuiteToolResult(false, "Video merge failed: ${t.message ?: t::class.java.simpleName}")
        }
    }

    private fun measureApproxLufs(context: Context, uri: Uri, audioTrackIndex: Int, format: MediaFormat): Double? {
        val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        return try {
            ex.setDataSource(context, uri, null)
            ex.selectTrack(audioTrackIndex)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()
            val bufInfo = MediaCodec.BufferInfo()
            var sumSq = 0.0
            var sampleCount = 0L
            var inputDone = false
            var outputDone = false
            var loops = 0
            while (!outputDone && loops < 160 && sampleCount < 480_000L) {
                loops++
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000L)
                    if (inIdx >= 0) {
                        val inBuf = codec.getInputBuffer(inIdx)
                        if (inBuf != null) {
                            val sz = ex.readSampleData(inBuf, 0)
                            if (sz < 0) {
                                codec.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                codec.queueInputBuffer(inIdx, 0, sz, ex.sampleTime, 0)
                                ex.advance()
                            }
                        }
                    }
                }
                val outIdx = codec.dequeueOutputBuffer(bufInfo, 10_000L)
                if (outIdx >= 0) {
                    if ((bufInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                    val outBuf = codec.getOutputBuffer(outIdx)
                    if (outBuf != null && bufInfo.size >= 2) {
                        outBuf.position(bufInfo.offset)
                        outBuf.limit(bufInfo.offset + bufInfo.size)
                        val shorts = outBuf.order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        while (shorts.hasRemaining()) {
                            val s = shorts.get() / 32768.0
                            sumSq += s * s
                            sampleCount++
                        }
                    }
                    codec.releaseOutputBuffer(outIdx, false)
                }
            }
            if (sampleCount == 0L) null else {
                val rms = sqrt(sumSq / sampleCount.toDouble()).coerceAtLeast(1e-6)
                20.0 * log10(rms) - 0.691
            }
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { codec?.stop() }
            runCatching { codec?.release() }
            runCatching { ex.release() }
        }
    }

    fun runAudioNormalizer(
        context: Context,
        uri: Uri,
        targetLufs: Double = -14.0,
    ): SuiteToolResult {
        val ex = MediaExtractor()
        return try {
            ex.setDataSource(context, uri, null)
            var audioIdx = -1
            var audioFmt: MediaFormat? = null
            for (i in 0 until ex.trackCount) {
                val fmt = ex.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioIdx = i
                    audioFmt = fmt
                    break
                }
            }
            if (audioIdx < 0 || audioFmt == null) {
                return SuiteToolResult(false, "No audio track found in selected file.")
            }
            val mime = audioFmt.getString(MediaFormat.KEY_MIME).orEmpty()
            val sampleRate = if (audioFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) audioFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 0
            val channels = if (audioFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) audioFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 0
            val durationMs = if (audioFmt.containsKey(MediaFormat.KEY_DURATION)) audioFmt.getLong(MediaFormat.KEY_DURATION) / 1000L else 0L
            val measured = measureApproxLufs(context, uri, audioIdx, audioFmt)
            val measuredUsed = measured ?: -18.0
            val gainLinear = StandaloneToolsCatalog.loudnessGainLinear(measuredUsed, targetLufs)
            val deltaDb = (targetLufs - measuredUsed).coerceIn(-24.0, 24.0)
            val tag = timestampTag()
            val dir = outputDir(context)
            val files = mutableListOf<File>()
            var remuxNote = "Container remux skipped (non-MP4/AAC track)."
            if (mime.equals("audio/mp4a-latm", ignoreCase = true) || mime.equals("audio/aac", ignoreCase = true)) {
                val outM4a = File(dir, "audio_track_$tag.m4a")
                val muxer = MediaMuxer(outM4a.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                val okRemux = runCatching {
                    ex.selectTrack(audioIdx)
                    val track = muxer.addTrack(audioFmt)
                    muxer.start()
                    val buf = ByteBuffer.allocate(256 * 1024)
                    val info = MediaCodec.BufferInfo()
                    while (true) {
                        buf.clear()
                        val sz = ex.readSampleData(buf, 0)
                        if (sz < 0) break
                        info.offset = 0
                        info.size = sz
                        info.presentationTimeUs = max(0L, ex.sampleTime)
                        info.flags = 0
                        muxer.writeSampleData(track, buf, info)
                        ex.advance()
                    }
                    muxer.stop()
                    true
                }.getOrDefault(false)
                runCatching { muxer.release() }
                if (okRemux && outM4a.exists()) {
                    files.add(outM4a)
                    remuxNote = "Extracted audio track (${formatSize(outM4a.length())}). Gain re-encode requires project export."
                } else {
                    runCatching { if (outM4a.exists()) outM4a.delete() }
                }
            }
            val lines = listOf(
                "Codec: $mime · $sampleRate Hz · $channels ch · ${durationMs} ms",
                if (measured != null) {
                    String.format(Locale.ROOT, "Measured loudness: %.1f LUFS (sample window)", measuredUsed)
                } else {
                    "Measured loudness: decoder unavailable (using -18.0 LUFS reference)"
                },
                String.format(Locale.ROOT, "Target: %.1f LUFS · Gain: %+.1f dB (%.2fx linear)", targetLufs, deltaDb, gainLinear),
                remuxNote,
            )
            val reportFile = File(dir, "loudness_report_$tag.txt")
            reportFile.writeText(lines.joinToString("\n"))
            files.add(reportFile)
            SuiteToolResult(
                ok = true,
                summary = String.format(Locale.ROOT, "Gain %+.1f dB (%.2fx) for %.1f LUFS", deltaDb, gainLinear, targetLufs),
                files = files,
                details = lines,
            )
        } catch (t: Throwable) {
            SuiteToolResult(false, "Audio analysis failed: ${t.message ?: t::class.java.simpleName}")
        } finally {
            runCatching { ex.release() }
        }
    }

    fun runSpotCleaner(
        context: Context,
        uri: Uri,
        cxNorm: Float = 0.5f,
        cyNorm: Float = 0.5f,
        radiusNorm: Float = 0.08f,
    ): SuiteToolResult {
        val src = loadImageOrFirstFrame(context, uri, 2048)
            ?: return SuiteToolResult(false, "Could not load image or video frame.")
        return try {
            val out = src.copy(Bitmap.Config.ARGB_8888, true)
            val w = out.width
            val h = out.height
            val cx = (cxNorm.coerceIn(0f, 1f) * (w - 1)).roundToInt()
            val cy = (cyNorm.coerceIn(0f, 1f) * (h - 1)).roundToInt()
            val radius = max(6, (radiusNorm.coerceIn(0.01f, 0.4f) * min(w, h)).roundToInt())
            val samples = 24
            var avgR = 0.0
            var avgG = 0.0
            var avgB = 0.0
            var cnt = 0
            val ringRadius = radius + max(3, radius / 4)
            for (i in 0 until samples) {
                val angle = (2.0 * Math.PI * i) / samples
                val sx = (cx + cos(angle) * ringRadius).roundToInt().coerceIn(0, w - 1)
                val sy = (cy + sin(angle) * ringRadius).roundToInt().coerceIn(0, h - 1)
                val p = src.getPixel(sx, sy)
                avgR += (p shr 16) and 0xFF
                avgG += (p shr 8) and 0xFF
                avgB += p and 0xFF
                cnt++
            }
            val baseR = avgR / cnt
            val baseG = avgG / cnt
            val baseB = avgB / cnt
            val yMin = (cy - radius).coerceAtLeast(0)
            val yMax = (cy + radius).coerceAtMost(h - 1)
            val xMin = (cx - radius).coerceAtLeast(0)
            val xMax = (cx + radius).coerceAtMost(w - 1)
            for (y in yMin..yMax) {
                for (x in xMin..xMax) {
                    val dx = (x - cx).toFloat()
                    val dy = (y - cy).toFloat()
                    val dist = sqrt(dx * dx + dy * dy)
                    if (dist <= radius) {
                        val edgeX = (cx + if (dist > 0.001f) (dx / dist) * ringRadius else 0f).roundToInt().coerceIn(0, w - 1)
                        val edgeY = (cy + if (dist > 0.001f) (dy / dist) * ringRadius else 0f).roundToInt().coerceIn(0, h - 1)
                        val edgeP = src.getPixel(edgeX, edgeY)
                        val er = ((edgeP shr 16) and 0xFF).toDouble()
                        val eg = ((edgeP shr 8) and 0xFF).toDouble()
                        val eb = (edgeP and 0xFF).toDouble()
                        val tNorm = (dist / radius).toDouble()
                        val healR = baseR * (1.0 - tNorm) + er * tNorm
                        val healG = baseG * (1.0 - tNorm) + eg * tNorm
                        val healB = baseB * (1.0 - tNorm) + eb * tNorm
                        val orig = src.getPixel(x, y)
                        val feather = if (tNorm > 0.72) (1.0 - (tNorm - 0.72) / 0.28) else 1.0
                        val nr = (((orig shr 16) and 0xFF) * (1.0 - feather) + healR * feather).roundToInt().coerceIn(0, 255)
                        val ng = (((orig shr 8) and 0xFF) * (1.0 - feather) + healG * feather).roundToInt().coerceIn(0, 255)
                        val nb = ((orig and 0xFF) * (1.0 - feather) + healB * feather).roundToInt().coerceIn(0, 255)
                        out.setPixel(x, y, Color.argb(Color.alpha(orig), nr, ng, nb))
                    }
                }
            }
            val file = File(outputDir(context), "cleaned_${timestampTag()}.png")
            val wrote = saveBitmap(out, file, "png", 100)
            out.recycle()
            if (!wrote || !file.exists()) {
                SuiteToolResult(false, "Failed to save cleaned PNG.")
            } else {
                SuiteToolResult(
                    ok = true,
                    summary = "Healed spot region (${radius * 2}px diameter)",
                    files = listOf(file),
                    details = listOf(
                        "Center: (${String.format(Locale.ROOT, "%.0f%%, %.0f%%", cxNorm * 100f, cyNorm * 100f)})",
                        "Size: ${formatSize(file.length())}",
                    ),
                )
            }
        } catch (t: Throwable) {
            SuiteToolResult(false, "Spot cleaner failed: ${t.message ?: t::class.java.simpleName}")
        } finally {
            src.recycle()
        }
    }

    fun runSpeedReverser(
        context: Context,
        uri: Uri,
        speedFactor: Float = 0.5f,
    ): SuiteToolResult {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            if (durationMs <= 0L) {
                return SuiteToolResult(false, "Could not read video duration.")
            }
            val reversed = speedFactor < 0f
            val absSpeed = abs(speedFactor).coerceIn(0.1f, 8f)
            val outDurMs = (durationMs / absSpeed).roundToInt()
            val frameCount = 8
            val rawFrames = mutableListOf<Bitmap>()
            val indices = if (reversed) (frameCount - 1 downTo 0).toList() else (0 until frameCount).toList()
            for (idx in indices) {
                val tMs = if (frameCount == 1) 0L else (durationMs * idx) / (frameCount - 1)
                val bmp = retriever.getFrameAtTime(tMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                    ?: retriever.getFrameAtTime(tMs * 1000L, MediaMetadataRetriever.OPTION_CLOSEST)
                if (bmp != null) rawFrames.add(bmp)
            }
            if (rawFrames.isEmpty()) {
                return SuiteToolResult(false, "Could not decode preview frames from video.")
            }
            val cols = 4
            val rows = ceil(rawFrames.size / cols.toFloat()).toInt()
            val tileW = 280
            val tileH = max(120, (tileW * (rawFrames.first().height.toFloat() / max(1, rawFrames.first().width))).roundToInt())
            val headerH = 56
            val out = Bitmap.createBitmap(cols * tileW, headerH + rows * tileH, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(out)
            canvas.drawColor(Color.rgb(20, 22, 28))
            val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.WHITE
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                textSize = 24f
            }
            val modeText = if (reversed) "REVERSE" else "SPEED"
            canvas.drawText(
                String.format(Locale.ROOT, "%s %.2fx · %d ms -> %d ms", modeText, absSpeed, durationMs, outDurMs),
                18f,
                36f,
                titlePaint,
            )
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            rawFrames.forEachIndexed { idx, bmp ->
                val c = idx % cols
                val r = idx / cols
                val dst = Rect(c * tileW, headerH + r * tileH, (c + 1) * tileW, headerH + (r + 1) * tileH)
                canvas.drawBitmap(bmp, null, dst, paint)
                bmp.recycle()
            }
            val stripFile = File(outputDir(context), "speed_strip_${timestampTag()}.png")
            val wrote = saveBitmap(out, stripFile, "png", 100)
            out.recycle()
            if (!wrote || !stripFile.exists()) {
                SuiteToolResult(false, "Failed to write preview strip PNG.")
            } else {
                SuiteToolResult(
                    ok = true,
                    summary = String.format(Locale.ROOT, "Saved %s %.2fx preview strip", modeText.lowercase(Locale.ROOT), absSpeed),
                    files = listOf(stripFile),
                    details = listOf(
                        "Source duration: ${durationMs} ms · Projected: ${outDurMs} ms",
                        "Full video re-encode requires project export.",
                        "Strip size: ${formatSize(stripFile.length())}",
                    ),
                )
            }
        } catch (t: Throwable) {
            SuiteToolResult(false, "Speed/reverse preview failed: ${t.message ?: t::class.java.simpleName}")
        } finally {
            runCatching { retriever.release() }
        }
    }
}
