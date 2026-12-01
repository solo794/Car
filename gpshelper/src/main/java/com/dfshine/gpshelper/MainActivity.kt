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
import android.widget.Toast

/**
 * One screen, no dependencies. Its job is to get the user to the
 * "Select mock location app" setting on a head unit whose Settings app hides
 * Developer options, and to show whether the setup is done.
 */
class MainActivity : Activity() {

    private lateinit var status: TextView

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

        setContentView(ScrollView(this).apply { addView(root) })
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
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
