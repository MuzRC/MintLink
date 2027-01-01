package com.muzrc.mintlink.network

import com.muzrc.mintlink.data.ConnectionState
import com.muzrc.mintlink.data.ServerInfo
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow

sealed class RealtimeEvent {
    data class ClipboardReceived(val text: String, val appliedToSystem: Boolean) : RealtimeEvent()
    data class TextReceived(val text: String) : RealtimeEvent()
    data class FileReceived(val fileName: String, val localPath: String, val sizeBytes: Long) : RealtimeEvent()
    data class ToastMessage(val message: String, val isError: Boolean = false) : RealtimeEvent()
}

object MintLinkRealtimeHub {

    private val _connectionState = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connectionState: StateFlow<ConnectionState> = _connectionState.asStateFlow()

    private val _serverInfo = MutableStateFlow<ServerInfo?>(null)
    val serverInfo: StateFlow<ServerInfo?> = _serverInfo.asStateFlow()

    private val _latestClipboard = MutableStateFlow("")
    val latestClipboard: StateFlow<String> = _latestClipboard.asStateFlow()

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private val _events = MutableSharedFlow<RealtimeEvent>(extraBufferCapacity = 24)
    val events: SharedFlow<RealtimeEvent> = _events.asSharedFlow()

    @Volatile
    private var lastAppliedClipboard: String = ""

    @Volatile
    private var lastAppliedTimestampMs: Long = 0L

    fun setConnectionState(state: ConnectionState, errorMessage: String? = null) {
        _connectionState.value = state
        _lastError.value = errorMessage
    }

    fun updateServerInfo(info: ServerInfo?) {
        _serverInfo.value = info
    }

    fun updateLatestClipboard(text: String) {
        _latestClipboard.value = text
    }

    fun markAppliedFromRemote(text: String) {
        lastAppliedClipboard = text
        lastAppliedTimestampMs = System.currentTimeMillis()
        _latestClipboard.value = text
    }

    fun shouldIgnoreLocalClipboardEcho(text: String): Boolean {
        val elapsed = System.currentTimeMillis() - lastAppliedTimestampMs
        return text == lastAppliedClipboard && elapsed < 2500L
    }

    fun emitEvent(event: RealtimeEvent) {
        _events.tryEmit(event)
    }
}
