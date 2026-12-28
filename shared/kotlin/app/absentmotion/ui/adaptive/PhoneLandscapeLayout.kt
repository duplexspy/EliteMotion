package app.absentmotion.ui.adaptive

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import app.absentmotion.ui.theme.Am

enum class EditorLayoutMode {
    Portrait,
    PhoneLandscape,
    Desktop,
}

data class PhoneLandscapeMetrics(
    val mode: EditorLayoutMode,
    val previewFraction: Float,
    val timelineFraction: Float,
    val compactChrome: Boolean,
)

object PhoneLandscape {
    const val MIN_WIDE_DP = 560
    const val MAX_COMPACT_HEIGHT_DP = 559
    const val MIN_ASPECT_RATIO = 1.25f

    fun isPhoneLandscape(widthDp: Int, heightDp: Int): Boolean {
        if (widthDp <= 0 || heightDp <= 0) return false
        if (widthDp <= heightDp) return false
        if (widthDp < MIN_WIDE_DP || heightDp > MAX_COMPACT_HEIGHT_DP) return false
        return widthDp.toFloat() / heightDp.toFloat() >= MIN_ASPECT_RATIO
    }

    fun classify(widthDp: Int, heightDp: Int, desktop: Boolean = false): EditorLayoutMode = when {
        desktop -> EditorLayoutMode.Desktop
        isPhoneLandscape(widthDp, heightDp) -> EditorLayoutMode.PhoneLandscape
        else -> EditorLayoutMode.Portrait
    }

    fun metrics(widthDp: Int, heightDp: Int, desktop: Boolean = false): PhoneLandscapeMetrics {
        val mode = classify(widthDp, heightDp, desktop)
        return when (mode) {
            EditorLayoutMode.PhoneLandscape -> {
                val preview = if (widthDp >= 760) 0.44f else 0.46f
                PhoneLandscapeMetrics(mode, preview, 1f - preview, compactChrome = true)
            }
            EditorLayoutMode.Desktop -> PhoneLandscapeMetrics(mode, 0.56f, 0.44f, compactChrome = false)
            EditorLayoutMode.Portrait -> PhoneLandscapeMetrics(mode, 0.5f, 0.5f, compactChrome = false)
        }
    }
}

@Composable
fun isPhoneLandscapeLayout(): Boolean {
    val screen = LocalConfiguration.current
    return PhoneLandscape.isPhoneLandscape(screen.screenWidthDp, screen.screenHeightDp)
}

@Composable
fun PhoneLandscapeLayout(
    preview: @Composable () -> Unit,
    timeline: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    topBar: (@Composable () -> Unit)? = null,
    sideRail: (@Composable () -> Unit)? = null,
) {
    val screen = LocalConfiguration.current
    val layout = PhoneLandscape.metrics(screen.screenWidthDp, screen.screenHeightDp, desktop = deskLayout)
    Column(
        modifier
            .fillMaxSize()
            .background(Am.PreviewBg)
            .systemBarsPadding(),
    ) {
        if (topBar != null) {
            Box(Modifier.fillMaxWidth().background(Am.TopBar)) { topBar() }
            Box(Modifier.fillMaxWidth().height(1.dp).background(Am.Line))
        }
        Row(Modifier.fillMaxWidth().weight(1f)) {
            if (sideRail != null) {
                Box(Modifier.fillMaxHeight().background(Am.Panel)) { sideRail() }
                Box(Modifier.fillMaxHeight().width(1.dp).background(Am.Line))
            }
            Box(Modifier.fillMaxHeight().weight(layout.previewFraction).background(Am.PreviewBg)) {
                preview()
            }
            Box(Modifier.fillMaxHeight().width(1.dp).background(Am.Line))
            Box(Modifier.fillMaxHeight().weight(layout.timelineFraction).background(Am.TimelineBg)) {
                timeline()
            }
        }
    }
}
