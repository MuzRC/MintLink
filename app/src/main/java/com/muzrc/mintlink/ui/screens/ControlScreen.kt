package com.muzrc.mintlink.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeDown
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CloudDownload
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muzrc.mintlink.R
import com.muzrc.mintlink.data.CommandResult
import com.muzrc.mintlink.data.ConnectionState
import com.muzrc.mintlink.data.MintLinkConfig
import com.muzrc.mintlink.ui.components.GradientActionButton
import com.muzrc.mintlink.ui.components.InfoHelpIconButton
import com.muzrc.mintlink.ui.components.MinimalSwitchRow
import com.muzrc.mintlink.ui.components.StatusPillBadge
import com.muzrc.mintlink.ui.components.TonalDarkCard
import com.muzrc.mintlink.ui.components.TonalDivider
import com.muzrc.mintlink.ui.components.TonalOutlineButton
import com.muzrc.mintlink.ui.theme.MintLinkColors

@Composable
fun ControlScreen(
    config: MintLinkConfig,
    connectionState: ConnectionState,
    latestClipboard: String,
    isRunningCommand: Boolean,
    lastCommandResult: CommandResult?,
    onSetBackgroundSync: (Boolean) -> Unit,
    onSetAutoPush: (Boolean) -> Unit,
    onSetAutoPull: (Boolean) -> Unit,
    onPullClipboard: () -> Unit,
    onPushClipboard: () -> Unit,
    onQuickAction: (String) -> Unit,
    onRunCommand: (String) -> Unit,
    onCopyText: (String) -> Unit
) {
    var cmdInput by rememberSaveable { mutableStateOf("") }
    val isLive = connectionState == ConnectionState.CONNECTED

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MintLinkColors.Background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = stringResource(R.string.control_title),
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                StatusPillBadge(
                    text = stringResource(if (isLive) R.string.status_live else R.string.status_offline),
                    accentColor = if (isLive) MintLinkColors.SemanticSuccess else MintLinkColors.TextSecondary,
                    pulsing = isLive
                )
            }
        }

        // Kad Sync Papan Keratan (Suis induk sebaris tajuk + Progressive Disclosure)
        item {
            TonalDarkCard(accentColor = if (config.backgroundSync) MintLinkColors.AccentPrimary else null) {
                MinimalSwitchRow(
                    title = stringResource(R.string.control_clipboard_title),
                    subtitle = stringResource(R.string.control_clipboard_sub),
                    checked = config.backgroundSync,
                    onCheckedChange = onSetBackgroundSync,
                    helpTitle = stringResource(R.string.control_help_ws_title),
                    helpBody = stringResource(R.string.control_help_ws_body)
                )

                AnimatedVisibility(visible = config.backgroundSync) {
                    Column {
                        TonalDivider()
                        MinimalSwitchRow(
                            title = stringResource(R.string.control_clipboard_auto_push),
                            checked = config.clipboardAutoPush,
                            onCheckedChange = onSetAutoPush
                        )
                        MinimalSwitchRow(
                            title = stringResource(R.string.control_clipboard_auto_pull),
                            checked = config.clipboardAutoPull,
                            onCheckedChange = onSetAutoPull
                        )
                    }
                }

                TonalDivider()
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(MintLinkColors.Background)
                        .border(1.dp, MintLinkColors.Outline, RoundedCornerShape(10.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp)
                ) {
                    Text(
                        text = if (latestClipboard.isBlank()) {
                            stringResource(R.string.control_clipboard_empty)
                        } else {
                            stringResource(R.string.control_clipboard_last, latestClipboard)
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = if (latestClipboard.isBlank()) MintLinkColors.TextSecondary else MintLinkColors.TextPrimary,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TonalOutlineButton(
                        text = stringResource(R.string.action_pull),
                        onClick = onPullClipboard,
                        enabled = config.isConfigured,
                        icon = Icons.Rounded.CloudDownload,
                        modifier = Modifier.weight(1f)
                    )
                    GradientActionButton(
                        text = stringResource(R.string.action_push),
                        onClick = onPushClipboard,
                        enabled = config.isConfigured,
                        icon = Icons.Rounded.CloudUpload,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Tindakan Pantas Laptop (Grid 2x3 mesra ibu jari)
        item {
            TonalDarkCard {
                Text(
                    text = stringResource(R.string.control_quick_actions),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickActionTile(
                        label = stringResource(R.string.control_act_vol_down),
                        icon = Icons.AutoMirrored.Rounded.VolumeDown,
                        accent = MintLinkColors.AccentPrimary,
                        enabled = config.isConfigured,
                        onClick = { onQuickAction("vol_down") },
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        label = stringResource(R.string.control_act_mute),
                        icon = Icons.AutoMirrored.Rounded.VolumeOff,
                        accent = MintLinkColors.SemanticWarning,
                        enabled = config.isConfigured,
                        onClick = { onQuickAction("mute") },
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        label = stringResource(R.string.control_act_vol_up),
                        icon = Icons.AutoMirrored.Rounded.VolumeUp,
                        accent = MintLinkColors.AccentPrimary,
                        enabled = config.isConfigured,
                        onClick = { onQuickAction("vol_up") },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuickActionTile(
                        label = stringResource(R.string.control_act_media),
                        icon = Icons.Rounded.PlayArrow,
                        accent = MintLinkColors.SemanticSuccess,
                        enabled = config.isConfigured,
                        onClick = { onQuickAction("media_play_pause") },
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        label = stringResource(R.string.control_act_lock),
                        icon = Icons.Rounded.Lock,
                        accent = MintLinkColors.SemanticWarning,
                        enabled = config.isConfigured,
                        onClick = { onQuickAction("lock") },
                        modifier = Modifier.weight(1f)
                    )
                    QuickActionTile(
                        label = stringResource(R.string.control_act_suspend),
                        icon = Icons.Rounded.Bedtime,
                        accent = MintLinkColors.SemanticDanger,
                        enabled = config.isConfigured,
                        onClick = { onQuickAction("suspend") },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Terminal Linux Mint / ADB Jauh
        item {
            TonalDarkCard {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = stringResource(R.string.control_terminal_title),
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    InfoHelpIconButton(
                        title = stringResource(R.string.control_help_cmd_title),
                        description = stringResource(R.string.control_help_cmd_body)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                // Preset pantas Linux Mint / ADB
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PresetChip(
                        text = stringResource(R.string.control_preset_sys),
                        onClick = {
                            cmdInput = "uname -sr && uptime -p"
                            onRunCommand(cmdInput)
                        },
                        enabled = config.isConfigured && !isRunningCommand,
                        modifier = Modifier.weight(1f)
                    )
                    PresetChip(
                        text = stringResource(R.string.control_preset_adb),
                        onClick = {
                            cmdInput = "adb devices -l"
                            onRunCommand(cmdInput)
                        },
                        enabled = config.isConfigured && !isRunningCommand,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PresetChip(
                        text = stringResource(R.string.control_preset_ip),
                        onClick = {
                            cmdInput = "hostname -I"
                            onRunCommand(cmdInput)
                        },
                        enabled = config.isConfigured && !isRunningCommand,
                        modifier = Modifier.weight(1f)
                    )
                    PresetChip(
                        text = stringResource(R.string.control_preset_temp),
                        onClick = {
                            cmdInput = "sensors"
                            onRunCommand(cmdInput)
                        },
                        enabled = config.isConfigured && !isRunningCommand,
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MintLinkTextField(
                        value = cmdInput,
                        onValueChange = { cmdInput = it },
                        label = stringResource(R.string.control_terminal_title),
                        placeholder = stringResource(R.string.control_terminal_hint),
                        modifier = Modifier.weight(1f)
                    )
                    GradientActionButton(
                        text = stringResource(R.string.action_run),
                        onClick = { onRunCommand(cmdInput) },
                        enabled = config.isConfigured && cmdInput.isNotBlank() && !isRunningCommand,
                        loading = isRunningCommand,
                        icon = Icons.Rounded.Terminal
                    )
                }

                if (lastCommandResult != null) {
                    Spacer(modifier = Modifier.height(12.dp))
                    val combinedOutput = buildString {
                        if (lastCommandResult.stdout.isNotBlank()) append(lastCommandResult.stdout.trim())
                        if (lastCommandResult.stderr.isNotBlank()) {
                            if (isNotEmpty()) append('\n')
                            append(lastCommandResult.stderr.trim())
                        }
                        if (isEmpty()) append("(exit ${lastCommandResult.exitCode})")
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MintLinkColors.Background)
                            .border(
                                1.dp,
                                if (lastCommandResult.exitCode == 0) MintLinkColors.Outline else MintLinkColors.SemanticDanger.copy(alpha = 0.5f),
                                RoundedCornerShape(12.dp)
                            )
                            .padding(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "$ ${lastCommandResult.command}",
                                color = MintLinkColors.AccentPrimary,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = { onCopyText(combinedOutput) },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.ContentCopy,
                                    contentDescription = stringResource(R.string.action_copy),
                                    tint = MintLinkColors.TextSecondary,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = combinedOutput,
                            color = if (lastCommandResult.exitCode == 0) MintLinkColors.TextPrimary else MintLinkColors.SemanticDanger,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    accent: Color,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(12.dp)
    val effectiveColor = if (enabled) accent else MintLinkColors.TextSecondary
    Column(
        modifier = modifier
            .clip(shape)
            .background(if (enabled) accent.copy(alpha = 0.10f) else MintLinkColors.Surface)
            .border(1.dp, if (enabled) accent.copy(alpha = 0.35f) else MintLinkColors.Outline, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 12.dp, horizontal = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = effectiveColor,
            modifier = Modifier.size(20.dp)
        )
        Text(
            text = label,
            color = if (enabled) MintLinkColors.TextPrimary else MintLinkColors.TextSecondary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PresetChip(
    text: String,
    onClick: () -> Unit,
    enabled: Boolean,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(10.dp)
    Box(
        modifier = modifier
            .clip(shape)
            .background(MintLinkColors.SurfaceVariant)
            .border(1.dp, MintLinkColors.Outline, shape)
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            color = if (enabled) MintLinkColors.AccentPrimary else MintLinkColors.TextSecondary,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
