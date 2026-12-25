package com.poco.proximitypopup

import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.util.Log
import com.poco.core.ble.BleEnvironment
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Lightweight BLE GATT Server exposing standard Device Information (0x180A) and
 * Battery Service (0x180F) while logging every incoming connection, read, write,
 * and MTU event so we can observe what iOS actually sends after tapping "Connect".
 */
object GattResponder {
    private const val TAG = "GattResponder"

    val DIS_SERVICE_UUID: UUID = UUID.fromString("0000180a-0000-1000-8000-00805f9b34fb")
    private val MANUFACTURER_NAME_UUID: UUID = UUID.fromString("00002a29-0000-1000-8000-00805f9b34fb")
    private val MODEL_NUMBER_UUID: UUID = UUID.fromString("00002a24-0000-1000-8000-00805f9b34fb")

    val BATTERY_SERVICE_UUID: UUID = UUID.fromString("0000180f-0000-1000-8000-00805f9b34fb")
    private val BATTERY_LEVEL_UUID: UUID = UUID.fromString("00002a19-0000-1000-8000-00805f9b34fb")

    private val lock = Any()
    private var gattServer: BluetoothGattServer? = null
    private var batteryPct: Int = 100
    private var modelNumber: String = "A2084"

    private val _running = MutableStateFlow(false)
    val running: StateFlow<Boolean> = _running.asStateFlow()

    private val _connectionCount = MutableStateFlow(0)
    val connectionCount: StateFlow<Int> = _connectionCount.asStateFlow()

    private val _lastEvent = MutableStateFlow("GATT сервер не запущен")
    val lastEvent: StateFlow<String> = _lastEvent.asStateFlow()

    fun hasConnectPermission(context: Context): Boolean = BleEnvironment.hasConnectPermission(context)

    @Suppress("MissingPermission")
    fun start(context: Context, modelLabel: String = "AirPods Pro", batteryPercent: Int = 100): Boolean =
        synchronized(lock) {
            val appCtx = context.applicationContext
            if (!hasConnectPermission(appCtx)) {
                _lastEvent.value = "Нет разрешения BLUETOOTH_CONNECT"
                return false
            }

            batteryPct = batteryPercent.coerceIn(0, 100)
            modelNumber = when {
                modelLabel.contains("Pro 3", ignoreCase = true) -> "A3063"
                modelLabel.contains("Pro 2", ignoreCase = true) -> "A2968"
                modelLabel.contains("Pro", ignoreCase = true) -> "A2084"
                modelLabel.contains("Max", ignoreCase = true) -> "A2096"
                modelLabel.contains("AirPods 4", ignoreCase = true) -> "A3053"
                modelLabel.contains("AirPods 3", ignoreCase = true) -> "A2565"
                modelLabel.contains("AirPods 2", ignoreCase = true) -> "A2032"
                else -> "A1523"
            }

            stopLocked()

            val btManager = appCtx.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
                ?: run {
                    _lastEvent.value = "BluetoothManager недоступен"
                    return false
                }

            val callback = object : BluetoothGattServerCallback() {
                override fun onConnectionStateChange(device: BluetoothDevice?, status: Int, newState: Int) {
                    val addr = device?.address ?: "unknown"
                    val stateStr = if (newState == BluetoothProfile.STATE_CONNECTED) "CONNECTED" else "DISCONNECTED"
                    Log.i(TAG, "onConnectionStateChange addr=$addr status=$status state=$stateStr")
                    if (newState == BluetoothProfile.STATE_CONNECTED) {
                        _connectionCount.value += 1
                    }
                    _lastEvent.value = "$stateStr $addr (status=$status)"
                }

                override fun onServiceAdded(status: Int, service: BluetoothGattService?) {
                    Log.i(TAG, "onServiceAdded uuid=${service?.uuid} status=$status")
                }

                override fun onCharacteristicReadRequest(
                    device: BluetoothDevice?,
                    requestId: Int,
                    offset: Int,
                    characteristic: BluetoothGattCharacteristic?,
                ) {
                    val uuid = characteristic?.uuid
                    val payload = when (uuid) {
                        MANUFACTURER_NAME_UUID -> "Apple Inc.".toByteArray(Charsets.UTF_8)
                        MODEL_NUMBER_UUID -> modelNumber.toByteArray(Charsets.UTF_8)
                        BATTERY_LEVEL_UUID -> byteArrayOf((batteryPct and 0xFF).toByte())
                        else -> ByteArray(0)
                    }
                    val sliced = if (offset < payload.size) payload.copyOfRange(offset, payload.size) else ByteArray(0)
                    Log.i(TAG, "READ uuid=$uuid from=${device?.address} offset=$offset -> ${sliced.size}B")
                    _lastEvent.value = "READ ${uuid?.toString()?.substring(4, 8)} от ${device?.address}"
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, sliced)
                }

                override fun onCharacteristicWriteRequest(
                    device: BluetoothDevice?,
                    requestId: Int,
                    characteristic: BluetoothGattCharacteristic?,
                    preparedWrite: Boolean,
                    responseNeeded: Boolean,
                    offset: Int,
                    value: ByteArray?,
                ) {
                    val hex = value?.joinToString(" ") { "%02X".format(it) } ?: ""
                    Log.i(TAG, "WRITE uuid=${characteristic?.uuid} from=${device?.address} hex=$hex")
                    _lastEvent.value = "WRITE ${characteristic?.uuid?.toString()?.substring(4, 8)}: $hex"
                    if (responseNeeded) {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
                    }
                }

                override fun onDescriptorWriteRequest(
                    device: BluetoothDevice?,
                    requestId: Int,
                    descriptor: BluetoothGattDescriptor?,
                    preparedWrite: Boolean,
                    responseNeeded: Boolean,
                    offset: Int,
                    value: ByteArray?,
                ) {
                    val hex = value?.joinToString(" ") { "%02X".format(it) } ?: ""
                    Log.i(TAG, "DESC_WRITE uuid=${descriptor?.uuid} from=${device?.address} hex=$hex")
                    if (responseNeeded) {
                        gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, null)
                    }
                }

                override fun onMtuChanged(device: BluetoothDevice?, mtu: Int) {
                    Log.i(TAG, "onMtuChanged from=${device?.address} mtu=$mtu")
                    _lastEvent.value = "MTU=$mtu от ${device?.address}"
                }
            }

            val server = runCatching { btManager.openGattServer(appCtx, callback) }.getOrNull()
                ?: run {
                    _lastEvent.value = "Не удалось открыть GATT сервер"
                    return false
                }

            val dis = BluetoothGattService(DIS_SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
                addCharacteristic(
                    BluetoothGattCharacteristic(
                        MANUFACTURER_NAME_UUID,
                        BluetoothGattCharacteristic.PROPERTY_READ,
                        BluetoothGattCharacteristic.PERMISSION_READ,
                    ),
                )
                addCharacteristic(
                    BluetoothGattCharacteristic(
                        MODEL_NUMBER_UUID,
                        BluetoothGattCharacteristic.PROPERTY_READ,
                        BluetoothGattCharacteristic.PERMISSION_READ,
                    ),
                )
            }
            val bas = BluetoothGattService(BATTERY_SERVICE_UUID, BluetoothGattService.SERVICE_TYPE_PRIMARY).apply {
                addCharacteristic(
                    BluetoothGattCharacteristic(
                        BATTERY_LEVEL_UUID,
                        BluetoothGattCharacteristic.PROPERTY_READ,
                        BluetoothGattCharacteristic.PERMISSION_READ,
                    ),
                )
            }

            server.addService(dis)
            server.addService(bas)

            gattServer = server
            _running.value = true
            _lastEvent.value = "GATT активен ($modelNumber, $batteryPct%)"
            Log.i(TAG, "GattResponder started model=$modelNumber battery=$batteryPct%")
            true
        }

    fun stop() = synchronized(lock) {
        stopLocked()
    }

    @Suppress("MissingPermission")
    private fun stopLocked() {
        val s = gattServer
        gattServer = null
        if (s != null) {
            runCatching { s.clearServices() }
            runCatching { s.close() }
        }
        _running.value = false
    }
}
