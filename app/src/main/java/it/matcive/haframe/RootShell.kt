package it.matcive.haframe

import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Comandi come root tramite `su`, solo se il tablet è davvero sbloccato.
 * Senza root `Runtime.exec("su")` fallisce con "Error running exec()": qui lo si verifica prima.
 */
object RootShell {

    private val SU_PATHS = listOf(
        "/system/xbin/su", "/system/bin/su", "/sbin/su", "/su/bin/su",
        "/system/sbin/su", "/vendor/bin/su", "/debug_ramdisk/su", "/data/adb/magisk/su"
    )

    @Volatile private var cached: Boolean? = null
    @Volatile private var cachedAt = 0L

    /** Percorso di `su`, o null se il tablet non ha root. */
    fun suPath(): String? = SU_PATHS.firstOrNull { File(it).exists() }

    /**
     * true se `su` esiste e concede davvero i permessi (uid=0). Al primo uso può comparire la
     * richiesta di Magisk/SuperSU sul tablet. Il risultato viene ricordato per 10 minuti.
     */
    fun isAvailable(force: Boolean = false): Boolean {
        val c = cached
        if (!force && c != null && System.currentTimeMillis() - cachedAt < 10 * 60_000L) return c
        val ok = try { run("id", timeoutSec = 20).let { it.code == 0 && it.output.contains("uid=0") } }
                 catch (e: Exception) { false }
        cached = ok; cachedAt = System.currentTimeMillis()
        return ok
    }

    /** false se un comando root è già fallito (su presente ma negato): evita di mostrare "root" come metodo. */
    val knownUnavailable: Boolean get() = cached == false

    fun markUnavailable() { cached = false; cachedAt = System.currentTimeMillis() }

    data class Result(val code: Int, val output: String)

    /** Esegue [command] come root. Lancia un'eccezione chiara se il root non c'è. */
    fun run(command: String, timeoutSec: Long = 120): Result {
        val su = suPath() ?: throw IllegalStateException("root_not_available")
        val p = ProcessBuilder(su, "-c", command).redirectErrorStream(true).start()
        val out = StringBuilder()
        val reader = Thread { try { out.append(p.inputStream.bufferedReader().readText()) } catch (_: Exception) {} }
        reader.start()
        // Process.waitFor(timeout) esiste solo da Android 8: attesa compatibile con Android 6.
        val deadline = System.currentTimeMillis() + TimeUnit.SECONDS.toMillis(timeoutSec)
        var code: Int? = null
        while (code == null) {
            code = try { p.exitValue() } catch (e: IllegalThreadStateException) { null }
            if (code == null) {
                if (System.currentTimeMillis() > deadline) { p.destroy(); throw IllegalStateException("root_timeout") }
                Thread.sleep(100)
            }
        }
        reader.join(2000)
        return Result(code, out.toString().trim())
    }
}
