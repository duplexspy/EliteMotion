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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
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

object McpServiceRuntime {
    private val lock = Any()
    private val _state = MutableStateFlow(McpServiceState())
    val state: StateFlow<McpServiceState> = _state.asStateFlow()

    @Volatile
    private var config: McpServerConfig = McpServerConfig()

    @Volatile
    var handlerProvider: (() -> McpCommandHandler)? = null

    private var server: AndroidMcpServer? = null
    private var dispatcher: McpDispatcher? = null

    private fun ensureDispatcher(): McpDispatcher {
        val current = dispatcher
        if (current != null) return current
        val handler = handlerProvider?.invoke() ?: InMemoryMcpCommandHandler()
        return McpDispatcher(
            handler = handler,
            configProvider = { config },
            onLogChange = { entries ->
                _state.update { it.copy(history = entries) }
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
                return START_NOT_STICKY
            }
            else -> return START_NOT_STICKY
        }
    }

    override fun onDestroy() {
        McpServiceRuntime.stopServer()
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
