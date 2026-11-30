package it.matcive.haframe

import android.os.Handler
import android.os.Looper
import java.util.concurrent.CopyOnWriteArraySet

/** Stato condiviso in-process tra servizio, server web e activity. */
object FrameState {

    enum class Mode { SLIDESHOW, CLOCK, SLEEP }

    enum class Command { NEXT, PREV, PHOTOS_CHANGED, REEVALUATE }

    fun interface Listener { fun onCommand(cmd: Command) }

    /** Spegnimento forzato (da API/HA) finché qualcuno non riaccende. */
    @Volatile var forceSleep = false

    /** Riaccensione manuale fuori orario: lo schermo resta acceso fino a questo istante. */
    @Volatile var manualWakeUntil = 0L

    @Volatile var mode: Mode = Mode.SLIDESHOW

    @Volatile var currentPhoto: String? = null

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val main = Handler(Looper.getMainLooper())

    fun addListener(l: Listener) { listeners.add(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    fun post(cmd: Command) {
        main.post { listeners.forEach { it.onCommand(cmd) } }
    }

    fun sleepNow() {
        forceSleep = true
        manualWakeUntil = 0
        post(Command.REEVALUATE)
    }

    fun wakeNow(manualMinutes: Int = 0) {
        forceSleep = false
        if (manualMinutes > 0) manualWakeUntil = System.currentTimeMillis() + manualMinutes * 60_000L
        post(Command.REEVALUATE)
    }

    /** L'utente ha acceso lo schermo (tasto o tocco): fuori orario resta acceso qualche minuto. */
    fun wakeByUser(p: Prefs, minutes: Int = 3) {
        forceSleep = false
        if (!Schedule.screenShouldBeOn(p)) manualWakeUntil = System.currentTimeMillis() + minutes * 60_000L
        post(Command.REEVALUATE)
    }

    fun desiredMode(p: Prefs): Mode {
        val awake = !forceSleep &&
            (Schedule.screenShouldBeOn(p) || System.currentTimeMillis() < manualWakeUntil)
        return when {
            !awake -> Mode.SLEEP
            Schedule.slideshowActive(p) -> Mode.SLIDESHOW
            else -> Mode.CLOCK
        }
    }
}
