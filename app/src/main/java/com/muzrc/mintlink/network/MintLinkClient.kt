package com.muzrc.mintlink.network

import android.content.ContentResolver
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import com.muzrc.mintlink.data.CommandResult
import com.muzrc.mintlink.data.MintLinkConfig
import com.muzrc.mintlink.data.QrPairingPayload
import com.muzrc.mintlink.data.ServerInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.BufferedSink
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

object MintLinkClient {

    private const val HEADER_TOKEN = "X-MintLink-Token"
    private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    private val OCTET_STREAM = "application/octet-stream".toMediaType()

    // Kongsi satu pool sambungan & thread untuk elak kebocoran sumber dan jimat bateri
    private val sharedBaseClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .retryOnConnectionFailure(true)
            .build()
    }

    private fun buildHttpClient(timeoutSec: Int, longTransfer: Boolean = false): OkHttpClient {
        val connectSec = timeoutSec.coerceIn(3, 60).toLong()
        val ioSec = if (longTransfer) 180L else connectSec
        return sharedBaseClient.newBuilder()
            .connectTimeout(connectSec, TimeUnit.SECONDS)
            .readTimeout(ioSec, TimeUnit.SECONDS)
            .writeTimeout(ioSec, TimeUnit.SECONDS)
            .build()
    }

    private fun buildWebSocketClient(timeoutSec: Int): OkHttpClient {
        val connectSec = timeoutSec.coerceIn(3, 60).toLong()
        // readTimeout = 0 wajib untuk WebSocket jangka panjang supaya tidak putus ketika melahu
        return sharedBaseClient.newBuilder()
            .connectTimeout(connectSec, TimeUnit.SECONDS)
            .readTimeout(0L, TimeUnit.MILLISECONDS)
            .writeTimeout(connectSec, TimeUnit.SECONDS)
            .pingInterval(25, TimeUnit.SECONDS)
            .build()
    }

    fun parseQrPayload(raw: String): QrPairingPayload? {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return null

        // Format 1: JSON {"host":"192.168.1.5","port":8765,"token":"...","hostname":"muz-mint"}
        if (trimmed.startsWith("{")) {
            return runCatching {
                val obj = JSONObject(trimmed)
                val host = obj.optString("host", "").trim()
                val port = obj.optInt("port", 8765)
                val token = obj.optString("token", "").trim()
                val hostname = obj.optString("hostname", "").trim()
                if (host.isNotBlank() && token.isNotBlank() && port in 1..65535) {
                    QrPairingPayload(host, port, token, hostname)
                } else {
                    null
                }
            }.getOrNull()
        }

        // Format 2: URI mintlink://pair?host=...&port=8765&token=...&name=...
        if (trimmed.startsWith("mintlink://", ignoreCase = true)) {
            return runCatching {
                val uri = Uri.parse(trimmed)
                val host = uri.getQueryParameter("host")?.trim().orEmpty()
                val port = uri.getQueryParameter("port")?.toIntOrNull() ?: 8765
                val token = uri.getQueryParameter("token")?.trim().orEmpty()
                val hostname = uri.getQueryParameter("name")?.trim()
                    ?: uri.getQueryParameter("hostname")?.trim().orEmpty()
                if (host.isNotBlank() && token.isNotBlank() && port in 1..65535) {
                    QrPairingPayload(host, port, token, hostname)
                } else {
                    null
                }
            }.getOrNull()
        }

        return null
    }

    suspend fun ping(config: MintLinkConfig): Result<ServerInfo> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "IP, port, dan token belum lengkap" }
            val start = SystemClock.elapsedRealtime()
            val req = Request.Builder()
                .url("${config.baseHttpUrl()}/api/ping")
                .header(HEADER_TOKEN, config.token)
                .get()
                .build()

            buildHttpClient(config.timeoutSeconds).newCall(req).execute().use { resp ->
                val latency = (SystemClock.elapsedRealtime() - start).coerceAtLeast(1L)
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code}: ${extractError(body)}")
                }
                val json = JSONObject(body)
                ServerInfo(
                    hostname = json.optString("hostname", "Linux Mint"),
                    osName = json.optString("os", "Linux Mint"),
                    cpuTemp = json.optString("cpu_temp", "-"),
                    uptime = json.optString("uptime", "-"),
                    latencyMs = latency,
                    version = json.optString("version", "1.0")
                )
            }
        }
    }

    suspend fun sendText(config: MintLinkConfig, text: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "Sambungan belum dikonfigurasi" }
            val payload = JSONObject().put("text", text).toString()
            val req = Request.Builder()
                .url("${config.baseHttpUrl()}/api/text")
                .header(HEADER_TOKEN, config.token)
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            buildHttpClient(config.timeoutSeconds).newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code}: ${extractError(body)}")
                }
                val json = runCatching { JSONObject(body) }.getOrNull()
                json?.optString("message", "OK") ?: "OK"
            }
        }
    }

    suspend fun sendFile(
        config: MintLinkConfig,
        contentResolver: ContentResolver,
        uri: Uri,
        onProgress: (Int) -> Unit = {}
    ): Result<Pair<String, Long>> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "Sambungan belum dikonfigurasi" }
            val (fileName, fileSize) = queryFileMeta(contentResolver, uri)
            val mimeStr = contentResolver.getType(uri)
            val mediaType = runCatching { mimeStr?.toMediaType() }.getOrNull() ?: OCTET_STREAM

            val streamingBody = ContentUriRequestBody(
                contentResolver = contentResolver,
                uri = uri,
                contentType = mediaType,
                totalSize = fileSize,
                onProgress = onProgress
            )

            val multipart = MultipartBody.Builder()
                .setType(MultipartBody.FORM)
                .addFormDataPart("file", fileName, streamingBody)
                .build()

            val req = Request.Builder()
                .url("${config.baseHttpUrl()}/api/upload")
                .header(HEADER_TOKEN, config.token)
                .post(multipart)
                .build()

            buildHttpClient(config.timeoutSeconds, longTransfer = true).newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code}: ${extractError(body)}")
                }
                onProgress(100)
                val json = runCatching { JSONObject(body) }.getOrNull()
                val savedSize = json?.optLong("size", fileSize) ?: fileSize
                fileName to savedSize
            }
        }
    }

    suspend fun fetchClipboard(config: MintLinkConfig): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "Sambungan belum dikonfigurasi" }
            val req = Request.Builder()
                .url("${config.baseHttpUrl()}/api/clipboard")
                .header(HEADER_TOKEN, config.token)
                .get()
                .build()

            buildHttpClient(config.timeoutSeconds).newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code}: ${extractError(body)}")
                }
                JSONObject(body).optString("text", "")
            }
        }
    }

    suspend fun pushClipboard(config: MintLinkConfig, text: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "Sambungan belum dikonfigurasi" }
            val payload = JSONObject().put("text", text).toString()
            val req = Request.Builder()
                .url("${config.baseHttpUrl()}/api/clipboard")
                .header(HEADER_TOKEN, config.token)
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            buildHttpClient(config.timeoutSeconds).newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code}: ${extractError(body)}")
                }
            }
        }
    }

    suspend fun triggerQuickAction(config: MintLinkConfig, action: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(config.isConfigured) { "Sambungan belum dikonfigurasi" }
                val payload = JSONObject().put("action", action).toString()
                val req = Request.Builder()
                    .url("${config.baseHttpUrl()}/api/action")
                    .header(HEADER_TOKEN, config.token)
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                buildHttpClient(config.timeoutSeconds).newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IOException("HTTP ${resp.code}: ${extractError(body)}")
                    }
                    val json = runCatching { JSONObject(body) }.getOrNull()
                    json?.optString("message", "OK") ?: "OK"
                }
            }
        }

    suspend fun runCommand(config: MintLinkConfig, command: String): Result<CommandResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(config.isConfigured) { "Sambungan belum dikonfigurasi" }
                val payload = JSONObject().put("command", command).toString()
                val req = Request.Builder()
                    .url("${config.baseHttpUrl()}/api/command")
                    .header(HEADER_TOKEN, config.token)
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()

                buildHttpClient(config.timeoutSeconds.coerceAtLeast(15)).newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw IOException("HTTP ${resp.code}: ${extractError(body)}")
                    }
                    val json = JSONObject(body)
                    CommandResult(
                        command = command,
                        stdout = json.optString("stdout", ""),
                        stderr = json.optString("stderr", ""),
                        exitCode = json.optInt("exit_code", 0)
                    )
                }
            }
        }

    suspend fun downloadSharedFile(
        config: MintLinkConfig,
        fileName: String,
        destFile: File
    ): Result<File> = withContext(Dispatchers.IO) {
        runCatching {
            require(config.isConfigured) { "Sambungan belum dikonfigurasi" }
            val encoded = URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
            val req = Request.Builder()
                .url("${config.baseHttpUrl()}/api/files/$encoded")
                .header(HEADER_TOKEN, config.token)
                .get()
                .build()

            buildHttpClient(config.timeoutSeconds, longTransfer = true).newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw IOException("HTTP ${resp.code}")
                }
                destFile.parentFile?.mkdirs()
                val bodyStream = resp.body?.byteStream() ?: throw IOException("Empty file body")
                bodyStream.use { input ->
                    FileOutputStream(destFile).use { output ->
                        val buffer = ByteArray(16 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                        }
                        output.flush()
                    }
                }
                destFile
            }
        }
    }

    fun openWebSocket(config: MintLinkConfig, listener: WebSocketListener): WebSocket {
        val client = buildWebSocketClient(config.timeoutSeconds)
        val req = Request.Builder()
            .url(config.baseWsUrl())
            .header(HEADER_TOKEN, config.token)
            .build()
        return client.newWebSocket(req, listener)
    }

    private fun queryFileMeta(contentResolver: ContentResolver, uri: Uri): Pair<String, Long> {
        var name = "mintlink_${System.currentTimeMillis()}.bin"
        var size = -1L
        contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (nameIdx >= 0) {
                    cursor.getString(nameIdx)?.takeIf { it.isNotBlank() }?.let { name = it }
                }
                if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) {
                    size = cursor.getLong(sizeIdx)
                }
            }
        }
        return name to size
    }

    private fun extractError(body: String): String {
        return runCatching {
            val obj = JSONObject(body)
            obj.optString("detail").ifBlank { obj.optString("error", body.take(120)) }
        }.getOrElse { body.take(120).ifBlank { "Request failed" } }
    }

    private class ContentUriRequestBody(
        private val contentResolver: ContentResolver,
        private val uri: Uri,
        private val contentType: MediaType,
        private val totalSize: Long,
        private val onProgress: (Int) -> Unit
    ) : RequestBody() {

        override fun contentType(): MediaType = contentType

        override fun contentLength(): Long = totalSize

        override fun writeTo(sink: BufferedSink) {
            val input = contentResolver.openInputStream(uri)
                ?: throw IOException("Tidak dapat membuka fail yang dipilih")
            input.use { stream ->
                val buffer = ByteArray(16 * 1024)
                var uploaded = 0L
                var lastPct = -1
                while (true) {
                    val read = stream.read(buffer)
                    if (read <= 0) break
                    sink.write(buffer, 0, read)
                    uploaded += read
                    if (totalSize > 0L) {
                        val pct = ((uploaded * 100L) / totalSize).toInt().coerceIn(0, 99)
                        if (pct != lastPct) {
                            lastPct = pct
                            onProgress(pct)
                        }
                    }
                }
                sink.flush()
            }
        }
    }
}
