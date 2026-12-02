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
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    private val rows = ArrayList<LinearLayout>()
    private val minFields = ArrayList<EditText>()
    private val secFields = ArrayList<EditText>()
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
        root.addView(text("How many floating tap buttons do you want?", 16f, true))

        val group = RadioGroup(this).apply { orientation = RadioGroup.HORIZONTAL }
        for (n in 2..4) {
            group.addView(RadioButton(this).apply { id = 100 + n; text = "$n Buttons" })
        }
        group.check(100 + Prefs.count(this))
        root.addView(group)

        root.addView(text("Countdown for each button (Minutes + Seconds):", 16f, true))
        for (i in 0..3) {
            val row = LinearLayout(this).apply { gravity = Gravity.CENTER_VERTICAL }
            row.addView(TextView(this).apply { text = "Button ${i + 1}  →"; textSize = 15f },
                LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            val total = Prefs.seconds(this@MainActivity, i)
            fun box(v: Int) = EditText(this).apply {
                inputType = InputType.TYPE_CLASS_NUMBER
                setText(v.toString())
                gravity = Gravity.CENTER
                setSelectAllOnFocus(true)
            }
            val mEt = box(total / 60)
            val sEt = box(total % 60)
            fun unit(t: String) = TextView(this).apply { text = t; textSize = 14f; setPadding(dp(4), 0, dp(10), 0) }
            row.addView(mEt, LinearLayout.LayoutParams(dp(64), LinearLayout.LayoutParams.WRAP_CONTENT))
            row.addView(unit("min"))
            row.addView(sEt, LinearLayout.LayoutParams(dp(64), LinearLayout.LayoutParams.WRAP_CONTENT))
            row.addView(unit("sec"))
            root.addView(row)
            rows.add(row); minFields.add(mEt); secFields.add(sEt)
        }
        updateRows(Prefs.count(this))
        group.setOnCheckedChangeListener { _, id ->
            Prefs.setCount(this, id - 100)
            updateRows(id - 100)
        }

        root.addView(CheckBox(this).apply {
            text = "Pop-up window mode (try this if taps go to the window below a Samsung pop-up)"
            isChecked = Prefs.popupMode(this@MainActivity)
            setOnCheckedChangeListener { _, v -> Prefs.setPopupMode(this@MainActivity, v) }
        })

        root.addView(text("Setup", 16f, true))
        status = text("", 14f)
        root.addView(status)

        root.addView(Button(this).apply {
            text = "1. Grant overlay permission"
            setOnClickListener {
                startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")))
            }
        })
        root.addView(Button(this).apply {
            text = "2. Turn on Accessibility service"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        startBtn = Button(this).apply {
            setOnClickListener { toggleService() }
        }
        root.addView(startBtn)
        root.addView(Button(this).apply {
            text = "Reset button positions"
            setOnClickListener {
                Prefs.resetPositions(this@MainActivity)
                Toast.makeText(this@MainActivity,
                    "Default positions will be used on next start", Toast.LENGTH_SHORT).show()
            }
        })

        root.addView(text(
            "How to use:\n" +
            "• Drag each button onto the spot you want to tap.\n" +
            "• Click = one tap exactly at the center of that button.\n" +
            "• Long-press (0.6 sec) = start / cancel that button's countdown.\n" +
            "• When the countdown reaches 0, one tap is performed and the timer stops.\n\n" +
            "On Android 13+, if the Accessibility toggle is greyed out: " +
            "Settings → Apps → Simple Auto Tapper → ⋮ → \"Allow restricted settings\", " +
            "then turn it on in Accessibility.", 13f))

        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 1)
        }
    }

    private fun updateRows(n: Int) {
        rows.forEachIndexed { i, r -> r.visibility = if (i < n) View.VISIBLE else View.GONE }
    }

    private fun saveSeconds() {
        for (i in minFields.indices) {
            val m = minFields[i].text.toString().toIntOrNull() ?: 0
            val sec = secFields[i].text.toString().toIntOrNull() ?: 0
            val total = (m * 60 + sec).coerceIn(1, 86400)
            Prefs.setSeconds(this, i, total)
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
            Toast.makeText(this, "Please grant overlay permission first", Toast.LENGTH_LONG).show(); return
        }
        if (!accessibilityOn()) {
            Toast.makeText(this, "Please turn on the Accessibility service first", Toast.LENGTH_LONG).show(); return
        }
        startForegroundService(Intent(this, OverlayService::class.java))
        OverlayService.running = true
        refresh()
    }

    private fun refresh() {
        val ov = Settings.canDrawOverlays(this)
        val ac = accessibilityOn()
        status.text = "Overlay permission: ${if (ov) "✅ OK" else "❌ required"}\n" +
            "Accessibility service: ${if (ac) "✅ ON" else "❌ OFF"}"
        startBtn.text = if (OverlayService.running) "STOP floating buttons" else "START floating buttons"
    }

    override fun onResume() { super.onResume(); refresh() }
    override fun onPause() { saveSeconds(); super.onPause() }
}
