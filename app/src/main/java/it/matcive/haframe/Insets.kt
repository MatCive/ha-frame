package it.matcive.haframe

import android.view.View
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * Da Android 15 (targetSdk 35+) le app sono sempre "edge-to-edge": aggiungo il margine
 * delle barre di sistema alle schermate normali (impostazioni, configurazione, orari).
 */
object Insets {
    /**
     * Margini per una schermata con la barra del titolo di AppCompat. Con l'edge-to-edge il contenuto può
     * iniziare sotto la barra del titolo: misuro quanto ne resta coperto invece di basarmi sulla versione
     * di Android (sulle versioni precedenti la parte coperta è zero).
     */
    fun applySystemBars(view: View) {
        val base = intArrayOf(view.paddingLeft, view.paddingTop, view.paddingRight, view.paddingBottom)
        val titleBar = view.rootView.findViewById<View>(androidx.appcompat.R.id.action_bar_container)
        var left = 0
        var right = 0
        var bottom = 0

        fun update() {
            val covered = if (titleBar == null) 0 else (bottomInWindow(titleBar) - topInWindow(view)).coerceAtLeast(0)
            val p = intArrayOf(base[0] + left, base[1] + covered, base[2] + right, base[3] + bottom)
            if (p[0] != view.paddingLeft || p[1] != view.paddingTop || p[2] != view.paddingRight || p[3] != view.paddingBottom)
                view.setPadding(p[0], p[1], p[2], p[3])
        }

        ViewCompat.setOnApplyWindowInsetsListener(view) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
            left = bars.left; right = bars.right; bottom = bars.bottom
            update()
            insets
        }
        // La posizione della barra del titolo si conosce solo dopo il layout (e cambia con la rotazione).
        val onLayout = View.OnLayoutChangeListener { v, _, _, _, _, _, _, _, _ -> v.post { update() } }
        titleBar?.addOnLayoutChangeListener(onLayout)
        view.addOnLayoutChangeListener(onLayout)
        ViewCompat.requestApplyInsets(view)
    }

    private fun topInWindow(v: View) = IntArray(2).also { v.getLocationInWindow(it) }[1]
    private fun bottomInWindow(v: View) = topInWindow(v) + v.height
}
