package app.absentmotion.ui.home

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import app.absentmotion.ui.AppDialog
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.i18n.currentLanguage
import app.absentmotion.library.APP_BRAND_NAME
import app.absentmotion.library.AppIconPreset
import app.absentmotion.library.AppSettings
import app.absentmotion.library.BackupMode
import app.absentmotion.library.BrandingConfig
import app.absentmotion.library.CloudBackupSettings
import app.absentmotion.library.CustomLogoSpec
import app.absentmotion.mcp.McpAuth
import app.absentmotion.mcp.McpCommandLogEntry
import app.absentmotion.mcp.McpProtocolConstants
import app.absentmotion.mcp.McpServerConfig
import app.absentmotion.platform.ActivityResultContracts
import app.absentmotion.platform.BackHandler
import app.absentmotion.platform.Bitmap
import app.absentmotion.platform.BitmapFactory
import app.absentmotion.platform.GoogleDriveBackup
import app.absentmotion.platform.LocalContext
import app.absentmotion.platform.Toast
import app.absentmotion.platform.Uri
import app.absentmotion.platform.asImageBitmap
import app.absentmotion.platform.rememberLauncherForActivityResult
import app.absentmotion.tools.PyEngine
import app.absentmotion.tools.custom.ToolsChanged
import app.absentmotion.ui.adaptive.AppLogo
import app.absentmotion.ui.adaptive.LayoutConfig
import app.absentmotion.ui.adaptive.LayoutStore
import app.absentmotion.ui.adaptive.TimelineConfig
import app.absentmotion.ui.adaptive.TimelineConfigStore
import app.absentmotion.ui.editor.LayoutCustomizerSheet
import app.absentmotion.ui.editor.TimelineCustomizerSheet
import app.absentmotion.ui.theme.Am
import app.absentmotion.ui.theme.presence
import app.absentmotion.ui.vfx.VfxCacheStatus
import app.absentmotion.ui.vfx.VfxEditorScreen
import app.absentmotion.ui.vfx.VfxEditorState
import app.absentmotion.ui.vfx.VfxEmitterKind
import app.absentmotion.ui.vfx.VfxPresetItem
import app.absentmotion.ui.vfx.VfxQualityTier
import app.absentmotion.vfx.EmitterConfig
import app.absentmotion.vfx.EmitterType
import app.absentmotion.vfx.ParticleProperties
import app.absentmotion.vfx.PhysicsPipelineStepHook
import app.absentmotion.vfx.Vec3
import app.absentmotion.vfx.VfxColorStop
import app.absentmotion.vfx.VfxEngine
import app.absentmotion.vfx.VfxEngineBridge
import app.absentmotion.vfx.VfxPresets
import app.absentmotion.vfx.VfxQualityProfile
import app.absentmotion.vfx.VfxSimulationConfig
import app.absentmotion.vfx.physics.ForceParams
import app.absentmotion.vfx.physics.PhysicsPipeline
import app.absentmotion.vfx.physics.PipelineConfig
import app.absentmotion.vfx.physics.PlaneCollider
import app.absentmotion.vfx.physics.QualityTier
import app.absentmotion.vfx.physics.SphereCollider
import app.absentmotion.vfx.physics.WindConfig
import app.absentmotion.vfx.physics.WindMode
import java.io.File
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

private val iconPaths = mapOf(
    "palette" to "M12.5,6.5a1.0,1.0 0 1,0 2.0,0a1.0,1.0 0 1,0 -2.0,0 M16.5,10.5a1.0,1.0 0 1,0 2.0,0a1.0,1.0 0 1,0 -2.0,0 M7.5,7.5a1.0,1.0 0 1,0 2.0,0a1.0,1.0 0 1,0 -2.0,0 M5.5,12.5a1.0,1.0 0 1,0 2.0,0a1.0,1.0 0 1,0 -2.0,0 M12 2a10 10 0 0 0 0 20c1.1 0 2-.9 2-2 0-.5-.2-1-.5-1.3-.3-.4-.5-.8-.5-1.3 0-1.1.9-2 2-2h2.4a4.6 4.6 0 0 0 4.6-4.6C22 6 17.5 2 12 2z",
    "editor" to "M3.0,6.0a3.0,3.0 0 1,0 6.0,0a3.0,3.0 0 1,0 -6.0,0 M3.0,18.0a3.0,3.0 0 1,0 6.0,0a3.0,3.0 0 1,0 -6.0,0 M20 4 8.1 15.9M14.5 14.5 20 20M8.1 8.1 12 12",
    "play" to "M7 4l13 8-13 8z",
    "folder" to "M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z",
    "ai" to "M12 3l1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9zM19 16l.8 2.2L22 19l-2.2.8L19 22l-.8-2.2L16 19l2.2-.8z",
    "tools" to "M4.5,3.0h4.0a1.5,1.5 0 0 1 1.5,1.5v4.0a1.5,1.5 0 0 1 -1.5,1.5h-4.0a1.5,1.5 0 0 1 -1.5,-1.5v-4.0a1.5,1.5 0 0 1 1.5,-1.5z M15.5,3.0h4.0a1.5,1.5 0 0 1 1.5,1.5v4.0a1.5,1.5 0 0 1 -1.5,1.5h-4.0a1.5,1.5 0 0 1 -1.5,-1.5v-4.0a1.5,1.5 0 0 1 1.5,-1.5z M4.5,14.0h4.0a1.5,1.5 0 0 1 1.5,1.5v4.0a1.5,1.5 0 0 1 -1.5,1.5h-4.0a1.5,1.5 0 0 1 -1.5,-1.5v-4.0a1.5,1.5 0 0 1 1.5,-1.5z M15.5,14.0h4.0a1.5,1.5 0 0 1 1.5,1.5v4.0a1.5,1.5 0 0 1 -1.5,1.5h-4.0a1.5,1.5 0 0 1 -1.5,-1.5v-4.0a1.5,1.5 0 0 1 1.5,-1.5z",
    "backup" to "M20 16.5A4.5 4.5 0 0 0 17.5 8H16A6 6 0 1 0 4 14.3 M12 12v8M9 15l3-3 3 3",
    "globe" to "M3.0,12.0a9.0,9.0 0 1,0 18.0,0a9.0,9.0 0 1,0 -18.0,0 M3 12h18M12 3a14 14 0 0 1 0 18M12 3a14 14 0 0 0 0 18",
    "help" to "M3.0,12.0a9.0,9.0 0 1,0 18.0,0a9.0,9.0 0 1,0 -18.0,0 M9.5 9.5a2.5 2.5 0 1 1 3.5 2.3c-.7.4-1 1-1 1.7M12 17h.01",
    "info" to "M3.0,12.0a9.0,9.0 0 1,0 18.0,0a9.0,9.0 0 1,0 -18.0,0 M12 11v6M12 7.5h.01",
    "chev" to "M9 6l6 6-6 6",
    "back" to "M19 12H5M11 6l-6 6 6 6",
    "alert" to "M12 8v5M12 16h.01 M10.3 3.9L2.4 18a2 2 0 0 0 1.7 3h15.8a2 2 0 0 0 1.7-3L13.7 3.9a2 2 0 0 0-3.4 0z",
    "bulb" to "M9 18h6M10 21h4M12 3a6 6 0 0 0-3.5 10.9c.6.5 1 1.2 1 2.1h5c0-.9.4-1.6 1-2.1A6 6 0 0 0 12 3z",
    "chat" to "M21 12a8 8 0 0 1-11.6 7.1L4 20l1-4.6A8 8 0 1 1 21 12z",
    "flag" to "M5 21V4M5 4h11l-2 4 2 4H5",
)

private val icons = HashMap<String, ImageVector>()

internal fun icon(name: String): ImageVector = icons.getOrPut(name) {
    ImageVector.Builder(name, 24.dp, 24.dp, 24f, 24f, autoMirror = name == "chev" || name == "back").addPath(
        pathData = addPathNodes(iconPaths.getValue(name)), fill = null, stroke = SolidColor(Color.White),
        strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round,
    ).build()
}

internal enum class SettingsSection(@StringRes val title: Int, @StringRes val summary: Int, val icon: String, val tint: Color) {
    Customization(R.string.settings_section_customization, R.string.settings_summary_customization, "palette", Color(0xFFDB5322)),
    Editor(R.string.settings_group_editor, R.string.settings_summary_editor, "editor", Color(0xFF3B82F6)),
    Playback(R.string.settings_group_playback, R.string.settings_summary_playback, "play", Color(0xFF22A06B)),
    Projects(R.string.settings_group_projects, R.string.settings_summary_projects, "folder", Color(0xFFD98A0B)),
    Ai(R.string.settings_section_ai, R.string.settings_summary_ai, "ai", Color(0xFF8B5CF6)),
    Backup(R.string.settings_group_backup, R.string.settings_summary_backup, "backup", Color(0xFF6366F1)),
    Tools(R.string.home_tab_tools, R.string.settings_summary_tools, "tools", Color(0xFF0EA5A5)),
    Language(R.string.settings_language, 0, "globe", Color(0xFFE0508F)),
    Help(R.string.settings_help, R.string.settings_summary_help, "help", Color(0xFF64748B)),
    Advanced(R.string.settings_section_advanced, R.string.settings_summary_advanced, "alert", Color(0xFFE0A100)),
}

private val Ease = tween<Float>(280, easing = FastOutSlowInEasing)

@Composable
internal fun SettingsPage(settings: AppSettings, onRestored: () -> Unit, onClose: () -> Unit) {
    var open by remember { mutableStateOf<SettingsSection?>(HomeChrome.settingsSection) }
    LaunchedEffect(HomeChrome.settingsSection) {
        HomeChrome.settingsSection?.let { open = it; HomeChrome.settingsSection = null }
    }
    var about by remember { mutableStateOf(false) }
    var help by remember { mutableStateOf(false) }
    var crashLogs by remember { mutableStateOf(false) }
    var language by remember { mutableStateOf(false) }
    var demoNote by remember { mutableStateOf(false) }
    var whatsNew by remember { mutableStateOf(false) }
    var tools by remember { mutableStateOf(false) }
    var mcpOpen by remember { mutableStateOf(false) }
    var appIconOpen by remember { mutableStateOf(false) }
    var layoutOpen by remember { mutableStateOf(false) }
    var timelineOpen by remember { mutableStateOf(false) }
    var vfxOpen by remember { mutableStateOf(false) }
    val mainScroll = rememberScrollState()
    BackHandler { if (open != null) open = null else onClose() }
    fun choose(section: SettingsSection) {
        when (section) {
            SettingsSection.Tools -> tools = true
            SettingsSection.Language -> language = true
            else -> open = section
        }
    }
    app.absentmotion.ui.editor.panels.NativeOverlayLayer {
        Box(Modifier.fillMaxSize().presence(slideX = 0.22f).background(Am.HomeBg).clickable(interactionSource = null, indication = null) {}.systemBarsPadding(), contentAlignment = Alignment.TopCenter) {
            androidx.compose.runtime.CompositionLocalProvider(LocalSettingsBubble provides true) {
                Box(Modifier.widthIn(max = 640.dp).fillMaxSize()) {
                    AnimatedContent(open, transitionSpec = {
                        val forward = targetState != null
                        (slideInHorizontally(tween(300, easing = FastOutSlowInEasing)) { if (forward) it / 5 else -it / 5 } + fadeIn(tween(240, 60))) togetherWith
                            (slideOutHorizontally(tween(300, easing = FastOutSlowInEasing)) { if (forward) -it / 5 else it / 5 } + fadeOut(tween(160)))
                    }, label = "settings") { page ->
                        if (page == null) Main(settings, mainScroll, ::choose, { whatsNew = true }, { about = true }, { crashLogs = true }, onClose)
                        else Page(
                            section = page,
                            settings = settings,
                            onRestored = onRestored,
                            onHelp = { help = true },
                            onDemoMode = { demoNote = it },
                            onOpenMcp = { mcpOpen = true },
                            onOpenAppIcon = { appIconOpen = true },
                            onOpenLayout = { layoutOpen = true },
                            onOpenTimeline = { timelineOpen = true },
                            onOpenVfx = { vfxOpen = true },
                            onBack = { open = null },
                        )
                    }
                }
            }
        }
        if (language) app.absentmotion.ui.editor.panels.NativeOverlayLayer { app.absentmotion.ui.onboarding.LanguageDialog { language = false } }
        if (tools) app.absentmotion.ui.editor.panels.NativeOverlayLayer { CustomizeToolsSheet(settings) { tools = false } }
        if (mcpOpen) app.absentmotion.ui.editor.panels.NativeOverlayLayer { McpSettingsHost { mcpOpen = false } }
        if (appIconOpen) app.absentmotion.ui.editor.panels.NativeOverlayLayer { AppIconSettingsHost { appIconOpen = false } }
        if (layoutOpen) app.absentmotion.ui.editor.panels.NativeOverlayLayer { LayoutCustomizerHost(settings) { layoutOpen = false } }
        if (timelineOpen) app.absentmotion.ui.editor.panels.NativeOverlayLayer { TimelineCustomizerHost { timelineOpen = false } }
        if (vfxOpen) app.absentmotion.ui.editor.panels.NativeOverlayLayer { VfxStudioHost { vfxOpen = false } }
        if (help) app.absentmotion.ui.editor.panels.NativeOverlayLayer { HelpScreen { help = false } }
        if (about) app.absentmotion.ui.editor.panels.NativeOverlayLayer { AboutScreen(settings) { about = false } }
        if (crashLogs) app.absentmotion.ui.editor.panels.NativeOverlayLayer { CrashLogsScreen { crashLogs = false } }
        if (whatsNew) CurrentWhatsNew(settings) { whatsNew = false }
        if (demoNote) AppDialog(
            onDismissRequest = { demoNote = false },
            title = { Text(stringResource(R.string.demo_mode_is_on), color = Am.Navy) },
            text = { Text(stringResource(R.string.the_media_picker_lists_only_albums), color = Am.Navy) },
            confirmButton = { DialogPill(stringResource(R.string.ok)) { demoNote = false } },
            containerColor = Am.Card,
        )
    }
}

@Composable
private fun Header(title: String, scroll: ScrollState, onBack: () -> Unit) {
    val lined by animateFloatAsState(if (scroll.value > 4) 1f else 0f, Ease, label = "line")
    Column {
        Box(Modifier.fillMaxWidth().height(60.dp).padding(horizontal = 14.dp), contentAlignment = Alignment.Center) {
            Box(
                Modifier.align(Alignment.CenterStart).size(40.dp).clip(CircleShape).background(Am.Card)
                    .border(1.dp, Am.HomeLine.copy(alpha = 0.55f), CircleShape).clickable(onClick = onBack),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon("back"), stringResource(R.string.home_back), Modifier.size(20.dp), tint = Am.HomeInk)
            }
            Text(title, Modifier.padding(horizontal = 56.dp), color = Am.HomeInk, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(Modifier.fillMaxWidth().height(1.dp).graphicsLayer { alpha = lined }.background(Am.HomeLine.copy(alpha = 0.6f)))
    }
}

@Composable
private fun Modifier.pressable(onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.97f else 1f, spring(dampingRatio = 0.7f, stiffness = 900f), label = "press")
    return this.graphicsLayer { scaleX = scale; scaleY = scale }.clickable(source, androidx.compose.foundation.LocalIndication.current, onClick = onClick)
}

@Composable
private fun Appear(index: Int, content: @Composable () -> Unit) {
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { delay(25L * index); shown.animateTo(1f, tween(320, easing = FastOutSlowInEasing)) }
    Box(Modifier.graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * 24.dp.toPx() }) { content() }
}

@Composable
private fun Badge(name: String, tint: Color, size: Int) {
    Box(Modifier.size(size.dp).clip(RoundedCornerShape((size * 0.3f).dp)).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        Icon(icon(name), null, Modifier.size((size * 0.52f).dp), tint = tint)
    }
}

@Composable
private fun summary(section: SettingsSection): String =
    if (section == SettingsSection.Language) currentLanguage(LocalContext.current).nativeName else stringResource(section.summary)

@Composable
private fun SettingsBubble(content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Am.Card)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(22.dp)),
    ) { content() }
}

@Composable
private fun BubbleDivider() {
    Box(Modifier.fillMaxWidth().padding(start = 66.dp, end = 16.dp).height(1.dp).background(Am.HomeLine.copy(alpha = 0.65f)))
}

@Composable
private fun Main(
    settings: AppSettings, scroll: ScrollState, onOpen: (SettingsSection) -> Unit, onWhatsNew: () -> Unit,
    onAbout: () -> Unit, onCrashLogs: () -> Unit, onClose: () -> Unit,
) {
    val primarySections = listOf(
        SettingsSection.Editor, SettingsSection.Playback, SettingsSection.Projects, SettingsSection.Ai,
        SettingsSection.Backup, SettingsSection.Tools, SettingsSection.Language, SettingsSection.Help,
        SettingsSection.Advanced,
    )
    Column(Modifier.fillMaxSize()) {
        Header(stringResource(R.string.settings), scroll, onClose)
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Appear(0) { AppCard(settings, onWhatsNew) }
            Appear(1) { WideTile(SettingsSection.Customization, swatches = true) { onOpen(SettingsSection.Customization) } }
            Appear(2) {
                SettingsBubble {
                    primarySections.forEachIndexed { idx, section ->
                        if (idx > 0) BubbleDivider()
                        SectionRow(section) { onOpen(section) }
                    }
                }
            }
            Appear(3) { Text(stringResource(R.string.settings_section_support), Modifier.padding(start = 8.dp, top = 4.dp), color = Am.HomeDim, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            Appear(4) { SupportCard(onCrashLogs, onAbout) }
        }
    }
}

@Composable
private fun AppCard(settings: AppSettings, onWhatsNew: () -> Unit) {
    val context = LocalContext.current
    val version = app.absentmotion.platform.appVersion().trim()
    val notes = remember { WhatsNewNotes.currentName(context) != null }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Am.Card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            AppLogo(56.dp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.app_name), color = Am.HomeInk, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                if (version.isNotEmpty()) Text(stringResource(R.string.about_version, version.keptLeftToRight()), color = Am.HomeDim, fontSize = 14.sp)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            CardButton(stringResource(R.string.update_check_now), Modifier.weight(1f), primary = true, busy = Updates.checking) { Updates.check(context, settings, manual = true) }
            if (notes) CardButton(stringResource(R.string.settings_whats_new), Modifier.weight(1f), primary = false, onClick = onWhatsNew)
        }
    }
}

@Composable
private fun CardButton(label: String, modifier: Modifier, primary: Boolean, busy: Boolean = false, onClick: () -> Unit) {
    Box(modifier.heightIn(min = 46.dp).clip(RoundedCornerShape(23.dp)).background(if (primary) Am.Navy else Am.HomePanel).pressable(onClick).padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center) {
        val ink = if (primary) Am.OnNavy else Am.HomeInk
        Text(label, Modifier.alpha(if (busy) 0f else 1f), color = ink, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, maxLines = 2,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (busy) CircularProgressIndicator(Modifier.size(18.dp), color = ink, strokeWidth = 2.dp)
    }
}

@Composable
private fun WideTile(section: SettingsSection, swatches: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(Am.Card)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(22.dp)).pressable(onClick).padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Badge(section.icon, section.tint, 40)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(section.title), color = Am.HomeInk, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
            Text(summary(section), color = Am.HomeDim, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (swatches) Row(Modifier.padding(end = 6.dp), horizontalArrangement = Arrangement.spacedBy((-6).dp)) {
            listOf(Am.Accent, Am.HomeAccent, Am.Navy, Am.TopBar).forEach { Box(Modifier.size(18.dp).clip(CircleShape).border(2.dp, Am.Card, CircleShape).background(it)) }
        }
        Icon(icon("chev"), null, Modifier.size(18.dp), tint = Am.HomeMid)
    }
}

@Composable
private fun SectionRow(section: SettingsSection, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Badge(section.icon, section.tint, 34)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(section.title), color = Am.HomeInk, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (section == SettingsSection.Language) Text(summary(section), color = Am.HomeDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Icon(icon("chev"), null, Modifier.size(18.dp), tint = Am.HomeMid)
    }
}

@Composable
private fun SupportCard(onCrashLogs: () -> Unit, onAbout: () -> Unit) {
    val links = LocalUriHandler.current
    val found = rememberReportLinks()
    val rows = listOf(
        Triple("flag", R.string.settings_report_issue, Color(0xFFE5484D)) to { runCatching { links.openUri(found.form) }; Unit },
        Triple("bulb", R.string.settings_suggest_feature, Color(0xFFE0A100)) to { runCatching { links.openUri(found.feature) }; Unit },
        Triple("chat", R.string.join_discord, Color(0xFF5865F2)) to { runCatching { links.openUri(found.discord) }; Unit },
        Triple("alert", R.string.crash_logs, Color(0xFF8A8F98)) to onCrashLogs,
    )
    SettingsBubble {
        rows.forEachIndexed { i, (row, action) ->
            val (name, label, tint) = row
            if (i > 0) BubbleDivider()
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(onClick = action).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Badge(name, tint, 34)
                Spacer(Modifier.width(14.dp))
                Text(stringResource(label), Modifier.weight(1f), color = Am.HomeInk, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                Icon(icon("chev"), null, Modifier.size(18.dp), tint = Am.HomeMid)
            }
        }
        BubbleDivider()
        Row(Modifier.fillMaxWidth().heightIn(min = 54.dp).clickable(onClick = onAbout).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Badge("info", Color(0xFF8A8F98), 34)
            Spacer(Modifier.width(14.dp))
            Text(stringResource(R.string.settings_about), Modifier.weight(1f), color = Am.HomeInk, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(app.absentmotion.platform.appVersion().trim(), color = Am.HomeDim, fontSize = 13.sp)
            Spacer(Modifier.width(6.dp))
            Icon(icon("chev"), null, Modifier.size(18.dp), tint = Am.HomeMid)
        }
    }
}

@Composable
private fun Page(
    section: SettingsSection,
    settings: AppSettings,
    onRestored: () -> Unit,
    onHelp: () -> Unit,
    onDemoMode: (Boolean) -> Unit,
    onOpenMcp: () -> Unit,
    onOpenAppIcon: () -> Unit,
    onOpenLayout: () -> Unit,
    onOpenTimeline: () -> Unit,
    onOpenVfx: () -> Unit,
    onBack: () -> Unit,
) {
    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize()) {
        Header(stringResource(section.title), scroll, onBack)
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = 16.dp).padding(top = 8.dp, bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Appear(0) {
                Row(Modifier.padding(horizontal = 6.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Badge(section.icon, section.tint, 38)
                    Spacer(Modifier.width(12.dp))
                    Text(summary(section), color = Am.HomeMid, fontSize = 14.sp)
                }
            }
            when (section) {
                SettingsSection.Customization -> {
                    Appear(1) { SettingsBubble { Column(Modifier.padding(vertical = 4.dp)) { CustomizationAppearanceRows(settings) } } }
                    Appear(2) { SettingsBubble { Column(Modifier.padding(vertical = 4.dp)) { CustomizationBehaviorRows(settings) } } }
                }
                SettingsSection.Editor -> {
                    Appear(1) { SettingsBubble { Column(Modifier.padding(vertical = 4.dp)) { EditorBehaviorRows(settings) } } }
                    Appear(2) { SettingsBubble { Column(Modifier.padding(vertical = 6.dp)) { EditorEmojiRow(settings) } } }
                    Appear(3) { SettingsBubble { Column(Modifier.padding(vertical = 4.dp)) { EditorNewRows(settings) } } }
                }
                SettingsSection.Playback -> {
                    Appear(1) { SettingsBubble { Column(Modifier.padding(vertical = 6.dp)) { PreviewRows(settings) } } }
                    Appear(2) { SettingsBubble { Column(Modifier.padding(vertical = 6.dp)) { PreviewCopyRows(settings) } } }
                }
                SettingsSection.Projects -> {
                    Appear(1) { SettingsBubble { Column(Modifier.padding(vertical = 4.dp)) { ProjectFileRows(settings) } } }
                    if (app.absentmotion.platform.PlatformFeatures.exportFolders) {
                        Appear(2) { SettingsBubble { Column(Modifier.padding(vertical = 4.dp)) { ExportFolderRows(settings) } } }
                    }
                    if (!app.absentmotion.ui.adaptive.deskLayout) {
                        Appear(3) { SettingsBubble { Column(Modifier.padding(vertical = 4.dp)) { MobileDataRow(settings) } } }
                    }
                    Appear(4) { SettingsBubble { Column(Modifier.padding(vertical = 4.dp)) { ProjectNewRows(settings) } } }
                }
                SettingsSection.Ai -> Appear(1) { SettingsBubble { Column(Modifier.padding(vertical = 6.dp)) { AiRows() } } }
                SettingsSection.Backup -> {
                    Appear(1) { SettingsBubble { Column(Modifier.padding(vertical = 6.dp)) { BackupRows(settings, onRestored) } } }
                    Appear(2) { GoogleDriveBackupCard() }
                }
                SettingsSection.Help -> Appear(1) {
                    SettingsBubble {
                        Column(Modifier.padding(vertical = 4.dp)) {
                            ActionRow(stringResource(R.string.settings_help), chevron = true, onClick = onHelp)
                            Divider(16.dp)
                            app.absentmotion.ui.tutorial.TutorialRows(settings)
                        }
                    }
                }
                SettingsSection.Advanced -> {
                    Appear(1) {
                        SettingsBubble {
                            Column(Modifier.padding(vertical = 4.dp)) {
                                SwitchRow(stringResource(R.string.update_check_on_open), settings.autoUpdateCheck, enabled = true) { settings.chooseUpdates(it) }
                            }
                        }
                    }
                    Appear(2) {
                        SettingsBubble {
                            Column(Modifier.padding(vertical = 6.dp)) {
                                PlaybackAdvancedRows(settings)
                            }
                        }
                    }
                    if (settings.demoModeShown || app.absentmotion.Tier.has(app.absentmotion.Feature.AiSmooth) || app.absentmotion.Tier.has(app.absentmotion.Feature.AiEnhance)) {
                        Appear(3) {
                            SettingsBubble {
                                Column(Modifier.padding(vertical = 4.dp)) {
                                    DemoModeRow(settings, onDemoMode)
                                    if (settings.demoModeShown) Divider(16.dp)
                                    AiGpuRow()
                                }
                            }
                        }
                    }
                    Appear(4) { CustomToolsSettingsCard(settings) }
                    Appear(5) { EliteMotionSettingsCard(onOpenMcp, onOpenAppIcon, onOpenLayout, onOpenTimeline, onOpenVfx) }
                }
                SettingsSection.Tools, SettingsSection.Language -> Unit
            }
        }
    }
}

@Composable
private fun GoogleDriveBackupCard() {
    val context = LocalContext.current
    var driveSettings by remember { mutableStateOf(GoogleDriveBackup.loadSettings(context)) }
    val archiveCount by produceState(0, driveSettings.keepVersions, driveSettings.enabled) {
        value = withContext(Dispatchers.IO) {
            runCatching { GoogleDriveBackup.listLocalArchives(context).size }.getOrDefault(0)
        }
    }
    fun update(next: CloudBackupSettings) {
        val safe = next.copy(keepVersions = next.keepVersions.coerceIn(1, 50))
        driveSettings = safe
        GoogleDriveBackup.saveSettings(context, safe)
    }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Google Drive Backup",
            Modifier.padding(start = 8.dp, top = 4.dp),
            color = Am.HomeDim,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        SettingsBubble {
            Column(Modifier.padding(vertical = 4.dp)) {
                SwitchRow("Enable Google Drive Backup", driveSettings.enabled, enabled = true) {
                    update(driveSettings.copy(enabled = it))
                }
                Divider(16.dp)
                SwitchRow("Wi-Fi only", driveSettings.wifiOnly, enabled = driveSettings.enabled) {
                    update(driveSettings.copy(wifiOnly = it))
                }
                Divider(16.dp)
                SwitchRow("Auto-backup on project close", driveSettings.autoBackupOnClose, enabled = driveSettings.enabled) {
                    update(driveSettings.copy(autoBackupOnClose = it))
                }
                Divider(16.dp)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Backup mode",
                        Modifier.weight(1f),
                        color = Am.HomeInk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        BackupMode.entries.forEach { mode ->
                            val selected = driveSettings.mode == mode
                            Box(
                                Modifier
                                    .alpha(if (driveSettings.enabled) 1f else 0.5f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(if (selected) Am.Accent else Am.Field)
                                    .clickable(enabled = driveSettings.enabled) {
                                        update(driveSettings.copy(mode = mode))
                                    }
                                    .padding(horizontal = 12.dp, vertical = 7.dp),
                            ) {
                                Text(
                                    mode.name,
                                    color = if (selected) Am.OnAccent else Am.OnDark,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
                Divider(16.dp)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Keep last versions",
                        Modifier.weight(1f),
                        color = Am.HomeInk,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Medium,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val canMinus = driveSettings.enabled && driveSettings.keepVersions > 1
                        val canPlus = driveSettings.enabled && driveSettings.keepVersions < 50
                        Box(
                            Modifier
                                .size(34.dp)
                                .alpha(if (canMinus) 1f else 0.45f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Am.Field)
                                .clickable(enabled = canMinus) {
                                    update(driveSettings.copy(keepVersions = driveSettings.keepVersions - 1))
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("-", color = Am.OnDark, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                        Text(
                            driveSettings.keepVersions.toString(),
                            Modifier.widthIn(min = 28.dp),
                            color = Am.HomeInk,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                        Box(
                            Modifier
                                .size(34.dp)
                                .alpha(if (canPlus) 1f else 0.45f)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Am.Field)
                                .clickable(enabled = canPlus) {
                                    update(driveSettings.copy(keepVersions = driveSettings.keepVersions + 1))
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            Text("+", color = Am.OnDark, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Am.Panel)
                        .border(1.dp, Am.Field, RoundedCornerShape(12.dp))
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "Scope: drive.file (${GoogleDriveBackup.DRIVE_FILE_SCOPE})",
                        color = Am.Accent,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(
                        "OAuth setup: register package app.elitemotion and your release SHA-1 fingerprint as documented in docs/SIGNING.md to sync with '${driveSettings.folderName}'.",
                        color = Am.OnDark.copy(alpha = 0.85f),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                    )
                    Text(
                        "Local staged archives: $archiveCount",
                        color = Am.OnDark,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomToolsSettingsCard(settings: AppSettings) {
    var confirmUnrestricted by remember { mutableStateOf(false) }
    val pythonReady by produceState(false) {
        value = withContext(Dispatchers.IO) { runCatching { PyEngine.isAvailable() }.getOrDefault(false) }
    }
    val master = settings.customToolsUnrestricted
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.ctool_settings_section),
            Modifier.padding(start = 8.dp, top = 4.dp),
            color = Am.HomeDim,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        SettingsBubble {
            Column(Modifier.padding(vertical = 4.dp)) {
                SwitchRow(stringResource(R.string.ctool_unrestricted_mode), master, enabled = true) { on ->
                    if (on) {
                        confirmUnrestricted = true
                    } else {
                        settings.customToolsUnrestricted = false
                        ToolsChanged.bump()
                    }
                }
                if (master) {
                    Text(
                        stringResource(R.string.ctool_unrestricted_active),
                        Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                        color = Color(0xFFD63A3A),
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                }
                Divider(16.dp)
                SwitchRow(stringResource(R.string.ctool_allow_unsigned), master || settings.customToolsAllowUnsigned, enabled = !master) {
                    settings.customToolsAllowUnsigned = it
                    ToolsChanged.bump()
                }
                Divider(16.dp)
                SwitchRow(stringResource(R.string.ctool_allow_any_files), master || settings.customToolsAllowAnyFiles, enabled = !master) {
                    settings.customToolsAllowAnyFiles = it
                    ToolsChanged.bump()
                }
                Divider(16.dp)
                SwitchRow(stringResource(R.string.ctool_allow_any_logo), master || settings.customToolsAllowAnyLogo, enabled = !master) {
                    settings.customToolsAllowAnyLogo = it
                    ToolsChanged.bump()
                }
                Divider(16.dp)
                SwitchRow(stringResource(R.string.ctool_allow_all_perms), master || settings.customToolsAllowAllPerms, enabled = !master) {
                    settings.customToolsAllowAllPerms = it
                    ToolsChanged.bump()
                }
                Divider(16.dp)
                SwitchRow(stringResource(R.string.ctool_allow_any_host), master || settings.customToolsAllowAnyHost, enabled = !master) {
                    settings.customToolsAllowAnyHost = it
                    ToolsChanged.bump()
                }
                Divider(16.dp)
                SwitchRow(stringResource(R.string.ctool_disable_rate_limits), master || settings.customToolsDisableRateLimits, enabled = !master) {
                    settings.customToolsDisableRateLimits = it
                    ToolsChanged.bump()
                }
                Divider(16.dp)
                SwitchRow(stringResource(R.string.ctool_js_unrestricted), master || settings.customToolsJsUnrestricted, enabled = !master) {
                    settings.customToolsJsUnrestricted = it
                    ToolsChanged.bump()
                }
                Divider(16.dp)
                SwitchRow(stringResource(R.string.ctool_wasm_unrestricted), master || settings.customToolsWasmUnrestricted, enabled = !master) {
                    settings.customToolsWasmUnrestricted = it
                    ToolsChanged.bump()
                }
                Divider(16.dp)
                CustomToolNumberRow(stringResource(R.string.ctool_timeout_ms), settings.customToolsTimeoutMs) { v ->
                    settings.customToolsTimeoutMs = v
                    ToolsChanged.bump()
                }
                Divider(16.dp)
                CustomToolNumberRow(stringResource(R.string.ctool_js_memory_mb), settings.customToolsMemoryMb.toLong()) { v ->
                    settings.customToolsMemoryMb = v.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    ToolsChanged.bump()
                }
                Divider(16.dp)
                CustomToolNumberRow(stringResource(R.string.ctool_wasm_memory_mb), settings.customToolsWasmMemoryMb.toLong()) { v ->
                    settings.customToolsWasmMemoryMb = v.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
                    ToolsChanged.bump()
                }
                Divider(16.dp)
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(R.string.ctool_python_status), color = Am.HomeInk, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                        Text(
                            stringResource(if (pythonReady) R.string.ctool_python_available else R.string.ctool_python_unavailable),
                            color = if (pythonReady) Color(0xFF22A06B) else Am.HomeDim,
                            fontSize = 12.sp,
                            lineHeight = 16.sp,
                        )
                    }
                }
            }
        }
    }
    if (confirmUnrestricted) AppDialog(
        onDismissRequest = { confirmUnrestricted = false },
        title = { Text(stringResource(R.string.ctool_unrestricted_warn_title), color = Color(0xFFD63A3A)) },
        text = { Text(stringResource(R.string.ctool_unrestricted_warn_body), color = Am.Navy, fontSize = 14.sp, lineHeight = 19.sp) },
        confirmButton = {
            DialogPill(stringResource(R.string.ctool_unrestricted_enable)) {
                confirmUnrestricted = false
                settings.customToolsUnrestricted = true
                ToolsChanged.bump()
            }
        },
        dismissButton = { DialogPill(stringResource(R.string.cancel), primary = false) { confirmUnrestricted = false } },
        containerColor = Am.Card,
    )
}

@Composable
private fun CustomToolNumberRow(label: String, value: Long, onChange: (Long) -> Unit) {
    var text by remember { mutableStateOf(value.toString()) }
    LaunchedEffect(value) {
        val current = if (text.isEmpty()) 0L else text.toLongOrNull()
        if (current != value) text = value.toString()
    }
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 18.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(label, color = Am.HomeInk, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            if (value == 0L) Text(stringResource(R.string.ctool_unlimited), color = Am.HomeAccent, fontSize = 12.sp)
        }
        Box(
            Modifier.width(96.dp).clip(RoundedCornerShape(10.dp)).background(Am.HomePanel)
                .border(1.dp, Am.HomeLine.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                .padding(horizontal = 10.dp, vertical = 8.dp),
            contentAlignment = Alignment.CenterEnd,
        ) {
            BasicTextField(
                value = text,
                onValueChange = { raw ->
                    val filtered = raw.filter { it.isDigit() }.take(9)
                    text = filtered
                    val parsed = if (filtered.isEmpty()) 0L else filtered.toLongOrNull()
                    if (parsed != null && parsed >= 0L) onChange(parsed)
                },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                textStyle = TextStyle(color = Am.HomeInk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End),
                cursorBrush = SolidColor(Am.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
internal fun String.keptLeftToRight(): String =
    if (androidx.compose.ui.platform.LocalLayoutDirection.current == androidx.compose.ui.unit.LayoutDirection.Rtl) "\u2066$this\u2069" else this

private const val MCP_PREFS_NAME = "mcp_server"
private const val MCP_KEY_CONFIG = "mcp_config_json"
private const val MCP_SERVICE_CLASS = "app.absentmotion.mcp.AndroidMcpService"
private const val MCP_ACTION_START = "app.absentmotion.mcp.START"
private const val MCP_ACTION_STOP = "app.absentmotion.mcp.STOP"
private const val MCP_EXTRA_CONFIG_JSON = "config_json"

private const val BRANDING_PREFS_NAME = "branding"
private const val BRANDING_KEY_CONFIG = "branding_config_json"
private const val BRANDING_DIR = "branding"
private const val BRANDING_LOGO_FILE = "custom_logo.png"

data class McpBridgeSnapshot(
    val running: Boolean = false,
    val boundHost: String = McpProtocolConstants.DEFAULT_HOST,
    val boundPort: Int = McpProtocolConstants.DEFAULT_PORT,
    val activeClients: Int = 0,
    val totalRequests: Long = 0L,
    val lastError: String? = null,
    val history: List<McpCommandLogEntry> = emptyList(),
    val lanAddress: String? = null,
)

object McpSettingsBridge {
    @Volatile var snapshotProvider: (() -> McpBridgeSnapshot)? = null
    @Volatile var onConfigChange: ((McpServerConfig) -> Unit)? = null
    @Volatile var onStart: ((Context, McpServerConfig) -> Unit)? = null
    @Volatile var onStop: ((Context) -> Unit)? = null
    @Volatile var onClearHistory: (() -> Unit)? = null
}

object BrandingSettingsBridge {
    @Volatile var loadConfig: ((Context) -> BrandingConfig)? = null
    @Volatile var saveConfig: ((Context, BrandingConfig) -> BrandingConfig)? = null
    @Volatile var applyPreset: ((Context, AppIconPreset) -> BrandingConfig)? = null
    @Volatile var saveCustomLogo: ((Context, Uri, CustomLogoSpec?) -> CustomLogoSpec?)? = null
    @Volatile var clearCustomLogo: ((Context) -> BrandingConfig)? = null
    @Volatile var pinCustomShortcut: ((Context, String, Bitmap, CustomLogoSpec) -> Boolean)? = null
    @Volatile var resetToDefault: ((Context) -> BrandingConfig)? = null
}

@Composable
private fun EliteMotionSettingsCard(
    onOpenMcp: () -> Unit,
    onOpenAppIcon: () -> Unit,
    onOpenLayout: () -> Unit,
    onOpenTimeline: () -> Unit,
    onOpenVfx: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            stringResource(R.string.elite_settings_section),
            Modifier.padding(start = 8.dp, top = 4.dp),
            color = Am.HomeDim,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
        )
        SettingsBubble {
            Column(Modifier.padding(vertical = 4.dp)) {
                EliteLinkRow(
                    iconName = "ai",
                    tint = Color(0xFF8B5CF6),
                    title = stringResource(R.string.mcp_settings_title),
                    summary = stringResource(R.string.mcp_settings_summary),
                    onClick = onOpenMcp,
                )
                BubbleDivider()
                EliteLinkRow(
                    iconName = "play",
                    tint = Color(0xFFEC4899),
                    title = "3D VFX Particle Studio",
                    summary = "Simulate 3D particles, wind, collisions, liquids & fluids",
                    onClick = onOpenVfx,
                )
                BubbleDivider()
                EliteLinkRow(
                    iconName = "palette",
                    tint = Color(0xFFF07850),
                    title = stringResource(R.string.elite_branding_title),
                    summary = stringResource(R.string.elite_branding_summary),
                    onClick = onOpenAppIcon,
                )
                BubbleDivider()
                EliteLinkRow(
                    iconName = "tools",
                    tint = Color(0xFF0EA5A5),
                    title = stringResource(R.string.layout_customizer_title),
                    summary = stringResource(R.string.layout_customizer_summary),
                    onClick = onOpenLayout,
                )
                BubbleDivider()
                EliteLinkRow(
                    iconName = "editor",
                    tint = Color(0xFF3B82F6),
                    title = stringResource(R.string.layout_timeline_title),
                    summary = stringResource(R.string.layout_timeline_summary),
                    onClick = onOpenTimeline,
                )
            }
        }
    }
}

@Composable
private fun EliteLinkRow(
    iconName: String,
    tint: Color,
    title: String,
    summary: String,
    onClick: () -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Badge(iconName, tint, 34)
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = Am.HomeInk, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(summary, color = Am.HomeDim, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Icon(icon("chev"), null, Modifier.size(18.dp), tint = Am.HomeMid)
    }
}

private fun loadMcpConfig(context: Context): McpServerConfig {
    val prefs = context.getSharedPreferences(MCP_PREFS_NAME, Context.MODE_PRIVATE)
    val raw = prefs.getString(MCP_KEY_CONFIG, null)
    val parsed = if (raw.isNullOrBlank()) {
        McpServerConfig(authToken = McpAuth.generateToken())
    } else {
        runCatching { McpServerConfig.fromJson(JSONObject(raw)) }
            .getOrElse { McpServerConfig(authToken = McpAuth.generateToken()) }
    }
    val ready = if (parsed.authToken.isBlank()) parsed.copy(authToken = McpAuth.generateToken()) else parsed
    return ready.sanitized()
}

private fun saveMcpConfig(context: Context, config: McpServerConfig): McpServerConfig {
    val safe = config.sanitized()
    context.getSharedPreferences(MCP_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(MCP_KEY_CONFIG, safe.toJson().toString())
        .apply()
    McpSettingsBridge.onConfigChange?.invoke(safe)
    return safe
}

@Composable
private fun McpSettingsHost(onClose: () -> Unit) {
    val context = LocalContext.current
    var config by remember { mutableStateOf(loadMcpConfig(context)) }
    var snapshot by remember { mutableStateOf(McpSettingsBridge.snapshotProvider?.invoke() ?: McpBridgeSnapshot(boundHost = config.effectiveHost(), boundPort = config.port)) }
    val startedMsg = stringResource(R.string.mcp_server_started)
    val stoppedMsg = stringResource(R.string.mcp_server_stopped)
    val errorMsg = stringResource(R.string.mcp_server_error)

    LaunchedEffect(Unit) {
        while (true) {
            McpSettingsBridge.snapshotProvider?.invoke()?.let { snapshot = it }
            delay(600L)
        }
    }

    McpSettingsSheet(
        config = config,
        running = snapshot.running,
        boundHost = snapshot.boundHost,
        boundPort = snapshot.boundPort,
        activeClients = snapshot.activeClients,
        totalRequests = snapshot.totalRequests,
        lastError = snapshot.lastError,
        history = snapshot.history,
        lanAddress = snapshot.lanAddress,
        onConfigChange = { next ->
            config = saveMcpConfig(context, next)
        },
        onToggleServer = { start ->
            val updated = saveMcpConfig(context, config.copy(enabled = start))
            config = updated
            if (start) {
                val bridgeStart = McpSettingsBridge.onStart
                val ok = runCatching {
                    if (bridgeStart != null) {
                        bridgeStart(context, updated)
                    } else {
                        val intent = Intent()
                            .setClassName(context.packageName, MCP_SERVICE_CLASS)
                            .setAction(MCP_ACTION_START)
                            .putExtra(MCP_EXTRA_CONFIG_JSON, updated.toJson().toString())
                        context.startForegroundService(intent)
                    }
                    true
                }.getOrDefault(false)
                if (ok) {
                    snapshot = snapshot.copy(running = true, boundHost = updated.effectiveHost(), boundPort = updated.port, lastError = null)
                    Toast.makeText(context, startedMsg, Toast.LENGTH_SHORT).show()
                } else {
                    snapshot = snapshot.copy(running = false, lastError = errorMsg)
                    Toast.makeText(context, errorMsg, Toast.LENGTH_SHORT).show()
                }
            } else {
                val bridgeStop = McpSettingsBridge.onStop
                runCatching {
                    if (bridgeStop != null) {
                        bridgeStop(context)
                    } else {
                        val intent = Intent()
                            .setClassName(context.packageName, MCP_SERVICE_CLASS)
                            .setAction(MCP_ACTION_STOP)
                        context.startService(intent)
                    }
                }
                snapshot = snapshot.copy(running = false, activeClients = 0)
                Toast.makeText(context, stoppedMsg, Toast.LENGTH_SHORT).show()
            }
        },
        onClearHistory = {
            McpSettingsBridge.onClearHistory?.invoke()
            snapshot = snapshot.copy(history = emptyList())
        },
        onClose = onClose,
    )
}

private fun loadBrandingConfigLocal(context: Context): BrandingConfig {
    BrandingSettingsBridge.loadConfig?.let { return it(context) }
    val raw = context.getSharedPreferences(BRANDING_PREFS_NAME, Context.MODE_PRIVATE)
        .getString(BRANDING_KEY_CONFIG, null)
    return BrandingConfig.decode(raw)
}

private fun saveBrandingConfigLocal(context: Context, config: BrandingConfig): BrandingConfig {
    val safe = config.validated()
    BrandingSettingsBridge.saveConfig?.let { return it(context, safe) }
    context.getSharedPreferences(BRANDING_PREFS_NAME, Context.MODE_PRIVATE)
        .edit()
        .putString(BRANDING_KEY_CONFIG, BrandingConfig.encode(safe))
        .apply()
    return safe
}

private fun loadCustomLogoFileLocal(context: Context): Bitmap? {
    val file = File(File(context.filesDir, BRANDING_DIR), BRANDING_LOGO_FILE)
    if (!file.isFile || file.length() <= 0L) return null
    return runCatching { BitmapFactory.decodeFile(file.absolutePath) }.getOrNull()
}

private fun saveCustomLogoUriLocal(context: Context, uri: Uri, current: BrandingConfig): Pair<CustomLogoSpec?, Bitmap?> {
    val bridged = BrandingSettingsBridge.saveCustomLogo?.invoke(context, uri, current.customLogo)
    if (bridged != null) {
        return bridged to loadCustomLogoFileLocal(context)
    }
    val dir = File(context.filesDir, BRANDING_DIR)
    if (!dir.exists() && !dir.mkdirs()) return null to null
    val target = File(dir, BRANDING_LOGO_FILE)
    val temp = File(dir, "$BRANDING_LOGO_FILE.tmp")
    val copied = runCatching {
        context.contentResolver.openInputStream(uri)?.use { input ->
            temp.outputStream().use { output -> input.copyTo(output) }
            true
        } ?: false
    }.getOrDefault(false)
    if (!copied || temp.length() <= 0L) {
        temp.delete()
        return null to null
    }
    val decoded = runCatching { BitmapFactory.decodeFile(temp.absolutePath) }.getOrNull()
    if (decoded == null) {
        temp.delete()
        return null to null
    }
    if (target.exists()) target.delete()
    if (!temp.renameTo(target)) {
        temp.delete()
        return null to null
    }
    val spec = (current.customLogo ?: CustomLogoSpec(path = "$BRANDING_DIR/$BRANDING_LOGO_FILE", label = current.displayLabel))
        .copy(path = "$BRANDING_DIR/$BRANDING_LOGO_FILE")
        .validated()
    if (spec != null) {
        saveBrandingConfigLocal(context, current.copy(activePreset = AppIconPreset.CUSTOM, customLogo = spec))
    }
    return spec to decoded
}

@Composable
private fun AppIconSettingsHost(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var config by remember { mutableStateOf(loadBrandingConfigLocal(context)) }
    var rawLogo by remember { mutableStateOf<Bitmap?>(null) }
    var logoImage by remember { mutableStateOf<ImageBitmap?>(null) }
    val savedMsg = stringResource(R.string.elite_branding_saved)
    val customSavedMsg = stringResource(R.string.elite_branding_custom_saved)
    val customClearedMsg = stringResource(R.string.elite_branding_custom_cleared)
    val customFailedMsg = stringResource(R.string.elite_branding_custom_failed)
    val pinHintMsg = stringResource(R.string.elite_branding_pin_hint)
    val resetMsg = stringResource(R.string.elite_branding_reset)
    val bridgeHintMsg = stringResource(R.string.elite_branding_bridge_hint)

    LaunchedEffect(Unit) {
        val loaded = withContext(Dispatchers.IO) { loadCustomLogoFileLocal(context) }
        rawLogo = loaded
        logoImage = loaded?.let { runCatching { it.asImageBitmap() }.getOrNull() }
    }

    val logoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            val (spec, bmp) = withContext(Dispatchers.IO) { saveCustomLogoUriLocal(context, uri, config) }
            if (spec != null && bmp != null) {
                config = config.copy(activePreset = AppIconPreset.CUSTOM, customLogo = spec)
                rawLogo = bmp
                logoImage = runCatching { bmp.asImageBitmap() }.getOrNull()
                Toast.makeText(context, customSavedMsg, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, customFailedMsg, Toast.LENGTH_SHORT).show()
            }
        }
    }

    AppIconPickerSheet(
        config = config,
        customLogoBitmap = logoImage,
        onSelectPreset = { preset ->
            val apply = BrandingSettingsBridge.applyPreset
            if (apply != null) {
                config = apply(context, preset)
                Toast.makeText(context, savedMsg, Toast.LENGTH_SHORT).show()
            } else {
                config = saveBrandingConfigLocal(context, config.copy(activePreset = preset))
                Toast.makeText(context, bridgeHintMsg, Toast.LENGTH_SHORT).show()
            }
        },
        onPickCustomLogo = {
            logoPicker.launch(arrayOf("image/*"))
        },
        onUpdateCustomLogo = { spec ->
            val safeSpec = spec.validated() ?: return@AppIconPickerSheet
            config = saveBrandingConfigLocal(context, config.copy(customLogo = safeSpec))
        },
        onClearCustomLogo = {
            val clear = BrandingSettingsBridge.clearCustomLogo
            if (clear != null) {
                config = clear(context)
            } else {
                File(File(context.filesDir, BRANDING_DIR), BRANDING_LOGO_FILE).delete()
                val nextPreset = if (config.activePreset == AppIconPreset.CUSTOM) AppIconPreset.ELITE_BADGE else config.activePreset
                config = saveBrandingConfigLocal(context, config.copy(activePreset = nextPreset, customLogo = null))
            }
            rawLogo = null
            logoImage = null
            Toast.makeText(context, customClearedMsg, Toast.LENGTH_SHORT).show()
        },
        onPinToHomeScreen = { label ->
            val bmp = rawLogo
            val pin = BrandingSettingsBridge.pinCustomShortcut
            val spec = (config.customLogo ?: CustomLogoSpec(path = "$BRANDING_DIR/$BRANDING_LOGO_FILE", label = label))
                .copy(label = label.ifBlank { APP_BRAND_NAME })
            if (bmp != null && pin != null && pin(context, spec.label, bmp, spec)) {
                Toast.makeText(context, savedMsg, Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(context, pinHintMsg, Toast.LENGTH_SHORT).show()
            }
        },
        onDisplayLabelChange = { label ->
            val nextLabel = BrandingConfig.sanitizeLabel(label, APP_BRAND_NAME)
            config = saveBrandingConfigLocal(context, config.copy(displayLabel = nextLabel))
        },
        onReset = {
            val reset = BrandingSettingsBridge.resetToDefault
            if (reset != null) {
                config = reset(context)
            } else {
                File(File(context.filesDir, BRANDING_DIR), BRANDING_LOGO_FILE).delete()
                config = saveBrandingConfigLocal(context, BrandingConfig())
            }
            rawLogo = null
            logoImage = null
            Toast.makeText(context, resetMsg, Toast.LENGTH_SHORT).show()
        },
        onClose = onClose,
    )
}

@Composable
private fun LayoutCustomizerHost(settings: AppSettings, onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(LayoutStore.PREFS_NAME, Context.MODE_PRIVATE) }
    var config by remember { mutableStateOf(LayoutStore.load(prefs)) }
    val copiedMsg = stringResource(R.string.layout_json_copied)
    fun applyConfig(next: LayoutConfig): LayoutConfig {
        val safe = next.validated()
        config = safe
        LayoutStore.save(prefs, safe)
        settings.allowLandscape = safe.forceLandscapeLaptopMode || settings.allowLandscape
        app.absentmotion.ui.adaptive.DeskLayout.forceLaptop = safe.forceLandscapeLaptopMode
        app.absentmotion.ui.adaptive.DeskLayout.onLayoutChanged?.invoke()
        return safe
    }
    BackHandler(onBack = onClose)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(interactionSource = null, indication = null, onClick = onClose)
            .systemBarsPadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .heightIn(max = 720.dp)
                .clickable(interactionSource = null, indication = null) {},
        ) {
            LayoutCustomizerSheet(
                config = config,
                onConfigChange = { next: LayoutConfig ->
                    applyConfig(next)
                },
                onDismiss = onClose,
                onExportJson = { json ->
                    runCatching {
                        context.getSystemService(ClipboardManager::class.java)
                            ?.setPrimaryClip(ClipData.newPlainText("Elite Motion Layout", json))
                    }
                    Toast.makeText(context, copiedMsg, Toast.LENGTH_SHORT).show()
                },
                onImportJson = { raw ->
                    applyConfig(LayoutStore.deserialize(raw))
                },
            )
        }
    }
}

@Composable
private fun TimelineCustomizerHost(onClose: () -> Unit) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences(TimelineConfigStore.PREFS_NAME, Context.MODE_PRIVATE) }
    var config by remember { mutableStateOf(TimelineConfigStore.load(prefs)) }
    BackHandler(onBack = onClose)
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.55f))
            .clickable(interactionSource = null, indication = null, onClick = onClose)
            .systemBarsPadding(),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Box(
            Modifier
                .widthIn(max = 720.dp)
                .fillMaxWidth()
                .heightIn(max = 720.dp)
                .clickable(interactionSource = null, indication = null) {},
        ) {
            TimelineCustomizerSheet(
                config = config,
                onConfigChange = { next: TimelineConfig ->
                    val safe = next.validated()
                    config = safe
                    TimelineConfigStore.save(prefs, safe)
                },
                onDismiss = onClose,
            )
        }
    }
}

@Composable
private fun VfxStudioHost(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val editorState = remember { VfxEditorState().apply { standalonePreview = false } }
    val vfxEngine = remember { VfxEngine() }
    val pipeline = remember {
        PhysicsPipeline(
            config = PipelineConfig(
                requestedQuality = QualityTier.MEDIUM,
                enableForces = true,
                enableWind = true,
                enableColliders = true,
            ),
        )
    }
    val stepHook = remember { PhysicsPipelineStepHook(pipeline) }
    var activeSimId by remember { mutableStateOf("") }

    fun mapEmitterKind(kind: VfxEmitterKind): EmitterType = when (kind) {
        VfxEmitterKind.POINT -> EmitterType.POINT
        VfxEmitterKind.LINE -> EmitterType.BOX
        VfxEmitterKind.SPHERE -> EmitterType.SPHERE
        VfxEmitterKind.BOX -> EmitterType.BOX
        VfxEmitterKind.CONE -> EmitterType.CONE
        VfxEmitterKind.RING -> EmitterType.SPHERE
    }

    fun mapQualityProfile(tier: VfxQualityTier): VfxQualityProfile = when (tier) {
        VfxQualityTier.PREVIEW -> VfxQualityProfile.PREVIEW
        VfxQualityTier.BALANCED -> VfxQualityProfile.BALANCED
        VfxQualityTier.HIGH -> VfxQualityProfile.HIGH
        VfxQualityTier.ULTRA -> VfxQualityProfile.ULTRA
    }

    fun mapPhysicsTier(tier: VfxQualityTier): QualityTier = when (tier) {
        VfxQualityTier.PREVIEW -> QualityTier.LOW
        VfxQualityTier.BALANCED -> QualityTier.MEDIUM
        VfxQualityTier.HIGH -> QualityTier.HIGH
        VfxQualityTier.ULTRA -> QualityTier.ULTRA
    }

    fun syncPhysicsFromState() {
        val rad = editorState.windDirection * (PI.toFloat() / 180f)
        pipeline.forces.params = ForceParams(
            gravityX = editorState.gravityX,
            gravityY = editorState.gravity,
            gravityZ = editorState.gravityZ,
            buoyancy = editorState.buoyancy,
            linearDrag = editorState.drag,
            turbulenceStrength = editorState.turbulence,
            turbulenceFrequency = editorState.turbulenceFreq,
            vorticityStrength = editorState.vortexStrength,
        )
        pipeline.wind.config = WindConfig(
            mode = WindMode.DIRECTIONAL,
            dirX = cos(rad),
            dirY = 0f,
            dirZ = sin(rad),
            speed = editorState.windSpeed,
            gustAmplitude = editorState.windGust,
            turbulenceStrength = editorState.turbulence * 0.4f,
        )
        pipeline.colliders.clear()
        if (editorState.collisionEnabled) {
            pipeline.colliders.add(
                PlaneCollider(
                    pointY = 0f,
                    normalY = 1f,
                    friction = editorState.floorFriction,
                    restitution = editorState.floorBounce,
                ),
            )
            if (editorState.sphereColliderEnabled) {
                pipeline.colliders.add(
                    SphereCollider(
                        centerY = editorState.sphereColliderRadius,
                        radius = editorState.sphereColliderRadius,
                        friction = editorState.floorFriction,
                        restitution = editorState.floorBounce,
                    ),
                )
            }
        }
    }

    fun pushSnapshot(fpsValue: Float) {
        val sim = vfxEngine.getSimulation(activeSimId) ?: return
        val snap = sim.buildRenderSnapshot()
        val packed = VfxEngineBridge.packSnapshotForViewport(snap)
        val memBytes = pipeline.lastTelemetry.memoryBytesUsed + snap.estimatedBytes()
        editorState.updateSnapshot(
            data = packed,
            count = snap.count,
            backendLabel = pipeline.capability.selectedBackend.displayName,
            qualityLabel = pipeline.qualityResolution.actualQuality.displayName,
            memoryMb = (memBytes / (1024f * 1024f)).coerceAtLeast(0.05f),
            fpsValue = fpsValue,
        )
    }

    fun rebuildSimulation(preset: VfxPresetItem) {
        vfxEngine.clearAll()
        val qProfile = mapQualityProfile(editorState.qualityProfile)
        pipeline.updateRequestedQuality(mapPhysicsTier(editorState.qualityProfile))
        syncPhysicsFromState()
        val matched = VfxPresets.all().firstOrNull { it.id == preset.id }
        val baseCfg = matched?.config ?: VfxSimulationConfig(
            id = "",
            name = preset.name,
            category = app.absentmotion.vfx.VfxCategory.ENERGY_SCIFI,
        )
        val simCfg = baseCfg.copy(
            id = "",
            name = preset.name,
            quality = qProfile,
            maxParticles = minOf(qProfile.maxParticles, pipeline.qualityResolution.budget.maxParticles),
            emitter = baseCfg.emitter.copy(
                type = mapEmitterKind(editorState.emitterType),
                ratePerSec = editorState.emissionRate,
                speedMin = (editorState.initialSpeed * 0.65f).coerceAtLeast(0f),
                speedMax = editorState.initialSpeed,
                spreadAngleDeg = editorState.spreadAngleDeg,
                radius = editorState.emitterRadius,
            ),
            properties = baseCfg.properties.copy(
                lifetimeMin = (editorState.lifetimeSec * 0.7f).coerceAtLeast(0.1f),
                lifetimeMax = editorState.lifetimeSec,
                sizeMin = editorState.sizeEnd.coerceAtLeast(0.01f),
                sizeMax = editorState.sizeStart.coerceAtLeast(0.02f),
                drag = editorState.drag,
                buoyancy = editorState.buoyancy,
                turbulenceStrength = editorState.turbulence,
                viscosity = editorState.viscosity,
                collisionEnabled = editorState.collisionEnabled,
                glowIntensity = editorState.glowIntensity,
                colorOverLife = listOf(
                    VfxColorStop(0f, editorState.primaryColorArgb),
                    VfxColorStop(1f, editorState.secondaryColorArgb),
                ),
            ),
        )
        val sim = vfxEngine.createSimulation(simCfg, stepHook = stepHook)
        activeSimId = sim.config.id
        vfxEngine.step(activeSimId, 1f / 30f)
        pushSnapshot(60f)
    }

    LaunchedEffect(Unit) {
        editorState.onClose = onClose
        editorState.onPresetSelected = { preset -> rebuildSimulation(preset) }
        editorState.onQualityChanged = { tier ->
            pipeline.updateRequestedQuality(mapPhysicsTier(tier))
            if (activeSimId.isNotEmpty()) {
                vfxEngine.updateQuality(activeSimId, mapQualityProfile(tier))
                pushSnapshot(editorState.fps)
            }
        }
        editorState.onParamsChanged = {
            syncPhysicsFromState()
            if (activeSimId.isNotEmpty()) {
                vfxEngine.getSimulation(activeSimId)?.let { sim ->
                    vfxEngine.updateEmitter(
                        activeSimId,
                        sim.config.emitter.copy(
                            type = mapEmitterKind(editorState.emitterType),
                            ratePerSec = editorState.emissionRate,
                            speedMin = (editorState.initialSpeed * 0.65f).coerceAtLeast(0f),
                            speedMax = editorState.initialSpeed,
                            spreadAngleDeg = editorState.spreadAngleDeg,
                            radius = editorState.emitterRadius,
                        ),
                    )
                }
            }
        }
        editorState.onReset = {
            if (activeSimId.isNotEmpty()) {
                vfxEngine.reset(activeSimId)
                pipeline.reset()
                pushSnapshot(editorState.fps)
            }
        }
        editorState.onSeek = { timeMs ->
            if (activeSimId.isNotEmpty()) {
                vfxEngine.getSimulation(activeSimId)?.seek(timeMs / 1000f)
                pushSnapshot(editorState.fps)
            }
        }
        editorState.onBake = {
            val id = activeSimId
            if (id.isNotEmpty()) {
                scope.launch(Dispatchers.Default) {
                    val status = vfxEngine.bake(
                        id = id,
                        startSec = editorState.startMs / 1000f,
                        endSec = editorState.endMs / 1000f,
                        onProgress = { cur, total ->
                            editorState.bakeProgress = cur.toFloat() / total.coerceAtLeast(1).toFloat()
                        },
                    )
                    withContext(Dispatchers.Main) {
                        editorState.baked = status != null && status.cachedFrames > 0
                        editorState.bakeProgress = if (editorState.baked) 1f else 0f
                        editorState.cacheStatus = if (editorState.baked) VfxCacheStatus.BAKED else VfxCacheStatus.EMPTY
                    }
                }
            }
        }
        editorState.onClearCache = {
            if (activeSimId.isNotEmpty()) {
                vfxEngine.reset(activeSimId)
                pipeline.reset()
            }
        }
        editorState.onSaveToProject = {
            Toast.makeText(context, "VFX simulation ready (${editorState.selectedPreset.name})", Toast.LENGTH_SHORT).show()
        }
        rebuildSimulation(editorState.selectedPreset)
    }

    LaunchedEffect(activeSimId, editorState.playing) {
        if (activeSimId.isEmpty() || !editorState.playing) return@LaunchedEffect
        var lastNanos = 0L
        while (editorState.playing && activeSimId.isNotEmpty()) {
            withFrameNanos { now ->
                if (lastNanos == 0L) {
                    lastNanos = now
                } else {
                    val dtSec = ((now - lastNanos) / 1_000_000_000f).coerceIn(1f / 120f, 1f / 15f)
                    lastNanos = now
                    vfxEngine.step(activeSimId, dtSec)
                    val sim = vfxEngine.getSimulation(activeSimId)
                    if (sim != null) {
                        val ms = (sim.currentTimeSec * 1000f).toLong()
                        if (ms > editorState.endMs) {
                            if (editorState.looping) {
                                vfxEngine.reset(activeSimId)
                                editorState.currentMs = editorState.startMs
                            } else {
                                editorState.playing = false
                                editorState.currentMs = editorState.endMs
                            }
                        } else {
                            editorState.currentMs = ms.coerceIn(editorState.startMs, editorState.endMs)
                        }
                    }
                    pushSnapshot((1f / dtSec).coerceIn(1f, 120f))
                }
            }
        }
    }

    BackHandler(onBack = onClose)
    VfxEditorScreen(state = editorState, modifier = Modifier.fillMaxSize())
}


