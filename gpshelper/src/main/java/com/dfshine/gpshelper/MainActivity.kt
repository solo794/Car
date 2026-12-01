package com.dfshine.gpshelper

import android.app.Activity
import android.app.AppOpsManager
import android.content.ComponentName
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.location.LocationManager
import android.os.Bundle
import android.os.Process
import android.provider.Settings
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.EditText
import android.widget.Toast
import android.Manifest
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import android.text.InputType

/**
 * One screen, no dependencies. Its job is to get the user to the
 * "Select mock location app" setting on a head unit whose Settings app hides
 * Developer options, and to show whether the setup is done.
 */
class MainActivity : Activity() {

    private lateinit var status: TextView
    private lateinit var txStatus: TextView
    private lateinit var rxStatus: TextView
    private lateinit var txBtn: Button
    private lateinit var rxBtn: Button
    private val ui = Handler(Looper.getMainLooper())
    private val tick = object : Runnable {
        override fun run() { refreshBridge(); ui.postDelayed(this, 1000) }
    }
    private val prefs by lazy { getSharedPreferences(Bridge.PREFS, MODE_PRIVATE) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad, pad, pad)
            layoutDirection = View.LAYOUT_DIRECTION_RTL
        }
        root.addView(text("مساعد الـ GPS", 26f, bold = true))
        root.addView(text("بيوصّلك لإعدادات \"الموقع الوهمي\" المخفية في الشاشة، عشان تاخد الـ GPS من الموبايل.", 15f))
        status = text("", 16f).apply { setPadding(0, pad / 2, 0, pad / 2) }
        root.addView(status)

        root.addView(button("١) افتح خيارات المطوّر") { openDeveloperSettings() })
        root.addView(button("٢) لو مفتحتش: افتح \"عن الجهاز\" (دوس ٧ مرات على رقم الإصدار)") {
            launch(Intent(Settings.ACTION_DEVICE_INFO_SETTINGS))
        })
        root.addView(button("٣) إعدادات الموقع") { launch(Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)) })
        root.addView(text(
            "بعد ما تفتح خيارات المطوّر: دوّر على \"Select mock location app\" واختار \"مساعد الـ GPS\". " +
                "الحالة فوق بتتحدّث لما ترجع للتطبيق.", 14f
        ))
        root.addView(text(
            "لو الشاشة مقفولة تماماً، من الكمبيوتر بـ adb:\n" +
                "adb shell settings put global development_settings_enabled 1\n" +
                "adb shell appops set com.dfshine.gpshelper android:mock_location allow", 12f
        ).apply { typeface = Typeface.MONOSPACE; layoutDirection = View.LAYOUT_DIRECTION_LTR; gravity = Gravity.START })

        addBridgeSections(root, pad)
        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
        ui.post(tick)
    }

    override fun onPause() {
        ui.removeCallbacks(tick)
        super.onPause()
    }

    private fun addBridgeSections(root: LinearLayout, pad: Int) {
        if (prefs.getString("code", "").isNullOrEmpty())
            prefs.edit().putString("code", (1000..9999).random().toString()).apply()

        root.addView(text("— نقل الموقع من الموبايل —", 20f, bold = true).apply { setPadding(0, pad, 0, 4) })
        root.addView(text("نزّل نفس التطبيق على الموبايل والشاشة. الشاشة لازم تكون متوصلة بهوتسبوت الموبايل.", 14f))

        root.addView(text("على الموبايل (إرسال)", 17f, bold = true))
        root.addView(text("الكود: " + prefs.getString("code", ""), 22f, bold = true))
        txBtn = button("") { toggleSender() }
        txStatus = text("", 14f)
        root.addView(txBtn); root.addView(txStatus)

        root.addView(text("على الشاشة (استقبال)", 17f, bold = true).apply { setPadding(0, pad / 2, 0, 4) })
        val codeIn = EditText(this).apply {
            hint = "الكود اللي ظاهر على الموبايل"
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(prefs.getString("rxCode", ""))
        }
        val hostIn = EditText(this).apply {
            hint = "عنوان الموبايل (سيبه فاضي = تلقائي)"
            layoutDirection = View.LAYOUT_DIRECTION_LTR
            setText(prefs.getString("rxHost", ""))
        }
        root.addView(codeIn); root.addView(hostIn)
        rxBtn = button("") {
            prefs.edit().putString("rxCode", codeIn.text.toString().trim())
                .putString("rxHost", hostIn.text.toString().trim()).apply()
            if (Bridge.receiverRunning) stopService(Intent(this, ReceiverService::class.java))
            else startService(Intent(this, ReceiverService::class.java))
            ui.postDelayed({ refreshBridge() }, 300)
        }
        rxStatus = text("", 14f)
        root.addView(rxBtn); root.addView(rxStatus)
    }

    private fun toggleSender() {
        if (Bridge.senderRunning) { stopService(Intent(this, SenderService::class.java)); return }
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.POST_NOTIFICATIONS), 1)
            return
        }
        startService(Intent(this, SenderService::class.java))
        ui.postDelayed({ refreshBridge() }, 300)
    }

    override fun onRequestPermissionsResult(code: Int, perms: Array<out String>, res: IntArray) {
        super.onRequestPermissionsResult(code, perms, res)
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED) toggleSender()
    }

    private fun refreshBridge() {
        txBtn.text = if (Bridge.senderRunning) "إيقاف الإرسال" else "ابدأ الإرسال"
        txStatus.text = "الحالة: " + Bridge.senderStatus
        rxBtn.text = if (Bridge.receiverRunning) "إيقاف الاستقبال" else "ابدأ الاستقبال"
        rxStatus.text = "الحالة: " + Bridge.receiverStatus
    }

    private fun refreshStatus() {
        val dev = Settings.Global.getInt(contentResolver, Settings.Global.DEVELOPMENT_SETTINGS_ENABLED, 0) == 1
        val mock = runCatching {
            val ops = getSystemService(APP_OPS_SERVICE) as AppOpsManager
            @Suppress("DEPRECATION")
            ops.checkOpNoThrow("android:mock_location", Process.myUid(), packageName) == AppOpsManager.MODE_ALLOWED
        }.getOrDefault(false)
        val loc = runCatching {
            (getSystemService(LOCATION_SERVICE) as LocationManager).isLocationEnabled
        }.getOrDefault(false)
        status.text = listOf(
            line(dev, "خيارات المطوّر مفعّلة"),
            line(mock, "التطبيق ده مختار كـ Mock location app"),
            line(loc, "خدمة الموقع شغالة")
        ).joinToString("\n")
    }

    private fun line(ok: Boolean, label: String) = (if (ok) "✅ " else "❌ ") + label

    /** Tries the official intent, then the activity names different Android/OEM builds use. */
    private fun openDeveloperSettings() {
        val attempts = listOf(
            Intent(Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS),
            Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.DevelopmentSettings")),
            Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.Settings\$DevelopmentSettingsActivity")),
            Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.Settings\$DevelopmentSettingsDashboardActivity")),
            Intent().setComponent(ComponentName("com.android.settings", "com.android.settings.Settings"))
                .putExtra(":settings:show_fragment", "com.android.settings.development.DevelopmentSettingsDashboardFragment")
        )
        for (i in attempts) if (launch(i, quiet = true)) return
        Toast.makeText(
            this,
            "الشاشة مش بتسمح بفتحها. جرّب الخطوة ٢ (٧ ضغطات) أو أوامر adb تحت.",
            Toast.LENGTH_LONG
        ).show()
    }

    private fun launch(intent: Intent, quiet: Boolean = false): Boolean = try {
        startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        true
    } catch (e: Exception) {
        if (!quiet) Toast.makeText(this, "الشاشة دي مفيهاش الصفحة دي", Toast.LENGTH_SHORT).show()
        false
    }

    private fun text(s: String, size: Float, bold: Boolean = false) = TextView(this).apply {
        text = s
        textSize = size
        if (bold) typeface = Typeface.DEFAULT_BOLD
        setPadding(0, 8, 0, 8)
    }

    private fun button(label: String, onClick: () -> Unit) = Button(this).apply {
        text = label
        isAllCaps = false
        setTextColor(Color.BLACK)
        setOnClickListener { onClick() }
    }
}
