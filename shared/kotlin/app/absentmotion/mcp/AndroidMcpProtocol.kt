package app.absentmotion.mcp

import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.net.URI
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import java.util.Locale

object McpProtocolConstants {
    val SUPPORTED_VERSIONS: List<String> = listOf("2024-11-05", "2025-03-26", "2025-06-18")
    const val DEFAULT_VERSION: String = "2025-06-18"
    const val SERVER_NAME: String = "absentmotion-android"
    const val DEFAULT_SERVER_VERSION: String = "1.0.0"
    const val DEFAULT_HOST: String = "127.0.0.1"
    const val DEFAULT_PORT: Int = 8765
    const val DEFAULT_PREVIEW_MAX_SIDE: Int = 512
    const val DEFAULT_PREVIEW_QUALITY: Int = 70
    const val MAX_BODY_BYTES: Int = 4 shl 20
    const val MAX_LOG_ENTRIES: Int = 200
    const val ERR_PARSE: Int = -32700
    const val ERR_INVALID_REQUEST: Int = -32600
    const val ERR_METHOD_NOT_FOUND: Int = -32601
    const val ERR_INVALID_PARAMS: Int = -32602
    const val ERR_INTERNAL: Int = -32603
    const val ERR_FORBIDDEN: Int = -32001
    const val ERR_DISABLED: Int = -32002
}

data class McpServerConfig(
    val enabled: Boolean = false,
    val host: String = McpProtocolConstants.DEFAULT_HOST,
    val port: Int = McpProtocolConstants.DEFAULT_PORT,
    val lanAccess: Boolean = false,
    val authToken: String = "",
    val previewMaxSide: Int = McpProtocolConstants.DEFAULT_PREVIEW_MAX_SIDE,
    val previewQuality: Int = McpProtocolConstants.DEFAULT_PREVIEW_QUALITY,
    val allowRemoteEdits: Boolean = true,
) {
    fun effectiveHost(): String = if (lanAccess) "0.0.0.0" else McpProtocolConstants.DEFAULT_HOST

    fun sanitized(): McpServerConfig = copy(
        host = host.trim().ifEmpty { McpProtocolConstants.DEFAULT_HOST },
        port = port.coerceIn(0, 65535),
        previewMaxSide = previewMaxSide.coerceIn(64, 1280),
        previewQuality = previewQuality.coerceIn(10, 100),
    )

    fun connectionUrl(displayHost: String? = null, boundPort: Int = port): String {
        val resolvedHost = displayHost?.trim()?.takeIf { it.isNotEmpty() }
            ?: if (host == "0.0.0.0" || host.isBlank()) McpProtocolConstants.DEFAULT_HOST else host
        val formattedHost = if (resolvedHost.contains(':') && !resolvedHost.startsWith('[')) "[$resolvedHost]" else resolvedHost
        return "http://$formattedHost:$boundPort/mcp"
    }

    fun toJson(): JSONObject = JSONObject()
        .put("enabled", enabled)
        .put("host", host)
        .put("port", port)
        .put("lanAccess", lanAccess)
        .put("authToken", authToken)
        .put("previewMaxSide", previewMaxSide)
        .put("previewQuality", previewQuality)
        .put("allowRemoteEdits", allowRemoteEdits)

    companion object {
        fun fromJson(json: JSONObject): McpServerConfig = McpServerConfig(
            enabled = json.optBoolean("enabled", false),
            host = json.optString("host", McpProtocolConstants.DEFAULT_HOST),
            port = json.optInt("port", McpProtocolConstants.DEFAULT_PORT),
            lanAccess = json.optBoolean("lanAccess", false),
            authToken = json.optString("authToken", ""),
            previewMaxSide = json.optInt("previewMaxSide", McpProtocolConstants.DEFAULT_PREVIEW_MAX_SIDE),
            previewQuality = json.optInt("previewQuality", McpProtocolConstants.DEFAULT_PREVIEW_QUALITY),
            allowRemoteEdits = json.optBoolean("allowRemoteEdits", true),
        ).sanitized()
    }
}

sealed interface McpContent {
    fun toJson(): JSONObject

    data class Text(val text: String) : McpContent {
        override fun toJson(): JSONObject = JSONObject()
            .put("type", "text")
            .put("text", text)
    }

    data class Image(
        val base64Data: String,
        val mimeType: String = "image/jpeg",
        val width: Int = 0,
        val height: Int = 0,
    ) : McpContent {
        override fun toJson(): JSONObject = JSONObject()
            .put("type", "image")
            .put("data", base64Data)
            .put("mimeType", mimeType)
    }
}

data class McpToolDef(
    val name: String,
    val description: String,
    val inputSchema: JSONObject,
    val readOnly: Boolean = false,
    val destructive: Boolean = false,
    val idempotent: Boolean = readOnly,
    val openWorld: Boolean = false,
) {
    fun toMcpJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("description", description)
        .put("inputSchema", inputSchema)
        .put(
            "annotations",
            JSONObject()
                .put("readOnlyHint", readOnly)
                .put("destructiveHint", destructive)
                .put("idempotentHint", idempotent)
                .put("openWorldHint", openWorld),
        )

    fun toOpenAiFunctionJson(): JSONObject = JSONObject()
        .put("type", "function")
        .put(
            "function",
            JSONObject()
                .put("name", name)
                .put("description", description)
                .put("parameters", inputSchema),
        )

    fun toGeminiFunctionJson(): JSONObject = JSONObject()
        .put("name", name)
        .put("description", description)
        .put("parameters", inputSchema)
}

data class McpToolResult(
    val content: List<McpContent>,
    val isError: Boolean = false,
) {
    fun toJson(): JSONObject {
        val arr = JSONArray()
        for (item in content) arr.put(item.toJson())
        return JSONObject()
            .put("content", arr)
            .put("isError", isError)
    }

    companion object {
        fun text(value: String): McpToolResult = McpToolResult(listOf(McpContent.Text(value)), isError = false)
        fun json(value: JSONObject): McpToolResult = text(value.toString())
        fun json(value: JSONArray): McpToolResult = text(value.toString())
        fun error(message: String): McpToolResult = McpToolResult(listOf(McpContent.Text(message)), isError = true)

        fun preview(
            bytes: ByteArray,
            mimeType: String,
            caption: String,
            width: Int = 0,
            height: Int = 0,
        ): McpToolResult = McpToolResult(
            content = listOf(
                McpContent.Image(
                    base64Data = Base64.getEncoder().encodeToString(bytes),
                    mimeType = mimeType,
                    width = width,
                    height = height,
                ),
                McpContent.Text(caption),
            ),
            isError = false,
        )
    }
}

data class McpRequest(
    val id: Any?,
    val method: String,
    val params: JSONObject = JSONObject(),
    val jsonrpc: String = "2.0",
) {
    val isNotification: Boolean get() = id == null
}

data class McpError(
    val code: Int,
    val message: String,
    val data: Any? = null,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("code", code)
        .put("message", message)
        .also { obj -> if (data != null) obj.put("data", data) }
}

data class McpResponse(
    val id: Any?,
    val result: JSONObject? = null,
    val error: McpError? = null,
    val jsonrpc: String = "2.0",
) {
    fun toJson(): JSONObject {
        val obj = JSONObject()
            .put("jsonrpc", jsonrpc)
            .put("id", id ?: JSONObject.NULL)
        if (error != null) {
            obj.put("error", error.toJson())
        } else {
            obj.put("result", result ?: JSONObject())
        }
        return obj
    }

    companion object {
        fun ok(id: Any?, result: JSONObject): McpResponse = McpResponse(id = id, result = result, error = null)
        fun fail(id: Any?, code: Int, message: String, data: Any? = null): McpResponse =
            McpResponse(id = id, result = null, error = McpError(code, message, data))
    }
}

data class McpCommandLogEntry(
    val id: Long,
    val timestampMs: Long,
    val method: String,
    val toolName: String?,
    val argsSummary: String,
    val client: String,
    val ok: Boolean,
    val durationMs: Long,
    val detail: String,
)

object McpJsonRpc {
    sealed interface ParseResult {
        data class Success(val request: McpRequest) : ParseResult
        data class Failure(val response: McpResponse) : ParseResult
    }

    fun parse(raw: String): ParseResult {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) {
            return ParseResult.Failure(McpResponse.fail(null, McpProtocolConstants.ERR_PARSE, "Empty JSON payload."))
        }
        if (trimmed.startsWith('[')) {
            return ParseResult.Failure(McpResponse.fail(null, McpProtocolConstants.ERR_INVALID_REQUEST, "JSON-RPC batch arrays are not supported."))
        }
        if (!trimmed.startsWith('{')) {
            return ParseResult.Failure(McpResponse.fail(null, McpProtocolConstants.ERR_PARSE, "The message is not valid JSON."))
        }
        val obj = try {
            JSONObject(trimmed)
        } catch (_: JSONException) {
            return ParseResult.Failure(McpResponse.fail(null, McpProtocolConstants.ERR_PARSE, "The message is not valid JSON."))
        }
        if (obj.has("jsonrpc")) {
            val ver = obj.opt("jsonrpc")
            if (ver != "2.0") {
                return ParseResult.Failure(McpResponse.fail(null, McpProtocolConstants.ERR_INVALID_REQUEST, "jsonrpc version must be 2.0."))
            }
        }
        val rawId = if (obj.has("id")) obj.opt("id") else null
        val id = if (rawId === JSONObject.NULL) null else rawId
        if (id != null && id !is String && id !is Number) {
            return ParseResult.Failure(McpResponse.fail(null, McpProtocolConstants.ERR_INVALID_REQUEST, "The id must be a string, number, or null."))
        }
        val method = obj.opt("method") as? String
        if (method.isNullOrBlank()) {
            return ParseResult.Failure(McpResponse.fail(id, McpProtocolConstants.ERR_INVALID_REQUEST, "The message has no method."))
        }
        val params = if (obj.has("params") && obj.opt("params") !== JSONObject.NULL) {
            obj.optJSONObject("params")
                ?: return ParseResult.Failure(McpResponse.fail(id, McpProtocolConstants.ERR_INVALID_PARAMS, "The params must be an object."))
        } else {
            JSONObject()
        }
        return ParseResult.Success(McpRequest(id = id, method = method, params = params))
    }

    fun serialize(response: McpResponse): String = response.toJson().toString()

    fun buildInitializeResult(
        params: JSONObject,
        serverVersion: String = McpProtocolConstants.DEFAULT_SERVER_VERSION,
    ): JSONObject {
        val requested = params.optString("protocolVersion", "")
        val negotiated = if (requested in McpProtocolConstants.SUPPORTED_VERSIONS) requested else McpProtocolConstants.DEFAULT_VERSION
        return JSONObject()
            .put("protocolVersion", negotiated)
            .put("capabilities", JSONObject().put("tools", JSONObject().put("listChanged", false)))
            .put(
                "serverInfo",
                JSONObject()
                    .put("name", McpProtocolConstants.SERVER_NAME)
                    .put("version", serverVersion),
            )
            .put(
                "instructions",
                "Control and edit AbsentMotion Android projects. Times are in milliseconds and coordinates in project pixels. Use export_preview to inspect compact previews.",
            )
    }
}

object McpAuth {
    private val random = SecureRandom()

    fun generateToken(bytes: Int = 24): String {
        val size = bytes.coerceIn(16, 64)
        val buffer = ByteArray(size)
        random.nextBytes(buffer)
        return Base64.getUrlEncoder().withoutPadding().encodeToString(buffer)
    }

    fun constantTimeEquals(expected: String, actual: String): Boolean {
        if (expected.isEmpty() || actual.isEmpty()) return false
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            actual.toByteArray(Charsets.UTF_8),
        )
    }

    fun extractBearerToken(authorizationHeader: String?): String? {
        val header = authorizationHeader?.trim() ?: return null
        if (header.length < 8) return null
        if (!header.regionMatches(0, "Bearer ", 0, 7, ignoreCase = true)) return null
        val token = header.substring(7).trim()
        if (token.isEmpty() || token.any { it.isWhitespace() }) return null
        return token
    }

    fun isAuthorized(expectedToken: String, authorizationHeader: String?): Boolean {
        if (expectedToken.isBlank()) return false
        val provided = extractBearerToken(authorizationHeader) ?: return false
        return constantTimeEquals(expectedToken, provided)
    }

    fun isLoopbackAddress(address: String?): Boolean {
        val raw = address?.trim()?.lowercase(Locale.ROOT) ?: return false
        val clean = raw.removePrefix("[").removeSuffix("]").substringBefore('%')
        if (clean == "localhost" || clean == "::1" || clean == "0:0:0:0:0:0:0:1") return true
        return clean.startsWith("127.")
    }

    private fun isPrivateLanHost(host: String): Boolean {
        val clean = host.trim().lowercase(Locale.ROOT).removePrefix("[").removeSuffix("]").substringBefore('%')
        if (isLoopbackAddress(clean)) return true
        if (clean.endsWith(".local")) return true
        if (clean.startsWith("fe80:") || clean.startsWith("fc") || clean.startsWith("fd")) return true
        val parts = clean.split('.')
        if (parts.size != 4) return false
        val octets = parts.map { it.toIntOrNull() ?: return false }
        if (octets.any { it !in 0..255 }) return false
        val a = octets[0]
        val b = octets[1]
        return a == 10 || (a == 192 && b == 168) || (a == 172 && b in 16..31)
    }

    fun isOriginAllowed(originHeader: String?, lanAccess: Boolean): Boolean {
        val origin = originHeader?.trim()
        if (origin.isNullOrEmpty()) return true
        if (origin.equals("null", ignoreCase = true)) return false
        val uri = runCatching { URI(origin) }.getOrNull() ?: return false
        val scheme = uri.scheme?.lowercase(Locale.ROOT) ?: return false
        if (scheme != "http" && scheme != "https") return false
        val host = uri.host ?: return false
        if (isLoopbackAddress(host)) return true
        return lanAccess && isPrivateLanHost(host)
    }

    fun isHostAllowed(hostHeader: String?, lanAccess: Boolean): Boolean {
        val raw = hostHeader?.trim()
        if (raw.isNullOrEmpty()) return true
        val host = if (raw.startsWith('[')) {
            raw.substringBefore(']') + "]"
        } else {
            raw.substringBefore(':')
        }
        if (isLoopbackAddress(host)) return true
        return lanAccess && isPrivateLanHost(host)
    }
}
