package app.absentmotion.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.R
import app.absentmotion.export.formatBytes
import app.absentmotion.platform.LocalContext
import app.absentmotion.platform.Toast
import app.absentmotion.tools.custom.InstalledTool
import app.absentmotion.tools.custom.ToolPolicy
import app.absentmotion.tools.custom.ToolStore
import app.absentmotion.tools.custom.ToolsChanged
import app.absentmotion.ui.theme.Am
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.ConcurrentHashMap

internal enum class ToolEditorTab {
    Files,
    Code,
    Logs,
}

internal object ToolRunLogs {
    private const val MAX_LINES = 250
    private val entries = ConcurrentHashMap<String, List<String>>()
    var version by mutableIntStateOf(0)
        private set

    fun append(toolKey: String, lines: List<String>, error: String? = null) {
        val next = buildList {
            entries[toolKey]?.let { addAll(it) }
            addAll(lines)
            if (!error.isNullOrBlank()) add("ERROR: $error")
        }
        if (next.isEmpty()) return
        entries[toolKey] = if (next.size > MAX_LINES) next.takeLast(MAX_LINES) else next
        version++
    }

    fun get(toolKey: String): List<String> = entries[toolKey].orEmpty()

    fun clear(toolKey: String) {
        entries.remove(toolKey)
        version++
    }
}

private val BinaryExtensions = setOf(
    "wasm", "png", "jpg", "jpeg", "webp", "gif", "bmp", "ico",
    "mp3", "wav", "ogg", "m4a", "flac", "opus", "mp4", "mkv", "mov",
    "bin", "param", "zip", "amtool", "so", "ttf", "otf", "woff", "woff2",
)

private fun isBinaryFile(path: String, bytes: ByteArray): Boolean {
    val ext = path.substringAfterLast('.', "").lowercase()
    if (ext in BinaryExtensions) return true
    val limit = minOf(bytes.size, 1024)
    for (i in 0 until limit) {
        if (bytes[i] == 0.toByte()) return true
    }
    return false
}

@Composable
internal fun ToolEditorSheet(
    tool: InstalledTool,
    policy: ToolPolicy,
    initialTab: ToolEditorTab = ToolEditorTab.Files,
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember(context, policy) { ToolStore(context, policy) }
    var tab by remember(tool.key, initialTab) { mutableStateOf(initialTab) }
    var files by remember(tool.key) { mutableStateOf<List<Pair<String, Long>>>(emptyList()) }
    var loadingFiles by remember(tool.key) { mutableStateOf(true) }
    var selectedPath by remember(tool.key) { mutableStateOf<String?>(null) }
    var editorText by remember(tool.key) { mutableStateOf("") }
    var savedText by remember(tool.key) { mutableStateOf("") }
    var binarySize by remember(tool.key) { mutableStateOf<Long?>(null) }
    var saving by remember(tool.key) { mutableStateOf(false) }

    fun openFile(path: String) {
        selectedPath = path
        binarySize = null
        tab = ToolEditorTab.Code
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching { File(tool.files, path).takeIf { it.isFile }?.readBytes() }.getOrNull()
            } ?: ByteArray(0)
            if (isBinaryFile(path, bytes)) {
                binarySize = bytes.size.toLong()
                editorText = ""
                savedText = ""
            } else {
                val text = bytes.decodeToString()
                binarySize = null
                editorText = text
                savedText = text
            }
        }
    }

    LaunchedEffect(tool.key) {
        loadingFiles = true
        val listed = withContext(Dispatchers.IO) {
            runCatching { store.listFiles(tool).map { path -> path to runCatching { File(tool.files, path).length() }.getOrDefault(0L) } }.getOrDefault(emptyList())
        }
        files = listed
        loadingFiles = false
        if (selectedPath == null && initialTab == ToolEditorTab.Code) {
            val preferred = listed.firstOrNull { it.first == tool.manifest.entry }?.first
                ?: listed.firstOrNull { it.first == "tool.json" }?.first
                ?: listed.firstOrNull()?.first
            if (preferred != null) openFile(preferred)
        }
    }

    val dirty = selectedPath != null && binarySize == null && editorText != savedText
    val logVersion = ToolRunLogs.version
    val logs = remember(tool.key, logVersion) { ToolRunLogs.get(tool.key) }

    ToolSheet(
        title = tool.manifest.name.ifEmpty { stringResource(R.string.ctool_editor_title) },
        onBack = onClose,
        scrollable = false,
        bottom = {
            if (tab == ToolEditorTab.Code && selectedPath != null && binarySize == null) {
                Column(Modifier.fillMaxWidth().background(Am.Card).padding(16.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        BigButton(
                            stringResource(R.string.ctool_editor_save),
                            Modifier.weight(1f),
                            enabled = !saving && dirty,
                        ) {
                            val path = selectedPath ?: return@BigButton
                            val text = editorText
                            saving = true
                            scope.launch {
                                try {
                                    val bytes = text.encodeToByteArray()
                                    withContext(Dispatchers.IO) { store.saveFile(tool, path, bytes) }
                                    files = files.map { if (it.first == path) path to bytes.size.toLong() else it }
                                    savedText = text
                                    ToolsChanged.bump()
                                    Toast.makeText(context, context.getString(R.string.ctool_editor_saved, path), Toast.LENGTH_SHORT).show()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Exception) {
                                    Toast.makeText(context, context.getString(R.string.ctool_editor_save_failed, path), Toast.LENGTH_LONG).show()
                                } finally {
                                    saving = false
                                }
                            }
                        }
                    }
                }
            } else if (tab == ToolEditorTab.Logs && logs.isNotEmpty()) {
                Column(Modifier.fillMaxWidth().background(Am.Card).padding(16.dp)) {
                    BigButton(
                        stringResource(R.string.ctool_clear_logs),
                        Modifier.fillMaxWidth(),
                        primary = false,
                    ) { ToolRunLogs.clear(tool.key) }
                }
            }
        },
    ) {
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Am.Card).padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            EditorTabButton(stringResource(R.string.ctool_editor_files), tab == ToolEditorTab.Files, Modifier.weight(1f)) { tab = ToolEditorTab.Files }
            EditorTabButton(stringResource(R.string.ctool_editor_code), tab == ToolEditorTab.Code, Modifier.weight(1f)) { tab = ToolEditorTab.Code }
            EditorTabButton(stringResource(R.string.ctool_editor_logs), tab == ToolEditorTab.Logs, Modifier.weight(1f)) { tab = ToolEditorTab.Logs }
        }
        Spacer(Modifier.height(12.dp))
        when (tab) {
            ToolEditorTab.Files -> {
                Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!loadingFiles && files.isEmpty()) {
                        Text(stringResource(R.string.ctool_editor_empty_files), Modifier.padding(vertical = 20.dp), color = Am.HomeDim, fontSize = 14.sp)
                    } else {
                        files.forEach { (path, fileSize) ->
                            val isSelected = path == selectedPath
                            Row(
                                Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
                                    .background(if (isSelected) Am.Navy else Am.Card)
                                    .border(1.dp, if (isSelected) Am.Navy else Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(12.dp))
                                    .clickable { openFile(path) }
                                    .padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        path,
                                        color = if (isSelected) Am.OnNavy else Am.Navy,
                                        fontSize = 14.sp,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = if (path == tool.manifest.entry || path == "tool.json") FontWeight.Bold else FontWeight.Normal,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        formatBytes(fileSize),
                                        color = if (isSelected) Am.OnNavy.copy(alpha = 0.75f) else Am.HomeDim,
                                        fontSize = 12.sp,
                                    )
                                }
                                Icon(HomeIcons.ChevronRight, null, Modifier.size(18.dp), tint = if (isSelected) Am.OnNavy else Am.HomeMid)
                            }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
            ToolEditorTab.Code -> {
                val path = selectedPath
                if (path == null) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.ctool_editor_pick_file), color = Am.HomeDim, fontSize = 14.sp)
                    }
                } else {
                    Column(Modifier.fillMaxSize()) {
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(Am.Card).padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(path + if (dirty) " *" else "", Modifier.weight(1f), color = Am.Navy, fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                stringResource(R.string.ctool_editor_files),
                                Modifier.clip(RoundedCornerShape(6.dp)).clickable { tab = ToolEditorTab.Files }.padding(horizontal = 8.dp, vertical = 4.dp),
                                color = Am.HomeAccent,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        val size = binarySize
                        if (size != null) {
                            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Am.Card).padding(16.dp)) {
                                Text(stringResource(R.string.ctool_editor_binary, formatBytes(size)), color = Am.HomeDim, fontSize = 14.sp)
                            }
                        } else {
                            Box(
                                Modifier.weight(1f).fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(Am.Card)
                                    .border(1.dp, Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                                    .verticalScroll(rememberScrollState())
                                    .horizontalScroll(rememberScrollState())
                                    .padding(12.dp),
                            ) {
                                BasicTextField(
                                    value = editorText,
                                    onValueChange = { editorText = it },
                                    modifier = Modifier.defaultMinSize(minWidth = 300.dp, minHeight = 240.dp),
                                    textStyle = TextStyle(color = Am.Navy, fontSize = 13.sp, lineHeight = 19.sp, fontFamily = FontFamily.Monospace),
                                    cursorBrush = SolidColor(Am.Accent),
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                    }
                }
            }
            ToolEditorTab.Logs -> {
                if (logs.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text(stringResource(R.string.ctool_no_logs), color = Am.HomeDim, fontSize = 14.sp)
                    }
                } else {
                    Box(
                        Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(Am.Card)
                            .border(1.dp, Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .verticalScroll(rememberScrollState())
                            .horizontalScroll(rememberScrollState())
                            .padding(12.dp),
                    ) {
                        SelectionContainer {
                            Text(
                                logs.joinToString("\n"),
                                color = Am.Navy,
                                fontSize = 12.sp,
                                lineHeight = 18.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorTabButton(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier.clip(RoundedCornerShape(9.dp))
            .background(if (selected) Am.Navy else Am.Card)
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Am.OnNavy else Am.HomeMid,
            fontSize = 14.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}
