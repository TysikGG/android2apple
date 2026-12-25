package com.poco.proximitypopup

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bluetooth
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.poco.proximitypopup.ui.ProximityPopupTheme
import kotlinx.coroutines.delay
import java.security.SecureRandom
import kotlin.math.roundToInt

private val labRandom = SecureRandom()

private enum class AppTab(val title: String, val icon: ImageVector) {
    AUDIO("Наушники", Icons.Rounded.Headphones),
    ACTIONS("Действия", Icons.Rounded.Widgets),
    TOOLS("Инструменты", Icons.Rounded.Build),
}

private enum class ActionsSection(val title: String) {
    POPUPS("Системные окна"),
    BEACONS("Маяки"),
}

private enum class ToolsSection(val title: String) {
    LAB("Байт-лаб"),
    SWEEP("Перебор"),
}

private enum class LabMode(val title: String) {
    NEARBY_0F("0x0F Action"),
    AUDIO_07("0x07 Audio"),
    RAW("RAW HEX"),
}

class MainActivity : ComponentActivity() {
    private val pendingIntentTrigger = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        pendingIntentTrigger.value = intent

        setContent {
            ProximityPopupTheme {
                ProximityPopupScreen(
                    incomingIntent = pendingIntentTrigger.value,
                    onConsumeIntent = { pendingIntentTrigger.value = null },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        pendingIntentTrigger.value = intent
    }

    override fun onDestroy() {
        ProximityPairingBle.stop("Активность закрыта")
        GattResponder.stop()
        super.onDestroy()
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun ProximityPopupScreen(
    incomingIntent: Intent?,
    onConsumeIntent: () -> Unit,
) {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme

    val bleState by ProximityPairingBle.state.collectAsState()
    val lastDetail by ProximityPairingBle.lastDetail.collectAsState()
    val lastHex by ProximityPairingBle.lastHex.collectAsState()
    val remainingMs by ProximityPairingBle.remainingMs.collectAsState()
    val gattRunning by GattResponder.running.collectAsState()
    val gattConnCount by GattResponder.connectionCount.collectAsState()
    val gattLastEvent by GattResponder.lastEvent.collectAsState()

    var activeTab by remember { mutableStateOf(AppTab.AUDIO) }
    var audioCategory by remember { mutableStateOf(DeviceCategory.AIRPODS) }
    var actionsSection by remember { mutableStateOf(ActionsSection.POPUPS) }
    var toolsSection by remember { mutableStateOf(ToolsSection.LAB) }
    var labMode by remember { mutableStateOf(LabMode.NEARBY_0F) }

    // Collapsible UI cuts keep advanced options out of the primary flow
    var showAudioAdvanced by remember { mutableStateOf(false) }
    var showColorByteSlider by remember { mutableStateOf(false) }
    var showDockDetails by remember { mutableStateOf(false) }

    var selectedModel by remember { mutableStateOf(ProximityDeviceModel.AIRPODS_PRO) }
    var selectedAction by remember { mutableStateOf<NearbyActionModel?>(null) }
    var selectedBeacon by remember { mutableStateOf<ContinuityBeaconModel?>(null) }
    var colorByte by remember { mutableIntStateOf(0) }
    var leftPct by remember { mutableIntStateOf(100) }
    var rightPct by remember { mutableIntStateOf(100) }
    var casePct by remember { mutableIntStateOf(100) }
    var caseCharging by remember { mutableStateOf(true) }
    var podsCharging by remember { mutableStateOf(true) }
    var prefixByte by remember { mutableIntStateOf(0x07) }
    var statusByte by remember { mutableIntStateOf(0x75) }
    var caseByteOverride by remember { mutableStateOf<Int?>(0x30) }
    var durationMs by remember { mutableLongStateOf(5000L) }
    var boostRange by remember { mutableStateOf(true) }
    var boostTxDbm by remember { mutableIntStateOf(14) }
    var boostIntervalUnits by remember { mutableIntStateOf(32) }

    // Byte Lab state
    var labFlagsByte by remember { mutableIntStateOf(0xC0) }
    var labActionByte by remember { mutableIntStateOf(0x01) }
    var labIncludeTrailer by remember { mutableStateOf(true) }
    var labConnectable by remember { mutableStateOf(true) }
    var labSweeping by remember { mutableStateOf(false) }

    var lab07Prefix by remember { mutableIntStateOf(0x07) }
    var lab07ModelHi by remember { mutableIntStateOf(0x0E) }
    var lab07ModelLo by remember { mutableIntStateOf(0x20) }
    var lab07Status by remember { mutableIntStateOf(0x75) }
    var lab07Case by remember { mutableIntStateOf(0x30) }
    var lab07Color by remember { mutableIntStateOf(0x00) }

    var labCompanyIdHex by remember { mutableStateOf("004C") }
    var labRawHex by remember { mutableStateOf("0F 05 C0 01 AA BB CC 10 02 0B 0C") }
    var labRawConnectable by remember { mutableStateOf(true) }

    // Guided Sweep state persisted in SharedPreferences
    var sweepSpace by remember { mutableStateOf(SweepStore.loadActiveSpace(context)) }
    var sweepProgress by remember { mutableStateOf(SweepStore.loadProgress(context, sweepSpace)) }
    var sweepHits by remember { mutableStateOf(SweepStore.loadHits(context)) }
    var currentCandidate by remember {
        mutableStateOf(SweepStore.buildCandidate(sweepSpace, sweepProgress.index))
    }

    val btPermLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ -> }

    fun requestBlePermissions() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            btPermLauncher.launch(
                arrayOf(
                    Manifest.permission.BLUETOOTH_ADVERTISE,
                    Manifest.permission.BLUETOOTH_CONNECT,
                ),
            )
        }
    }

    fun sendLab0F(actionVal: Int = labActionByte, flagsVal: Int = labFlagsByte, dur: Long = durationMs) {
        if (!ProximityPairingBle.hasPermission(context)) {
            requestBlePermissions()
            return
        }
        val tag = ByteArray(3).also { labRandom.nextBytes(it) }
        val payload = if (labIncludeTrailer) {
            byteArrayOf(
                0x0F, 0x05,
                (flagsVal and 0xFF).toByte(),
                (actionVal and 0xFF).toByte(),
                tag[0], tag[1], tag[2],
                0x10, 0x02, 0x0B, 0x0C,
            )
        } else {
            byteArrayOf(
                0x0F, 0x05,
                (flagsVal and 0xFF).toByte(),
                (actionVal and 0xFF).toByte(),
                tag[0], tag[1], tag[2],
            )
        }
        ProximityPairingBle.sendRawPayload(
            context = context,
            payload = payload,
            label = "LAB 0x0F flags=0x${flagsVal.hex2()} act=0x${actionVal.hex2()}",
            durationMs = dur,
            connectable = labConnectable,
            scannable = labConnectable,
            boostRange = boostRange,
            boostTxDbm = boostTxDbm,
            boostIntervalUnits = boostIntervalUnits,
        )
    }

    fun sendLab07() {
        if (!ProximityPairingBle.hasPermission(context)) {
            requestBlePermissions()
            return
        }
        val tail = ByteArray(16).also { labRandom.nextBytes(it) }
        val payload = ByteArray(27).apply {
            this[0] = 0x07
            this[1] = 0x19
            this[2] = (lab07Prefix and 0xFF).toByte()
            this[3] = (lab07ModelHi and 0xFF).toByte()
            this[4] = (lab07ModelLo and 0xFF).toByte()
            this[5] = (lab07Status and 0xFF).toByte()
            this[6] = 0xAA.toByte()
            this[7] = (lab07Case and 0xFF).toByte()
            this[8] = 0x01
            this[9] = (lab07Color and 0xFF).toByte()
            this[10] = 0x00
            tail.copyInto(this, destinationOffset = 11)
        }
        ProximityPairingBle.sendRawPayload(
            context = context,
            payload = payload,
            label = "LAB 0x07 ${lab07ModelHi.hex2()}${lab07ModelLo.hex2()} st=0x${lab07Status.hex2()}",
            durationMs = durationMs,
            connectable = false,
            scannable = false,
            boostRange = boostRange,
            boostTxDbm = boostTxDbm,
            boostIntervalUnits = boostIntervalUnits,
        )
    }

    fun sendSweepCandidate(candidate: SweepCandidate) {
        if (!ProximityPairingBle.hasPermission(context)) {
            requestBlePermissions()
            return
        }
        ProximityPairingBle.sendRawPayload(
            context = context,
            payload = candidate.payload,
            label = "#${candidate.index + 1}/${candidate.space.total} ${candidate.label}",
            durationMs = durationMs,
            connectable = candidate.connectable,
            scannable = candidate.connectable,
            boostRange = boostRange,
            boostTxDbm = boostTxDbm,
            boostIntervalUnits = boostIntervalUnits,
        )
    }

    fun selectSweepSpace(space: SweepSpace) {
        sweepSpace = space
        SweepStore.saveActiveSpace(context, space)
        val prog = SweepStore.loadProgress(context, space)
        sweepProgress = prog
        currentCandidate = SweepStore.buildCandidate(space, prog.index)
    }

    fun markSweepAndNext(worked: Boolean) {
        val tested = currentCandidate
        if (worked) {
            sweepHits = SweepStore.addHit(context, tested)
        }
        val nextIdx = (sweepProgress.index + 1).coerceAtMost(sweepSpace.total - 1)
        val newProg = sweepProgress.copy(
            index = nextIdx,
            yesCount = sweepProgress.yesCount + if (worked) 1 else 0,
            noCount = sweepProgress.noCount + if (worked) 0 else 1,
        )
        sweepProgress = newProg
        SweepStore.saveProgress(context, sweepSpace, newProg)
        val nextCand = SweepStore.buildCandidate(sweepSpace, nextIdx)
        currentCandidate = nextCand
        sendSweepCandidate(nextCand)
    }

    fun stepSweepBack() {
        val prevIdx = (sweepProgress.index - 1).coerceAtLeast(0)
        val newProg = sweepProgress.copy(index = prevIdx)
        sweepProgress = newProg
        SweepStore.saveProgress(context, sweepSpace, newProg)
        currentCandidate = SweepStore.buildCandidate(sweepSpace, prevIdx)
    }

    fun sendLabRaw() {
        if (!ProximityPairingBle.hasPermission(context)) {
            requestBlePermissions()
            return
        }
        val bytes = parseHexBytes(labRawHex)
        val cid = labCompanyIdHex.replace("0x", "", ignoreCase = true).trim().toIntOrNull(16) ?: 0x004C
        if (bytes.isEmpty()) return
        ProximityPairingBle.sendRawPayload(
            context = context,
            payload = bytes,
            label = "LAB RAW (${bytes.size}B)",
            durationMs = durationMs,
            connectable = labRawConnectable,
            scannable = labRawConnectable,
            companyId = cid,
            boostRange = boostRange,
            boostTxDbm = boostTxDbm,
            boostIntervalUnits = boostIntervalUnits,
        )
    }

    fun triggerBurst() {
        if (!ProximityPairingBle.hasPermission(context)) {
            requestBlePermissions()
            return
        }
        if (activeTab == AppTab.TOOLS) {
            if (toolsSection == ToolsSection.SWEEP) {
                sendSweepCandidate(currentCandidate)
            } else {
                when (labMode) {
                    LabMode.NEARBY_0F -> sendLab0F()
                    LabMode.AUDIO_07 -> sendLab07()
                    LabMode.RAW -> sendLabRaw()
                }
            }
            return
        }
        val beacon = selectedBeacon
        if (activeTab == AppTab.ACTIONS && beacon != null) {
            ProximityPairingBle.sendContinuityBeacon(
                context = context,
                beacon = beacon,
                durationMs = durationMs,
                boostRange = boostRange,
                boostTxDbm = boostTxDbm,
                boostIntervalUnits = boostIntervalUnits,
            )
            return
        }
        val act = selectedAction
        if (activeTab == AppTab.ACTIONS && act != null) {
            ProximityPairingBle.sendNearbyAction(
                context = context,
                action = act,
                durationMs = durationMs,
                boostRange = boostRange,
                boostTxDbm = boostTxDbm,
                boostIntervalUnits = boostIntervalUnits,
            )
            return
        }
        ProximityPairingBle.sendBurst(
            context = context,
            config = ProximityBurstConfig(
                model = selectedModel,
                colorByte = (colorByte and 0xFF).toByte(),
                leftBatteryPct = leftPct,
                rightBatteryPct = rightPct,
                caseBatteryPct = casePct,
                caseCharging = caseCharging,
                podsCharging = podsCharging,
                durationMs = durationMs,
                prefixByte = (prefixByte and 0xFF).toByte(),
                statusByte = (statusByte and 0xFF).toByte(),
                caseByteOverride = caseByteOverride,
            ),
            boostRange = boostRange,
            boostTxDbm = boostTxDbm,
            boostIntervalUnits = boostIntervalUnits,
        )
    }

    LaunchedEffect(labSweeping) {
        if (!labSweeping) return@LaunchedEffect
        val stepDur = durationMs.coerceIn(1500L, 4000L)
        while (labSweeping) {
            sendLab0F(actionVal = labActionByte, flagsVal = labFlagsByte, dur = stepDur)
            delay(stepDur + 650L)
            if (!labSweeping) break
            labActionByte = (labActionByte + 1) and 0xFF
        }
    }

    LaunchedEffect(incomingIntent) {
        val it = incomingIntent ?: return@LaunchedEffect
        val autoSend = it.getBooleanExtra("auto_send", false)
        if (it.hasExtra("model")) {
            val found = ProximityDeviceModel.fromId(it.getStringExtra("model"))
            selectedModel = found
            audioCategory = found.category
        }
        if (it.hasExtra("color")) {
            colorByte = it.getIntExtra("color", 0).coerceIn(0, 255)
        }
        if (it.hasExtra("left_pct")) {
            leftPct = it.getIntExtra("left_pct", 100).coerceIn(0, 100)
        }
        if (it.hasExtra("right_pct")) {
            rightPct = it.getIntExtra("right_pct", 100).coerceIn(0, 100)
        }
        if (it.hasExtra("case_pct")) {
            casePct = it.getIntExtra("case_pct", 100).coerceIn(0, 100)
        }
        if (it.hasExtra("duration_ms")) {
            durationMs = it.getLongExtra("duration_ms", 5000L).coerceIn(1000L, 15000L)
        }
        if (it.hasExtra("prefix")) {
            prefixByte = it.getIntExtra("prefix", 0x07).coerceIn(0, 255)
        }
        if (it.hasExtra("status")) {
            statusByte = it.getIntExtra("status", 0x75).coerceIn(0, 255)
        }
        caseByteOverride = if (it.hasExtra("case_byte")) it.getIntExtra("case_byte", 0x30).coerceIn(0, 255) else 0x30
        if (it.hasExtra("boost")) {
            boostRange = it.getBooleanExtra("boost", true)
        }
        if (it.hasExtra("tx_dbm")) {
            boostTxDbm = it.getIntExtra("tx_dbm", 14).coerceIn(-20, 20)
        }
        if (it.hasExtra("interval_units")) {
            boostIntervalUnits = it.getIntExtra("interval_units", 32).coerceIn(32, 1600)
        }
        val beaconId = it.getStringExtra("beacon")
        if (!beaconId.isNullOrBlank()) {
            val found = ContinuityBeaconModel.fromId(beaconId)
            if (found != null) {
                activeTab = AppTab.ACTIONS
                actionsSection = ActionsSection.BEACONS
                selectedAction = null
                selectedBeacon = found
                if (autoSend && ProximityPairingBle.hasPermission(context)) {
                    ProximityPairingBle.sendContinuityBeacon(
                        context = context,
                        beacon = found,
                        durationMs = durationMs,
                        boostRange = boostRange,
                        boostTxDbm = boostTxDbm,
                        boostIntervalUnits = boostIntervalUnits,
                    )
                }
                onConsumeIntent()
                return@LaunchedEffect
            }
        }
        val actionId = it.getStringExtra("action")
        if (!actionId.isNullOrBlank()) {
            val found = NearbyActionModel.fromId(actionId)
            if (found != null) {
                activeTab = AppTab.ACTIONS
                actionsSection = ActionsSection.POPUPS
                selectedBeacon = null
                selectedAction = found
                if (autoSend && ProximityPairingBle.hasPermission(context)) {
                    ProximityPairingBle.sendNearbyAction(
                        context = context,
                        action = found,
                        durationMs = durationMs,
                        boostRange = boostRange,
                        boostTxDbm = boostTxDbm,
                        boostIntervalUnits = boostIntervalUnits,
                    )
                }
                onConsumeIntent()
                return@LaunchedEffect
            }
        }
        val btName = it.getStringExtra("bt_name")
        if (!btName.isNullOrBlank() && GattResponder.hasConnectPermission(context)) {
            runCatching {
                val mgr = context.getSystemService(android.content.Context.BLUETOOTH_SERVICE) as? android.bluetooth.BluetoothManager
                @Suppress("MissingPermission")
                mgr?.adapter?.name = btName
                android.util.Log.i("ProximityPairingBle", "Set BT adapter name to: $btName")
            }
        }
        if (it.getBooleanExtra("discoverable", false)) {
            runCatching {
                val discIntent = Intent(android.bluetooth.BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
                    putExtra(android.bluetooth.BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120)
                }
                context.startActivity(discIntent)
            }
        }
        val rawHex = it.getStringExtra("raw_hex")
        if (!rawHex.isNullOrBlank()) {
            val bytes = parseHexBytes(rawHex)
            val conn = it.getBooleanExtra("connectable", false)
            val scan = it.getBooleanExtra("scannable", false)
            val legacyApi = it.getBooleanExtra("use_legacy_api", false)
            val legacyMode = it.getBooleanExtra("legacy_mode", true)
            val useScanResp = it.getBooleanExtra("scan_response", false)
            val startGatt = it.getBooleanExtra("start_gatt", false)
            val companyId = it.getIntExtra("company_id", 0x004C)
            val label = it.getStringExtra("label") ?: "RAW (${bytes.size}B)"
            val dur = it.getLongExtra("duration_ms", 8000L).coerceIn(1000L, 60000L)
            durationMs = dur
            if (bytes.isNotEmpty() && ProximityPairingBle.hasPermission(context)) {
                ProximityPairingBle.sendRawPayload(
                    context = context,
                    payload = bytes,
                    label = label,
                    durationMs = dur,
                    connectable = conn,
                    scannable = scan,
                    useLegacyApi = legacyApi,
                    companyId = companyId,
                    legacyMode = legacyMode,
                    useScanResponse = useScanResp,
                    startGatt = startGatt,
                )
            }
            onConsumeIntent()
            return@LaunchedEffect
        }
        if (autoSend) {
            triggerBurst()
        }
        onConsumeIntent()
    }

    val isBroadcasting = bleState == ProximityPopupState.BROADCASTING
    val stateColor = when (bleState) {
        ProximityPopupState.BROADCASTING -> colors.secondary
        ProximityPopupState.ERROR,
        ProximityPopupState.NO_PERMISSION,
        ProximityPopupState.BT_DISABLED,
        ProximityPopupState.UNSUPPORTED,
        -> colors.error
        ProximityPopupState.IDLE -> colors.primary
    }
    val selectedColorLabel = DeviceColorPreset.entries
        .firstOrNull { (it.byteValue.toInt() and 0xFF) == (colorByte and 0xFF) }
        ?.label ?: "0x${colorByte.hex2()}"

    Scaffold(
        containerColor = colors.background,
        topBar = {
            TopAppBar(
                title = { Text("Case Popup", fontWeight = FontWeight.SemiBold) },
                actions = {
                    FilterChip(
                        selected = boostRange,
                        onClick = { boostRange = !boostRange },
                        label = {
                            Text(
                                text = if (boostRange) "+14 dBm" else "STD",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Rounded.Bolt,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                        },
                        modifier = Modifier.padding(end = 12.dp),
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = colors.background,
                    titleContentColor = colors.onBackground,
                ),
            )
        },
        bottomBar = {
            Column(modifier = Modifier.fillMaxWidth()) {
                // Compact sticky broadcast dock with expandable technical details
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                        .animateContentSize(),
                    shape = RoundedCornerShape(22.dp),
                    color = colors.surfaceContainerHigh,
                    tonalElevation = 4.dp,
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(enabled = lastHex.isNotEmpty() || gattRunning || gattConnCount > 0) {
                                showDockDetails = !showDockDetails
                            }
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                    ) {
                        if (isBroadcasting && durationMs > 0L) {
                            LinearProgressIndicator(
                                progress = { (remainingMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.dp)
                                    .clip(RoundedCornerShape(2.dp)),
                                color = if (labSweeping) colors.tertiary else colors.secondary,
                                trackColor = colors.surfaceContainerHighest,
                            )
                            Spacer(Modifier.height(8.dp))
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Surface(
                                modifier = Modifier.size(40.dp),
                                shape = CircleShape,
                                color = when {
                                    labSweeping -> colors.tertiaryContainer
                                    isBroadcasting -> colors.secondaryContainer
                                    else -> colors.primaryContainer
                                },
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = when {
                                            isBroadcasting -> Icons.Rounded.Bluetooth
                                            activeTab == AppTab.TOOLS -> Icons.Rounded.Science
                                            else -> Icons.Rounded.Headphones
                                        },
                                        contentDescription = null,
                                        tint = if (labSweeping) colors.tertiary else stateColor,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = if (labSweeping) "Перебор" else bleState.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = if (labSweeping) colors.tertiary else stateColor,
                                    )
                                    if (isBroadcasting) {
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = "${String.format("%.1f", remainingMs / 1000f)} с",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontFamily = FontFamily.Monospace,
                                            color = colors.onSurface,
                                        )
                                    }
                                }
                                Text(
                                    text = lastDetail,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            if (isBroadcasting || labSweeping) {
                                Button(
                                    onClick = {
                                        labSweeping = false
                                        ProximityPairingBle.stop("Остановлено")
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = colors.error,
                                        contentColor = colors.onError,
                                    ),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Стоп")
                                }
                            } else {
                                Button(
                                    onClick = { triggerBurst() },
                                    shape = RoundedCornerShape(14.dp),
                                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                                ) {
                                    Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Пуск")
                                }
                            }
                        }

                        AnimatedVisibility(visible = showDockDetails) {
                            Column(
                                modifier = Modifier.padding(top = 8.dp),
                                verticalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                if (lastHex.isNotEmpty()) {
                                    HexPreviewBox(lastHex)
                                }
                                if (gattRunning || gattConnCount > 0) {
                                    Text(
                                        text = "GATT ($gattConnCount): $gattLastEvent",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = FontFamily.Monospace,
                                        color = if (gattConnCount > 0) colors.secondary else colors.primary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }

                        if (!ProximityPairingBle.hasPermission(context)) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { requestBlePermissions() },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Выдать разрешение Bluetooth")
                            }
                        }
                    }
                }

                NavigationBar(
                    containerColor = colors.surfaceContainerLow,
                    modifier = Modifier.navigationBarsPadding(),
                ) {
                    AppTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = activeTab == tab,
                            onClick = { activeTab = tab },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.title) },
                        )
                    }
                }
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            contentPadding = PaddingValues(top = 8.dp, bottom = 16.dp),
        ) {
            when (activeTab) {
                AppTab.AUDIO -> {
                    // Selected headset preview card
                    item {
                        Card(
                            shape = RoundedCornerShape(26.dp),
                            colors = CardDefaults.cardColors(containerColor = colors.primaryContainer),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(18.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Surface(
                                    modifier = Modifier.size(52.dp),
                                    shape = CircleShape,
                                    color = colors.primary,
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Icon(
                                            Icons.Rounded.Headphones,
                                            contentDescription = null,
                                            tint = colors.onPrimary,
                                            modifier = Modifier.size(28.dp),
                                        )
                                    }
                                }
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        text = selectedModel.label,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = colors.onPrimaryContainer,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = "$selectedColorLabel · L $leftPct% · R $rightPct% · Кейс $casePct%",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onPrimaryContainer.copy(alpha = 0.85f),
                                    )
                                }
                            }
                        }
                    }

                    // Category selector + model chips
                    item {
                        SectionCard {
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                DeviceCategory.entries.forEachIndexed { idx, cat ->
                                    SegmentedButton(
                                        selected = audioCategory == cat,
                                        onClick = { audioCategory = cat },
                                        shape = SegmentedButtonDefaults.itemShape(
                                            index = idx,
                                            count = DeviceCategory.entries.size,
                                        ),
                                        label = {
                                            val count = ProximityDeviceModel.entries.count { it.category == cat }
                                            Text("${cat.label} ($count)")
                                        },
                                    )
                                }
                            }
                            Spacer(Modifier.height(12.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                ProximityDeviceModel.entries
                                    .filter { it.category == audioCategory }
                                    .forEach { model ->
                                        FilterChip(
                                            selected = selectedAction == null && selectedBeacon == null && selectedModel == model,
                                            onClick = {
                                                selectedAction = null
                                                selectedBeacon = null
                                                selectedModel = model
                                                colorByte = model.defaultColor.toInt() and 0xFF
                                            },
                                            label = { Text(model.label) },
                                        )
                                    }
                            }
                        }
                    }

                    // Color swatches + duration
                    item {
                        SectionCard {
                            Text("Цвет", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(10.dp))
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                DeviceColorPreset.entries.forEach { preset ->
                                    val selected = (colorByte and 0xFF) == (preset.byteValue.toInt() and 0xFF)
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (selected) colors.primaryContainer else colors.surfaceContainerHigh,
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(12.dp))
                                            .border(
                                                width = if (selected) 1.5.dp else 0.dp,
                                                color = if (selected) colors.primary else Color.Transparent,
                                                shape = RoundedCornerShape(12.dp),
                                            )
                                            .clickable { colorByte = preset.byteValue.toInt() and 0xFF },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(14.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(preset.swatchHex))
                                                    .border(0.5.dp, Color.White.copy(alpha = 0.4f), CircleShape),
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(preset.label, style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(14.dp))
                            DurationChips(durationMs) { durationMs = it }
                        }
                    }

                    // Collapsible battery & raw byte options
                    item {
                        SectionCard(modifier = Modifier.animateContentSize()) {
                            ExpandableHeader(
                                icon = Icons.Rounded.Tune,
                                title = "Заряд и доп. параметры",
                                subtitle = "L $leftPct% · R $rightPct% · Кейс $casePct% · 0x${colorByte.hex2()}",
                                expanded = showAudioAdvanced,
                                onToggle = { showAudioAdvanced = !showAudioAdvanced },
                            )
                            AnimatedVisibility(visible = showAudioAdvanced) {
                                Column(
                                    modifier = Modifier.padding(top = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    HorizontalDivider(color = colors.outlineVariant)
                                    Spacer(Modifier.height(6.dp))
                                    BatterySliderRow("Левый наушник", leftPct) { leftPct = it }
                                    BatterySliderRow("Правый наушник", rightPct) { rightPct = it }
                                    BatterySliderRow("Кейс", casePct) { casePct = it }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Кейс заряжается", style = MaterialTheme.typography.bodyMedium)
                                        Switch(checked = caseCharging, onCheckedChange = { caseCharging = it })
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text("Наушники заряжаются", style = MaterialTheme.typography.bodyMedium)
                                        Switch(checked = podsCharging, onCheckedChange = { podsCharging = it })
                                    }
                                    HorizontalDivider(
                                        modifier = Modifier.padding(vertical = 6.dp),
                                        color = colors.outlineVariant,
                                    )
                                    ExpandableHeader(
                                        icon = Icons.Rounded.Science,
                                        title = "Точный байт цвета",
                                        subtitle = "0x${colorByte.hex2()}",
                                        expanded = showColorByteSlider,
                                        onToggle = { showColorByteSlider = !showColorByteSlider },
                                        compact = true,
                                    )
                                    AnimatedVisibility(visible = showColorByteSlider) {
                                        Slider(
                                            value = colorByte.coerceIn(0, 31).toFloat(),
                                            onValueChange = { colorByte = it.roundToInt() },
                                            valueRange = 0f..31f,
                                            steps = 30,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                AppTab.ACTIONS -> {
                    item {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ActionsSection.entries.forEachIndexed { idx, sec ->
                                SegmentedButton(
                                    selected = actionsSection == sec,
                                    onClick = { actionsSection = sec },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = idx,
                                        count = ActionsSection.entries.size,
                                    ),
                                    label = { Text(sec.title) },
                                )
                            }
                        }
                    }

                    item {
                        SectionCard {
                            DurationChips(durationMs) { durationMs = it }
                            Spacer(Modifier.height(12.dp))
                            if (actionsSection == ActionsSection.POPUPS) {
                                Text(
                                    text = "Нажмите на действие — сигнал сразу отправится в эфир.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(10.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    NearbyActionModel.entries.forEach { action ->
                                        FilterChip(
                                            selected = selectedAction == action,
                                            onClick = {
                                                labSweeping = false
                                                selectedBeacon = null
                                                selectedAction = action
                                                if (ProximityPairingBle.hasPermission(context)) {
                                                    ProximityPairingBle.sendNearbyAction(
                                                        context = context,
                                                        action = action,
                                                        durationMs = durationMs,
                                                        boostRange = boostRange,
                                                        boostTxDbm = boostTxDbm,
                                                        boostIntervalUnits = boostIntervalUnits,
                                                    )
                                                } else {
                                                    requestBlePermissions()
                                                }
                                            },
                                            label = { Text(action.label) },
                                        )
                                    }
                                }
                            } else {
                                Text(
                                    text = "Find My, AirDrop, AirPlay, Hotspot и Nearby Info.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(10.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    ContinuityBeaconModel.entries.forEach { beacon ->
                                        FilterChip(
                                            selected = selectedBeacon == beacon,
                                            onClick = {
                                                labSweeping = false
                                                selectedAction = null
                                                selectedBeacon = beacon
                                                if (ProximityPairingBle.hasPermission(context)) {
                                                    ProximityPairingBle.sendContinuityBeacon(
                                                        context = context,
                                                        beacon = beacon,
                                                        durationMs = durationMs,
                                                        boostRange = boostRange,
                                                        boostTxDbm = boostTxDbm,
                                                        boostIntervalUnits = boostIntervalUnits,
                                                    )
                                                } else {
                                                    requestBlePermissions()
                                                }
                                            },
                                            label = { Text(beacon.label) },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                AppTab.TOOLS -> {
                    item {
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            ToolsSection.entries.forEachIndexed { idx, sec ->
                                SegmentedButton(
                                    selected = toolsSection == sec,
                                    onClick = {
                                        labSweeping = false
                                        toolsSection = sec
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = idx,
                                        count = ToolsSection.entries.size,
                                    ),
                                    label = { Text(sec.title) },
                                )
                            }
                        }
                    }

                    if (toolsSection == ToolsSection.LAB) {
                        item {
                            SectionCard {
                                Text("Байт-лаборатория", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Инструмент разработчика для ручного подбора байтов Continuity.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = colors.onSurfaceVariant,
                                )
                                Spacer(Modifier.height(10.dp))
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    LabMode.entries.forEach { mode ->
                                        FilterChip(
                                            selected = labMode == mode,
                                            onClick = {
                                                labSweeping = false
                                                labMode = mode
                                            },
                                            label = { Text(mode.title) },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                DurationChips(durationMs) { durationMs = it }
                            }
                        }

                        when (labMode) {
                            LabMode.NEARBY_0F -> {
                                item {
                                    SectionCard {
                                        ByteStepperRow("Action (0x00–0xFF)", labActionByte) { labActionByte = it and 0xFF }
                                        Spacer(Modifier.height(10.dp))
                                        ByteStepperRow("Flags", labFlagsByte) { labFlagsByte = it and 0xFF }
                                        Spacer(Modifier.height(6.dp))
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(4.dp),
                                        ) {
                                            listOf(0xC0, 0xC1, 0x80, 0x40, 0x20, 0x04, 0x00).forEach { fl ->
                                                FilterChip(
                                                    selected = labFlagsByte == fl,
                                                    onClick = { labFlagsByte = fl },
                                                    label = { Text("0x${fl.hex2()}", fontFamily = FontFamily.Monospace) },
                                                )
                                            }
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("Хвост Nearby Info (10 02 0B 0C)", style = MaterialTheme.typography.bodySmall)
                                            Switch(checked = labIncludeTrailer, onCheckedChange = { labIncludeTrailer = it })
                                        }
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("ADV_IND (connectable)", style = MaterialTheme.typography.bodySmall)
                                            Switch(checked = labConnectable, onCheckedChange = { labConnectable = it })
                                        }
                                        Spacer(Modifier.height(8.dp))
                                        val preview = buildString {
                                            append("4C 00 0F 05 ${labFlagsByte.hex2()} ${labActionByte.hex2()} XX YY ZZ")
                                            if (labIncludeTrailer) append(" 10 02 0B 0C")
                                        }
                                        HexPreviewBox(preview)
                                        Spacer(Modifier.height(12.dp))
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            modifier = Modifier.fillMaxWidth(),
                                        ) {
                                            Button(
                                                onClick = { sendLab0F() },
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(14.dp),
                                            ) {
                                                Text("Отправить 0x${labActionByte.hex2()}")
                                            }
                                            FilledTonalButton(
                                                onClick = { labSweeping = !labSweeping },
                                                modifier = Modifier.weight(1f),
                                                shape = RoundedCornerShape(14.dp),
                                                colors = if (labSweeping) {
                                                    ButtonDefaults.filledTonalButtonColors(
                                                        containerColor = colors.errorContainer,
                                                        contentColor = colors.error,
                                                    )
                                                } else {
                                                    ButtonDefaults.filledTonalButtonColors()
                                                },
                                            ) {
                                                Text(if (labSweeping) "Стоп авто" else "Авто +1")
                                            }
                                        }
                                    }
                                }
                            }

                            LabMode.AUDIO_07 -> {
                                item {
                                    SectionCard {
                                        ByteStepperRow("Prefix [2]", lab07Prefix) { lab07Prefix = it and 0xFF }
                                        Spacer(Modifier.height(8.dp))
                                        ByteStepperRow("Model Hi [3]", lab07ModelHi) { lab07ModelHi = it and 0xFF }
                                        Spacer(Modifier.height(8.dp))
                                        ByteStepperRow("Model Lo [4]", lab07ModelLo) { lab07ModelLo = it and 0xFF }
                                        Spacer(Modifier.height(8.dp))
                                        ByteStepperRow("Status [5]", lab07Status) { lab07Status = it and 0xFF }
                                        Spacer(Modifier.height(8.dp))
                                        ByteStepperRow("Case byte [7]", lab07Case) { lab07Case = it and 0xFF }
                                        Spacer(Modifier.height(8.dp))
                                        ByteStepperRow("Color [9]", lab07Color) { lab07Color = it and 0xFF }
                                        Spacer(Modifier.height(10.dp))
                                        HexPreviewBox(
                                            "4C 00 07 19 ${lab07Prefix.hex2()} ${lab07ModelHi.hex2()} ${lab07ModelLo.hex2()} " +
                                                "${lab07Status.hex2()} AA ${lab07Case.hex2()} 01 ${lab07Color.hex2()} 00 [16 rnd]",
                                        )
                                        Spacer(Modifier.height(12.dp))
                                        Button(
                                            onClick = { sendLab07() },
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(14.dp),
                                        ) {
                                            Text("Отправить 0x07 (${lab07ModelHi.hex2()} ${lab07ModelLo.hex2()})")
                                        }
                                    }
                                }
                            }

                            LabMode.RAW -> {
                                item {
                                    SectionCard {
                                        OutlinedTextField(
                                            value = labCompanyIdHex,
                                            onValueChange = { labCompanyIdHex = it.take(6) },
                                            label = { Text("Company ID (hex)") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(12.dp),
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                        )
                                        Spacer(Modifier.height(8.dp))
                                        OutlinedTextField(
                                            value = labRawHex,
                                            onValueChange = { labRawHex = it },
                                            label = { Text("Payload HEX") },
                                            modifier = Modifier.fillMaxWidth(),
                                            minLines = 2,
                                            shape = RoundedCornerShape(12.dp),
                                            textStyle = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.Monospace),
                                        )
                                        val parsedLen = parseHexBytes(labRawHex).size
                                        val maxLen = if (labRawConnectable) 24 else 27
                                        Spacer(Modifier.height(6.dp))
                                        Text(
                                            text = "Длина: $parsedLen / $maxLen байт" +
                                                if (parsedLen > maxLen) " (слишком длинно для legacy PDU)" else "",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (parsedLen > maxLen) colors.error else colors.onSurfaceVariant,
                                        )
                                        Spacer(Modifier.height(6.dp))
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text("ADV_IND (connectable)", style = MaterialTheme.typography.bodySmall)
                                            Switch(checked = labRawConnectable, onCheckedChange = { labRawConnectable = it })
                                        }
                                        Spacer(Modifier.height(10.dp))
                                        Button(
                                            onClick = { sendLabRaw() },
                                            enabled = parsedLen in 1..maxLen,
                                            modifier = Modifier.fillMaxWidth(),
                                            shape = RoundedCornerShape(14.dp),
                                        ) {
                                            Text("Отправить RAW ($parsedLen байт)")
                                        }
                                    }
                                }
                            }
                        }
                    } else {
                        // Guided sweep section
                        item {
                            SectionCard {
                                Text("Диапазон перебора", style = MaterialTheme.typography.titleMedium)
                                Spacer(Modifier.height(8.dp))
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    SweepSpace.entries.forEach { space ->
                                        FilterChip(
                                            selected = sweepSpace == space,
                                            onClick = { selectSweepSpace(space) },
                                            label = { Text(space.title, fontSize = 11.5.sp) },
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    text = sweepSpace.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = colors.onSurfaceVariant,
                                )
                            }
                        }

                        item {
                            SectionCard {
                                val pct = ((sweepProgress.index + 1).toFloat() / sweepSpace.total.toFloat()).coerceIn(0f, 1f)
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Кандидат ${sweepProgress.index + 1} / ${sweepSpace.total}",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = "${String.format("%.1f", pct * 100f)}%",
                                        fontFamily = FontFamily.Monospace,
                                        color = colors.secondary,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                }
                                Spacer(Modifier.height(8.dp))
                                LinearProgressIndicator(
                                    progress = { pct },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(6.dp)
                                        .clip(RoundedCornerShape(3.dp)),
                                    color = colors.secondary,
                                    trackColor = colors.surfaceContainerHighest,
                                )
                                Spacer(Modifier.height(8.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text("Да: ${sweepProgress.yesCount}", color = colors.secondary, style = MaterialTheme.typography.labelSmall)
                                    Text("Нет: ${sweepProgress.noCount}", color = colors.error, style = MaterialTheme.typography.labelSmall)
                                    Text("Находок: ${sweepHits.size}", color = colors.tertiary, style = MaterialTheme.typography.labelSmall)
                                }
                                Spacer(Modifier.height(10.dp))
                                Text(
                                    text = currentCandidate.label,
                                    fontFamily = FontFamily.Monospace,
                                    style = MaterialTheme.typography.bodySmall,
                                )
                                Spacer(Modifier.height(6.dp))
                                HexPreviewBox(currentCandidate.previewHex)
                                Spacer(Modifier.height(12.dp))

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    FilledTonalButton(
                                        onClick = { markSweepAndNext(worked = false) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(50.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = colors.errorContainer,
                                            contentColor = colors.error,
                                        ),
                                    ) {
                                        Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Нет")
                                    }
                                    Button(
                                        onClick = { markSweepAndNext(worked = true) },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(50.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = colors.secondary,
                                            contentColor = colors.onSecondary,
                                        ),
                                    ) {
                                        Icon(Icons.Rounded.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Сработало!")
                                    }
                                }

                                Spacer(Modifier.height(10.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    OutlinedButton(
                                        onClick = { stepSweepBack() },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Text("Назад")
                                    }
                                    FilledTonalButton(
                                        onClick = { sendSweepCandidate(currentCandidate) },
                                        modifier = Modifier.weight(1.2f),
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Повтор")
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            val reset = SpaceProgress()
                                            sweepProgress = reset
                                            SweepStore.saveProgress(context, sweepSpace, reset)
                                            currentCandidate = SweepStore.buildCandidate(sweepSpace, 0)
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp),
                                    ) {
                                        Text("Сброс")
                                    }
                                }
                                Spacer(Modifier.height(10.dp))
                                DurationChips(durationMs) { durationMs = it }
                            }
                        }

                        item {
                            SectionCard {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Находки (${sweepHits.size})",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    if (sweepHits.isNotEmpty()) {
                                        IconButton(
                                            onClick = {
                                                SweepStore.clearHits(context)
                                                sweepHits = emptyList()
                                            },
                                        ) {
                                            Icon(
                                                Icons.Rounded.DeleteOutline,
                                                contentDescription = "Очистить",
                                                tint = colors.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                                if (sweepHits.isEmpty()) {
                                    Text(
                                        text = "Пока пусто — нажимайте «Сработало!», когда появится окно.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = colors.onSurfaceVariant,
                                    )
                                } else {
                                    Spacer(Modifier.height(6.dp))
                                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                        sweepHits.forEach { hit ->
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = colors.surfaceContainerHigh,
                                                modifier = Modifier.fillMaxWidth(),
                                            ) {
                                                Row(
                                                    modifier = Modifier
                                                        .fillMaxWidth()
                                                        .padding(12.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                ) {
                                                    Column(Modifier.weight(1f)) {
                                                        Text(
                                                            text = "#${hit.number} · ${hit.label}",
                                                            style = MaterialTheme.typography.bodySmall,
                                                            fontWeight = FontWeight.SemiBold,
                                                            color = colors.tertiary,
                                                        )
                                                        Text(
                                                            text = "4C 00 ${hit.payloadHex}",
                                                            fontFamily = FontFamily.Monospace,
                                                            fontSize = 10.sp,
                                                            color = colors.onSurfaceVariant,
                                                            maxLines = 2,
                                                            overflow = TextOverflow.Ellipsis,
                                                        )
                                                    }
                                                    Spacer(Modifier.width(8.dp))
                                                    FilledTonalIconButton(
                                                        onClick = {
                                                            val bytes = parseHexBytes(hit.payloadHex)
                                                            if (bytes.isNotEmpty() && ProximityPairingBle.hasPermission(context)) {
                                                                ProximityPairingBle.sendRawPayload(
                                                                    context = context,
                                                                    payload = bytes,
                                                                    label = "HIT #${hit.number} ${hit.label}",
                                                                    durationMs = durationMs,
                                                                    connectable = hit.connectable,
                                                                    scannable = hit.connectable,
                                                                    boostRange = boostRange,
                                                                    boostTxDbm = boostTxDbm,
                                                                    boostIntervalUnits = boostIntervalUnits,
                                                                )
                                                            }
                                                        },
                                                    ) {
                                                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Повтор")
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DurationChips(durationMs: Long, onChange: (Long) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(
            text = "Длительность",
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(2000L to "2 с", 3000L to "3 с", 5000L to "5 с", 8000L to "8 с", 10000L to "10 с").forEach { (ms, label) ->
                FilterChip(
                    selected = durationMs == ms,
                    onClick = { onChange(ms) },
                    label = { Text(label) },
                )
            }
        }
    }
}

@Composable
private fun ByteStepperRow(title: String, value: Int, onChange: (Int) -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
            Text(
                text = "0x${value.hex2()} (${value and 0xFF})",
                fontFamily = FontFamily.Monospace,
                color = colors.tertiary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SmallStepBtn("-16") { onChange((value - 16) and 0xFF) }
            SmallStepBtn("-1") { onChange((value - 1) and 0xFF) }
            Slider(
                value = (value and 0xFF).toFloat(),
                onValueChange = { onChange(it.roundToInt() and 0xFF) },
                valueRange = 0f..255f,
                modifier = Modifier.weight(1f),
            )
            SmallStepBtn("+1") { onChange((value + 1) and 0xFF) }
            SmallStepBtn("+16") { onChange((value + 16) and 0xFF) }
        }
    }
}

@Composable
private fun SmallStepBtn(label: String, onClick: () -> Unit) {
    Surface(
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() },
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text = label,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun HexPreviewBox(hex: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLowest,
    ) {
        Text(
            text = hex,
            modifier = Modifier.padding(10.dp),
            fontFamily = FontFamily.Monospace,
            fontSize = 11.5.sp,
            color = MaterialTheme.colorScheme.secondary,
        )
    }
}

@Composable
private fun BatterySliderRow(label: String, pct: Int, onChange: (Int) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                text = "$pct%",
                color = MaterialTheme.colorScheme.primary,
                fontFamily = FontFamily.Monospace,
            )
        }
        Slider(
            value = pct.toFloat(),
            onValueChange = { onChange(((it / 10f).roundToInt() * 10).coerceIn(0, 100)) },
            valueRange = 0f..100f,
            steps = 9,
        )
    }
}

@Composable
private fun ExpandableHeader(
    icon: ImageVector,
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
private fun SectionCard(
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

private fun Int.hex2(): String = (this and 0xFF).toString(16).uppercase().padStart(2, '0')

private fun parseHexBytes(input: String): ByteArray {
    val clean = input.replace(Regex("[^0-9A-Fa-f]"), "")
    if (clean.length < 2) return ByteArray(0)
    return clean.chunked(2).mapNotNull { h ->
        if (h.length == 2) h.toIntOrNull(16)?.toByte() else null
    }.toByteArray()
}
