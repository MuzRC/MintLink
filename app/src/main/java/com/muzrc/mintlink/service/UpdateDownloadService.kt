package com.muzrc.mintlink.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.muzrc.mintlink.R
import com.muzrc.mintlink.data.RemoteReleaseInfo
import com.muzrc.mintlink.data.UpdateDownloadState
import com.muzrc.mintlink.network.AppUpdateManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class UpdateDownloadService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var downloadJob: Job? = null
    private var wakeLock: PowerManager.WakeLock? = null

    private val downloadClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .retryOnConnectionFailure(true)
            .build()
    }

    override fun onCreate() {
        super.onCreate()
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_CANCEL_DOWNLOAD -> {
                downloadJob?.cancel()
                AppUpdateManager.updateDownloadState(UpdateDownloadState.Idle)
                releaseWakeLock()
                ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
                return START_NOT_STICKY
            }

            ACTION_START_DOWNLOAD -> {
                val apkUrl = intent.getStringExtra(EXTRA_APK_URL).orEmpty()
                val versionName = intent.getStringExtra(EXTRA_VERSION_NAME).orEmpty()
                val fileName = intent.getStringExtra(EXTRA_FILE_NAME)
                    .orEmpty()
                    .ifBlank { "MintLink-v$versionName-signed.apk" }
                val expectedSize = intent.getLongExtra(EXTRA_EXPECTED_SIZE, -1L)
                val expectedSha256 = intent.getStringExtra(EXTRA_EXPECTED_SHA256).orEmpty()

                if (apkUrl.isBlank()) {
                    AppUpdateManager.updateDownloadState(
                        UpdateDownloadState.Error(getString(R.string.update_download_failed))
                    )
                    stopSelf()
                    return START_NOT_STICKY
                }

                promoteToForeground(
                    buildProgressNotification(
                        title = getString(R.string.notif_update_downloading, versionName, 0),
                        progress = 0,
                        indeterminate = true
                    )
                )
                startDownloadTask(apkUrl, versionName, fileName, expectedSize, expectedSha256)
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        downloadJob?.cancel()
        releaseWakeLock()
        serviceScope.cancel()
        super.onDestroy()
    }

    private fun startDownloadTask(
        apkUrl: String,
        versionName: String,
        fileName: String,
        expectedSize: Long,
        expectedSha256: String
    ) {
        downloadJob?.cancel()
        downloadJob = serviceScope.launch {
            acquireWakeLock()
            val updateDir = File(cacheDir, "updates").apply { mkdirs() }
            val safeName = File(fileName).name
            val partFile = File(updateDir, "$safeName.part")
            val finalFile = File(updateDir, safeName)

            try {
                updateDir.listFiles()?.forEach { existing ->
                    if (existing.name != safeName && existing.name != "$safeName.part") {
                        existing.delete()
                    }
                }
                if (partFile.exists()) partFile.delete()

                AppUpdateManager.updateDownloadState(
                    UpdateDownloadState.Downloading(versionName, 0, 0L, expectedSize)
                )

                val req = Request.Builder()
                    .url(apkUrl)
                    .header("User-Agent", "MintLink-Updater")
                    .build()

                downloadClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IOException("HTTP ${resp.code}")
                    }
                    val body = resp.body ?: throw IOException("Empty APK stream")
                    val totalBytes = body.contentLength().takeIf { it > 0L } ?: expectedSize

                    body.byteStream().use { input ->
                        FileOutputStream(partFile).use { output ->
                            val buffer = ByteArray(32 * 1024)
                            var downloaded = 0L
                            var lastNotifyMs = 0L
                            var lastPct = -1

                            while (true) {
                                val read = input.read(buffer)
                                if (read <= 0) break
                                output.write(buffer, 0, read)
                                downloaded += read

                                val pct = if (totalBytes > 0L) {
                                    ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                } else {
                                    0
                                }
                                val now = SystemClock.elapsedRealtime()
                                if (pct != lastPct && (now - lastNotifyMs >= 250L || pct == 100)) {
                                    lastPct = pct
                                    lastNotifyMs = now
                                    AppUpdateManager.updateDownloadState(
                                        UpdateDownloadState.Downloading(
                                            versionName = versionName,
                                            progressPercent = pct,
                                            downloadedBytes = downloaded,
                                            totalBytes = totalBytes
                                        )
                                    )
                                    notifyProgress(
                                        title = getString(R.string.notif_update_downloading, versionName, pct),
                                        progress = pct,
                                        indeterminate = totalBytes <= 0L
                                    )
                                }
                            }
                            output.flush()
                        }
                    }
                }

                // Pengesahan saiz & SHA-256
                AppUpdateManager.updateDownloadState(UpdateDownloadState.Verifying(versionName))
                if (expectedSize > 0L && partFile.length() != expectedSize) {
                    partFile.delete()
                    throw IOException(getString(R.string.update_sha_mismatch))
                }
                if (expectedSha256.isNotBlank()) {
                    val actualSha = AppUpdateManager.sha256Hex(partFile)
                    if (!actualSha.equals(expectedSha256, ignoreCase = true)) {
                        partFile.delete()
                        throw IOException(getString(R.string.update_sha_mismatch))
                    }
                }

                if (finalFile.exists()) finalFile.delete()
                if (!partFile.renameTo(finalFile)) {
                    partFile.copyTo(finalFile, overwrite = true)
                    partFile.delete()
                }

                notifyReady(versionName)
                AppUpdateManager.installApkSafely(applicationContext, finalFile, versionName)
            } catch (ce: CancellationException) {
                if (partFile.exists()) partFile.delete()
                AppUpdateManager.updateDownloadState(UpdateDownloadState.Idle)
            } catch (e: Exception) {
                if (partFile.exists()) partFile.delete()
                AppUpdateManager.updateDownloadState(
                    UpdateDownloadState.Error(
                        e.message ?: getString(R.string.update_download_failed)
                    )
                )
            } finally {
                releaseWakeLock()
                ServiceCompat.stopForeground(
                    this@UpdateDownloadService,
                    ServiceCompat.STOP_FOREGROUND_DETACH
                )
                stopSelf()
            }
        }
    }

    private fun acquireWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) return
            val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
            wakeLock = pm.newWakeLock(
                PowerManager.PARTIAL_WAKE_LOCK,
                "MintLink:UpdateDownloadWakeLock"
            ).apply {
                setReferenceCounted(false)
                acquire(15 * 60 * 1000L)
            }
        }
    }

    private fun releaseWakeLock() {
        runCatching {
            if (wakeLock?.isHeld == true) {
                wakeLock?.release()
            }
            wakeLock = null
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java) ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.notif_channel_update),
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
    }

    private fun buildProgressNotification(
        title: String,
        progress: Int,
        indeterminate: Boolean
    ): Notification {
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val cancelIntent = Intent(this, UpdateDownloadService::class.java).apply {
            action = ACTION_CANCEL_DOWNLOAD
        }
        val cancelPending = PendingIntent.getService(this, 201, cancelIntent, pendingFlags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(title)
            .setContentText(getString(R.string.update_screen_off_note))
            .setProgress(100, progress, indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, getString(R.string.action_cancel), cancelPending)
            .build()
    }

    private fun promoteToForeground(notification: Notification) {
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

    private fun notifyProgress(title: String, progress: Int, indeterminate: Boolean) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        manager.notify(NOTIFICATION_ID, buildProgressNotification(title, progress, indeterminate))
    }

    private fun notifyReady(versionName: String) {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val pendingFlags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        val contentIntent = launchIntent?.let {
            PendingIntent.getActivity(this, 202, it, pendingFlags)
        }
        val readyNotif = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_monochrome)
            .setContentTitle(getString(R.string.notif_update_ready, versionName))
            .setContentText(getString(R.string.update_installing))
            .setAutoCancel(true)
            .setContentIntent(contentIntent)
            .build()
        manager.notify(NOTIFICATION_ID, readyNotif)
    }

    companion object {
        private const val CHANNEL_ID = "mintlink_app_updates"
        private const val NOTIFICATION_ID = 4201

        const val ACTION_START_DOWNLOAD = "com.muzrc.mintlink.action.START_UPDATE_DOWNLOAD"
        const val ACTION_CANCEL_DOWNLOAD = "com.muzrc.mintlink.action.CANCEL_UPDATE_DOWNLOAD"
        const val EXTRA_APK_URL = "extra_apk_url"
        const val EXTRA_VERSION_NAME = "extra_version_name"
        const val EXTRA_FILE_NAME = "extra_file_name"
        const val EXTRA_EXPECTED_SIZE = "extra_expected_size"
        const val EXTRA_EXPECTED_SHA256 = "extra_expected_sha256"

        fun startDownload(context: Context, release: RemoteReleaseInfo) {
            val intent = Intent(context, UpdateDownloadService::class.java).apply {
                action = ACTION_START_DOWNLOAD
                putExtra(EXTRA_APK_URL, release.apkUrl)
                putExtra(EXTRA_VERSION_NAME, release.versionName)
                putExtra(EXTRA_FILE_NAME, release.fileName)
                putExtra(EXTRA_EXPECTED_SIZE, release.size)
                putExtra(EXTRA_EXPECTED_SHA256, release.sha256)
            }
            ContextCompat.startForegroundService(context, intent)
        }

        fun cancelDownload(context: Context) {
            val intent = Intent(context, UpdateDownloadService::class.java).apply {
                action = ACTION_CANCEL_DOWNLOAD
            }
            context.startService(intent)
        }
    }
}
