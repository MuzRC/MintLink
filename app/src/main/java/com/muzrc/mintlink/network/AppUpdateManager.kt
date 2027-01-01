package com.muzrc.mintlink.network

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.muzrc.mintlink.BuildConfig
import com.muzrc.mintlink.data.MintLinkPreferences
import com.muzrc.mintlink.data.RemoteReleaseInfo
import com.muzrc.mintlink.data.ShizukuStatus
import com.muzrc.mintlink.data.UpdateCheckUiState
import com.muzrc.mintlink.data.UpdateDownloadState
import com.muzrc.mintlink.service.InstallResultReceiver
import com.muzrc.mintlink.service.MintLinkForegroundService
import com.muzrc.mintlink.shizuku.ShizukuBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

object AppUpdateManager {

    private const val VERSION_JSON_URL =
        "https://raw.githubusercontent.com/MuzRC/MintLink/main/version.json"
    private const val GITHUB_RELEASES_API =
        "https://api.github.com/repos/MuzRC/MintLink/releases/latest"

    private val updateScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _checkState = MutableStateFlow<UpdateCheckUiState>(UpdateCheckUiState.Idle)
    val checkState: StateFlow<UpdateCheckUiState> = _checkState.asStateFlow()

    private val _downloadState = MutableStateFlow<UpdateDownloadState>(UpdateDownloadState.Idle)
    val downloadState: StateFlow<UpdateDownloadState> = _downloadState.asStateFlow()

    @Volatile
    var lastPendingApkPath: String? = null
        private set

    @Volatile
    var lastPendingVersionName: String? = null
        private set

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun updateDownloadState(state: UpdateDownloadState) {
        _downloadState.value = state
    }

    fun resetErrorState() {
        if (_checkState.value is UpdateCheckUiState.Error) {
            _checkState.value = UpdateCheckUiState.Idle
        }
        if (_downloadState.value is UpdateDownloadState.Error) {
            _downloadState.value = UpdateDownloadState.Idle
        }
    }

    fun canRequestPackageInstalls(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            context.packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    fun buildUnknownSourcesSettingsIntent(context: Context): Intent {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        } else {
            Intent(Settings.ACTION_SECURITY_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    suspend fun checkForUpdate(): RemoteReleaseInfo? = withContext(Dispatchers.IO) {
        _checkState.value = UpdateCheckUiState.Checking
        val release = fetchVersionJson().getOrElse {
            fetchGithubReleaseApi().getOrElse { err ->
                _checkState.value = UpdateCheckUiState.Error(err.message ?: "Network error")
                return@withContext null
            }
        }

        val currentCode = BuildConfig.VERSION_CODE
        val currentName = BuildConfig.VERSION_NAME
        val isNewer = release.versionCode > currentCode ||
            (release.versionCode == currentCode && compareVersionNames(release.versionName, currentName) > 0)

        if (isNewer && release.apkUrl.isNotBlank()) {
            _checkState.value = UpdateCheckUiState.Available(release)
            release
        } else {
            _checkState.value = UpdateCheckUiState.UpToDate(currentName)
            null
        }
    }

    private fun fetchVersionJson(): Result<RemoteReleaseInfo> = runCatching {
        val urlWithBust = "$VERSION_JSON_URL?t=${System.currentTimeMillis()}"
        val req = Request.Builder()
            .url(urlWithBust)
            .header("Cache-Control", "no-cache")
            .header("User-Agent", "MintLink-Android/${BuildConfig.VERSION_NAME}")
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful || body.isBlank()) {
                throw IOException("HTTP ${resp.code}")
            }
            val json = JSONObject(body)
            val versionName = json.optString("versionName")
                .ifBlank { json.optString("latestVersion", "1.0.0") }
                .removePrefix("v")
            val apkUrl = json.optString("apkUrl").ifBlank { json.optString("downloadUrl", "") }
            RemoteReleaseInfo(
                versionCode = json.optInt("versionCode", 0),
                versionName = versionName,
                fileName = json.optString("fileName", "MintLink-v$versionName-signed.apk"),
                apkUrl = apkUrl,
                size = json.optLong("size", -1L),
                sha256 = json.optString("sha256", "").trim(),
                releaseNotes = json.optString("releaseNotes", "").trim(),
                updatedAt = json.optString("updatedAt", "").trim()
            )
        }
    }

    private fun fetchGithubReleaseApi(): Result<RemoteReleaseInfo> = runCatching {
        val req = Request.Builder()
            .url(GITHUB_RELEASES_API)
            .header("Accept", "application/vnd.github+json")
            .header("User-Agent", "MintLink-Android/${BuildConfig.VERSION_NAME}")
            .build()

        httpClient.newCall(req).execute().use { resp ->
            val body = resp.body?.string().orEmpty()
            if (!resp.isSuccessful || body.isBlank()) {
                throw IOException("GitHub API HTTP ${resp.code}")
            }
            val json = JSONObject(body)
            val tag = json.optString("tag_name", "1.0.0").removePrefix("v")
            val assets = json.optJSONArray("assets")
            var apkUrl = ""
            var fileName = "MintLink-v$tag-signed.apk"
            var size = -1L
            if (assets != null) {
                for (i in 0 until assets.length()) {
                    val asset = assets.optJSONObject(i) ?: continue
                    val name = asset.optString("name", "")
                    if (name.endsWith(".apk", ignoreCase = true)) {
                        fileName = name
                        apkUrl = asset.optString("browser_download_url", "")
                        size = asset.optLong("size", -1L)
                        break
                    }
                }
            }
            RemoteReleaseInfo(
                versionCode = parseVersionCodeFallback(tag),
                versionName = tag,
                fileName = fileName,
                apkUrl = apkUrl,
                size = size,
                sha256 = "",
                releaseNotes = json.optString("body", "").trim(),
                updatedAt = json.optString("published_at", "").take(10)
            )
        }
    }

    fun sha256Hex(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        FileInputStream(file).use { input ->
            val buffer = ByteArray(64 * 1024)
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                digest.update(buffer, 0, read)
            }
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    /**
     * Memasang APK secara selamat:
     * 1. Jika Shizuku aktif (atau boleh auto-mula) & kemas kini senyap dihidupkan -> cuba silent install via Shizuku UserService.
     * 2. Jika Shizuku tidak tersedia atau gagal -> jatuh balik serta-merta ke PackageInstaller.Session + FileProvider fallback (elak install freeze).
     */
    fun installApkSafely(context: Context, apkFile: File, versionName: String) {
        if (!apkFile.exists() || apkFile.length() <= 0L) {
            _downloadState.value = UpdateDownloadState.Error("Fail APK tidak ditemui")
            return
        }

        val appCtx = context.applicationContext
        lastPendingApkPath = apkFile.absolutePath
        lastPendingVersionName = versionName

        // Hentikan servis latar belakang sambungan sebelum pemasangan untuk elak install freeze
        MintLinkForegroundService.pauseForUpdate(appCtx)
        _downloadState.value = UpdateDownloadState.Installing(versionName, apkFile.absolutePath)

        updateScope.launch {
            val cfg = runCatching { MintLinkPreferences(appCtx).getConfigSnapshot() }.getOrNull()
            val wantSilent = cfg != null && cfg.shizukuEnabled && cfg.shizukuSilentUpdate &&
                ShizukuBridge.isShizukuInstalled(appCtx)

            if (wantSilent && cfg != null) {
                val status = ShizukuBridge.ensureRunningIfEnabled(appCtx, cfg, forceManual = false)
                if (status == ShizukuStatus.READY) {
                    val silentResult = ShizukuBridge.installApkSilently(appCtx, apkFile)
                    if (silentResult.isSuccess) {
                        _downloadState.value = UpdateDownloadState.Success(versionName)
                        return@launch
                    }
                }
            }

            // Sandaran rasmi: PackageInstaller.Session -> FileProvider fallback
            installViaPackageInstallerSession(appCtx, apkFile, versionName)
        }
    }

    private fun installViaPackageInstallerSession(
        context: Context,
        apkFile: File,
        versionName: String
    ) {
        if (!canRequestPackageInstalls(context)) {
            _downloadState.value = UpdateDownloadState.ReadyToInstall(versionName, apkFile.absolutePath)
            runCatching { context.startActivity(buildUnknownSourcesSettingsIntent(context)) }
            return
        }

        _downloadState.value = UpdateDownloadState.Installing(versionName, apkFile.absolutePath)

        val sessionInstalled = runCatching {
            val packageInstaller = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setAppPackageName(context.packageName)
                setSize(apkFile.length())
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
                }
            }
            val sessionId = packageInstaller.createSession(params)
            val session = packageInstaller.openSession(sessionId)
            session.use { activeSession ->
                activeSession.openWrite("mintlink_update.apk", 0L, apkFile.length()).use { out ->
                    FileInputStream(apkFile).use { input ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                        }
                    }
                    activeSession.fsync(out)
                }

                val callbackIntent = Intent(context, InstallResultReceiver::class.java).apply {
                    action = InstallResultReceiver.ACTION_INSTALL_RESULT
                    putExtra(InstallResultReceiver.EXTRA_APK_PATH, apkFile.absolutePath)
                    putExtra(InstallResultReceiver.EXTRA_VERSION_NAME, versionName)
                }
                val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                } else {
                    PendingIntent.FLAG_UPDATE_CURRENT
                }
                val statusIntent = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    callbackIntent,
                    piFlags
                )
                activeSession.commit(statusIntent.intentSender)
            }
            true
        }.getOrElse { false }

        if (!sessionInstalled) {
            reopenInstallerFromStuckState(context, apkFile.absolutePath, versionName)
        }
    }

    /**
     * Fallback selamat via FileProvider sekiranya dialog PackageInstaller tersembunyi/tersekat.
     */
    fun reopenInstallerFromStuckState(
        context: Context,
        apkPath: String? = lastPendingApkPath,
        versionName: String = lastPendingVersionName.orEmpty()
    ): Boolean {
        val path = apkPath ?: return false
        val apkFile = File(path)
        if (!apkFile.exists()) return false

        MintLinkForegroundService.pauseForUpdate(context)

        return runCatching {
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                apkFile
            )
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(contentUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP)
            }
            context.startActivity(installIntent)
            _downloadState.value = UpdateDownloadState.WaitingUserAction(versionName, path)
            true
        }.getOrElse { err ->
            _downloadState.value = UpdateDownloadState.Error(
                err.message ?: "Gagal membuka pemasang APK",
                path
            )
            false
        }
    }

    private fun parseVersionCodeFallback(verName: String): Int {
        val parts = verName.split(".").mapNotNull { it.toIntOrNull() }
        return when (parts.size) {
            3 -> parts[0] * 100 + parts[1] * 10 + parts[2]
            2 -> parts[0] * 100 + parts[1]
            1 -> parts[0]
            else -> 0
        }
    }

    private fun compareVersionNames(a: String, b: String): Int {
        val pa = a.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val pb = b.removePrefix("v").split(".").map { it.toIntOrNull() ?: 0 }
        val maxLen = maxOf(pa.size, pb.size)
        for (i in 0 until maxLen) {
            val va = pa.getOrElse(i) { 0 }
            val vb = pb.getOrElse(i) { 0 }
            if (va != vb) return va.compareTo(vb)
        }
        return 0
    }
}
