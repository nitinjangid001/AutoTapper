package com.simpletapper.app

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.Intent
import android.graphics.Path
import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityEvent

class TapAccessibilityService : AccessibilityService() {

    companion object {
        @Volatile
        var instance: TapAccessibilityService? = null
    }

    override fun onServiceConnected() {
        instance = this
    }

    override fun onUnbind(intent: Intent?): Boolean {
        instance = null
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    /**
     * Pop-up mode: press the UI element under (x, y) in the top-most window there
     * (works inside Samsung pop-up windows). Returns false if nothing clickable was found,
     * so the caller can fall back to a normal gesture tap.
     */
    @Volatile
    var debug = ""

    fun clickAt(x: Int, y: Int): Boolean {
        return try {
            val ws = windows
            if (ws.isNullOrEmpty()) {
                debug = "No windows visible to the service. Turn Accessibility OFF and ON again."
                return false
            }
            val seen = ArrayList<String>()
            var result: Boolean? = null
            for (w in ws) {
                val b = Rect()
                w.getBoundsInScreen(b)
                if (!b.contains(x, y)) continue
                val root = w.root
                val pkg = root?.packageName?.toString() ?: "?"
                seen.add(pkg)
                if (result != null || root == null || pkg == packageName) continue
                val node = findClickable(root, x, y)
                result = if (node != null) {
                    val label = node.text ?: node.contentDescription ?: node.className
                    debug = "Clicked [$label] in $pkg"
                    node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
                } else {
                    debug = "No clickable element in top window $pkg"
                    false
                }
            }
            if (result == null) debug = "No window found at this point"
            debug += "  | windows here: ${seen.joinToString(",")}"
            result ?: false
        } catch (e: Exception) {
            debug = "Error: ${e.javaClass.simpleName}"
            false
        }
    }

    private fun findClickable(n: AccessibilityNodeInfo, x: Int, y: Int): AccessibilityNodeInfo? {
        val r = Rect()
        n.getBoundsInScreen(r)
        if (!r.contains(x, y) || !n.isVisibleToUser) return null
        for (i in n.childCount - 1 downTo 0) {
            val c = n.getChild(i) ?: continue
            val f = findClickable(c, x, y)
            if (f != null) return f
        }
        return if (n.isClickable && n.isEnabled) n else null
    }

    /** Exactly one 50 ms tap at screen coordinate (x, y). */
    fun tap(x: Float, y: Float, done: (Boolean) -> Unit) {
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 50))
            .build()
        val accepted = dispatchGesture(gesture, object : GestureResultCallback() {
            override fun onCompleted(g: GestureDescription?) = done(true)
            override fun onCancelled(g: GestureDescription?) = done(false)
        }, null)
        if (!accepted) done(false)
    }
}
