package app.absentmotion.mcp

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import app.absentmotion.MainActivity
import app.absentmotion.R
import app.absentmotion.mcp.adapters.AdapterHub
import app.absentmotion.mcp.adapters.AdapterResult
import app.absentmotion.mcp.adapters.DefaultEngineContext
import app.absentmotion.mcp.adapters.EngineContext
import app.absentmotion.vfx.VfxEngineBridge
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface

data class McpServiceState(
    val config: McpServerConfig = McpServerConfig(),
    val running: Boolean = false,
    val boundHost: String = McpProtocolConstants.DEFAULT_HOST,
    val boundPort: Int = McpProtocolConstants.DEFAULT_PORT,
    val activeClients: Int = 0,
    val totalRequests: Long = 0L,
    val lastError: String? = null,
    val history: List<McpCommandLogEntry> = emptyList(),
)

private fun AdapterResult.toMcpEnvelope(command: String): McpEnvelope {
    if (ok) {
        return McpEnvelope.ok(
            command = command,
            result = data ?: JSONObject(),
            warnings = warnings,
            durationMs = durationMs,
            jobId = jobId,
            transactionId = transactionId,
        )
    }
    val mappedCode = when (error?.code) {
        "INVALID_PARAMS" -> McpErrorCode.INVALID_PARAMS
        "UNKNOWN_COMMAND" -> McpErrorCode.UNKNOWN_COMMAND
        "NOT_FOUND" -> McpErrorCode.NOT_FOUND
        "FORBIDDEN" -> McpErrorCode.PERMISSION_DENIED
        "DISABLED" -> McpErrorCode.DISABLED
        "CAPABILITY_UNAVAILABLE" -> McpErrorCode.CAPABILITY_UNAVAILABLE
        "MODEL_REQUIRED" -> McpErrorCode.MODEL_REQUIRED
        "TRANSACTION_CONFLICT" -> McpErrorCode.TRANSACTION_CONFLICT
        "JOB_FAILED" -> McpErrorCode.JOB_FAILED
        else -> McpErrorCode.INTERNAL_ERROR
    }
    return McpEnvelope.error(
        command = command,
        errorCode = mappedCode,
        error = error?.message ?: "Command failed.",
        result = error?.details,
        warnings = warnings,
        durationMs = durationMs,
        jobId = jobId,
        transactionId = transactionId,
    )
}

class UniversalMcpHandler(
    private val hub: AdapterHub,
    private val jobManager: McpJobManager,
    private val transactionManager: McpTransactionManager,
) : McpCommandHandler {
    private fun requireOk(res: AdapterResult): JSONObject {
        if (!res.ok) {
            throw McpToolException(res.error?.message ?: "Command failed: ${res.command}")
        }
        return res.data ?: JSONObject()
    }

    override fun appStatus(): JSONObject = requireOk(hub.dispatch("app.status"))

    override fun listProjects(): JSONArray {
        val data = requireOk(hub.dispatch("project.list"))
        return data.optJSONArray("projects") ?: JSONArray()
    }

    override fun openProject(projectId: String): JSONObject =
        requireOk(hub.dispatch("project.open", JSONObject().put("projectId", projectId)))

    override fun createProject(args: JSONObject): JSONObject =
        requireOk(hub.dispatch("project.create", args))

    override fun getProjectInfo(projectId: String?): JSONObject {
        val args = JSONObject()
        if (!projectId.isNullOrBlank()) args.put("projectId", projectId)
        return requireOk(hub.dispatch("project.info", args))
    }

    override fun listLayers(projectId: String?): JSONArray {
        val args = JSONObject()
        if (!projectId.isNullOrBlank()) args.put("projectId", projectId)
        val data = requireOk(hub.dispatch("layer.list", args))
        return data.optJSONArray("layers") ?: JSONArray()
    }

    override fun addLayer(args: JSONObject): JSONObject =
        requireOk(hub.dispatch("layer.add", args))

    override fun updateLayer(args: JSONObject): JSONObject =
        requireOk(hub.dispatch("layer.update", args))

    override fun deleteLayer(args: JSONObject): JSONObject =
        requireOk(hub.dispatch("layer.delete", args))

    override fun setKeyframe(args: JSONObject): JSONObject =
        requireOk(hub.dispatch("keyframe.set", args))

    override fun addEffect(args: JSONObject): JSONObject =
        requireOk(hub.dispatch("effect.add", args))

    override fun removeEffect(args: JSONObject): JSONObject =
        requireOk(hub.dispatch("effect.remove", args))

    override fun applyExpression(args: JSONObject): JSONObject =
        requireOk(hub.dispatch("expression.apply", args))

    override fun setPlayhead(args: JSONObject): JSONObject =
        requireOk(hub.dispatch("timeline.set_playhead", args))

    override fun undo(projectId: String?): JSONObject =
        requireOk(hub.dispatch("timeline.undo"))

    override fun redo(projectId: String?): JSONObject =
        requireOk(hub.dispatch("timeline.redo"))

    override fun exportPreview(args: JSONObject, maxSide: Int, quality: Int): McpPreviewImage {
        val req = JSONObject(args.toString())
            .put("maxSide", maxSide)
            .put("quality", quality)
        val data = requireOk(hub.dispatch("preview.render_frame", req))
        val base64 = data.optString("data", "")
        if (base64.isEmpty()) {
            throw McpToolException("Preview renderer returned no frame data.")
        }
        val bytes = android.util.Base64.decode(base64, android.util.Base64.DEFAULT)
        return McpPreviewImage(
            bytes = bytes,
            mimeType = data.optString("mimeType", "image/png"),
            width = data.optInt("width", 0),
            height = data.optInt("height", 0),
            timeMs = data.optInt("timeMs", 0),
        )
    }

    override fun runTool(args: JSONObject): JSONObject =
        requireOk(hub.dispatch("tool.run", args))

    private fun mapJobStatus(status: McpJobStatus): McpCommandStatus = when (status) {
        McpJobStatus.QUEUED -> McpCommandStatus.QUEUED
        McpJobStatus.RUNNING -> McpCommandStatus.RUNNING
        McpJobStatus.COMPLETED -> McpCommandStatus.COMPLETED
        McpJobStatus.FAILED -> McpCommandStatus.FAILED
        McpJobStatus.CANCELLED -> McpCommandStatus.CANCELLED
    }

    fun dispatchEnvelope(command: String, args: JSONObject, context: McpDispatchContext): McpEnvelope {
        return when (command) {
            "app.capabilities" -> {
                val report = context.capabilityProvider?.report()
                if (report != null) {
                    McpEnvelope.ok(command, report.toJson())
                } else {
                    hub.dispatch(command, args).toMcpEnvelope(command)
                }
            }
            "job.status" -> {
                val jobId = args.optString("jobId", "").ifEmpty { args.optString("job_id", "") }
                val snap = jobManager.getStatus(jobId)
                    ?: return McpEnvelope.error(command, McpErrorCode.NOT_FOUND, "Job not found: $jobId")
                McpEnvelope.ok(command, snap.toJson(), jobId = snap.jobId, status = mapJobStatus(snap.status))
            }
            "job.list" -> {
                val jobsArray = jobManager.listJobsJson()
                McpEnvelope.ok(command, JSONObject().put("jobs", jobsArray).put("count", jobsArray.length()))
            }
            "job.cancel" -> {
                val jobId = args.optString("jobId", "").ifEmpty { args.optString("job_id", "") }
                val cancelledSnap = jobManager.cancel(jobId)
                    ?: return McpEnvelope.error(command, McpErrorCode.NOT_FOUND, "Job not found or already finished: $jobId")
                McpEnvelope.ok(
                    command,
                    cancelledSnap.toJson(),
                    jobId = cancelledSnap.jobId,
                    status = mapJobStatus(cancelledSnap.status),
                )
            }
            "tx.begin" -> {
                val tx = transactionManager.begin(args.optString("label", "MCP Transaction"))
                McpEnvelope.ok(command, tx.toJson(), transactionId = tx.transactionId)
            }
            "tx.commit" -> {
                val txId = args.optString("transactionId", "").ifEmpty { args.optString("transaction_id", "") }
                transactionManager.commit(txId)
            }
            "tx.rollback" -> {
                val txId = args.optString("transactionId", "").ifEmpty { args.optString("transaction_id", "") }
                transactionManager.rollback(txId)
            }
            else -> hub.dispatch(command, args).toMcpEnvelope(command)
        }
    }
}

object McpServiceRuntime {
    private val lock = Any()
    private val _state = MutableStateFlow(McpServiceState())
    val state: StateFlow<McpServiceState> = _state.asStateFlow()

    @Volatile
    private var config: McpServerConfig = McpServerConfig()

    @Volatile
    var handlerProvider: (() -> McpCommandHandler)? = null

    @Volatile
    var engineContextProvider: (() -> EngineContext)? = null

    private var server: AndroidMcpServer? = null
    private var dispatcher: McpDispatcher? = null
    private var jobManager: McpJobManager? = null
    private var transactionManager: McpTransactionManager? = null
    private var vfxBridge: VfxEngineBridge? = null

    private fun ensureDispatcher(): McpDispatcher {
        val current = dispatcher
        if (current != null) return current
        val customHandler = handlerProvider?.invoke()
        if (customHandler != null) {
            return McpDispatcher(
                handler = customHandler,
                configProvider = { config },
                onLogChange = { entries ->
                    _state.update { it.copy(history = entries) }
                },
            ).also { dispatcher = it }
        }
        val activeVfxBridge = vfxBridge ?: VfxEngineBridge().also { vfxBridge = it }
        val activeJobs = jobManager ?: McpJobManager().also { jobManager = it }
        val activeTx = transactionManager ?: McpTransactionManager().also { transactionManager = it }
        val engineCtx = engineContextProvider?.invoke() ?: DefaultEngineContext(
            allowRemoteEdits = config.allowRemoteEdits,
            vfxBridge = activeVfxBridge,
        )
        val hub = AdapterHub(engineCtx)
        val universalHandler = UniversalMcpHandler(hub, activeJobs, activeTx)
        val registry = McpRegistry(
            defaultExecutor = UniversalCommandExecutor { command, args, ctx ->
                universalHandler.dispatchEnvelope(command, args, ctx)
            },
        )
        val capabilityProvider = CapabilityProvider {
            CapabilityReport.build(
                platform = "android",
                toolsProvider = { registry.listCommands().map { it.name } },
                gpuBackendsProvider = { listOf(activeVfxBridge.capability.selectedBackend.displayName) },
                simTypesProvider = {
                    listOf("PARTICLES_3D", "RIGID_COLLISION", "WIND_FIELD", "LIQUID_PBF", "FLUID_EULER_3D")
                },
                missingDependenciesProvider = {
                    buildList {
                        if (engineCtx.projectStore == null) add("ProjectStoreBridge")
                        if (engineCtx.activeScene() == null) add("ActiveScene")
                        if (engineCtx.previewRenderer == null) add("PreviewRenderBridge")
                        if (engineCtx.exportBridge == null) add("ExportBridge")
                        if (!activeVfxBridge.gpuComputeAvailable) add("VerifiedGpuCompute")
                    }
                },
                platformLimitationsProvider = {
                    listOf("VFX physics uses ${activeVfxBridge.capability.selectedBackend.displayName}.")
                },
                realEngineRender = engineCtx.previewRenderer != null,
                vulkanCompute = activeVfxBridge.gpuComputeAvailable,
                nativeAi = engineCtx.canExecuteNativeAi() && engineCtx.androidContext != null,
                vfxCpuEngine = activeVfxBridge.isAvailable,
                vfxGpuCompute = activeVfxBridge.gpuComputeAvailable,
            )
        }
        return McpDispatcher(
            handler = universalHandler,
            configProvider = { config },
            onLogChange = { entries ->
                _state.update { it.copy(history = entries) }
            },
            universalRegistry = registry,
            dispatchContextProvider = {
                McpDispatchContext(
                    jobManager = activeJobs,
                    transactionManager = activeTx,
                    capabilityProvider = capabilityProvider,
                    allowRemoteEdits = config.allowRemoteEdits,
                )
            },
        ).also { dispatcher = it }
    }

    fun updateConfig(next: McpServerConfig) {
        val sanitized = next.sanitized().let { cfg ->
            if (cfg.authToken.isBlank()) cfg.copy(authToken = McpAuth.generateToken()) else cfg
        }
        synchronized(lock) {
            config = sanitized
            _state.update {
                it.copy(
                    config = sanitized,
                    boundHost = if (it.running) it.boundHost else sanitized.effectiveHost(),
                    boundPort = if (it.running) it.boundPort else sanitized.port,
                )
            }
        }
    }

    fun startServer(nextConfig: McpServerConfig? = null): McpServerSnapshot {
        val activeServer = synchronized(lock) {
            if (nextConfig != null) {
                config = nextConfig.sanitized()
            }
            if (config.authToken.isBlank()) {
                config = config.copy(authToken = McpAuth.generateToken())
            }
            if (!config.enabled) {
                config = config.copy(enabled = true)
            }
            val disp = ensureDispatcher()
            server ?: AndroidMcpServer(
                dispatcher = disp,
                configProvider = { config },
                onStateChanged = { snap ->
                    _state.update {
                        it.copy(
                            config = config,
                            running = snap.running,
                            boundHost = snap.boundHost,
                            boundPort = snap.boundPort,
                            activeClients = snap.activeClients,
                            totalRequests = snap.totalRequests,
                            lastError = snap.lastError,
                        )
                    }
                },
            ).also { server = it }
        }
        val snap = activeServer.start()
        _state.update {
            it.copy(
                config = config,
                running = snap.running,
                boundHost = snap.boundHost,
                boundPort = snap.boundPort,
                activeClients = snap.activeClients,
                totalRequests = snap.totalRequests,
                lastError = snap.lastError,
            )
        }
        return snap
    }

    fun stopServer() {
        val activeServer = synchronized(lock) {
            val s = server
            server = null
            s
        }
        activeServer?.stop()
        AndroidCloudflareTunnel.stop()
        _state.update {
            it.copy(
                running = false,
                activeClients = 0,
            )
        }
    }

    fun resetHandler() {
        synchronized(lock) {
            dispatcher = null
        }
    }

    fun clearHistory() {
        synchronized(lock) { dispatcher }?.clearHistory()
        _state.update { it.copy(history = emptyList()) }
    }

    fun schemaJson(format: String? = null): JSONObject {
        val current = _state.value
        val displayHost = if (current.config.lanAccess) localLanIp() ?: McpProtocolConstants.DEFAULT_HOST else current.boundHost
        val url = current.config.connectionUrl(displayHost, current.boundPort)
        return synchronized(lock) { ensureDispatcher() }.schemaJson(url, format)
    }

    fun localLanIp(): String? = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return@runCatching null
        while (interfaces.hasMoreElements()) {
            val iface = interfaces.nextElement()
            if (!iface.isUp || iface.isLoopback) continue
            val addresses = iface.inetAddresses
            while (addresses.hasMoreElements()) {
                val addr = addresses.nextElement()
                if (addr is Inet4Address && !addr.isLoopbackAddress && addr.isSiteLocalAddress) {
                    return@runCatching addr.hostAddress
                }
            }
        }
        null
    }.getOrNull()
}

class AndroidMcpService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                shutdownServer()
                return START_NOT_STICKY
            }
            ACTION_START, null -> {
                intent?.getStringExtra(EXTRA_CONFIG_JSON)?.let { raw ->
                    runCatching { McpServerConfig.fromJson(JSONObject(raw)) }
                        .onSuccess { McpServiceRuntime.updateConfig(it) }
                }
                val snap = McpServiceRuntime.startServer()
                if (!snap.running) {
                    shutdownServer()
                    return START_NOT_STICKY
                }
                if (!enterForeground(snap)) {
                    shutdownServer()
                    return START_NOT_STICKY
                }
                val cfConfig = AndroidCloudflareTunnel.loadConfig(applicationContext)
                if (cfConfig.autoStartWithMcp && cfConfig.mode != McpTunnelMode.NONE) {
                    AndroidCloudflareTunnel.start(applicationContext, cfConfig, snap.boundPort)
                }
                return START_NOT_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    override fun onDestroy() {
        McpServiceRuntime.stopServer()
        AndroidCloudflareTunnel.stop()
        super.onDestroy()
    }

    private fun shutdownServer() {
        McpServiceRuntime.stopServer()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun enterForeground(snapshot: McpServerSnapshot): Boolean = try {
        ensureChannel()
        val notification = buildNotification(snapshot)
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        true
    } catch (_: Exception) {
        false
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT < 26) return
        val manager = NotificationManagerCompat.from(this)
        val channel = NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
            .setName("AI Control Server (MCP)")
            .setDescription("Runs while external AI clients can connect to AbsentMotion.")
            .setShowBadge(false)
            .build()
        manager.createNotificationChannel(channel)
    }

    private fun buildNotification(snapshot: McpServerSnapshot): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            NOTIFICATION_ID,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stopIntent = PendingIntent.getService(
            this,
            NOTIFICATION_ID + 1,
            stopIntent(this),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val displayHost = if (snapshot.boundHost == "0.0.0.0") {
            McpServiceRuntime.localLanIp() ?: "0.0.0.0"
        } else {
            snapshot.boundHost
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("AbsentMotion MCP Server")
            .setContentText("Listening on $displayHost:${snapshot.boundPort}")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openIntent)
            .addAction(0, "Stop", stopIntent)
            .build()
    }

    companion object {
        const val CHANNEL_ID = "am_mcp_server"
        const val NOTIFICATION_ID = 4721
        const val ACTION_START = "app.absentmotion.mcp.START"
        const val ACTION_STOP = "app.absentmotion.mcp.STOP"
        const val EXTRA_CONFIG_JSON = "config_json"

        fun startIntent(context: Context, config: McpServerConfig? = null): Intent =
            Intent(context, AndroidMcpService::class.java)
                .setAction(ACTION_START)
                .also { intent ->
                    if (config != null) intent.putExtra(EXTRA_CONFIG_JSON, config.toJson().toString())
                }

        fun stopIntent(context: Context): Intent =
            Intent(context, AndroidMcpService::class.java).setAction(ACTION_STOP)

        fun start(context: Context, config: McpServerConfig? = null) {
            ContextCompat.startForegroundService(context, startIntent(context, config))
        }

        fun stop(context: Context) {
            context.startService(stopIntent(context))
        }
    }
}
