package app.absentmotion.mcp

import org.json.JSONException
import org.json.JSONObject

enum class McpTunnelMode {
    NONE,
    QUICK_TUNNEL,
    NAMED_TUNNEL,
}

data class McpCloudflareConfig(
    val enabled: Boolean = false,
    val mode: McpTunnelMode = McpTunnelMode.QUICK_TUNNEL,
    val tunnelToken: String = "",
    val customHostname: String = "",
    val cloudflaredPath: String = "",
    val autoStartWithMcp: Boolean = false,
    val lastPublicUrl: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("enabled", enabled)
        .put("mode", mode.name)
        .put("tunnelToken", tunnelToken)
        .put("customHostname", customHostname)
        .put("cloudflaredPath", cloudflaredPath)
        .put("autoStartWithMcp", autoStartWithMcp)
        .put("lastPublicUrl", lastPublicUrl)

    fun encode(): String = toJson().toString()

    fun validate(): String? {
        if (tunnelToken.isNotEmpty() && containsWhitespaceOrControl(tunnelToken)) {
            return "Tunnel token must not contain whitespace or control characters."
        }
        if (cloudflaredPath.isNotEmpty() && containsWhitespaceOrControl(cloudflaredPath)) {
            return "cloudflared path must not contain whitespace or control characters."
        }
        if (mode == McpTunnelMode.NAMED_TUNNEL) {
            val trimmedHost = customHostname.trim()
            if (tunnelToken.isBlank() && trimmedHost.isEmpty()) {
                return "Named tunnel requires a tunnel token and a valid hostname."
            }
            if (tunnelToken.isBlank()) {
                return "Named tunnel requires a tunnel token."
            }
            if (trimmedHost.isNotEmpty() && !isValidHostname(trimmedHost)) {
                return "Invalid custom hostname: $trimmedHost"
            }
        }
        return null
    }

    fun buildArgs(localPort: Int): List<String> = when (mode) {
        McpTunnelMode.NONE -> emptyList()
        McpTunnelMode.QUICK_TUNNEL -> listOf(
            "tunnel",
            "--no-autoupdate",
            "--url",
            "http://127.0.0.1:$localPort",
        )
        McpTunnelMode.NAMED_TUNNEL -> listOf(
            "tunnel",
            "--no-autoupdate",
            "run",
            "--token",
            tunnelToken,
        )
    }

    companion object {
        fun fromJson(json: JSONObject): McpCloudflareConfig {
            val modeName = json.optString("mode", McpTunnelMode.QUICK_TUNNEL.name)
            val parsedMode = McpTunnelMode.entries.firstOrNull { it.name.equals(modeName, ignoreCase = true) }
                ?: McpTunnelMode.QUICK_TUNNEL
            return McpCloudflareConfig(
                enabled = json.optBoolean("enabled", false),
                mode = parsedMode,
                tunnelToken = json.optString("tunnelToken", ""),
                customHostname = json.optString("customHostname", ""),
                cloudflaredPath = json.optString("cloudflaredPath", ""),
                autoStartWithMcp = json.optBoolean("autoStartWithMcp", false),
                lastPublicUrl = json.optString("lastPublicUrl", ""),
            )
        }

        fun decode(raw: String?): McpCloudflareConfig {
            if (raw.isNullOrBlank()) return McpCloudflareConfig()
            return try {
                fromJson(JSONObject(raw))
            } catch (_: JSONException) {
                McpCloudflareConfig()
            }
        }
    }
}

data class CloudflareTunnelSnapshot(
    val running: Boolean = false,
    val connecting: Boolean = false,
    val publicUrl: String = "",
    val binaryAvailable: Boolean = false,
    val binaryPath: String = "",
    val lastError: String = "",
    val logs: List<String> = emptyList(),
)

object McpCloudflareBridge {
    @Volatile var snapshotProvider: (() -> CloudflareTunnelSnapshot)? = null
    @Volatile var loadConfig: (() -> McpCloudflareConfig)? = null
    @Volatile var saveConfig: ((McpCloudflareConfig) -> Unit)? = null
    @Volatile var onStart: ((McpCloudflareConfig, Int) -> Unit)? = null
    @Volatile var onStop: (() -> Unit)? = null
}

private val TRY_CLOUDFLARE_URL_REGEX = Regex("""https://[a-z0-9-]+\.trycloudflare\.com""")
private val TOKEN_FLAG_REGEX = Regex("""(--token(?:=|\s+))(\S+)""")
private val HOSTNAME_LABEL_REGEX = Regex("""^[a-zA-Z0-9](?:[a-zA-Z0-9-]{0,61}[a-zA-Z0-9])?$""")
private const val REDACTED_PLACEHOLDER = "[REDACTED]"

private fun containsWhitespaceOrControl(value: String): Boolean =
    value.any { it.isWhitespace() || it.code < 0x20 || it.code == 0x7F }

private fun isValidHostname(hostname: String): Boolean {
    if (hostname.isEmpty() || hostname.length > 253) return false
    if (containsWhitespaceOrControl(hostname)) return false
    if (hostname.contains("://") || hostname.contains('/') || hostname.contains(':')) return false
    val labels = hostname.split('.')
    if (labels.size < 2) return false
    return labels.all { label -> HOSTNAME_LABEL_REGEX.matches(label) }
}

private fun normalizePublicBaseUrl(baseUrl: String): String = baseUrl.trim().trimEnd('/')

fun extractTryCloudflareUrl(line: String): String? =
    TRY_CLOUDFLARE_URL_REGEX.find(line)?.value

fun redactToken(text: String, token: String): String {
    var result = text
    if (token.isNotEmpty()) {
        result = result.replace(token, REDACTED_PLACEHOLDER)
    }
    return TOKEN_FLAG_REGEX.replace(result) { match ->
        match.groupValues[1] + REDACTED_PLACEHOLDER
    }
}

fun publicMcpUrl(baseUrl: String): String {
    val base = normalizePublicBaseUrl(baseUrl)
    return if (base.isEmpty()) "" else "$base/mcp"
}

fun publicSchemaUrl(baseUrl: String, format: String = "gemini"): String {
    val base = normalizePublicBaseUrl(baseUrl)
    if (base.isEmpty()) return ""
    val cleanFormat = format.trim().ifEmpty { "gemini" }
    return "$base/schema?format=$cleanFormat"
}

fun publicHealthUrl(baseUrl: String): String {
    val base = normalizePublicBaseUrl(baseUrl)
    return if (base.isEmpty()) "" else "$base/health"
}

fun publicPreviewUrl(baseUrl: String): String {
    val base = normalizePublicBaseUrl(baseUrl)
    return if (base.isEmpty()) "" else "$base/preview"
}
