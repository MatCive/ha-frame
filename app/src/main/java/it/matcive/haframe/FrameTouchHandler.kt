package it.matcive.haframe

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent

/**
 * Collega gli eventi del touchscreen a [GestureCore], tollerante ai disturbi degli alimentatori:
 * punto che trema (~9 mm), picchi isolati, dito che risulta sollevato fino a ~450 ms, dita fantasma.
 */
class FrameTouchHandler(
    context: Context,
    private val onTap: () -> Unit,
    private val onLongPress: () -> Unit,
    private val onSwipe: (toLeft: Boolean) -> Unit
) {
    private val density = context.resources.displayMetrics.density
    // ~9.5 mm di tremolio ammesso: con alcuni alimentatori si arriva vicino ai 7 mm della versione precedente.
    private val core = GestureCore(tolerance = 60 * density, swipeMin = 120 * density, longMs = LONG_PRESS_MS)
    private val handler = Handler(Looper.getMainLooper())
    private var pointerId = -1
    private val pollRunnable = Runnable { poll() }

    fun onTouchEvent(ev: MotionEvent): Boolean {
        poll()
        // Istante in cui il tocco è avvenuto (non quando viene elaborato): su un tablet lento o occupato
        // gli eventi arrivano in ritardo e la pressione sembrerebbe più corta di quanto sia.
        val now = ev.eventTime
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pointerId = ev.getPointerId(0)
                dispatch(core.down(ev.x, ev.y, now))
            }
            MotionEvent.ACTION_MOVE -> {
                // Solo il primo dito; uso anche i campioni storici (il rumore oscilla tra un evento e l'altro).
                val i = ev.findPointerIndex(pointerId).takeIf { it >= 0 } ?: return true
                for (h in 0 until ev.historySize) core.move(ev.getHistoricalX(i, h), ev.getHistoricalY(i, h))
                core.move(ev.getX(i), ev.getY(i))
            }
            // Un secondo dito (spesso fantasma, col rumore) non annulla il gesto: viene ignorato.
            MotionEvent.ACTION_POINTER_DOWN -> {}
            MotionEvent.ACTION_POINTER_UP -> if (ev.getPointerId(ev.actionIndex) == pointerId) {
                core.up(ev.getX(ev.actionIndex), ev.getY(ev.actionIndex), now)
                pointerId = -1
            }
            MotionEvent.ACTION_UP -> {
                val i = ev.findPointerIndex(pointerId).takeIf { it >= 0 } ?: 0
                core.up(ev.getX(i), ev.getY(i), now)
            }
            MotionEvent.ACTION_CANCEL -> { Diagnostics.log("touch cancelled"); core.cancel() }
        }
        schedule()
        return true
    }

    private fun poll() {
        dispatch(core.poll(SystemClock.uptimeMillis()))
        schedule()
    }

    private fun schedule() {
        handler.removeCallbacks(pollRunnable)
        core.nextDeadline()?.let { handler.postAtTime(pollRunnable, it) }
    }

    private fun dispatch(r: GestureCore.Result) {
        if (r == GestureCore.Result.NONE) return
        val stats = "${core.durationMs}ms, jitter ${"%.0f".format(core.maxJitter / density)}dp, " +
            "rimbalzi ${core.bounces} (pausa max ${core.maxGapMs}ms), picchi ${core.spikes}"
        when (r) {
            GestureCore.Result.TAP -> { Diagnostics.log("tap ($stats)"); onTap() }
            GestureCore.Result.LONG_PRESS -> { Diagnostics.log("long press ($stats) → settings"); onLongPress() }
            GestureCore.Result.SWIPE_LEFT -> onSwipe(true)
            GestureCore.Result.SWIPE_RIGHT -> onSwipe(false)
            GestureCore.Result.IGNORED -> Diagnostics.log("touch ignored ($stats)")
            GestureCore.Result.NONE -> {}
        }
    }

    companion object {
        const val LONG_PRESS_MS = 800L
    }
}
