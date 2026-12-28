package app.absentmotion.tools.custom

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.io.OutputStream
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class ToolStop(message: String) : Exception(message)

private val Label = Regex("[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?")
private val LocalNames = listOf("localhost", "local", "internal", "lan", "home.arpa", "intranet", "corp", "localdomain", "home")

internal fun ipv4Literal(host: String) = host.split('.').let { parts -> parts.size == 4 && parts.all { p -> p.isNotEmpty() && p.length <= 3 && p.all(Char::isDigit) && p.toInt() <= 255 } }

internal fun allowedHost(entry: String, local: Boolean, unrestricted: Boolean = false): String? {
    if (unrestricted) {
        val trimmed = entry.trim().lowercase()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() || it.isISOControl() }) return null
        return trimmed
    }
    val host = entry.substringBeforeLast(':', entry)
    val port = if (':' in entry) entry.substringAfterLast(':').toIntOrNull()?.takeIf { it in 1..65535 && it != 443 } ?: return null else null
    if (host.length > 253 || host != host.lowercase() || host.any { it.code > 127 }) return null
    if (ipv4Literal(host)) return if (local) entry else null
    val labels = host.split('.')
    if (labels.size < 2 || !labels.all { Label.matches(it) } || labels.last().all(Char::isDigit) || labels.last().startsWith("0x")) return null
    if (!local && LocalNames.any { host == it || host.endsWith(".$it") }) return null
    return if (port == null) host else "$host:$port"
}

internal class Target(val host: String, val port: Int, val path: String, val url: String, val scheme: String = "https")

internal fun targetOf(url: String, hosts: List<String>, local: Boolean, unrestricted: Boolean = false): Target {
    if (!unrestricted && (url.length > 2048 || url.any { it.isWhitespace() || it.isISOControl() || it == '\\' })) throw ToolStop("bad address")
    if (unrestricted && url.any { it.isISOControl() }) throw ToolStop("bad address")
    val uri = runCatching { URI(url) }.getOrNull() ?: throw ToolStop("bad address")
    val scheme = uri.scheme?.lowercase() ?: throw ToolStop("bad address")
    if (unrestricted) {
        if (scheme != "https" && scheme != "http") throw ToolStop("only http:// and https:// addresses are allowed: $url")
    } else {
        if (scheme != "https") throw ToolStop("only https:// addresses are allowed: $url")
        if (uri.rawUserInfo != null) throw ToolStop("bad address: $url")
    }
    val host = (uri.host ?: throw ToolStop("bad address: $url")).lowercase().removePrefix("[").removeSuffix("]")
    val defaultPort = if (scheme == "http") 80 else 443
    val port = if (uri.port == -1) defaultPort else uri.port
    if (!unrestricted) {
        val key = if (port == 443) host else "$host:$port"
        if (key !in hosts || allowedHost(key, local, false) == null) throw ToolStop("this tool may not connect to $key")
    }
    val path = (uri.rawPath?.takeIf { it.isNotEmpty() } ?: "/") + (uri.rawQuery?.let { "?$it" } ?: "")
    return Target(host, port, path, url, scheme)
}

internal fun publicAddress(address: InetAddress): Boolean {
    if (address.isAnyLocalAddress || address.isLoopbackAddress || address.isLinkLocalAddress || address.isSiteLocalAddress || address.isMulticastAddress) return false
    val b = address.address.map { it.toInt() and 0xFF }
    if (address is Inet4Address) return publicV4(b)
    if (address is Inet6Address) {
        if (b[0] and 0xFE == 0xFC) return false
        if (b[0] == 0xFE && b[1] and 0xC0 == 0xC0) return false
        if (b.subList(0, 10).all { it == 0 } && (b[10] == 0xFF && b[11] == 0xFF || b[10] == 0 && b[11] == 0)) return publicV4(b.subList(12, 16))
        if (b[0] == 0x00 && b[1] == 0x64 && b[2] == 0xFF && b[3] == 0x9B) return b[4] == 0 && b[5] == 0 && publicV4(b.subList(12, 16))
        if (b[0] == 0x20 && b[1] == 0x02) return publicV4(b.subList(2, 6))
        if (b[0] == 0x20 && b[1] == 0x01 && (b[2] == 0x0D && b[3] == 0xB8 || b[2] == 0 && b[3] == 0)) return false
        return true
    }
    return false
}

private fun publicV4(b: List<Int>): Boolean = !(
    b[0] == 0 || b[0] == 10 || b[0] == 127 || b[0] >= 224 ||
        b[0] == 100 && b[1] in 64..127 || b[0] == 169 && b[1] == 254 || b[0] == 172 && b[1] in 16..31 ||
        b[0] == 192 && b[1] == 168 || b[0] == 192 && b[1] == 0 && (b[2] == 0 || b[2] == 2) ||
        b[0] == 198 && b[1] in 18..19 || b[0] == 198 && b[1] == 51 && b[2] == 100 || b[0] == 203 && b[1] == 0 && b[2] == 113
    )

internal class HttpAnswer(val status: Int, val headers: Map<String, String>, val body: ByteArray)

internal class ToolHttp(
    private val hosts: List<String>,
    private val local: Boolean,
    private val resolve: (String) -> List<InetAddress> = { InetAddress.getAllByName(it).toList() },
    private val open: ((InetAddress, Target) -> Socket)? = null,
    private val stopped: () -> Boolean = { false },
    private val totalMs: Long = TOTAL_MS,
    private val unrestricted: Boolean = false,
) {
    @Volatile private var live: Socket? = null

    fun abort() { runCatching { live?.close() } }

    fun text(url: String, limit: Int): String = ByteArrayOutputStream().also { get(url, if (unrestricted) Long.MAX_VALUE else limit.toLong(), it) }.toByteArray().decodeToString()

    fun file(url: String, limit: Long, into: File) {
        var finished = false
        try {
            into.outputStream().use { get(url, if (unrestricted) Long.MAX_VALUE else limit, it) }
            finished = true
        } finally {
            if (!finished) into.delete()
        }
    }

    fun request(url: String, method: String = "GET", requestHeaders: Map<String, String> = emptyMap(), body: ByteArray? = null, limit: Long = Long.MAX_VALUE): HttpAnswer {
        val out = ByteArrayOutputStream()
        val meta = send(url, method, requestHeaders, body, if (unrestricted) Long.MAX_VALUE else limit, out)
        return HttpAnswer(meta.first, meta.second, out.toByteArray())
    }

    private fun get(url: String, limit: Long, out: OutputStream) {
        send(url, "GET", emptyMap(), null, limit, out)
    }

    private fun send(url: String, method: String, requestHeaders: Map<String, String>, requestBody: ByteArray?, limit: Long, out: OutputStream): Pair<Int, Map<String, String>> {
        val deadline = if (unrestricted || totalMs <= 0L) Long.MAX_VALUE else System.nanoTime() + totalMs * 1_000_000
        fun late() { if (!unrestricted && System.nanoTime() > deadline) throw ToolStop("the server took too long") }
        var target = targetOf(url, hosts, local, unrestricted)
        var hops = 0
        var activeMethod = if (unrestricted) method.uppercase() else "GET"
        var activeBody = if (unrestricted) requestBody else null
        while (unrestricted || hops <= MAX_REDIRECTS) {
            hops++
            val addresses = runCatching { resolve(target.host) }.getOrNull().orEmpty()
            if (addresses.isEmpty()) throw ToolStop("could not find ${target.host}")
            if (!unrestricted && !local && !addresses.all(::publicAddress)) throw ToolStop("${target.host} points inside your network")
            if (stopped()) throw ToolStop("stopped")
            val socketFactory: () -> Socket = {
                open?.invoke(addresses.first(), target)
                    ?: if (target.scheme == "http") plainSocket(addresses.first(), target, unrestricted) { live = it; if (stopped()) it.close() }
                    else tlsSocket(addresses.first(), target, unrestricted) { live = it; if (stopped()) it.close() }
            }
            socketFactory().also { live = it }.use { socket ->
                socket.soTimeout = if (unrestricted) 0 else READ_MS
                val output = socket.getOutputStream()
                val defaultPort = if (target.scheme == "http") 80 else 443
                val hostHeader = if (target.port == defaultPort) target.host else if (':' in target.host) "[${target.host}]:${target.port}" else "${target.host}:${target.port}"
                val sendBody = activeBody
                val headerText = buildString {
                    append("$activeMethod ${target.path} HTTP/1.1\r\n")
                    append("Host: $hostHeader\r\n")
                    if (requestHeaders.keys.none { it.equals("user-agent", ignoreCase = true) }) append("User-Agent: AbsentMotion-Tool\r\n")
                    if (requestHeaders.keys.none { it.equals("accept-encoding", ignoreCase = true) }) append("Accept-Encoding: identity\r\n")
                    requestHeaders.forEach { (k, v) -> append("$k: $v\r\n") }
                    if (sendBody != null && requestHeaders.keys.none { it.equals("content-length", ignoreCase = true) }) append("Content-Length: ${sendBody.size}\r\n")
                    if (requestHeaders.keys.none { it.equals("connection", ignoreCase = true) }) append("Connection: close\r\n")
                    append("\r\n")
                }
                output.write(headerText.toByteArray(Charsets.US_ASCII))
                if (sendBody != null && sendBody.isNotEmpty()) output.write(sendBody)
                output.flush()
                val input = socket.getInputStream().buffered()
                val status = line(input, ::late, unrestricted).split(' ')
                val code = status.getOrNull(1)?.toIntOrNull() ?: throw ToolStop("bad answer from ${target.host}")
                if (!status[0].startsWith("HTTP/1.")) throw ToolStop("bad answer from ${target.host}")
                val headers = HashMap<String, String>()
                var headerBytes = 0
                while (true) {
                    late()
                    val h = line(input, ::late, unrestricted)
                    if (h.isEmpty()) break
                    headerBytes += h.length
                    if (!unrestricted && (headerBytes > MAX_HEADER_BYTES || headers.size > 100)) throw ToolStop("bad answer from ${target.host}")
                    val colon = h.indexOf(':')
                    if (colon > 0) headers[h.substring(0, colon).trim().lowercase()] = h.substring(colon + 1).trim()
                }
                if (code in REDIRECTS) {
                    val location = headers["location"]
                    if (location != null) {
                        val next = runCatching { URI(target.url).resolve(location).toString() }.getOrNull() ?: throw ToolStop("bad address")
                        target = targetOf(next, hosts, local, unrestricted)
                        if (code == 303 || (code in setOf(301, 302) && activeMethod == "POST")) {
                            activeMethod = "GET"
                            activeBody = null
                        }
                        return@use
                    }
                    if (!unrestricted) throw ToolStop("bad answer from ${target.host}")
                }
                if (!unrestricted && code != 200) throw ToolStop("${target.host} answered $code")
                val encoding = headers["content-encoding"]?.lowercase()
                if (!unrestricted && encoding != null && encoding != "identity") throw ToolStop("bad answer from ${target.host}")
                val length = headers["content-length"]?.toLongOrNull()
                if (!unrestricted && length != null && length > limit) throw ToolStop("the file is larger than the tool may download")
                val rawBody = when {
                    headers["transfer-encoding"]?.lowercase()?.contains("chunked") == true -> ChunkedInput(input, ::late, unrestricted)
                    length != null -> BoundedInput(input, length)
                    else -> input
                }
                val body = if (unrestricted && encoding == "gzip") java.util.zip.GZIPInputStream(rawBody) else if (unrestricted && encoding == "deflate") java.util.zip.InflaterInputStream(rawBody) else rawBody
                copyLimited(body, out, if (unrestricted) Long.MAX_VALUE else limit, ::late, unrestricted)
                if (!unrestricted && (rawBody as? BoundedInput)?.let { it.left > 0 } == true) throw ToolStop("the download was cut short")
                return code to headers
            }
        }
        throw ToolStop("too many redirects")
    }

    private fun copyLimited(input: InputStream, out: OutputStream, limit: Long, late: () -> Unit, unrestricted: Boolean) {
        val buffer = ByteArray(16 shl 10)
        var total = 0L
        while (true) {
            if (stopped()) throw ToolStop("stopped")
            late()
            val n = input.read(buffer)
            if (n < 0) break
            total += n
            if (!unrestricted && total > limit) throw ToolStop("the file is larger than the tool may download")
            out.write(buffer, 0, n)
        }
    }

    companion object {
        const val MAX_REDIRECTS = 5
        const val TOTAL_MS = 300_000L
        const val READ_MS = 30_000
        const val CONNECT_MS = 15_000
        const val MAX_HEADER_BYTES = 32 shl 10
        val REDIRECTS = setOf(301, 302, 303, 307, 308)
    }
}

private fun line(input: InputStream, late: () -> Unit, unrestricted: Boolean = false): String {
    val bytes = ByteArrayOutputStream()
    while (true) {
        late()
        val c = input.read()
        if (c < 0) throw ToolStop("the connection closed early")
        if (c == '\n'.code) break
        if (c != '\r'.code) bytes.write(c)
        if (!unrestricted && bytes.size() > 8192) throw ToolStop("bad answer")
    }
    return bytes.toString(Charsets.ISO_8859_1.name())
}

private class BoundedInput(private val input: InputStream, var left: Long) : InputStream() {
    override fun read(): Int = if (left <= 0) -1 else input.read().also { if (it >= 0) left-- }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (left <= 0) return -1
        val n = input.read(b, off, minOf(len.toLong(), left).toInt())
        if (n > 0) left -= n
        return n
    }
}

private class ChunkedInput(private val input: InputStream, private val late: () -> Unit, private val unrestricted: Boolean = false) : InputStream() {
    private var left = 0L
    private var done = false
    private fun next(): Boolean {
        if (done) return false
        if (left == 0L) {
            val size = line(input, late, unrestricted).substringBefore(';').trim().toLongOrNull(16) ?: throw ToolStop("bad answer")
            if (size < 0) throw ToolStop("bad answer")
            if (size == 0L) { done = true; return false }
            left = size
        }
        return true
    }
    override fun read(): Int = ByteArray(1).let { if (read(it, 0, 1) < 0) -1 else it[0].toInt() and 0xFF }
    override fun read(b: ByteArray, off: Int, len: Int): Int {
        if (!next()) return -1
        val n = input.read(b, off, minOf(len.toLong(), left).toInt())
        if (n < 0) throw ToolStop("the connection closed early")
        left -= n
        if (left == 0L) line(input, late, unrestricted)
        return n
    }
}

private fun plainSocket(address: InetAddress, target: Target, unrestricted: Boolean, track: (Socket) -> Unit): Socket {
    val raw = Socket()
    try {
        track(raw)
        raw.connect(InetSocketAddress(address, target.port), if (unrestricted) 0 else ToolHttp.CONNECT_MS)
        raw.soTimeout = if (unrestricted) 0 else ToolHttp.READ_MS
        return raw
    } catch (e: Exception) {
        raw.close()
        throw e
    }
}

private fun tlsSocket(address: InetAddress, target: Target, unrestricted: Boolean, track: (Socket) -> Unit): Socket {
    val raw = Socket()
    try {
        track(raw)
        raw.connect(InetSocketAddress(address, target.port), if (unrestricted) 0 else ToolHttp.CONNECT_MS)
        raw.soTimeout = if (unrestricted) 0 else ToolHttp.READ_MS
        val tls = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, target.host, target.port, true) as SSLSocket
        tls.sslParameters = tls.sslParameters.apply {
            endpointIdentificationAlgorithm = "HTTPS"
            if (!ipv4Literal(target.host) && ':' !in target.host) serverNames = listOf(SNIHostName(target.host))
        }
        tls.startHandshake()
        if (!unrestricted && !app.absentmotion.platform.PlatformFeatures.desktop && !HttpsURLConnection.getDefaultHostnameVerifier().verify(target.host, tls.session)) {
            tls.close()
            throw ToolStop("${target.host} did not prove who it is")
        }
        return tls
    } catch (e: Exception) {
        raw.close()
        throw e
    }
}
