package app.absentmotion.ui.editor

import kotlin.math.abs
import kotlin.math.sqrt

data class NormRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
) {
    val width: Float get() = (right - left).coerceAtLeast(0f)
    val height: Float get() = (bottom - top).coerceAtLeast(0f)
    val isValid: Boolean get() =
        left.isFinite() && top.isFinite() && right.isFinite() && bottom.isFinite() &&
            left in 0f..1f && top in 0f..1f && right in 0f..1f && bottom in 0f..1f &&
            right >= left && bottom >= top

    fun clamped(): NormRect {
        val l = (if (left.isFinite()) left else 0f).coerceIn(0f, 1f)
        val t = (if (top.isFinite()) top else 0f).coerceIn(0f, 1f)
        val r = (if (right.isFinite()) right else 0f).coerceIn(l, 1f)
        val b = (if (bottom.isFinite()) bottom else 0f).coerceIn(t, 1f)
        return NormRect(l, t, r, b)
    }
}

data class NormLine(
    val x1: Float,
    val y1: Float,
    val x2: Float,
    val y2: Float,
) {
    val isValid: Boolean get() =
        x1.isFinite() && y1.isFinite() && x2.isFinite() && y2.isFinite() &&
            x1 in 0f..1f && y1 in 0f..1f && x2 in 0f..1f && y2 in 0f..1f

    fun clamped(): NormLine = NormLine(
        (if (x1.isFinite()) x1 else 0f).coerceIn(0f, 1f),
        (if (y1.isFinite()) y1 else 0f).coerceIn(0f, 1f),
        (if (x2.isFinite()) x2 else 0f).coerceIn(0f, 1f),
        (if (y2.isFinite()) y2 else 0f).coerceIn(0f, 1f),
    )
}

data class SafeZoneSpec(
    val covered: List<NormRect> = emptyList(),
    val outlines: List<NormRect> = emptyList(),
    val lines: List<NormLine> = emptyList(),
    val letterbox: List<NormRect> = emptyList(),
) {
    val isEmpty: Boolean get() = covered.isEmpty() && outlines.isEmpty() && lines.isEmpty() && letterbox.isEmpty()
}

data class CustomAspectRatio(
    val width: Float,
    val height: Float,
    val label: String = "",
) {
    val ratio: Float
        get() = if (width.isFinite() && height.isFinite() && width > 0f && height > 0f) {
            (width / height).takeIf { it.isFinite() && it > 0f } ?: 0f
        } else {
            0f
        }
}

enum class SafeZonePreset(val id: String, val label: String) {
    None("none", "None"),
    TikTok("tiktok", "TikTok"),
    InstagramReels("reels", "Instagram Reels"),
    YouTubeShorts("shorts", "YouTube Shorts"),
    Broadcast("broadcast", "Broadcast 90/80%"),
    RuleOfThirds("thirds", "Rule of Thirds"),
    GoldenRatio("golden", "Golden Ratio"),
    Crosshair("crosshair", "Center Crosshair"),
    CustomAspect("aspect", "Custom Aspect"),
}

val CommonAspectRatios: List<CustomAspectRatio> = listOf(
    CustomAspectRatio(16f, 9f, "16:9"),
    CustomAspectRatio(9f, 16f, "9:16"),
    CustomAspectRatio(4f, 5f, "4:5"),
    CustomAspectRatio(1f, 1f, "1:1"),
    CustomAspectRatio(4f, 3f, "4:3"),
    CustomAspectRatio(21f, 9f, "21:9"),
    CustomAspectRatio(2.39f, 1f, "2.39:1"),
)

private val GOLDEN_INV: Float = (2f / (1f + sqrt(5f)))
private val GOLDEN_COMP: Float = 1f - GOLDEN_INV

fun computeSafeZone(
    preset: SafeZonePreset,
    canvasWidth: Float,
    canvasHeight: Float,
    customAspect: CustomAspectRatio? = null,
): SafeZoneSpec {
    if (!canvasWidth.isFinite() || !canvasHeight.isFinite() || canvasWidth <= 0f || canvasHeight <= 0f) {
        return SafeZoneSpec()
    }
    val portrait = canvasHeight > canvasWidth
    return when (preset) {
        SafeZonePreset.None -> SafeZoneSpec()
        SafeZonePreset.TikTok -> socialMask(
            portrait = portrait,
            topPortrait = 0.11f,
            bottomPortrait = 0.78f,
            railLeftPortrait = 0.84f,
            railTopPortrait = 0.42f,
            topLandscape = 0.08f,
            bottomLandscape = 0.84f,
            railLeftLandscape = 0.90f,
        )
        SafeZonePreset.InstagramReels -> socialMask(
            portrait = portrait,
            topPortrait = 0.10f,
            bottomPortrait = 0.80f,
            railLeftPortrait = 0.85f,
            railTopPortrait = 0.50f,
            topLandscape = 0.08f,
            bottomLandscape = 0.84f,
            railLeftLandscape = 0.91f,
        )
        SafeZonePreset.YouTubeShorts -> socialMask(
            portrait = portrait,
            topPortrait = 0.12f,
            bottomPortrait = 0.76f,
            railLeftPortrait = 0.83f,
            railTopPortrait = 0.44f,
            topLandscape = 0.09f,
            bottomLandscape = 0.82f,
            railLeftLandscape = 0.90f,
        )
        SafeZonePreset.Broadcast -> SafeZoneSpec(
            outlines = listOf(insetRect(0.05f), insetRect(0.10f)),
        )
        SafeZonePreset.RuleOfThirds -> gridLines(1f / 3f, 2f / 3f)
        SafeZonePreset.GoldenRatio -> gridLines(GOLDEN_COMP, GOLDEN_INV)
        SafeZonePreset.Crosshair -> crosshairSpec(canvasWidth, canvasHeight)
        SafeZonePreset.CustomAspect -> {
            val target = customAspect?.ratio ?: 0f
            computeCustomAspectMask(canvasWidth, canvasHeight, target)
        }
    }
}

fun computeCustomAspectMask(
    canvasWidth: Float,
    canvasHeight: Float,
    targetAspect: Float,
): SafeZoneSpec {
    if (!canvasWidth.isFinite() || !canvasHeight.isFinite() || canvasWidth <= 0f || canvasHeight <= 0f) {
        return SafeZoneSpec()
    }
    if (!targetAspect.isFinite() || targetAspect <= 0f) {
        return SafeZoneSpec()
    }
    val canvasAspect = canvasWidth / canvasHeight
    if (!canvasAspect.isFinite() || canvasAspect <= 0f) {
        return SafeZoneSpec()
    }
    if (abs(targetAspect - canvasAspect) <= 1e-4f) {
        return SafeZoneSpec(outlines = listOf(NormRect(0f, 0f, 1f, 1f)))
    }
    return if (targetAspect > canvasAspect) {
        val innerHeight = (canvasAspect / targetAspect).coerceIn(0f, 1f)
        val bar = ((1f - innerHeight) * 0.5f).coerceIn(0f, 0.5f)
        val bottomStart = (1f - bar).coerceIn(bar, 1f)
        SafeZoneSpec(
            letterbox = listOf(
                NormRect(0f, 0f, 1f, bar),
                NormRect(0f, bottomStart, 1f, 1f),
            ),
            outlines = listOf(NormRect(0f, bar, 1f, bottomStart)),
        )
    } else {
        val innerWidth = (targetAspect / canvasAspect).coerceIn(0f, 1f)
        val bar = ((1f - innerWidth) * 0.5f).coerceIn(0f, 0.5f)
        val rightStart = (1f - bar).coerceIn(bar, 1f)
        SafeZoneSpec(
            letterbox = listOf(
                NormRect(0f, 0f, bar, 1f),
                NormRect(rightStart, 0f, 1f, 1f),
            ),
            outlines = listOf(NormRect(bar, 0f, rightStart, 1f)),
        )
    }
}

private fun insetRect(share: Float): NormRect {
    val s = share.coerceIn(0f, 0.5f)
    return NormRect(s, s, 1f - s, 1f - s)
}

private fun gridLines(a: Float, b: Float): SafeZoneSpec {
    val lo = a.coerceIn(0f, 1f)
    val hi = b.coerceIn(0f, 1f)
    return SafeZoneSpec(
        lines = listOf(
            NormLine(lo, 0f, lo, 1f),
            NormLine(hi, 0f, hi, 1f),
            NormLine(0f, lo, 1f, lo),
            NormLine(0f, hi, 1f, hi),
        ),
    )
}

private fun crosshairSpec(canvasWidth: Float, canvasHeight: Float): SafeZoneSpec {
    val base = 0.06f
    val rx = if (canvasWidth >= canvasHeight) base * (canvasHeight / canvasWidth) else base
    val ry = if (canvasHeight > canvasWidth) base * (canvasWidth / canvasHeight) else base
    val cx = rx.coerceIn(0.01f, 0.25f)
    val cy = ry.coerceIn(0.01f, 0.25f)
    return SafeZoneSpec(
        lines = listOf(
            NormLine(0.5f - cx, 0.5f, 0.5f + cx, 0.5f),
            NormLine(0.5f, 0.5f - cy, 0.5f, 0.5f + cy),
            NormLine(0.5f, 0f, 0.5f, 0.05f),
            NormLine(0.5f, 0.95f, 0.5f, 1f),
            NormLine(0f, 0.5f, 0.05f, 0.5f),
            NormLine(0.95f, 0.5f, 1f, 0.5f),
        ),
        outlines = listOf(
            NormRect(0.5f - cx * 0.5f, 0.5f - cy * 0.5f, 0.5f + cx * 0.5f, 0.5f + cy * 0.5f),
        ),
    )
}

private fun socialMask(
    portrait: Boolean,
    topPortrait: Float,
    bottomPortrait: Float,
    railLeftPortrait: Float,
    railTopPortrait: Float,
    topLandscape: Float,
    bottomLandscape: Float,
    railLeftLandscape: Float,
): SafeZoneSpec {
    return if (portrait) {
        SafeZoneSpec(
            covered = listOf(
                NormRect(0f, 0f, 1f, topPortrait),
                NormRect(0f, bottomPortrait, 1f, 1f),
                NormRect(railLeftPortrait, railTopPortrait, 1f, bottomPortrait),
            ).map { it.clamped() },
            outlines = listOf(NormRect(0.04f, topPortrait, railLeftPortrait, bottomPortrait).clamped()),
        )
    } else {
        SafeZoneSpec(
            covered = listOf(
                NormRect(0f, 0f, 1f, topLandscape),
                NormRect(0f, bottomLandscape, 1f, 1f),
                NormRect(railLeftLandscape, topLandscape, 1f, bottomLandscape),
            ).map { it.clamped() },
            outlines = listOf(NormRect(0.04f, topLandscape, railLeftLandscape, bottomLandscape).clamped()),
        )
    }
}
