package com.chatposter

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
import com.chatposter.i18n.AppLocalization

/**
 * Lightweight Foreground Service that keeps the app process and its pure-Go
 * `libmessenger_bridge.so` child process alive with active network sockets when the
 * user switches to WhatsApp/MAX to complete device pairing or while a broadcast runs.
 */
class BridgeKeepAliveService : Service() {

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ensureNotificationChannel()
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            this.flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val s = AppLocalization.strings
        val notification = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Chat Poster")
            .setContentText(s.keepAliveNotificationText)
            .setSmallIcon(android.R.drawable.stat_notify_sync)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            startForeground(NOTIF_ID, notification)
        }
        return START_NOT_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun ensureNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java) ?: return
        val s = AppLocalization.strings
        if (manager.getNotificationChannel(CHANNEL_ID) == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                s.keepAliveChannelName,
                NotificationManager.IMPORTANCE_LOW,
            ).apply {
                description = s.keepAliveChannelDescription
                setShowBadge(false)
            }
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        private const val CHANNEL_ID = "chat_poster_bridge"
        private const val NOTIF_ID = 1001

        fun start(context: Context) {
            runCatching {
                val intent = Intent(context, BridgeKeepAliveService::class.java)
                context.startForegroundService(intent)
            }
        }

        fun stop(context: Context) {
            runCatching {
                context.stopService(Intent(context, BridgeKeepAliveService::class.java))
            }
        }
    }
}
