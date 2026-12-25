package com.poco.airdrop

import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.util.Log
import com.poco.core.ble.AdvertiserLookupResult
import com.poco.core.ble.BleEnvironment
import com.poco.core.continuity.AirDropPackets
import com.poco.core.continuity.ContinuityConstants
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Broadcasts Apple Continuity AirDrop BLE wake-up advertisements
 * (Company ID 0x004C, Type 0x05, Len 0x12) so nearby iPhones/Macs wake port 8770.
 * Broadcasts modern VERSION_3 (0x40 + 3-byte tag + 0x03) plus legacy VERSION_1 (0x01)
 * using a second advertising set when supported.
 */
object AirDropBleWake {
    private const val TAG = "PocoAirDropBle"
    private const val APPLE_COMPANY_ID = ContinuityConstants.APPLE_COMPANY_ID

    private fun buildV3Payload(): ByteArray = AirDropPackets.buildV3()

    private val AIRDROP_WAKE_V2_PAYLOAD = AirDropPackets.buildV2()

    private val AIRDROP_WAKE_V1_PAYLOAD = AirDropPackets.buildV1()

    private val lock = Any()
    private var advertiser: BluetoothLeAdvertiser? = null
    private var activeCallbacks = mutableListOf<AdvertiseCallback>()
    private var activeLowPower: Boolean? = null
    private var shareActive = false
    private var discoverableActive = false

    private val _state = MutableStateFlow(BleWakeState.OFF)
    val state: StateFlow<BleWakeState> = _state.asStateFlow()

    fun hasPermission(context: Context): Boolean = BleEnvironment.hasAdvertisePermission(context)

    fun isDiscoverableEnabled(): Boolean = synchronized(lock) { discoverableActive }

    fun setShareActive(context: Context, active: Boolean): Boolean = synchronized(lock) {
        shareActive = active
        syncLocked(context.applicationContext)
    }

    fun setDiscoverableActive(context: Context, active: Boolean): Boolean = synchronized(lock) {
        discoverableActive = active
        syncLocked(context.applicationContext)
    }

    internal fun startInternal(context: Context, lowPower: Boolean): Boolean = synchronized(lock) {
        startLocked(context.applicationContext, lowPower)
    }

    internal fun stopInternal() = synchronized(lock) {
        stopLocked()
    }

    private fun syncLocked(appContext: Context): Boolean = when {
        shareActive -> {
            AirDropWakeService.sync(appContext, active = true, lowPower = false)
            startLocked(appContext, lowPower = false)
        }
        discoverableActive -> {
            AirDropWakeService.sync(appContext, active = true, lowPower = true)
            true
        }
        else -> {
            AirDropWakeService.sync(appContext, active = false, lowPower = true)
            false
        }
    }

    private fun startLocked(appContext: Context, lowPower: Boolean): Boolean {
        val adv = when (val lookup = BleEnvironment.getAdvertiser(appContext)) {
            is AdvertiserLookupResult.NoPermission -> {
                stopLocked()
                _state.value = BleWakeState.NO_PERMISSION
                return false
            }
            is AdvertiserLookupResult.BtDisabled -> {
                stopLocked()
                _state.value = BleWakeState.BT_DISABLED
                return false
            }
            is AdvertiserLookupResult.Unsupported -> {
                _state.value = BleWakeState.UNSUPPORTED
                return false
            }
            is AdvertiserLookupResult.Ready -> lookup.advertiser
        }

        if (activeCallbacks.isNotEmpty() && activeLowPower == lowPower) {
            _state.value = if (lowPower) BleWakeState.ACTIVE_LOW_POWER else BleWakeState.ACTIVE_HIGH_POWER
            return true
        }
        if (activeCallbacks.isNotEmpty()) {
            stopLocked()
        }

        val settings = AdvertiseSettings.Builder()
            .setAdvertiseMode(
                if (lowPower) AdvertiseSettings.ADVERTISE_MODE_BALANCED
                else AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY,
            )
            .setTxPowerLevel(
                if (lowPower) AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM
                else AdvertiseSettings.ADVERTISE_TX_POWER_HIGH,
            )
            .setConnectable(true)
            .setTimeout(0)
            .build()

        val v3Started = startOne(adv, settings, buildV3Payload(), "v3", lowPower)
        val v2Started = startOne(adv, settings, AIRDROP_WAKE_V2_PAYLOAD, "v2", lowPower)
        val v1Started = startOne(adv, settings, AIRDROP_WAKE_V1_PAYLOAD, "v1", lowPower)
        return if (v3Started || v2Started || v1Started) {
            advertiser = adv
            activeLowPower = lowPower
            _state.value = if (lowPower) BleWakeState.ACTIVE_LOW_POWER else BleWakeState.ACTIVE_HIGH_POWER
            true
        } else {
            _state.value = BleWakeState.ERROR
            false
        }
    }

    private fun startOne(
        adv: BluetoothLeAdvertiser,
        settings: AdvertiseSettings,
        payload: ByteArray,
        label: String,
        lowPower: Boolean,
    ): Boolean {
        val data = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .addManufacturerData(APPLE_COMPANY_ID, payload)
            .build()

        val cb = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                Log.i(TAG, "BLE wake $label started (lowPower=$lowPower)")
                _state.value = if (lowPower) BleWakeState.ACTIVE_LOW_POWER else BleWakeState.ACTIVE_HIGH_POWER
            }

            override fun onStartFailure(errorCode: Int) {
                Log.w(TAG, "BLE wake $label failed: code=$errorCode")
                synchronized(lock) {
                    activeCallbacks.remove(this)
                    if (activeCallbacks.isEmpty()) {
                        advertiser = null
                        activeLowPower = null
                        _state.value = BleWakeState.ERROR
                    }
                }
            }
        }

        return runCatching {
            @Suppress("MissingPermission")
            adv.startAdvertising(settings, data, cb)
            activeCallbacks.add(cb)
            true
        }.getOrElse { e ->
            Log.w(TAG, "BLE $label startAdvertising exception", e)
            false
        }
    }

    private fun stopLocked() {
        val adv = advertiser
        val callbacks = activeCallbacks.toList()
        activeCallbacks.clear()
        advertiser = null
        activeLowPower = null
        if (adv != null) {
            for (cb in callbacks) {
                runCatching {
                    @Suppress("MissingPermission")
                    adv.stopAdvertising(cb)
                }
            }
        }
        _state.value = BleWakeState.OFF
    }
}
