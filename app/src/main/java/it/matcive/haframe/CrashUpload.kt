package it.matcive.haframe

import android.content.Context
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Invio automatico del log dopo un arresto anomalo (crash), se l'utente lo ha attivato
 * (Impostazioni → Diagnostica e log). Disattivato di serie.
 *
 * Mentre l'app si chiude per il crash non si può usare la rete: il gestore dei crash lascia solo un
 * segnale ([markPending]) e l'invio avviene al riavvio ([uploadPending]), con il rapporto completo già
 * filtrato da [Privacy]. Al massimo [MAX_PER_DAY] invii al giorno, così un'app che si chiude in continuazione
 * non riempie il server; un crash più vecchio di [MAX_AGE_MS] non viene più inviato.
 */
object CrashUpload {

    const val MAX_PER_DAY = 3
    private const val MAX_AGE_MS = 7 * 24 * 3600_000L

    private fun pendingFile(ctx: Context) = File(ctx.filesDir, "crash_upload_pending")

    /** Chiamata dal gestore dei crash: solo scrittura di un file, nient'altro. */
    fun markPending(ctx: Context) {
        try { pendingFile(ctx).writeText(System.currentTimeMillis().toString()) } catch (_: Throwable) {}
    }

    fun hasPending(ctx: Context) = pendingFile(ctx).exists()

    /** Quanti invii restano oggi, dato il contatore salvato "aaaa-mm-gg:n". */
    fun remainingToday(counter: String?, today: String): Int {
        val (day, n) = counter?.split(':')?.takeIf { it.size == 2 } ?: return MAX_PER_DAY
        if (day != today) return MAX_PER_DAY
        return (MAX_PER_DAY - (n.toIntOrNull() ?: MAX_PER_DAY)).coerceAtLeast(0)
    }

    /**
     * Invia il log del crash in sospeso, se previsto. Da chiamare fuori dal thread principale.
     * @return true se non resta nulla da fare (inviato, scartato o funzione disattivata), false se va ritentato.
     */
    fun uploadPending(ctx: Context): Boolean {
        val f = pendingFile(ctx)
        if (!f.exists()) return true
        val p = Prefs(ctx)
        if (!p.logCrashUpload || !LogUpload.available(ctx)) return true   // resta: lo si invierà se viene attivato
        val at = f.readText().trim().toLongOrNull() ?: 0L
        if (System.currentTimeMillis() - at > MAX_AGE_MS) { f.delete(); return true }
        val today = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())
        val counter = p.sp.getString("crash_upload_counter", null)
        val left = remainingToday(counter, today)
        if (left <= 0) {
            AppLog.w("Crash non inviato: già $MAX_PER_DAY invii automatici oggi")
            f.delete(); return true
        }
        return try {
            val code = LogUpload.upload(ctx, reason = "crash")
            f.delete()
            p.sp.edit()
                .putString("crash_upload_counter", "$today:${MAX_PER_DAY - left + 1}")
                .putString("crash_upload_last", "$code · ${SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.ROOT).format(Date())}")
                .apply()
            true
        } catch (e: Exception) {
            AppLog.w("Invio automatico del crash non riuscito, riprovo più tardi", e)
            false
        }
    }
}
