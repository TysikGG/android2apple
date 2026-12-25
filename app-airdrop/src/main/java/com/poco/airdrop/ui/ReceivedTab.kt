package com.poco.airdrop.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.MoveToInbox
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.poco.airdrop.PocoAirDropBackend
import com.poco.airdrop.ReceivedFileItem
import com.poco.airdrop.formatFileSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ReceivedTab(
    files: List<ReceivedFileItem>,
    hasStorageAccess: Boolean,
    onRequestStorageAccess: () -> Unit,
    onRefresh: () -> Unit,
    onCopyLegacy: () -> Unit,
    onOpenFile: (ReceivedFileItem) -> Unit,
    onShareFile: (ReceivedFileItem) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val legacyCount = files.count { it.isLegacyInbox }
    val dateFmt = remember { SimpleDateFormat("dd.MM · HH:mm", Locale.getDefault()) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Полученные файлы", style = MaterialTheme.typography.titleMedium)
                    Text(
                        text = "Download/AirDrop",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                }
                IconButton(onClick = onRefresh) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Обновить", tint = colors.primary)
                }
            }
        }

        if (!hasStorageAccess) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.primaryContainer),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = "Выдайте доступ к файлам для быстрого просмотра и превью.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onPrimaryContainer,
                        )
                        Button(
                            onClick = onRequestStorageAccess,
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Text("Выдать доступ")
                        }
                    }
                }
            }
        }

        if (legacyCount > 0) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.tertiaryContainer),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.MoveToInbox, contentDescription = null, tint = colors.tertiary)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "В старой папке inbox: $legacyCount",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onTertiaryContainer,
                            )
                            Text(
                                text = PocoAirDropBackend.LEGACY_INBOX_DIR,
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onTertiaryContainer.copy(alpha = 0.8f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Spacer(Modifier.width(8.dp))
                        FilledTonalButton(
                            onClick = onCopyLegacy,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = colors.tertiary,
                                contentColor = colors.onTertiary,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        ) {
                            Text("Перенести", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        if (files.isEmpty()) {
            item {
                SectionCard {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 32.dp, horizontal = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Surface(
                            modifier = Modifier.size(64.dp),
                            shape = CircleShape,
                            color = colors.surfaceContainerHigh,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.FolderOpen,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier.size(30.dp),
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Text("Пока пусто", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Отправьте фото или файл с iPhone или Mac на «POCO-X3-NFC».",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        } else {
            items(files, key = { it.path }) { item ->
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.surfaceContainer),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenFile(item) },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        FileThumbnail(item)
                        Spacer(Modifier.width(12.dp))
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(3.dp),
                        ) {
                            Text(
                                text = item.name,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = buildString {
                                    append(formatFileSize(item.sizeBytes))
                                    if (item.modifiedMs > 0L) {
                                        append(" · ")
                                        append(dateFmt.format(Date(item.modifiedMs)))
                                    }
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            if (item.sender != null || item.isLegacyInbox) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    item.sender?.let {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = colors.primaryContainer,
                                        ) {
                                            Text(
                                                text = it,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.onPrimaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    if (item.isLegacyInbox) {
                                        Surface(
                                            shape = RoundedCornerShape(8.dp),
                                            color = colors.tertiaryContainer,
                                        ) {
                                            Text(
                                                text = "старый inbox",
                                                style = MaterialTheme.typography.labelSmall,
                                                color = colors.onTertiaryContainer,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        if (!item.isLegacyInbox) {
                            IconButton(onClick = { onShareFile(item) }) {
                                Icon(
                                    Icons.Rounded.Share,
                                    contentDescription = "Поделиться",
                                    tint = colors.onSurfaceVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(8.dp)) }
    }
}

@Composable
private fun FileThumbnail(item: ReceivedFileItem) {
    val colors = MaterialTheme.colorScheme
    var bitmap by remember(item.path, item.isReadableDirect) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(item.path, item.isReadableDirect) {
        if (item.isImage && item.isReadableDirect) {
            bitmap = withContext(Dispatchers.IO) {
                runCatching { decodeSampledBitmap(item.path, 160, 160) }.getOrNull()
            }
        }
    }

    Surface(
        modifier = Modifier
            .size(56.dp)
            .clip(RoundedCornerShape(14.dp)),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainerHigh,
    ) {
        val bmp = bitmap
        if (bmp != null) {
            Image(
                bitmap = bmp.asImageBitmap(),
                contentDescription = item.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = when {
                        item.isImage -> Icons.Rounded.Image
                        item.isVideo -> Icons.Rounded.VideoFile
                        else -> Icons.Rounded.Description
                    },
                    contentDescription = null,
                    tint = colors.primary,
                )
            }
        }
    }
}

private fun decodeSampledBitmap(path: String, reqWidth: Int, reqHeight: Int): Bitmap? {
    val file = File(path)
    if (!file.canRead()) return null
    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, opts)
    var inSample = 1
    if (opts.outHeight > reqHeight || opts.outWidth > reqWidth) {
        val halfH = opts.outHeight / 2
        val halfW = opts.outWidth / 2
        while (halfH / inSample >= reqHeight && halfW / inSample >= reqWidth) {
            inSample *= 2
        }
    }
    return BitmapFactory.decodeFile(
        path,
        BitmapFactory.Options().apply { inSampleSize = inSample },
    )
}
