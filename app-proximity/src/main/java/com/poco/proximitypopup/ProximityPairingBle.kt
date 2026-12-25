package com.poco.proximitypopup

import android.bluetooth.BluetoothDevice
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.AdvertisingSet
import android.bluetooth.le.AdvertisingSetCallback
import android.bluetooth.le.AdvertisingSetParameters
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.util.Log
import com.poco.core.ble.AdvertiserLookupResult
import com.poco.core.ble.BleEnvironment
import com.poco.core.ble.RawHciBooster
import com.poco.core.continuity.ContinuityConstants
import com.poco.core.continuity.NearbyActionPackets
import com.poco.core.continuity.ProximityPairingPackets
import com.poco.core.continuity.toHexString
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.security.SecureRandom

/**
 * Sends a single Apple Continuity Proximity Pairing BLE burst (Company ID 0x004C, Type 0x07, Len 0x19)
 * using startAdvertisingSet() in legacy non-connectable/non-scannable mode so the 31-byte legacy
 * PDU carries no Flags AD structure and fits the exact 27-byte manufacturer payload.
 */
object ProximityPairingBle {
    private const val TAG = "ProximityPairingBle"
    private const val APPLE_COMPANY_ID = ContinuityConstants.APPLE_COMPANY_ID

    private val random = SecureRandom()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val lock = Any()
    private var advertiser: BluetoothLeAdvertiser? = null
    private var activeCallback: AdvertisingSetCallback? = null
    private var activeLegacyCallback: AdvertiseCallback? = null
    private var activeSet: AdvertisingSet? = null
    private var autoStopJob: Job? = null
    private var lidOpenCounter: Int = 1

    private val _state = MutableStateFlow(ProximityPopupState.IDLE)
    val state: StateFlow<ProximityPopupState> = _state.asStateFlow()

    private val _lastDetail = MutableStateFlow("Ожидание запуска")
    val lastDetail: StateFlow<String> = _lastDetail.asStateFlow()

    private val _lastHex = MutableStateFlow("")
    val lastHex: StateFlow<String> = _lastHex.asStateFlow()

    private val _remainingMs = MutableStateFlow(0L)
    val remainingMs: StateFlow<Long> = _remainingMs.asStateFlow()

    fun hasPermission(context: Context): Boolean = BleEnvironment.hasAdvertisePermission(context)

    fun buildPayload(config: ProximityBurstConfig, lidCounter: Int): ByteArray =
        ProximityPairingPackets.buildPayload(
            prefixByte = config.prefixByte,
            modelIdHigh = config.model.modelIdHigh,
            modelIdLow = config.model.modelIdLow,
            statusByte = config.statusByte,
            colorByte = config.colorByte,
            leftBatteryPct = config.leftBatteryPct,
            rightBatteryPct = config.rightBatteryPct,
            caseBatteryPct = config.caseBatteryPct,
            caseCharging = config.caseCharging,
            podsCharging = config.podsCharging,
            caseByteOverride = config.caseByteOverride,
            lidCounter = lidCounter,
        )

    fun sendBurst(
        context: Context,
        config: ProximityBurstConfig,
        boostRange: Boolean = false,
        boostTxDbm: Int = 14,
        boostIntervalUnits: Int = 32,
    ): Boolean {
        val currentCounter = synchronized(lock) {
            val c = lidOpenCounter
            lidOpenCounter = (lidOpenCounter + 1) and 0xFF
            c
        }
        val payload = buildPayload(config, currentCounter)
        val desc = "${config.model.label} · lid=$currentCounter"
        return sendRawPayload(
            context = context,
            payload = payload,
            label = desc,
            durationMs = config.durationMs,
            connectable = false,
            scannable = false,
            boostRange = boostRange,
            boostTxDbm = boostTxDbm,
            boostIntervalUnits = boostIntervalUnits,
        )
    }

    fun sendNearbyAction(
        context: Context,
        action: NearbyActionModel,
        durationMs: Long = 5000L,
        boostRange: Boolean = false,
        boostTxDbm: Int = 14,
        boostIntervalUnits: Int = 32,
    ): Boolean {
        val payload = NearbyActionPackets.buildPayload(
            flagsByte = action.flagsByte,
            actionByte = action.actionByte,
        )
        return sendRawPayload(
            context = context,
            payload = payload,
            label = action.label,
            durationMs = durationMs,
            connectable = true,
            scannable = true,
            boostRange = boostRange,
            boostTxDbm = boostTxDbm,
            boostIntervalUnits = boostIntervalUnits,
        )
    }

    fun sendContinuityBeacon(
        context: Context,
        beacon: ContinuityBeaconModel,
        durationMs: Long = 5000L,
        boostRange: Boolean = false,
        boostTxDbm: Int = 14,
        boostIntervalUnits: Int = 32,
    ): Boolean {
        val payload = beacon.payload.copyOf()
        if (beacon == ContinuityBeaconModel.FIND_MY_LOST || beacon == ContinuityBeaconModel.AIRDROP_BEACON) {
            val rnd = ByteArray(4).also { random.nextBytes(it) }
            rnd.copyInto(payload, destinationOffset = payload.size - rnd.size - 1)
        }
        return sendRawPayload(
            context = context,
            payload = payload,
            label = beacon.label,
            durationMs = durationMs,
            connectable = beacon.connectable,
            scannable = beacon.connectable,
            boostRange = boostRange,
            boostTxDbm = boostTxDbm,
            boostIntervalUnits = boostIntervalUnits,
        )
    }

    fun sendRawPayload(
        context: Context,
        payload: ByteArray,
        label: String,
        durationMs: Long = 8000L,
        connectable: Boolean = false,
        scannable: Boolean = false,
        useLegacyApi: Boolean = false,
        companyId: Int = APPLE_COMPANY_ID,
        legacyMode: Boolean = true,
        useScanResponse: Boolean = false,
        startGatt: Boolean = false,
        boostRange: Boolean = false,
        boostTxDbm: Int = 14,
        boostIntervalUnits: Int = 32,
    ): Boolean = synchronized(lock) {
        val appCtx = context.applicationContext
        val adv = when (val lookup = BleEnvironment.getAdvertiser(appCtx)) {
            is AdvertiserLookupResult.NoPermission -> {
                stopLocked("Нет разрешения BLUETOOTH_ADVERTISE")
                _state.value = ProximityPopupState.NO_PERMISSION
                return false
            }
            is AdvertiserLookupResult.BtDisabled -> {
                stopLocked("Bluetooth выключен")
                _state.value = ProximityPopupState.BT_DISABLED
                return false
            }
            is AdvertiserLookupResult.Unsupported -> {
                stopLocked("BluetoothLeAdvertiser недоступен")
                _state.value = ProximityPopupState.UNSUPPORTED
                return false
            }
            is AdvertiserLookupResult.Ready -> lookup.advertiser
        }

        // Stop any previous burst before starting a fresh one
        stopLocked(resetState = false, stopBoost = !boostRange)

        if (startGatt) {
            GattResponder.start(appCtx, modelLabel = label, batteryPercent = 100)
        }

        val hex = payload.toHexString()
        _lastHex.value = "4C 00 $hex"

        Log.i(
            TAG,
            "Starting burst [$label] legacyMode=$legacyMode connectable=$connectable scannable=$scannable " +
                "scanResp=$useScanResponse gatt=$startGatt duration=${durationMs}ms payloadLen=${payload.size} hex=4C 00 $hex",
        )

        if (boostRange) {
            val includeTx = payload.size <= 21
            val adData = RawHciBooster.buildAdData(
                companyId = companyId,
                payload = payload,
                includeTxPowerAd = includeTx,
                txPowerDbm = boostTxDbm,
                includeFlagsAd = connectable && payload.size <= 21,
            )
            _state.value = ProximityPopupState.BROADCASTING
            _lastDetail.value = "Турбо запуск $label…"
            _remainingMs.value = durationMs
            RawHciBooster.start(
                context = appCtx,
                adData = adData,
                txDbm = boostTxDbm,
                intervalUnits = boostIntervalUnits,
                durationMs = durationMs,
                connectable = connectable,
                scannable = scannable,
                onStarted = { selTx, intMs ->
                    scope.launch {
                        _state.value = ProximityPopupState.BROADCASTING
                        _lastDetail.value = "⚡ $label · +$selTx dBm · ${"%.0f".format(intMs)} мс"
                        scheduleAutoStop(durationMs)
                    }
                },
                onFinished = { reason ->
                    scope.launch {
                        synchronized(lock) {
                            autoStopJob?.cancel()
                            autoStopJob = null
                            _remainingMs.value = 0L
                            _state.value = ProximityPopupState.IDLE
                            _lastDetail.value = reason
                        }
                    }
                },
                onError = { msg ->
                    scope.launch {
                        synchronized(lock) {
                            autoStopJob?.cancel()
                            autoStopJob = null
                            _remainingMs.value = 0L
                            _state.value = ProximityPopupState.ERROR
                            _lastDetail.value = msg
                        }
                    }
                },
            )
            return true
        }

        val includeTxInStd = !legacyMode && (
            (!connectable && payload.size <= 23) || (connectable && payload.size <= 20)
            )
        val paramsBuilder = AdvertisingSetParameters.Builder()
            .setLegacyMode(legacyMode)
            .setConnectable(connectable)
            .setScannable(scannable)
            .setIncludeTxPower(includeTxInStd)
            .setPrimaryPhy(BluetoothDevice.PHY_LE_1M)
            .setInterval(AdvertisingSetParameters.INTERVAL_MIN)
            .setTxPowerLevel(AdvertisingSetParameters.TX_POWER_HIGH)
        if (!legacyMode) {
            paramsBuilder.setSecondaryPhy(BluetoothDevice.PHY_LE_1M)
        }
        val params = paramsBuilder.build()

        val manufacturerData = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .addManufacturerData(companyId, payload)
            .build()

        val advData = if (useScanResponse) {
            AdvertiseData.Builder()
                .setIncludeDeviceName(false)
                .setIncludeTxPowerLevel(false)
                .build()
        } else {
            manufacturerData
        }
        val scanResponseData = if (useScanResponse) manufacturerData else null

        if (useLegacyApi) {
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setTxPowerLevel(AdvertiseSettings.ADVERTISE_TX_POWER_HIGH)
                .setConnectable(connectable)
                .setTimeout(0)
                .build()

            val lcb = object : AdvertiseCallback() {
                override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                    Log.i(TAG, "legacy onStartSuccess mode=${settingsInEffect?.mode} tx=${settingsInEffect?.txPowerLevel} conn=${settingsInEffect?.isConnectable}")
                    synchronized(lock) {
                        if (activeLegacyCallback !== this) return
                        _state.value = ProximityPopupState.BROADCASTING
                        _lastDetail.value = "Legacy $label"
                        scheduleAutoStop(durationMs)
                    }
                }

                override fun onStartFailure(errorCode: Int) {
                    Log.w(TAG, "legacy onStartFailure errorCode=$errorCode")
                    synchronized(lock) {
                        if (activeLegacyCallback !== this) return
                        activeLegacyCallback = null
                        advertiser = null
                        _remainingMs.value = 0L
                        _state.value = ProximityPopupState.ERROR
                        _lastDetail.value = "Legacy error=$errorCode"
                    }
                }
            }

            return runCatching {
                advertiser = adv
                activeLegacyCallback = lcb
                _state.value = ProximityPopupState.BROADCASTING
                _lastDetail.value = "Запуск legacy $label…"
                _remainingMs.value = durationMs

                @Suppress("MissingPermission")
                adv.startAdvertising(settings, advData, lcb)
                true
            }.getOrElse { e ->
                Log.e(TAG, "startAdvertising exception", e)
                activeLegacyCallback = null
                advertiser = null
                _remainingMs.value = 0L
                _state.value = ProximityPopupState.ERROR
                _lastDetail.value = "Исключение: ${e.message ?: e.javaClass.simpleName}"
                false
            }
        }

        val cb = object : AdvertisingSetCallback() {
            override fun onAdvertisingSetStarted(
                advertisingSet: AdvertisingSet?,
                txPower: Int,
                status: Int,
            ) {
                Log.i(TAG, "onAdvertisingSetStarted status=$status (${statusLabel(status)}) txPower=$txPower")
                synchronized(lock) {
                    if (activeCallback !== this) return
                    if (status == ADVERTISE_SUCCESS) {
                        activeSet = advertisingSet
                        _state.value = ProximityPopupState.BROADCASTING
                        _lastDetail.value = "Отправка $label · txPower=$txPower"
                        scheduleAutoStop(durationMs)
                    } else {
                        activeCallback = null
                        activeSet = null
                        advertiser = null
                        _remainingMs.value = 0L
                        _state.value = ProximityPopupState.ERROR
                        _lastDetail.value = "Ошибка запуска: status=$status (${statusLabel(status)})"
                    }
                }
            }

            override fun onAdvertisingSetStopped(advertisingSet: AdvertisingSet?) {
                Log.i(TAG, "onAdvertisingSetStopped")
            }
        }

        return runCatching {
            advertiser = adv
            activeCallback = cb
            _state.value = ProximityPopupState.BROADCASTING
            _lastDetail.value = "Запуск $label…"
            _remainingMs.value = durationMs

            @Suppress("MissingPermission")
            adv.startAdvertisingSet(params, advData, scanResponseData, null, null, cb)
            true
        }.getOrElse { e ->
            Log.e(TAG, "startAdvertisingSet exception", e)
            activeCallback = null
            advertiser = null
            _remainingMs.value = 0L
            _state.value = ProximityPopupState.ERROR
            _lastDetail.value = "Исключение: ${e.message ?: e.javaClass.simpleName}"
            false
        }
    }

    fun stop(reason: String = "Остановлено") = synchronized(lock) {
        stopLocked(reason)
    }

    private fun scheduleAutoStop(durationMs: Long) {
        autoStopJob?.cancel()
        autoStopJob = scope.launch {
            val stepMs = 100L
            var left = durationMs.coerceAtLeast(500L)
            while (left > 0L) {
                _remainingMs.value = left
                val wait = minOf(stepMs, left)
                delay(wait)
                left -= wait
            }
            _remainingMs.value = 0L
            stop("Импульс завершён (${durationMs / 1000.0} с)")
        }
    }

    private fun stopLocked(reason: String = "Остановлено", resetState: Boolean = true, stopBoost: Boolean = true) {
        autoStopJob?.cancel()
        autoStopJob = null
        if (stopBoost) {
            RawHciBooster.stop()
        }
        val adv = advertiser
        val cb = activeCallback
        val lcb = activeLegacyCallback
        advertiser = null
        activeCallback = null
        activeLegacyCallback = null
        activeSet = null
        _remainingMs.value = 0L

        if (adv != null && cb != null) {
            runCatching {
                @Suppress("MissingPermission")
                adv.stopAdvertisingSet(cb)
            }.onFailure { e ->
                Log.w(TAG, "stopAdvertisingSet failed", e)
            }
        }
        if (adv != null && lcb != null) {
            runCatching {
                @Suppress("MissingPermission")
                adv.stopAdvertising(lcb)
            }.onFailure { e ->
                Log.w(TAG, "stopAdvertising failed", e)
            }
        }

        if (resetState) {
            _state.value = ProximityPopupState.IDLE
            _lastDetail.value = reason
        }
    }

    private fun statusLabel(status: Int): String = when (status) {
        AdvertisingSetCallback.ADVERTISE_SUCCESS -> "SUCCESS"
        AdvertisingSetCallback.ADVERTISE_FAILED_DATA_TOO_LARGE -> "DATA_TOO_LARGE"
        AdvertisingSetCallback.ADVERTISE_FAILED_TOO_MANY_ADVERTISERS -> "TOO_MANY_ADVERTISERS"
        AdvertisingSetCallback.ADVERTISE_FAILED_ALREADY_STARTED -> "ALREADY_STARTED"
        AdvertisingSetCallback.ADVERTISE_FAILED_INTERNAL_ERROR -> "INTERNAL_ERROR"
        AdvertisingSetCallback.ADVERTISE_FAILED_FEATURE_UNSUPPORTED -> "FEATURE_UNSUPPORTED"
        else -> "UNKNOWN"
    }
}
