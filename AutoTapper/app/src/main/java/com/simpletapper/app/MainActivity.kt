package com.simpletapper.app

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val rows = ArrayList<LinearLayout>()
    private val fields = ArrayList<EditText>()
    private lateinit var status: TextView
    private lateinit var startBtn: Button

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(20), dp(20), dp(20))
        }
        setContentView(ScrollView(this).apply { addView(root) })

        fun text(s: String, size: Float = 15f, bold: Boolean = false) = TextView(this).apply {
            text = s; textSize = size
            if (bold) setTypeface(typeface, android.graphics.Typeface.BOLD)
            setPadding(0, dp(8), 0, dp(4))
        }

        root.addView(text("Simple Auto Tapper", 24f, true))
        root.addView(text("Kitne floating tap buttons chahiye?", 16f, true))

        val group = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        for (n in 2..4) {
            group.addView(RadioButton(this).apply { id = 100 + n; text = "$n Buttons" })
        }
        group.check(100 + Prefs.count(this))
        root.addView(group)

        root.addView(text("Har button ka countdown (seconds):", 16f, true))
        for (i in 0..3) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply { text = "Button ${i + 1}  →"; textSize = 15f },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val et = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(Prefs.seconds(this@MainActivity, i).toString())
                gravity = Gravity.CENTER
            }
            row.addView(et, LinearLayout.LayoutParams(dp(100), LinearLayout.LayoutParams.WRAP_CONTENT))
            root.addView(row)
            rows.add(row); fields.add(et)
        }
        updateRows(Prefs.count(this))
        group.setOnCheckedChangeListener { _, id ->
            Prefs.setCount(this, id - 100)
            updateRows(id - 100)
        }

        root.addView(text("Setup", 16f, true))
        status = text("", 14f)
        root.addView(status)

        root.addView(Button(this).apply {
            text = "1. Overlay permission do"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")))
            }
        })
        root.addView(Button(this).apply {
            text = "2. Accessibility service ON karo"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        startBtn = Button(this).apply {
            setOnClickListener { toggleService() }
        }
        root.addView(startBtn)
        root.addView(Button(this).apply {
            text = "Button positions reset karo"
            setOnClickListener {
                Prefs.resetPositions(this@MainActivity)
                Toast.makeText(this@MainActivity,
                    "Agli baar start par default position milegi", Toast.LENGTH_SHORT).show()
            }
        })

        root.addView(text(
            "Kaise use karein:\n" +
            "• Button ko drag karke target jagah ke upar rakho.\n" +
            "• Click = ek tap, button ke theek centre par.\n" +
            "• Long-press (0.6 sec) = us button ka countdown start/cancel.\n" +
            "• Countdown 0 hote hi ek tap hota hai aur timer ruk jata hai.\n\n" +
            "Android 13+ par sideload app ke liye Accessibility toggle grey ho to: " +
            "Settings → Apps → Simple Auto Tapper → ⋮ → \"Allow restricted settings\", " +
            "phir Accessibility mein ON karo.", 13f))

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private fun updateRows(n: Int) {
        rows.forEachIndexed { i, r -> r.visibility = if (i < n) View.VISIBLE else View.GONE }
    }

    private fun saveSeconds() {
        fields.forEachIndexed { i, et ->
            val v = et.text.toString().toIntOrNull()?.coerceIn(1, 86400) ?: 5
            Prefs.setSeconds(this, i, v)
        }
    }

    private fun accessibilityOn(): Boolean {
        if (TapAccessibilityService.instance != null) return true
        val s = Settings.Secure.getString(contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES) ?: return false
        return s.contains(packageName) && s.contains("TapAccessibilityService")
    }

    private fun toggleService() {
        saveSeconds()
        if (OverlayService.running) {
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))
            OverlayService.running = false
            refresh()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Pehle Overlay permission do", Toast.LENGTH_LONG).show(); return
        }
        if (!accessibilityOn()) {
            Toast.makeText(this, "Pehle Accessibility service ON karo", Toast.LENGTH_LONG).show(); return
        }
        startForegroundService(Intent(this, OverlayService::class.java))
        OverlayService.running = true
        refresh()
    }

    private fun refresh() {
        val ov = Settings.canDrawOverlays(this)
        val ac = accessibilityOn()
        status.text = "Overlay permission: ${if (ov) "✅ OK" else "❌ chahiye"}\n" +
            "Accessibility service: ${if (ac) "✅ ON" else "❌ OFF"}"
        startBtn.text = if (OverlayService.running) "STOP floating buttons" else "START floating buttons"
    }

    override fun onResume() { super.onResume(); refresh() }
    override fun onPause() { saveSeconds(); super.onPause() }
}
