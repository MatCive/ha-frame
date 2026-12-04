package it.matcive.haframe

import kotlin.math.abs
import kotlin.math.hypot

/**
 * Riconoscimento di tocco, pressione prolungata e scorrimento, senza dipendenze da Android (testabile).
 *
 * Con alimentatori o cavi di sola alimentazione non collegati a terra il touchscreen capacitivo riceve
 * disturbi elettrici. Oltre al punto di contatto che "trema", capita che:
 *  - il dito risulti sollevato per qualche decina di millisecondi e poi di nuovo appoggiato (rimbalzo):
 *    per Android sono due tocchi distinti e la pressione prolungata ricomincia ogni volta da zero;
 *  - singoli campioni siano lontanissimi dal dito (picchi), che annullerebbero subito il gesto;
 *  - compaia per un attimo un secondo dito fantasma.
 *
 * Qui un sollevamento seguito entro [bounceMs] da un nuovo appoggio entro [retouchRadius] continua lo stesso
 * gesto (anche toccando ripetutamente nello stesso punto per [longMs] si ottiene la pressione prolungata),
 * il dito si considera spostato solo dopo [farRun] campioni consecutivi lontani, e le dita in più
 * vengono ignorate (l'adattatore segue solo il primo dito).
 *
 * L'adattatore chiama [poll] prima di ogni evento e all'istante indicato da [nextDeadline].
 */
class GestureCore(
    private val tolerance: Float,
    private val swipeMin: Float,
    private val longMs: Long = 800,
    private val bounceMs: Long = 450,
    private val farRun: Int = 3,
    /** Distanza ammessa per il nuovo appoggio dopo un sollevamento (il dito "riappare" un po' spostato). */
    private val retouchRadius: Float = tolerance * 2,
) {
    enum class Result { NONE, TAP, LONG_PRESS, SWIPE_LEFT, SWIPE_RIGHT, IGNORED }

    private var active = false
    private var fingerDown = false
    private var startX = 0f; private var startY = 0f
    private var lastX = 0f; private var lastY = 0f
    private var startT = 0L
    private var upT = 0L
    private var consecutiveFar = 0
    private var movedAway = false
    private var longFired = false

    /** Statistiche dell'ultimo gesto, per il log diagnostico. */
    var bounces = 0; private set
    var spikes = 0; private set
    var maxJitter = 0f; private set
    /** Pausa più lunga (dito "sollevato") e durata dell'ultimo gesto, in ms. */
    var maxGapMs = 0L; private set
    var durationMs = 0L; private set

    fun down(x: Float, y: Float, t: Long): Result {
        if (active && !fingerDown) {
            if (t - upT <= bounceMs && hypot(x - startX, y - startY) <= retouchRadius) {
                fingerDown = true          // rimbalzo: stesso gesto, il tempo della pressione continua
                bounces++
                if (t - upT > maxGapMs) maxGapMs = t - upT
                return Result.NONE
            }
            val previous = finish()
            start(x, y, t)
            return previous
        }
        start(x, y, t)
        return Result.NONE
    }

    fun move(x: Float, y: Float) {
        if (!active || !fingerDown) return
        val d = hypot(x - startX, y - startY)
        if (d > tolerance) {
            consecutiveFar++
            if (consecutiveFar >= farRun) movedAway = true
        } else {
            if (consecutiveFar in 1 until farRun) spikes++   // picco isolato, ignorato
            consecutiveFar = 0
            if (d > maxJitter) maxJitter = d
        }
        lastX = x; lastY = y
    }

    fun up(x: Float, y: Float, t: Long) {
        if (!active || !fingerDown) return
        move(x, y)
        fingerDown = false
        upT = t
    }

    fun cancel() { active = false; fingerDown = false }

    /** Eventi dovuti allo scorrere del tempo: pressione prolungata o fine del gesto dopo il sollevamento. */
    fun poll(t: Long): Result {
        if (!active) return Result.NONE
        if (fingerDown && !longFired && !movedAway && t - startT >= longMs) {
            longFired = true
            durationMs = t - startT
            return Result.LONG_PRESS
        }
        if (!fingerDown && t - upT > bounceMs) return finish()
        return Result.NONE
    }

    /** Quando richiamare [poll] (null = non serve). */
    fun nextDeadline(): Long? = when {
        !active -> null
        fingerDown && !longFired && !movedAway -> startT + longMs
        !fingerDown -> upT + bounceMs + 1
        else -> null
    }

    private fun start(x: Float, y: Float, t: Long) {
        active = true; fingerDown = true
        startX = x; startY = y; lastX = x; lastY = y
        startT = t
        consecutiveFar = 0; movedAway = false; longFired = false
        bounces = 0; spikes = 0; maxJitter = 0f; maxGapMs = 0; durationMs = 0
    }

    private fun finish(): Result {
        active = false
        durationMs = upT - startT
        if (longFired) return Result.NONE
        val dx = lastX - startX
        val dy = lastY - startY
        return when {
            abs(dx) >= swipeMin && abs(dx) > abs(dy) * 1.5f -> if (dx < 0) Result.SWIPE_LEFT else Result.SWIPE_RIGHT
            !movedAway && upT - startT < longMs -> Result.TAP
            else -> Result.IGNORED
        }
    }
}
