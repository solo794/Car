package com.dfshine.gpshelper

import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.net.wifi.WifiManager
import android.os.IBinder
import android.os.SystemClock
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.InetSocketAddress
import java.net.Socket

/**
 * Runs on the HEAD UNIT. Connects to the phone (by default the hotspot
 * gateway), reads location lines and injects them as mock GPS/network
 * locations so Google Maps etc. see a real position.
 * Requires this app to be selected as "Mock location app".
 */
class ReceiverService : Service() {

    @Volatile private var running = false
    private var sock: Socket? = null
    private lateinit var lm: LocationManager
    private val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER)

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (running) return START_NOT_STICKY
        running = true
        Bridge.receiverRunning = true
        Bridge.startForegroundCompat(
            this, 2, "مساعد الـ GPS – استقبال", "بياخد الموقع من الموبايل",
            if (android.os.Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        )
        Bridge.log("استقبال: بدأ")
        lm = getSystemService(LOCATION_SERVICE) as LocationManager
        Thread { loop() }.apply { isDaemon = true }.start()
        return START_NOT_STICKY
    }

    private fun setupProviders(): Boolean = try {
        for (p in providers) {
            runCatching { lm.removeTestProvider(p) }
            lm.addTestProvider(p, false, false, false, false, true, true, true,
                Criteria.POWER_LOW, Criteria.ACCURACY_FINE)
            lm.setTestProviderEnabled(p, true)
        }
        true
    } catch (e: SecurityException) {
        Bridge.receiverStatus = "اختار التطبيق ده في Select mock location app الأول"
        Bridge.log("استقبال: addTestProvider رفض: $e")
        false
    } catch (e: Exception) {
        Bridge.receiverStatus = "مشكلة في الموقع الوهمي: ${e.message}"
        Bridge.log("استقبال: خطأ موقع وهمي $e")
        false
    }

    private fun loop() {
        val prefs = getSharedPreferences(Bridge.PREFS, MODE_PRIVATE)
        while (running) {
            if (!setupProviders()) { sleep(3000); continue }
            val code = prefs.getString("rxCode", "") ?: ""
            val host = prefs.getString("rxHost", "")?.trim().takeUnless { it.isNullOrEmpty() } ?: gatewayIp()
            if (host == null) { Bridge.receiverStatus = "الشاشة مش متصلة بشبكة (هوتسبوت الموبايل؟)"; sleep(3000); continue }
            try {
                Bridge.receiverStatus = "بيتصل بـ $host…"
                val s = Socket().also { sock = it }
                s.connect(InetSocketAddress(host, Bridge.PORT), 3000)
                s.getOutputStream().apply { write("HELLO $code\n".toByteArray()); flush() }
                Bridge.receiverStatus = "متصل بـ $host – مستني أول موقع…"
                val r = BufferedReader(InputStreamReader(s.getInputStream()))
                while (running) {
                    val line = r.readLine() ?: break
                    if (injected++ == 0) Bridge.log("استقبال: أول موقع وصل: $line")
                    inject(JSONObject(line))
                    Bridge.receiverStatus = "✅ بيستقبل الموقع من $host"
                }
                Bridge.receiverStatus = "الاتصال اتقفل (الكود غلط أو الموبايل وقّف الإرسال)"
            } catch (e: Exception) {
                if (running) {
                    Bridge.receiverStatus = "مش قادر يتصل بـ $host (الإرسال شغال على الموبايل؟)"
                    Bridge.log("استقبال: فشل الاتصال $e")
                }
            } finally {
                runCatching { sock?.close() }
            }
            sleep(2000)
        }
    }

    private var injected = 0

    private fun inject(j: JSONObject) {
        for (p in providers) {
            val l = Location(p).apply {
                latitude = j.getDouble("lat"); longitude = j.getDouble("lon")
                altitude = j.optDouble("alt", 0.0)
                accuracy = j.optDouble("acc", 10.0).toFloat()
                speed = j.optDouble("spd", 0.0).toFloat()
                bearing = j.optDouble("brg", 0.0).toFloat()
                time = System.currentTimeMillis()
                elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            }
            try { lm.setTestProviderLocation(p, l) }
            catch (e: SecurityException) {
                Bridge.receiverStatus = "اختار التطبيق كـ Mock location app"
                Bridge.log("استقبال: setTestProviderLocation رفض $e"); return
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun gatewayIp(): String? = try {
        val g = (applicationContext.getSystemService(WIFI_SERVICE) as WifiManager).dhcpInfo.gateway
        if (g == 0) null else "${g and 0xff}.${g shr 8 and 0xff}.${g shr 16 and 0xff}.${g shr 24 and 0xff}"
    } catch (e: Exception) { null }

    private fun sleep(ms: Long) { try { Thread.sleep(ms) } catch (_: InterruptedException) {} }

    override fun onDestroy() {
        running = false
        Bridge.receiverRunning = false
        Bridge.receiverStatus = "متوقف"
        runCatching { sock?.close() }
        for (p in providers) runCatching { lm.removeTestProvider(p) }
        super.onDestroy()
    }
}
