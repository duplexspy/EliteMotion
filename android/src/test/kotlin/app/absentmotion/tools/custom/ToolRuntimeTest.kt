package app.absentmotion.tools.custom

import app.absentmotion.tools.PyEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File

class ToolRuntimeTest {
    @get:Rule val temp = TemporaryFolder()

    private fun requireNative() = Assume.assumeTrue("build it with tools/tool_js.sh --lib", loaded)

    private fun runJs(
        source: String,
        limits: JsLimits,
        files: Map<String, ByteArray> = emptyMap(),
        calls: List<String> = listOf("echo"),
        function: String = "run",
        args: String = "[{}]",
        printed: MutableList<String> = ArrayList(),
    ): JsOutcome {
        val host = ToolJsHost(
            files = { files[it] },
            printed = { printed += it },
            answer = { _, payload -> ("R" + String(payload, Charsets.UTF_8)).toByteArray(Charsets.UTF_8) },
        )
        return ToolJs.call(source, function, args, calls, host, limits)
    }

    private fun makeTool(
        runtime: String,
        entry: String,
        files: Map<String, ByteArray>,
    ): InstalledTool {
        val folder = temp.newFolder("tool-" + System.nanoTime())
        val filesDir = File(folder, "files").apply { mkdirs() }
        files.forEach { (rel, data) ->
            val target = File(filesDir, rel)
            target.parentFile?.mkdirs()
            target.writeBytes(data)
        }
        val manifest = ToolManifest(
            id = "rt-test",
            name = "Runtime Test",
            version = 1L,
            versionName = "1.0",
            api = TOOL_API,
            minVersion = 0,
            creator = "local",
            description = "runtime test",
            where = setOf("home"),
            inputs = emptyList(),
            settings = emptyList(),
            buttons = emptyList(),
            badge = false,
            ticks = false,
            perms = Perm.entries.toSet(),
            hosts = listOf("*"),
            downloadMb = MAX_DOWNLOAD_MB,
            runtime = runtime,
            entry = entry,
        )
        return InstalledTool(
            key = "rt-test@00000000",
            manifest = manifest,
            folder = folder,
            hash = "0".repeat(64),
            signed = false,
            approvedHash = "0".repeat(64),
            approvedPerms = Perm.entries.toSet(),
            approvedHosts = listOf("*"),
            enabled = true,
            revoked = false,
            source = "file",
        )
    }

    private fun uleb(value: Int): ByteArray {
        val out = ByteArrayOutputStream()
        var v = value
        do {
            var b = v and 0x7F
            v = v ushr 7
            if (v != 0) b = b or 0x80
            out.write(b)
        } while (v != 0)
        return out.toByteArray()
    }

    private fun wasmBytes(vararg sections: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf(0x00, 0x61, 0x73, 0x6D, 0x01, 0x00, 0x00, 0x00))
        sections.forEach { out.write(it) }
        return out.toByteArray()
    }

    private fun wasmSection(id: Int, vararg chunks: ByteArray): ByteArray {
        val body = ByteArrayOutputStream()
        chunks.forEach { body.write(it) }
        val payload = body.toByteArray()
        return ByteArrayOutputStream().apply {
            write(id)
            write(uleb(payload.size))
            write(payload)
        }.toByteArray()
    }

    private fun wasmName(name: String): ByteArray {
        val bytes = name.toByteArray(Charsets.UTF_8)
        return uleb(bytes.size) + bytes
    }

    private fun wasmRunAddOne(): ByteArray = wasmBytes(
        wasmSection(1, byteArrayOf(1, 0x60, 1, 0x7F, 1, 0x7F)),
        wasmSection(3, byteArrayOf(1, 0)),
        wasmSection(7, byteArrayOf(1), wasmName("run"), byteArrayOf(0, 0)),
        wasmSection(10, byteArrayOf(1, 7, 0, 0x20, 0, 0x41, 1, 0x6A, 0x0B)),
    )

    private fun wasmImportAndCall(): ByteArray = wasmBytes(
        wasmSection(1, byteArrayOf(1, 0x60, 1, 0x7F, 1, 0x7F)),
        wasmSection(2, byteArrayOf(1), wasmName("env"), wasmName("scale"), byteArrayOf(0, 0)),
        wasmSection(3, byteArrayOf(1, 0)),
        wasmSection(7, byteArrayOf(1), wasmName("compute"), byteArrayOf(0, 1)),
        wasmSection(10, byteArrayOf(1, 9, 0, 0x20, 0, 0x10, 0, 0x41, 1, 0x6A, 0x0B)),
    )

    private fun wasmWasiWrite(message: String): ByteArray {
        val text = message.toByteArray(Charsets.UTF_8)
        val iovInit = byteArrayOf(16, 0, 0, 0, text.size.toByte(), 0, 0, 0)
        val data0 = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0x41, 0, 0x0B))
            write(uleb(iovInit.size))
            write(iovInit)
        }.toByteArray()
        val data1 = ByteArrayOutputStream().apply {
            write(byteArrayOf(0, 0x41, 16, 0x0B))
            write(uleb(text.size))
            write(text)
        }.toByteArray()
        val codeBody = byteArrayOf(0, 0x41, 1, 0x41, 0, 0x41, 1, 0x41, 32, 0x10, 0, 0x1A, 0x0B)
        return wasmBytes(
            wasmSection(
                1,
                byteArrayOf(2),
                byteArrayOf(0x60, 4, 0x7F, 0x7F, 0x7F, 0x7F, 1, 0x7F),
                byteArrayOf(0x60, 0, 0),
            ),
            wasmSection(
                2,
                byteArrayOf(1),
                wasmName("wasi_snapshot_preview1"),
                wasmName("fd_write"),
                byteArrayOf(0, 0),
            ),
            wasmSection(3, byteArrayOf(1, 1)),
            wasmSection(5, byteArrayOf(1, 0, 1)),
            wasmSection(
                7,
                byteArrayOf(2),
                wasmName("memory"),
                byteArrayOf(2, 0),
                wasmName("_start"),
                byteArrayOf(0, 1),
            ),
            wasmSection(10, byteArrayOf(1), uleb(codeBody.size), codeBody),
            wasmSection(11, byteArrayOf(2), data0, data1),
        )
    }

    @Test fun strictJsBlocksModernApisAndFreezesAm() {
        requireNative()
        val outcome = runJs(
            source = """function run(i, am) {
                return [
                    typeof eval,
                    typeof Date,
                    typeof Promise,
                    typeof Uint8Array,
                    typeof Proxy,
                    Object.isFrozen(am)
                ];
            }""",
            limits = JsLimits.Default,
        )
        assertEquals(
            JsOutcome.Done("""["undefined","undefined","undefined","undefined","undefined",true]"""),
            outcome,
        )
    }

    @Test fun unrestrictedJsEnablesIntrinsicsAsyncMutableAmAndModules() {
        requireNative()
        val intrinsics = runJs(
            source = """function run(i, am) {
                const ev = eval("2 + 3");
                const fn = new Function("a", "b", "return a * b")(3, 4);
                const ms = new Date(0).getTime();
                const u8 = new Uint8Array([1, 2, 3]);
                const f32 = new Float32Array([1.5]);
                const proxied = new Proxy({ x: 7 }, { get(t, k) { return t[k] + 1; } }).x;
                const big = (BigInt(10) + BigInt(5)).toString();
                am.extra = 99;
                return [ev, fn, ms, u8[2], f32[0], proxied, big, Object.isFrozen(am), am.extra];
            }""",
            limits = JsLimits.Unrestricted,
        )
        assertEquals(
            JsOutcome.Done("""[5,12,0,3,1.5,8,"15",false,99]"""),
            intrinsics,
        )

        val asyncOutcome = runJs(
            source = """export async function run() {
                const log = [];
                queueMicrotask(() => log.push("micro"));
                await new Promise((resolve) => setTimeout(() => { log.push("timeout"); resolve(); }, 10));
                let count = 0;
                await new Promise((resolve) => {
                    const id = setInterval(() => {
                        count++;
                        log.push("tick" + count);
                        if (count === 2) {
                            clearInterval(id);
                            resolve();
                        }
                    }, 5);
                });
                return log;
            }""",
            limits = JsLimits.Unrestricted,
        )
        assertEquals(JsOutcome.Done("""["micro","timeout","tick1","tick2"]"""), asyncOutcome)

        val moduleOutcome = runJs(
            source = """import { answer } from "./sub/helper.js";
                export function run() { return answer(); }""",
            limits = JsLimits.Unrestricted,
            files = mapOf(
                "sub/helper.js" to "import { mult } from \"../util/math.js\"; export function answer() { return mult(6, 7); }".toByteArray(),
                "util/math.js" to "export function mult(a, b) { return a * b; }".toByteArray(),
            ),
        )
        assertEquals(JsOutcome.Done("42"), moduleOutcome)
    }

    @Test fun unrestrictedWasmSupportsNestedLoadsCustomImportsAndWasi() {
        requireNative()
        val printed = ArrayList<String>()
        val wasmLimits = JsLimits.Default.copy(flags = JsLimits.FLAG_WASM_RELAXED or JsLimits.FLAG_WASI)
        val outcome = runJs(
            source = """function run(i, am) {
                const custom = am.wasm.load("sub/calc.wasm", {
                    env: { scale: function(v) { return v * 10; } }
                });
                const computed = custom.call("compute", 4);
                const wasi = am.wasm.load("sub/hello.wasm");
                wasi.call("_start");
                return computed;
            }""",
            limits = wasmLimits,
            files = mapOf(
                "sub/calc.wasm" to wasmImportAndCall(),
                "sub/hello.wasm" to wasmWasiWrite("hello"),
            ),
            printed = printed,
        )
        assertEquals(JsOutcome.Done("41"), outcome)
        assertEquals("hello", printed.joinToString(""))
    }

    @Test fun resolveRuntimeUsesManifestOrInferredExtension() {
        val base = makeTool("js", "main.js", emptyMap()).manifest
        assertEquals("js", ToolRuntime.resolveRuntime(base))
        assertEquals("python", ToolRuntime.resolveRuntime(base.copy(runtime = "", entry = "sub/app.py")))
        assertEquals("wasm", ToolRuntime.resolveRuntime(base.copy(runtime = "", entry = "mod.wasm")))
        assertEquals("shell", ToolRuntime.resolveRuntime(base.copy(runtime = "", entry = "run.sh")))
        assertEquals("command", ToolRuntime.resolveRuntime(base.copy(runtime = "COMMAND", entry = "run.sh")))
    }

    @Test fun runtimeDispatchesJs() {
        requireNative()
        val tool = makeTool(
            runtime = "js",
            entry = "sub/entry.js",
            files = mapOf(
                "sub/entry.js" to "import { dbl } from \"./math.js\"; export function run(input) { return dbl(input.x); }".toByteArray(),
                "sub/math.js" to "export function dbl(n) { return n * 2; }".toByteArray(),
            ),
        )
        val host = ToolJsHost(files = { tool.file(it, allowAny = true) }, answer = { _, _ -> "Rnull".toByteArray() })
        val outcome = ToolRuntime.execute(tool, "run", """[{"x":21}]""", emptyList(), host, ToolPolicy.Unrestricted)
        assertEquals(JsOutcome.Done("42"), outcome)
    }

    @Test fun runtimeDispatchesWasmRunAndStart() {
        requireNative()
        val runTool = makeTool("wasm", "mod.wasm", mapOf("mod.wasm" to wasmRunAddOne()))
        val runHost = ToolJsHost(files = { runTool.file(it, allowAny = true) }, answer = { _, _ -> "Rnull".toByteArray() })
        val runOutcome = ToolRuntime.execute(runTool, "run", "[41]", emptyList(), runHost, ToolPolicy.Unrestricted)
        assertEquals(JsOutcome.Done("42"), runOutcome)

        val printed = ArrayList<String>()
        val wasiTool = makeTool("wasm", "sub/wasi.wasm", mapOf("sub/wasi.wasm" to wasmWasiWrite("wasi-ok")))
        val wasiHost = ToolJsHost(
            files = { wasiTool.file(it, allowAny = true) },
            printed = { printed += it },
            answer = { _, _ -> "Rnull".toByteArray() },
        )
        val wasiOutcome = ToolRuntime.execute(wasiTool, "run", "[]", emptyList(), wasiHost, ToolPolicy.Unrestricted)
        assertTrue(wasiOutcome.toString(), wasiOutcome is JsOutcome.Done)
        assertEquals("wasi-ok", printed.joinToString(""))
    }

    @Test fun runtimeDispatchesShellWithStdinExitCodeAndTimeout() {
        val okTool = makeTool("shell", "run.sh", mapOf("run.sh" to "cat\n".toByteArray()))
        val host = ToolJsHost(answer = { _, _ -> "Rnull".toByteArray() })
        val ok = ToolRuntime.execute(okTool, "run", """[{"a":1}]""", emptyList(), host, ToolPolicy.Unrestricted)
        assertTrue(ok.toString(), ok is JsOutcome.Done)
        val okJson = JSONObject((ok as JsOutcome.Done).json)
        assertEquals("run", okJson.getString("function"))
        assertEquals(1, okJson.getJSONArray("args").getJSONObject(0).getInt("a"))

        val failTool = makeTool("shell", "fail.sh", mapOf("fail.sh" to "echo boom >&2\nexit 7\n".toByteArray()))
        val failed = ToolRuntime.execute(failTool, "run", "[]", emptyList(), host, ToolPolicy.Unrestricted)
        assertEquals(JsOutcome.Failed("boom"), failed)

        val slowTool = makeTool("shell", "slow.sh", mapOf("slow.sh" to "sleep 5\n".toByteArray()))
        val timedOut = ToolRuntime.execute(
            slowTool,
            "run",
            "[]",
            emptyList(),
            host,
            ToolPolicy.Unrestricted.copy(timeoutMs = 400L),
        )
        assertTrue(timedOut.toString(), timedOut is JsOutcome.Limit)
    }

    @Test fun runtimePythonReportsUnavailableCleanlyOnHost() {
        assertFalse(PyEngine.isAvailable())
        val tool = makeTool("python", "main.py", mapOf("main.py" to "result = 123\n".toByteArray()))
        val host = ToolJsHost(answer = { _, _ -> "Rnull".toByteArray() })
        val outcome = ToolRuntime.execute(tool, "run", "[]", emptyList(), host, ToolPolicy.Unrestricted)
        assertTrue(outcome.toString(), outcome is JsOutcome.Failed)
        val message = (outcome as JsOutcome.Failed).message
        assertTrue(message, message.contains("Python 3.14") && message.contains("not available"))
    }

    private companion object {
        val loaded: Boolean = run {
            val lib = File("build/hostjs").listFiles { f -> f.name.startsWith("libamtool.") }?.firstOrNull() ?: return@run false
            runCatching { System.load(lib.absolutePath) }.isSuccess
        }
    }
}
