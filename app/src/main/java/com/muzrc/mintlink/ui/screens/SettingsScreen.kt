package com.muzrc.mintlink.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.InstallMobile
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muzrc.mintlink.BuildConfig
import com.muzrc.mintlink.R
import com.muzrc.mintlink.data.MintLinkConfig
import com.muzrc.mintlink.data.RemoteReleaseInfo
import com.muzrc.mintlink.data.ShizukuStatus
import com.muzrc.mintlink.data.UpdateCheckUiState
import com.muzrc.mintlink.data.UpdateDownloadState
import com.muzrc.mintlink.ui.components.CollapsibleTonalCard
import com.muzrc.mintlink.ui.components.CompactStepperRow
import com.muzrc.mintlink.ui.components.GradientActionButton
import com.muzrc.mintlink.ui.components.InfoHelpIconButton
import com.muzrc.mintlink.ui.components.MinimalSwitchRow
import com.muzrc.mintlink.ui.components.SegmentedPillRow
import com.muzrc.mintlink.ui.components.StatusPillBadge
import com.muzrc.mintlink.ui.components.TonalDarkCard
import com.muzrc.mintlink.ui.components.TonalDivider
import com.muzrc.mintlink.ui.components.TonalOutlineButton
import com.muzrc.mintlink.ui.theme.MintLinkColors
import com.muzrc.mintlink.util.LocaleManager

data class PermissionSummary(
    val notificationsGranted: Boolean,
    val cameraGranted: Boolean,
    val installPackagesGranted: Boolean,
    val shizukuInstalled: Boolean = false,
    val shizukuGranted: Boolean = false
) {
    val totalCount: Int
        get() = if (shizukuInstalled) 4 else 3
    val grantedCount: Int
        get() = listOf(notificationsGranted, cameraGranted, installPackagesGranted).count { it } +
            if (shizukuInstalled && shizukuGranted) 1 else 0
    val allGranted: Boolean
        get() = grantedCount == totalCount
}

@Composable
fun SettingsScreen(
    config: MintLinkConfig,
    permissions: PermissionSummary,
    shizukuStatus: ShizukuStatus,
    shizukuVersion: Int,
    shizukuLastLog: String,
    updateCheckState: UpdateCheckUiState,
    updateDownloadState: UpdateDownloadState,
    onSelectLanguage: (String) -> Unit,
    onSetAutoReconnect: (Boolean) -> Unit,
    onSetBackgroundSync: (Boolean) -> Unit,
    onSetTimeoutSeconds: (Int) -> Unit,
    onSetShizukuEnabled: (Boolean) -> Unit,
    onSetShizukuAutoStart: (Boolean) -> Unit,
    onSetShizukuSilentUpdate: (Boolean) -> Unit,
    onSaveShizukuAuth: (String) -> Unit,
    onRequestShizukuPermission: () -> Unit,
    onStartShizuku: (String) -> Unit,
    onStopShizuku: (String) -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestCameraPermission: () -> Unit,
    onRequestInstallPermission: () -> Unit,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: (RemoteReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: (String, String) -> Unit,
    onReopenInstaller: (String?, String) -> Unit
) {
    var permissionsExpanded by rememberSaveable { mutableStateOf(!permissions.allGranted) }

    LaunchedEffect(permissions.allGranted) {
        if (permissions.allGranted) {
            permissionsExpanded = false
        }
    }

    val langIndex = when (config.languageCode) {
        LocaleManager.LANG_EN -> 1
        LocaleManager.LANG_MS -> 2
        else -> 0
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MintLinkColors.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.headlineMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        // Bahasa (Dwibahasa EN/BM/Auto)
        item {
            TonalDarkCard {
                Text(
                    text = stringResource(R.string.settings_language),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(10.dp))
                SegmentedPillRow(
                    options = listOf(
                        stringResource(R.string.settings_lang_system),
                        stringResource(R.string.settings_lang_en),
                        stringResource(R.string.settings_lang_ms)
                    ),
                    selectedIndex = langIndex,
                    onSelect = { idx ->
                        val code = when (idx) {
                            1 -> LocaleManager.LANG_EN
                            2 -> LocaleManager.LANG_MS
                            else -> LocaleManager.LANG_SYSTEM
                        }
                        onSelectLanguage(code)
                    }
                )
            }
        }

        // Kumpulan Tetapan Sambungan (Grouped List dalam 1 kad)
        item {
            TonalDarkCard {
                Text(
                    text = stringResource(R.string.settings_connection_group),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(8.dp))
                MinimalSwitchRow(
                    title = stringResource(R.string.settings_auto_reconnect),
                    subtitle = stringResource(R.string.settings_auto_reconnect_sub),
                    checked = config.autoReconnect,
                    onCheckedChange = onSetAutoReconnect
                )
                TonalDivider()
                MinimalSwitchRow(
                    title = stringResource(R.string.settings_bg_service),
                    subtitle = stringResource(R.string.settings_bg_service_sub),
                    checked = config.backgroundSync,
                    onCheckedChange = onSetBackgroundSync
                )
                TonalDivider()
                CompactStepperRow(
                    label = stringResource(R.string.settings_timeout),
                    valueText = stringResource(R.string.settings_timeout_val, config.timeoutSeconds),
                    canDecrement = config.timeoutSeconds > 3,
                    canIncrement = config.timeoutSeconds < 60,
                    onDecrement = { onSetTimeoutSeconds(config.timeoutSeconds - 1) },
                    onIncrement = { onSetTimeoutSeconds(config.timeoutSeconds + 1) }
                )
            }
        }

        // Kad Kawalan Shizuku (Auto-Detect, Auto-Run & Kemas Kini Senyap - Progressive Disclosure)
        item {
            ShizukuControlCard(
                config = config,
                shizukuStatus = shizukuStatus,
                shizukuVersion = shizukuVersion,
                shizukuLastLog = shizukuLastLog,
                onSetEnabled = onSetShizukuEnabled,
                onSetAutoStart = onSetShizukuAutoStart,
                onSetSilentUpdate = onSetShizukuSilentUpdate,
                onSaveAuth = onSaveShizukuAuth,
                onRequestPermission = onRequestShizukuPermission,
                onStartShizuku = onStartShizuku,
                onStopShizuku = onStopShizuku
            )
        }

        // Kebenaran Sistem (Auto-Lipat bila lengkap)
        item {
            CollapsibleTonalCard(
                title = stringResource(R.string.settings_permissions),
                badgeText = "${permissions.grantedCount}/${permissions.totalCount}",
                badgeColor = if (permissions.allGranted) MintLinkColors.SemanticSuccess else MintLinkColors.SemanticWarning,
                expanded = permissionsExpanded,
                onToggleExpand = { permissionsExpanded = !permissionsExpanded },
                accentColor = if (permissions.allGranted) null else MintLinkColors.SemanticWarning
            ) {
                PermissionRow(
                    label = stringResource(R.string.settings_perm_notif),
                    granted = permissions.notificationsGranted,
                    onGrant = onRequestNotificationPermission
                )
                TonalDivider()
                PermissionRow(
                    label = stringResource(R.string.settings_perm_camera),
                    granted = permissions.cameraGranted,
                    onGrant = onRequestCameraPermission
                )
                TonalDivider()
                PermissionRow(
                    label = stringResource(R.string.settings_perm_install),
                    granted = permissions.installPackagesGranted,
                    onGrant = onRequestInstallPermission
                )
                if (permissions.shizukuInstalled) {
                    TonalDivider()
                    PermissionRow(
                        label = stringResource(R.string.settings_perm_shizuku),
                        granted = permissions.shizukuGranted,
                        onGrant = {
                            if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                                onRequestShizukuPermission()
                            } else {
                                onStartShizuku(config.shizukuAuth)
                            }
                        }
                    )
                }
            }
        }

        // Seksyen Kemas Kini Manual Dalam Aplikasi (Peraturan #8)
        item {
            ManualUpdateCard(
                checkState = updateCheckState,
                downloadState = updateDownloadState,
                onCheckUpdate = onCheckUpdate,
                onDownloadUpdate = onDownloadUpdate,
                onCancelDownload = onCancelDownload,
                onInstallApk = onInstallApk,
                onReopenInstaller = onReopenInstaller
            )
        }
    }
}

@Composable
private fun ShizukuControlCard(
    config: MintLinkConfig,
    shizukuStatus: ShizukuStatus,
    shizukuVersion: Int,
    shizukuLastLog: String,
    onSetEnabled: (Boolean) -> Unit,
    onSetAutoStart: (Boolean) -> Unit,
    onSetSilentUpdate: (Boolean) -> Unit,
    onSaveAuth: (String) -> Unit,
    onRequestPermission: () -> Unit,
    onStartShizuku: (String) -> Unit,
    onStopShizuku: (String) -> Unit
) {
    var authInput by rememberSaveable { mutableStateOf(config.shizukuAuth) }
    var showAuthText by remember { mutableStateOf(false) }

    LaunchedEffect(config.shizukuAuth) {
        if (config.shizukuAuth.isNotBlank() && authInput.isBlank()) {
            authInput = config.shizukuAuth
        }
    }

    val (badgeText, badgeColor, badgePulsing) = when (shizukuStatus) {
        ShizukuStatus.READY -> Triple(
            stringResource(R.string.shizuku_status_ready),
            MintLinkColors.SemanticSuccess,
            true
        )
        ShizukuStatus.STARTING -> Triple(
            stringResource(R.string.shizuku_status_starting),
            MintLinkColors.AccentPrimary,
            true
        )
        ShizukuStatus.PERMISSION_REQUIRED -> Triple(
            stringResource(R.string.shizuku_status_perm),
            MintLinkColors.SemanticWarning,
            false
        )
        ShizukuStatus.STOPPED -> Triple(
            stringResource(R.string.shizuku_status_stopped),
            MintLinkColors.TextSecondary,
            false
        )
        ShizukuStatus.NOT_INSTALLED -> Triple(
            stringResource(R.string.shizuku_status_missing),
            MintLinkColors.TextSecondary,
            false
        )
    }

    val cardAccent = when {
        !config.shizukuEnabled -> null
        shizukuStatus == ShizukuStatus.READY -> MintLinkColors.SemanticSuccess
        shizukuStatus == ShizukuStatus.STARTING -> MintLinkColors.AccentPrimary
        shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED -> MintLinkColors.SemanticWarning
        else -> null
    }

    TonalDarkCard(accentColor = cardAccent) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.shizuku_title),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                InfoHelpIconButton(
                    title = stringResource(R.string.shizuku_help_title),
                    description = stringResource(R.string.shizuku_help_body)
                )
            }
            StatusPillBadge(
                text = badgeText,
                accentColor = badgeColor,
                pulsing = badgePulsing
            )
        }

        if (shizukuStatus == ShizukuStatus.NOT_INSTALLED) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = stringResource(R.string.shizuku_not_installed_note),
                style = MaterialTheme.typography.bodySmall
            )
        } else {
            Spacer(modifier = Modifier.height(4.dp))
            MinimalSwitchRow(
                title = stringResource(R.string.shizuku_title),
                subtitle = if (shizukuVersion > 0) {
                    stringResource(R.string.shizuku_ver_fmt, shizukuVersion)
                } else {
                    stringResource(R.string.shizuku_sub)
                },
                checked = config.shizukuEnabled,
                onCheckedChange = onSetEnabled
            )

            AnimatedVisibility(visible = config.shizukuEnabled) {
                Column {
                    TonalDivider()
                    MinimalSwitchRow(
                        title = stringResource(R.string.shizuku_auto_start),
                        subtitle = stringResource(R.string.shizuku_auto_start_sub),
                        checked = config.shizukuAutoStart,
                        onCheckedChange = onSetAutoStart
                    )
                    MinimalSwitchRow(
                        title = stringResource(R.string.shizuku_silent_update),
                        subtitle = stringResource(R.string.shizuku_silent_update_sub),
                        checked = config.shizukuSilentUpdate,
                        onCheckedChange = onSetSilentUpdate
                    )

                    TonalDivider()
                    OutlinedTextField(
                        value = authInput,
                        onValueChange = { authInput = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        visualTransformation = if (showAuthText) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        label = {
                            Text(
                                text = stringResource(R.string.shizuku_auth_label),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        placeholder = {
                            Text(
                                text = stringResource(R.string.shizuku_auth_hint),
                                color = MintLinkColors.TextSecondary.copy(alpha = 0.65f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { showAuthText = !showAuthText },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(
                                        imageVector = if (showAuthText) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = null,
                                        tint = MintLinkColors.TextSecondary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                if (authInput.trim() != config.shizukuAuth) {
                                    IconButton(
                                        onClick = { onSaveAuth(authInput) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Save,
                                            contentDescription = stringResource(R.string.action_save),
                                            tint = MintLinkColors.AccentPrimary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }
                        },
                        shape = RoundedCornerShape(12.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MintLinkColors.TextPrimary,
                            unfocusedTextColor = MintLinkColors.TextPrimary,
                            focusedContainerColor = MintLinkColors.Background,
                            unfocusedContainerColor = MintLinkColors.Background,
                            focusedBorderColor = MintLinkColors.AccentPrimary,
                            unfocusedBorderColor = MintLinkColors.Outline,
                            focusedLabelColor = MintLinkColors.AccentPrimary,
                            unfocusedLabelColor = MintLinkColors.TextSecondary,
                            cursorColor = MintLinkColors.AccentPrimary
                        )
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    if (shizukuStatus == ShizukuStatus.PERMISSION_REQUIRED) {
                        GradientActionButton(
                            text = stringResource(R.string.shizuku_action_grant),
                            onClick = onRequestPermission,
                            icon = Icons.Rounded.VerifiedUser,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        GradientActionButton(
                            text = stringResource(R.string.shizuku_action_start),
                            onClick = { onStartShizuku(authInput) },
                            enabled = shizukuStatus != ShizukuStatus.STARTING &&
                                (authInput.isNotBlank() || config.shizukuAuth.isNotBlank()),
                            loading = shizukuStatus == ShizukuStatus.STARTING,
                            icon = Icons.Rounded.PlayArrow,
                            modifier = Modifier.weight(1f)
                        )
                        TonalOutlineButton(
                            text = stringResource(R.string.shizuku_action_stop),
                            onClick = { onStopShizuku(authInput) },
                            accentColor = MintLinkColors.SemanticDanger,
                            enabled = authInput.isNotBlank() || config.shizukuAuth.isNotBlank(),
                            icon = Icons.Rounded.Stop,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    if (shizukuLastLog.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = shizukuLastLog,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onGrant: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(10.dp))
        if (granted) {
            StatusPillBadge(
                text = stringResource(R.string.settings_perm_ok),
                accentColor = MintLinkColors.SemanticSuccess
            )
        } else {
            TonalOutlineButton(
                text = stringResource(R.string.settings_perm_grant),
                onClick = onGrant,
                accentColor = MintLinkColors.SemanticWarning
            )
        }
    }
}

@Composable
private fun ManualUpdateCard(
    checkState: UpdateCheckUiState,
    downloadState: UpdateDownloadState,
    onCheckUpdate: () -> Unit,
    onDownloadUpdate: (RemoteReleaseInfo) -> Unit,
    onCancelDownload: () -> Unit,
    onInstallApk: (String, String) -> Unit,
    onReopenInstaller: (String?, String) -> Unit
) {
    val cardAccent = when {
        downloadState is UpdateDownloadState.Downloading ||
            downloadState is UpdateDownloadState.Verifying ||
            downloadState is UpdateDownloadState.Installing ||
            downloadState is UpdateDownloadState.WaitingUserAction -> MintLinkColors.AccentPrimary
        downloadState is UpdateDownloadState.Error ||
            checkState is UpdateCheckUiState.Error -> MintLinkColors.SemanticDanger
        checkState is UpdateCheckUiState.Available -> MintLinkColors.SemanticSuccess
        else -> null
    }

    val (badgeText, badgeColor, badgePulse) = when (downloadState) {
        is UpdateDownloadState.Downloading -> Triple(
            "${downloadState.progressPercent}%",
            MintLinkColors.AccentPrimary,
            true
        )
        is UpdateDownloadState.Verifying -> Triple(
            stringResource(R.string.status_connecting),
            MintLinkColors.AccentPrimary,
            true
        )
        is UpdateDownloadState.Installing,
        is UpdateDownloadState.WaitingUserAction -> Triple(
            stringResource(R.string.action_install),
            MintLinkColors.SemanticSuccess,
            true
        )
        is UpdateDownloadState.ReadyToInstall -> Triple(
            stringResource(R.string.status_ready),
            MintLinkColors.SemanticSuccess,
            false
        )
        is UpdateDownloadState.Success -> Triple(
            stringResource(R.string.status_done),
            MintLinkColors.SemanticSuccess,
            false
        )
        is UpdateDownloadState.Error -> Triple(
            stringResource(R.string.status_error),
            MintLinkColors.SemanticDanger,
            false
        )
        UpdateDownloadState.Idle -> when (checkState) {
            UpdateCheckUiState.Checking -> Triple(
                stringResource(R.string.status_connecting),
                MintLinkColors.AccentPrimary,
                true
            )
            is UpdateCheckUiState.Available -> Triple(
                "v${checkState.release.versionName}",
                MintLinkColors.SemanticSuccess,
                false
            )
            is UpdateCheckUiState.UpToDate -> Triple(
                stringResource(R.string.status_done),
                MintLinkColors.SemanticSuccess,
                false
            )
            is UpdateCheckUiState.Error -> Triple(
                stringResource(R.string.status_error),
                MintLinkColors.SemanticDanger,
                false
            )
            UpdateCheckUiState.Idle -> Triple(
                "v${BuildConfig.VERSION_NAME}",
                MintLinkColors.TextSecondary,
                false
            )
        }
    }

    TonalDarkCard(accentColor = cardAccent) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.weight(1f)
            ) {
                Text(
                    text = stringResource(R.string.update_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                InfoHelpIconButton(
                    title = stringResource(R.string.update_help_title),
                    description = stringResource(R.string.update_help_body)
                )
            }
            StatusPillBadge(text = badgeText, accentColor = badgeColor, pulsing = badgePulse)
        }

        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = stringResource(R.string.update_current_ver, BuildConfig.VERSION_NAME),
            style = MaterialTheme.typography.bodySmall
        )

        Spacer(modifier = Modifier.height(10.dp))
        when (downloadState) {
            is UpdateDownloadState.Downloading -> {
                Text(
                    text = stringResource(R.string.update_downloading, downloadState.progressPercent),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MintLinkColors.AccentPrimary,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(modifier = Modifier.height(6.dp))
                LinearProgressIndicator(
                    progress = { (downloadState.progressPercent / 100f).coerceIn(0f, 1f) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(50)),
                    color = MintLinkColors.AccentPrimary,
                    trackColor = MintLinkColors.SurfaceVariant
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.update_screen_off_note),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(10.dp))
                TonalOutlineButton(
                    text = stringResource(R.string.action_cancel),
                    onClick = onCancelDownload,
                    accentColor = MintLinkColors.SemanticDanger,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            is UpdateDownloadState.Verifying -> {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                        color = MintLinkColors.AccentPrimary
                    )
                    Text(
                        text = stringResource(R.string.update_verifying),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MintLinkColors.AccentPrimary
                    )
                }
            }

            is UpdateDownloadState.Installing,
            is UpdateDownloadState.WaitingUserAction -> {
                val (verName, apkPath) = when (downloadState) {
                    is UpdateDownloadState.Installing -> downloadState.versionName to downloadState.apkPath
                    is UpdateDownloadState.WaitingUserAction -> downloadState.versionName to downloadState.apkPath
                    else -> "" to ""
                }
                Text(
                    text = stringResource(R.string.update_installing),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MintLinkColors.SemanticSuccess
                )
                Spacer(modifier = Modifier.height(10.dp))
                TonalOutlineButton(
                    text = stringResource(R.string.update_reopen_installer),
                    onClick = { onReopenInstaller(apkPath, verName) },
                    icon = Icons.Rounded.InstallMobile,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            is UpdateDownloadState.ReadyToInstall -> {
                GradientActionButton(
                    text = stringResource(R.string.action_install),
                    onClick = { onInstallApk(downloadState.apkPath, downloadState.versionName) },
                    icon = Icons.Rounded.InstallMobile,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            is UpdateDownloadState.Success -> {
                Text(
                    text = stringResource(R.string.status_done),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MintLinkColors.SemanticSuccess
                )
            }

            is UpdateDownloadState.Error -> {
                Text(
                    text = downloadState.message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MintLinkColors.SemanticDanger
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GradientActionButton(
                        text = stringResource(R.string.action_retry),
                        onClick = onCheckUpdate,
                        icon = Icons.Rounded.Refresh,
                        modifier = Modifier.weight(1f)
                    )
                    if (!downloadState.apkPath.isNullOrBlank()) {
                        TonalOutlineButton(
                            text = stringResource(R.string.update_reopen_installer),
                            onClick = { onReopenInstaller(downloadState.apkPath, "") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            UpdateDownloadState.Idle -> {
                when (checkState) {
                    UpdateCheckUiState.Idle -> {
                        GradientActionButton(
                            text = stringResource(R.string.action_check),
                            onClick = onCheckUpdate,
                            icon = Icons.Rounded.SystemUpdate,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    UpdateCheckUiState.Checking -> {
                        GradientActionButton(
                            text = stringResource(R.string.update_checking),
                            onClick = {},
                            loading = true,
                            enabled = false,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is UpdateCheckUiState.UpToDate -> {
                        Text(
                            text = stringResource(R.string.update_up_to_date),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MintLinkColors.SemanticSuccess
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        TonalOutlineButton(
                            text = stringResource(R.string.action_check),
                            onClick = onCheckUpdate,
                            icon = Icons.Rounded.Refresh,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is UpdateCheckUiState.Available -> {
                        val rel = checkState.release
                        Text(
                            text = stringResource(R.string.update_latest_ver, rel.versionName),
                            style = MaterialTheme.typography.titleMedium,
                            color = MintLinkColors.SemanticSuccess
                        )
                        if (rel.releaseNotes.isNotBlank()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = rel.releaseNotes,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        GradientActionButton(
                            text = stringResource(R.string.action_download),
                            onClick = { onDownloadUpdate(rel) },
                            icon = Icons.Rounded.Download,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    is UpdateCheckUiState.Error -> {
                        Text(
                            text = "${stringResource(R.string.update_check_failed)}: ${checkState.message}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MintLinkColors.SemanticDanger
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        GradientActionButton(
                            text = stringResource(R.string.action_retry),
                            onClick = onCheckUpdate,
                            icon = Icons.Rounded.Refresh,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    }
}
