package com.muzrc.mintlink.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.muzrc.mintlink.R
import com.muzrc.mintlink.data.ConnectionState
import com.muzrc.mintlink.data.TransferRecord
import com.muzrc.mintlink.data.TransferType
import com.muzrc.mintlink.ui.components.GradientActionButton
import com.muzrc.mintlink.ui.components.SegmentedPillRow
import com.muzrc.mintlink.ui.components.StatusPillBadge
import com.muzrc.mintlink.ui.components.TonalDarkCard
import com.muzrc.mintlink.ui.components.TonalOutlineButton
import com.muzrc.mintlink.ui.theme.MintLinkColors

@Composable
fun TransferScreen(
    connectionState: ConnectionState,
    isConfigured: Boolean,
    isUploading: Boolean,
    uploadProgress: Int,
    isSendingText: Boolean,
    history: List<TransferRecord>,
    onSendText: (String, () -> Unit) -> Unit,
    onPickFile: () -> Unit,
    onCopyText: (String) -> Unit,
    onOpenFile: (String) -> Unit
) {
    var noteInput by rememberSaveable { mutableStateOf("") }
    var filterIndex by rememberSaveable { mutableIntStateOf(0) }

    val transferItems = remember(history, filterIndex) {
        val base = history.filter { it.type == TransferType.FILE || it.type == TransferType.TEXT }
        when (filterIndex) {
            1 -> base.filter { it.type == TransferType.FILE }
            2 -> base.filter { it.type == TransferType.TEXT }
            else -> base
        }
    }

    val isOnline = connectionState == ConnectionState.CONNECTED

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
                    text = stringResource(R.string.transfer_title),
                    style = MaterialTheme.typography.headlineMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                StatusPillBadge(
                    text = stringResource(if (isOnline) R.string.status_live else R.string.status_offline),
                    accentColor = if (isOnline) MintLinkColors.SemanticSuccess else MintLinkColors.TextSecondary,
                    pulsing = isOnline
                )
            }
        }

        // Kad Hantar Teks & Fail
        item {
            TonalDarkCard(accentColor = if (isOnline) MintLinkColors.AccentPrimary else null) {
                MintLinkTextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    label = stringResource(R.string.transfer_filter_text),
                    placeholder = stringResource(R.string.transfer_note_hint),
                    singleLine = false,
                    maxLines = 4
                )

                AnimatedVisibility(visible = isUploading) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.transfer_uploading),
                            style = MaterialTheme.typography.bodySmall,
                            color = MintLinkColors.AccentPrimary
                        )
                        Text(
                            text = "$uploadProgress%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MintLinkColors.AccentPrimary
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    LinearProgressIndicator(
                        progress = { (uploadProgress / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(6.dp)
                            .clip(RoundedCornerShape(50)),
                        color = MintLinkColors.AccentPrimary,
                        trackColor = MintLinkColors.SurfaceVariant
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    GradientActionButton(
                        text = stringResource(R.string.action_send),
                        onClick = { onSendText(noteInput) { noteInput = "" } },
                        enabled = isConfigured && noteInput.isNotBlank() && !isSendingText,
                        loading = isSendingText,
                        icon = Icons.Rounded.Send,
                        modifier = Modifier.weight(1f)
                    )
                    TonalOutlineButton(
                        text = stringResource(R.string.transfer_send_file),
                        onClick = onPickFile,
                        enabled = isConfigured && !isUploading,
                        icon = Icons.Rounded.AttachFile,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Penapis Pantas (SegmentedPillRow)
        item {
            SegmentedPillRow(
                options = listOf(
                    stringResource(R.string.transfer_filter_all),
                    stringResource(R.string.transfer_filter_files),
                    stringResource(R.string.transfer_filter_text)
                ),
                selectedIndex = filterIndex,
                onSelect = { filterIndex = it }
            )
        }

        if (transferItems.isEmpty()) {
            item {
                TonalDarkCard {
                    Text(
                        text = stringResource(R.string.transfer_empty),
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }
        } else {
            items(transferItems, key = { it.id }) { item ->
                TonalDarkCard(contentPadding = PaddingValues(12.dp)) {
                    CompactHistoryRow(
                        record = item,
                        onCopy = onCopyText,
                        onOpenFile = onOpenFile
                    )
                }
            }
        }
    }
}
