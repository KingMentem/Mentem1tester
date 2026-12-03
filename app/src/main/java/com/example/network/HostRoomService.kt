package com.example.network

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.example.MainActivity
import com.example.R
import com.example.util.ltr

/**
 * Foreground dataSync service keeping the Referee's LAN TCP/WebSocket server active
 * if the Referee briefly switches apps or locks the screen.
 */
class HostRoomService : Service() {

    private var wifiLock: WifiManager.WifiLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            releaseWifiLock()
            stopForegroundCompat()
            stopSelf()
            return START_NOT_STICKY
        }

        val roomName = intent?.getStringExtra(EXTRA_ROOM_NAME).orEmpty().ifBlank { "غرفة المسابقة" }
        val roomCode = intent?.getStringExtra(EXTRA_ROOM_CODE).orEmpty()
        val playerCount = intent?.getIntExtra(EXTRA_PLAYER_COUNT, 0) ?: 0

        acquireWifiLock()
        ensureNotificationChannel()
        val notification = buildNotification(roomName, roomCode, playerCount)
        val serviceType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
        } else {
            0
        }
        // Never crash the room host if POST_NOTIFICATIONS is denied or restricted on a device.
        runCatching {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification, serviceType)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        releaseWifiLock()
        super.onDestroy()
    }

    @Suppress("DEPRECATION")
    private fun acquireWifiLock() {
        runCatching {
            if (wifiLock?.isHeld == true) return
            val wm = applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager ?: return
            wifiLock = wm.createWifiLock(
                WifiManager.WIFI_MODE_FULL_HIGH_PERF,
                "MentemVs:HostWifiLock"
            ).apply {
                setReferenceCounted(false)
                acquire()
            }
        }
    }

    private fun releaseWifiLock() {
        runCatching {
            if (wifiLock?.isHeld == true) {
                wifiLock?.release()
            }
        }
        wifiLock = null
    }

    private fun stopForegroundCompat() {
        runCatching {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                val nm = getSystemService(NotificationManager::class.java) ?: return
                val existing = nm.getNotificationChannel(CHANNEL_ID)
                if (existing == null) {
                    val channel = NotificationChannel(
                        CHANNEL_ID,
                        "غرفة الحكم (Mentem Vs)",
                        NotificationManager.IMPORTANCE_LOW
                    ).apply {
                        description = "يبقي اتصال الغرفة المحلية مفتوحاً للاعبين أثناء إدارة المسابقة"
                        setShowBadge(false)
                    }
                    nm.createNotificationChannel(channel)
                }
            }
        }
    }

    private fun buildNotification(
        roomName: String,
        roomCode: String,
        playerCount: Int
    ): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentPendingIntent = PendingIntent.getActivity(
            this,
            0,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val contentText = formatNotificationText(
            roomCode = roomCode,
            playerCount = playerCount
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("Mentem Vs — $roomName")
            .setContentText(contentText)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setSilent(true)
            .setContentIntent(contentPendingIntent)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    companion object {
        private const val CHANNEL_ID = "mentem_host_room_channel"
        private const val NOTIFICATION_ID = 8989
        private const val ACTION_START_OR_UPDATE = "com.example.action.HOST_START"
        private const val ACTION_STOP = "com.example.action.HOST_STOP"
        private const val EXTRA_ROOM_NAME = "extra_room_name"
        private const val EXTRA_ROOM_CODE = "extra_room_code"
        private const val EXTRA_PLAYER_COUNT = "extra_player_count"

        internal fun formatNotificationText(
            roomCode: String,
            playerCount: Int
        ): String {
            val parts = buildList {
                if (roomCode.isNotBlank()) add("كود: ${ltr(roomCode)}")
                add("$playerCount لاعب متصل")
            }
            return parts.joinToString(" • ")
        }

        fun startOrUpdate(
            context: Context,
            roomName: String,
            roomCode: String?,
            playerCount: Int
        ) {
            val appCtx = context.applicationContext
            val intent = Intent(appCtx, HostRoomService::class.java).apply {
                action = ACTION_START_OR_UPDATE
                putExtra(EXTRA_ROOM_NAME, roomName)
                putExtra(EXTRA_ROOM_CODE, roomCode ?: "")
                putExtra(EXTRA_PLAYER_COUNT, playerCount)
            }
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    appCtx.startForegroundService(intent)
                } else {
                    appCtx.startService(intent)
                }
            }
        }

        fun stop(context: Context) {
            val appCtx = context.applicationContext
            runCatching {
                appCtx.stopService(Intent(appCtx, HostRoomService::class.java))
            }
        }
    }
}
