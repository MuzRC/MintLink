package com.muzrc.mintlink.data

enum class ConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    ERROR
}

enum class ShizukuStatus {
    NOT_INSTALLED,
    STOPPED,
    STARTING,
    PERMISSION_REQUIRED,
    READY
}

enum class TransferType {
    FILE,
    TEXT,
    CLIPBOARD,
    COMMAND
}

enum class TransferDirection {
    SENT,
    RECEIVED
}

data class MintLinkConfig(
    val host: String = "",
    val port: Int = 8765,
    val token: String = "",
    val lastHostName: String = "",
    val autoReconnect: Boolean = true,
    val backgroundSync: Boolean = true,
    val clipboardAutoPush: Boolean = true,
    val clipboardAutoPull: Boolean = true,
    val timeoutSeconds: Int = 10,
    val languageCode: String = "system",
    val shizukuEnabled: Boolean = true,
    val shizukuAutoStart: Boolean = true,
    val shizukuSilentUpdate: Boolean = true,
    val shizukuAuth: String = ""
) {
    val isConfigured: Boolean
        get() = host.isNotBlank() && port in 1..65535 && token.isNotBlank()

    fun baseHttpUrl(): String = "http://${host.trim()}:$port"

    fun baseWsUrl(): String = "ws://${host.trim()}:$port/ws?token=${token.trim()}"
}

data class ServerInfo(
    val hostname: String = "Linux Mint",
    val osName: String = "Linux Mint",
    val cpuTemp: String = "-",
    val uptime: String = "-",
    val latencyMs: Long = 0L,
    val version: String = "1.0"
)

data class TransferRecord(
    val id: String,
    val type: TransferType,
    val direction: TransferDirection,
    val title: String,
    val preview: String,
    val filePath: String? = null,
    val sizeBytes: Long = 0L,
    val timestampMs: Long = System.currentTimeMillis(),
    val dateKey: String = "",
    val success: Boolean = true
)

data class CommandResult(
    val command: String,
    val stdout: String,
    val stderr: String,
    val exitCode: Int,
    val timestampMs: Long = System.currentTimeMillis()
)

data class QrPairingPayload(
    val host: String,
    val port: Int,
    val token: String,
    val hostname: String = ""
)

data class RemoteReleaseInfo(
    val versionCode: Int,
    val versionName: String,
    val fileName: String,
    val apkUrl: String,
    val size: Long,
    val sha256: String,
    val releaseNotes: String,
    val updatedAt: String
)

sealed class UpdateCheckUiState {
    data object Idle : UpdateCheckUiState()
    data object Checking : UpdateCheckUiState()
    data class UpToDate(val currentVersion: String) : UpdateCheckUiState()
    data class Available(val release: RemoteReleaseInfo) : UpdateCheckUiState()
    data class Error(val message: String) : UpdateCheckUiState()
}

sealed class UpdateDownloadState {
    data object Idle : UpdateDownloadState()
    data class Downloading(
        val versionName: String,
        val progressPercent: Int,
        val downloadedBytes: Long,
        val totalBytes: Long
    ) : UpdateDownloadState()
    data class Verifying(val versionName: String) : UpdateDownloadState()
    data class Installing(val versionName: String, val apkPath: String) : UpdateDownloadState()
    data class WaitingUserAction(val versionName: String, val apkPath: String) : UpdateDownloadState()
    data class ReadyToInstall(val versionName: String, val apkPath: String) : UpdateDownloadState()
    data class Success(val versionName: String) : UpdateDownloadState()
    data class Error(val message: String, val apkPath: String? = null) : UpdateDownloadState()
}
