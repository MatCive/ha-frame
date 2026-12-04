package it.matcive.haframe

import android.content.Context
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Registro dell'app su file, consultabile senza adb.
 *
 * Livello di dettaglio (Impostazioni → Diagnostica e log):
 *  - "none":   non viene salvato nulla (il log di sistema continua a funzionare)
 *  - "errors": solo avvisi ed errori
 *  - "all":    tutto, comprese le informazioni sul funzionamento normale
 *
 * Un file al giorno in files/logs/haframe-AAAA-MM-GG.log; quelli più vecchi di N giorni vengono eliminati.
 * La scrittura avviene su un thread dedicato, così non rallenta mai l'interfaccia.
 */
object AppLog {

    enum class Level { NONE, ERRORS, ALL }

    const val TAG = "HAFrame"
    private const val DIR = "logs"
    private const val PREFIX = "haframe-"
    private const val SUFFIX = ".log"
    /** Limite di sicurezza per un singolo file giornaliero (evita di riempire la memoria del tablet). */
    private const val MAX_FILE_BYTES = 5L * 1024 * 1024

    @Volatile private var dir: File? = null
    @Volatile var level: Level = Level.ERRORS
        private set
    @Volatile var retentionDays: Int = 7
        private set
    @Volatile private var lastCleanupDay = ""
    /** Filtro privacy con i valori configurati (indirizzi, entità, token…): vedi [Privacy]. */
    @Volatile private var redact: (String) -> String = { Privacy.redact(it) }

    private val writer = Executors.newSingleThreadExecutor { r -> Thread(r, "haframe-log").apply { isDaemon = true } }

    /** Da chiamare all'avvio e quando cambiano le impostazioni. */
    fun init(ctx: Context) {
        dir = File(ctx.applicationContext.filesDir, DIR)
        reload(Prefs(ctx))
    }

    fun reload(p: Prefs) {
        redact = Privacy.redactor(Privacy.secretsFrom(p))
        level = parseLevel(p.logLevel)
        retentionDays = p.logRetentionDays
        lastCleanupDay = ""        // ripulisce alla prossima scrittura con la nuova durata
        writer.execute { cleanup(today()) }
    }

    /** Applica il filtro privacy (anche al rapporto di diagnostica). */
    fun sanitize(text: String): String = runCatching { redact(text) }.getOrDefault("<redacted>")

    // Anche il log di sistema riceve solo testo filtrato: il rapporto include le righe di HA Frame.
    fun i(msg: String) {
        Log.i(TAG, sanitize(msg))
        if (level == Level.ALL) write("I", msg, null)
    }

    fun w(msg: String, e: Throwable? = null) {
        Log.w(TAG, sanitize(withStack(msg, e)))
        if (level != Level.NONE) write("W", msg, e)
    }

    fun e(msg: String, e: Throwable? = null) {
        Log.e(TAG, sanitize(withStack(msg, e)))
        if (level != Level.NONE) write("E", msg, e)
    }

    /** Scrittura sincrona (crash: il processo sta per terminare). */
    fun crash(msg: String, e: Throwable) {
        if (level == Level.NONE) return
        try { append(format("E", msg, e, Thread.currentThread().name)) } catch (_: Throwable) {}
    }

    /** File di log presenti, dal più recente. */
    fun files(): List<File> =
        dir?.listFiles { f -> f.name.startsWith(PREFIX) && f.name.endsWith(SUFFIX) }
            ?.sortedByDescending { it.name }.orEmpty()

    fun totalBytes(): Long = files().sumOf { it.length() }

    /** Contenuto di tutti i file, dal più vecchio al più recente. */
    fun readAll(): String = buildString {
        flush()
        for (f in files().reversed()) {
            appendLine("----- ${f.name} -----")
            append(runCatching { f.readText() }.getOrDefault(""))
        }
    }

    fun clear() {
        flush()
        files().forEach { it.delete() }
    }

    /** Attende che i messaggi in coda siano scritti (max 2 s). */
    fun flush() {
        try { writer.submit {}.get(2, java.util.concurrent.TimeUnit.SECONDS) } catch (_: Exception) {}
    }

    // ------------------------------------------------------------------ interni

    private fun withStack(msg: String, e: Throwable?): String =
        if (e == null) msg else msg + "\n" + Log.getStackTraceString(e)

    private fun write(lvl: String, msg: String, e: Throwable?) {
        val thread = Thread.currentThread().name
        val line = format(lvl, msg, e, thread)
        try { writer.execute { runCatching { append(line) } } } catch (_: Exception) {}
    }

    private fun format(lvl: String, msg: String, e: Throwable?, thread: String): String = buildString {
        append(SimpleDateFormat("HH:mm:ss.SSS", Locale.ROOT).format(Date()))
        append(' ').append(lvl).append(" [").append(thread).append("] ").append(sanitize(msg))
        if (e != null) {
            val sw = StringWriter()
            e.printStackTrace(PrintWriter(sw))
            // I messaggi delle eccezioni possono contenere indirizzi o nomi: anche lo stack passa dal filtro.
            append('\n').append(sanitize(sw.toString().trimEnd()))
        }
        append('\n')
    }

    @Synchronized
    private fun append(line: String) {
        val d = dir ?: return
        val day = today()
        if (day != lastCleanupDay) cleanup(day)
        if (!d.exists()) d.mkdirs()
        val f = File(d, "$PREFIX$day$SUFFIX")
        if (f.length() > MAX_FILE_BYTES) return
        f.appendText(line)
    }

    @Synchronized
    private fun cleanup(day: String) {
        lastCleanupDay = day
        val keep = keptDays(day, retentionDays)
        files().filter { it.name.removePrefix(PREFIX).removeSuffix(SUFFIX) !in keep }.forEach { it.delete() }
    }

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT).format(Date())

    fun parseLevel(v: String): Level = when (v) {
        "none" -> Level.NONE
        "all" -> Level.ALL
        else -> Level.ERRORS
    }

    /** Giorni (AAAA-MM-GG) da conservare: oggi e i [days]-1 precedenti. */
    fun keptDays(today: String, days: Int): Set<String> {
        val fmt = SimpleDateFormat("yyyy-MM-dd", Locale.ROOT)
        val cal = java.util.Calendar.getInstance()
        cal.time = fmt.parse(today) ?: return setOf(today)
        return (0 until days.coerceAtLeast(1)).map {
            fmt.format(cal.time).also { cal.add(java.util.Calendar.DAY_OF_MONTH, -1) }
        }.toSet()
    }
}
