package com.muzrc.mintlink.shizuku

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Build
import android.os.IBinder
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import com.muzrc.mintlink.BuildConfig
import com.muzrc.mintlink.data.MintLinkConfig
import com.muzrc.mintlink.data.ShizukuStatus
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import rikka.shizuku.Shizuku
import java.io.File

object ShizukuBridge {

    const val SHIZUKU_PACKAGE = "moe.shizuku.privileged.api"
    const val ACTION_SHIZUKU_START = "moe.shizuku.privileged.api.START"
    const val ACTION_SHIZUKU_STOP = "moe.shizuku.privileged.api.STOP"
    const val EXTRA_AUTH = "auth"
    const val EXTRA_SOURCE = "source"
    const val SOURCE_MINTLINK = "MintLink"

    private const val REQUEST_CODE_SHIZUKU = 4199
    private const val AUTO_START_COOLDOWN_MS = 20_000L

    private val _status = MutableStateFlow(ShizukuStatus.STOPPED)
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private val _shizukuVersion = MutableStateFlow(0)
    val shizukuVersion: StateFlow<Int> = _shizukuVersion.asStateFlow()

    private val _lastLog = MutableStateFlow("")
    val lastLog: StateFlow<String> = _lastLog.asStateFlow()

    @Volatile
    private var initialized = false

    @Volatile
    private var appContextRef: Context? = null

    @Volatile
    private var lastAutoStartElapsedMs: Long = 0L

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        appContextRef?.let { refreshStatus(it) }
    }

    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        _shizukuVersion.value = 0
        appContextRef?.let { refreshStatus(it) } ?: run {
            _status.value = ShizukuStatus.STOPPED
        }
    }

    private val permissionResultListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE_SHIZUKU) {
                if (grantResult == PackageManager.PERMISSION_GRANTED) {
                    _lastLog.value = "Kebenaran Shizuku dibenarkan"
                } else {
                    _lastLog.value = "Kebenaran Shizuku ditolak"
                }
                appContextRef?.let { refreshStatus(it) }
            }
        }

    fun init(context: Context) {
        appContextRef = context.applicationContext
        if (!initialized) {
            synchronized(this) {
                if (!initialized) {
                    runCatching {
                        Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                        Shizuku.addBinderDeadListener(binderDeadListener)
                        Shizuku.addRequestPermissionResultListener(permissionResultListener)
                    }
                    initialized = true
                }
            }
        }
        refreshStatus(context.applicationContext)
    }

    fun isShizukuInstalled(context: Context): Boolean {
        return runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    SHIZUKU_PACKAGE,
                    PackageManager.PackageInfoFlags.of(0)
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(SHIZUKU_PACKAGE, 0)
            }
            true
        }.getOrDefault(false)
    }

    fun isBinderAlive(): Boolean = runCatching { Shizuku.pingBinder() }.getOrDefault(false)

    fun hasPermission(): Boolean {
        if (!isBinderAlive()) return false
        return runCatching {
            if (Shizuku.isPreV11()) {
                false
            } else {
                Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            }
        }.getOrDefault(false)
    }

    fun isReady(): Boolean = isBinderAlive() && hasPermission()

    fun refreshStatus(context: Context): ShizukuStatus {
        val next = when {
            !isShizukuInstalled(context) -> {
                _shizukuVersion.value = 0
                ShizukuStatus.NOT_INSTALLED
            }
            !isBinderAlive() -> {
                _shizukuVersion.value = 0
                ShizukuStatus.STOPPED
            }
            else -> {
                _shizukuVersion.value = runCatching { Shizuku.getVersion() }.getOrDefault(0)
                if (hasPermission()) ShizukuStatus.READY else ShizukuStatus.PERMISSION_REQUIRED
            }
        }
        _status.value = next
        return next
    }

    fun requestPermission(context: Context): Boolean {
        val current = refreshStatus(context)
        if (current == ShizukuStatus.READY) return true
        if (current != ShizukuStatus.PERMISSION_REQUIRED) return false
        return runCatching {
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            true
        }.getOrDefault(false)
    }

    fun sendStartIntent(context: Context, authToken: String): Boolean {
        val trimmedAuth = authToken.trim()
        if (!isShizukuInstalled(context) || trimmedAuth.isEmpty()) {
            _lastLog.value = "Shizuku belum dipasang atau kunci auth kosong"
            return false
        }
        return runCatching {
            val intent = Intent(ACTION_SHIZUKU_START).apply {
                setPackage(SHIZUKU_PACKAGE)
                putExtra(EXTRA_AUTH, trimmedAuth)
                putExtra(EXTRA_SOURCE, SOURCE_MINTLINK)
            }
            context.sendBroadcast(intent)
            _status.value = ShizukuStatus.STARTING
            _lastLog.value = "Isyarat mula Shizuku dihantar"
            true
        }.getOrElse { err ->
            _lastLog.value = err.message ?: "Gagal menghantar isyarat mula Shizuku"
            false
        }
    }

    fun sendStopIntent(context: Context, authToken: String): Boolean {
        val trimmedAuth = authToken.trim()
        if (!isShizukuInstalled(context) || trimmedAuth.isEmpty()) {
            _lastLog.value = "Shizuku belum dipasang atau kunci auth kosong"
            return false
        }
        return runCatching {
            val intent = Intent(ACTION_SHIZUKU_STOP).apply {
                setPackage(SHIZUKU_PACKAGE)
                putExtra(EXTRA_AUTH, trimmedAuth)
                putExtra(EXTRA_SOURCE, SOURCE_MINTLINK)
            }
            context.sendBroadcast(intent)
            _lastLog.value = "Isyarat henti Shizuku dihantar"
            true
        }.getOrElse { err ->
            _lastLog.value = err.message ?: "Gagal menghantar isyarat henti Shizuku"
            false
        }
    }

    /**
     * Auto-detect status Shizuku dan auto-run melalui Broadcast Intent jika terhenti,
     * dengan perlindungan cooldown supaya tidak berulang tanpa henti.
     */
    suspend fun ensureRunningIfEnabled(
        context: Context,
        config: MintLinkConfig,
        forceManual: Boolean = false
    ): ShizukuStatus = withContext(Dispatchers.IO) {
        val current = refreshStatus(context)
        if (current == ShizukuStatus.NOT_INSTALLED ||
            current == ShizukuStatus.READY ||
            current == ShizukuStatus.PERMISSION_REQUIRED
        ) {
            return@withContext current
        }

        val canAutoTrigger = forceManual || (config.shizukuEnabled && config.shizukuAutoStart)
        if (!canAutoTrigger || config.shizukuAuth.isBlank()) {
            return@withContext current
        }

        val now = SystemClock.elapsedRealtime()
        if (!forceManual && (now - lastAutoStartElapsedMs) < AUTO_START_COOLDOWN_MS) {
            return@withContext current
        }
        lastAutoStartElapsedMs = now

        if (!sendStartIntent(context, config.shizukuAuth)) {
            return@withContext refreshStatus(context)
        }

        // Tunggu sehingga 8 saat untuk binder Shizuku aktif
        repeat(16) {
            delay(500L)
            if (isBinderAlive()) {
                return@withContext refreshStatus(context)
            }
        }
        refreshStatus(context)
    }

    suspend fun runShellCommand(context: Context, command: String): Result<String> =
        withContext(Dispatchers.IO) {
            withUserService(context) { service ->
                service.runShell(command).orEmpty()
            }
        }

    suspend fun installApkSilently(context: Context, apkFile: File): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (!apkFile.exists() || apkFile.length() <= 0L) {
                return@withContext Result.failure(IllegalArgumentException("Fail APK tidak ditemui"))
            }
            withUserService(context) { service ->
                val pfd = ParcelFileDescriptor.open(apkFile, ParcelFileDescriptor.MODE_READ_ONLY)
                val response = try {
                    service.installApkFd(pfd, apkFile.length()).orEmpty()
                } finally {
                    runCatching { pfd.close() }
                }
                if (response == "OK") {
                    Unit
                } else {
                    throw IllegalStateException(response.ifBlank { "Silent install gagal" })
                }
            }
        }

    private suspend fun <T> withUserService(
        context: Context,
        block: (IShellUserService) -> T
    ): Result<T> {
        if (!isReady()) {
            return Result.failure(IllegalStateException("Shizuku tidak aktif atau belum dibenarkan"))
        }

        val args = Shizuku.UserServiceArgs(
            ComponentName(context.packageName, ShellUserService::class.java.name)
        )
            .daemon(false)
            .processNameSuffix("shizuku_shell")
            .debuggable(BuildConfig.DEBUG)
            .version(BuildConfig.VERSION_CODE)

        val deferred = CompletableDeferred<IShellUserService?>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                val svc = if (binder != null && binder.pingBinder()) {
                    IShellUserService.Stub.asInterface(binder)
                } else {
                    null
                }
                if (!deferred.isCompleted) deferred.complete(svc)
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                if (!deferred.isCompleted) deferred.complete(null)
            }
        }

        return try {
            withContext(Dispatchers.Main) {
                Shizuku.bindUserService(args, connection)
            }
            val service = withTimeoutOrNull(8_000L) { deferred.await() }
                ?: return Result.failure(IllegalStateException("Gagal menyambung ke Shizuku UserService"))

            val result = block(service)
            Result.success(result)
        } catch (e: Exception) {
            Result.failure(e)
        } finally {
            runCatching {
                withContext(Dispatchers.Main) {
                    Shizuku.unbindUserService(args, connection, true)
                }
            }
        }
    }
}
