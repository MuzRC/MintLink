package com.muzrc.mintlink.ui

import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.muzrc.mintlink.R
import com.muzrc.mintlink.data.CommandResult
import com.muzrc.mintlink.data.ConnectionState
import com.muzrc.mintlink.data.MintLinkConfig
import com.muzrc.mintlink.data.MintLinkPreferences
import com.muzrc.mintlink.data.RemoteReleaseInfo
import com.muzrc.mintlink.data.ServerInfo
import com.muzrc.mintlink.data.ShizukuStatus
import com.muzrc.mintlink.data.TransferDirection
import com.muzrc.mintlink.data.TransferRecord
import com.muzrc.mintlink.data.TransferType
import com.muzrc.mintlink.data.UpdateCheckUiState
import com.muzrc.mintlink.data.UpdateDownloadState
import com.muzrc.mintlink.network.AppUpdateManager
import com.muzrc.mintlink.network.MintLinkClient
import com.muzrc.mintlink.network.MintLinkRealtimeHub
import com.muzrc.mintlink.network.RealtimeEvent
import com.muzrc.mintlink.service.MintLinkForegroundService
import com.muzrc.mintlink.service.UpdateDownloadService
import com.muzrc.mintlink.shizuku.ShizukuBridge
import com.muzrc.mintlink.util.LocaleManager
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class MintLinkViewModel(application: Application) : AndroidViewModel(application) {

    private val appContext: Context = application.applicationContext
    private val prefs = MintLinkPreferences(appContext)

    val config: StateFlow<MintLinkConfig> = prefs.configFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = MintLinkConfig()
    )

    val history: StateFlow<List<TransferRecord>> = prefs.historyFlow.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = emptyList()
    )

    val connectionState: StateFlow<ConnectionState> = MintLinkRealtimeHub.connectionState
    val serverInfo: StateFlow<ServerInfo?> = MintLinkRealtimeHub.serverInfo
    val latestClipboard: StateFlow<String> = MintLinkRealtimeHub.latestClipboard
    val lastError: StateFlow<String?> = MintLinkRealtimeHub.lastError

    val shizukuStatus: StateFlow<ShizukuStatus> = ShizukuBridge.status
    val shizukuVersion: StateFlow<Int> = ShizukuBridge.shizukuVersion
    val shizukuLastLog: StateFlow<String> = ShizukuBridge.lastLog

    val updateCheckState: StateFlow<UpdateCheckUiState> = AppUpdateManager.checkState
    val updateDownloadState: StateFlow<UpdateDownloadState> = AppUpdateManager.downloadState

    private val _isUploading = MutableStateFlow(false)
    val isUploading: StateFlow<Boolean> = _isUploading.asStateFlow()

    private val _uploadProgress = MutableStateFlow(0)
    val uploadProgress: StateFlow<Int> = _uploadProgress.asStateFlow()

    private val _isSendingText = MutableStateFlow(false)
    val isSendingText: StateFlow<Boolean> = _isSendingText.asStateFlow()

    private val _isRunningCommand = MutableStateFlow(false)
    val isRunningCommand: StateFlow<Boolean> = _isRunningCommand.asStateFlow()

    private val _lastCommandResult = MutableStateFlow<CommandResult?>(null)
    val lastCommandResult: StateFlow<CommandResult?> = _lastCommandResult.asStateFlow()

    private val _snackbarMessages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val snackbarMessages: SharedFlow<String> = _snackbarMessages.asSharedFlow()

    private var autoConnectAttempted = false

    init {
        ShizukuBridge.init(appContext)
        viewModelScope.launch {
            MintLinkRealtimeHub.events.collect { event ->
                when (event) {
                    is RealtimeEvent.ClipboardReceived -> {
                        if (event.appliedToSystem) {
                            emitToast(appContext.getString(R.string.transfer_copied))
                        }
                    }
                    is RealtimeEvent.FileReceived -> {
                        emitToast(appContext.getString(R.string.transfer_saved_fmt, event.fileName))
                    }
                    is RealtimeEvent.TextReceived -> {
                        emitToast("${appContext.getString(R.string.transfer_dir_received)}: ${event.text.take(40)}")
                    }
                    is RealtimeEvent.ToastMessage -> emitToast(event.message)
                }
            }
        }
    }

    fun tryAutoConnectOnce() {
        if (autoConnectAttempted) return
        autoConnectAttempted = true
        viewModelScope.launch {
            val cfg = prefs.getConfigSnapshot()
            if (cfg.isConfigured && cfg.autoReconnect && connectionState.value == ConnectionState.DISCONNECTED) {
                connect()
            }
            if (cfg.shizukuEnabled) {
                ShizukuBridge.ensureRunningIfEnabled(appContext, cfg, forceManual = false)
            }
        }
    }

    fun refreshShizukuStatus() {
        ShizukuBridge.refreshStatus(appContext)
    }

    fun setShizukuEnabled(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setShizukuEnabled(enabled)
            if (enabled) {
                val cfg = prefs.getConfigSnapshot()
                ShizukuBridge.ensureRunningIfEnabled(appContext, cfg, forceManual = false)
            } else {
                ShizukuBridge.refreshStatus(appContext)
            }
        }
    }

    fun setShizukuAutoStart(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setShizukuAutoStart(enabled)
            if (enabled) {
                val cfg = prefs.getConfigSnapshot()
                ShizukuBridge.ensureRunningIfEnabled(appContext, cfg, forceManual = false)
            }
        }
    }

    fun setShizukuSilentUpdate(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setShizukuSilentUpdate(enabled)
        }
    }

    fun saveShizukuAuth(rawAuth: String) {
        val cleaned = rawAuth.trim()
        viewModelScope.launch {
            prefs.setShizukuAuth(cleaned)
            emitToast(appContext.getString(R.string.shizuku_auth_saved))
            if (cleaned.isNotBlank()) {
                val cfg = prefs.getConfigSnapshot()
                if (cfg.shizukuEnabled && cfg.shizukuAutoStart) {
                    ShizukuBridge.ensureRunningIfEnabled(appContext, cfg, forceManual = false)
                }
            }
        }
    }

    fun requestShizukuPermission() {
        val requested = ShizukuBridge.requestPermission(appContext)
        if (!requested) {
            ShizukuBridge.refreshStatus(appContext)
        }
    }

    fun startShizukuNow(authInput: String) {
        viewModelScope.launch {
            val trimmed = authInput.trim()
            if (trimmed.isNotBlank()) {
                prefs.setShizukuAuth(trimmed)
            }
            val cfg = prefs.getConfigSnapshot()
            if (cfg.shizukuAuth.isBlank()) {
                emitToast(appContext.getString(R.string.shizuku_auth_required))
                return@launch
            }
            val status = ShizukuBridge.ensureRunningIfEnabled(appContext, cfg, forceManual = true)
            if (status == ShizukuStatus.PERMISSION_REQUIRED) {
                ShizukuBridge.requestPermission(appContext)
            }
        }
    }

    fun stopShizukuNow(authInput: String) {
        viewModelScope.launch {
            val trimmed = authInput.trim()
            if (trimmed.isNotBlank()) {
                prefs.setShizukuAuth(trimmed)
            }
            val cfg = prefs.getConfigSnapshot()
            if (cfg.shizukuAuth.isBlank()) {
                emitToast(appContext.getString(R.string.shizuku_auth_required))
                return@launch
            }
            ShizukuBridge.sendStopIntent(appContext, cfg.shizukuAuth)
        }
    }

    fun saveConnectionAndConnect(host: String, portText: String, token: String) {
        val port = portText.trim().toIntOrNull()?.coerceIn(1, 65535) ?: 8765
        viewModelScope.launch {
            prefs.saveConnection(host, port, token)
            connect()
        }
    }

    fun applyQrScanResult(raw: String) {
        val parsed = MintLinkClient.parseQrPayload(raw)
        if (parsed == null) {
            emitToast(appContext.getString(R.string.connect_qr_invalid))
            return
        }
        viewModelScope.launch {
            prefs.saveConnection(
                host = parsed.host,
                port = parsed.port,
                token = parsed.token,
                hostName = parsed.hostname
            )
            connect()
        }
    }

    fun connect() {
        viewModelScope.launch {
            val cfg = prefs.getConfigSnapshot()
            if (!cfg.isConfigured) {
                MintLinkRealtimeHub.setConnectionState(
                    ConnectionState.ERROR,
                    appContext.getString(R.string.connect_token_hint)
                )
                return@launch
            }
            if (cfg.backgroundSync) {
                MintLinkForegroundService.reconnect(appContext)
            } else {
                MintLinkRealtimeHub.setConnectionState(ConnectionState.CONNECTING)
                val result = MintLinkClient.ping(cfg)
                result.onSuccess { info ->
                    MintLinkRealtimeHub.updateServerInfo(info)
                    prefs.updateLastHostName(info.hostname)
                    MintLinkRealtimeHub.setConnectionState(ConnectionState.CONNECTED)
                }.onFailure { err ->
                    MintLinkRealtimeHub.setConnectionState(
                        ConnectionState.ERROR,
                        err.message ?: appContext.getString(R.string.status_error)
                    )
                }
            }
        }
    }

    fun disconnect() {
        MintLinkForegroundService.stop(appContext)
        MintLinkRealtimeHub.setConnectionState(ConnectionState.DISCONNECTED)
    }

    fun sendTextNote(rawText: String, onSent: () -> Unit = {}) {
        val text = rawText.trim()
        if (text.isEmpty() || _isSendingText.value) return
        viewModelScope.launch {
            _isSendingText.value = true
            val cfg = prefs.getConfigSnapshot()
            val result = MintLinkClient.sendText(cfg, text)
            _isSendingText.value = false
            result.onSuccess {
                prefs.appendHistory(
                    TransferRecord(
                        id = UUID.randomUUID().toString(),
                        type = TransferType.TEXT,
                        direction = TransferDirection.SENT,
                        title = text.lineSequence().firstOrNull()?.take(48).orEmpty().ifBlank { "Note" },
                        preview = text.take(220),
                        sizeBytes = text.toByteArray().size.toLong(),
                        success = true
                    )
                )
                onSent()
                emitToast(appContext.getString(R.string.status_done))
            }.onFailure { err ->
                emitToast(err.message ?: appContext.getString(R.string.status_error))
            }
        }
    }

    fun sendFileUri(uri: Uri) {
        if (_isUploading.value) return
        viewModelScope.launch {
            _isUploading.value = true
            _uploadProgress.value = 0
            val cfg = prefs.getConfigSnapshot()
            val result = MintLinkClient.sendFile(
                config = cfg,
                contentResolver = appContext.contentResolver,
                uri = uri,
                onProgress = { pct -> _uploadProgress.value = pct }
            )
            _isUploading.value = false
            result.onSuccess { (fileName, fileSize) ->
                prefs.appendHistory(
                    TransferRecord(
                        id = UUID.randomUUID().toString(),
                        type = TransferType.FILE,
                        direction = TransferDirection.SENT,
                        title = fileName,
                        preview = formatFileSize(fileSize),
                        sizeBytes = fileSize,
                        success = true
                    )
                )
                emitToast("${appContext.getString(R.string.transfer_dir_sent)}: $fileName")
            }.onFailure { err ->
                emitToast(err.message ?: appContext.getString(R.string.status_error))
            }
        }
    }

    fun pullClipboardFromLaptop() {
        viewModelScope.launch {
            val cfg = prefs.getConfigSnapshot()
            val result = MintLinkClient.fetchClipboard(cfg)
            result.onSuccess { text ->
                if (text.isBlank()) {
                    emitToast(appContext.getString(R.string.control_clipboard_empty))
                } else {
                    MintLinkRealtimeHub.markAppliedFromRemote(text)
                    copyToPhoneClipboard(text, showToast = false)
                    prefs.appendHistory(
                        TransferRecord(
                            id = UUID.randomUUID().toString(),
                            type = TransferType.CLIPBOARD,
                            direction = TransferDirection.RECEIVED,
                            title = "Clipboard",
                            preview = text.take(160),
                            sizeBytes = text.toByteArray().size.toLong()
                        )
                    )
                    emitToast(appContext.getString(R.string.transfer_copied))
                }
            }.onFailure { err ->
                emitToast(err.message ?: appContext.getString(R.string.status_error))
            }
        }
    }

    fun pushPhoneClipboardToLaptop() {
        val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val text = runCatching {
            val clip = cm?.primaryClip
            if (clip != null && clip.itemCount > 0) {
                clip.getItemAt(0).coerceToText(appContext)?.toString().orEmpty()
            } else {
                ""
            }
        }.getOrDefault("")

        if (text.isBlank()) {
            emitToast(appContext.getString(R.string.control_clipboard_empty))
            return
        }

        viewModelScope.launch {
            val cfg = prefs.getConfigSnapshot()
            val result = MintLinkClient.pushClipboard(cfg, text)
            result.onSuccess {
                MintLinkRealtimeHub.updateLatestClipboard(text)
                prefs.appendHistory(
                    TransferRecord(
                        id = UUID.randomUUID().toString(),
                        type = TransferType.CLIPBOARD,
                        direction = TransferDirection.SENT,
                        title = "Clipboard",
                        preview = text.take(160),
                        sizeBytes = text.toByteArray().size.toLong()
                    )
                )
                emitToast(appContext.getString(R.string.status_done))
            }.onFailure { err ->
                emitToast(err.message ?: appContext.getString(R.string.status_error))
            }
        }
    }

    fun triggerQuickAction(actionKey: String) {
        viewModelScope.launch {
            val cfg = prefs.getConfigSnapshot()
            val result = MintLinkClient.triggerQuickAction(cfg, actionKey)
            result.onSuccess { msg ->
                emitToast(msg.ifBlank { appContext.getString(R.string.status_done) })
            }.onFailure { err ->
                emitToast(err.message ?: appContext.getString(R.string.status_error))
            }
        }
    }

    fun runShellCommand(rawCommand: String) {
        val cmd = rawCommand.trim()
        if (cmd.isEmpty() || _isRunningCommand.value) return
        viewModelScope.launch {
            _isRunningCommand.value = true
            val cfg = prefs.getConfigSnapshot()
            val result = MintLinkClient.runCommand(cfg, cmd)
            _isRunningCommand.value = false
            result.onSuccess { cmdResult ->
                _lastCommandResult.value = cmdResult
                prefs.appendHistory(
                    TransferRecord(
                        id = UUID.randomUUID().toString(),
                        type = TransferType.COMMAND,
                        direction = TransferDirection.SENT,
                        title = cmd.take(48),
                        preview = cmdResult.stdout.ifBlank { cmdResult.stderr }.take(140),
                        success = cmdResult.exitCode == 0
                    )
                )
            }.onFailure { err ->
                _lastCommandResult.value = CommandResult(
                    command = cmd,
                    stdout = "",
                    stderr = err.message ?: appContext.getString(R.string.status_error),
                    exitCode = -1
                )
            }
        }
    }

    fun copyToPhoneClipboard(text: String, showToast: Boolean = true) {
        runCatching {
            val cm = appContext.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
            cm?.setPrimaryClip(ClipData.newPlainText("MintLink", text))
            if (showToast) emitToast(appContext.getString(R.string.transfer_copied))
        }
    }

    fun openReceivedFile(filePath: String) {
        val file = File(filePath)
        if (!file.exists()) {
            emitToast(appContext.getString(R.string.status_error))
            return
        }
        runCatching {
            val uri = FileProvider.getUriForFile(
                appContext,
                "${appContext.packageName}.fileprovider",
                file
            )
            val ext = file.extension.lowercase()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, mime)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            appContext.startActivity(intent)
        }.onFailure {
            emitToast(appContext.getString(R.string.status_error))
        }
    }

    // Settings mutations
    fun setAutoReconnect(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoReconnect(enabled) }
    }

    fun setBackgroundSync(enabled: Boolean) {
        viewModelScope.launch {
            prefs.setBackgroundSync(enabled)
            if (!enabled) {
                MintLinkForegroundService.stop(appContext)
            } else if (config.value.isConfigured) {
                MintLinkForegroundService.start(appContext)
            }
        }
    }

    fun setClipboardAutoPush(enabled: Boolean) {
        viewModelScope.launch { prefs.setClipboardAutoPush(enabled) }
    }

    fun setClipboardAutoPull(enabled: Boolean) {
        viewModelScope.launch { prefs.setClipboardAutoPull(enabled) }
    }

    fun setTimeoutSeconds(seconds: Int) {
        viewModelScope.launch { prefs.setTimeoutSeconds(seconds) }
    }

    fun setLanguage(langCode: String) {
        viewModelScope.launch {
            prefs.setLanguageCode(langCode)
            LocaleManager.applyLanguage(langCode)
        }
    }

    fun clearHistory() {
        viewModelScope.launch { prefs.clearHistory() }
    }

    // Manual App Update actions (Peraturan #8)
    fun checkForAppUpdate() {
        viewModelScope.launch {
            AppUpdateManager.resetErrorState()
            AppUpdateManager.checkForUpdate()
        }
    }

    fun downloadAndInstallUpdate(release: RemoteReleaseInfo) {
        UpdateDownloadService.startDownload(appContext, release)
    }

    fun cancelUpdateDownload() {
        UpdateDownloadService.cancelDownload(appContext)
    }

    fun installDownloadedApk(apkPath: String, versionName: String) {
        AppUpdateManager.installApkSafely(appContext, File(apkPath), versionName)
    }

    fun reopenStuckInstaller(apkPath: String? = null, versionName: String = "") {
        val opened = AppUpdateManager.reopenInstallerFromStuckState(
            context = appContext,
            apkPath = apkPath ?: AppUpdateManager.lastPendingApkPath,
            versionName = versionName.ifBlank { AppUpdateManager.lastPendingVersionName.orEmpty() }
        )
        if (!opened) {
            emitToast(appContext.getString(R.string.status_error))
        }
    }

    private fun emitToast(msg: String) {
        _snackbarMessages.tryEmit(msg)
    }

    companion object {
        fun formatFileSize(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = bytes / 1024.0
            if (kb < 1024.0) return String.format("%.1f KB", kb)
            val mb = kb / 1024.0
            if (mb < 1024.0) return String.format("%.2f MB", mb)
            return String.format("%.2f GB", mb / 1024.0)
        }
    }
}
