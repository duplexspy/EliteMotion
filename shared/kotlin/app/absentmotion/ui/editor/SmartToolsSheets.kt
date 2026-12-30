package app.absentmotion.ui.editor

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.audio.AudioMasteringPreset
import app.absentmotion.audio.TimeRangeMs
import app.absentmotion.audio.TimedWord
import app.absentmotion.audio.computeDuckingEnvelope
import app.absentmotion.audio.detectSilenceRanges
import app.absentmotion.audio.findCensorRanges
import app.absentmotion.audio.generateBleepTone
import app.absentmotion.audio.keepRangesForJumpCuts
import app.absentmotion.editor.AssetCleaner
import app.absentmotion.editor.AssetFileEntry
import app.absentmotion.editor.CacheSegmentState
import app.absentmotion.editor.CloudflarePairingPayload
import app.absentmotion.editor.EditorState
import app.absentmotion.editor.EliteTemplate
import app.absentmotion.editor.MultiCamSync
import app.absentmotion.editor.RenderCacheBar
import app.absentmotion.editor.TemplateSlot
import app.absentmotion.editor.TemplateSlotType
import app.absentmotion.editor.VersionSnapshotDiff
import app.absentmotion.model.Scene
import app.absentmotion.model.content
import app.absentmotion.model.storedMediaUris
import app.absentmotion.platform.LocalContext
import app.absentmotion.platform.Toast
import app.absentmotion.ui.AppDialog
import app.absentmotion.ui.home.DialogPill
import app.absentmotion.ui.theme.Am
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin

private val ToolFieldShape = RoundedCornerShape(8.dp)

@Composable
internal fun SmartAudioToolsSheet(
    state: EditorState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val activeLayer = state.selectedLayer
    val initialPreset = remember(state.scene, activeLayer?.id) {
        val raw = activeLayer?.node?.get("audioMasterPreset")
            ?: state.scene.node["audioMasterPreset"]
        AudioMasteringPreset.entries.firstOrNull { it.name == raw }
            ?: AudioMasteringPreset.SOCIAL_MINUS_14_LUFS
    }

    var selectedPreset by remember(initialPreset) { mutableStateOf(initialPreset) }
    var silenceThresholdDb by remember { mutableFloatStateOf(-40f) }
    var minSilenceMs by remember { mutableFloatStateOf(300f) }
    var silenceRanges by remember { mutableStateOf<List<TimeRangeMs>>(emptyList()) }
    var keepRanges by remember { mutableStateOf<List<TimeRangeMs>>(emptyList()) }
    var silenceAnalyzed by remember { mutableStateOf(false) }

    var duckDb by remember(state.scene) {
        mutableFloatStateOf(state.scene.node["audioDuckDb"]?.toFloatOrNull() ?: -12f)
    }
    var attackMs by remember(state.scene) {
        mutableFloatStateOf(state.scene.node["audioDuckAttackMs"]?.toFloatOrNull() ?: 20f)
    }
    var releaseMs by remember(state.scene) {
        mutableFloatStateOf(state.scene.node["audioDuckReleaseMs"]?.toFloatOrNull() ?: 250f)
    }

    var flaggedInput by remember { mutableStateOf("heck, damn, darn") }
    var bleepSummary by remember { mutableStateOf<String?>(null) }

    val duckEnvelope = remember(duckDb, attackMs, releaseMs) {
        val dialogueRms = FloatArray(40) { idx -> if (idx in 10..24) 0.25f else 0.01f }
        computeDuckingEnvelope(
            dialogueRms = dialogueRms,
            duckDb = duckDb.toDouble(),
            threshold = 0.05f,
            attackMs = attackMs.toDouble(),
            releaseMs = releaseMs.toDouble(),
            frameMs = 10.0,
        )
    }
    val minDuckGain = duckEnvelope.minOrNull() ?: 1f

    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Smart Audio Tools", color = Am.OnDark) },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("Mastering Preset", color = Am.OnDark, fontSize = 12.sp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    AudioMasteringPreset.entries.forEach { preset ->
                        SmartToolChip(
                            label = preset.name.replace('_', ' '),
                            selected = selectedPreset == preset,
                        ) {
                            selectedPreset = preset
                        }
                    }
                }
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(ToolFieldShape)
                        .background(Am.PanelInset)
                        .padding(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            "Target: ${formatDecimal(selectedPreset.targetLufs, 1)} LUFS  ·  Ratio: ${formatDecimal(selectedPreset.compressionRatio, 1)}:1",
                            color = Am.OnDark,
                            fontSize = 11.sp,
                        )
                        Text(
                            "Threshold: ${formatDecimal(selectedPreset.thresholdDb, 1)} dB  ·  Ceiling: ${formatDecimal(selectedPreset.limiterCeilingDb, 1)} dB",
                            color = Am.OnDarkDim,
                            fontSize = 11.sp,
                        )
                        Text(
                            "EQ Low: ${formatSignedDecimal(selectedPreset.lowShelfGainDb, 1)} dB  ·  High: ${formatSignedDecimal(selectedPreset.highShelfGainDb, 1)} dB",
                            color = Am.OnDarkDim,
                            fontSize = 11.sp,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmartToolChip("Apply Mastering", selected = true) {
                        state.edit { scene ->
                            val updatedScene = Scene(
                                scene.node
                                    .with("audioMasterPreset", selectedPreset.name)
                                    .with("audioMasterLufs", formatDecimal(selectedPreset.targetLufs, 1))
                                    .with("audioMasterRatio", formatDecimal(selectedPreset.compressionRatio, 1))
                                    .with("audioMasterThreshold", formatDecimal(selectedPreset.thresholdDb, 1))
                                    .with("audioMasterCeiling", formatDecimal(selectedPreset.limiterCeilingDb, 1)),
                            )
                            val targetId = activeLayer?.id
                            if (targetId != null) {
                                updatedScene.update(targetId) { layer ->
                                    layer.copy(
                                        node = layer.node
                                            .with("audioMasterPreset", selectedPreset.name)
                                            .with("audioMasterLufs", formatDecimal(selectedPreset.targetLufs, 1))
                                            .with("audioMasterCeiling", formatDecimal(selectedPreset.limiterCeilingDb, 1)),
                                    )
                                }
                            } else {
                                updatedScene
                            }
                        }
                        Toast.makeText(context, "Applied ${selectedPreset.name}", Toast.LENGTH_SHORT).show()
                    }
                }

                ToolSectionDivider()
                Text("Auto-Silence / Jump-Cut", color = Am.OnDark, fontSize = 12.sp)
                Text(
                    "Threshold: ${silenceThresholdDb.roundToInt()} dB",
                    color = Am.OnDarkDim,
                    fontSize = 11.sp,
                )
                Slider(
                    value = silenceThresholdDb,
                    onValueChange = { silenceThresholdDb = it },
                    valueRange = -60f..-10f,
                )
                Text(
                    "Min Silence: ${minSilenceMs.roundToInt()} ms",
                    color = Am.OnDarkDim,
                    fontSize = 11.sp,
                )
                Slider(
                    value = minSilenceMs,
                    onValueChange = { minSilenceMs = it },
                    valueRange = 100f..1500f,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmartToolChip("Analyze Sample", selected = true) {
                        val sampleRate = 8000
                        val pcm = buildSampleSpeechPcm(sampleRate)
                        val detected = detectSilenceRanges(
                            pcmSamples = pcm,
                            sampleRate = sampleRate,
                            thresholdDb = silenceThresholdDb.toDouble(),
                            minSilenceMs = minSilenceMs.toLong(),
                        )
                        val totalMs = (pcm.size.toLong() * 1000L) / sampleRate.toLong()
                        silenceRanges = detected
                        keepRanges = keepRangesForJumpCuts(totalMs, detected, padMs = 40L)
                        silenceAnalyzed = true
                    }
                }
                if (silenceAnalyzed) {
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(ToolFieldShape)
                            .background(Am.PanelInset)
                            .padding(10.dp),
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                "Silent pauses: ${silenceRanges.size}  ·  Keep segments: ${keepRanges.size}",
                                color = Am.OnDark,
                                fontSize = 11.sp,
                            )
                            if (silenceRanges.isEmpty()) {
                                Text("No pauses under current threshold.", color = Am.OnDarkDim, fontSize = 11.sp)
                            } else {
                                Text(
                                    silenceRanges.joinToString("  |  ") { "${it.startMs}–${it.endMs}ms" },
                                    color = Am.OnDarkDim,
                                    fontSize = 10.sp,
                                )
                            }
                        }
                    }
                }

                ToolSectionDivider()
                Text("Auto-Audio Ducking", color = Am.OnDark, fontSize = 12.sp)
                Text(
                    "Duck Level: ${duckDb.roundToInt()} dB  ·  Min Gain: ${(minDuckGain * 100f).roundToInt()}%",
                    color = Am.OnDarkDim,
                    fontSize = 11.sp,
                )
                Slider(
                    value = duckDb,
                    onValueChange = { duckDb = it },
                    valueRange = -24f..-3f,
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) {
                        Text("Attack: ${attackMs.roundToInt()} ms", color = Am.OnDarkDim, fontSize = 11.sp)
                        Slider(
                            value = attackMs,
                            onValueChange = { attackMs = it },
                            valueRange = 5f..150f,
                        )
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Release: ${releaseMs.roundToInt()} ms", color = Am.OnDarkDim, fontSize = 11.sp)
                        Slider(
                            value = releaseMs,
                            onValueChange = { releaseMs = it },
                            valueRange = 50f..800f,
                        )
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmartToolChip("Apply Ducking", selected = true) {
                        state.edit { scene ->
                            Scene(
                                scene.node
                                    .with("audioDuckDb", duckDb.roundToInt().toString())
                                    .with("audioDuckAttackMs", attackMs.roundToInt().toString())
                                    .with("audioDuckReleaseMs", releaseMs.roundToInt().toString()),
                            )
                        }
                        Toast.makeText(context, "Ducking saved (${duckDb.roundToInt()} dB)", Toast.LENGTH_SHORT).show()
                    }
                }

                ToolSectionDivider()
                Text("Auto-Censor / Profanity Bleep", color = Am.OnDark, fontSize = 12.sp)
                SmartToolTextField(
                    value = flaggedInput,
                    onValueChange = { flaggedInput = it },
                    placeholder = "Comma-separated keywords",
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmartToolChip("Generate Bleep Preview", selected = true) {
                        val flagged = flaggedInput
                            .split(',', ';', '\n')
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .toSet()
                        val sceneWords = buildTranscriptWords(state.scene)
                        val ranges = findCensorRanges(sceneWords, flagged, padMs = 25L)
                        val totalBleepMs = ranges.sumOf { it.durationMs }.coerceAtLeast(if (flagged.isNotEmpty()) 250L else 0L)
                        val tone = generateBleepTone(
                            sampleRate = 44100,
                            durationMs = totalBleepMs,
                            freqHz = 1000.0,
                            amplitude = 0.25,
                        )
                        val peak = tone.maxOfOrNull { abs(it) } ?: 0f
                        bleepSummary = if (ranges.isEmpty()) {
                            "0 matches in ${sceneWords.size} word(s) · Preview tone: ${tone.size} samples (peak ${formatDecimal(peak.toDouble(), 2)})"
                        } else {
                            "${ranges.size} censor range(s): " +
                                ranges.joinToString(", ") { "${it.startMs}–${it.endMs}ms" } +
                                " · Bleep: ${tone.size} samples (1 kHz, peak ${formatDecimal(peak.toDouble(), 2)})"
                        }
                    }
                }
                bleepSummary?.let { summary ->
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .clip(ToolFieldShape)
                            .background(Am.PanelInset)
                            .padding(10.dp),
                    ) {
                        Text(summary, color = Am.OnDarkDim, fontSize = 11.sp)
                    }
                }
            }
        },
        confirmButton = { DialogPill("Done", onClick = onDismiss) },
        containerColor = Am.Field,
    )
}

@Composable
internal fun PowerToolsSheet(
    state: EditorState,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val totalFrames = remember(state.scene.totalTime, state.scene.fps) {
        ((state.scene.totalTime.coerceAtLeast(1000) * state.scene.fps.coerceAtLeast(1)) / 1000).coerceIn(12, 60)
    }
    val cacheBar = remember(totalFrames) {
        RenderCacheBar(totalFrames).also { bar ->
            bar.markRange(0, (totalFrames / 3).coerceAtLeast(0), CacheSegmentState.CACHED)
        }
    }
    var cacheTick by remember { mutableIntStateOf(0) }
    val segmentStates = remember(cacheBar, cacheTick) { cacheBar.segmentStates() }
    val cachePercent = remember(cacheBar, cacheTick) { (cacheBar.cacheProgressFraction() * 100f).roundToInt() }

    var assetScanTick by remember { mutableIntStateOf(0) }
    val assetReport = remember(state.scene, assetScanTick) {
        val referenced = state.scene.node.storedMediaUris() +
            state.scene.layers.mapNotNull { it.mediaFill?.uri }.toSet()
        val entries = state.scene.media.map { media ->
            AssetFileEntry(
                path = media.uri,
                sha256 = media.filename.ifBlank { media.uri },
                sizeBytes = media.size.coerceAtLeast(0L),
            )
        }
        AssetCleaner.findUnusedAndDuplicates(referenced, entries)
    }

    var baselineSnapshot by remember {
        mutableStateOf(buildSceneSnapshot(state.scene))
    }
    val currentSnapshot = buildSceneSnapshot(state.scene)
    val diffResult = remember(baselineSnapshot, currentSnapshot) {
        VersionSnapshotDiff.compare(baselineSnapshot, currentSnapshot)
    }

    val templateJson = remember(state.scene) {
        val slots = buildList {
            state.scene.layers.forEachIndexed { idx, layer ->
                when {
                    layer.kind == "text" -> add(
                        TemplateSlot(
                            key = "text_$idx",
                            label = layer.label.ifBlank { "Text ${idx + 1}" },
                            type = TemplateSlotType.TEXT,
                            defaultValue = layer.content,
                            description = "Text layer ${layer.id}",
                        ),
                    )
                    layer.mediaFill != null -> add(
                        TemplateSlot(
                            key = "media_$idx",
                            label = layer.label.ifBlank { "Media ${idx + 1}" },
                            type = TemplateSlotType.IMAGE,
                            defaultValue = layer.mediaFill?.uri.orEmpty(),
                            description = "Media layer ${layer.id}",
                        ),
                    )
                    layer.fillType == "color" -> add(
                        TemplateSlot(
                            key = "color_$idx",
                            label = layer.label.ifBlank { "Color ${idx + 1}" },
                            type = TemplateSlotType.COLOR,
                            defaultValue = String.format(Locale.US, "#%08X", layer.fillColor),
                            description = "Shape color ${layer.id}",
                        ),
                    )
                }
            }
        }
        val safeId = state.scene.title.lowercase(Locale.US)
            .replace(Regex("[^a-z0-9]+"), "_")
            .trim('_')
            .ifBlank { "elite_template" }
        EliteTemplate.encode(
            EliteTemplate(
                id = safeId,
                name = state.scene.title.ifBlank { "Untitled Template" },
                version = 1,
                slots = slots,
                payloadJson = "{\"width\":${state.scene.width},\"height\":${state.scene.height},\"fps\":${state.scene.fps}}",
            ),
        )
    }

    var syncResultText by remember { mutableStateOf<String?>(null) }
    var cfEndpoint by remember { mutableStateOf("https://mcp.elitemotion.app") }
    var cfToken by remember(state.scene.title) {
        val raw = state.scene.title.ifBlank { "session" }.hashCode().let { abs(it).toString(16) }
        mutableStateOf("em_$raw")
    }
    var cfSchema by remember { mutableStateOf("https://mcp.elitemotion.app/schema.json") }
    val pairingUri = remember(cfEndpoint, cfToken, cfSchema) {
        runCatching {
            CloudflarePairingPayload.encode(
                endpointUrl = cfEndpoint.trim(),
                token = cfToken.trim(),
                schemaUrl = cfSchema.trim(),
            )
        }.getOrElse { "" }
    }

    AppDialog(
        onDismissRequest = onDismiss,
        title = { Text("Power Tools", color = Am.OnDark) },
        text = {
            Column(
                Modifier
                    .fillMaxWidth()
                    .heightIn(max = 480.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text("RAM Preview Cache ($cachePercent% cached)", color = Am.OnDark, fontSize = 12.sp)
                Row(
                    Modifier
                        .fillMaxWidth()
                        .height(14.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Am.PanelInset),
                    horizontalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    segmentStates.forEach { seg ->
                        val color = when (seg) {
                            CacheSegmentState.CACHED -> Color(0xFF34D399)
                            CacheSegmentState.STALE -> Color(0xFFFBBF24)
                            CacheSegmentState.UNCACHED -> Color(0xFF2B2F36)
                        }
                        Box(Modifier.weight(1f).height(14.dp).background(color))
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    SmartToolChip("Mark Cached", selected = true) {
                        val playhead = state.frame.coerceIn(0, totalFrames - 1)
                        val end = (playhead + (totalFrames / 3).coerceAtLeast(3)).coerceAtMost(totalFrames - 1)
                        cacheBar.markRange(playhead, end, CacheSegmentState.CACHED)
                        cacheTick += 1
                    }
                    SmartToolChip("Invalidate", selected = false) {
                        cacheBar.invalidateRange(0, totalFrames - 1)
                        cacheTick += 1
                    }
                    SmartToolChip("Clear", selected = false) {
                        cacheBar.clear()
                        cacheTick += 1
                    }
                }

                ToolSectionDivider()
                Text("Asset Cleaner", color = Am.OnDark, fontSize = 12.sp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(ToolFieldShape)
                        .background(Am.PanelInset)
                        .padding(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            "Total media: ${state.scene.media.size}  ·  Unused: ${assetReport.unusedFiles.size}  ·  Duplicates: ${assetReport.duplicateGroups.size}",
                            color = Am.OnDark,
                            fontSize = 11.sp,
                        )
                        Text(
                            "Reclaimable: ${formatBytes(assetReport.totalReclaimableBytes)}",
                            color = Am.OnDarkDim,
                            fontSize = 11.sp,
                        )
                    }
                }
                SmartToolChip("Rescan Assets", selected = false) {
                    assetScanTick += 1
                    Toast.makeText(context, "Scanned ${state.scene.media.size} media record(s)", Toast.LENGTH_SHORT).show()
                }

                ToolSectionDivider()
                Text("Version Snapshot Diff", color = Am.OnDark, fontSize = 12.sp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(ToolFieldShape)
                        .background(Am.PanelInset)
                        .padding(10.dp),
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            if (diffResult.hasChanges()) {
                                "Added: ${diffResult.added.size}  ·  Removed: ${diffResult.removed.size}  ·  Changed: ${diffResult.changed.size}"
                            } else {
                                "No changes since baseline (${currentSnapshot.size} entries)"
                            },
                            color = Am.OnDark,
                            fontSize = 11.sp,
                        )
                        diffResult.added.entries.take(3).forEach { (k, v) ->
                            Text("+ $k = $v", color = Color(0xFF34D399), fontSize = 10.sp, maxLines = 1)
                        }
                        diffResult.removed.entries.take(3).forEach { (k, v) ->
                            Text("− $k = $v", color = Color(0xFFF87171), fontSize = 10.sp, maxLines = 1)
                        }
                        diffResult.changed.entries.take(3).forEach { (k, pair) ->
                            Text("~ $k: ${pair.first} → ${pair.second}", color = Color(0xFFFBBF24), fontSize = 10.sp, maxLines = 1)
                        }
                    }
                }
                SmartToolChip("Capture Baseline", selected = false) {
                    baselineSnapshot = buildSceneSnapshot(state.scene)
                    Toast.makeText(context, "Baseline captured (${baselineSnapshot.size} entries)", Toast.LENGTH_SHORT).show()
                }

                ToolSectionDivider()
                Text("Template Slots (${EliteTemplate.FILE_EXTENSION})", color = Am.OnDark, fontSize = 12.sp)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(ToolFieldShape)
                        .background(Am.PanelInset)
                        .padding(10.dp),
                ) {
                    Text(
                        templateJson.take(260) + if (templateJson.length > 260) "…" else "",
                        color = Am.OnDarkDim,
                        fontSize = 10.sp,
                        maxLines = 5,
                    )
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SmartToolChip("Copy .elitetpl", selected = true) {
                        copyText(context, "Elite Motion Template", templateJson)
                        Toast.makeText(context, "Template JSON copied", Toast.LENGTH_SHORT).show()
                    }
                    SmartToolChip("Test MultiCam Sync", selected = false) {
                        val ref = FloatArray(64) { i -> sin(i * 0.35).toFloat() * if (i in 12..30) 1f else 0.1f }
                        val shifted = FloatArray(64) { i ->
                            val src = i - 4
                            if (src in ref.indices) ref[src] else 0f
                        }
                        val offsetSamples = MultiCamSync.estimateOffsetSamples(ref, shifted, maxLag = 12)
                        syncResultText = "Estimated lag: $offsetSamples sample(s)"
                    }
                }
                syncResultText?.let { msg ->
                    Text(msg, color = Am.OnDarkDim, fontSize = 11.sp)
                }

                ToolSectionDivider()
                Text("Cloudflare QR Pairing URI", color = Am.OnDark, fontSize = 12.sp)
                SmartToolTextField(
                    value = cfEndpoint,
                    onValueChange = { cfEndpoint = it },
                    placeholder = "Endpoint URL",
                )
                SmartToolTextField(
                    value = cfToken,
                    onValueChange = { cfToken = it },
                    placeholder = "Pairing token",
                )
                SmartToolTextField(
                    value = cfSchema,
                    onValueChange = { cfSchema = it },
                    placeholder = "Schema URL",
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clip(ToolFieldShape)
                        .background(Am.PanelInset)
                        .padding(10.dp),
                ) {
                    Text(
                        if (pairingUri.isNotEmpty()) pairingUri else "Fill endpoint, token, and schema URL",
                        color = Am.OnDarkDim,
                        fontSize = 10.sp,
                        maxLines = 3,
                    )
                }
                SmartToolChip(
                    label = "Copy Pairing URI",
                    selected = pairingUri.isNotEmpty(),
                    enabled = pairingUri.isNotEmpty(),
                ) {
                    copyText(context, "Elite Motion Pairing URI", pairingUri)
                    Toast.makeText(context, "Pairing URI copied", Toast.LENGTH_SHORT).show()
                }
            }
        },
        confirmButton = { DialogPill("Done", onClick = onDismiss) },
        containerColor = Am.Field,
    )
}

@Composable
private fun SmartToolChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        Modifier
            .height(30.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (selected) Am.Accent else Am.Button)
            .alpha(if (enabled) 1f else 0.45f)
            .then(if (enabled) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Color.Black else Am.OnDark,
            fontSize = 11.sp,
            maxLines = 1,
        )
    }
}

@Composable
private fun SmartToolTextField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
) {
    Box(
        Modifier
            .fillMaxWidth()
            .clip(ToolFieldShape)
            .background(Am.PanelInset)
            .padding(horizontal = 10.dp, vertical = 8.dp),
    ) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = Am.OnDark, fontSize = 12.sp),
            cursorBrush = SolidColor(Am.Accent),
            modifier = Modifier.fillMaxWidth(),
            decorationBox = { inner ->
                if (value.isEmpty()) Text(placeholder, color = Am.OnDarkDim, fontSize = 12.sp)
                inner()
            },
        )
    }
}

@Composable
private fun ToolSectionDivider() {
    Box(
        Modifier
            .fillMaxWidth()
            .height(1.dp)
            .background(Am.Line),
    )
}

private fun buildSampleSpeechPcm(sampleRate: Int): FloatArray {
    val totalSamples = sampleRate * 2
    val out = FloatArray(totalSamples)
    val twoPi = 2.0 * PI
    for (i in 0 until totalSamples) {
        val tMs = (i.toLong() * 1000L) / sampleRate.toLong()
        val active = tMs in 0..450 || tMs in 900..1400
        out[i] = if (active) {
            (0.25 * sin(twoPi * 220.0 * i / sampleRate)).toFloat()
        } else {
            0.002f
        }
    }
    return out
}

private fun buildTranscriptWords(scene: Scene): List<TimedWord> {
    val textLayers = scene.layers.filter { it.kind == "text" }
    if (textLayers.isEmpty()) {
        return listOf(
            TimedWord("hello", 0L, 400L),
            TimedWord("world", 420L, 850L),
            TimedWord("heck", 900L, 1250L),
            TimedWord("welcome", 1300L, 1750L),
        )
    }
    val words = ArrayList<TimedWord>()
    for (layer in textLayers) {
        val tokens = layer.content.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (tokens.isEmpty()) continue
        val start = layer.startTime.toLong().coerceAtLeast(0L)
        val end = layer.endTime.toLong().coerceAtLeast(start + 400L)
        val step = ((end - start) / tokens.size).coerceAtLeast(100L)
        tokens.forEachIndexed { idx, token ->
            val wStart = start + idx * step
            val wEnd = (wStart + step).coerceAtLeast(wStart + 50L)
            words += TimedWord(token, wStart, wEnd)
        }
    }
    return words
}

private fun buildSceneSnapshot(scene: Scene): Map<String, String> {
    val map = linkedMapOf<String, String>()
    map["__meta__"] = "${scene.layers.size} layers @ ${scene.width}x${scene.height} (${scene.fps}fps)"
    scene.layers.forEach { layer ->
        map["L${layer.id}"] = "${layer.kind}:${layer.label.ifBlank { "Untitled" }}"
    }
    return map
}

private fun copyText(context: android.content.Context, label: String, text: String) {
    val clip = context.getSystemService(ClipboardManager::class.java)
    clip?.setPrimaryClip(ClipData.newPlainText(label, text))
}

private fun formatDecimal(value: Double, decimals: Int): String =
    String.format(Locale.US, "%.${decimals}f", value)

private fun formatSignedDecimal(value: Double, decimals: Int): String =
    String.format(Locale.US, "%+.${decimals}f", value)

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1024L * 1024L -> String.format(Locale.US, "%.2f MB", bytes.toDouble() / (1024.0 * 1024.0))
    bytes >= 1024L -> String.format(Locale.US, "%.1f KB", bytes.toDouble() / 1024.0)
    else -> "$bytes B"
}
