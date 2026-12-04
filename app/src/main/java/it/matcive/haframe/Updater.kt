package it.matcive.haframe

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.admin.DevicePolicyManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.IntentCompat
import androidx.core.content.edit
import org.json.JSONObject
import java.io.File
import java.net.URL
import java.security.MessageDigest
import java.util.Locale
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors

/**
 * Aggiornamenti automatici fuori dal Play Store (solo variante "sideload").
 *
 * Sul server (es. bucket Cloudflare R2 pubblico) ci sono:
 *   latest.json  { "versionCode": 6, "versionName": "0.6.0", "apk": "HAFrame-0.6.0.apk",
 *                  "sha256": "…", "size": 123, "minSdk": 23, "notes": { "it": "…", "en": "…" } }
 *   HAFrame-0.6.0.apk  (firmato con la stessa chiave dell'app installata)
 *
 * Installazione, dalla più alla meno automatica:
 *   1. "device_owner": l'app è proprietario del dispositivo → installazione silenziosa (Android 6+)
 *   2. "root": `pm install` tramite su
 *   3. "prompt": finestra di sistema "Installa", da confermare con un tocco
 * Dopo l'installazione Android riavvia l'app (MY_PACKAGE_REPLACED → BootReceiver).
 */
object Updater {

    enum class State { IDLE, CHECKING, UP_TO_DATE, AVAILABLE, DOWNLOADING, READY, INSTALLING, WAITING_CONFIRM, ERROR }

    data class Release(
        val versionCode: Int,
        val versionName: String,
        val apkUrl: String,
        val sha256: String,
        val size: Long,
        val minSdk: Int,
        val notes: String
    )

    fun interface Listener { fun onUpdateState() }

    val enabled: Boolean get() = BuildConfig.UPDATES_ENABLED

    @Volatile var state = State.IDLE; private set
    @Volatile var release: Release? = null; private set
    @Volatile var progress = 0; private set
    @Volatile var lastError = ""; private set
    @Volatile var lastCheck = 0L; private set
    @Volatile private var apkFile: File? = null

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val listeners = CopyOnWriteArraySet<Listener>()

    fun addListener(l: Listener) { listeners.add(l) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    private fun set(s: State, err: String = "") {
        state = s
        lastError = err
        main.post { listeners.forEach { it.onUpdateState() } }
    }

    fun manifestUrl(p: Prefs): String = p.updateUrl.ifEmpty { BuildConfig.UPDATE_URL }

    /** Metodo di installazione disponibile: device_owner, root oppure prompt. */
    fun installMethod(ctx: Context): String {
        val dpm = ctx.getSystemService(Context.DEVICE_POLICY_SERVICE) as DevicePolicyManager
        return when {
            dpm.isDeviceOwnerApp(ctx.packageName) -> "device_owner"
            // "Installa con root" vale solo se il root c'è davvero (su presente sul tablet).
            Prefs(ctx).updateUseRoot && RootShell.suPath() != null && !RootShell.knownUnavailable -> "root"
            else -> "prompt"
        }
    }

    fun isSilent(ctx: Context) = installMethod(ctx) != "prompt"

    // ------------------------------------------------------------ verifica

    /** Scarica latest.json e confronta il versionCode con quello installato. */
    fun checkNow(ctx: Context, then: ((Release?) -> Unit)? = null) {
        if (!enabled) return
        val app = ctx.applicationContext
        val url = manifestUrl(Prefs(app))
        if (url.isEmpty()) { set(State.ERROR, "no_url"); return }
        if (state == State.DOWNLOADING || state == State.INSTALLING) return
        set(State.CHECKING)
        io.execute {
            try {
                val conn = Tls.open(app, url)
                conn.setRequestProperty("Cache-Control", "no-cache")
                val body = try {
                    check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
                    conn.inputStream.bufferedReader().readText()
                } finally { conn.disconnect() }
                val json = JSONObject(body)
                rememberLogUploadUrl(app, json)
                val r = parse(app, url, json)
                lastCheck = System.currentTimeMillis()
                val newer = r.versionCode > BuildConfig.VERSION_CODE && r.minSdk <= Build.VERSION.SDK_INT
                release = if (newer) r else null
                if (newer) {
                    // Un APK già scaricato e verificato per questa versione è pronto da installare.
                    val f = cachedApk(app, r)
                    if (f.exists() && sha256(f).equals(r.sha256, true)) { apkFile = f; set(State.READY) }
                    else set(State.AVAILABLE)
                } else set(State.UP_TO_DATE)
                main.post { then?.invoke(release) }
            } catch (e: Exception) {
                AppLog.w("$TAG: Verifica aggiornamenti fallita", e)
                set(State.ERROR, e.message ?: e.javaClass.simpleName)
                main.post { then?.invoke(null) }
            }
        }
    }

    /** latest.json può indicare il server per i log: così si cambia senza pubblicare una nuova versione. */
    private fun rememberLogUploadUrl(ctx: Context, j: JSONObject) {
        if (!j.has("logUploadUrl")) return
        val v = j.optString("logUploadUrl").trim()
        val sp = Prefs(ctx).sp
        if (v.isEmpty() || v.startsWith("https://")) {
            if (sp.getString("log_upload_url_remote", "") != v) sp.edit().putString("log_upload_url_remote", v).apply()
        }
    }

    private fun parse(ctx: Context, manifestUrl: String, j: JSONObject): Release {
        val lang = AppLanguage.current().ifEmpty { Locale.getDefault().language }
        val notes = when (val n = j.opt("notes")) {
            is JSONObject -> n.optString(lang).ifEmpty { n.optString("en").ifEmpty { n.optString("it") } }
            is String -> n
            else -> ""
        }
        val apk = j.getString("apk")
        return Release(
            versionCode = j.getInt("versionCode"),
            versionName = j.optString("versionName", j.getInt("versionCode").toString()),
            apkUrl = URL(URL(manifestUrl), apk).toString(),   // accetta percorsi relativi al manifest
            sha256 = j.getString("sha256").lowercase(Locale.ROOT),
            size = j.optLong("size", -1),
            minSdk = j.optInt("minSdk", 1),
            notes = notes
        )
    }

    // ------------------------------------------------------------ download

    private fun cachedApk(ctx: Context, r: Release) =
        File(File(ctx.cacheDir, "updates").apply { mkdirs() }, "HAFrame-${r.versionCode}.apk")

    /** Scarica (se serve), verifica e installa. */
    fun downloadAndInstall(ctx: Context) {
        if (!enabled) return
        val app = ctx.applicationContext
        val r = release ?: return
        if (state == State.READY && apkFile?.exists() == true) { install(app); return }
        if (state == State.DOWNLOADING || state == State.INSTALLING) return
        progress = 0
        set(State.DOWNLOADING)
        io.execute {
            try {
                val f = download(app, r)
                apkFile = f
                set(State.READY)
                main.post { install(app) }
            } catch (e: Exception) {
                AppLog.w("$TAG: Download aggiornamento fallito", e)
                set(State.ERROR, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    /** Solo download e verifica (usato in modalità automatica quando serve la conferma dell'utente). */
    fun download(ctx: Context) {
        val app = ctx.applicationContext
        val r = release ?: return
        if (state != State.AVAILABLE) return
        set(State.DOWNLOADING)
        io.execute {
            try { apkFile = download(app, r); set(State.READY) }
            catch (e: Exception) { set(State.ERROR, e.message ?: e.javaClass.simpleName) }
        }
    }

    private fun download(ctx: Context, r: Release): File {
        val dir = File(ctx.cacheDir, "updates")
        dir.listFiles()?.forEach { if (it.name != "HAFrame-${r.versionCode}.apk") it.delete() }
        val target = cachedApk(ctx, r)
        if (target.exists() && sha256(target).equals(r.sha256, true)) return target
        val tmp = File(dir, target.name + ".part")
        val conn = Tls.open(ctx, r.apkUrl, 30_000)
        try {
            check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
            val total = if (r.size > 0) r.size else conn.contentLength.toLong()
            conn.inputStream.use { input ->
                tmp.outputStream().use { out ->
                    val buf = ByteArray(64 * 1024)
                    var done = 0L
                    var lastPct = -1
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        done += n
                        if (total > 0) {
                            val pct = (done * 100 / total).toInt()
                            if (pct != lastPct) { lastPct = pct; progress = pct; main.post { listeners.forEach { it.onUpdateState() } } }
                        }
                    }
                }
            }
        } finally { conn.disconnect() }

        // Verifiche: impronta SHA-256, nome del pacchetto e versione. La firma la verifica Android.
        val hash = sha256(tmp)
        if (!hash.equals(r.sha256, true)) { tmp.delete(); error("sha256_mismatch") }
        @Suppress("DEPRECATION")
        val info = ctx.packageManager.getPackageArchiveInfo(tmp.absolutePath, 0)
        @Suppress("DEPRECATION")
        if (info == null || info.packageName != ctx.packageName || info.versionCode != r.versionCode) {
            tmp.delete(); error("invalid_apk")
        }
        tmp.renameTo(target)
        return target
    }

    private fun sha256(f: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        f.inputStream().use { input ->
            val buf = ByteArray(64 * 1024)
            while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    // ------------------------------------------------------------ installazione

    fun install(ctx: Context) {
        val app = ctx.applicationContext
        val f = apkFile ?: return
        val r = release ?: return
        // Su Android 8+ serve il permesso "Installa app sconosciute" per questa app (tranne device owner).
        if (Build.VERSION.SDK_INT >= 26 && installMethod(app) == "prompt" &&
            !app.packageManager.canRequestPackageInstalls()) {
            set(State.ERROR, "install_permission")
            try {
                app.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${app.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (_: Exception) {}
            return
        }
        Prefs(app).sp.edit { putInt("update_installing_code", r.versionCode) }
        set(State.INSTALLING)
        io.execute {
            try {
                if (installMethod(app) == "root") {
                    try {
                        installWithRoot(f)
                    } catch (e: Exception) {
                        // Root negato o non funzionante: si ripiega sull'installazione con conferma.
                        AppLog.w("$TAG: Installazione con root fallita, uso la conferma di Android", e)
                        RootShell.markUnavailable()
                        installWithSession(app, f)
                    }
                } else installWithSession(app, f)
            } catch (e: Exception) {
                AppLog.w("$TAG: Installazione fallita", e)
                set(State.ERROR, e.message ?: e.javaClass.simpleName)
            }
        }
    }

    private fun installWithRoot(f: File) {
        val tmp = "/data/local/tmp/haframe-update.apk"
        val cmd = "cp '${f.absolutePath}' $tmp && chmod 644 $tmp && pm install -r $tmp; r=\$?; rm -f $tmp; exit \$r"
        val r = RootShell.run(cmd)
        // Se l'installazione riesce il processo viene chiuso da Android prima di arrivare qui.
        check(r.code == 0 && !r.output.contains("Failure")) { r.output.ifEmpty { "su: ${r.code}" } }
    }

    private fun installWithSession(ctx: Context, f: File) {
        val pi = ctx.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(ctx.packageName)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
        }
        val id = pi.createSession(params)
        pi.openSession(id).use { session ->
            f.inputStream().use { input ->
                session.openWrite("base.apk", 0, f.length()).use { out ->
                    input.copyTo(out, 64 * 1024)
                    session.fsync(out)
                }
            }
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
            val status = PendingIntent.getBroadcast(
                ctx, id, Intent(ctx, UpdateReceiver::class.java).setAction(ACTION_STATUS), flags
            )
            session.commit(status.intentSender)
        }
    }

    /** Esito dell'installazione inviato dal sistema. */
    internal fun onInstallStatus(ctx: Context, intent: Intent) {
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                set(State.WAITING_CONFIRM)
                try {
                    ctx.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                } catch (e: Exception) {
                    notifyAvailable(ctx)
                }
            }
            PackageInstaller.STATUS_SUCCESS -> set(State.IDLE)
            else -> {
                val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "status $status"
                // L'utente ha annullato: l'aggiornamento resta pronto.
                if (status == PackageInstaller.STATUS_FAILURE_ABORTED) set(State.READY) else set(State.ERROR, msg)
            }
        }
    }

    // ------------------------------------------------------------ controllo periodico

    /**
     * Chiamato periodicamente dal servizio. In modalità "install" installa da solo se possibile
     * (device owner/root), altrimenti scarica e mostra sulla cornice l'avviso da toccare.
     */
    fun autoCheck(ctx: Context) {
        if (!enabled) return
        val app = ctx.applicationContext
        val mode = Prefs(app).updateMode
        if (mode == "off" || manifestUrl(Prefs(app)).isEmpty()) return
        checkNow(app) { r ->
            if (r == null) return@checkNow
            if (mode == "install") {
                if (isSilent(app)) {
                    if (HomeAssistantActivity.visible) return@checkNow   // non interrompo chi sta usando la dashboard
                    downloadAndInstall(app)
                } else download(app)
            }
            notifyAvailable(app)
        }
    }

    fun notifyAvailable(ctx: Context) {
        val r = release ?: return
        val nm = ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL,
                ctx.localizedString(R.string.update_channel), NotificationManager.IMPORTANCE_DEFAULT))
        }
        val open = PendingIntent.getActivity(
            ctx, 2, Intent(ctx, SettingsActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        nm.notify(NOTIF_ID, NotificationCompat.Builder(ctx, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(ctx.localizedString(R.string.update_available_title, r.versionName))
            .setContentText(r.notes.ifEmpty { ctx.localizedString(R.string.update_tap_to_install) })
            .setContentIntent(open)
            .setAutoCancel(true)
            .build())
    }

    /** Dopo il riavvio: l'aggiornamento è andato a buon fine? Restituisce la versione installata. */
    fun consumeJustUpdated(ctx: Context): String? {
        val p = Prefs(ctx)
        val code = p.sp.getInt("update_installing_code", -1)
        if (code < 0) return null
        p.sp.edit { remove("update_installing_code") }
        (ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager).cancel(NOTIF_ID)
        return if (BuildConfig.VERSION_CODE >= code) BuildConfig.VERSION_NAME else null
    }

    const val ACTION_STATUS = "it.matcive.haframe.UPDATE_STATUS"
    private const val CHANNEL = "updates"
    private const val NOTIF_ID = 2
    private const val TAG = "Updater"
}

class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Updater.ACTION_STATUS) Updater.onInstallStatus(context, intent)
    }
}
