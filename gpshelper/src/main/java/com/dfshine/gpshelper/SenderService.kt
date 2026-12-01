package com.dfshine.gpshelper

import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.app.Service
import android.os.Bundle
import android.os.IBinder
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * Runs on the PHONE. Streams its GPS fixes (one JSON line each) to the head
 * unit over TCP. A client must send "HELLO <code>" first, so other devices on
 * the hotspot can't read the location.
 */
class SenderService : Service() {

    private var server: ServerSocket? = null
    private val clients = CopyOnWriteArrayList<OutputStream>()
    private val writer = Executors.newSingleThreadExecutor()
    private var lm: LocationManager? = null
    @Volatile private var running = false

    private val listener = object : LocationListener {
        override fun onLocationChanged(l: Location) = push(l)
        @Deprecated("old API") override fun onStatusChanged(p: String?, s: Int, e: Bundle?) {}
        override fun onProviderEnabled(p: String) {}
        override fun onProviderDisabled(p: String) {}
    }

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (running) return START_NOT_STICKY
        running = true
        Bridge.senderRunning = true
        Bridge.startForegroundCompat(
            this, 1, "مساعد الـ GPS – إرسال", "بيبعت موقع الموبايل للشاشة",
            if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0
        )
        val code = getSharedPreferences(Bridge.PREFS, MODE_PRIVATE).getString("code", "") ?: ""
        Bridge.log("إرسال: بدأ، البورت ${Bridge.PORT}")
        Bridge.senderStatus = "مستني الشاشة تتصل…"
        try {
            lm = getSystemService(LOCATION_SERVICE) as LocationManager
            lm!!.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000L, 0f, listener)
        } catch (e: SecurityException) {
            Bridge.senderStatus = "محتاج صلاحية الموقع"
            Bridge.log("إرسال: SecurityException $e")
        } catch (e: Exception) {
            Bridge.senderStatus = "الـ GPS مش متاح: ${e.message}"
            Bridge.log("إرسال: خطأ GPS $e")
        }
        Thread { acceptLoop(code) }.apply { isDaemon = true }.start()
        return START_NOT_STICKY
    }

    private fun acceptLoop(code: String) {
        try {
            val ss = ServerSocket(Bridge.PORT).also { server = it }
            while (running) {
                val sock = ss.accept()
                Thread { handshake(sock, code) }.apply { isDaemon = true }.start()
            }
        } catch (e: Exception) {
            if (running) { Bridge.senderStatus = "خطأ في السيرفر: ${e.message}"; Bridge.log("إرسال: $e") }
        }
    }

    private fun handshake(sock: Socket, code: String) {
        try {
            sock.soTimeout = 5000
            val first = BufferedReader(InputStreamReader(sock.getInputStream())).readLine()
            if (first != "HELLO $code") {
                Bridge.log("إرسال: رفض اتصال من ${sock.inetAddress?.hostAddress} (الكود غلط: '$first')")
                sock.close(); return
            }
            Bridge.log("إرسال: قبل اتصال من ${sock.inetAddress?.hostAddress}")
            sock.soTimeout = 0
            clients.add(sock.getOutputStream())
            Bridge.senderStatus = "الشاشة متصلة (${clients.size})"
            lm?.getLastKnownLocation(LocationManager.GPS_PROVIDER)?.let { push(it) }
        } catch (e: Exception) {
            runCatching { sock.close() }
        }
    }

    private var fixes = 0

    private fun push(l: Location) {
        if (fixes++ == 0 || fixes % 60 == 0) Bridge.log("إرسال: موقع #$fixes ${l.latitude},${l.longitude} دقة=${l.accuracy}")
        val line = JSONObject()
            .put("lat", l.latitude).put("lon", l.longitude)
            .put("alt", if (l.hasAltitude()) l.altitude else 0.0)
            .put("acc", if (l.hasAccuracy()) l.accuracy.toDouble() else 10.0)
            .put("spd", if (l.hasSpeed()) l.speed.toDouble() else 0.0)
            .put("brg", if (l.hasBearing()) l.bearing.toDouble() else 0.0)
            .toString() + "\n"
        writer.execute {
            for (c in clients) {
                try { c.write(line.toByteArray()); c.flush() }
                catch (e: Exception) { clients.remove(c); Bridge.senderStatus = "مستني الشاشة تتصل…" }
            }
        }
    }

    override fun onDestroy() {
        running = false
        Bridge.senderRunning = false
        Bridge.senderStatus = "متوقف"
        runCatching { lm?.removeUpdates(listener) }
        runCatching { server?.close() }
        clients.forEach { runCatching { it.close() } }
        clients.clear()
        writer.shutdownNow()
        super.onDestroy()
    }
}
