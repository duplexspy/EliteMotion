package app.absentmotion.platform

import android.media.MediaMetadataRetriever
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import kotlin.math.roundToInt

object RotoFrameLoader {

    suspend fun loadFrameBitmap(
        context: Context,
        uriString: String?,
        timeMs: Long,
        isVideo: Boolean,
        maxDim: Int = 1080,
    ): Bitmap? = withContext(Dispatchers.IO) {
        val raw = uriString?.trim()
        if (raw.isNullOrEmpty()) return@withContext null
        try {
            if (isVideo) {
                loadVideoFrame(context, raw, timeMs, maxDim)
            } else {
                loadImageFrame(context, raw, maxDim)
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadVideoFrame(
        context: Context,
        uriString: String,
        timeMs: Long,
        maxDim: Int,
    ): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            val isSchemeUri = uriString.startsWith("content://") ||
                uriString.startsWith("file://") ||
                uriString.startsWith("android.resource://")
            if (isSchemeUri) {
                retriever.setDataSource(context, Uri.parse(uriString))
            } else {
                val file = File(uriString)
                if (file.exists()) {
                    retriever.setDataSource(file.absolutePath)
                } else {
                    retriever.setDataSource(context, Uri.parse(uriString))
                }
            }
            val timeUs = timeMs.coerceAtLeast(0L) * 1000L
            val frame = retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(timeUs, MediaMetadataRetriever.OPTION_CLOSEST)
                ?: retriever.frameAtTime
                ?: return null
            downscaleToMaxDim(frame, maxDim)
        } catch (_: Throwable) {
            null
        } finally {
            runCatching { retriever.release() }
        }
    }

    private fun loadImageFrame(
        context: Context,
        uriString: String,
        maxDim: Int,
    ): Bitmap? {
        val bounds = android.graphics.BitmapFactory.Options().apply {
            inJustDecodeBounds = true
        }
        openStream(context, uriString)?.use { stream ->
            android.graphics.BitmapFactory.decodeStream(stream, null, bounds)
        } ?: return null
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        if (maxDim > 0) {
            val largest = maxOf(bounds.outWidth, bounds.outHeight)
            while (largest / (sample * 2) >= maxDim) {
                sample *= 2
            }
        }

        val options = android.graphics.BitmapFactory.Options().apply {
            inSampleSize = sample
        }
        val decoded = openStream(context, uriString)?.use { stream ->
            android.graphics.BitmapFactory.decodeStream(stream, null, options)
        } ?: return null
        return downscaleToMaxDim(decoded, maxDim)
    }

    private fun openStream(context: Context, uriString: String): InputStream? {
        val isSchemeUri = uriString.startsWith("content://") ||
            uriString.startsWith("file://") ||
            uriString.startsWith("android.resource://")
        return if (isSchemeUri) {
            context.contentResolver.openInputStream(Uri.parse(uriString))
        } else {
            val file = File(uriString)
            if (file.exists()) {
                file.inputStream()
            } else {
                context.contentResolver.openInputStream(Uri.parse(uriString))
            }
        }
    }

    private fun downscaleToMaxDim(bitmap: Bitmap, maxDim: Int): Bitmap {
        if (maxDim <= 0) return bitmap
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= maxDim) return bitmap
        val scale = maxDim.toFloat() / largest.toFloat()
        val targetW = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val targetH = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val scaled = Bitmap.createScaledBitmap(bitmap, targetW, targetH, true)
        if (scaled !== bitmap) {
            bitmap.recycle()
        }
        return scaled
    }
}
