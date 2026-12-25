package com.poco.airdrop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poco.airdrop.AwdlPeer
import com.poco.airdrop.OutgoingTransfer
import com.poco.airdrop.TransferState
import com.poco.airdrop.formatFileSize
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SendTab(
    isRunning: Boolean,
    peers: List<AwdlPeer>,
    selectedTargetMac: String?,
    outgoing: List<OutgoingTransfer>,
    onSelectTargetMac: (String?) -> Unit,
    onPickFiles: () -> Unit,
    onSendUrl: (String) -> Unit,
    onClearHistory: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    var urlText by remember { mutableStateOf("") }
    val dateFmt = remember { SimpleDateFormat("dd.MM · HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Recipient & action card
        item {
            SectionCard {
                Text("Получатель", style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
                Spacer(Modifier.height(6.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    FilterChip(
                        selected = selectedTargetMac == null,
                        onClick = { onSelectTargetMac(null) },
                        label = { Text("Авто") },
                    )
                    peers.forEach { peer ->
                        FilterChip(
                            selected = selectedTargetMac == peer.mac,
                            onClick = { onSelectTargetMac(peer.mac) },
                            label = {
                                Text(
                                    text = peer.airDropName.ifBlank { peer.mac.takeLast(8) },
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            },
                        )
                    }
                }

                Spacer(Modifier.height(14.dp))

                Button(
                    onClick = onPickFiles,
                    enabled = isRunning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp),
                ) {
                    Icon(Icons.Rounded.AttachFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Выбрать фото или файл")
                }

                Spacer(Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    OutlinedTextField(
                        value = urlText,
                        onValueChange = { urlText = it },
                        placeholder = { Text("Отправить ссылку (https://…)") },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    )
                    FilledTonalIconButton(
                        onClick = {
                            val trimmed = urlText.trim()
                            if (trimmed.isNotEmpty()) {
                                onSendUrl(trimmed)
                                urlText = ""
                            }
                        },
                        enabled = isRunning && urlText.isNotBlank(),
                        modifier = Modifier.size(52.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer,
                        ),
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = "Отправить ссылку")
                    }
                }

                if (!isRunning) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = colors.tertiaryContainer,
                    ) {
                        Text(
                            text = "Сначала запустите AirDrop на вкладке «Обзор».",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onTertiaryContainer,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }
            }
        }

        // History header
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = if (outgoing.isEmpty()) "История" else "История (${outgoing.size})",
                    style = MaterialTheme.typography.titleMedium,
                )
                if (outgoing.isNotEmpty()) {
                    IconButton(onClick = onClearHistory) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Очистить историю",
                            tint = colors.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        if (outgoing.isEmpty()) {
            item {
                SectionCard {
                    Text(
                        text = "Здесь появится статус отправок.\nФайлы также можно отправлять через «Поделиться → AirDrop» из Галереи.",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
            }
        } else {
            items(outgoing, key = { it.id }) { item ->
                OutgoingTransferCard(item = item, dateFmt = dateFmt)
            }
        }

        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun OutgoingTransferCard(
    item: OutgoingTransfer,
    dateFmt: SimpleDateFormat,
) {
    val colors = MaterialTheme.colorScheme
    // Keep raw command output collapsed by default unless transfer failed
    var expanded by remember(item.id) { mutableStateOf(item.state == TransferState.FAILED) }

    val (badgeBg, badgeTint) = when (item.state) {
        TransferState.SENT -> colors.secondaryContainer to colors.secondary
        TransferState.FAILED -> colors.errorContainer to colors.error
        else -> colors.primaryContainer to colors.primary
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize()
            .then(
                if (item.detail.isNotBlank()) Modifier.clickable { expanded = !expanded } else Modifier,
            ),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = CircleShape,
                    color = badgeBg,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        when (item.state) {
                            TransferState.SENT -> Icon(Icons.Rounded.CheckCircle, null, tint = badgeTint)
                            TransferState.FAILED -> Icon(Icons.Rounded.ErrorOutline, null, tint = badgeTint)
                            else -> CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = badgeTint,
                                strokeWidth = 2.dp,
                            )
                        }
                    }
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = item.displayName,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = buildString {
                            append(item.state.label)
                            append(" · ")
                            append(item.targetLabel)
                            if (!item.isUrl && item.sizeBytes > 0) {
                                append(" · ")
                                append(formatFileSize(item.sizeBytes))
                            }
                            append(" · ")
                            append(dateFmt.format(Date(item.timestampMs)))
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = badgeTint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.detail.isNotBlank()) {
                    Icon(
                        imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                        contentDescription = null,
                        tint = colors.onSurfaceVariant,
                    )
                }
            }

            AnimatedVisibility(visible = expanded && item.detail.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = colors.surfaceContainerLowest,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                ) {
                    Text(
                        text = item.detail,
                        style = MaterialTheme.typography.labelSmall,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }
        }
    }
}
