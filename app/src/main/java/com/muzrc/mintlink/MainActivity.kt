package com.muzrc.mintlink

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import com.muzrc.mintlink.data.ShizukuStatus
import com.muzrc.mintlink.network.AppUpdateManager
import com.muzrc.mintlink.shizuku.ShizukuBridge
import com.muzrc.mintlink.ui.MintLinkViewModel
import com.muzrc.mintlink.ui.screens.ConnectScreen
import com.muzrc.mintlink.ui.screens.ControlScreen
import com.muzrc.mintlink.ui.screens.PermissionSummary
import com.muzrc.mintlink.ui.screens.SettingsScreen
import com.muzrc.mintlink.ui.screens.TransferScreen
import com.muzrc.mintlink.ui.theme.MintLinkColors
import com.muzrc.mintlink.ui.theme.MintLinkTheme

class MainActivity : AppCompatActivity() {

    private val viewModel: MintLinkViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MintLinkTheme {
                MintLinkRootApp(viewModel = viewModel)
            }
        }
    }
}

private data class BottomNavTab(
    val labelRes: Int,
    val icon: ImageVector
)

@Composable
private fun MintLinkRootApp(viewModel: MintLinkViewModel) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val config by viewModel.config.collectAsState()
    val history by viewModel.history.collectAsState()
    val connectionState by viewModel.connectionState.collectAsState()
    val serverInfo by viewModel.serverInfo.collectAsState()
    val latestClipboard by viewModel.latestClipboard.collectAsState()
    val lastError by viewModel.lastError.collectAsState()
    val shizukuStatus by viewModel.shizukuStatus.collectAsState()
    val shizukuVersion by viewModel.shizukuVersion.collectAsState()
    val shizukuLastLog by viewModel.shizukuLastLog.collectAsState()
    val isUploading by viewModel.isUploading.collectAsState()
    val uploadProgress by viewModel.uploadProgress.collectAsState()
    val isSendingText by viewModel.isSendingText.collectAsState()
    val isRunningCommand by viewModel.isRunningCommand.collectAsState()
    val lastCommandResult by viewModel.lastCommandResult.collectAsState()
    val updateCheckState by viewModel.updateCheckState.collectAsState()
    val updateDownloadState by viewModel.updateDownloadState.collectAsState()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    val snackbarHostState = remember { SnackbarHostState() }

    fun readPermissionSummary(currentShizuku: ShizukuStatus = shizukuStatus): PermissionSummary {
        val notifOk = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
        val camOk = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CAMERA
        ) == PackageManager.PERMISSION_GRANTED
        val installOk = AppUpdateManager.canRequestPackageInstalls(context)
        val shizukuInstalled = ShizukuBridge.isShizukuInstalled(context)
        val shizukuGranted = currentShizuku == ShizukuStatus.READY
        return PermissionSummary(
            notificationsGranted = notifOk,
            cameraGranted = camOk,
            installPackagesGranted = installOk,
            shizukuInstalled = shizukuInstalled,
            shizukuGranted = shizukuGranted
        )
    }

    var permissions by remember { mutableStateOf(readPermissionSummary()) }

    LaunchedEffect(shizukuStatus) {
        permissions = readPermissionSummary(shizukuStatus)
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshShizukuStatus()
                permissions = readPermissionSummary(ShizukuBridge.status.value)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(Unit) {
        viewModel.tryAutoConnectOnce()
        viewModel.snackbarMessages.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    val qrLauncher = rememberLauncherForActivityResult(ScanContract()) { result ->
        val raw = result.contents
        if (!raw.isNullOrBlank()) {
            viewModel.applyQrScanResult(raw)
        }
    }

    val filePickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            viewModel.sendFileUri(uri)
        }
    }

    val notifPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) {
        permissions = readPermissionSummary()
    }

    val cameraPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        permissions = readPermissionSummary()
        if (granted) {
            val options = ScanOptions().apply {
                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                setPrompt(context.getString(R.string.connect_qr_prompt))
                setBeepEnabled(false)
                setOrientationLocked(true)
            }
            qrLauncher.launch(options)
        }
    }

    val launchQrScanner: () -> Unit = {
        if (permissions.cameraGranted) {
            val options = ScanOptions().apply {
                setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                setPrompt(context.getString(R.string.connect_qr_prompt))
                setBeepEnabled(false)
                setOrientationLocked(true)
            }
            qrLauncher.launch(options)
        } else {
            cameraPermLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val tabs = remember {
        listOf(
            BottomNavTab(R.string.nav_connect, Icons.Rounded.Link),
            BottomNavTab(R.string.nav_transfer, Icons.Rounded.SwapVert),
            BottomNavTab(R.string.nav_control, Icons.Rounded.Tune),
            BottomNavTab(R.string.nav_settings, Icons.Rounded.Settings)
        )
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(MintLinkColors.Background)
            .statusBarsPadding(),
        containerColor = MintLinkColors.Background,
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = MintLinkColors.SurfaceVariant,
                    contentColor = MintLinkColors.TextPrimary,
                    shape = RoundedCornerShape(12.dp)
                )
            }
        },
        bottomBar = {
            MintLinkBottomNavBar(
                tabs = tabs,
                selectedIndex = selectedTab,
                onSelect = { selectedTab = it }
            )
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            when (selectedTab) {
                0 -> ConnectScreen(
                    config = config,
                    connectionState = connectionState,
                    serverInfo = serverInfo,
                    lastError = lastError,
                    history = history,
                    onConnect = { viewModel.connect() },
                    onDisconnect = { viewModel.disconnect() },
                    onSaveAndConnect = { host, port, token ->
                        viewModel.saveConnectionAndConnect(host, port, token)
                    },
                    onScanQr = launchQrScanner,
                    onCopyText = { viewModel.copyToPhoneClipboard(it) },
                    onOpenFile = { viewModel.openReceivedFile(it) },
                    onClearHistory = { viewModel.clearHistory() }
                )

                1 -> TransferScreen(
                    connectionState = connectionState,
                    isConfigured = config.isConfigured,
                    isUploading = isUploading,
                    uploadProgress = uploadProgress,
                    isSendingText = isSendingText,
                    history = history,
                    onSendText = { text, onDone -> viewModel.sendTextNote(text, onDone) },
                    onPickFile = { filePickerLauncher.launch(arrayOf("*/*")) },
                    onCopyText = { viewModel.copyToPhoneClipboard(it) },
                    onOpenFile = { viewModel.openReceivedFile(it) }
                )

                2 -> ControlScreen(
                    config = config,
                    connectionState = connectionState,
                    latestClipboard = latestClipboard,
                    isRunningCommand = isRunningCommand,
                    lastCommandResult = lastCommandResult,
                    onSetBackgroundSync = { viewModel.setBackgroundSync(it) },
                    onSetAutoPush = { viewModel.setClipboardAutoPush(it) },
                    onSetAutoPull = { viewModel.setClipboardAutoPull(it) },
                    onPullClipboard = { viewModel.pullClipboardFromLaptop() },
                    onPushClipboard = { viewModel.pushPhoneClipboardToLaptop() },
                    onQuickAction = { viewModel.triggerQuickAction(it) },
                    onRunCommand = { viewModel.runShellCommand(it) },
                    onCopyText = { viewModel.copyToPhoneClipboard(it) }
                )

                3 -> SettingsScreen(
                    config = config,
                    permissions = permissions,
                    shizukuStatus = shizukuStatus,
                    shizukuVersion = shizukuVersion,
                    shizukuLastLog = shizukuLastLog,
                    updateCheckState = updateCheckState,
                    updateDownloadState = updateDownloadState,
                    onSelectLanguage = { viewModel.setLanguage(it) },
                    onSetAutoReconnect = { viewModel.setAutoReconnect(it) },
                    onSetBackgroundSync = { viewModel.setBackgroundSync(it) },
                    onSetTimeoutSeconds = { viewModel.setTimeoutSeconds(it) },
                    onSetShizukuEnabled = { viewModel.setShizukuEnabled(it) },
                    onSetShizukuAutoStart = { viewModel.setShizukuAutoStart(it) },
                    onSetShizukuSilentUpdate = { viewModel.setShizukuSilentUpdate(it) },
                    onSaveShizukuAuth = { viewModel.saveShizukuAuth(it) },
                    onRequestShizukuPermission = { viewModel.requestShizukuPermission() },
                    onStartShizuku = { viewModel.startShizukuNow(it) },
                    onStopShizuku = { viewModel.stopShizukuNow(it) },
                    onRequestNotificationPermission = {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    },
                    onRequestCameraPermission = {
                        cameraPermLauncher.launch(Manifest.permission.CAMERA)
                    },
                    onRequestInstallPermission = {
                        runCatching {
                            context.startActivity(
                                AppUpdateManager.buildUnknownSourcesSettingsIntent(context)
                            )
                        }
                    },
                    onCheckUpdate = { viewModel.checkForAppUpdate() },
                    onDownloadUpdate = { viewModel.downloadAndInstallUpdate(it) },
                    onCancelDownload = { viewModel.cancelUpdateDownload() },
                    onInstallApk = { path, ver -> viewModel.installDownloadedApk(path, ver) },
                    onReopenInstaller = { path, ver -> viewModel.reopenStuckInstaller(path, ver) }
                )
            }
        }
    }
}

@Composable
private fun MintLinkBottomNavBar(
    tabs: List<BottomNavTab>,
    selectedIndex: Int,
    onSelect: (Int) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MintLinkColors.Surface)
            .navigationBarsPadding()
    ) {
        HorizontalDivider(color = MintLinkColors.Outline, thickness = 1.dp)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            tabs.forEachIndexed { index, tab ->
                val isSelected = index == selectedIndex
                val contentColor = if (isSelected) MintLinkColors.AccentPrimary else MintLinkColors.TextSecondary
                val pillBg = if (isSelected) MintLinkColors.AccentPrimary.copy(alpha = 0.15f) else Color.Transparent
                val pillBorder = if (isSelected) MintLinkColors.AccentPrimary.copy(alpha = 0.35f) else Color.Transparent

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(14.dp))
                        .background(pillBg)
                        .border(1.dp, pillBorder, RoundedCornerShape(14.dp))
                        .clickable { onSelect(index) }
                        .padding(vertical = 7.dp, horizontal = 4.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Icon(
                        imageVector = tab.icon,
                        contentDescription = stringResource(tab.labelRes),
                        tint = contentColor,
                        modifier = Modifier.size(21.dp)
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = stringResource(tab.labelRes),
                        color = contentColor,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
