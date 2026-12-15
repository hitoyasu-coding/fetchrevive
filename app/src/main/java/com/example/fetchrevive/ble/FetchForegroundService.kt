package com.example.fetchrevive.ble

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import androidx.core.app.NotificationCompat
import com.example.fetchrevive.MainActivity
import com.example.fetchrevive.R
import com.example.fetchrevive.devices.DeviceStore

class FetchForegroundService : Service() {
    private val handler = Handler(Looper.getMainLooper())
    private val stopWhenIdle = Runnable {
        val hasConnection = DeviceStore.devices.value.any { it.connected }
        if (!FetchBleManager.state.value.scanning && !hasConnection) {
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onCreate() {
        super.onCreate()
        FetchBleManager.init(this)
        startForeground(NOTIFICATION_ID, buildNotification())
        handler.postDelayed(stopWhenIdle, 25_000)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_DISMISS) {
            FetchBleManager.stopScan()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
            return START_NOT_STICKY
        }
        startForeground(NOTIFICATION_ID, buildNotification())
        handler.removeCallbacks(stopWhenIdle)
        handler.postDelayed(stopWhenIdle, 25_000)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        handler.removeCallbacks(stopWhenIdle)
        super.onDestroy()
    }

    private fun buildNotification(): android.app.Notification {
        val channelId = "fetch_connection"
        if (Build.VERSION.SDK_INT >= 26) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val channel = NotificationChannel(
                channelId,
                getString(com.example.fetchrevive.R.string.notification_channel),
                NotificationManager.IMPORTANCE_LOW
            )
            manager.createNotificationChannel(channel)
        }
        val openApp = PendingIntent.getActivity(
            this,
            1001,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val dismiss = PendingIntent.getService(
            this,
            1002,
            Intent(this, FetchForegroundService::class.java).setAction(ACTION_DISMISS),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.service_title))
            .setContentText(getString(R.string.service_text))
            .setContentIntent(openApp)
            .setDeleteIntent(dismiss)
            .setOngoing(false)
            .setOnlyAlertOnce(true)
            .build()
    }

    companion object {
        private const val NOTIFICATION_ID = 1001
        private const val ACTION_DISMISS = "com.example.fetchrevive.action.DISMISS_CONNECTION_NOTIFICATION"

        fun start(context: Context) {
            val intent = Intent(context, FetchForegroundService::class.java)
            if (Build.VERSION.SDK_INT >= 26) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }
    }
}
