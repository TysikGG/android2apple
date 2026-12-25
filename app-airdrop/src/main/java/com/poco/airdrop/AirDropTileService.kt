package com.poco.airdrop

import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class AirDropTileService : TileService() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onStartListening() {
        super.onStartListening()
        scope.launch {
            val status = PocoAirDropBackend.fetchStatus()
            updateTile(status.isRunning, status.kernel.channel)
        }
    }

    override fun onClick() {
        super.onClick()
        val tile = qsTile ?: return
        tile.state = Tile.STATE_UNAVAILABLE
        tile.subtitle = "…"
        tile.updateTile()
        scope.launch {
            val current = PocoAirDropBackend.fetchStatus()
            if (current.isRunning) {
                PocoAirDropBackend.stopAirDrop()
                AirDropBleWake.setDiscoverableActive(applicationContext, false)
                updateTile(false, 0)
            } else {
                PocoAirDropBackend.startAirDrop(channel = 6, rateMbps = 36)
                if (AirDropBleWake.hasPermission(applicationContext)) {
                    AirDropBleWake.setDiscoverableActive(applicationContext, true)
                }
                val after = PocoAirDropBackend.fetchStatus()
                updateTile(after.isRunning, after.kernel.channel)
            }
        }
    }

    private fun updateTile(running: Boolean, channel: Int) {
        val tile = qsTile ?: return
        tile.state = if (running) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = "AirDrop"
        tile.subtitle = if (running) "Ch $channel" else "Выкл"
        tile.updateTile()
    }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }
}
