package app.absentmotion.mcp

import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.OutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.URLDecoder
import java.util.Locale
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong

data class McpServerSnapshot(
    val running: Boolean = false,
    val boundHost: String = McpProtocolConstants.DEFAULT_HOST,
    val boundPort: Int = McpProtocolConstants.DEFAULT_PORT,
    val activeClients: Int = 0,
    val totalRequests: Long = 0L,
    val lastError: String? = null,
    val startedAtMs: Long = 0L,
)

class AndroidMcpServer(
    private val dispatcher: McpDispatcher,
    private val configProvider: () -> McpServerConfig,
    private val serverVersion: String = McpProtocolConstants.DEFAULT_SERVER_VERSION,
    private val onStateChanged: ((McpServerSnapshot) -> Unit)? = null,
) {
    private val runningFlag = AtomicBoolean(false)
    private val activeClients = AtomicInteger(0)
    private val totalRequests = AtomicLong(0L)

    @Volatile
    private var serverSocket: ServerSocket? = null

    @Volatile
    private var acceptThread: Thread? = null

    @Volatile
    private var workerPool: ExecutorService? = null

    @Volatile
    private var currentHost: String = McpProtocolConstants.DEFAULT_HOST

    @Volatile
    private var currentPort: Int = McpProtocolConstants.DEFAULT_PORT

    @Volatile
    private var startedAtMs: Long = 0L

    @Volatile
    private var lastError: String? = null

    val isRunning: Boolean get() = runningFlag.get()
    val boundHost: String get() = currentHost
    val boundPort: Int get() = currentPort

    val snapshot: McpServerSnapshot
        get() = McpServerSnapshot(
            running = runningFlag.get(),
            boundHost = currentHost,
            boundPort = currentPort,
            activeClients = activeClients.get(),
            totalRequests = totalRequests.get(),
            lastError = lastError,
            startedAtMs = startedAtMs,
        )

    private fun emitState() {
        onStateChanged?.invoke(snapshot)
    }

    @Synchronized
    fun start(): McpServerSnapshot {
        if (runningFlag.get()) return snapshot
        val config = configProvider().sanitized()
        val bindHost = config.effectiveHost()
        val socket = try {
            val address = InetAddress.getByName(bindHost)
            ServerSocket(config.port, BACKLOG, address).apply {
                reuseAddress = true
            }
        } catch (e: IOException) {
            lastError = e.message ?: "Failed to bind $bindHost:${config.port}"
            emitState()
            return snapshot
        }

        serverSocket = socket
        currentHost = bindHost
        currentPort = socket.localPort
        startedAtMs = System.currentTimeMillis()
        lastError = null
        runningFlag.set(true)

        val pool = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "am-mcp-client").apply { isDaemon = true }
        }
        workerPool = pool

        val thread = Thread({ acceptLoop(socket, pool) }, "am-mcp-accept").apply {
            isDaemon = true
        }
        acceptThread = thread
        thread.start()
        emitState()
        return snapshot
    }

    @Synchronized
    fun stop(): McpServerSnapshot {
        if (!runningFlag.getAndSet(false) && serverSocket == null) return snapshot
        val socket = serverSocket
        serverSocket = null
        runCatching { socket?.close() }
        val thread = acceptThread
        acceptThread = null
        thread?.interrupt()
        val pool = workerPool
        workerPool = null
        if (pool != null) {
            pool.shutdownNow()
            runCatching { pool.awaitTermination(2, TimeUnit.SECONDS) }
        }
        runCatching { thread?.join(1000) }
        activeClients.set(0)
        startedAtMs = 0L
        emitState()
        return snapshot
    }

    private fun acceptLoop(socket: ServerSocket, pool: ExecutorService) {
        while (runningFlag.get() && !socket.isClosed) {
            val client = try {
                socket.accept()
            } catch (_: SocketException) {
                break
            } catch (e: IOException) {
                if (runningFlag.get()) {
                    lastError = e.message ?: "Accept error"
                    emitState()
                }
                break
            }
            if (!runningFlag.get()) {
                runCatching { client.close() }
                break
            }
            try {
                pool.execute { handleConnection(client) }
            } catch (_: RuntimeException) {
                runCatching { client.close() }
            }
        }
    }

    private fun handleConnection(socket: Socket) {
        activeClients.incrementAndGet()
        emitState()
        try {
            socket.use { sock ->
                sock.soTimeout = SOCKET_TIMEOUT_MS
                sock.tcpNoDelay = true
                val input = BufferedInputStream(sock.getInputStream())
                val output = sock.getOutputStream()
                val clientIp = sock.inetAddress?.hostAddress ?: "unknown"
                handleHttpRequest(input, output, clientIp)
            }
        } catch (_: Exception) {
        } finally {
            activeClients.decrementAndGet()
            emitState()
        }
    }

    private data class HttpRequest(
        val method: String,
        val path: String,
        val query: Map<String, String>,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private class PayloadTooLargeException : IOException("Request body exceeds limit.")
    private class BadRequestException(message: String) : IOException(message)

    private fun readHttpLine(input: BufferedInputStream, maxBytes: Int): String? {
        val out = ByteArrayOutputStream()
        while (true) {
            val b = input.read()
            if (b < 0) return if (out.size() == 0) null else out.toString(Charsets.ISO_8859_1.name())
            if (b == '\n'.code) {
                val bytes = out.toByteArray()
                val len = if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) bytes.size - 1 else bytes.size
                return String(bytes, 0, len, Charsets.ISO_8859_1)
            }
            if (out.size() >= maxBytes) throw BadRequestException("HTTP line too long.")
            out.write(b)
        }
    }

    private fun readExact(input: BufferedInputStream, count: Int): ByteArray {
        val buf = ByteArray(count)
        var offset = 0
        while (offset < count) {
            val read = input.read(buf, offset, count - offset)
            if (read < 0) throw EOFException("Unexpected end of request body.")
            offset += read
        }
        return buf
    }

    private fun readChunkedBody(input: BufferedInputStream): ByteArray {
        val out = ByteArrayOutputStream()
        while (true) {
            val sizeLine = readHttpLine(input, MAX_HEADER_LINE_BYTES)
                ?: throw BadRequestException("Incomplete chunked body.")
            val chunkSize = sizeLine.substringBefore(';').trim().toIntOrNull(16)
                ?: throw BadRequestException("Invalid chunk size.")
            if (chunkSize < 0) throw BadRequestException("Invalid chunk size.")
            if (chunkSize == 0) {
                var trailers = 0
                while (trailers < MAX_HEADERS) {
                    val trailer = readHttpLine(input, MAX_HEADER_LINE_BYTES) ?: break
                    if (trailer.isEmpty()) break
                    trailers++
                }
                break
            }
            if (out.size().toLong() + chunkSize.toLong() > McpProtocolConstants.MAX_BODY_BYTES.toLong()) {
                throw PayloadTooLargeException()
            }
            out.write(readExact(input, chunkSize))
            val crlf = readHttpLine(input, 4)
            if (crlf == null || crlf.isNotEmpty()) throw BadRequestException("Malformed chunk terminator.")
        }
        return out.toByteArray()
    }

    private fun parseQuery(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val map = LinkedHashMap<String, String>()
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val key = URLDecoder.decode(pair.substringBefore('='), Charsets.UTF_8.name())
            val value = if ('=' in pair) URLDecoder.decode(pair.substringAfter('='), Charsets.UTF_8.name()) else ""
            map[key] = value
        }
        return map
    }

    private fun parseRequest(input: BufferedInputStream): HttpRequest? {
        val requestLine = readHttpLine(input, MAX_HEADER_LINE_BYTES) ?: return null
        if (requestLine.isBlank()) return null
        val parts = requestLine.split(' ')
        if (parts.size < 2) throw BadRequestException("Malformed request line.")
        val method = parts[0].uppercase(Locale.ROOT)
        val rawTarget = parts[1]
        val path = rawTarget.substringBefore('?').ifEmpty { "/" }
        val query = parseQuery(rawTarget.substringAfter('?', "").takeIf { '?' in rawTarget })

        val headers = LinkedHashMap<String, String>()
        var headerCount = 0
        var totalHeaderBytes = 0
        while (true) {
            val line = readHttpLine(input, MAX_HEADER_LINE_BYTES) ?: throw BadRequestException("Truncated headers.")
            if (line.isEmpty()) break
            headerCount++
            totalHeaderBytes += line.length
            if (headerCount > MAX_HEADERS || totalHeaderBytes > MAX_TOTAL_HEADER_BYTES) {
                throw BadRequestException("Too many headers.")
            }
            val colon = line.indexOf(':')
            if (colon <= 0) throw BadRequestException("Malformed header.")
            val name = line.substring(0, colon).trim().lowercase(Locale.ROOT)
            val value = line.substring(colon + 1).trim()
            headers[name] = value
        }

        val transferEncoding = headers["transfer-encoding"]?.lowercase(Locale.ROOT)
        val body = if (transferEncoding == "chunked") {
            readChunkedBody(input)
        } else {
            val lenRaw = headers["content-length"]
            val len = if (lenRaw != null) {
                lenRaw.toLongOrNull()?.takeIf { it >= 0L } ?: throw BadRequestException("Invalid Content-Length.")
            } else {
                0L
            }
            if (len > McpProtocolConstants.MAX_BODY_BYTES.toLong()) throw PayloadTooLargeException()
            if (len > 0L) readExact(input, len.toInt()) else ByteArray(0)
        }
        return HttpRequest(method, path, query, headers, body)
    }

    private fun handleHttpRequest(input: BufferedInputStream, output: OutputStream, clientIp: String) {
        val config = configProvider().sanitized()
        val request = try {
            parseRequest(input) ?: return
        } catch (_: PayloadTooLargeException) {
            sendJson(output, 413, "Payload Too Large", jsonError("Request body exceeds ${McpProtocolConstants.MAX_BODY_BYTES} bytes."), null)
            return
        } catch (e: BadRequestException) {
            sendJson(output, 400, "Bad Request", jsonError(e.message ?: "Bad request."), null)
            return
        }

        totalRequests.incrementAndGet()
        val origin = request.headers["origin"]
        val host = request.headers["host"]
        val allowedOrigin = if (!origin.isNullOrEmpty() && McpAuth.isOriginAllowed(origin, config.lanAccess)) origin else null

        if (!McpAuth.isHostAllowed(host, config.lanAccess)) {
            sendJson(output, 403, "Forbidden", jsonError("Host header not allowed."), null)
            return
        }
        if (!McpAuth.isOriginAllowed(origin, config.lanAccess)) {
            sendJson(output, 403, "Forbidden", jsonError("Origin not allowed."), null)
            return
        }
        if (request.method == "OPTIONS") {
            sendPreflight(output, allowedOrigin)
            return
        }

        when (request.path) {
            "/health" -> {
                if (request.method != "GET") {
                    sendJson(output, 405, "Method Not Allowed", jsonError("Use GET for /health."), allowedOrigin)
                    return
                }
                val health = JSONObject()
                    .put("ok", true)
                    .put("server", McpProtocolConstants.SERVER_NAME)
                    .put("version", serverVersion)
                    .put("protocolVersion", McpProtocolConstants.DEFAULT_VERSION)
                    .put("lanAccess", config.lanAccess)
                    .put("authRequired", true)
                    .put("enabled", config.enabled)
                sendJson(output, 200, "OK", health, allowedOrigin)
            }
            "/mcp" -> {
                if (!requireAuth(output, config, request.headers["authorization"], allowedOrigin)) return
                if (request.method != "POST") {
                    sendJson(output, 405, "Method Not Allowed", jsonError("Use POST for /mcp."), allowedOrigin)
                    return
                }
                val bodyText = String(request.body, Charsets.UTF_8)
                val response = dispatcher.dispatchJson(bodyText, client = clientIp)
                if (response == null) {
                    sendEmpty(output, 202, "Accepted", allowedOrigin)
                } else {
                    sendBytes(
                        output = output,
                        statusCode = 200,
                        reason = "OK",
                        contentType = "application/json; charset=utf-8",
                        body = McpJsonRpc.serialize(response).toByteArray(Charsets.UTF_8),
                        allowedOrigin = allowedOrigin,
                    )
                }
            }
            "/preview.png" -> {
                if (!requireAuth(output, config, request.headers["authorization"], allowedOrigin)) return
                if (request.method != "GET") {
                    sendJson(output, 405, "Method Not Allowed", jsonError("Use GET for /preview.png."), allowedOrigin)
                    return
                }
                val bytes = dispatcher.latestPreviewPng()
                if (bytes == null || bytes.isEmpty()) {
                    sendJson(output, 404, "Not Found", jsonError("No preview available."), allowedOrigin)
                    return
                }
                val mime = if (bytes.size >= 3 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) {
                    "image/jpeg"
                } else {
                    "image/png"
                }
                sendBytes(
                    output = output,
                    statusCode = 200,
                    reason = "OK",
                    contentType = mime,
                    body = bytes,
                    allowedOrigin = allowedOrigin,
                    extraHeaders = listOf("Cache-Control: no-store"),
                )
            }
            "/schema" -> {
                if (!requireAuth(output, config, request.headers["authorization"], allowedOrigin)) return
                if (request.method != "GET") {
                    sendJson(output, 405, "Method Not Allowed", jsonError("Use GET for /schema."), allowedOrigin)
                    return
                }
                val baseHost = host?.takeIf { it.isNotBlank() } ?: "${if (config.lanAccess) McpProtocolConstants.DEFAULT_HOST else currentHost}:$currentPort"
                val endpointUrl = "http://$baseHost/mcp"
                val format = request.query["format"]
                sendJson(output, 200, "OK", dispatcher.schemaJson(endpointUrl, format), allowedOrigin)
            }
            else -> {
                sendJson(output, 404, "Not Found", jsonError("Unknown endpoint: ${request.path}"), allowedOrigin)
            }
        }
    }

    private fun requireAuth(
        output: OutputStream,
        config: McpServerConfig,
        authHeader: String?,
        allowedOrigin: String?,
    ): Boolean {
        if (McpAuth.isAuthorized(config.authToken, authHeader)) return true
        sendJson(
            output = output,
            statusCode = 401,
            reason = "Unauthorized",
            body = jsonError("Missing or invalid bearer token."),
            allowedOrigin = allowedOrigin,
            extraHeaders = listOf("WWW-Authenticate: Bearer realm=\"AbsentMotion MCP\""),
        )
        return false
    }

    private fun jsonError(message: String): JSONObject = JSONObject().put("error", message)

    private fun sendPreflight(output: OutputStream, allowedOrigin: String?) {
        val headers = buildList {
            add("HTTP/1.1 204 No Content")
            if (allowedOrigin != null) {
                add("Access-Control-Allow-Origin: $allowedOrigin")
                add("Vary: Origin")
            }
            add("Access-Control-Allow-Methods: GET, POST, OPTIONS")
            add("Access-Control-Allow-Headers: Authorization, Content-Type")
            add("Access-Control-Max-Age: 600")
            add("Content-Length: 0")
            add("Connection: close")
        }
        output.write((headers.joinToString("\r\n") + "\r\n\r\n").toByteArray(Charsets.ISO_8859_1))
        output.flush()
    }

    private fun sendEmpty(output: OutputStream, statusCode: Int, reason: String, allowedOrigin: String?) {
        sendBytes(output, statusCode, reason, "text/plain; charset=utf-8", ByteArray(0), allowedOrigin)
    }

    private fun sendJson(
        output: OutputStream,
        statusCode: Int,
        reason: String,
        body: JSONObject,
        allowedOrigin: String?,
        extraHeaders: List<String> = emptyList(),
    ) {
        sendBytes(
            output = output,
            statusCode = statusCode,
            reason = reason,
            contentType = "application/json; charset=utf-8",
            body = body.toString().toByteArray(Charsets.UTF_8),
            allowedOrigin = allowedOrigin,
            extraHeaders = extraHeaders,
        )
    }

    private fun sendBytes(
        output: OutputStream,
        statusCode: Int,
        reason: String,
        contentType: String,
        body: ByteArray,
        allowedOrigin: String?,
        extraHeaders: List<String> = emptyList(),
    ) {
        val headers = buildList {
            add("HTTP/1.1 $statusCode $reason")
            add("Content-Type: $contentType")
            add("Content-Length: ${body.size}")
            add("X-Content-Type-Options: nosniff")
            if (allowedOrigin != null) {
                add("Access-Control-Allow-Origin: $allowedOrigin")
                add("Vary: Origin")
            }
            addAll(extraHeaders)
            add("Connection: close")
        }
        output.write((headers.joinToString("\r\n") + "\r\n\r\n").toByteArray(Charsets.ISO_8859_1))
        if (body.isNotEmpty()) output.write(body)
        output.flush()
    }

    private companion object {
        const val BACKLOG = 32
        const val SOCKET_TIMEOUT_MS = 15_000
        const val MAX_HEADER_LINE_BYTES = 8192
        const val MAX_HEADERS = 64
        const val MAX_TOTAL_HEADER_BYTES = 16_384
    }
}
