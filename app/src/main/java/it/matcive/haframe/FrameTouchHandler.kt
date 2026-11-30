package it.matcive.haframe

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import kotlin.math.abs
import kotlin.math.hypot

/**
 * Riconoscimento di tocco, tocco prolungato e scorrimento tollerante ai disturbi del touchscreen.
 *
 * Con molti alimentatori o cavi di sola alimentazione (non collegati a terra) il touchscreen
 * capacitivo "trema": il punto rilevato si sposta di qualche millimetro anche col dito fermo.
 * Il GestureDetector di Android annulla il tocco prolungato appena lo spostamento supera
 * pochi pixel (touch slop); qui la tolleranza è di ~7 mm.
 */
class FrameTouchHandler(
    context: Context,
    private val onTap: () -> Unit,
    private val onLongPress: () -> Unit,
    private val onSwipe: (toLeft: Boolean) -> Unit
) {
    private val density = context.resources.displayMetrics.density
    private val tolerance = 44 * density          // spostamento ammesso per tocco e tocco prolungato
    private val swipeMin = 120 * density          // scorrimento orizzontale minimo
    private val handler = Handler(Looper.getMainLooper())

    private var downX = 0f
    private var downY = 0f
    private var downTime = 0L
    private var maxDist = 0f
    private var longFired = false
    private var tracking = false

    private val longPressRunnable = Runnable {
        if (tracking && maxDist <= tolerance) {
            longFired = true
            Diagnostics.log("long press (jitter ${"%.0f".format(maxDist / density)}dp) → settings")
            onLongPress()
        }
    }

    fun onTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x; downY = ev.y
                downTime = SystemClock.uptimeMillis()
                maxDist = 0f; longFired = false; tracking = true
                handler.postDelayed(longPressRunnable, LONG_PRESS_MS)
            }
            MotionEvent.ACTION_MOVE -> if (tracking) {
                // Uso anche i campioni storici: con il rumore il punto oscilla tra un evento e l'altro.
                for (i in 0 until ev.historySize) track(ev.getHistoricalX(i), ev.getHistoricalY(i))
                track(ev.x, ev.y)
            }
            MotionEvent.ACTION_POINTER_DOWN -> cancel()       // più dita: nessun gesto
            MotionEvent.ACTION_CANCEL -> { Diagnostics.log("touch cancelled"); cancel() }
            MotionEvent.ACTION_UP -> if (tracking) {
                handler.removeCallbacks(longPressRunnable)
                tracking = false
                if (longFired) return true
                val dx = ev.x - downX
                val dy = ev.y - downY
                val duration = SystemClock.uptimeMillis() - downTime
                when {
                    abs(dx) >= swipeMin && abs(dx) > abs(dy) * 1.5f -> onSwipe(dx < 0)
                    maxDist <= tolerance && duration < LONG_PRESS_MS -> onTap()
                    else -> Diagnostics.log("touch ignored: moved ${"%.0f".format(maxDist / density)}dp in ${duration}ms")
                }
            }
        }
        return true
    }

    private fun track(x: Float, y: Float) {
        val d = hypot(x - downX, y - downY)
        if (d > maxDist) maxDist = d
        if (maxDist > tolerance) handler.removeCallbacks(longPressRunnable)
    }

    private fun cancel() {
        tracking = false
        handler.removeCallbacks(longPressRunnable)
    }

    companion object {
        const val LONG_PRESS_MS = 800L
    }
}
