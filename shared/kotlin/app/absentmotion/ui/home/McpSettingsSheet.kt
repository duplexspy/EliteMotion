package app.absentmotion.ui.home

import android.content.ClipData
import android.content.ClipboardManager
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.absentmotion.mcp.AndroidMcpTools
import app.absentmotion.mcp.CloudflareTunnelSnapshot
import app.absentmotion.mcp.McpAuth
import app.absentmotion.mcp.McpCloudflareBridge
import app.absentmotion.mcp.McpCloudflareConfig
import app.absentmotion.mcp.McpCommandLogEntry
import app.absentmotion.mcp.McpProtocolConstants
import app.absentmotion.mcp.McpServerConfig
import app.absentmotion.mcp.McpTunnelMode
import app.absentmotion.mcp.publicHealthUrl
import app.absentmotion.mcp.publicMcpUrl
import app.absentmotion.mcp.publicSchemaUrl
import app.absentmotion.platform.LocalContext
import app.absentmotion.platform.Toast
import app.absentmotion.ui.theme.Am
import kotlinx.coroutines.delay
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val PreviewResolutions = listOf(256, 384, 512, 720)
private val PreviewQualities = listOf(50, 70, 85, 95)

@Composable
internal fun McpSettingsSheet(
    config: McpServerConfig,
    running: Boolean,
    boundHost: String = config.effectiveHost(),
    boundPort: Int = config.port,
    activeClients: Int = 0,
    totalRequests: Long = 0L,
    lastError: String? = null,
    history: List<McpCommandLogEntry> = emptyList(),
    lanAddress: String? = null,
    onConfigChange: (McpServerConfig) -> Unit,
    onToggleServer: (Boolean) -> Unit,
    onClearHistory: () -> Unit = {},
    onClose: () -> Unit,
) {
    val context = LocalContext.current
    var revealToken by remember { mutableStateOf(false) }
    var portText by remember { mutableStateOf(config.port.toString()) }
    var portError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(config.port) {
        val current = portText.toIntOrNull()
        if (current != config.port) portText = config.port.toString()
    }

    val effectiveToken = remember(config.authToken) {
        config.authToken.ifBlank { McpAuth.generateToken() }
    }
    LaunchedEffect(config.authToken) {
        if (config.authToken.isBlank()) {
            onConfigChange(config.copy(authToken = effectiveToken))
        }
    }

    val displayHost = if (config.lanAccess) {
        lanAddress?.takeIf { it.isNotBlank() } ?: if (boundHost == "0.0.0.0") McpProtocolConstants.DEFAULT_HOST else boundHost
    } else {
        McpProtocolConstants.DEFAULT_HOST
    }
    val effectivePort = if (running && boundPort > 0) boundPort else config.port
    val connectionUrl = config.connectionUrl(displayHost = displayHost, boundPort = effectivePort)

    fun copyText(label: String, value: String, toastMessage: String) {
        val copied = runCatching {
            context.getSystemService(ClipboardManager::class.java)
                ?.setPrimaryClip(ClipData.newPlainText(label, value)) != null
        }.getOrDefault(false)
        if (copied) {
            Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
        } else {
            Toast.makeText(context, "Could not copy to clipboard", Toast.LENGTH_SHORT).show()
        }
    }

    ToolSheet(
        title = "AI Control Server (MCP)",
        onBack = onClose,
        scrollable = true,
    ) {
        Spacer(Modifier.height(8.dp))

        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Am.Card)
                .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val badgeColor = if (running) Color(0xFF22A06B) else Am.HomeDim
                Row(
                    Modifier.clip(RoundedCornerShape(999.dp))
                        .background(badgeColor.copy(alpha = 0.14f))
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(badgeColor))
                    Text(
                        if (running) "Running" else "Stopped",
                        color = badgeColor,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                    )
                }
                Text(
                    if (running) "$activeClients active · $totalRequests requests" else "Port $effectivePort",
                    color = Am.HomeMid,
                    fontSize = 12.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            if (!lastError.isNullOrBlank()) {
                Box(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(Color(0xFFD63A3A).copy(alpha = 0.12f))
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Text(lastError, color = Color(0xFFD63A3A), fontSize = 12.sp, lineHeight = 16.sp)
                }
            }
            SwitchRow(
                label = "Enable MCP Server",
                checked = running,
                enabled = true,
                onChange = { enable ->
                    val updated = config.copy(enabled = enable, authToken = effectiveToken)
                    onConfigChange(updated)
                    onToggleServer(enable)
                },
            )
            Text(
                "Lets Gemini, ChatGPT, or any MCP-compatible AI client send edit commands and fetch compact frame previews.",
                color = Am.HomeDim,
                fontSize = 12.sp,
                lineHeight = 17.sp,
            )
        }

        SectionTitle("Connection")
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Am.Card)
                .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Endpoint URL", color = Am.HomeDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Am.HomePanel)
                    .border(1.dp, Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                SelectionContainer {
                    Text(
                        connectionUrl,
                        color = Am.HomeInk,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                McpActionChip("Copy URL", Modifier.weight(1f), primary = true) {
                    copyText("MCP URL", connectionUrl, "MCP URL copied")
                }
                McpActionChip("Copy Client Config", Modifier.weight(1f)) {
                    val snippet = JSONObject()
                        .put(
                            "mcpServers",
                            JSONObject().put(
                                "absentmotion-android",
                                JSONObject()
                                    .put("url", connectionUrl)
                                    .put("headers", JSONObject().put("Authorization", "Bearer $effectiveToken")),
                            ),
                        )
                        .toString(2)
                    copyText("MCP Config", snippet, "Client config copied")
                }
            }
            Spacer(Modifier.height(2.dp))
            Text("Bind Address", color = Am.HomeDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                McpChoiceChip("127.0.0.1 (Local)", !config.lanAccess, Modifier.weight(1f)) {
                    onConfigChange(config.copy(host = McpProtocolConstants.DEFAULT_HOST, lanAccess = false, authToken = effectiveToken))
                }
                McpChoiceChip("LAN (0.0.0.0)", config.lanAccess, Modifier.weight(1f)) {
                    onConfigChange(config.copy(host = "0.0.0.0", lanAccess = true, authToken = effectiveToken))
                }
            }
            if (config.lanAccess) {
                Text(
                    "LAN mode allows devices on your local network to reach this server. Keep the bearer token private.",
                    color = Color(0xFFD98A0B),
                    fontSize = 12.sp,
                    lineHeight = 16.sp,
                )
            }
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Port", color = Am.HomeInk, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    if (portError != null) {
                        Text(portError.orEmpty(), color = Color(0xFFD63A3A), fontSize = 11.sp)
                    } else if (running) {
                        Text("Restart server to apply port or bind changes", color = Am.HomeDim, fontSize = 11.sp)
                    }
                }
                Box(
                    Modifier.width(96.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(Am.HomePanel)
                        .border(1.dp, Am.HomeLine.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    contentAlignment = Alignment.CenterEnd,
                ) {
                    BasicTextField(
                        value = portText,
                        onValueChange = { raw ->
                            val digits = raw.filter { it.isDigit() }.take(5)
                            portText = digits
                            val parsed = digits.toIntOrNull()
                            if (parsed == null || parsed !in 1..65535) {
                                portError = "Use 1–65535"
                            } else {
                                portError = null
                                onConfigChange(config.copy(port = parsed, authToken = effectiveToken))
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        textStyle = TextStyle(color = Am.HomeInk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.End),
                        cursorBrush = SolidColor(Am.Accent),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
            SwitchRow(
                label = "Allow remote edits",
                checked = config.allowRemoteEdits,
                enabled = true,
                onChange = { onConfigChange(config.copy(allowRemoteEdits = it, authToken = effectiveToken)) },
            )
        }

        SectionTitle("Authentication")
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Am.Card)
                .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Bearer Token", color = Am.HomeDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            val displayedToken = if (revealToken) effectiveToken else "•".repeat(20) + effectiveToken.takeLast(4)
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Am.HomePanel)
                    .border(1.dp, Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 12.dp, vertical = 10.dp),
            ) {
                SelectionContainer {
                    Text(
                        displayedToken,
                        color = Am.HomeInk,
                        fontSize = 13.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                    )
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                McpActionChip(if (revealToken) "Hide" else "Reveal", Modifier.weight(1f)) {
                    revealToken = !revealToken
                }
                McpActionChip("Copy Token", Modifier.weight(1f), primary = true) {
                    copyText("MCP Token", effectiveToken, "Bearer token copied")
                }
                McpActionChip("Regenerate", Modifier.weight(1f)) {
                    val fresh = McpAuth.generateToken()
                    onConfigChange(config.copy(authToken = fresh))
                    Toast.makeText(context, "New token generated", Toast.LENGTH_SHORT).show()
                }
            }
        }

        SectionTitle("Previews & AI Schema")
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Am.Card)
                .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text("Preview Max Resolution", color = Am.HomeDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewResolutions.forEach { size ->
                    McpChoiceChip("${size}px", config.previewMaxSide == size, Modifier.weight(1f)) {
                        onConfigChange(config.copy(previewMaxSide = size, authToken = effectiveToken))
                    }
                }
            }
            Text("Preview Quality", color = Am.HomeDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PreviewQualities.forEach { q ->
                    McpChoiceChip("$q%", config.previewQuality == q, Modifier.weight(1f)) {
                        onConfigChange(config.copy(previewQuality = q, authToken = effectiveToken))
                    }
                }
            }
            BigButton(
                label = "Copy OpenAPI / Gemini Schema",
                modifier = Modifier.fillMaxWidth(),
                primary = false,
            ) {
                val schema = AndroidMcpTools.exportCombinedSchemaJson(connectionUrl).toString(2)
                copyText("MCP Schema", schema, "OpenAPI & Gemini schema copied")
            }
            Text(
                "Schema endpoint: ${connectionUrl.removeSuffix("/mcp")}/schema (add ?format=gemini, openai, or openapi)",
                color = Am.HomeDim,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }

        McpCloudflareTunnelSection(
            mcpRunning = running,
            localPort = effectivePort,
            onCopy = { label, value, message -> copyText(label, value, message) },
        )

        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            SectionTitle("Command Log (${history.size})")
            if (history.isNotEmpty()) {
                Text(
                    "Clear",
                    Modifier.clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onClearHistory)
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    color = Am.HomeAccent,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(14.dp))
                .background(Am.Card)
                .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (history.isEmpty()) {
                Text(
                    "No commands received yet.",
                    color = Am.HomeDim,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(vertical = 8.dp),
                )
            } else {
                val fmt = remember { SimpleDateFormat("HH:mm:ss", Locale.US) }
                history.asReversed().take(50).forEach { entry ->
                    val statusColor = if (entry.ok) Color(0xFF22A06B) else Color(0xFFD63A3A)
                    Column(
                        Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(Am.HomePanel)
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Box(Modifier.size(7.dp).clip(CircleShape).background(statusColor))
                            Text(
                                entry.toolName ?: entry.method,
                                Modifier.weight(1f),
                                color = Am.HomeInk,
                                fontSize = 12.sp,
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                "${entry.durationMs}ms · ${fmt.format(Date(entry.timestampMs))}",
                                color = Am.HomeDim,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                            )
                        }
                        if (entry.detail.isNotBlank() || entry.argsSummary.isNotBlank()) {
                            Text(
                                "${entry.client} · ${entry.detail}${if (entry.argsSummary.isNotBlank()) " · ${entry.argsSummary}" else ""}",
                                color = Am.HomeMid,
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun McpChoiceChip(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Box(
        modifier.heightIn(min = 38.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) Am.Navy else Am.HomePanel)
            .border(1.dp, if (selected) Am.Navy else Am.HomeLine.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 7.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (selected) Am.OnNavy else Am.HomeInk,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun McpActionChip(
    label: String,
    modifier: Modifier = Modifier,
    primary: Boolean = false,
    onClick: () -> Unit,
) {
    Box(
        modifier.heightIn(min = 40.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (primary) Am.Accent else Am.HomePanel)
            .border(1.dp, if (primary) Am.Accent else Am.HomeLine.copy(alpha = 0.55f), RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp, vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (primary) Am.OnAccent else Am.Navy,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun McpCloudflareTunnelSection(
    mcpRunning: Boolean,
    localPort: Int,
    onCopy: (label: String, value: String, toastMessage: String) -> Unit,
) {
    var cfConfig by remember {
        mutableStateOf(McpCloudflareBridge.loadConfig?.invoke() ?: McpCloudflareConfig())
    }
    var snapshot by remember {
        mutableStateOf(McpCloudflareBridge.snapshotProvider?.invoke() ?: CloudflareTunnelSnapshot())
    }
    var revealCfToken by remember { mutableStateOf(false) }
    var logsExpanded by remember { mutableStateOf(false) }
    var localError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        while (true) {
            McpCloudflareBridge.snapshotProvider?.invoke()?.let { latest ->
                snapshot = latest
            }
            delay(1000L)
        }
    }

    fun persistConfig(updated: McpCloudflareConfig) {
        cfConfig = updated
        McpCloudflareBridge.saveConfig?.invoke(updated)
    }

    fun refreshSnapshot() {
        McpCloudflareBridge.snapshotProvider?.invoke()?.let { latest ->
            snapshot = latest
        }
    }

    val isActive = snapshot.running || snapshot.connecting
    val statusLabel: String
    val statusColor: Color
    when {
        !snapshot.binaryAvailable && !isActive -> {
            statusLabel = "Unavailable"
            statusColor = Color(0xFFD98A0B)
        }
        snapshot.connecting -> {
            statusLabel = "Connecting"
            statusColor = Color(0xFFD98A0B)
        }
        snapshot.running -> {
            statusLabel = "Live HTTPS"
            statusColor = Color(0xFF22A06B)
        }
        else -> {
            statusLabel = "Off"
            statusColor = Am.HomeDim
        }
    }

    SectionTitle("Cloudflare Tunnel")
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(Am.Card)
            .border(1.dp, Am.HomeLine.copy(alpha = 0.45f), RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                Modifier.clip(RoundedCornerShape(999.dp))
                    .background(statusColor.copy(alpha = 0.14f))
                    .padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(statusColor))
                Text(
                    statusLabel,
                    color = statusColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Text(
                if (snapshot.binaryAvailable) "cloudflared ready" else "Binary missing",
                color = Am.HomeMid,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Text(
            if (snapshot.binaryAvailable && snapshot.binaryPath.isNotBlank()) {
                "Binary: ${snapshot.binaryPath}"
            } else {
                "cloudflared not found. Install via Termux (pkg install cloudflared), place the binary in filesDir/mcp/cloudflared, or specify a custom path below."
            },
            color = if (snapshot.binaryAvailable) Am.HomeMid else Am.HomeDim,
            fontSize = 11.sp,
            fontFamily = if (snapshot.binaryAvailable) FontFamily.Monospace else FontFamily.Default,
            lineHeight = 15.sp,
            maxLines = 3,
            overflow = TextOverflow.Ellipsis,
        )

        val bannerError = localError?.takeIf { it.isNotBlank() } ?: snapshot.lastError.takeIf { it.isNotBlank() }
        if (bannerError != null) {
            Box(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFD63A3A).copy(alpha = 0.12f))
                    .padding(horizontal = 12.dp, vertical = 8.dp),
            ) {
                Text(bannerError, color = Color(0xFFD63A3A), fontSize = 12.sp, lineHeight = 16.sp)
            }
        }

        Text("Tunnel Mode", color = Am.HomeDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            McpChoiceChip("Off", cfConfig.mode == McpTunnelMode.NONE, Modifier.weight(1f)) {
                localError = null
                persistConfig(cfConfig.copy(mode = McpTunnelMode.NONE, enabled = false))
                if (isActive) {
                    McpCloudflareBridge.onStop?.invoke()
                    refreshSnapshot()
                }
            }
            McpChoiceChip("Quick Tunnel", cfConfig.mode == McpTunnelMode.QUICK_TUNNEL, Modifier.weight(1f)) {
                localError = null
                persistConfig(cfConfig.copy(mode = McpTunnelMode.QUICK_TUNNEL))
            }
            McpChoiceChip("Named Tunnel", cfConfig.mode == McpTunnelMode.NAMED_TUNNEL, Modifier.weight(1f)) {
                localError = null
                persistConfig(cfConfig.copy(mode = McpTunnelMode.NAMED_TUNNEL))
            }
        }

        if (cfConfig.mode == McpTunnelMode.QUICK_TUNNEL) {
            Text(
                "Starts a free temporary *.trycloudflare.com HTTPS URL forwarding to 127.0.0.1:$localPort.",
                color = Am.HomeDim,
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }

        if (cfConfig.mode == McpTunnelMode.NAMED_TUNNEL) {
            McpLabeledInputField(
                label = "Tunnel Token",
                value = cfConfig.tunnelToken,
                placeholder = "Paste Cloudflare tunnel token",
                secret = true,
                revealed = revealCfToken,
                onToggleReveal = { revealCfToken = !revealCfToken },
                onValueChange = { next ->
                    localError = null
                    persistConfig(cfConfig.copy(tunnelToken = next))
                },
            )
            McpLabeledInputField(
                label = "Custom Hostname",
                value = cfConfig.customHostname,
                placeholder = "mcp.example.com",
                onValueChange = { next ->
                    localError = null
                    persistConfig(cfConfig.copy(customHostname = next))
                },
            )
        }

        McpLabeledInputField(
            label = "cloudflared Binary Path (Optional)",
            value = cfConfig.cloudflaredPath,
            placeholder = "/data/data/com.termux/files/usr/bin/cloudflared",
            onValueChange = { next ->
                localError = null
                persistConfig(cfConfig.copy(cloudflaredPath = next))
                refreshSnapshot()
            },
        )

        SwitchRow(
            label = "Auto-start with MCP",
            checked = cfConfig.autoStartWithMcp,
            enabled = cfConfig.mode != McpTunnelMode.NONE,
            onChange = { checked ->
                persistConfig(cfConfig.copy(autoStartWithMcp = checked))
            },
        )

        if (!mcpRunning && !isActive && cfConfig.mode != McpTunnelMode.NONE) {
            Text(
                "Start the MCP Server above so the tunnel can forward traffic to a live local endpoint.",
                color = Color(0xFFD98A0B),
                fontSize = 11.sp,
                lineHeight = 15.sp,
            )
        }

        if (isActive) {
            BigButton(
                label = "Stop Tunnel",
                modifier = Modifier.fillMaxWidth(),
                primary = false,
            ) {
                localError = null
                persistConfig(cfConfig.copy(enabled = false))
                McpCloudflareBridge.onStop?.invoke()
                refreshSnapshot()
            }
        } else {
            BigButton(
                label = "Start Tunnel",
                modifier = Modifier.fillMaxWidth(),
                primary = true,
            ) {
                if (cfConfig.mode == McpTunnelMode.NONE) {
                    localError = "Select Quick Tunnel or Named Tunnel first."
                    return@BigButton
                }
                val validationError = cfConfig.validate()
                if (validationError != null) {
                    localError = validationError
                    return@BigButton
                }
                val startHandler = McpCloudflareBridge.onStart
                if (startHandler == null) {
                    localError = "Cloudflare tunnel service is not available on this platform."
                    return@BigButton
                }
                localError = null
                val updated = cfConfig.copy(enabled = true)
                persistConfig(updated)
                startHandler(updated, localPort)
                refreshSnapshot()
            }
        }

        if (snapshot.publicUrl.isNotBlank()) {
            Spacer(Modifier.height(2.dp))
            Text("Public HTTPS Endpoints", color = Am.HomeDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            val mcpUrl = publicMcpUrl(snapshot.publicUrl)
            val schemaUrl = publicSchemaUrl(snapshot.publicUrl, "gemini")
            val healthUrl = publicHealthUrl(snapshot.publicUrl)
            if (mcpUrl.isNotBlank()) {
                McpCopyableUrlRow("MCP", mcpUrl) {
                    onCopy("Public MCP URL", mcpUrl, "HTTPS MCP URL copied")
                }
            }
            if (schemaUrl.isNotBlank()) {
                McpCopyableUrlRow("Gemini Schema", schemaUrl) {
                    onCopy("Public Schema URL", schemaUrl, "HTTPS schema URL copied")
                }
            }
            if (healthUrl.isNotBlank()) {
                McpCopyableUrlRow("Health", healthUrl) {
                    onCopy("Public Health URL", healthUrl, "HTTPS health URL copied")
                }
            }
        }

        Row(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { logsExpanded = !logsExpanded }
                .padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                "Tunnel Logs (${snapshot.logs.size})",
                color = Am.HomeDim,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
            )
            Text(
                if (logsExpanded) "Hide" else "Show",
                color = Am.HomeAccent,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
            )
        }

        if (logsExpanded) {
            Box(
                Modifier.fillMaxWidth()
                    .heightIn(min = 56.dp, max = 180.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Am.HomePanel)
                    .border(1.dp, Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .padding(10.dp),
            ) {
                if (snapshot.logs.isEmpty()) {
                    Text(
                        "No tunnel logs yet.",
                        color = Am.HomeDim,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                    )
                } else {
                    Column(
                        Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        snapshot.logs.forEach { line ->
                            SelectionContainer {
                                Text(
                                    line,
                                    color = Am.HomeMid,
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 14.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun McpCopyableUrlRow(
    label: String,
    url: String,
    onCopy: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(label, color = Am.HomeMid, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Am.HomePanel)
                    .border(1.dp, Am.HomeLine.copy(alpha = 0.5f), RoundedCornerShape(10.dp))
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 10.dp, vertical = 9.dp),
            ) {
                SelectionContainer {
                    Text(
                        url,
                        color = Am.HomeInk,
                        fontSize = 12.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                    )
                }
            }
            McpActionChip("Copy", Modifier.width(64.dp), onClick = onCopy)
        }
    }
}

@Composable
private fun McpLabeledInputField(
    label: String,
    value: String,
    placeholder: String,
    secret: Boolean = false,
    revealed: Boolean = false,
    onToggleReveal: (() -> Unit)? = null,
    onValueChange: (String) -> Unit,
) {
    Column(
        Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, color = Am.HomeDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            if (secret && onToggleReveal != null) {
                Text(
                    if (revealed) "Hide" else "Reveal",
                    Modifier.clip(RoundedCornerShape(6.dp))
                        .clickable(onClick = onToggleReveal)
                        .padding(horizontal = 6.dp, vertical = 2.dp),
                    color = Am.HomeAccent,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
        Box(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(10.dp))
                .background(Am.HomePanel)
                .border(1.dp, Am.HomeLine.copy(alpha = 0.6f), RoundedCornerShape(10.dp))
                .padding(horizontal = 12.dp, vertical = 10.dp),
        ) {
            if (value.isEmpty()) {
                Text(
                    placeholder,
                    color = Am.HomeDim,
                    fontSize = 12.sp,
                    fontFamily = FontFamily.Monospace,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                visualTransformation = if (secret && !revealed) PasswordVisualTransformation() else VisualTransformation.None,
                textStyle = TextStyle(color = Am.HomeInk, fontSize = 12.sp, fontFamily = FontFamily.Monospace),
                cursorBrush = SolidColor(Am.Accent),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

