package com.muzrc.mintlink.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val Context.mintLinkDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "mintlink_prefs"
)

class MintLinkPreferences(private val context: Context) {

    private object Keys {
        val HOST = stringPreferencesKey("host")
        val PORT = intPreferencesKey("port")
        val TOKEN = stringPreferencesKey("token")
        val LAST_HOSTNAME = stringPreferencesKey("last_hostname")
        val AUTO_RECONNECT = booleanPreferencesKey("auto_reconnect")
        val BACKGROUND_SYNC = booleanPreferencesKey("background_sync")
        val CLIPBOARD_AUTO_PUSH = booleanPreferencesKey("clipboard_auto_push")
        val CLIPBOARD_AUTO_PULL = booleanPreferencesKey("clipboard_auto_pull")
        val TIMEOUT_SECONDS = intPreferencesKey("timeout_seconds")
        val LANGUAGE_CODE = stringPreferencesKey("language_code")
        val SHIZUKU_ENABLED = booleanPreferencesKey("shizuku_enabled")
        val SHIZUKU_AUTO_START = booleanPreferencesKey("shizuku_auto_start")
        val SHIZUKU_SILENT_UPDATE = booleanPreferencesKey("shizuku_silent_update")
        val SHIZUKU_AUTH = stringPreferencesKey("shizuku_auth")
        val TRANSFER_HISTORY = stringPreferencesKey("transfer_history_json")
    }

    val configFlow: Flow<MintLinkConfig> = context.mintLinkDataStore.data.map { prefs ->
        MintLinkConfig(
            host = prefs[Keys.HOST] ?: "",
            port = prefs[Keys.PORT] ?: 8765,
            token = prefs[Keys.TOKEN] ?: "",
            lastHostName = prefs[Keys.LAST_HOSTNAME] ?: "",
            autoReconnect = prefs[Keys.AUTO_RECONNECT] ?: true,
            backgroundSync = prefs[Keys.BACKGROUND_SYNC] ?: true,
            clipboardAutoPush = prefs[Keys.CLIPBOARD_AUTO_PUSH] ?: true,
            clipboardAutoPull = prefs[Keys.CLIPBOARD_AUTO_PULL] ?: true,
            timeoutSeconds = (prefs[Keys.TIMEOUT_SECONDS] ?: 10).coerceIn(3, 60),
            languageCode = prefs[Keys.LANGUAGE_CODE] ?: "system",
            shizukuEnabled = prefs[Keys.SHIZUKU_ENABLED] ?: true,
            shizukuAutoStart = prefs[Keys.SHIZUKU_AUTO_START] ?: true,
            shizukuSilentUpdate = prefs[Keys.SHIZUKU_SILENT_UPDATE] ?: true,
            shizukuAuth = prefs[Keys.SHIZUKU_AUTH] ?: ""
        )
    }

    val historyFlow: Flow<List<TransferRecord>> = context.mintLinkDataStore.data.map { prefs ->
        parseHistory(prefs[Keys.TRANSFER_HISTORY])
    }

    suspend fun getConfigSnapshot(): MintLinkConfig = configFlow.first()

    suspend fun saveConnection(host: String, port: Int, token: String, hostName: String = "") {
        context.mintLinkDataStore.edit { prefs ->
            prefs[Keys.HOST] = host.trim()
            prefs[Keys.PORT] = port.coerceIn(1, 65535)
            prefs[Keys.TOKEN] = token.trim()
            if (hostName.isNotBlank()) {
                prefs[Keys.LAST_HOSTNAME] = hostName.trim()
            }
        }
    }

    suspend fun updateLastHostName(hostName: String) {
        if (hostName.isBlank()) return
        context.mintLinkDataStore.edit { prefs ->
            prefs[Keys.LAST_HOSTNAME] = hostName.trim()
        }
    }

    suspend fun setAutoReconnect(enabled: Boolean) {
        context.mintLinkDataStore.edit { it[Keys.AUTO_RECONNECT] = enabled }
    }

    suspend fun setBackgroundSync(enabled: Boolean) {
        context.mintLinkDataStore.edit { it[Keys.BACKGROUND_SYNC] = enabled }
    }

    suspend fun setClipboardAutoPush(enabled: Boolean) {
        context.mintLinkDataStore.edit { it[Keys.CLIPBOARD_AUTO_PUSH] = enabled }
    }

    suspend fun setClipboardAutoPull(enabled: Boolean) {
        context.mintLinkDataStore.edit { it[Keys.CLIPBOARD_AUTO_PULL] = enabled }
    }

    suspend fun setTimeoutSeconds(seconds: Int) {
        context.mintLinkDataStore.edit { it[Keys.TIMEOUT_SECONDS] = seconds.coerceIn(3, 60) }
    }

    suspend fun setLanguageCode(code: String) {
        context.mintLinkDataStore.edit { it[Keys.LANGUAGE_CODE] = code }
    }

    suspend fun setShizukuEnabled(enabled: Boolean) {
        context.mintLinkDataStore.edit { it[Keys.SHIZUKU_ENABLED] = enabled }
    }

    suspend fun setShizukuAutoStart(enabled: Boolean) {
        context.mintLinkDataStore.edit { it[Keys.SHIZUKU_AUTO_START] = enabled }
    }

    suspend fun setShizukuSilentUpdate(enabled: Boolean) {
        context.mintLinkDataStore.edit { it[Keys.SHIZUKU_SILENT_UPDATE] = enabled }
    }

    suspend fun setShizukuAuth(auth: String) {
        context.mintLinkDataStore.edit { it[Keys.SHIZUKU_AUTH] = auth.trim() }
    }

    suspend fun appendHistory(record: TransferRecord) {
        val withDate = if (record.dateKey.isBlank()) {
            record.copy(dateKey = formatDateKey(record.timestampMs))
        } else {
            record
        }
        context.mintLinkDataStore.edit { prefs ->
            val current = parseHistory(prefs[Keys.TRANSFER_HISTORY]).toMutableList()
            current.add(0, withDate)
            val trimmed = current.take(MAX_HISTORY_ITEMS)
            prefs[Keys.TRANSFER_HISTORY] = serializeHistory(trimmed)
        }
    }

    suspend fun clearHistory() {
        context.mintLinkDataStore.edit { it.remove(Keys.TRANSFER_HISTORY) }
    }

    private fun parseHistory(raw: String?): List<TransferRecord> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val type = runCatching {
                        TransferType.valueOf(obj.optString("type", TransferType.TEXT.name))
                    }.getOrDefault(TransferType.TEXT)
                    val direction = runCatching {
                        TransferDirection.valueOf(obj.optString("direction", TransferDirection.SENT.name))
                    }.getOrDefault(TransferDirection.SENT)
                    val ts = obj.optLong("timestampMs", System.currentTimeMillis())
                    add(
                        TransferRecord(
                            id = obj.optString("id", ts.toString()),
                            type = type,
                            direction = direction,
                            title = obj.optString("title", ""),
                            preview = obj.optString("preview", ""),
                            filePath = obj.optString("filePath", "").ifBlank { null },
                            sizeBytes = obj.optLong("sizeBytes", 0L),
                            timestampMs = ts,
                            dateKey = obj.optString("dateKey", formatDateKey(ts)),
                            success = obj.optBoolean("success", true)
                        )
                    )
                }
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun serializeHistory(records: List<TransferRecord>): String {
        val arr = JSONArray()
        records.forEach { rec ->
            val obj = JSONObject()
            obj.put("id", rec.id)
            obj.put("type", rec.type.name)
            obj.put("direction", rec.direction.name)
            obj.put("title", rec.title)
            obj.put("preview", rec.preview)
            obj.put("filePath", rec.filePath ?: "")
            obj.put("sizeBytes", rec.sizeBytes)
            obj.put("timestampMs", rec.timestampMs)
            obj.put("dateKey", rec.dateKey)
            obj.put("success", rec.success)
            arr.put(obj)
        }
        return arr.toString()
    }

    companion object {
        private const val MAX_HISTORY_ITEMS = 100

        fun todayDateKey(): String = formatDateKey(System.currentTimeMillis())

        fun formatDateKey(timestampMs: Long): String {
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            return sdf.format(Date(timestampMs))
        }
    }
}
