package app.absentmotion.tools.custom

import app.absentmotion.R
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.net.InetAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.zip.GZIPOutputStream
import kotlin.concurrent.thread

class ToolUnrestrictedTest {
    @get:Rule val temp = TemporaryFolder()

    private val signer = TestSigner()
    private val keys = signer.keys
    private val samplePng = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x00, 0x00, 0x00, 0x0D)

    private fun refused(expectedId: Int, block: () -> Unit) {
        try {
            block()
            fail("expected ToolProblem($expectedId)")
        } catch (e: ToolProblem) {
            assertEquals(e.message, expectedId, e.text.id)
        }
    }

    @Test fun policyDefaultsAndJsLimitsMapping() {
        val strict = ToolPolicy.Strict
        assertFalse(strict.unrestricted)
        assertFalse(strict.allowUnsigned)
        assertFalse(strict.allowAnyFiles)
        assertFalse(strict.allowAnyLogo)
        assertFalse(strict.allowAllPerms)
        assertFalse(strict.allowAnyHost)
        assertFalse(strict.disableRateLimits)
        assertFalse(strict.jsUnrestricted)
        assertFalse(strict.wasmUnrestricted)
        assertEquals(20_000L, strict.timeoutMs)
        assertEquals(64, strict.memoryMb)
        assertEquals(1, strict.stackMb)
        assertEquals(64, strict.wasmMemoryMb)
        assertEquals(2_000_000_000L, strict.wasmFuel)
        assertEquals(100L * 1024L * 1024L, strict.maxFileBytes)

        assertEquals(JsLimits.Default, strict.toJsLimits())
        assertEquals(0, strict.toJsLimits().flags)
        assertEquals(JsLimits.Event, strict.toJsLimits(JsLimits.Event))

        val free = ToolPolicy.Unrestricted
        assertTrue(free.unrestricted)
        assertTrue(free.allowUnsigned)
        assertTrue(free.allowAnyFiles)
        assertTrue(free.allowAnyLogo)
        assertTrue(free.allowAllPerms)
        assertTrue(free.allowAnyHost)
        assertTrue(free.disableRateLimits)
        assertTrue(free.jsUnrestricted)
        assertTrue(free.wasmUnrestricted)
        assertEquals(0L, free.timeoutMs)
        assertEquals(0, free.memoryMb)
        assertEquals(8, free.stackMb)
        assertEquals(0, free.wasmMemoryMb)
        assertEquals(0L, free.wasmFuel)
        assertEquals(0L, free.maxFileBytes)

        val freeLimits = free.toJsLimits()
        assertEquals(JsLimits.FLAG_ALL, freeLimits.flags)
        assertEquals(0L, freeLimits.memory)
        assertEquals(8L shl 20, freeLimits.stack)
        assertEquals(0L, freeLimits.ticksBetweenCalls)
        assertEquals(0L, freeLimits.ticksTotal)
        assertEquals(0L, freeLimits.msBetweenCalls)
        assertEquals(0L, freeLimits.wasmFuel)
        assertEquals(0L, freeLimits.wasmMemory)
        assertEquals(0L, freeLimits.wasmModules)

        val rawUnrestricted = JsLimits.Unrestricted.toLongArray()
        assertEquals(9, rawUnrestricted.size)
        for (i in 0..7) assertEquals("index $i", 0L, rawUnrestricted[i])
        assertEquals(JsLimits.FLAG_ALL.toLong(), rawUnrestricted[8])

        val jsOnly = ToolPolicy(jsUnrestricted = true).toJsLimits()
        val expectedJsFlags = JsLimits.FLAG_JS_INTRINSICS or JsLimits.FLAG_JS_MODULES or JsLimits.FLAG_JS_ASYNC or JsLimits.FLAG_NO_FREEZE
        assertEquals(expectedJsFlags, jsOnly.flags)
        assertEquals(0, jsOnly.flags and JsLimits.FLAG_WASI)
        assertEquals(0, jsOnly.flags and JsLimits.FLAG_WASM_RELAXED)

        val wasmOnly = ToolPolicy(wasmUnrestricted = true).toJsLimits()
        assertEquals(JsLimits.FLAG_WASM_RELAXED or JsLimits.FLAG_WASI, wasmOnly.flags)
        assertEquals(0L, wasmOnly.wasmFuel)
        assertEquals(0L, wasmOnly.wasmModules)

        val noRate = ToolPolicy(disableRateLimits = true).toJsLimits()
        assertEquals(JsLimits.FLAG_UNLIMITED, noRate.flags)
        assertEquals(0L, noRate.ticksBetweenCalls)
        assertEquals(0L, noRate.ticksTotal)
        assertEquals(0L, noRate.msBetweenCalls)
    }

    @Test fun verificationAllowUnsignedFollowsPolicy() {
        assertEquals(ToolVerification.off, ToolVerification.allowUnsigned(ToolPolicy.Strict))
        assertTrue(ToolVerification.allowUnsigned(ToolPolicy.Unrestricted))
        assertTrue(ToolVerification.allowUnsigned(ToolPolicy(allowUnsigned = true)))
    }

    @Test fun strictPackageRefusesUnrestrictedFeatures() {
        val manifest = manifestJson().toByteArray()
        val source = "function run(i, am) { return 1 }".toByteArray()
        val logo = LOGO.toByteArray()

        refused(R.string.ctool_bad_name) {
            unzipTool(zipOf(mapOf("tool.json" to manifest, "main.js" to source, "logo.svg" to logo, "sub/helper.js" to source)), ToolPolicy.Strict)
        }
        refused(R.string.ctool_extra_file) {
            unzipTool(zipOf(mapOf("tool.json" to manifest, "main.js" to source, "logo.svg" to logo, "script.py" to "result = 1".toByteArray())), ToolPolicy.Strict)
        }
        refused(R.string.ctool_extra_file) {
            unzipTool(zipOf(mapOf("tool.json" to manifest, "main.js" to source, "logo.svg" to logo, "run.sh" to "echo hi".toByteArray())), ToolPolicy.Strict)
        }
        refused(R.string.ctool_too_big) {
            unzipTool(zipOf(mapOf("tool.json" to manifest, "main.js" to source, "logo.svg" to ByteArray(MAX_LOGO_BYTES + 1) { 'x'.code.toByte() })), ToolPolicy.Strict)
        }
        refused(R.string.ctool_unknown_permission) {
            parseManifest(manifestJson().replace("""{"media": true}""", "\"all\""), 64, ToolPolicy.Strict)
        }
        refused(R.string.ctool_missing_field) {
            parseManifest(manifestJson(extra = ", \"runtime\": \"python\""), 64, ToolPolicy.Strict)
        }
        refused(R.string.ctool_missing_field) {
            parseManifest(manifestJson(extra = ", \"entry\": \"sub/main.py\""), 64, ToolPolicy.Strict)
        }
        refused(R.string.ctool_missing_field) {
            parseManifest(manifestJson().replace("\"logo\": \"logo.svg\"", "\"logo\": \"icon.png\""), 64, ToolPolicy.Strict)
        }

        val selfClaim = parseManifest(manifestJson(perms = "\"theme\": true", extra = ", \"unrestricted\": true"), 64, ToolPolicy.Strict)
        assertEquals(setOf(Perm.Theme), selfClaim.perms)
        assertTrue(selfClaim.hosts.isEmpty())
    }

    @Test fun unrestrictedPackageAllowsFlexibleFilesManifestAndLogo() {
        val rawManifest = """{"id":"poly","name":"Poly","version":1,"api":2,"logo":"icon.png","creator":"dev","where":["home"],"runtime":"python","entry":"sub/app.py","permissions":"all"}"""
        val files = linkedMapOf(
            "tool.json" to rawManifest.toByteArray(),
            "sub/app.py" to "def run(x, am):\n    return x\n".toByteArray(),
            "sub/deep/helper.sh" to "echo ok\n".toByteArray(),
            "data/weights.bin" to byteArrayOf(1, 2, 3, 4),
            "bad.wav" to "not a real wav header".toByteArray(),
            "audio/fake.wav" to "not a real wav header".toByteArray(),
            "icon.png" to samplePng,
        )
        val unpacked = unzipTool(zipOf(files), ToolPolicy.Unrestricted)
        assertEquals(files.keys, unpacked.keys)
        assertArrayEquals(files["sub/app.py"], unpacked["sub/app.py"])
        assertArrayEquals(files["bad.wav"], unpacked["bad.wav"])
        assertArrayEquals(files["audio/fake.wav"], unpacked["audio/fake.wav"])

        val parsed = parseManifest(rawManifest, 64, ToolPolicy.Unrestricted)
        assertEquals("python", parsed.runtime)
        assertEquals("sub/app.py", parsed.entry)
        assertEquals(Perm.entries.toSet(), parsed.perms)
        assertEquals(listOf("*"), parsed.hosts)
        assertEquals(MAX_DOWNLOAD_MB, parsed.downloadMb)

        val selfClaim = parseManifest(manifestJson(perms = "\"theme\": true", extra = ", \"unrestricted\": true"), 64, ToolPolicy.Unrestricted)
        assertEquals(Perm.entries.toSet(), selfClaim.perms)
        assertEquals(listOf("*"), selfClaim.hosts)

        assertFalse(ToolLogo.validBytes(samplePng, allowAny = false))
        assertTrue(ToolLogo.validBytes(samplePng, allowAny = true))
        assertTrue(ToolLogo.validBytes("arbitrary logo".toByteArray(), allowAny = true))
        assertFalse(ToolLogo.validBytes(ByteArray(0), allowAny = true))
        assertTrue(ToolLogo.isPng(samplePng))
        assertFalse(ToolLogo.isPng(LOGO.toByteArray()))
        assertNotNull(ToolLogo.parse("<svg viewBox=\"0 0 100 100\"><rect width=\"100\" height=\"100\"/></svg>", allowAny = true))
        assertNull(ToolLogo.parse("   ", allowAny = true))
    }

    @Test fun unrestrictedPackageStillBlocksPathTraversal() {
        val manifest = manifestJson().toByteArray()
        val data = "x".toByteArray()
        for (bad in listOf("../evil.py", "sub/../../evil.js", "/etc/passwd", "sub\\evil.js", "C:evil.js", "sub//a.js", "sub/./a.js")) {
            refused(R.string.ctool_bad_name) {
                unzipTool(zipOf(mapOf("tool.json" to manifest, bad to data)), ToolPolicy.Unrestricted)
            }
        }
        for (badEntry in listOf("../evil.py", "/abs/run.sh", "sub/../../main.js", "a\\b.js")) {
            refused(R.string.ctool_bad_name) {
                parseManifest(manifestJson(extra = ", \"entry\": \"${badEntry.replace("\\", "\\\\")}\""), 64, ToolPolicy.Unrestricted)
            }
        }
    }

    @Test fun wrapRawFileSupportsScriptExtensions() {
        val cases = listOf(
            "demo.js" to "js",
            "module.mjs" to "js",
            "worker.cjs" to "js",
            "tool.py" to "python",
            "mod.wasm" to "wasm",
            "run.sh" to "shell",
        )
        for ((name, expectedRuntime) in cases) {
            assertTrue(name, ToolPackage.isRawScriptName(name))
            val content = "payload-$name".toByteArray()
            val zip = ToolPackage.wrapRawFile(name, content)
            val files = unzipTool(zip, ToolPolicy.Unrestricted)
            assertEquals(setOf("tool.json", name, "logo.svg"), files.keys)
            assertArrayEquals(content, files[name])
            assertEquals(ToolPackage.DEFAULT_LOGO_SVG, files.getValue("logo.svg").decodeToString())
            assertNotNull(ToolLogo.parse(files.getValue("logo.svg").decodeToString(), allowAny = false))

            val manifest = parseManifest(files.getValue("tool.json").decodeToString(), 64, ToolPolicy.Unrestricted)
            assertEquals(expectedRuntime, manifest.runtime)
            assertEquals(name, manifest.entry)
            assertEquals(Perm.entries.toSet(), manifest.perms)
            assertEquals(listOf("*"), manifest.hosts)
        }

        val prefixed = ToolPackage.wrapRawFile("dir/my script.py", "print('hi')".toByteArray())
        val prefixedFiles = unzipTool(prefixed, ToolPolicy.Unrestricted)
        assertTrue("my_script.py" in prefixedFiles)
        val prefixedManifest = parseManifest(prefixedFiles.getValue("tool.json").decodeToString(), 64, ToolPolicy.Unrestricted)
        assertEquals("python", prefixedManifest.runtime)
        assertEquals("my_script.py", prefixedManifest.entry)

        assertFalse(ToolPackage.isRawScriptName("tool.amtool"))
        assertFalse(ToolPackage.isRawScriptName("archive.zip"))
        assertFalse(ToolPackage.isRawScriptName("notes.txt"))
    }

    @Test fun netStrictVsUnrestricted() {
        assertNull(allowedHost("127.0.0.1", local = false, unrestricted = false))
        assertNull(allowedHost("localhost", local = false, unrestricted = false))
        assertEquals("127.0.0.1", allowedHost("127.0.0.1", local = false, unrestricted = true))
        assertEquals("localhost", allowedHost("localhost", local = false, unrestricted = true))
        assertEquals("127.0.0.1:8080", allowedHost("127.0.0.1:8080", local = false, unrestricted = true))
        assertEquals("*", allowedHost("*", local = false, unrestricted = true))
        assertNull(allowedHost("   ", local = false, unrestricted = true))

        for (blocked in listOf("http://api.github.com/", "http://127.0.0.1:8080/", "https://127.0.0.1/", "https://localhost:3000/")) {
            try {
                targetOf(blocked, listOf("api.github.com", "127.0.0.1", "localhost"), local = false, unrestricted = false)
                fail("expected strict refusal for $blocked")
            } catch (_: ToolStop) {
            }
        }

        targetOf("http://127.0.0.1:8080/api?k=v", emptyList(), local = false, unrestricted = true).let {
            assertEquals("http", it.scheme)
            assertEquals("127.0.0.1", it.host)
            assertEquals(8080, it.port)
            assertEquals("/api?k=v", it.path)
        }
        targetOf("http://localhost:3000/", emptyList(), local = false, unrestricted = true).let {
            assertEquals("http", it.scheme)
            assertEquals("localhost", it.host)
            assertEquals(3000, it.port)
        }
        targetOf("https://10.0.0.5:9443/x", emptyList(), local = false, unrestricted = true).let {
            assertEquals("https", it.scheme)
            assertEquals("10.0.0.5", it.host)
            assertEquals(9443, it.port)
        }
        for (badScheme in listOf("ftp://127.0.0.1/", "file:///etc/hosts")) {
            try {
                targetOf(badScheme, emptyList(), local = false, unrestricted = true)
                fail("expected refusal for $badScheme")
            } catch (_: ToolStop) {
            }
        }

        val gzipBytes = ByteArrayOutputStream().also { out ->
            GZIPOutputStream(out).use { it.write("compressed-ok".toByteArray(Charsets.UTF_8)) }
        }.toByteArray()

        ServerSocket(0, 10, InetAddress.getByName("127.0.0.1")).use { server ->
            val seenRequests = ArrayList<String>()
            val worker = thread(isDaemon = true) {
                repeat(3) { index ->
                    server.accept().use { sock ->
                        val reader = sock.getInputStream().bufferedReader(Charsets.ISO_8859_1)
                        val reqLine = reader.readLine().orEmpty()
                        val reqHeaders = ArrayList<String>()
                        var contentLength = 0
                        while (true) {
                            val line = reader.readLine() ?: break
                            if (line.isEmpty()) break
                            reqHeaders += line
                            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                                contentLength = line.substringAfter(':').trim().toIntOrNull() ?: 0
                            }
                        }
                        val bodyBuf = CharArray(contentLength)
                        var read = 0
                        while (read < contentLength) {
                            val n = reader.read(bodyBuf, read, contentLength - read)
                            if (n < 0) break
                            read += n
                        }
                        val reqBody = String(bodyBuf, 0, read)
                        synchronized(seenRequests) { seenRequests += "$reqLine|${reqHeaders.joinToString(";")}|$reqBody" }
                        val out = sock.getOutputStream()
                        when (index) {
                            0 -> {
                                val body = "created-body".toByteArray()
                                out.write("HTTP/1.1 201 Created\r\nContent-Length: ${body.size}\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                                out.write(body)
                            }
                            1 -> {
                                out.write("HTTP/1.1 200 OK\r\nContent-Encoding: gzip\r\nContent-Length: ${gzipBytes.size}\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                                out.write(gzipBytes)
                            }
                            else -> {
                                val body = "missing".toByteArray()
                                out.write("HTTP/1.1 404 Not Found\r\nContent-Length: ${body.size}\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                                out.write(body)
                            }
                        }
                        out.flush()
                    }
                }
            }

            val client = ToolHttp(emptyList(), local = false, unrestricted = true)
            val base = "http://127.0.0.1:${server.localPort}"
            val postAnswer = client.request("$base/echo", method = "POST", requestHeaders = mapOf("X-Test" to "yes"), body = "ping".toByteArray())
            assertEquals(201, postAnswer.status)
            assertEquals("created-body", postAnswer.body.decodeToString())

            val gzAnswer = client.request("$base/gz")
            assertEquals(200, gzAnswer.status)
            assertEquals("compressed-ok", gzAnswer.body.decodeToString())

            val notFound = client.request("$base/none")
            assertEquals(404, notFound.status)
            assertEquals("missing", notFound.body.decodeToString())

            worker.join(3000)
            assertTrue(seenRequests[0].startsWith("POST /echo HTTP/1.1|"))
            assertTrue(seenRequests[0].contains("X-Test: yes"))
            assertTrue(seenRequests[0].endsWith("|ping"))
        }

        ServerSocket(0, 10, InetAddress.getByName("127.0.0.1")).use { redirectServer ->
            val port = redirectServer.localPort
            val worker = thread(isDaemon = true) {
                redirectServer.accept().use { s ->
                    s.getInputStream().bufferedReader().readLine()
                    s.getOutputStream().write("HTTP/1.1 302 Found\r\nLocation: http://other.local:$port/final\r\n\r\n".toByteArray(Charsets.ISO_8859_1))
                }
                redirectServer.accept().use { s ->
                    s.getInputStream().bufferedReader().readLine()
                    s.getOutputStream().write("HTTP/1.1 200 OK\r\nContent-Length: 4\r\n\r\ndone".toByteArray(Charsets.ISO_8859_1))
                }
            }
            val redirectClient = ToolHttp(
                hosts = emptyList(),
                local = false,
                resolve = { listOf(InetAddress.getByName("127.0.0.1")) },
                open = { _, _ -> Socket("127.0.0.1", port) },
                unrestricted = true,
            )
            assertEquals("done", redirectClient.text("http://start.local:$port/start", 100))
            worker.join(3000)
        }
    }

    @Test fun storeUnrestrictedReviewListAndSaveFiles() {
        val root = temp.newFolder("tools-free")
        val store = ToolStore(root, 64, keys, ToolPolicy.Unrestricted)
        val manifest = """{"id":"unsigned-poly","name":"Unsigned Poly","version":1,"api":2,"logo":"logo.svg","creator":"local","where":["home"],"runtime":"python","entry":"sub/app.py","permissions":"all"}"""
        val files = linkedMapOf(
            "tool.json" to manifest.toByteArray(),
            "sub/app.py" to "result = 42\n".toByteArray(),
            "sub/helper.bin" to byteArrayOf(9, 8, 7),
            "logo.svg" to samplePng,
        )

        val review = reviewOf(files, 64, emptyList(), keys = keys, verify = true, policy = ToolPolicy.Unrestricted)
        assertFalse(review.signed)
        assertEquals("python", review.manifest.runtime)
        assertEquals("sub/app.py", review.manifest.entry)
        assertEquals(Perm.entries.toSet(), review.manifest.perms)

        refused(R.string.ctool_missing_file) {
            reviewOf(files, 64, emptyList(), keys = keys, verify = true, policy = ToolPolicy.Strict)
        }

        val installed = store.install(review)
        assertFalse(installed.signed)
        assertTrue(installed.usable(ToolPolicy.Unrestricted))
        assertEquals(ToolVerification.off, installed.usable(ToolPolicy.Strict))
        assertEquals(File(installed.files, "sub/app.py").canonicalPath, installed.entryFile().canonicalPath)
        assertArrayEquals(byteArrayOf(9, 8, 7), installed.file("sub/helper.bin", allowAny = true))
        assertNull(installed.file("../record.json", allowAny = true))

        assertEquals(
            listOf("logo.svg", "sub/app.py", "sub/helper.bin", "tool.json"),
            store.listFiles(installed),
        )

        store.saveFile(installed, "sub/nested/data.txt", "hello-store".toByteArray())
        val reloaded = store.find(installed.key)!!
        assertFalse(reloaded.changed)
        assertEquals("hello-store", reloaded.file("sub/nested/data.txt", allowAny = true)?.decodeToString())
        assertTrue("sub/nested/data.txt" in store.listFiles(reloaded))

        val updatedManifest = """{"id":"unsigned-poly","name":"Unsigned Poly","version":1,"api":2,"logo":"logo.svg","creator":"local","where":["home"],"runtime":"python","entry":"sub/app.py","permissions":{"theme":true,"network":{"hosts":["127.0.0.1:8080"]}}}"""
        store.saveFile(reloaded, "tool.json", updatedManifest.toByteArray())
        val afterManifest = store.find(installed.key)!!
        assertEquals(setOf(Perm.Theme, Perm.Network), afterManifest.approvedPerms)
        assertEquals(listOf("127.0.0.1:8080"), afterManifest.approvedHosts)

        for (bad in listOf("../record.json", "/tmp/evil", "sub/../../evil", "sub\\evil")) {
            try {
                store.saveFile(afterManifest, bad, "bad".toByteArray())
                fail("expected traversal refusal for $bad")
            } catch (_: ToolStop) {
            }
        }
    }
}
