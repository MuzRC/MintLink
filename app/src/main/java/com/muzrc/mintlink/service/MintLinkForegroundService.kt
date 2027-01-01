package com.muzrc.mintlink.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.muzrc.mintlink.R
import com.muzrc.mintlink.data.ConnectionState
import com.muzrc.mintlink.data.MintLinkConfig
import com.muzrc.mintlink.data.MintLinkPreferences
import com.muzrc.mintlink.data.TransferDirection
import com.muzrc.mintlink.data.TransferRecord
import com.muzrc.mintlink.data.TransferType
import com.muzrc.mintlink.network.MintLinkClient
import com.muzrc.mintlink.network.MintLinkRealtimeHub
import com.muzrc.mintlink.network.RealtimeEvent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicLong

class MintLinkForegroundService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var prefs: MintLinkPreferences
    private var clipboardManager: ClipboardManager? = null

    private val connectionGeneration = AtomicLong(0L)

    @Volatile
    private var activeWebSocket: WebSocket? = null

    @Volatile
    private var activeEndpointKey: String = ""

    @Volatile
    private var latestConfig: MintLinkConfig = MintLinkConfig()

    @Volatile
    private var userStopped: Boolean = false

    private var reconnectJob: Job? = null
    private var reconnectAttempt: Int = 0

    private val clipboardListener = ClipboardManager.OnPrimaryClipChangedListener {
        val cfg = latestConfig
        if (!cfg.clipboardAutoPush || MintLinkRealtimeHub.connectionState.value != ConnectionState.CONNECTED) {
            return@OnPrimaryClipChangedListener
        }
        val text = readPrimaryClipboardText() ?: return@OnPrimaryClipChangedListener
        if (text.isBlank() || MintLinkRealtimeHub.shouldIgnoreLocalClipboardEcho(text)) {
            return@OnPrimaryClipChangedListener
        }
        MintLinkRealtimeHub.updateLatestClipboard(text)
        serviceScope.launch {
            val sentViaWs = sendClipboardOverWs(text)
            if (!sentViaWs) {
                MintLinkClient.pushClipboard(cfg, text)
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = MintLinkPreferences(applicationContext)
        ensureNotificationChannel()
        clipboardManager = getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        runCatching { clipboardManager?.addPrimaryClipChangedListener(clipboardListener) }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP, ACTION_PAUSE_FOR_UPDATE -> {
                userStopped = true
                closeSocketAndStop()
                return START_NOT_STICKY
            }
            ACTION_PUSH_CLIPBOARD -> {
                val text = intent.getStringExtra(EXTRA_TEXT).orEmpty()
                if (text.isNotBlank()) {
                    serviceScope.launch {
                        val cfg = prefs.getConfigSnapshot()
                        if (!sendClipboardOverWs(text) && cfg.isConfigured) {
                            MintLinkClient.pushClipboard(cfg, text)
                        }
                    }
                }
                return START_STICKY
            }
            ACTION_RECONNECT -> {
                userStopped = false
                promoteToForeground(currentStatusNotificationText())
                startConnectionCycle(forceRestart = true)
                return START_STICKY
            }
            ACTION_START, null -> {
                userStopped = false
                promoteToForeground(currentStatusNotificationText())
                startConnectionCycle(forceRestart = false)
                return START_STICKY
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        userStopped = true
        connectionGeneration.incrementAndGet()
        runCatching { clipboardManager?.removePrimaryClipChangedListener(clipboardListener) }
        reconnectJob?.cancel()
        val oldWs = activeWebSocket
        activeWebSocket = null
        activeEndpointKey = ""
        runCatching { oldWs?.close(1000, "Service destroyed") }
        serviceScope.cancel()
        if (MintLinkRealtimeHub.connectionState.value != ConnectionState.DISCONNECTED) {
            MintLinkRealtimeHub.setConnectionState(ConnectionState.DISCONNECTED)
        }
        super.onDestroy()
    }

    private fun endpointKey(cfg: MintLinkConfig): String =
        "${cfg.host.trim()}:${cfg.port}:${cfg.token.trim()}"

    private fun currentStatusNotificationText(): String {
        return if (MintLinkRealtimeHub.connectionState.value == ConnectionState.CONNECTED) {
            val hostLabel = MintLinkRealtimeHub.serverInfo.value?.hostname?.ifBlank { latestConfig.host }
                ?: latestConfig.host.ifBlank { "Linux Mint" }
            getString(R.string.notif_sync_connected, hostLabel)
        } else {
            getString(R.string.notif_sync_disconnected)
        }
    }

    private fun startConnectionCycle(forceRestart: Boolean) {
        reconnectJob?.cancel()
        reconnectJob = serviceScope.launch {
            val cfg = prefs.getConfigSnapshot()
            latestConfig = cfg
            if (!cfg.isConfigured) {
                MintLinkRealtimeHub.setConnectionState(ConnectionState.DISCONNECTED)
                closeSocketAndStop()
                return@launch
            }

            val nextKey = endpointKey(cfg)
            val alreadyLiveOnSameHost = activeWebSocket != null &&
                activeEndpointKey == nextKey &&
                MintLinkRealtimeHub.connectionState.value == ConnectionState.CONNECTED

            // Jika sudah bersambung ke hos & token yang sama, elak putuskan soket aktif
            if (alreadyLiveOnSameHost && !forceRestart) {
                MintLinkClient.ping(cfg).onSuccess { info ->
                    MintLinkRealtimeHub.updateServerInfo(info)
                    prefs.updateLastHostName(info.hostname)
                    updateNotification(getString(R.string.notif_sync_connected, info.hostname.ifBlank { cfg.host }))
                }
                return@launch
            }

            // Naikkan generasi SEBELUM menutup soket lama supaya callback onClosed/onFailure lama diabaikan sepenuhnya
            val myGen = connectionGeneration.incrementAndGet()
            val previousWs = activeWebSocket
            activeWebSocket = null
            activeEndpointKey = nextKey
            if (previousWs != null) {
                runCatching { previousWs.close(1000, "Replaced") }
            }

            MintLinkRealtimeHub.setConnectionState(ConnectionState.CONNECTING)
            MintLinkClient.ping(cfg).onSuccess { info ->
                if (myGen == connectionGeneration.get()) {
                    MintLinkRealtimeHub.updateServerInfo(info)
                    prefs.updateLastHostName(info.hostname)
                }
            }

            // Semak semula jika pengguna sempat hentikan servis ketika ping sedang berjalan
            if (userStopped || myGen != connectionGeneration.get()) {
                return@launch
            }

            val newWs = MintLinkClient.openWebSocket(cfg, object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (myGen != connectionGeneration.get() || userStopped) {
                        runCatching { webSocket.close(1000, "Stale socket") }
                        return
                    }
                    activeWebSocket = webSocket
                    reconnectAttempt = 0
                    val hostLabel = MintLinkRealtimeHub.serverInfo.value?.hostname?.ifBlank { cfg.host } ?: cfg.host
                    MintLinkRealtimeHub.setConnectionState(ConnectionState.CONNECTED)
                    updateNotification(getString(R.string.notif_sync_connected, hostLabel))
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    if (myGen != connectionGeneration.get()) return
                    handleIncomingWsMessage(text)
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    runCatching { webSocket.close(1000, null) }
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    // Abaikan acara onClosed daripada soket lama yang sengaja diganti
                    if (myGen != connectionGeneration.get()) return
                    if (activeWebSocket === webSocket) {
                        activeWebSocket = null
                    }
                    if (!userStopped) {
                        scheduleReconnect(null, expectedGen = myGen)
                    } else {
                        MintLinkRealtimeHub.setConnectionState(ConnectionState.DISCONNECTED)
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    // Abaikan acara onFailure daripada soket lama yang sengaja diganti
                    if (myGen != connectionGeneration.get()) return
                    if (activeWebSocket === webSocket) {
                        activeWebSocket = null
                    }
                    if (!userStopped) {
                        scheduleReconnect(t.message ?: "Connection lost", expectedGen = myGen)
                    }
                }
            })

            if (myGen == connectionGeneration.get() && !userStopped) {
                activeWebSocket = newWs
            } else {
                runCatching { newWs.close(1000, "Cancelled") }
            }
        }
    }

    private fun scheduleReconnect(errorMsg: String?, expectedGen: Long) {
        if (expectedGen != connectionGeneration.get() || userStopped) return
        reconnectJob?.cancel()
        reconnectJob = serviceScope.launch {
            if (expectedGen != connectionGeneration.get() || userStopped) return@launch
            val cfg = prefs.getConfigSnapshot()
            latestConfig = cfg
            if (userStopped || !cfg.isConfigured || !cfg.autoReconnect) {
                MintLinkRealtimeHub.setConnectionState(
                    if (errorMsg != null) ConnectionState.ERROR else ConnectionState.DISCONNECTED,
                    errorMsg
                )
                updateNotification(getString(R.string.notif_sync_disconnected))
                return@launch
            }

            MintLinkRealtimeHub.setConnectionState(ConnectionState.CONNECTING, errorMsg)
            updateNotification(getString(R.string.notif_sync_disconnected))
            val delaySec = when (reconnectAttempt) {
                0 -> 2L
                1 -> 5L
                2 -> 10L
                else -> 20L
            }
            reconnectAttempt++
            delay(delaySec * 1000L)
            if (!userStopped && expectedGen == connectionGeneration.get()) {
                startConnectionCycle(forceRestart = true)
            }
        }
    }

    private fun handleIncomingWsMessage(raw: String) {
        serviceScope.launch {
            val json = runCatching { JSONObject(raw) }.getOrNull() ?: return@launch
            val type = json.optString("type", "")
            val cfg = prefs.getConfigSnapshot()
            latestConfig = cfg

            when (type) {
                "clipboard" -> {
                    val clipText = json.optString("text", "")
                    if (clipText.isBlank()) return@launch
                    MintLinkRealtimeHub.markAppliedFromRemote(clipText)
                    var applied = false
                    if (cfg.clipboardAutoPull) {
                        applied = writePrimaryClipboardText(clipText)
                    }
                    prefs.appendHistory(
                        TransferRecord(
                            id = UUID.randomUUID().toString(),
                            type = TransferType.CLIPBOARD,
                            direction = TransferDirection.RECEIVED,
                            title = "Clipboard",
                            preview = clipText.take(160),
                            sizeBytes = clipText.toByteArray().size.toLong()
                        )
                    )
                    MintLinkRealtimeHub.emitEvent(RealtimeEvent.ClipboardReceived(clipText, applied))
                }

                "text" -> {
                    val msgText = json.optString("text", "")
                    if (msgText.isBlank()) return@launch
                    prefs.appendHistory(
                        TransferRecord(
                            id = UUID.randomUUID().toString(),
                            type = TransferType.TEXT,
                            direction = TransferDirection.RECEIVED,
                            title = "Note",
                            preview = msgText.take(200),
                            sizeBytes = msgText.toByteArray().size.toLong()
                        )
                    )
                    MintLinkRealtimeHub.emitEvent(RealtimeEvent.TextReceived(msgText))
                }

                "file_ready" -> {
                    val fileName = json.optString("filename", "").trim()
                    if (fileName.isBlank()) return@launch
                    val safeName = File(fileName).name
                    val targetDir = File(filesDir, "transfers")
                    val destFile = File(targetDir, safeName)
                    val dlResult = MintLinkClient.downloadSharedFile(cfg, safeName, destFile)
                    dlResult.onSuccess { saved ->
                        prefs.appendHistory(
                            TransferRecord(
                                id = UUID.randomUUID().toString(),
                                type = TransferType.FILE,
                                direction = TransferDirection.RECEIVED,
                                title = saved.name,
                                preview = saved.absolutePath,
                                filePath = saved.absolutePath,
                                sizeBytes = saved.length()
                            )
                        )
                        MintLinkRealtimeHub.emitEvent(
                            RealtimeEvent.FileReceived(saved.name, saved.absolutePath, saved.length())
                        )
                    }.onFailure { err ->
                        MintLinkRealtimeHub.emitEvent(
                            RealtimeEvent.ToastMessage(err.message ?: "File download failed", isError = true)
                        )
                    }
                }
            }
        }
    }

    private fun sendClipboardOverWs(text: String): Boolean {
        val ws = activeWebSocket ?: return false
        val payload = JSONObject()
            .put("type", "clipboard")
            .put("text", text)
            .toString()
        return runCatching { ws.send(payload) }.getOrDefault(false)
    }

    private fun readPrimaryClipboardText(): String? {
        return runCatching {
            val clip = clipboardManager?.primaryClip ?: return null
            if (clip.itemCount <= 0) return null
            clip.getItemAt(0).coerceToText(applicationContext)?.toString()
        }.getOrNull()
    }

    private suspend fun writePrimaryClipboardText(text: String): Boolean = withContext(Dispatchers.Main) {
        runCatching {
            val cm = clipboardManager ?: return@withContext false
            cm.setPrimaryClip(ClipData.newPlainText("MintLink", text))
            true
        }.getOrDefault(false)
    }

    private fun closeSocketAndStop() {
        connectionGeneration.incrementAndGet()
        reconnectJob?.cancel()
        val oldWs = activeWebSocket
        activeWebSocket = null
        activeEndpointKey = ""
        runCatching { oldWs?.close(1000, "Stopped") }
        MintLinkRealtimeHub.setConnectionState(ConnectionState.DISCONNECTED)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_sync),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(statusText: String): Notification {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val contentIntent = launchIntent?.let {
            PendingIntent.getActivity(this, 100, it, pendingFlags)
        }

        val stopIntent = Intent(this, MintLinkForegroundService::class.java).apply {
            action = ACTION_STOP
        }
        val stopPending = PendingIntent.getService(this, 101, stopIntent, pendingFlags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(statusText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(contentIntent)
            .addAction(0, getString(R.string.action_disconnect), stopPending)
            .build()
    }

    private fun promoteToForeground(statusText: String) {
        val notification = buildNotification(statusText)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun updateNotification(statusText: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildNotification(statusText))
    }

    companion object {
        private const val CHANNEL_ID = "mintlink_live_sync"
        private const val NOTIFICATION_ID = 4101

        const val ACTION_START = "com.muzrc.mintlink.action.START_SYNC"
        const val ACTION_STOP = "com.muzrc.mintlink.action.STOP_SYNC"
        const val ACTION_RECONNECT = "com.muzrc.mintlink.action.RECONNECT_SYNC"
        const val ACTION_PAUSE_FOR_UPDATE = "com.muzrc.mintlink.action.PAUSE_FOR_UPDATE"
        const val ACTION_PUSH_CLIPBOARD = "com.muzrc.mintlink.action.PUSH_CLIPBOARD"
        const val EXTRA_TEXT = "extra_text"

        fun start(context: Context) {
            val intent = Intent(context, MintLinkForegroundService::class.java).apply {
                action = ACTION_START
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun reconnect(context: Context) {
            val intent = Intent(context, MintLinkForegroundService::class.java).apply {
                action = ACTION_RECONNECT
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MintLinkForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }

        fun pauseForUpdate(context: Context) {
            runCatching {
                val intent = Intent(context, MintLinkForegroundService::class.java).apply {
                    action = ACTION_PAUSE_FOR_UPDATE
                }
                context.startService(intent)
            }
        }
    }
}
