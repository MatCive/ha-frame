package it.matcive.haframe

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PorterDuff
import android.util.AttributeSet
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import kotlin.random.Random

/**
 * Vista con due "livelli" sovrapposti che si alternano con transizioni animate:
 * dissolvenza, scorrimento, zoom ed effetto Ken Burns (lento zoom/pan durante la visualizzazione).
 * In modalità "adatta" dietro la foto viene mostrata una versione sfocata della foto stessa.
 */
class SlideshowView @JvmOverloads constructor(
    context: Context, attrs: AttributeSet? = null
) : FrameLayout(context, attrs) {

    enum class Transition { FADE, SLIDE, ZOOM }

    private inner class Layer : FrameLayout(context) {
        val background = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            setColorFilter(Color.argb(110, 0, 0, 0), PorterDuff.Mode.SRC_ATOP)
        }
        val photo = ImageView(context)

        init {
            addView(background, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            addView(photo, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
            setBackgroundColor(Color.BLACK)
        }

        fun set(bmp: Bitmap, fill: Boolean) {
            photo.scaleType = if (fill) ImageView.ScaleType.CENTER_CROP else ImageView.ScaleType.FIT_CENTER
            photo.setImageBitmap(bmp)
            if (fill) {
                background.setImageDrawable(null)
                background.visibility = View.GONE
            } else {
                background.setImageBitmap(cheapBlur(bmp))
                background.visibility = View.VISIBLE
            }
        }

        fun clear() {
            photo.setImageDrawable(null)
            background.setImageDrawable(null)
        }

        fun resetTransforms() {
            animate().cancel(); photo.animate().cancel()
            alpha = 1f; translationX = 0f; translationY = 0f; scaleX = 1f; scaleY = 1f
            photo.translationX = 0f; photo.translationY = 0f; photo.scaleX = 1f; photo.scaleY = 1f
        }
    }

    private var front = Layer()
    private var back = Layer()

    init {
        setBackgroundColor(Color.BLACK)
        addView(back, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        addView(front, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        back.visibility = View.INVISIBLE
        front.visibility = View.INVISIBLE
    }

    /**
     * Mostra [bmp] con la transizione indicata.
     * @param displayMs durata prevista della foto (usata per l'effetto Ken Burns)
     */
    fun show(
        bmp: Bitmap,
        transition: Transition,
        durationMs: Long,
        displayMs: Long,
        kenBurns: Boolean,
        fill: Boolean,
        reverse: Boolean = false
    ) {
        val incoming = back
        val outgoing = front
        val firstImage = outgoing.visibility != View.VISIBLE

        outgoing.animate().cancel()
        incoming.resetTransforms()
        incoming.set(bmp, fill)
        incoming.visibility = View.VISIBLE
        incoming.bringToFront()

        val w = width.toFloat().takeIf { it > 0 } ?: 1000f
        val interp = DecelerateInterpolator(1.6f)

        if (firstImage) {
            incoming.alpha = 0f
            incoming.animate().alpha(1f).setDuration(durationMs).setInterpolator(interp).start()
        } else when (transition) {
            Transition.FADE -> {
                incoming.alpha = 0f
                incoming.animate().alpha(1f).setDuration(durationMs).setInterpolator(interp).start()
            }
            Transition.SLIDE -> {
                val dir = if (reverse) -1 else 1
                incoming.translationX = w * dir
                incoming.animate().translationX(0f).setDuration(durationMs).setInterpolator(interp).start()
                outgoing.animate().translationX(-w * 0.35f * dir).alpha(0.4f)
                    .setDuration(durationMs).setInterpolator(interp).start()
            }
            Transition.ZOOM -> {
                incoming.alpha = 0f
                incoming.scaleX = 1.25f; incoming.scaleY = 1.25f
                incoming.animate().alpha(1f).scaleX(1f).scaleY(1f)
                    .setDuration(durationMs).setInterpolator(interp).start()
                outgoing.animate().scaleX(0.92f).scaleY(0.92f)
                    .setDuration(durationMs).setInterpolator(interp).start()
            }
        }

        // Al termine della transizione nascondo e libero il livello uscente.
        postDelayed({
            // Se nel frattempo è partita un'altra transizione il livello è di nuovo in uso.
            if (outgoing === back) {
                outgoing.resetTransforms()
                outgoing.visibility = View.INVISIBLE
                outgoing.clear()
            }
        }, durationMs + 50)

        if (kenBurns) startKenBurns(incoming, durationMs + displayMs + 1000)

        front = incoming
        back = outgoing
    }

    private fun startKenBurns(layer: Layer, duration: Long) {
        val p = layer.photo
        val zoomIn = Random.nextBoolean()
        val startScale = if (zoomIn) 1.0f else 1.15f
        val endScale = if (zoomIn) 1.15f else 1.0f
        val maxShift = 0.05f
        p.scaleX = startScale; p.scaleY = startScale
        p.translationX = (Random.nextFloat() * 2 - 1) * maxShift * width
        p.translationY = (Random.nextFloat() * 2 - 1) * maxShift * height
        p.animate()
            .scaleX(endScale).scaleY(endScale)
            .translationX((Random.nextFloat() * 2 - 1) * maxShift * width)
            .translationY((Random.nextFloat() * 2 - 1) * maxShift * height)
            .setDuration(duration)
            .setInterpolator(LinearInterpolator())
            .start()
    }

    fun clear() {
        front.resetTransforms(); back.resetTransforms()
        front.clear(); back.clear()
        front.visibility = View.INVISIBLE; back.visibility = View.INVISIBLE
    }

    companion object {
        /** Sfocatura economica: rimpicciolisce molto e lascia che il filtro bilineare faccia il resto. */
        fun cheapBlur(src: Bitmap): Bitmap {
            val ratio = src.height.toFloat() / src.width.coerceAtLeast(1)
            val tiny = Bitmap.createScaledBitmap(src, 24, (24 * ratio).toInt().coerceAtLeast(1), true)
            val mid = Bitmap.createScaledBitmap(tiny, 96, (96 * ratio).toInt().coerceAtLeast(1), true)
            if (mid != tiny) tiny.recycle()
            return mid
        }
    }
}
