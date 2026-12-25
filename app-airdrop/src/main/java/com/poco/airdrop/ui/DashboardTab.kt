package com.poco.airdrop.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.PhoneIphone
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Radar
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poco.airdrop.AmsduMode
import com.poco.airdrop.AwdlPeer
import com.poco.airdrop.BleWakeState
import com.poco.airdrop.BrowseResponder
import com.poco.airdrop.PocoAirDropBackend
import com.poco.airdrop.SystemStatus
import com.poco.airdrop.TurboProfile

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DashboardTab(
    status: SystemStatus,
    bleState: BleWakeState,
    bleEnabled: Boolean,
    isBusy: Boolean,
    selectedChannel: Int,
    selectedRate: Int,
    selectedTurbo: TurboProfile,
    selectedAmsdu: AmsduMode,
    isBrowsing: Boolean,
    browseResults: List<BrowseResponder>,
    browseOutput: String,
    actionMessage: String?,
    onSelectChannel: (Int) -> Unit,
    onSelectRate: (Int) -> Unit,
    onSelectTurbo: (TurboProfile) -> Unit,
    onSelectAmsdu: (AmsduMode) -> Unit,
    onToggleService: () -> Unit,
    onToggleBle: (Boolean) -> Unit,
    onRefresh: () -> Unit,
    onBrowse: () -> Unit,
    onSendToPeer: (AwdlPeer) -> Unit,
    onRequestBlePermission: () -> Unit,
) {
    // Keep developer and diagnostic controls collapsed by default for a clean overview
    var showDevSettings by remember { mutableStateOf(false) }
    var showLogs by remember { mutableStateOf(false) }
    var showTelemetry by remember { mutableStateOf(false) }

    val colors = MaterialTheme.colorScheme
    val running = status.isRunning
    val bleActive = bleState == BleWakeState.ACTIVE_LOW_POWER || bleState == BleWakeState.ACTIVE_HIGH_POWER

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Primary status hero card
        item {
            Card(
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(
                    containerColor = if (running) colors.primaryContainer else colors.surfaceContainerHigh,
                ),
                modifier = Modifier.animateContentSize(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            modifier = Modifier.size(52.dp),
                            shape = CircleShape,
                            color = if (running) colors.primary else colors.surfaceContainerHighest,
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.WifiTethering,
                                    contentDescription = null,
                                    tint = if (running) colors.onPrimary else colors.onSurfaceVariant,
                                    modifier = Modifier.size(28.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = when {
                                    !status.rootAvailable -> "Нет root-доступа"
                                    !status.kernel.sysfsPresent -> "Ядро AWDL не загружено"
                                    running -> "AirDrop активен"
                                    else -> "AirDrop выключен"
                                },
                                style = MaterialTheme.typography.titleLarge,
                                color = if (running) colors.onPrimaryContainer else colors.onSurface,
                            )
                            Text(
                                text = when {
                                    !status.kernel.sysfsPresent -> "Нужно RAM-ядро surya AWDL"
                                    running -> "Канал ${status.kernel.channel} · ${status.kernel.rateMbps} Мбит/с · ${status.peers.size} устр."
                                    else -> "Обычный Wi-Fi работает"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = (if (running) colors.onPrimaryContainer else colors.onSurfaceVariant)
                                    .copy(alpha = 0.85f),
                            )
                        }
                        IconButton(onClick = onRefresh) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = "Обновить",
                                tint = if (running) colors.onPrimaryContainer else colors.onSurfaceVariant,
                            )
                        }
                    }

                    Button(
                        onClick = onToggleService,
                        enabled = !isBusy && status.rootAvailable && status.kernel.sysfsPresent,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (running) colors.surfaceContainerHighest else colors.primary,
                            contentColor = if (running) colors.onSurface else colors.onPrimary,
                        ),
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = if (running) colors.onSurface else colors.onPrimary,
                            )
                            Spacer(Modifier.width(10.dp))
                            Text("Выполняется…")
                        } else {
                            Icon(
                                imageVector = if (running) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(if (running) "Остановить и вернуть Wi-Fi" else "Запустить AirDrop")
                        }
                    }

                    if (!actionMessage.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = colors.surfaceContainerLowest.copy(alpha = 0.35f),
                        ) {
                            Text(
                                text = actionMessage,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (running) colors.onPrimaryContainer else colors.onSurface,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }

        // System warning banner only when prerequisites are missing
        if (!status.rootAvailable || !status.kernel.sysfsPresent || !status.owlyBinaryPresent) {
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = colors.errorContainer),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.Warning, contentDescription = null, tint = colors.error)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = when {
                                !status.rootAvailable -> status.error ?: "Предоставьте root-доступ (Magisk)."
                                !status.kernel.sysfsPresent -> "Не найден интерфейс /sys/module/wlan/parameters/awdl_status."
                                else -> "Не найден бинарник ${PocoAirDropBackend.OWLY_BIN}."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onErrorContainer,
                        )
                    }
                }
            }
        }

        // BLE discovery toggle card
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Surface(
                        modifier = Modifier.size(42.dp),
                        shape = CircleShape,
                        color = if (bleActive) colors.secondaryContainer else colors.surfaceContainerHighest,
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Bluetooth,
                                contentDescription = null,
                                tint = if (bleActive) colors.secondary else colors.primary,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("BLE-маячок Apple", style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = if (bleActive) bleState.label else "Будит AirDrop на iPhone и Mac",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (bleActive) colors.secondary else colors.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = bleEnabled,
                        onCheckedChange = onToggleBle,
                    )
                }
                if (bleState == BleWakeState.NO_PERMISSION) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedButton(
                        onClick = onRequestBlePermission,
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text("Выдать разрешение Bluetooth")
                    }
                }
            }
        }

        // Nearby devices card
        item {
            SectionCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.Radar,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(20.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Устройства рядом",
                            style = MaterialTheme.typography.titleMedium,
                        )
                        if (status.peers.isNotEmpty()) {
                            Spacer(Modifier.width(6.dp))
                            Surface(
                                shape = CircleShape,
                                color = colors.primaryContainer,
                            ) {
                                Text(
                                    text = "${status.peers.size}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onPrimaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                    }
                    FilledTonalButton(
                        onClick = onBrowse,
                        enabled = running && !isBrowsing,
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (isBrowsing) {
                            CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(6.dp))
                            Text("Поиск…", style = MaterialTheme.typography.labelMedium)
                        } else {
                            Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Найти", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (status.peers.isEmpty()) {
                    Text(
                        text = if (running) {
                            "Устройства пока не найдены. Разблокируйте iPhone или Mac рядом."
                        } else {
                            "Запустите AirDrop, чтобы увидеть устройства Apple поблизости."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                    )
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        status.peers.forEach { peer ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = colors.surfaceContainerHigh,
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onSendToPeer(peer) }
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Surface(
                                        modifier = Modifier.size(38.dp),
                                        shape = CircleShape,
                                        color = colors.primaryContainer,
                                    ) {
                                        Box(contentAlignment = Alignment.Center) {
                                            Icon(
                                                Icons.Rounded.PhoneIphone,
                                                contentDescription = null,
                                                tint = colors.onPrimaryContainer,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                    Spacer(Modifier.width(12.dp))
                                    Column(Modifier.weight(1f)) {
                                        Text(
                                            text = peer.displayTitle,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = buildString {
                                                append(peer.mac.takeLast(8))
                                                peer.rssi?.let { append(" · $it дБм") }
                                            },
                                            style = MaterialTheme.typography.labelSmall,
                                            color = colors.onSurfaceVariant,
                                            fontFamily = FontFamily.Monospace,
                                        )
                                    }
                                    FilledTonalIconButton(
                                        onClick = { onSendToPeer(peer) },
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = colors.primaryContainer,
                                            contentColor = colors.onPrimaryContainer,
                                        ),
                                    ) {
                                        Icon(
                                            Icons.AutoMirrored.Rounded.Send,
                                            contentDescription = "Отправить",
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                if (browseResults.isNotEmpty() || browseOutput.isNotBlank()) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = colors.surfaceContainerLowest,
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "Ответ /Discover",
                                style = MaterialTheme.typography.labelSmall,
                                color = colors.onSurfaceVariant,
                            )
                            Text(
                                text = if (browseResults.isNotEmpty()) {
                                    browseResults.joinToString("\n") { "• ${it.raw}" }
                                } else {
                                    browseOutput.take(350)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                fontFamily = FontFamily.Monospace,
                                color = if (browseResults.isNotEmpty()) colors.secondary else colors.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }

        // Collapsible advanced / developer settings
        item {
            SectionCard(modifier = Modifier.animateContentSize()) {
                ExpandableHeader(
                    icon = Icons.Rounded.Tune,
                    title = "Радио и разработка",
                    subtitle = "Ch $selectedChannel · $selectedRate Мбит/с · ${selectedTurbo.label} · A-MSDU ${selectedAmsdu.label}",
                    expanded = showDevSettings,
                    onToggle = { showDevSettings = !showDevSettings },
                )

                AnimatedVisibility(visible = showDevSettings) {
                    Column(
                        modifier = Modifier.padding(top = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        HorizontalDivider(color = colors.outlineVariant)

                        SettingGroup("Канал AWDL") {
                            listOf(6 to "Ch 6 · 2.4 ГГц", 44 to "Ch 44 · 5 ГГц").forEach { (ch, label) ->
                                FilterChip(
                                    selected = selectedChannel == ch,
                                    onClick = { onSelectChannel(ch) },
                                    label = { Text(label) },
                                )
                            }
                        }

                        SettingGroup("Битрейт TX (на лету)") {
                            listOf(6, 12, 24, 36, 54).forEach { rate ->
                                FilterChip(
                                    selected = status.kernel.rateMbps == rate || (!running && selectedRate == rate),
                                    onClick = { onSelectRate(rate) },
                                    label = { Text("$rate Мбит/с") },
                                )
                            }
                        }

                        SettingGroup("Профиль PHY / MIMO") {
                            TurboProfile.entries.forEach { profile ->
                                FilterChip(
                                    selected = selectedTurbo == profile,
                                    onClick = { onSelectTurbo(profile) },
                                    label = { Text(profile.label) },
                                )
                            }
                        }

                        SettingGroup("Агрегация A-MSDU") {
                            AmsduMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = selectedAmsdu == mode,
                                    onClick = { onSelectAmsdu(mode) },
                                    label = { Text(mode.label) },
                                )
                            }
                        }

                        HorizontalDivider(color = colors.outlineVariant)

                        // Nested collapsible kernel telemetry
                        ExpandableHeader(
                            icon = Icons.Rounded.Folder,
                            title = "Телеметрия ядра",
                            subtitle = "TX ${status.kernel.txCompleted} OK / ${status.kernel.txDropped} drop",
                            expanded = showTelemetry,
                            onToggle = { showTelemetry = !showTelemetry },
                            compact = true,
                        )
                        AnimatedVisibility(visible = showTelemetry) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surfaceContainerLowest,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    MetricRow("awdl0", status.awdlIpv6.ifBlank { "—" })
                                    MetricRow("owly standalone", status.standalonePid?.let { "PID $it" } ?: "выкл", status.standalonePid != null)
                                    MetricRow("owly receive", status.receivePid?.let { "PID $it" } ?: "выкл", status.receivePid != null)
                                    MetricRow("MAC awdl", status.kernel.mac.ifBlank { "—" })
                                    MetricRow("NDI / RX-фильтр", "vdev=${status.kernel.ndiVdev} · ${status.kernel.rxFilterOk.ifBlank { "—" }}")
                                    MetricRow(
                                        "TX (OK / дроп)",
                                        "${status.kernel.txCompleted} / ${status.kernel.txDropped}",
                                        status.kernel.txDropped == 0L && status.kernel.txCompleted > 0,
                                    )
                                    MetricRow("A-MSDU (${status.kernel.amsdu})", "${status.kernel.txAmsdu}")
                                    MetricRow("Папка приёма", PocoAirDropBackend.DOWNLOAD_DIR)
                                }
                            }
                        }

                        // Nested collapsible live logs
                        ExpandableHeader(
                            icon = Icons.Rounded.Terminal,
                            title = "Живые логи",
                            subtitle = "receive.log и STATS",
                            expanded = showLogs,
                            onToggle = { showLogs = !showLogs },
                            compact = true,
                        )
                        AnimatedVisibility(visible = showLogs) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.surfaceContainerLowest,
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Text("receive.log", style = MaterialTheme.typography.labelSmall, color = colors.primary)
                                    Text(
                                        text = status.receiveLogTail.joinToString("\n").ifBlank { "(пусто)" },
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                        color = colors.onSurface.copy(alpha = 0.85f),
                                    )
                                    if (status.lastStatsLine.isNotBlank()) {
                                        HorizontalDivider(color = colors.outlineVariant)
                                        Text("STATS", style = MaterialTheme.typography.labelSmall, color = colors.secondary)
                                        Text(
                                            text = status.lastStatsLine,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = 11.sp,
                                            lineHeight = 15.sp,
                                            color = colors.onSurface.copy(alpha = 0.85f),
                                        )
                                    }
                                }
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
internal fun SectionCard(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
        ) {
            content()
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SettingGroup(
    title: String,
    content: @Composable () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            content()
        }
    }
}

@Composable
private fun ExpandableHeader(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    compact: Boolean = false,
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable { onToggle() }
            .padding(vertical = if (compact) 4.dp else 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (compact) colors.onSurfaceVariant else colors.primary,
            modifier = Modifier.size(if (compact) 18.dp else 22.dp),
        )
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = if (compact) MaterialTheme.typography.bodyMedium else MaterialTheme.typography.titleMedium,
                fontWeight = if (compact) FontWeight.Medium else FontWeight.SemiBold,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Icon(
            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
        )
    }
}

@Composable
private fun MetricRow(label: String, value: String, highlightGreen: Boolean? = null) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant,
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.labelSmall,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            color = when (highlightGreen) {
                true -> colors.secondary
                false -> colors.tertiary
                null -> colors.onSurface
            },
        )
    }
}
