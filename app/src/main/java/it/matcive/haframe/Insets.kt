package it.matcive.haframe

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Da Android 15 (targetSdk 35+) le app sono sempre "edge-to-edge": aggiungo il margine
 * delle barre di sistema alle schermate normali (impostazioni, configurazione).
 */
object Insets {
    fun applySystemBars(view: View, top: Boolean = true) {
        val base = intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
        ViewCompat.setOnApplyWindowInsetsListener(view) { v, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            v.setPadding(base[0] + bars.left, base[1] + if (top) bars.top else 0, base[2] + bars.right, base[3] + bars.bottom)
            insets
        }
        ViewCompat.requestApplyInsets(view)
    }
}
