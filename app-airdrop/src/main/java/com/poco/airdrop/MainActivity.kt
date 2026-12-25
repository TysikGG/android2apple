package com.poco.airdrop

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.FileProvider
import com.poco.airdrop.ui.AirDropBlue
import com.poco.airdrop.ui.CardBg
import com.poco.airdrop.ui.DashboardTab
import com.poco.airdrop.ui.PocoAirDropTheme
import com.poco.airdrop.ui.ReceivedTab
import com.poco.airdrop.ui.SendTab
import com.poco.airdrop.ui.SurfaceBg
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.File

class MainActivity : ComponentActivity() {
    private var pendingSharedUris = mutableStateOf<List<Uri>>(emptyList())
    private var pendingSharedText = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        handleIncomingIntent(intent)

        setContent {
            PocoAirDropTheme {
                PocoAirDropApp(
                    sharedUris = pendingSharedUris.value,
                    sharedText = pendingSharedText.value,
                    onConsumeShare = {
                        pendingSharedUris.value = emptyList()
                        pendingSharedText.value = null
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            Intent.ACTION_SEND -> {
                val stream = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableExtra(Intent.EXTRA_STREAM)
                }
                if (stream != null) {
                    pendingSharedUris.value = listOf(stream)
                } else {
                    val txt = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
                    if (!txt.isNullOrBlank()) pendingSharedText.value = txt
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                val list = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM, Uri::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getParcelableArrayListExtra(Intent.EXTRA_STREAM)
                }
                if (!list.isNullOrEmpty()) pendingSharedUris.value = list
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PocoAirDropApp(
    sharedUris: List<Uri>,
    sharedText: String?,
    onConsumeShare: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var tabIndex by remember { mutableIntStateOf(0) }
    var status by remember { mutableStateOf(SystemStatus()) }
    var received by remember { mutableStateOf<List<ReceivedFileItem>>(emptyList()) }
    var outgoing by remember { mutableStateOf(HistoryStore.loadOutgoing(context)) }
    var peerNames by remember {
        val loaded = HistoryStore.loadPeerNames(context).toMutableMap()
        outgoing.forEach { tr ->
            loaded.putAll(PocoAirDropBackend.extractPeerNamesFromText(tr.detail))
        }
        mutableStateOf(loaded.toMap())
    }
    var isBusy by remember { mutableStateOf(false) }
    var selectedChannel by remember { mutableIntStateOf(6) }
    var selectedRate by remember { mutableIntStateOf(24) }
    var selectedTurbo by remember { mutableStateOf(TurboProfile.OFDM) }
    var selectedAmsdu by remember { mutableStateOf(AmsduMode.OFF) }
    var selectedTargetMac by remember { mutableStateOf<String?>(null) }
    var bleEnabled by remember { mutableStateOf(AirDropBleWake.isDiscoverableEnabled()) }
    var isBrowsing by remember { mutableStateOf(false) }
    var browseResults by remember { mutableStateOf<List<BrowseResponder>>(emptyList()) }
    var browseOutput by remember { mutableStateOf("") }
    var actionMessage by remember { mutableStateOf<String?>(null) }
    var hasStorageAccess by remember { mutableStateOf(Environment.isExternalStorageManager()) }
    val sendMutex = remember { Mutex() }

    val bleState by AirDropBleWake.state.collectAsState()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        if (bleEnabled && AirDropBleWake.hasPermission(context)) {
            AirDropBleWake.setDiscoverableActive(context, true)
        }
    }

    fun requestBleAndNotifPermissions() {
        val perms = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                add(Manifest.permission.BLUETOOTH_ADVERTISE)
                add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                add(Manifest.permission.POST_NOTIFICATIONS)
                add(Manifest.permission.READ_MEDIA_IMAGES)
                add(Manifest.permission.READ_MEDIA_VIDEO)
            }
        }
        permissionLauncher.launch(perms.toTypedArray())
    }

    fun updateOutgoing(transform: (List<OutgoingTransfer>) -> List<OutgoingTransfer>) {
        outgoing = transform(outgoing)
        HistoryStore.saveOutgoing(context, outgoing)
    }

    fun mergePeerNames(incoming: Map<String, String>) {
        if (incoming.isEmpty()) return
        val updated = peerNames.toMutableMap()
        var changed = false
        incoming.forEach { (mac, name) ->
            val key = mac.lowercase().trim()
            val clean = PocoAirDropBackend.cleanAppleName(name)
            if (key.isNotEmpty() && clean.isNotEmpty() && updated[key] != clean) {
                updated[key] = clean
                changed = true
            }
        }
        if (changed) {
            peerNames = updated.toMap()
            HistoryStore.savePeerNames(context, peerNames)
        }
    }

    fun labelForTarget(targetMac: String?): String {
        if (targetMac.isNullOrBlank()) return "Авто (mDNS)"
        return peerNames[targetMac.lowercase()] ?: targetMac
    }

    suspend fun refreshAll() {
        hasStorageAccess = Environment.isExternalStorageManager()
        val s = PocoAirDropBackend.fetchStatus()
        mergePeerNames(s.discoveredPeerNames)
        val mergedNames = peerNames
        status = s.copy(
            peers = s.peers.map { p ->
                p.copy(airDropName = mergedNames[p.mac.lowercase()].orEmpty().ifBlank { p.airDropName })
            },
        )
        if (s.kernel.channel == 6 || s.kernel.channel == 44) {
            selectedChannel = s.kernel.channel
        }
        if (s.kernel.rateMbps > 0) {
            selectedRate = s.kernel.rateMbps
        }
        selectedTurbo = s.kernel.turboProfile
        selectedAmsdu = AmsduMode.fromInt(s.kernel.amsdu)
        received = PocoAirDropBackend.listReceivedFiles(context, s.senderByFile)
    }

    fun sendUris(uris: List<Uri>, targetMac: String?) {
        if (uris.isEmpty()) return
        tabIndex = 2
        val targetLabel = labelForTarget(targetMac)
        val entry = OutgoingTransfer(
            displayName = if (uris.size == 1) "Подготовка файла…" else "${uris.size} файлов",
            sizeBytes = 0L,
            targetLabel = targetLabel,
            state = TransferState.PREPARING,
        )
        updateOutgoing { listOf(entry) + it }

        scope.launch {
            val staged = mutableListOf<Pair<String, Long>>()
            for (u in uris) {
                PocoAirDropBackend.stageUriToOutbox(context, u)?.let { staged.add(it) }
            }
            if (staged.isEmpty()) {
                updateOutgoing { list ->
                    list.map {
                        if (it.id == entry.id) it.copy(state = TransferState.FAILED, detail = "Не удалось прочитать выбранный файл")
                        else it
                    }
                }
                return@launch
            }
            val totalSize = staged.sumOf { it.second }
            val label = if (staged.size == 1) staged[0].first.substringAfterLast('/') else "${staged.size} файлов"
            updateOutgoing { list ->
                list.map {
                    if (it.id == entry.id) it.copy(
                        displayName = label,
                        sizeBytes = totalSize,
                        state = TransferState.SENDING,
                        detail = "BLE-пробуждение (3.2 с)…",
                    ) else it
                }
            }

            val res = sendMutex.withLock {
                val paths = staged.map { it.first }
                // Stage 1: fast path — if receiver port 8770 is already open, send immediately (0s wake delay)
                val fastAttempt = if (status.isRunning) {
                    updateOutgoing { list ->
                        list.map {
                            if (it.id == entry.id) it.copy(
                                displayName = label,
                                sizeBytes = totalSize,
                                state = TransferState.SENDING,
                                detail = "Быстрая отправка на $targetLabel…",
                            ) else it
                        }
                    }
                    PocoAirDropBackend.sendFiles(paths = paths, targetMac = targetMac, seconds = 4)
                } else {
                    null
                }

                val fastOut = fastAttempt?.let { it.stdout + "\n" + it.stderr }.orEmpty()
                val needsWake = fastAttempt == null ||
                    fastOut.contains("didn't open its port", ignoreCase = true) ||
                    fastOut.contains("Connection refused", ignoreCase = true) ||
                    fastOut.contains("no AWDL peer", ignoreCase = true) ||
                    fastOut.contains("ENODEV", ignoreCase = true) ||
                    fastOut.contains("No such device", ignoreCase = true)

                if (!needsWake) {
                    fastAttempt
                } else {
                    // Stage 2: receiver port is asleep — pulse BLE v3+v2+v1 while wlan0 is down, re-arm carrier, and send
                    updateOutgoing { list ->
                        list.map {
                            if (it.id == entry.id) it.copy(
                                displayName = label,
                                sizeBytes = totalSize,
                                state = TransferState.SENDING,
                                detail = "BLE-пробуждение (3.0 с)…",
                            ) else it
                        }
                    }
                    AirDropBleWake.setShareActive(context, true)
                    PocoAirDropBackend.pauseWlanForBleWake()
                    delay(3000)
                    val resumeRes = PocoAirDropBackend.resumeWlanAfterBleWake(channel = selectedChannel, rateMbps = selectedRate)
                    if (resumeRes.code != 0) {
                        AirDropBleWake.setShareActive(context, false)
                        resumeRes
                    } else {
                        updateOutgoing { list ->
                            list.map {
                                if (it.id == entry.id) it.copy(
                                    detail = "Отправка через owly на $targetLabel…",
                                ) else it
                            }
                        }
                        val sendRes = PocoAirDropBackend.sendFiles(
                            paths = paths,
                            targetMac = targetMac,
                            seconds = 45,
                        )
                        AirDropBleWake.setShareActive(context, false)
                        sendRes
                    }
                }
            }

            val output = (res.stdout + if (res.stderr.isNotBlank()) "\n${res.stderr}" else "").trim()
            mergePeerNames(PocoAirDropBackend.extractPeerNamesFromText(output))
            val ok = res.code == 0 && !output.contains("no AWDL", ignoreCase = true)
            val hint = when {
                output.contains("doesn't list us", ignoreCase = true) ->
                    "\n\nПодсказка: включите на iPhone/Mac AirDrop → «Для всех на 10 минут»."
                output.contains("didn't open its port", ignoreCase = true) ||
                    output.contains("no AWDL peer answered", ignoreCase = true) ->
                    "\n\nПодсказка: разблокируйте iPhone/Mac и проверьте AirDrop → «Для всех на 10 минут» (Bluetooth в настройках должен быть Вкл.)."
                output.contains("declined", ignoreCase = true) ->
                    "\n\nПолучатель отклонил запрос или истёк таймаут принятия."
                else -> ""
            }
            updateOutgoing { list ->
                list.map {
                    if (it.id == entry.id) it.copy(
                        targetLabel = labelForTarget(targetMac),
                        state = if (ok) TransferState.SENT else TransferState.FAILED,
                        detail = (output.ifBlank { if (ok) "Успешно" else "Код выхода ${res.code}" } + hint).take(500),
                    ) else it
                }
            }
        }
    }

    fun sendUrl(url: String, targetMac: String?) {
        tabIndex = 2
        val targetLabel = labelForTarget(targetMac)
        val entry = OutgoingTransfer(
            displayName = url,
            sizeBytes = 0L,
            targetLabel = targetLabel,
            isUrl = true,
            state = TransferState.SENDING,
            detail = "BLE-маячок включён, отправка ссылки…",
        )
        updateOutgoing { listOf(entry) + it }

        scope.launch {
            val res = sendMutex.withLock {
                AirDropBleWake.setShareActive(context, true)
                PocoAirDropBackend.pauseWlanForBleWake()
                delay(3200)
                val resumeRes = PocoAirDropBackend.resumeWlanAfterBleWake(channel = selectedChannel, rateMbps = selectedRate)
                if (resumeRes.code != 0) {
                    AirDropBleWake.setShareActive(context, false)
                    resumeRes
                } else {
                    val sendRes = PocoAirDropBackend.sendUrl(url = url, targetMac = targetMac, seconds = 45)
                    AirDropBleWake.setShareActive(context, false)
                    sendRes
                }
            }
            val output = (res.stdout + if (res.stderr.isNotBlank()) "\n${res.stderr}" else "").trim()
            val ok = res.code == 0
            updateOutgoing { list ->
                list.map {
                    if (it.id == entry.id) it.copy(
                        state = if (ok) TransferState.SENT else TransferState.FAILED,
                        detail = output.ifBlank { if (ok) "Успешно" else "Код выхода ${res.code}" }.take(400),
                    ) else it
                }
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) sendUris(uris, selectedTargetMac)
    }

    // Request runtime permissions once on first launch
    LaunchedEffect(Unit) {
        if (!AirDropBleWake.hasPermission(context)) {
            requestBleAndNotifPermissions()
        }
    }

    // Handle Android Share Sheet intent
    LaunchedEffect(sharedUris, sharedText) {
        if (sharedUris.isNotEmpty()) {
            val copy = sharedUris.toList()
            onConsumeShare()
            sendUris(copy, selectedTargetMac)
        } else if (!sharedText.isNullOrBlank()) {
            val text = sharedText
            onConsumeShare()
            if (text.startsWith("http://") || text.startsWith("https://")) {
                sendUrl(text, selectedTargetMac)
            } else {
                tabIndex = 2
                Toast.makeText(context, "Передан текст (для AirDrop нужна ссылка или файл)", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Live polling loop every 2.5s
    LaunchedEffect(Unit) {
        while (true) {
            refreshAll()
            delay(2500)
        }
    }

    fun openReceivedFile(item: ReceivedFileItem) {
        if (item.isLegacyInbox) {
            Toast.makeText(context, "Сначала нажмите «В Download» сверху", Toast.LENGTH_SHORT).show()
            return
        }
        runCatching {
            val file = File(item.path)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val ext = file.extension.lowercase()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
            val intent = Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, mime)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(intent)
        }.onFailure {
            Toast.makeText(context, "Не удалось открыть: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    fun shareReceivedFile(item: ReceivedFileItem) {
        runCatching {
            val file = File(item.path)
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val ext = file.extension.lowercase()
            val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
            val intent = Intent(Intent.ACTION_SEND)
                .setType(mime)
                .putExtra(Intent.EXTRA_STREAM, uri)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            context.startActivity(Intent.createChooser(intent, item.name))
        }.onFailure {
            Toast.makeText(context, "Не удалось поделиться: ${it.message}", Toast.LENGTH_SHORT).show()
        }
    }

    val activeSendCount = outgoing.count {
        it.state == TransferState.QUEUED || it.state == TransferState.PREPARING || it.state == TransferState.SENDING
    }

    val colors = MaterialTheme.colorScheme
    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = {
                    Text("AirDrop", fontWeight = FontWeight.SemiBold)
                },
                actions = {
                    if (status.isRunning) {
                        Surface(
                            modifier = Modifier.padding(end = 16.dp),
                            shape = RoundedCornerShape(50),
                            color = colors.secondaryContainer,
                        ) {
                            Text(
                                text = "Ch ${status.kernel.channel}",
                                style = MaterialTheme.typography.labelMedium,
                                color = colors.secondary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                    titleContentColor = colors.onBackground,
                ),
            )
        },
        bottomBar = {
            NavigationBar(containerColor = colors.surfaceContainerLow) {
                NavigationBarItem(
                    selected = tabIndex == 0,
                    onClick = { tabIndex = 0 },
                    icon = { Icon(Icons.Rounded.WifiTethering, null) },
                    label = { Text("Обзор") },
                )
                NavigationBarItem(
                    selected = tabIndex == 1,
                    onClick = { tabIndex = 1 },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (received.isNotEmpty()) {
                                    Badge(containerColor = colors.primary) { Text("${received.size}") }
                                }
                            },
                        ) {
                            Icon(Icons.Rounded.Inbox, null)
                        }
                    },
                    label = { Text("Файлы") },
                )
                NavigationBarItem(
                    selected = tabIndex == 2,
                    onClick = { tabIndex = 2 },
                    icon = {
                        BadgedBox(
                            badge = {
                                if (activeSendCount > 0) {
                                    Badge(containerColor = colors.primary) { Text("$activeSendCount") }
                                }
                            },
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, null)
                        }
                    },
                    label = { Text("Отправка") },
                )
            }
        },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (tabIndex) {
                0 -> DashboardTab(
                    status = status,
                    bleState = bleState,
                    bleEnabled = bleEnabled,
                    isBusy = isBusy,
                    selectedChannel = selectedChannel,
                    selectedRate = selectedRate,
                    selectedTurbo = selectedTurbo,
                    selectedAmsdu = selectedAmsdu,
                    isBrowsing = isBrowsing,
                    browseResults = browseResults,
                    browseOutput = browseOutput,
                    actionMessage = actionMessage,
                    onSelectChannel = { selectedChannel = it },
                    onSelectRate = { rate ->
                        selectedRate = rate
                        if (status.isRunning) {
                            scope.launch {
                                PocoAirDropBackend.setRateMbps(rate)
                                actionMessage = "Битрейт TX изменён на $rate Мбит/с"
                                refreshAll()
                            }
                        }
                    },
                    onSelectTurbo = { profile ->
                        selectedTurbo = profile
                        scope.launch {
                            val r = PocoAirDropBackend.setTurboProfile(profile)
                            actionMessage = if (r.code == 0) {
                                "Турбо-режим: ${profile.label} (phy=${profile.phy}, mcs=${profile.mcs}, nss=${profile.nss})"
                            } else {
                                "Требуется новое RAM-ядро с поддержкой HT/VHT"
                            }
                            refreshAll()
                        }
                    },
                    onSelectAmsdu = { mode ->
                        selectedAmsdu = mode
                        scope.launch {
                            val r = PocoAirDropBackend.setAmsduMode(mode)
                            actionMessage = if (r.code == 0) {
                                "A-MSDU: ${mode.label}"
                            } else {
                                "Требуется новое RAM-ядро с поддержкой A-MSDU"
                            }
                            refreshAll()
                        }
                    },
                    onToggleService = {
                        scope.launch {
                            isBusy = true
                            actionMessage = null
                            if (status.isRunning) {
                                actionMessage = "Остановка AirDrop и восстановление Wi-Fi…"
                                PocoAirDropBackend.stopAirDrop()
                                bleEnabled = false
                                AirDropBleWake.setDiscoverableActive(context, false)
                                actionMessage = "AirDrop остановлен, Wi-Fi восстанавливается."
                            } else {
                                actionMessage = "BLE-пробуждение Apple (1.8 с)…"
                                if (AirDropBleWake.hasPermission(context)) {
                                    AirDropBleWake.setShareActive(context, true)
                                    delay(1800)
                                }
                                actionMessage = "Запуск AWDL (Ch $selectedChannel, $selectedRate Мбит/с)…"
                                val res = PocoAirDropBackend.startAirDrop(
                                    channel = selectedChannel,
                                    rateMbps = selectedRate,
                                )
                                if (!bleEnabled) {
                                    AirDropBleWake.setShareActive(context, false)
                                }
                                actionMessage = if (res.code == 0) {
                                    "AirDrop запущен! Порты 8770 рядом разбужены."
                                } else {
                                    "Ошибка запуска: ${res.stdout.ifBlank { res.stderr }}"
                                }
                            }
                            refreshAll()
                            isBusy = false
                        }
                    },
                    onToggleBle = { enable ->
                        bleEnabled = enable
                        if (enable && !AirDropBleWake.hasPermission(context)) {
                            requestBleAndNotifPermissions()
                        }
                        AirDropBleWake.setDiscoverableActive(context, enable)
                    },
                    onRefresh = { scope.launch { refreshAll() } },
                    onBrowse = {
                        scope.launch {
                            isBrowsing = true
                            browseResults = emptyList()
                            browseOutput = ""
                            val (found, raw) = sendMutex.withLock {
                                AirDropBleWake.setShareActive(context, true)
                                PocoAirDropBackend.pauseWlanForBleWake()
                                delay(3200)
                                PocoAirDropBackend.resumeWlanAfterBleWake(channel = selectedChannel, rateMbps = selectedRate)
                                val result = PocoAirDropBackend.browseReceivers(seconds = 8)
                                AirDropBleWake.setShareActive(context, false)
                                result
                            }
                            browseResults = found
                            browseOutput = raw
                            val foundNames = buildMap {
                                found.forEach { b ->
                                    if (b.mac.isNotBlank() && b.name.isNotBlank() && b.name != b.raw) {
                                        put(b.mac, b.name)
                                    }
                                }
                                putAll(PocoAirDropBackend.extractPeerNamesFromText(raw))
                            }
                            mergePeerNames(foundNames)
                            isBrowsing = false
                        }
                    },
                    onSendToPeer = { peer ->
                        selectedTargetMac = peer.mac
                        tabIndex = 2
                    },
                    onRequestBlePermission = { requestBleAndNotifPermissions() },
                )
                1 -> ReceivedTab(
                    files = received,
                    hasStorageAccess = hasStorageAccess,
                    onRequestStorageAccess = {
                        runCatching {
                            val intent = Intent(
                                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                                Uri.parse("package:${context.packageName}"),
                            )
                            context.startActivity(intent)
                        }.onFailure {
                            context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                        }
                    },
                    onRefresh = { scope.launch { refreshAll() } },
                    onCopyLegacy = {
                        scope.launch {
                            PocoAirDropBackend.copyLegacyToDownloads(context)
                            Toast.makeText(context, "Файлы скопированы в Download/AirDrop", Toast.LENGTH_SHORT).show()
                            refreshAll()
                        }
                    },
                    onOpenFile = { openReceivedFile(it) },
                    onShareFile = { shareReceivedFile(it) },
                )
                2 -> SendTab(
                    isRunning = status.isRunning,
                    peers = status.peers,
                    selectedTargetMac = selectedTargetMac,
                    outgoing = outgoing,
                    onSelectTargetMac = { selectedTargetMac = it },
                    onPickFiles = { filePicker.launch(arrayOf("*/*")) },
                    onSendUrl = { url -> sendUrl(url, selectedTargetMac) },
                    onClearHistory = { updateOutgoing { emptyList() } },
                )
            }
        }
    }
}
