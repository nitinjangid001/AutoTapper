package com.simpletapper.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.TextView
import android.widget.Toast
import kotlin.math.hypot
import kotlin.math.max

class OverlayService : Service() {

    companion object {
        const val ACTION_STOP = "com.simpletapper.app.STOP"
        private const val CHANNEL = "tapper"
        @Volatile
        var running = false
    }

    private lateinit var wm: WindowManager
    private val buttons = ArrayList<TapButton>()

    // Tap queue: if several taps arrive together, they run one after another with a tiny gap.
    private val queue = java.util.ArrayDeque<TapButton>()
    private var tapping = false
    private val main = Handler(Looper.getMainLooper())
    private val gapMs = 30L

    private fun enqueueTap(b: TapButton) {
        if (b.queued) return
        b.queued = true
        queue.add(b)
        pump()
    }

    private fun pump() {
        if (tapping) return
        val b = queue.poll() ?: return
        b.queued = false
        tapping = true
        b.executeTap {
            tapping = false
            main.postDelayed({ pump() }, gapMs)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        startInForeground()
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (buttons.isEmpty()) {
            for (i in 0 until Prefs.count(this)) {
                buttons.add(TapButton(i).also { it.show() })
            }
        }
        running = true
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        buttons.forEach { it.clampAndApply() }
    }

    override fun onDestroy() {
        queue.clear()
        main.removeCallbacksAndMessages(null)
        buttons.forEach { it.destroy() }
        buttons.clear()
        running = false
        super.onDestroy()
    }

    private fun startInForeground() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Auto Tapper", NotificationManager.IMPORTANCE_LOW)
        )
        val stopPi = PendingIntent.getService(
            this, 1,
            Intent(this, OverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val openPi = PendingIntent.getActivity(
            this, 2, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val n = Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_menu_compass)
            .setContentTitle("Auto Tapper is running")
            .setContentText("Floating buttons are active")
            .setContentIntent(openPi)
            .addAction(
                Notification.Action.Builder(
                    Icon.createWithResource(this, android.R.drawable.ic_menu_close_clear_cancel),
                    "Stop", stopPi
                ).build()
            )
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(1, n)
        }
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /**
     * One floating button.
     *  - Drag      : move (position is saved)
     *  - Click     : exactly 1 tap at the button's center
     *  - Long press: start / cancel that button's countdown
     */
    private inner class TapButton(val idx: Int) {
        private val size = dp(54)
        private val slop = dp(8).toFloat()
        private val h = Handler(Looper.getMainLooper())

        private val view = TextView(this@OverlayService).apply {
            text = "${idx + 1}"
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            textSize = 18f
            typeface = Typeface.DEFAULT_BOLD
            background = circle(Color.parseColor("#E61E88E5"))
        }

        // Prefer the accessibility-overlay layer: it sits above Samsung pop-up / split / freeform
        // windows. Falls back to the normal overlay if the accessibility service isn't connected.
        private val host: android.content.Context = TapAccessibilityService.instance ?: this@OverlayService
        private val wmB = host.getSystemService(android.content.Context.WINDOW_SERVICE) as WindowManager
        private val overlayType =
            if (TapAccessibilityService.instance != null)
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY

        private val lp = WindowManager.LayoutParams(
            size, size,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START }

        private var counting = false
        private var endAt = 0L
        private var busy = false
        private var longFired = false

        private val longPressRun = Runnable {
            longFired = true
            view.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            if (counting) stopCountdown() else startCountdown()
        }

        private val tickRun = object : Runnable {
            override fun run() {
                val left = endAt - SystemClock.elapsedRealtime()
                if (left <= 0) {
                    stopCountdown()   // stop the timer first: no auto-repeat
                    doTap()           // then exactly one tap
                } else {
                    showTime((left + 999) / 1000)
                    h.postDelayed(this, 200)
                }
            }
        }

        private val restoreRun = Runnable { finish() }

        private fun circle(color: Int) = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(color)
            setStroke(dp(2), Color.WHITE)
        }

        fun show() {
            val dm = resources.displayMetrics
            val sx = Prefs.x(this@OverlayService, idx)
            val sy = Prefs.y(this@OverlayService, idx)
            if (sx < 0 || sy < 0) {
                lp.x = dm.widthPixels - size - dp(12)
                lp.y = dm.heightPixels / 4 + idx * (size + dp(14))
            } else {
                lp.x = sx; lp.y = sy
            }
            clamp()
            wmB.addView(view, lp)
            view.setOnTouchListener { _, e -> onTouch(e) }
        }

        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false

        private fun onTouch(e: MotionEvent): Boolean {
            when (e.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = e.rawX; downY = e.rawY
                    startX = lp.x; startY = lp.y
                    moved = false; longFired = false
                    h.postDelayed(longPressRun, 600)
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = e.rawX - downX
                    val dy = e.rawY - downY
                    if (!moved && hypot(dx, dy) > slop) {
                        moved = true
                        h.removeCallbacks(longPressRun)
                    }
                    if (moved) {
                        lp.x = (startX + dx).toInt()
                        lp.y = (startY + dy).toInt()
                        clampAndApply()
                    }
                }
                MotionEvent.ACTION_UP -> {
                    h.removeCallbacks(longPressRun)
                    if (moved) {
                        Prefs.setPos(this@OverlayService, idx, lp.x, lp.y)
                    } else if (!longFired) {
                        doTap()
                    }
                }
                MotionEvent.ACTION_CANCEL -> h.removeCallbacks(longPressRun)
            }
            return true
        }

        private fun clamp() {
            val dm = resources.displayMetrics
            lp.x = lp.x.coerceIn(0, max(0, dm.widthPixels - size))
            lp.y = lp.y.coerceIn(0, max(0, dm.heightPixels - size))
        }

        fun clampAndApply() {
            clamp()
            if (view.isAttachedToWindow) wmB.updateViewLayout(view, lp)
        }

        var queued = false
        private var doneCb: (() -> Unit)? = null

        private fun doTap() = enqueueTap(this)

        /**
         * Exactly one tap at the button's center. So the button itself doesn't block
         * the touch, it is temporarily "not touchable" during the tap.
         * Called from the queue, so only one tap runs at a time.
         */
        fun executeTap(done: () -> Unit) {
            val svc = TapAccessibilityService.instance
            if (svc == null) {
                Toast.makeText(
                    this@OverlayService,
                    "Turn on the Accessibility service (see setup in the app)",
                    Toast.LENGTH_LONG
                ).show()
                done()
                return
            }
            busy = true
            doneCb = done
            lp.flags = lp.flags or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
            if (view.isAttachedToWindow) wmB.updateViewLayout(view, lp)
            view.alpha = 0.35f
            h.postDelayed({
                val loc = IntArray(2)
                view.getLocationOnScreen(loc)
                val cx = loc[0] + size / 2f
                val cy = loc[1] + size / 2f
                val popup = Prefs.popupMode(this@OverlayService)
                val clicked = popup && svc.clickAt(cx.toInt(), cy.toInt())
                if (popup) {
                    Toast.makeText(this@OverlayService, "Pop-up mode: " + svc.debug, Toast.LENGTH_LONG).show()
                }
                if (clicked) {
                    h.post { finish() }
                } else {
                    svc.tap(cx, cy) { h.post { finish() } }
                }
            }, 40)
            h.postDelayed(restoreRun, 1000) // failsafe: the queue never gets stuck
        }

        private fun finish() {
            h.removeCallbacks(restoreRun)
            val d = doneCb ?: return
            doneCb = null
            busy = false
            lp.flags = lp.flags and WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE.inv()
            if (view.isAttachedToWindow) wmB.updateViewLayout(view, lp)
            view.alpha = 1f
            d()
        }

        private fun startCountdown() {
            val s = max(1, Prefs.seconds(this@OverlayService, idx))
            endAt = SystemClock.elapsedRealtime() + s * 1000L
            counting = true
            view.background = circle(Color.parseColor("#E6F57C00"))
            showTime(s.toLong())
            h.postDelayed(tickRun, 200)
        }

        private fun showTime(sec: Long) {
            if (sec >= 60) {
                view.text = "${sec / 60}:${(sec % 60).toString().padStart(2, '0')}"
                view.textSize = 13f
            } else {
                view.text = sec.toString()
                view.textSize = 18f
            }
        }

        private fun stopCountdown() {
            counting = false
            h.removeCallbacks(tickRun)
            view.text = "${idx + 1}"
            view.textSize = 18f
            view.background = circle(Color.parseColor("#E61E88E5"))
        }

        fun destroy() {
            h.removeCallbacksAndMessages(null)
            try { if (view.isAttachedToWindow) wmB.removeView(view) } catch (_: Exception) {}
        }
    }
}
