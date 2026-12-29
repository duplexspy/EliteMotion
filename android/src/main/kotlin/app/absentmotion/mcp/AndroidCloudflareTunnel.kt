package app.absentmotion.mcp

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.util.ArrayDeque
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

data class CloudflareTunnelState(
    val running: Boolean = false,
    val connecting: Boolean = false,
    val publicUrl: String = "",
    val binaryAvailable: Boolean = false,
    val binaryPath: String = "",
    val lastError: String = "",
    val logs: List<String> = emptyList(),
)

object AndroidCloudflareTunnel {
    private const val PREFS_NAME = "mcp_cloudflare"
    private const val KEY_CONFIG = "config_json"
    private const val MAX_LOG_LINES = 100
    private const val TERMUX_CLOUDFLARED_PATH = "/data/data/com.termux/files/usr/bin/cloudflared"
    private const val BINARY_NOT_FOUND_ERROR =
        "cloudflared binary not found. Install cloudflared or set its path in Settings."

    private val lock = Any()
    private val _state = MutableStateFlow(CloudflareTunnelState())
    val state: StateFlow<CloudflareTunnelState> = _state.asStateFlow()

    private val logBuffer = ArrayDeque<String>(MAX_LOG_LINES)
    private val sessionCounter = AtomicLong(0L)
    private var process: Process? = null

    fun resolveBinary(context: Context, overridePath: String = ""): File? {
        val nativeLibDir = runCatching { context.applicationInfo?.nativeLibraryDir }.getOrNull()
        val filesDir = runCatching { context.filesDir }.getOrNull()
        val pathEnv = System.getenv("PATH")
        return resolveBinaryFromPaths(
            overridePath = overridePath,
            nativeLibDir = nativeLibDir,
            filesDir = filesDir,
            pathEnv = pathEnv,
        )
    }

    internal fun resolveBinaryFromPaths(
        overridePath: String = "",
        nativeLibDir: String? = null,
        filesDir: File? = null,
        pathEnv: String? = null,
    ): File? {
        val candidates = ArrayList<File>()
        if (overridePath.isNotBlank()) {
            candidates.add(File(overridePath))
        }
        if (!nativeLibDir.isNullOrBlank()) {
            candidates.add(File(nativeLibDir, "libcloudflared.so"))
        }
        if (filesDir != null) {
            candidates.add(File(filesDir, "mcp/cloudflared"))
        }
        candidates.add(File(TERMUX_CLOUDFLARED_PATH))
        if (!pathEnv.isNullOrBlank()) {
            pathEnv.split(File.pathSeparator).forEach { dir ->
                val trimmed = dir.trim()
                if (trimmed.isNotEmpty()) {
                    candidates.add(File(trimmed, "cloudflared"))
                }
            }
        }
        return candidates.firstOrNull { file -> file.exists() && file.isFile && file.canExecute() }
    }

    fun start(context: Context, config: McpCloudflareConfig, localPort: Int): Boolean {
        stop()
        if (config.mode == McpTunnelMode.NONE) {
            _state.update {
                it.copy(
                    running = false,
                    connecting = false,
                    publicUrl = "",
                    lastError = "Cloudflare tunnel mode is set to NONE.",
                )
            }
            return false
        }
        val validationError = config.validate()
        if (validationError != null) {
            _state.update {
                it.copy(
                    running = false,
                    connecting = false,
                    publicUrl = "",
                    lastError = validationError,
                )
            }
            return false
        }
        if (localPort !in 1..65535) {
            _state.update {
                it.copy(
                    running = false,
                    connecting = false,
                    publicUrl = "",
                    lastError = "Invalid local MCP port: $localPort",
                )
            }
            return false
        }
        val binary = resolveBinary(context, config.cloudflaredPath)
        if (binary == null) {
            appendLog(BINARY_NOT_FOUND_ERROR, "")
            _state.update {
                it.copy(
                    running = false,
                    connecting = false,
                    publicUrl = "",
                    binaryAvailable = false,
                    binaryPath = "",
                    lastError = BINARY_NOT_FOUND_ERROR,
                    logs = snapshotLogs(),
                )
            }
            return false
        }

        val command = listOf(binary.absolutePath) + config.buildArgs(localPort)
        val token = config.tunnelToken
        val sessionId = sessionCounter.incrementAndGet()
        val launched = try {
            ProcessBuilder(command)
                .redirectErrorStream(true)
                .start()
        } catch (e: Exception) {
            val safeMessage = redactToken(e.message ?: "Failed to start cloudflared.", token)
            appendLog(safeMessage, token)
            _state.update {
                it.copy(
                    running = false,
                    connecting = false,
                    publicUrl = "",
                    binaryAvailable = true,
                    binaryPath = binary.absolutePath,
                    lastError = safeMessage,
                    logs = snapshotLogs(),
                )
            }
            return false
        }

        val initialPublicUrl = if (config.mode == McpTunnelMode.NAMED_TUNNEL && config.customHostname.isNotBlank()) {
            "https://${config.customHostname.trim()}"
        } else {
            ""
        }

        synchronized(lock) {
            logBuffer.clear()
            process = launched
        }

        _state.value = CloudflareTunnelState(
            running = true,
            connecting = true,
            publicUrl = initialPublicUrl,
            binaryAvailable = true,
            binaryPath = binary.absolutePath,
            lastError = "",
            logs = emptyList(),
        )

        Thread(
            { streamProcessOutput(launched, sessionId, token, config.mode) },
            "cloudflared-log-reader-$sessionId",
        ).apply {
            isDaemon = true
            start()
        }
        return true
    }

    fun stop() {
        sessionCounter.incrementAndGet()
        val procToStop: Process?
        synchronized(lock) {
            procToStop = process
            process = null
        }
        if (procToStop != null) {
            runCatching {
                procToStop.destroy()
                if (!procToStop.waitFor(2L, TimeUnit.SECONDS)) {
                    procToStop.destroyForcibly()
                }
            }
        }
        _state.update {
            it.copy(
                running = false,
                connecting = false,
                publicUrl = "",
            )
        }
    }

    fun loadConfig(context: Context): McpCloudflareConfig {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        return McpCloudflareConfig.decode(prefs.getString(KEY_CONFIG, null))
    }

    fun saveConfig(context: Context, config: McpCloudflareConfig) {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs.edit().putString(KEY_CONFIG, config.encode()).apply()
    }

    fun snapshot(context: Context, config: McpCloudflareConfig): CloudflareTunnelSnapshot {
        val binary = resolveBinary(context, config.cloudflaredPath)
        val current = _state.value
        return CloudflareTunnelSnapshot(
            running = current.running,
            connecting = current.connecting,
            publicUrl = current.publicUrl,
            binaryAvailable = binary != null,
            binaryPath = binary?.absolutePath ?: current.binaryPath,
            lastError = current.lastError,
            logs = current.logs,
        )
    }

    private fun streamProcessOutput(
        proc: Process,
        sessionId: Long,
        token: String,
        mode: McpTunnelMode,
    ) {
        try {
            BufferedReader(InputStreamReader(proc.inputStream)).use { reader ->
                while (sessionCounter.get() == sessionId) {
                    val line = reader.readLine() ?: break
                    val safeLine = redactToken(line, token)
                    appendLog(safeLine, token)
                    val discoveredUrl = if (mode == McpTunnelMode.QUICK_TUNNEL) {
                        extractTryCloudflareUrl(line)
                    } else {
                        null
                    }
                    val registered = mode == McpTunnelMode.NAMED_TUNNEL &&
                        line.contains("Registered tunnel connection", ignoreCase = true)
                    _state.update { current ->
                        if (sessionCounter.get() != sessionId) {
                            current
                        } else {
                            current.copy(
                                publicUrl = discoveredUrl ?: current.publicUrl,
                                connecting = if (discoveredUrl != null || registered) false else current.connecting,
                                logs = snapshotLogs(),
                            )
                        }
                    }
                }
            }
        } catch (e: Exception) {
            if (sessionCounter.get() == sessionId) {
                val safeMessage = redactToken(e.message ?: "Error reading cloudflared output.", token)
                appendLog(safeMessage, token)
            }
        } finally {
            val exitCode = runCatching { proc.waitFor() }.getOrNull()
            if (sessionCounter.get() == sessionId) {
                synchronized(lock) {
                    if (process === proc) {
                        process = null
                    }
                }
                _state.update { current ->
                    val exitError = if (exitCode != null && exitCode != 0 && current.lastError.isEmpty()) {
                        "cloudflared exited with code $exitCode."
                    } else {
                        current.lastError
                    }
                    current.copy(
                        running = false,
                        connecting = false,
                        lastError = exitError,
                        logs = snapshotLogs(),
                    )
                }
            }
        }
    }

    private fun appendLog(line: String, token: String) {
        val redacted = redactToken(line, token)
        synchronized(lock) {
            if (logBuffer.size >= MAX_LOG_LINES) {
                logBuffer.removeFirst()
            }
            logBuffer.addLast(redacted)
        }
    }

    private fun snapshotLogs(): List<String> = synchronized(lock) {
        logBuffer.toList()
    }
}
