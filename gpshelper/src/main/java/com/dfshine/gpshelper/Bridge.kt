package com.dfshine.gpshelper

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.os.Build

/** Shared constants and the status strings the UI polls. */
object Bridge {
    const val PORT = 8765
    const val PREFS = "gps"
    const val CHANNEL = "gps_bridge"

    @Volatile var senderStatus: String = "متوقف"
    @Volatile var receiverStatus: String = "متوقف"
    @Volatile var senderRunning = false
    @Volatile var receiverRunning = false

    fun startForegroundCompat(s: Service, id: Int, title: String, text: String, type: Int) {
        val nm = s.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val b = if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "نقل الموقع", NotificationManager.IMPORTANCE_LOW))
            Notification.Builder(s, CHANNEL)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(s)
        }
        val n = b.setContentTitle(title).setContentText(text)
            .setSmallIcon(android.R.drawable.ic_menu_mylocation).setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 29) s.startForeground(id, n, type) else s.startForeground(id, n)
    }
}
