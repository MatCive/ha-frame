package it.matcive.haframe

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnostica senza adb: salva l'ultimo crash e prepara un rapporto (dispositivo, impostazioni principali,
 * registro su file di [AppLog] e log di sistema dell'app). Il rapporto si scarica dalla pagina web del tablet
 * (/api/logs, PIN amministrazione) oppure si invia da Impostazioni → Diagnostica e log.
 */
object Diagnostics {

    const val TAG = "HAFrame"

    private fun crashFile(ctx: Context) = File(ctx.filesDir, "last_crash.txt")

    /** Registra i crash su file prima di lasciarli gestire ad Android. */
    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            try {
                val sw = StringWriter()
                e.printStackTrace(PrintWriter(sw))
                crashFile(app).writeText("${now()} · v${BuildConfig.VERSION_NAME} · thread ${thread.name}\n$sw")
                CrashUpload.markPending(app)
            } catch (_: Throwable) {}
            AppLog.crash("Crash nel thread ${thread.name}", e)
            previous?.uncaughtException(thread, e)
        }
    }

    fun log(msg: String) = AppLog.i(msg)

    /**
     * Rapporto testuale: dispositivo, versione, ultimo crash e log recente dell'app.
     * Tutto passa dal filtro privacy ([Privacy]): niente indirizzi, nomi, e-mail, token o nomi di foto.
     */
    fun report(ctx: Context): String = AppLog.sanitize(rawReport(ctx))

    private fun rawReport(ctx: Context): String = buildString {
        val p = Prefs(ctx)
        appendLine("HA Frame ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.FLAVOR} ${BuildConfig.BUILD_TYPE}")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Time: ${now()}")
        appendLine("Mode: ${FrameState.mode} · setupDone=${p.setupDone} · settingsPin=${p.settingsPin.isNotEmpty()} · openTarget=${p.openTarget}")
        appendLine("Brightness: ${p.brightnessMode} · target=${BrightnessController.target()} · lux=${BrightnessController.lastLux}")
        appendLine("Admin=${ScreenController.isAdminActive(ctx)} · updates=${if (Updater.enabled) Updater.state else "n/a"}")
        appendLine("Log: level=${p.logLevel} · retention=${p.logRetentionDays}d · files=${AppLog.files().size} (${AppLog.totalBytes() / 1024} KB)")
        appendLine("HA between photos: every=${p.haEveryPhotos} · for=${p.haShowSeconds}s")
        appendLine()
        appendLine("===== Last crash =====")
        appendLine(crashFile(ctx).takeIf { it.exists() }
            ?.let { f -> runCatching { f.readText() }.getOrElse { "unreadable: ${it.javaClass.simpleName}" } } ?: "none")
        appendLine()
        appendLine("===== App log (files, level ${p.logLevel}) =====")
        if (AppLog.level == AppLog.Level.NONE && AppLog.files().isEmpty()) appendLine("disabled")
        else append(AppLog.readAll())
        appendLine()
        appendLine("===== System log (this app) =====")
        try {
            // Da Android 4.1 un'app legge solo il proprio log. In più si prendono solo le righe di HA Frame
            // e i crash: niente messaggi della WebView (la dashboard può mostrare nomi di persone e dispositivi).
            val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "-t", "3000",
                "${AppLog.TAG}:V", "AndroidRuntime:E", "*:S"))
            append(proc.inputStream.bufferedReader().readText())
            proc.waitFor()
        } catch (e: Exception) {
            appendLine("logcat error: ${e.message}")
        }
    }

    /** Scrive il rapporto in un file condivisibile (cache/share/), restituito per l'invio. */
    fun reportFile(ctx: Context): File {
        val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
        dir.listFiles()?.forEach { it.delete() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmm", Locale.ROOT).format(Date())
        return File(dir, "haframe-log-$stamp.txt").apply { writeText(report(ctx)) }
    }

    private fun now() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
}
