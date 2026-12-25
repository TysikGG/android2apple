package com.poco.core.ble

import android.content.Context
import android.util.Log
import com.poco.core.continuity.AdDataBuilder
import com.poco.core.root.AssetBinaryInstaller
import com.poco.core.root.RadioLock
import com.poco.core.root.RootShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Root-backed raw HCI advertising helper for Qualcomm WCN3990 (surya).
 * Bypasses Android's hardcoded +1 dBm TX cap and 100 ms minimum interval by sending
 * LE Set Extended Advertising Parameters (0x2036) with TX=+14 dBm and interval=20 ms
 * on advertising handle 1, while coordinating across processes via RadioLock.
 */
object RawHciBooster {
    private const val TAG = "RawHciBooster"
    private const val BINARY_NAME = "hci_probe"
    private const val REMOTE_BIN = "/data/local/tmp/hci_probe"
    private const val HAL_PROCESS = "android.hardware.bluetooth@1.0-service-qti"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val mutex = Mutex()
    private val requestSeq = AtomicInteger(0)
    private val activeJob = AtomicReference<Job?>(null)
    private val activeProcess = AtomicReference<Process?>(null)

    fun buildAdData(
        companyId: Int,
        payload: ByteArray,
        includeTxPowerAd: Boolean = false,
        txPowerDbm: Int = 14,
        includeFlagsAd: Boolean = false,
    ): ByteArray = AdDataBuilder.buildAdData(
        companyId = companyId,
        payload = payload,
        includeTxPowerAd = includeTxPowerAd,
        txPowerDbm = txPowerDbm,
        includeFlagsAd = includeFlagsAd,
    )

    private fun ensureBinary(context: Context): Boolean =
        AssetBinaryInstaller.ensureInstalled(context, BINARY_NAME, REMOTE_BIN)

    fun start(
        context: Context,
        adData: ByteArray,
        txDbm: Int,
        intervalUnits: Int,
        durationMs: Long,
        connectable: Boolean,
        scannable: Boolean,
        onStarted: (selectedTx: Int, intervalMs: Double) -> Unit,
        onFinished: (reason: String) -> Unit,
        onError: (message: String) -> Unit,
    ) {
        val mySeq = requestSeq.incrementAndGet()
        activeJob.getAndSet(null)
        val appCtx = context.applicationContext
        val adHex = adData.joinToString("") { "%02X".format(it) }
        val props = when {
            connectable && scannable -> 0x0013 // Legacy ADV_IND
            scannable -> 0x0012 // Legacy ADV_SCAN_IND
            else -> 0x0010 // Legacy ADV_NONCONN_IND
        }
        val propsHex = "%04X".format(props)

        val job = scope.launch {
            mutex.withLock {
                if (requestSeq.get() != mySeq) return@withLock
                if (!ensureBinary(appCtx)) {
                    onError("Нет root или не удалось извлечь $BINARY_NAME")
                    return@withLock
                }
                delay(250L)
                if (requestSeq.get() != mySeq) return@withLock

                val innerCmd = "PID=\$(pidof $HAL_PROCESS); " +
                    "if [ -z \"\$PID\" ]; then echo NO_HAL; exit 3; fi; " +
                    "$REMOTE_BIN \$PID adv $txDbm $intervalUnits $durationMs $adHex $propsHex"
                val cmd = RadioLock.wrapWithFlock(innerCmd, timeoutSec = 10)
                Log.i(
                    TAG,
                    "Launching raw HCI boost seq=$mySeq tx=$txDbm interval=$intervalUnits " +
                        "(${intervalUnits * 0.625}ms) dur=${durationMs}ms props=0x$propsHex adLen=${adData.size}",
                )

                runCatching {
                    val proc = Runtime.getRuntime().exec(arrayOf("su", "-c", cmd))
                    activeProcess.set(proc)
                    var startedReported = false
                    var lastErr: String? = null
                    BufferedReader(InputStreamReader(proc.inputStream)).use { br ->
                        while (true) {
                            val line = br.readLine() ?: break
                            Log.i(TAG, "hci_probe: $line")
                            when {
                                line.startsWith("STARTED ") -> {
                                    val selTx = Regex("selected_tx=(-?\\d+)").find(line)?.groupValues?.get(1)?.toIntOrNull() ?: txDbm
                                    val intMs = Regex("interval_ms=([\\d.]+)").find(line)?.groupValues?.get(1)?.toDoubleOrNull()
                                        ?: (intervalUnits * 0.625)
                                    startedReported = true
                                    onStarted(selTx, intMs)
                                }
                                line.contains("NO_HAL") -> {
                                    lastErr = "Bluetooth HAL не запущен (перезапусти BT)"
                                    onError(lastErr!!)
                                }
                                line.startsWith("ERR ") || line == "FAILED" -> {
                                    lastErr = if (line.contains(" 42 ")) {
                                        "HCI 0x42 (handle сброшен после рестарта BT) — попробуй ещё раз"
                                    } else {
                                        "HCI ошибка: $line"
                                    }
                                    if (!startedReported) onError(lastErr!!)
                                }
                            }
                        }
                    }
                    val rc = proc.waitFor()
                    activeProcess.compareAndSet(proc, null)
                    if (startedReported) {
                        onFinished("Импульс завершён (${durationMs / 1000.0} с)")
                    } else if (rc != 0 && lastErr == null) {
                        onError("hci_probe exited rc=$rc")
                    }
                    delay(200L)
                }.onFailure { e ->
                    activeProcess.set(null)
                    onError("Raw HCI: ${e.message ?: e.javaClass.simpleName}")
                }
            }
        }
        activeJob.set(job)
    }

    fun stop() {
        val stopSeq = requestSeq.incrementAndGet()
        activeJob.getAndSet(null)
        scope.launch {
            mutex.withLock {
                if (requestSeq.get() != stopSeq) return@withLock
                val innerCmd = "PID=\$(pidof $HAL_PROCESS); [ -n \"\$PID\" ] && $REMOTE_BIN \$PID stop"
                RootShell.runRoot(RadioLock.wrapWithFlock(innerCmd, timeoutSec = 5), timeoutSec = 10L)
            }
        }
    }
}
