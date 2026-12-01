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
        set(v) { if (v != field) { field = v; log("إرسال: $v") } }
    @Volatile var receiverStatus: String = "متوقف"
        set(v) { if (v != field) { field = v; log("استقبال: $v") } }
    @Volatile var senderRunning = false
    @Volatile var receiverRunning = false

    private val lines = ArrayDeque<String>()
    private val fmt = java.text.SimpleDateFormat("HH:mm:ss", java.util.Locale.US)

    /** Timestamped ring buffer shown in the UI and included in the shareable report. */
    @Synchronized fun log(msg: String) {
        lines.addLast(fmt.format(java.util.Date()) + "  " + msg)
        while (lines.size > 300) lines.removeFirst()
    }

    @Synchronized fun dump(): String = lines.joinToString("\n")
    @Synchronized fun tail(n: Int): String = lines.toList().takeLast(n).joinToString("\n")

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
