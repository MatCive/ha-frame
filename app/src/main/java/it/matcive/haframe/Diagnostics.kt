package it.matcive.haframe

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Diagnostica senza adb: salva l'ultimo crash e restituisce il log dell'app,
 * scaricabile dalla pagina web del tablet (/api/logs, PIN amministrazione).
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
            } catch (_: Throwable) {}
            previous?.uncaughtException(thread, e)
        }
    }

    fun log(msg: String) = Log.i(TAG, msg)

    /** Rapporto testuale: dispositivo, versione, ultimo crash e log recente dell'app. */
    fun report(ctx: Context): String = buildString {
        val p = Prefs(ctx)
        appendLine("HA Frame ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) ${BuildConfig.FLAVOR} ${BuildConfig.BUILD_TYPE}")
        appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} · Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
        appendLine("Time: ${now()}")
        appendLine("Mode: ${FrameState.mode} · setupDone=${p.setupDone} · settingsPin=${p.settingsPin.isNotEmpty()} · openTarget=${p.openTarget}")
        appendLine("Brightness: ${p.brightnessMode} · target=${BrightnessController.target()} · lux=${BrightnessController.lastLux}")
        appendLine("Admin=${ScreenController.isAdminActive(ctx)} · updates=${if (Updater.enabled) Updater.state else "n/a"}")
        appendLine()
        appendLine("===== Last crash =====")
        appendLine(crashFile(ctx).takeIf { it.exists() }?.readText() ?: "none")
        appendLine()
        appendLine("===== Log (this app) =====")
        try {
            // Da Android 4.1 un'app legge solo il proprio log: nessun dato di altre app.
            val proc = Runtime.getRuntime().exec(arrayOf("logcat", "-d", "-v", "time", "-t", "3000"))
            append(proc.inputStream.bufferedReader().readText())
            proc.waitFor()
        } catch (e: Exception) {
            appendLine("logcat error: ${e.message}")
        }
    }

    private fun now() = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.ROOT).format(Date())
}
