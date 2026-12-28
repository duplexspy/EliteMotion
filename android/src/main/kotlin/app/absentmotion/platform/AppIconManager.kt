package app.absentmotion.platform

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import androidx.core.content.pm.ShortcutInfoCompat
import androidx.core.content.pm.ShortcutManagerCompat
import androidx.core.graphics.drawable.IconCompat
import app.absentmotion.library.APP_BRAND_NAME
import app.absentmotion.library.AppIconAliasPlan
import app.absentmotion.library.AppIconPreset
import app.absentmotion.library.BrandingConfig
import app.absentmotion.library.CustomLogoSpec
import app.absentmotion.library.LogoShape
import java.io.File
import java.io.FileOutputStream
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

object AppIconManager {
    private const val PREFS_NAME = "branding"
    private const val KEY_CONFIG = "branding_config_json"
    private const val BRANDING_DIR = "branding"
    private const val CUSTOM_LOGO_NAME = "custom_logo.png"
    private const val MAX_LOGO_SIZE = 512

    fun loadConfig(context: Context): BrandingConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_CONFIG, null)
        return BrandingConfig.decode(raw)
    }

    fun saveConfig(context: Context, config: BrandingConfig): BrandingConfig {
        val safe = config.validated()
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CONFIG, BrandingConfig.encode(safe)).apply()
        return safe
    }

    fun activePreset(context: Context): AppIconPreset = loadConfig(context).activePreset

    fun applyPreset(context: Context, preset: AppIconPreset, packageName: String = context.packageName): BrandingConfig {
        val plan = AppIconAliasPlan.forPreset(packageName, preset)
        val pm = context.packageManager
        runCatching {
            pm.setComponentEnabledSetting(
                ComponentName(context.packageName, plan.enableComponent),
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED,
                PackageManager.DONT_KILL_APP,
            )
        }
        for (component in plan.disableComponents) {
            runCatching {
                pm.setComponentEnabledSetting(
                    ComponentName(context.packageName, component),
                    PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                    PackageManager.DONT_KILL_APP,
                )
            }
        }
        val current = loadConfig(context)
        return saveConfig(context, current.copy(activePreset = preset))
    }

    fun customLogoFile(context: Context): File? {
        val file = File(File(context.filesDir, BRANDING_DIR), CUSTOM_LOGO_NAME)
        return file.takeIf { it.isFile && it.length() > 0L }
    }

    fun saveCustomLogo(context: Context, uri: Uri, spec: CustomLogoSpec? = null): CustomLogoSpec? {
        val decoded = decodeSampledSquareSource(context, uri, MAX_LOGO_SIZE * 2) ?: return null
        return try {
            saveCustomLogoBitmap(context, decoded, spec)
        } finally {
            if (!decoded.isRecycled) decoded.recycle()
        }
    }

    fun saveCustomLogoBitmap(context: Context, source: Bitmap, spec: CustomLogoSpec? = null): CustomLogoSpec? {
        val dir = File(context.filesDir, BRANDING_DIR)
        if (!dir.exists() && !dir.mkdirs()) return null
        val target = File(dir, CUSTOM_LOGO_NAME)
        val temp = File(dir, "$CUSTOM_LOGO_NAME.tmp")
        val square = cropAndScaleSquare(source, MAX_LOGO_SIZE)
        val written = try {
            FileOutputStream(temp).use { out ->
                square.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
        } catch (_: Exception) {
            temp.delete()
            return null
        } finally {
            if (square !== source && !square.isRecycled) square.recycle()
        }
        if (!written) {
            temp.delete()
            return null
        }
        if (target.exists() && !target.delete()) {
            temp.delete()
            return null
        }
        if (!temp.renameTo(target)) {
            temp.delete()
            return null
        }
        val current = loadConfig(context)
        val relativePath = "$BRANDING_DIR/$CUSTOM_LOGO_NAME"
        val resolved = (spec ?: current.customLogo)?.copy(path = relativePath)
            ?: CustomLogoSpec(
                path = relativePath,
                label = current.displayLabel,
            )
        val safeSpec = resolved.validated() ?: return null
        saveConfig(context, current.copy(activePreset = AppIconPreset.CUSTOM, customLogo = safeSpec))
        return safeSpec
    }

    fun loadCustomLogoBitmap(context: Context): Bitmap? {
        val file = customLogoFile(context) ?: return null
        return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
    }

    fun clearCustomLogo(context: Context): BrandingConfig {
        val file = File(File(context.filesDir, BRANDING_DIR), CUSTOM_LOGO_NAME)
        if (file.exists()) file.delete()
        val current = loadConfig(context)
        val nextPreset = if (current.activePreset == AppIconPreset.CUSTOM) AppIconPreset.ELITE_BADGE else current.activePreset
        return saveConfig(context, current.copy(activePreset = nextPreset, customLogo = null))
    }

    fun resetToDefault(context: Context): BrandingConfig {
        val file = File(File(context.filesDir, BRANDING_DIR), CUSTOM_LOGO_NAME)
        if (file.exists()) file.delete()
        saveConfig(context, BrandingConfig())
        return applyPreset(context, AppIconPreset.ELITE_BADGE)
    }

    fun canPinShortcuts(context: Context): Boolean =
        runCatching { ShortcutManagerCompat.isRequestPinShortcutSupported(context) }.getOrDefault(false)

    fun pinCustomShortcut(
        context: Context,
        label: String,
        bitmap: Bitmap,
        shape: LogoShape = LogoShape.SHIELD,
        paddingFraction: Float = BrandingConfig.DEFAULT_PADDING,
        tintHex: String? = null,
    ): Boolean {
        if (!canPinShortcuts(context)) return false
        val safeLabel = BrandingConfig.sanitizeLabel(label, APP_BRAND_NAME)
        val safeSpec = CustomLogoSpec(
            path = "$BRANDING_DIR/$CUSTOM_LOGO_NAME",
            label = safeLabel,
            cornerShape = shape,
            paddingFraction = BrandingConfig.clampPadding(paddingFraction),
            tintHex = BrandingConfig.normalizeHex(tintHex),
        )
        val iconBitmap = renderShapedLogoBitmap(bitmap, safeSpec, 256)
        val launchIntent = (context.packageManager.getLaunchIntentForPackage(context.packageName)
            ?: Intent(Intent.ACTION_MAIN).apply {
                addCategory(Intent.CATEGORY_LAUNCHER)
                setPackage(context.packageName)
            }).apply {
            action = Intent.ACTION_MAIN
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val shortcutId = "elite_custom_${safeLabel.hashCode().toUInt()}_${shape.id}_${System.currentTimeMillis() / 1000L}"
        val info = ShortcutInfoCompat.Builder(context, shortcutId)
            .setShortLabel(safeLabel)
            .setLongLabel(safeLabel)
            .setIcon(IconCompat.createWithBitmap(iconBitmap))
            .setIntent(launchIntent)
            .build()
        return runCatching { ShortcutManagerCompat.requestPinShortcut(context, info, null) }.getOrDefault(false)
    }

    fun renderShapedLogoBitmap(source: Bitmap, spec: CustomLogoSpec, sizePx: Int = MAX_LOGO_SIZE): Bitmap {
        val side = sizePx.coerceIn(64, MAX_LOGO_SIZE)
        val output = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val clipPath = buildShapePath(spec.cornerShape, side.toFloat())
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.parseColor("#0B0D12")
            style = Paint.Style.FILL
        }
        canvas.drawPath(clipPath, bgPaint)
        canvas.save()
        canvas.clipPath(clipPath)
        val pad = side * BrandingConfig.clampPadding(spec.paddingFraction)
        val inner = (side - pad * 2f).coerceAtLeast(1f)
        val square = cropAndScaleSquare(source, inner.roundToInt().coerceAtLeast(1))
        val dest = RectF(pad, pad, pad + inner, pad + inner)
        val bmpPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        val normalizedTint = BrandingConfig.normalizeHex(spec.tintHex)
        if (normalizedTint != null) {
            runCatching { android.graphics.Color.parseColor(normalizedTint) }.getOrNull()?.let { colorInt ->
                bmpPaint.colorFilter = PorterDuffColorFilter(colorInt, PorterDuff.Mode.SRC_ATOP)
            }
        }
        canvas.drawBitmap(square, null, dest, bmpPaint)
        if (square !== source && !square.isRecycled) square.recycle()
        canvas.restore()
        return output
    }

    private fun decodeSampledSquareSource(context: Context, uri: Uri, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val probed = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
                true
            } ?: false
        }.getOrDefault(false)
        if (!probed || bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sampleSize = 1
        while (bounds.outWidth / sampleSize > maxDim || bounds.outHeight / sampleSize > maxDim) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = sampleSize
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }.getOrNull()
    }

    private fun cropAndScaleSquare(source: Bitmap, maxSide: Int): Bitmap {
        val side = min(source.width, source.height).coerceAtLeast(1)
        val left = ((source.width - side) / 2).coerceAtLeast(0)
        val top = ((source.height - side) / 2).coerceAtLeast(0)
        val target = min(side, maxSide.coerceAtLeast(1))
        val output = Bitmap.createBitmap(target, target, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val srcRect = Rect(left, top, left + side, top + side)
        val dstRect = Rect(0, 0, target, target)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(source, srcRect, dstRect, paint)
        return output
    }

    private fun buildShapePath(shape: LogoShape, size: Float): Path {
        val path = Path()
        val half = size / 2f
        when (shape) {
            LogoShape.SQUARE -> {
                val r = size * 0.14f
                path.addRoundRect(RectF(0f, 0f, size, size), r, r, Path.Direction.CW)
            }
            LogoShape.SQUIRCLE -> {
                val r = size * 0.28f
                path.addRoundRect(RectF(0f, 0f, size, size), r, r, Path.Direction.CW)
            }
            LogoShape.CIRCLE -> {
                path.addCircle(half, half, half, Path.Direction.CW)
            }
            LogoShape.HEXAGON -> {
                val radius = half * 0.98f
                for (i in 0 until 6) {
                    val angle = Math.toRadians((60.0 * i) - 90.0)
                    val x = half + (radius * cos(angle)).toFloat()
                    val y = half + (radius * sin(angle)).toFloat()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
            }
            LogoShape.SHIELD -> {
                path.moveTo(size * 0.50f, size * 0.04f)
                path.lineTo(size * 0.92f, size * 0.18f)
                path.lineTo(size * 0.87f, size * 0.63f)
                path.lineTo(size * 0.50f, size * 0.96f)
                path.lineTo(size * 0.13f, size * 0.63f)
                path.lineTo(size * 0.08f, size * 0.18f)
                path.close()
            }
        }
        return path
    }
}
