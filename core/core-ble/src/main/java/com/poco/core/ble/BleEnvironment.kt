package com.poco.core.ble

import android.Manifest
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat

sealed class AdvertiserLookupResult {
    data class Ready(val advertiser: BluetoothLeAdvertiser) : AdvertiserLookupResult()
    data object NoPermission : AdvertiserLookupResult()
    data object BtDisabled : AdvertiserLookupResult()
    data object Unsupported : AdvertiserLookupResult()
}

object BleEnvironment {
    fun hasAdvertisePermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_ADVERTISE,
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    fun hasConnectPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            return ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.BLUETOOTH_CONNECT,
            ) == PackageManager.PERMISSION_GRANTED
        }
        return true
    }

    fun getAdvertiser(context: Context): AdvertiserLookupResult {
        if (!hasAdvertisePermission(context)) return AdvertiserLookupResult.NoPermission
        val btManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        val adapter = btManager?.adapter
        if (adapter == null || !adapter.isEnabled) return AdvertiserLookupResult.BtDisabled
        val adv = adapter.bluetoothLeAdvertiser ?: return AdvertiserLookupResult.Unsupported
        return AdvertiserLookupResult.Ready(adv)
    }
}
