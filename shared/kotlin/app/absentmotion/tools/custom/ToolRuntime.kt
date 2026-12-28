package app.absentmotion.tools.custom

import app.absentmotion.tools.PyEngine
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.File
import java.util.concurrent.TimeUnit

internal object ToolRuntime {
    fun resolveRuntime(manifest: ToolManifest): String =
        manifest.runtime.lowercase().ifEmpty { ToolPackage.inferRuntime(manifest.entry) }

    fun execute(
        tool: InstalledTool,
        function: String,
        argsJson: String,
        calls: List<String>,
        host: ToolJsHost,
        policy: ToolPolicy = ToolPolicy.Strict,
        baseLimits: JsLimits = JsLimits.Default,
        ramBytes: Long = 0L,
        workDir: File = tool.files,
    ): JsOutcome {
        val runtime = resolveRuntime(tool.manifest)
        val limits = policy.toJsLimits(baseLimits.forTool(tool.signed, ramBytes))
        return when (runtime) {
            "js" -> {
                val source = runCatching { tool.entryFile().readText() }.getOrElse {
                    return JsOutcome.Failed(it.message ?: "could not read ${tool.manifest.entry}")
                }
                val entry = tool.manifest.entry.replace('\\', '/').trimStart('/')
                val isModule = (limits.flags and JsLimits.FLAG_JS_MODULES) != 0 &&
                    Regex("""(?m)^\s*(import|export)\b""").containsMatchIn(source)
                val effectiveSource = if ('/' in entry && isModule) {
                    val quotedPath = JSONObject.quote("./$entry")
                    val hasDefault = Regex("""(?m)^\s*export\s+default\b""").containsMatchIn(source)
                    buildString {
                        if (hasDefault) append("import * as __entry from $quotedPath;\n")
                        append("export * from $quotedPath;\n")
                        if (hasDefault) append("export default __entry.default;\n")
                    }
                } else source
                ToolJs.call(effectiveSource, function, argsJson, calls, host, limits)
            }
            "wasm" -> runWasm(tool.manifest.entry, function, argsJson, calls, host, limits)
            "python" -> runPython(tool, function, argsJson, calls, host, workDir)
            "shell", "command" -> runShell(tool, function, argsJson, host, policy, workDir)
            else -> JsOutcome.Failed("unsupported runtime: $runtime")
        }
    }

    private fun runWasm(
        entry: String,
        function: String,
        argsJson: String,
        calls: List<String>,
        host: ToolJsHost,
        limits: JsLimits,
    ): JsOutcome {
        val quotedEntry = JSONObject.quote(entry)
        val extraFn = if (function !in setOf("run", "onButton", "onTick") && Regex("[A-Za-z_][A-Za-z0-9_]*").matches(function)) {
            "function $function(){return __call(${JSONObject.quote(function)},Array.prototype.slice.call(arguments));}"
        } else ""
        val bootstrap = buildString {
            append("let __mod=null;")
            append("function __load(am){if(!__mod)__mod=am.wasm.load($quotedEntry);return __mod;}")
            append("function __has(mod,name){return mod.exports.indexOf(name)>=0;}")
            append("function __invoke(mod,name,args){")
            append("try{return mod.call.apply(mod,[name].concat(args));}")
            append("catch(e){if(args.length>0&&String(e&&e.message||e).indexOf(\"wrong number of arguments\")>=0){return mod.call(name);}throw e;}}")
            append("function __dispatch(am,fn,args){")
            append("const mod=__load(am);")
            append("if(__has(mod,fn))return __invoke(mod,fn,args);")
            append("if(fn===\"run\"&&__has(mod,\"_start\"))return mod.call(\"_start\");")
            append("if(fn===\"onButton\"&&__has(mod,\"on_button\"))return __invoke(mod,\"on_button\",args);")
            append("if(fn===\"onTick\"&&__has(mod,\"on_tick\"))return __invoke(mod,\"on_tick\",args);")
            append("if(__has(mod,\"main\"))return __invoke(mod,\"main\",args);")
            append("throw new Error(\"WASM module exports no function named \"+fn);}")
            append("function __call(fn,args){const am=args.pop();return __dispatch(am,fn,args);}")
            append("function run(){return __call(\"run\",Array.prototype.slice.call(arguments));}")
            append("function onButton(){return __call(\"onButton\",Array.prototype.slice.call(arguments));}")
            append("function onTick(){return __call(\"onTick\",Array.prototype.slice.call(arguments));}")
            append(extraFn)
        }
        return ToolJs.call(bootstrap, function, argsJson, calls, host, limits)
    }

    private fun runPython(
        tool: InstalledTool,
        function: String,
        argsJson: String,
        calls: List<String>,
        host: ToolJsHost,
        workDir: File,
    ): JsOutcome {
        if (!PyEngine.isAvailable()) {
            return JsOutcome.Failed("Python 3.14 runtime is not available yet. Download it on arm64-v8a Android to run Python tools.")
        }
        val code = runCatching { tool.entryFile().readText() }.getOrElse {
            return JsOutcome.Failed(it.message ?: "could not read ${tool.manifest.entry}")
        }
        val codeB64 = java.util.Base64.getEncoder().encodeToString(code.toByteArray(Charsets.UTF_8))
        val entryQuoted = JSONObject.quote(tool.manifest.entry)
        val fnQuoted = JSONObject.quote(function)
        val wrapped = buildString {
            append("import base64 as _am_b64, sys as _am_sys\n")
            append("if am_input.get('toolDir') and am_input['toolDir'] not in _am_sys.path:\n")
            append("    _am_sys.path.insert(0, am_input['toolDir'])\n")
            append("_am_user_ns = globals()\n")
            append("_am_user_src = _am_b64.b64decode('$codeB64').decode('utf-8')\n")
            append("exec(compile(_am_user_src, $entryQuoted, 'exec'), _am_user_ns, _am_user_ns)\n")
            append("if 'result' not in _am_user_ns and callable(_am_user_ns.get($fnQuoted)):\n")
            append("    result = _am_user_ns[$fnQuoted](*am_input.get('args', []))\n")
        }
        val parsedArgs = runCatching { JSONArray(argsJson) }.getOrElse { JSONArray() }
        val globalsJson = JSONObject()
            .put("entry", tool.manifest.entry)
            .put("function", function)
            .put("args", parsedArgs)
            .put("toolDir", workDir.absolutePath)
            .put("calls", JSONArray(calls))
            .toString()
        val rawReply = PyEngine.runTool(wrapped, globalsJson) { req ->
            val obj = runCatching { JSONObject(req) }.getOrNull() ?: return@runTool ""
            val index = when {
                obj.has("index") -> obj.optInt("index", -1)
                obj.has("call") -> calls.indexOf(obj.optString("call"))
                else -> -1
            }
            if (index < 0) return@runTool "Eunknown call"
            val callArgs = obj.optJSONArray("args")?.toString() ?: "[]"
            String(host.call(index, callArgs.toByteArray(Charsets.UTF_8)), Charsets.UTF_8)
        }
        val reply = runCatching { JSONObject(rawReply) }.getOrNull()
            ?: return JsOutcome.Failed("invalid response from Python runtime")
        val stdout = reply.optString("stdout")
        val stderr = reply.optString("stderr")
        if (stdout.isNotEmpty()) stdout.trimEnd('\n').lineSequence().forEach { host.print(it.toByteArray(Charsets.UTF_8)) }
        if (stderr.isNotEmpty()) stderr.trimEnd('\n').lineSequence().forEach { host.print(it.toByteArray(Charsets.UTF_8)) }
        if (!reply.optBoolean("ok", false)) {
            val message = reply.optString("error").ifBlank { stderr }.ifBlank { "Python tool failed" }
            return JsOutcome.Failed(message)
        }
        val resultValue = reply.opt("result")
        val resultJson = when {
            resultValue == null || resultValue == JSONObject.NULL -> {
                val trimmed = stdout.trim()
                if (trimmed.isNotEmpty()) {
                    val parsed = runCatching { JSONTokener(trimmed).nextValue() }.getOrNull()
                    if (parsed is JSONObject || parsed is JSONArray) trimmed else jsonOf(trimmed)
                } else "null"
            }
            else -> jsonOf(resultValue)
        }
        return JsOutcome.Done(resultJson)
    }

    private fun runShell(
        tool: InstalledTool,
        function: String,
        argsJson: String,
        host: ToolJsHost,
        policy: ToolPolicy,
        workDir: File,
    ): JsOutcome {
        val entryFile = tool.entryFile()
        if (!entryFile.isFile) {
            return JsOutcome.Failed("entry script not found: ${tool.manifest.entry}")
        }
        val shell = if (File("/system/bin/sh").isFile) "/system/bin/sh" else "/bin/sh"
        val process = try {
            ProcessBuilder(shell, entryFile.absolutePath).apply {
                if (workDir.isDirectory) directory(workDir)
                val env = environment()
                env["AM_TOOL_ID"] = tool.manifest.id
                env["AM_TOOL_KEY"] = tool.key
                env["AM_TOOL_DIR"] = workDir.absolutePath
                env["AM_TOOL_ENTRY"] = entryFile.absolutePath
                env["AM_TOOL_FUNCTION"] = function
                env["AM_TOOL_ARGS"] = argsJson
            }.start()
        } catch (e: Exception) {
            return JsOutcome.Failed(e.message ?: "could not start shell")
        }
        val stdoutBuf = StringBuilder()
        val stderrBuf = StringBuilder()
        val outThread = Thread {
            runCatching {
                process.inputStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        synchronized(stdoutBuf) {
                            if (stdoutBuf.isNotEmpty()) stdoutBuf.append('\n')
                            stdoutBuf.append(line)
                        }
                        host.print(line.toByteArray(Charsets.UTF_8))
                    }
                }
            }
        }.apply { isDaemon = true; start() }
        val errThread = Thread {
            runCatching {
                process.errorStream.bufferedReader(Charsets.UTF_8).useLines { lines ->
                    lines.forEach { line ->
                        synchronized(stderrBuf) {
                            if (stderrBuf.isNotEmpty()) stderrBuf.append('\n')
                            stderrBuf.append(line)
                        }
                        host.print(line.toByteArray(Charsets.UTF_8))
                    }
                }
            }
        }.apply { isDaemon = true; start() }
        runCatching {
            val stdinPayload = JSONObject()
                .put("function", function)
                .put("args", runCatching { JSONArray(argsJson) }.getOrElse { JSONArray() })
                .toString()
            process.outputStream.use { it.write(stdinPayload.toByteArray(Charsets.UTF_8)) }
        }
        val deadline = if (policy.timeoutMs > 0L) System.nanoTime() + policy.timeoutMs * 1_000_000L else Long.MAX_VALUE
        while (!process.waitFor(200, TimeUnit.MILLISECONDS)) {
            if (host.stop) {
                process.destroyForcibly()
                return JsOutcome.Stopped
            }
            if (System.nanoTime() > deadline) {
                process.destroyForcibly()
                return JsOutcome.Limit("the tool ran too long")
            }
        }
        outThread.join(2000)
        errThread.join(2000)
        val stdout = synchronized(stdoutBuf) { stdoutBuf.toString() }
        val stderr = synchronized(stderrBuf) { stderrBuf.toString() }
        val exitCode = process.exitValue()
        return if (exitCode == 0) {
            val trimmed = stdout.trim()
            val resultJson = if (trimmed.isEmpty()) "null" else {
                val parsed = runCatching { JSONTokener(trimmed).nextValue() }.getOrNull()
                if (parsed is JSONObject || parsed is JSONArray) trimmed else jsonOf(trimmed)
            }
            JsOutcome.Done(resultJson)
        } else {
            JsOutcome.Failed(stderr.ifBlank { stdout }.ifBlank { "exit code $exitCode" })
        }
    }
}
