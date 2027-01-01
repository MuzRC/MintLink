package com.muzrc.mintlink.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CalendarMonth
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Computer
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.muzrc.mintlink.R
import com.muzrc.mintlink.data.ConnectionState
import com.muzrc.mintlink.data.MintLinkConfig
import com.muzrc.mintlink.data.MintLinkPreferences
import com.muzrc.mintlink.data.ServerInfo
import com.muzrc.mintlink.data.TransferDirection
import com.muzrc.mintlink.data.TransferRecord
import com.muzrc.mintlink.data.TransferType
import com.muzrc.mintlink.ui.components.CollapsibleTonalCard
import com.muzrc.mintlink.ui.components.GradientActionButton
import com.muzrc.mintlink.ui.components.InfoHelpIconButton
import com.muzrc.mintlink.ui.components.StatusPillBadge
import com.muzrc.mintlink.ui.components.TonalDarkCard
import com.muzrc.mintlink.ui.components.TonalDivider
import com.muzrc.mintlink.ui.components.TonalOutlineButton
import com.muzrc.mintlink.ui.theme.MintLinkColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ConnectScreen(
    config: MintLinkConfig,
    connectionState: ConnectionState,
    serverInfo: ServerInfo?,
    lastError: String?,
    history: List<TransferRecord>,
    onConnect: () -> Unit,
    onDisconnect: () -> Unit,
    onSaveAndConnect: (host: String, port: String, token: String) -> Unit,
    onScanQr: () -> Unit,
    onCopyText: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onClearHistory: () -> Unit
) {
    var hostInput by rememberSaveable { mutableStateOf(config.host) }
    var portInput by rememberSaveable { mutableStateOf(config.port.toString()) }
    var tokenInput by rememberSaveable { mutableStateOf(config.token) }
    var manualExpanded by rememberSaveable { mutableStateOf(!config.isConfigured) }
    var showArchiveDialog by remember { mutableStateOf(false) }

    LaunchedEffect(config.host, config.port, config.token) {
        if (config.host.isNotBlank()) hostInput = config.host
        portInput = config.port.toString()
        if (config.token.isNotBlank()) tokenInput = config.token
        if (config.isConfigured && connectionState == ConnectionState.CONNECTED) {
            manualExpanded = false
        }
    }

    val todayKey = remember { MintLinkPreferences.todayDateKey() }
    val todayHistory = remember(history, todayKey) {
        history.filter { it.dateKey == todayKey }
    }

    val (statusLabel, statusAccent, isPulsing) = when (connectionState) {
        ConnectionState.CONNECTED -> Triple(
            stringResource(R.string.status_live),
            MintLinkColors.SemanticSuccess,
            true
        )
        ConnectionState.CONNECTING -> Triple(
            stringResource(R.string.status_connecting),
            MintLinkColors.AccentPrimary,
            true
        )
        ConnectionState.ERROR -> Triple(
            stringResource(R.string.status_error),
            MintLinkColors.SemanticDanger,
            false
        )
        ConnectionState.DISCONNECTED -> Triple(
            if (config.isConfigured) stringResource(R.string.status_ready) else stringResource(R.string.status_offline),
            if (config.isConfigured) MintLinkColors.AccentPrimary else MintLinkColors.TextSecondary,
            false
        )
    }

    val cardAccent: Color? = when (connectionState) {
        ConnectionState.CONNECTED -> MintLinkColors.SemanticSuccess
        ConnectionState.CONNECTING -> MintLinkColors.AccentPrimary
        ConnectionState.ERROR -> MintLinkColors.SemanticDanger
        ConnectionState.DISCONNECTED -> null
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MintLinkColors.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Ikon Arkib di penjuru kanan atas
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = stringResource(R.string.connect_title),
                        style = MaterialTheme.typography.headlineMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    InfoHelpIconButton(
                        title = stringResource(R.string.connect_help_lan_title),
                        description = stringResource(R.string.connect_help_lan_body)
                    )
                }

                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(MintLinkColors.Surface)
                        .border(1.dp, MintLinkColors.Outline, CircleShape)
                        .clickable { showArchiveDialog = true },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CalendarMonth,
                        contentDescription = stringResource(R.string.cd_history),
                        tint = MintLinkColors.AccentPrimary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }

        // Kad Status Utama (Glanceable 1-saat)
        item {
            TonalDarkCard(accentColor = cardAccent) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(statusAccent.copy(alpha = 0.14f))
                                .border(1.dp, statusAccent.copy(alpha = 0.35f), RoundedCornerShape(12.dp)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Computer,
                                contentDescription = null,
                                tint = statusAccent,
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            val displayHost = serverInfo?.hostname
                                ?: config.lastHostName.ifBlank { config.host.ifBlank { "Linux Mint" } }
                            Text(
                                text = displayHost,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            val subText = if (config.host.isNotBlank()) {
                                "${config.host}:${config.port}"
                            } else {
                                stringResource(R.string.app_tagline)
                            }
                            Text(
                                text = subText,
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    Spacer(modifier = Modifier.width(8.dp))
                    StatusPillBadge(
                        text = statusLabel,
                        accentColor = statusAccent,
                        pulsing = isPulsing
                    )
                }

                if (connectionState == ConnectionState.CONNECTED && serverInfo != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiniMetricChip(
                            label = stringResource(R.string.connect_latency_fmt, serverInfo.latencyMs.toInt()),
                            accent = MintLinkColors.AccentPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        MiniMetricChip(
                            label = serverInfo.cpuTemp,
                            accent = MintLinkColors.SemanticSuccess,
                            modifier = Modifier.weight(1f)
                        )
                        MiniMetricChip(
                            label = serverInfo.uptime,
                            accent = MintLinkColors.TextSecondary,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (connectionState == ConnectionState.ERROR && !lastError.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = lastError,
                        color = MintLinkColors.SemanticDanger,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    val isLiveOrSyncing = connectionState == ConnectionState.CONNECTED ||
                        connectionState == ConnectionState.CONNECTING

                    GradientActionButton(
                        text = stringResource(
                            if (isLiveOrSyncing) R.string.action_disconnect else R.string.action_connect
                        ),
                        onClick = { if (isLiveOrSyncing) onDisconnect() else onConnect() },
                        enabled = isLiveOrSyncing || config.isConfigured,
                        danger = isLiveOrSyncing,
                        icon = if (isLiveOrSyncing) Icons.Rounded.LinkOff else Icons.Rounded.Link,
                        modifier = Modifier.weight(1f)
                    )

                    TonalOutlineButton(
                        text = stringResource(R.string.action_scan_qr),
                        onClick = onScanQr,
                        icon = Icons.Rounded.QrCodeScanner,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Tetapan Manual (Progressive Disclosure Auto-Lipat)
        item {
            CollapsibleTonalCard(
                title = stringResource(R.string.connect_manual_config),
                badgeText = stringResource(
                    if (config.isConfigured) R.string.status_ready else R.string.status_pending
                ),
                badgeColor = if (config.isConfigured) MintLinkColors.SemanticSuccess else MintLinkColors.SemanticWarning,
                expanded = manualExpanded,
                onToggleExpand = { manualExpanded = !manualExpanded },
                accentColor = if (manualExpanded) MintLinkColors.AccentPrimary else null
            ) {
                MintLinkTextField(
                    value = hostInput,
                    onValueChange = { hostInput = it },
                    label = stringResource(R.string.connect_host_label),
                    placeholder = stringResource(R.string.connect_host_hint),
                    keyboardType = KeyboardType.Uri
                )
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    MintLinkTextField(
                        value = portInput,
                        onValueChange = { portInput = it.filter { ch -> ch.isDigit() }.take(5) },
                        label = stringResource(R.string.connect_port_label),
                        placeholder = "8765",
                        keyboardType = KeyboardType.Number,
                        modifier = Modifier.weight(0.36f)
                    )
                    MintLinkTextField(
                        value = tokenInput,
                        onValueChange = { tokenInput = it },
                        label = stringResource(R.string.connect_token_label),
                        placeholder = stringResource(R.string.connect_token_hint),
                        trailingContent = {
                            InfoHelpIconButton(
                                title = stringResource(R.string.connect_help_token_title),
                                description = stringResource(R.string.connect_help_token_body)
                            )
                        },
                        modifier = Modifier.weight(0.64f)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                GradientActionButton(
                    text = stringResource(R.string.action_save),
                    onClick = {
                        onSaveAndConnect(hostInput, portInput, tokenInput)
                        manualExpanded = false
                    },
                    enabled = hostInput.isNotBlank() && tokenInput.isNotBlank(),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // Aktiviti Hari Ini (Ringkasan Harian - sejarah lama di Arkib)
        item {
            TonalDarkCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = stringResource(R.string.connect_today_title),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    StatusPillBadge(
                        text = todayHistory.size.toString(),
                        accentColor = if (todayHistory.isEmpty()) MintLinkColors.TextSecondary else MintLinkColors.AccentPrimary
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                if (todayHistory.isEmpty()) {
                    Text(
                        text = stringResource(R.string.connect_today_empty),
                        style = MaterialTheme.typography.bodySmall
                    )
                } else {
                    todayHistory.take(5).forEachIndexed { index, record ->
                        if (index > 0) TonalDivider()
                        CompactHistoryRow(
                            record = record,
                            onCopy = onCopyText,
                            onOpenFile = onOpenFile
                        )
                    }
                }
            }
        }
    }

    if (showArchiveDialog) {
        ArchiveHistoryDialog(
            history = history,
            onDismiss = { showArchiveDialog = false },
            onCopy = onCopyText,
            onOpenFile = onOpenFile,
            onClear = {
                onClearHistory()
                showArchiveDialog = false
            }
        )
    }
}

@Composable
private fun MiniMetricChip(
    label: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MintLinkColors.SurfaceVariant)
            .border(1.dp, MintLinkColors.Outline, RoundedCornerShape(10.dp))
            .padding(horizontal = 8.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = accent,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun CompactHistoryRow(
    record: TransferRecord,
    onCopy: (String) -> Unit,
    onOpenFile: (String) -> Unit
) {
    val timeStr = remember(record.timestampMs) {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(record.timestampMs))
    }
    val dirLabel = stringResource(
        if (record.direction == TransferDirection.SENT) R.string.transfer_dir_sent else R.string.transfer_dir_received
    )
    val accent = when {
        !record.success -> MintLinkColors.SemanticDanger
        record.direction == TransferDirection.RECEIVED -> MintLinkColors.SemanticSuccess
        else -> MintLinkColors.AccentPrimary
    }
    val icon = when (record.type) {
        TransferType.COMMAND -> Icons.Rounded.Terminal
        TransferType.FILE -> Icons.Rounded.Description
        else -> Icons.Rounded.ContentCopy
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(accent.copy(alpha = 0.14f)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(18.dp)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = record.title.ifBlank { record.type.name },
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "$dirLabel • $timeStr • ${record.preview}",
                style = MaterialTheme.typography.bodySmall,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (record.type == TransferType.FILE && !record.filePath.isNullOrBlank()) {
            IconButton(onClick = { onOpenFile(record.filePath) }, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.OpenInNew,
                    contentDescription = stringResource(R.string.action_open),
                    tint = MintLinkColors.AccentPrimary,
                    modifier = Modifier.size(18.dp)
                )
            }
        } else if (record.preview.isNotBlank()) {
            IconButton(onClick = { onCopy(record.preview) }, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Rounded.ContentCopy,
                    contentDescription = stringResource(R.string.action_copy),
                    tint = MintLinkColors.TextSecondary,
                    modifier = Modifier.size(17.dp)
                )
            }
        }
    }
}

@Composable
private fun ArchiveHistoryDialog(
    history: List<TransferRecord>,
    onDismiss: () -> Unit,
    onCopy: (String) -> Unit,
    onOpenFile: (String) -> Unit,
    onClear: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val shape = RoundedCornerShape(18.dp)
        Column(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .heightIn(max = 520.dp)
                .clip(shape)
                .background(Brush.verticalGradient(listOf(MintLinkColors.SurfaceVariant, MintLinkColors.Surface)))
                .border(1.dp, MintLinkColors.AccentPrimary.copy(alpha = 0.45f), shape)
                .padding(16.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.connect_history_title),
                    style = MaterialTheme.typography.titleLarge,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (history.isNotEmpty()) {
                        IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteOutline,
                                contentDescription = stringResource(R.string.action_clear),
                                tint = MintLinkColors.SemanticDanger,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                    IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = stringResource(R.string.action_close),
                            tint = MintLinkColors.TextSecondary,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            TonalDivider()
            if (history.isEmpty()) {
                Text(
                    text = stringResource(R.string.connect_today_empty),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 18.dp)
                )
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    items(history, key = { it.id }) { item ->
                        CompactHistoryRow(record = item, onCopy = onCopy, onOpenFile = onOpenFile)
                    }
                }
            }
        }
    }
}

@Composable
fun MintLinkTextField(
    value: String,
    onValueChange: (String) -> Unit,
    label: String,
    placeholder: String,
    modifier: Modifier = Modifier,
    singleLine: Boolean = true,
    maxLines: Int = 1,
    keyboardType: KeyboardType = KeyboardType.Text,
    trailingContent: (@Composable () -> Unit)? = null
) {
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        modifier = modifier.fillMaxWidth(),
        singleLine = singleLine,
        maxLines = maxLines,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        label = {
            Text(
                text = label,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        placeholder = {
            Text(
                text = placeholder,
                color = MintLinkColors.TextSecondary.copy(alpha = 0.65f),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        trailingIcon = trailingContent,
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
}
