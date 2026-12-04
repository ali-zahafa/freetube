package com.tensei.freetube

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.view.KeyEvent
import android.view.MotionEvent
import kotlin.math.roundToInt

/** A visible fallback for remotes that deliver only arrows and OK. Hardware mice use Android's cursor. */
internal class TvRemotePointer(private val activity: Activity) {
    private val view get() = activity.window.decorView
    private val density get() = view.resources.displayMetrics.density
    private val marker = GradientDrawable().apply {
        shape = GradientDrawable.OVAL
        setColor(Color.WHITE)
        setStroke((2 * density).roundToInt(), Color.BLACK)
    }
    private var active = false
    private var x = 0
    private var y = 0

    fun hide() {
        view.overlay.remove(marker)
        active = false
    }

    fun toggle() {
        if (active) { hide(); return }
        x = view.width / 2
        y = view.height / 2
        active = true
        draw()
        view.overlay.add(marker)
    }

    private fun draw() {
        val radius = (6 * density).roundToInt()
        marker.setBounds(x - radius, y - radius, x + radius, y + radius)
        view.invalidate()
    }

    fun handle(e: KeyEvent): Boolean {
        if (e.keyCode == KeyEvent.KEYCODE_PROG_BLUE || e.keyCode == KeyEvent.KEYCODE_MENU) {
            if (e.action == KeyEvent.ACTION_UP) toggle()
            return true
        }
        if (!active) return false
        val step = ((if (e.repeatCount > 4) 22 else 8) * density).roundToInt()
        when (e.keyCode) {
            KeyEvent.KEYCODE_DPAD_UP -> if (e.action == KeyEvent.ACTION_DOWN) y -= step
            KeyEvent.KEYCODE_DPAD_DOWN -> if (e.action == KeyEvent.ACTION_DOWN) y += step
            KeyEvent.KEYCODE_DPAD_LEFT -> if (e.action == KeyEvent.ACTION_DOWN) x -= step
            KeyEvent.KEYCODE_DPAD_RIGHT -> if (e.action == KeyEvent.ACTION_DOWN) x += step
            KeyEvent.KEYCODE_DPAD_CENTER, KeyEvent.KEYCODE_ENTER -> if (e.action == KeyEvent.ACTION_UP) {
                val now = SystemClock.uptimeMillis()
                for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
                    val touch = MotionEvent.obtain(now, SystemClock.uptimeMillis(), action, x.toFloat(), y.toFloat(), 0)
                    try { activity.dispatchTouchEvent(touch) } finally { touch.recycle() }
                }
            }
            KeyEvent.KEYCODE_BACK -> if (e.action == KeyEvent.ACTION_UP) hide()
            else -> return false
        }
        x = x.coerceIn(0, (view.width - 1).coerceAtLeast(0))
        y = y.coerceIn(0, (view.height - 1).coerceAtLeast(0))
        draw()
        return true
    }
}
