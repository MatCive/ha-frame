package it.matcive.haframe

import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.pm.ServiceInfo
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import java.net.Inet4Address
import java.net.NetworkInterface

class FrameApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.init(this)
        Diagnostics.install(this)
        AppLog.i("Avvio HA Frame ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        FrameService.start(this)
    }
}

/**
 * Servizio in primo piano sempre attivo: server web, monitor batteria e allarmi orari.
 */
class FrameService : Service(), SharedPreferences.OnSharedPreferenceChangeListener {

    lateinit var charge: ChargeController
        private set
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private val updateRunnable = object : Runnable {
        override fun run() {
            Updater.autoCheck(this@FrameService)
            handler.postDelayed(this, UPDATE_INTERVAL_MS)
        }
    }
    /** Invio automatico del log dopo un crash: al riavvio, quando la rete è pronta; riprova se non riesce. */
    private var crashUploadTries = 0
    private val crashUploadRunnable: Runnable = object : Runnable {
        override fun run() {
            val self = this
            Thread {
                val done = runCatching { CrashUpload.uploadPending(this@FrameService) }.getOrDefault(false)
                if (!done && ++crashUploadTries < CRASH_UPLOAD_MAX_TRIES) handler.postDelayed(self, CRASH_UPLOAD_RETRY_MS)
            }.start()
        }
    }

    /** Sincronizzazione periodica con Immich (i "Ricordi" cambiano ogni giorno). */
    private val immichRunnable = object : Runnable {
        override fun run() {
            if (prefs.immichEnabled) Immich.syncAsync(this@FrameService)
            handler.postDelayed(this, IMMICH_INTERVAL_MS)
        }
    }
    private val immichChangedRunnable = Runnable { Immich.syncAsync(this) }
    private var server: WebServer? = null
    private var serverPort = -1
    private lateinit var prefs: Prefs

    private val batteryReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            val level = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
            val scale = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
            val status = i.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
            val plugged = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            val temp = i.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) / 10f
            val pct = if (level < 0) -1 else level * 100 / scale
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING
            charge.onBatteryChanged(pct, plugged, charging, temp)
            updateNotification()
        }
    }

    /** Schermo acceso dall'utente (tasto power) durante lo spegnimento programmato. */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (FrameState.desiredMode(prefs) == FrameState.Mode.SLEEP) FrameState.wakeByUser(prefs)
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        prefs = Prefs(this)
        createChannel()
        ServiceCompat.startForeground(
            this, NOTIF_ID, buildNotification(),
            if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        )
        charge = ChargeController(this)
        registerReceiver(batteryReceiver, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_ON))
        prefs.sp.registerOnSharedPreferenceChangeListener(this)
        startServer()
        AlarmScheduler.scheduleAll(this)
        if (Updater.enabled) handler.postDelayed(updateRunnable, UPDATE_FIRST_CHECK_MS)
        handler.postDelayed(immichRunnable, IMMICH_FIRST_SYNC_MS)
        if (CrashUpload.hasPending(this)) handler.postDelayed(crashUploadRunnable, CRASH_UPLOAD_FIRST_MS)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int = START_STICKY

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        prefs.sp.unregisterOnSharedPreferenceChangeListener(this)
        runCatching { unregisterReceiver(batteryReceiver) }
        runCatching { unregisterReceiver(screenReceiver) }
        server?.stop()
        handler.removeCallbacks(updateRunnable)
        handler.removeCallbacks(immichRunnable)
        handler.removeCallbacks(crashUploadRunnable)
        handler.removeCallbacks(immichChangedRunnable)
        instance = null
        super.onDestroy()
    }

    override fun onSharedPreferenceChanged(sp: SharedPreferences?, key: String?) {
        when (key) {
            "web_port" -> startServer()
            "ha_url", "ha_token", "immich_url", "immich_key", "immich_album_names", "charge_switch_entity",
            "brightness_ha_entity", "web_pin", "upload_pin", "settings_pin", "update_url" -> AppLog.reload(prefs)
        }
        when (key) {
            "log_level", "log_retention_days" -> {
                AppLog.reload(prefs)
                AppLog.i("Log: livello ${prefs.logLevel}, conservato ${prefs.logRetentionDays} giorni")
            }
            "screen_schedule", "screen_on", "screen_off", "screen_windows" -> AlarmScheduler.scheduleAll(this)
            "log_crash_upload" -> {
                AppLog.i("Invio automatico del log dopo un crash: ${if (prefs.logCrashUpload) "attivo" else "disattivato"}")
                if (prefs.logCrashUpload && CrashUpload.hasPending(this)) {
                    crashUploadTries = 0
                    handler.removeCallbacks(crashUploadRunnable)
                    handler.postDelayed(crashUploadRunnable, 2_000)
                }
            }
            "ha_url", "open_mode", "keep_ha_loaded" -> HaWebView.reset()
            "brightness_mode", "brightness_min", "brightness_max", "brightness_ha_entity", "brightness_interval", "ha_token" ->
                BrightnessController.restart()
            "immich_enabled", "immich_url", "immich_key", "immich_albums", "immich_memories", "immich_favorites", "immich_max" -> {
                // attendo qualche secondo: l'utente sta probabilmente cambiando più impostazioni
                handler.removeCallbacks(immichChangedRunnable)
                handler.postDelayed(immichChangedRunnable, 3_000)
            }
        }
        FrameState.post(FrameState.Command.REEVALUATE)
    }

    private fun startServer() {
        val port = prefs.webPort
        if (server != null && port == serverPort) return
        server?.stop()
        server = try {
            WebServer(this, port, charge).also { it.start(15_000, false) }
        } catch (e: Exception) {
            AppLog.e("$TAG: Impossibile avviare il server sulla porta $port", e); null
        }
        serverPort = port
        updateNotification()
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val ch = NotificationChannel(CHANNEL, getString(R.string.app_name), NotificationManager.IMPORTANCE_MIN)
            (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val level = if (::charge.isInitialized) charge.status.level else -1
        val text = buildString {
            append(uploadUrl(this@FrameService) ?: localizedString(R.string.no_network))
            if (level >= 0) append(localizedString(R.string.notif_battery, level))
        }
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(text)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .setContentIntent(open)
            .build()
    }

    private fun updateNotification() {
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTIF_ID, buildNotification())
    }

    companion object {
        private const val TAG = "FrameService"
        private const val CHANNEL = "frame"
        private const val NOTIF_ID = 1
        private const val UPDATE_FIRST_CHECK_MS = 2 * 60_000L
        private const val UPDATE_INTERVAL_MS = 6 * 60 * 60_000L
        private const val IMMICH_FIRST_SYNC_MS = 20_000L
        private const val CRASH_UPLOAD_FIRST_MS = 30_000L
        private const val CRASH_UPLOAD_RETRY_MS = 15 * 60_000L
        private const val CRASH_UPLOAD_MAX_TRIES = 4
        private const val IMMICH_INTERVAL_MS = 60 * 60_000L

        @Volatile var instance: FrameService? = null
            private set

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, FrameService::class.java))
            } catch (e: Exception) {
                AppLog.w("$TAG: Avvio servizio non riuscito", e)
            }
        }

        fun localIp(): String? = try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                ?.hostAddress
        } catch (e: Exception) { null }

        fun uploadUrl(ctx: Context): String? = localIp()?.let { "http://$it:${Prefs(ctx).webPort}" }
    }
}
