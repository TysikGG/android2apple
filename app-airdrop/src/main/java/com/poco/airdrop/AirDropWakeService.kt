package com.poco.airdrop

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class AirDropWakeService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            AirDropBleWake.stopInternal()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }

        ensureChannel()
        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIF_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE,
                )
            } else {
                startForeground(NOTIF_ID, notification)
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed to enter foreground", e)
            stopSelf()
            return START_NOT_STICKY
        }

        val lowPower = intent?.getBooleanExtra(EXTRA_LOW_POWER, true) ?: true
        AirDropBleWake.startInternal(applicationContext, lowPower)
        return START_STICKY
    }

    override fun onDestroy() {
        AirDropBleWake.stopInternal()
        super.onDestroy()
    }

    private fun ensureChannel() {
        val nm = getSystemService(NotificationManager::class.java) ?: return
        if (nm.getNotificationChannel(CHANNEL_ID) == null) {
            val ch = NotificationChannel(
                CHANNEL_ID,
                "AirDrop BLE маячок",
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = "Удерживает BLE-маячок Apple AirDrop для пробуждения iPhone"
                setShowBadge(false)
            }
            nm.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_airdrop_tile)
            .setContentTitle("POCO AirDrop · BLE маячок")
            .setContentText("Пробуждает ближайшие iPhone / Mac для отправки")
            .setOngoing(true)
            .setSilent(true)
            .setContentIntent(openIntent)
            .build()
    }

    companion object {
        private const val TAG = "AirDropWakeService"
        private const val CHANNEL_ID = "poco_airdrop_ble"
        private const val NOTIF_ID = 4301
        private const val ACTION_STOP = "com.poco.airdrop.WAKE_STOP"
        private const val EXTRA_LOW_POWER = "low_power"

        fun sync(context: Context, active: Boolean, lowPower: Boolean) {
            val appCtx = context.applicationContext
            if (active) {
                val intent = Intent(appCtx, AirDropWakeService::class.java)
                    .putExtra(EXTRA_LOW_POWER, lowPower)
                runCatching {
                    ContextCompat.startForegroundService(appCtx, intent)
                }.onFailure {
                    AirDropBleWake.startInternal(appCtx, lowPower)
                }
            } else {
                val intent = Intent(appCtx, AirDropWakeService::class.java).setAction(ACTION_STOP)
                runCatching { appCtx.stopService(intent) }
                AirDropBleWake.stopInternal()
            }
        }
    }
}
