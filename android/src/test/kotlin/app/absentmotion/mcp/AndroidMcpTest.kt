package app.absentmotion.mcp

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.net.Socket
import java.util.Base64

class AndroidMcpTest {
    private val pngSignature = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)

    private fun newDispatcher(
        config: McpServerConfig = McpServerConfig(enabled = true, authToken = "secret-token-123456"),
        maxLogEntries: Int = 50,
    ): Pair<McpDispatcher, InMemoryMcpCommandHandler> {
        val handler = InMemoryMcpCommandHandler(seedSample = true)
        val dispatcher = McpDispatcher(
            handler = handler,
            configProvider = { config },
            maxLogEntries = maxLogEntries,
        )
        return dispatcher to handler
    }

    @Test
    fun initializeNegotiatesProtocolVersionAndCapabilities() {
        val (dispatcher, _) = newDispatcher()
        val req = JSONObject()
            .put("jsonrpc", "2.0")
            .put("id", 1)
            .put("method", "initialize")
            .put("params", JSONObject().put("protocolVersion", "2024-11-05"))
        val res = dispatcher.dispatchJson(req.toString())!!
        val json = res.toJson()
        assertEquals("2.0", json.getString("jsonrpc"))
        assertEquals(1, json.getInt("id"))
        val result = json.getJSONObject("result")
        assertEquals("2024-11-05", result.getString("protocolVersion"))
        assertEquals(McpProtocolConstants.SERVER_NAME, result.getJSONObject("serverInfo").getString("name"))
        assertTrue(result.getJSONObject("capabilities").has("tools"))

        val fallback = dispatcher.dispatchJson(
            JSONObject()
                .put("jsonrpc", "2.0")
                .put("id", "init-2")
                .put("method", "initialize")
                .put("params", JSONObject().put("protocolVersion", "2099-01-01"))
                .toString(),
        )!!
        assertEquals(McpProtocolConstants.DEFAULT_VERSION, fallback.toJson().getJSONObject("result").getString("protocolVersion"))
    }

    @Test
    fun pingAndInitializedNotificationBehavePerSpec() {
        val (dispatcher, _) = newDispatcher()
        val ping = dispatcher.dispatchJson("""{"jsonrpc":"2.0","id":7,"method":"ping"}""")!!
        assertEquals(7, ping.toJson().getInt("id"))
        assertEquals(0, ping.toJson().getJSONObject("result").length())

        val notif = dispatcher.dispatchJson("""{"jsonrpc":"2.0","method":"notifications/initialized"}""")
        assertNull(notif)
    }

    @Test
    fun toolsListContainsAllRequiredCommandsAndHonorsEnabledFlag() {
        val (enabledDispatcher, _) = newDispatcher(McpServerConfig(enabled = true, authToken = "tok"))
        val listRes = enabledDispatcher.dispatchJson("""{"jsonrpc":"2.0","id":2,"method":"tools/list"}""")!!
        val tools = listRes.toJson().getJSONObject("result").getJSONArray("tools")
        val names = (0 until tools.length()).map { tools.getJSONObject(it).getString("name") }.toSet()
        val expected = setOf(
            "app_status",
            "list_projects",
            "open_project",
            "create_project",
            "get_project_info",
            "list_layers",
            "add_layer",
            "update_layer",
            "delete_layer",
            "set_keyframe",
            "add_effect",
            "remove_effect",
            "apply_expression",
            "set_playhead",
            "undo",
            "redo",
            "export_preview",
            "run_tool",
            "batch_commands",
        )
        assertTrue(names.containsAll(expected))
        for (i in 0 until tools.length()) {
            val t = tools.getJSONObject(i)
            assertTrue(t.has("inputSchema"))
            assertTrue(t.has("annotations"))
        }

        val (disabledDispatcher, _) = newDispatcher(McpServerConfig(enabled = false, authToken = "tok"))
        val disabledList = disabledDispatcher.dispatchJson("""{"jsonrpc":"2.0","id":3,"method":"tools/list"}""")!!
        assertEquals(0, disabledList.toJson().getJSONObject("result").getJSONArray("tools").length())

        val disabledCall = disabledDispatcher.dispatchJson(
            """{"jsonrpc":"2.0","id":4,"method":"tools/call","params":{"name":"app_status","arguments":{}}}""",
        )!!
        assertTrue(disabledCall.toJson().getJSONObject("result").getBoolean("isError"))
    }

    @Test
    fun invalidJsonAndUnknownMethodsReturnJsonRpcErrors() {
        val (dispatcher, _) = newDispatcher()

        val parseErr = dispatcher.dispatchJson("{not valid json")!!
        assertEquals(McpProtocolConstants.ERR_PARSE, parseErr.error!!.code)

        val batchErr = dispatcher.dispatchJson("""[{"jsonrpc":"2.0","id":1,"method":"ping"}]""")!!
        assertEquals(McpProtocolConstants.ERR_INVALID_REQUEST, batchErr.error!!.code)

        val noMethod = dispatcher.dispatchJson("""{"jsonrpc":"2.0","id":5}""")!!
        assertEquals(McpProtocolConstants.ERR_INVALID_REQUEST, noMethod.error!!.code)

        val unknownMethod = dispatcher.dispatchJson("""{"jsonrpc":"2.0","id":6,"method":"resources/list"}""")!!
        assertEquals(McpProtocolConstants.ERR_METHOD_NOT_FOUND, unknownMethod.error!!.code)

        val unknownTool = dispatcher.dispatchJson(
            """{"jsonrpc":"2.0","id":8,"method":"tools/call","params":{"name":"nonexistent_tool","arguments":{}}}""",
        )!!
        assertEquals(McpProtocolConstants.ERR_INVALID_PARAMS, unknownTool.error!!.code)

        val missingToolName = dispatcher.dispatchJson(
            """{"jsonrpc":"2.0","id":9,"method":"tools/call","params":{"arguments":{}}}""",
        )!!
        assertEquals(McpProtocolConstants.ERR_INVALID_PARAMS, missingToolName.error!!.code)

        val badArgsType = dispatcher.dispatchJson(
            """{"jsonrpc":"2.0","id":10,"method":"tools/call","params":{"name":"app_status","arguments":"oops"}}""",
        )!!
        assertEquals(McpProtocolConstants.ERR_INVALID_PARAMS, badArgsType.error!!.code)
    }

    @Test
    fun fullEditingLifecycleUndoRedoAndPermissionGating() {
        val (dispatcher, _) = newDispatcher()

        val create = dispatcher.callTool(
            "create_project",
            JSONObject().put("title", "Test Reel").put("width", 720).put("height", 1280).put("fps", 60).put("duration", 4.0),
        )
        assertFalse(create.isError)
        val projectId = JSONObject((create.content.first() as McpContent.Text).text).getString("id")

        val addLayer = dispatcher.callTool(
            "add_layer",
            JSONObject().put("project", projectId).put("kind", "text").put("name", "Title").put("text", "Hello").put("color", "#ff3366"),
        )
        assertFalse(addLayer.isError)
        val layerId = JSONObject((addLayer.content.first() as McpContent.Text).text).getLong("layer")

        assertFalse(dispatcher.callTool("update_layer", JSONObject().put("project", projectId).put("layer", layerId).put("opacity", 0.75)).isError)
        assertFalse(
            dispatcher.callTool(
                "set_keyframe",
                JSONObject().put("project", projectId).put("layer", layerId).put("property", "opacity").put("time", 500).put("value", 1.0).put("easing", "ease_out"),
            ).isError,
        )
        val addFx = dispatcher.callTool("add_effect", JSONObject().put("project", projectId).put("layer", layerId).put("effect", "glow"))
        assertFalse(addFx.isError)
        assertFalse(
            dispatcher.callTool(
                "apply_expression",
                JSONObject().put("project", projectId).put("layer", layerId).put("property", "rotation").put("expression", "sin(t * 2) * 15"),
            ).isError,
        )
        assertFalse(dispatcher.callTool("set_playhead", JSONObject().put("project", projectId).put("time", 1200)).isError)
        assertFalse(dispatcher.callTool("remove_effect", JSONObject().put("project", projectId).put("layer", layerId).put("index", 0)).isError)
        assertFalse(dispatcher.callTool("delete_layer", JSONObject().put("project", projectId).put("layer", layerId)).isError)

        val layersAfterDelete = JSONArray((dispatcher.callTool("list_layers", JSONObject().put("project", projectId)).content.first() as McpContent.Text).text)
        assertEquals(0, layersAfterDelete.length())

        assertFalse(dispatcher.callTool("undo", JSONObject().put("project", projectId)).isError)
        val layersAfterUndo = JSONArray((dispatcher.callTool("list_layers", JSONObject().put("project", projectId)).content.first() as McpContent.Text).text)
        assertEquals(1, layersAfterUndo.length())

        assertFalse(dispatcher.callTool("redo", JSONObject().put("project", projectId)).isError)
        val layersAfterRedo = JSONArray((dispatcher.callTool("list_layers", JSONObject().put("project", projectId)).content.first() as McpContent.Text).text)
        assertEquals(0, layersAfterRedo.length())

        val (readOnlyDispatcher, _) = newDispatcher(McpServerConfig(enabled = true, authToken = "t", allowRemoteEdits = false))
        assertFalse(readOnlyDispatcher.callTool("app_status", JSONObject()).isError)
        assertTrue(readOnlyDispatcher.callTool("create_project", JSONObject().put("title", "Blocked")).isError)
    }

    @Test
    fun exportPreviewReturnsBase64ImageAndClampsResolution() {
        val (dispatcher, _) = newDispatcher(McpServerConfig(enabled = true, authToken = "tok", previewMaxSide = 256, previewQuality = 65))
        val result = dispatcher.callTool("export_preview", JSONObject().put("max_side", 960).put("time", 250))
        assertFalse(result.isError)
        val imageBlock = result.content.filterIsInstance<McpContent.Image>().firstOrNull()
        assertNotNull(imageBlock)
        assertTrue(imageBlock!!.width <= 256)
        assertTrue(imageBlock.height <= 256)
        val decoded = Base64.getDecoder().decode(imageBlock.base64Data)
        assertArrayEquals(pngSignature, decoded.copyOfRange(0, 8))

        val mcpJson = result.toJson()
        val first = mcpJson.getJSONArray("content").getJSONObject(0)
        assertEquals("image", first.getString("type"))
        assertEquals("image/png", first.getString("mimeType"))
    }

    @Test
    fun batchCommandsStopsOrContinuesAndBlocksRecursion() {
        val (dispatcher, _) = newDispatcher()
        val stopBatch = JSONObject().put(
            "commands",
            JSONArray()
                .put(JSONObject().put("name", "app_status").put("arguments", JSONObject()))
                .put(JSONObject().put("name", "delete_layer").put("arguments", JSONObject().put("layer", 99999)))
                .put(JSONObject().put("name", "list_projects").put("arguments", JSONObject())),
        )
        val stopRes = dispatcher.callTool("batch_commands", stopBatch)
        val stopPayload = JSONObject((stopRes.content.first() as McpContent.Text).text)
        assertEquals(3, stopPayload.getInt("total"))
        assertEquals(2, stopPayload.getInt("executed"))
        assertEquals(1, stopPayload.getInt("succeeded"))
        assertEquals(1, stopPayload.getInt("failed"))

        val continueRes = dispatcher.callTool("batch_commands", JSONObject(stopBatch.toString()).put("stop_on_error", false))
        val continuePayload = JSONObject((continueRes.content.first() as McpContent.Text).text)
        assertEquals(3, continuePayload.getInt("executed"))
        assertEquals(2, continuePayload.getInt("succeeded"))
        assertEquals(1, continuePayload.getInt("failed"))

        val recursive = JSONObject().put(
            "commands",
            JSONArray().put(JSONObject().put("name", "batch_commands").put("arguments", JSONObject())),
        )
        val recPayload = JSONObject((dispatcher.callTool("batch_commands", recursive).content.first() as McpContent.Text).text)
        assertEquals(1, recPayload.getInt("failed"))
    }

    @Test
    fun authHelpersEnforceConstantTimeBearerAndOriginRules() {
        val t1 = McpAuth.generateToken()
        val t2 = McpAuth.generateToken()
        assertNotEquals(t1, t2)
        assertTrue(t1.length >= 24)
        assertTrue(McpAuth.constantTimeEquals(t1, t1))
        assertFalse(McpAuth.constantTimeEquals(t1, t2))
        assertFalse(McpAuth.constantTimeEquals("", ""))
        assertFalse(McpAuth.constantTimeEquals("abc", "abcd"))

        assertEquals(t1, McpAuth.extractBearerToken("Bearer $t1"))
        assertEquals(t1, McpAuth.extractBearerToken("bearer $t1"))
        assertNull(McpAuth.extractBearerToken("Basic $t1"))
        assertNull(McpAuth.extractBearerToken("Bearer "))
        assertNull(McpAuth.extractBearerToken("Bearer bad token"))

        assertTrue(McpAuth.isAuthorized(t1, "Bearer $t1"))
        assertFalse(McpAuth.isAuthorized(t1, "Bearer $t2"))
        assertFalse(McpAuth.isAuthorized("", "Bearer $t1"))
        assertFalse(McpAuth.isAuthorized(t1, null))

        assertTrue(McpAuth.isOriginAllowed(null, lanAccess = false))
        assertTrue(McpAuth.isOriginAllowed("http://127.0.0.1:8765", lanAccess = false))
        assertTrue(McpAuth.isOriginAllowed("http://localhost:3000", lanAccess = false))
        assertFalse(McpAuth.isOriginAllowed("https://evil.example", lanAccess = false))
        assertFalse(McpAuth.isOriginAllowed("https://evil.example", lanAccess = true))
        assertFalse(McpAuth.isOriginAllowed("http://192.168.1.40:8080", lanAccess = false))
        assertTrue(McpAuth.isOriginAllowed("http://192.168.1.40:8080", lanAccess = true))

        assertTrue(McpAuth.isHostAllowed("127.0.0.1:8765", lanAccess = false))
        assertFalse(McpAuth.isHostAllowed("attacker.com:8765", lanAccess = false))
    }

    @Test
    fun schemaExportsContainOpenAiGeminiAndOpenApiFormats() {
        val url = "http://127.0.0.1:8765/mcp"
        val combined = AndroidMcpTools.exportCombinedSchemaJson(url)
        val openAiTools = combined.getJSONObject("openai").getJSONArray("tools")
        val geminiDecls = combined.getJSONObject("gemini").getJSONArray("functionDeclarations")
        val openApi = combined.getJSONObject("openapi")

        assertEquals(AndroidMcpTools.all.size, openAiTools.length())
        assertEquals(AndroidMcpTools.all.size, geminiDecls.length())
        assertEquals("function", openAiTools.getJSONObject(0).getString("type"))
        assertTrue(openAiTools.getJSONObject(0).getJSONObject("function").has("parameters"))
        assertTrue(geminiDecls.getJSONObject(0).has("parameters"))
        assertEquals("3.1.0", openApi.getString("openapi"))
        assertTrue(openApi.getJSONObject("paths").has("/mcp"))
        assertTrue(openApi.getJSONObject("paths").has("/preview.png"))
    }

    @Test
    fun logHistoryIsBounded() {
        val (dispatcher, _) = newDispatcher(maxLogEntries = 5)
        repeat(9) { dispatcher.dispatchJson("""{"jsonrpc":"2.0","id":$it,"method":"ping"}""") }
        assertEquals(5, dispatcher.history().size)
        dispatcher.clearHistory()
        assertEquals(0, dispatcher.history().size)
    }

    @Test
    fun loopbackHttpServerEndToEnd() {
        val token = McpAuth.generateToken()
        val config = McpServerConfig(
            enabled = true,
            host = "127.0.0.1",
            port = 0,
            lanAccess = false,
            authToken = token,
            previewMaxSide = 256,
            previewQuality = 70,
            allowRemoteEdits = true,
        )
        val (dispatcher, _) = newDispatcher(config)
        val server = AndroidMcpServer(dispatcher = dispatcher, configProvider = { config })
        val snap = server.start()
        assertTrue(snap.running)
        assertTrue(snap.boundPort > 0)
        try {
            val port = snap.boundPort

            val health = sendHttp(port, "GET", "/health")
            assertEquals(200, health.status)
            val healthBody = String(health.body, Charsets.UTF_8)
            assertTrue(JSONObject(healthBody).getBoolean("ok"))
            assertFalse(healthBody.contains(token))

            val unauthMcp = sendHttp(
                port,
                "POST",
                "/mcp",
                body = """{"jsonrpc":"2.0","id":1,"method":"ping"}""",
                headers = mapOf("Content-Type" to "application/json"),
            )
            assertEquals(401, unauthMcp.status)

            val wrongToken = sendHttp(
                port,
                "POST",
                "/mcp",
                body = """{"jsonrpc":"2.0","id":1,"method":"ping"}""",
                headers = mapOf("Authorization" to "Bearer wrong-token"),
            )
            assertEquals(401, wrongToken.status)

            val badOrigin = sendHttp(
                port,
                "GET",
                "/health",
                headers = mapOf("Origin" to "https://evil.example"),
            )
            assertEquals(403, badOrigin.status)

            val authHeaders = mapOf(
                "Authorization" to "Bearer $token",
                "Content-Type" to "application/json",
            )
            val initRes = sendHttp(
                port,
                "POST",
                "/mcp",
                body = """{"jsonrpc":"2.0","id":1,"method":"initialize","params":{"protocolVersion":"2025-06-18"}}""",
                headers = authHeaders,
            )
            assertEquals(200, initRes.status)
            assertEquals(
                "2025-06-18",
                JSONObject(String(initRes.body, Charsets.UTF_8)).getJSONObject("result").getString("protocolVersion"),
            )

            val notifRes = sendHttp(
                port,
                "POST",
                "/mcp",
                body = """{"jsonrpc":"2.0","method":"notifications/initialized"}""",
                headers = authHeaders,
            )
            assertEquals(202, notifRes.status)

            val previewCall = sendHttp(
                port,
                "POST",
                "/mcp",
                body = """{"jsonrpc":"2.0","id":2,"method":"tools/call","params":{"name":"export_preview","arguments":{"max_side":128}}}""",
                headers = authHeaders,
            )
            assertEquals(200, previewCall.status)
            val content = JSONObject(String(previewCall.body, Charsets.UTF_8))
                .getJSONObject("result")
                .getJSONArray("content")
            assertEquals("image", content.getJSONObject(0).getString("type"))

            val unauthPreview = sendHttp(port, "GET", "/preview.png")
            assertEquals(401, unauthPreview.status)

            val pngRes = sendHttp(port, "GET", "/preview.png", headers = mapOf("Authorization" to "Bearer $token"))
            assertEquals(200, pngRes.status)
            assertTrue(pngRes.headers["content-type"].orEmpty().startsWith("image/png"))
            assertArrayEquals(pngSignature, pngRes.body.copyOfRange(0, 8))

            val unauthSchema = sendHttp(port, "GET", "/schema")
            assertEquals(401, unauthSchema.status)

            val schemaRes = sendHttp(port, "GET", "/schema?format=gemini", headers = mapOf("Authorization" to "Bearer $token"))
            assertEquals(200, schemaRes.status)
            val schemaJson = JSONObject(String(schemaRes.body, Charsets.UTF_8))
            assertEquals("gemini-function-declarations", schemaJson.getString("format"))
            assertEquals(AndroidMcpTools.all.size, schemaJson.getJSONArray("functionDeclarations").length())

            val oversized = sendOversizedHeaderHttp(port, McpProtocolConstants.MAX_BODY_BYTES + 1)
            assertEquals(413, oversized.status)
        } finally {
            server.stop()
        }
        assertFalse(server.isRunning)
    }

    private data class HttpResp(
        val status: Int,
        val headers: Map<String, String>,
        val body: ByteArray,
    )

    private fun sendHttp(
        port: Int,
        method: String,
        path: String,
        body: String = "",
        headers: Map<String, String> = emptyMap(),
    ): HttpResp {
        val bodyBytes = body.toByteArray(Charsets.UTF_8)
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5000
            val req = StringBuilder()
            req.append("$method $path HTTP/1.1\r\n")
            req.append("Host: 127.0.0.1:$port\r\n")
            headers.forEach { (k, v) -> req.append("$k: $v\r\n") }
            if (bodyBytes.isNotEmpty() || method == "POST") {
                req.append("Content-Length: ${bodyBytes.size}\r\n")
            }
            req.append("Connection: close\r\n\r\n")
            val out = socket.getOutputStream()
            out.write(req.toString().toByteArray(Charsets.ISO_8859_1))
            if (bodyBytes.isNotEmpty()) out.write(bodyBytes)
            out.flush()
            return readHttpResp(BufferedInputStream(socket.getInputStream()))
        }
    }

    private fun sendOversizedHeaderHttp(port: Int, contentLength: Int): HttpResp {
        Socket("127.0.0.1", port).use { socket ->
            socket.soTimeout = 5000
            val req = "POST /mcp HTTP/1.1\r\nHost: 127.0.0.1:$port\r\nContent-Length: $contentLength\r\nConnection: close\r\n\r\n"
            socket.getOutputStream().write(req.toByteArray(Charsets.ISO_8859_1))
            socket.getOutputStream().flush()
            return readHttpResp(BufferedInputStream(socket.getInputStream()))
        }
    }

    private fun readHttpResp(input: BufferedInputStream): HttpResp {
        fun readLine(): String {
            val buf = ByteArrayOutputStream()
            while (true) {
                val b = input.read()
                if (b < 0 || b == '\n'.code) break
                buf.write(b)
            }
            val arr = buf.toByteArray()
            val len = if (arr.isNotEmpty() && arr.last() == '\r'.code.toByte()) arr.size - 1 else arr.size
            return String(arr, 0, len, Charsets.ISO_8859_1)
        }
        val statusLine = readLine()
        val status = statusLine.split(' ').getOrNull(1)?.toIntOrNull() ?: 0
        val headers = LinkedHashMap<String, String>()
        while (true) {
            val line = readLine()
            if (line.isEmpty()) break
            val colon = line.indexOf(':')
            if (colon > 0) headers[line.substring(0, colon).trim().lowercase()] = line.substring(colon + 1).trim()
        }
        val body = input.readBytes()
        return HttpResp(status, headers, body)
    }
}
