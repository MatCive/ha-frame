package it.matcive.haframe

import android.animation.ValueAnimator
import android.view.Window
import android.view.WindowManager

/** Applica la luminosità alla finestra con una transizione morbida (niente scatti). */
class ScreenBrightness(private val window: Window) {
    private var animator: ValueAnimator? = null

    /** [value] 0..1, oppure null per tornare alla luminosità di sistema. */
    fun set(value: Float?) {
        animator?.cancel()
        val lp = window.attributes
        val from = lp.screenBrightness
        val to = value ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
        if (value == null || from < 0f || kotlin.math.abs(from - to) < 0.02f) {
            lp.screenBrightness = to
            window.attributes = lp
            return
        }
        animator = ValueAnimator.ofFloat(from, to).apply {
            duration = 1500
            addUpdateListener {
                val a = window.attributes
                a.screenBrightness = it.animatedValue as Float
                window.attributes = a
            }
            start()
        }
    }

    fun cancel() { animator?.cancel() }
}
