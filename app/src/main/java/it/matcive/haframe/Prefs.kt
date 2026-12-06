package it.matcive.haframe

import android.content.Context
import android.content.SharedPreferences
import androidx.preference.PreferenceManager

/**
 * Accesso tipizzato alle impostazioni (salvate con androidx.preference,
 * le chiavi corrispondono a res/xml/preferences.xml).
 */
class Prefs(context: Context) {

    val sp: SharedPreferences = PreferenceManager.getDefaultSharedPreferences(context.applicationContext)

    // --- Configurazione iniziale ---
    /** Le installazioni precedenti con URL già impostato non ripetono la configurazione. */
    val setupDone: Boolean get() = sp.getBoolean("setup_done", sp.contains("ha_url"))

    // --- Home Assistant ---
    val haUrl: String get() = str("ha_url", "http://homeassistant.local:8123")
    val haToken: String get() = str("ha_token", "")
    /**
     * Con cosa aprire Home Assistant: "webview" (integrato), "browser" (browser predefinito)
     * oppure il nome di pacchetto di un'app installata (es. com.procoit.kioskbrowser).
     * Il vecchio valore "external" (v0.1–0.3) viene convertito automaticamente.
     */
    val openTarget: String get() {
        val mode = str("open_mode", "webview")
        return if (mode == "external") str("external_package", "browser") else mode
    }
    val usesWebView: Boolean get() = openTarget == "webview"
    val haIdleTimeoutSec: Int get() = int("ha_idle_timeout", 120)
    /** Tiene Home Assistant caricato in memoria (apertura immediata). */
    val keepHaLoaded: Boolean get() = sp.getBoolean("keep_ha_loaded", true)

    // --- Cornice ---
    val slideIntervalSec: Int get() = int("slide_interval", 15).coerceAtLeast(3)
    val transition: String get() = str("transition", "random")      // fade|slide|zoom|random
    val transitionMs: Int get() = int("transition_ms", 1200).coerceIn(200, 5000)
    val kenBurns: Boolean get() = sp.getBoolean("ken_burns", true)
    val fillScreen: Boolean get() = sp.getBoolean("fill_screen", false)
    val shuffle: Boolean get() = sp.getBoolean("shuffle", true)
    val showClock: Boolean get() = sp.getBoolean("show_clock", true)
    val showDate: Boolean get() = sp.getBoolean("show_date", true)

    // --- Immich ---
    val immichEnabled: Boolean get() = sp.getBoolean("immich_enabled", false)
    val immichUrl: String get() = str("immich_url", "")
    val immichKey: String get() = str("immich_key", "")
    /** Id degli album scelti (separati da virgola) e relativi nomi, solo per il riepilogo. */
    val immichAlbums: List<String> get() = str("immich_albums", "").split(',').map { it.trim() }.filter { it.isNotEmpty() }
    val immichAlbumNames: String get() = str("immich_album_names", "")
    val immichMemories: Boolean get() = sp.getBoolean("immich_memories", true)
    val immichFavorites: Boolean get() = sp.getBoolean("immich_favorites", false)
    val immichMax: Int get() = int("immich_max", 300).coerceIn(10, 5000)
    val immichLastSync: Long get() = sp.getLong("immich_last_sync", 0L)

    // --- Orari ---
    val slideshowScheduleEnabled: Boolean get() = sp.getBoolean("slideshow_schedule", false)
    val slideshowStart: String get() = str("slideshow_start", "07:00")
    val slideshowEnd: String get() = str("slideshow_end", "23:00")
    val screenScheduleEnabled: Boolean get() = sp.getBoolean("screen_schedule", false)
    val screenOn: String get() = str("screen_on", "07:00")
    val screenOff: String get() = str("screen_off", "23:30")

    /** Programmi settimanali (più fasce per giorno). Se mancano derivano dalla fascia unica delle versioni ≤ 0.6. */
    val photoSchedule: WeeklySchedule
        get() = sp.getString("photo_windows", null)?.let { WeeklySchedule.parse(it) }
            ?: WeeklySchedule.everyDay(slideshowStart, slideshowEnd)
    val screenSchedule: WeeklySchedule
        get() = sp.getString("screen_windows", null)?.let { WeeklySchedule.parse(it) }
            ?: WeeklySchedule.everyDay(screenOn, screenOff)

    fun saveSchedule(kind: String, s: WeeklySchedule) {
        sp.edit().putString(if (kind == "screen") "screen_windows" else "photo_windows", s.serialize()).apply()
    }

    // --- Luminosità ---
    val brightnessMode: String get() = str("brightness_mode", "off")   // off|auto|sensor|camera|ha
    val brightnessMin: Int get() = int("brightness_min", 10).coerceIn(1, 100)
    val brightnessMax: Int get() = int("brightness_max", 100).coerceIn(1, 100)
    val brightnessHaEntity: String get() = str("brightness_ha_entity", "sun.sun")
    /** Ogni quanto misurare con fotocamera o sensore di Home Assistant (il sensore di luce è continuo). */
    val brightnessIntervalSec: Int get() = int("brightness_interval", 60).coerceIn(15, 3600)

    // --- Aggiornamenti (solo variante sideload) ---
    /** URL di latest.json; vuoto = quello impostato in fase di build (BuildConfig.UPDATE_URL). */
    val updateUrl: String get() = str("update_url", "")
    val updateMode: String get() = str("update_mode", "install")        // off | notify | install
    val updateUseRoot: Boolean get() = sp.getBoolean("update_use_root", false)

    // --- Batteria ---
    val chargeMode: String get() = str("charge_mode", "off")           // off | ha_switch | root
    val chargeMin: Int get() = int("charge_min", 40).coerceIn(5, 95)
    val chargeMax: Int get() = int("charge_max", 80).coerceIn(10, 100)
    val chargeSwitchEntity: String get() = str("charge_switch_entity", "")

    // --- Server web ---
    val webPort: Int get() = int("web_port", 8080).coerceIn(1024, 65535)
    /** PIN amministrazione: protegge l'API di controllo (schermo, ricarica, stato). */
    val webPin: String get() = str("web_pin", "")

    /**
     * PIN per caricare/vedere/eliminare le foto dalla pagina web. Generato al primo uso,
     * così chi inquadra il QR code non può caricare foto senza conoscerlo. Vuoto = nessuna protezione.
     */
    val uploadPin: String get() {
        if (!sp.contains("upload_pin")) {
            val pin = (1000 + java.security.SecureRandom().nextInt(9000)).toString()
            sp.edit().putString("upload_pin", pin).apply()
            return pin
        }
        return sp.getString("upload_pin", "")?.trim() ?: ""
    }

    // --- QR code fisso sulla cornice ---
    val qrCorner: Boolean get() = sp.getBoolean("qr_corner", false)
    val qrCornerPosition: String get() = str("qr_corner_position", "bottom_left") // bottom_left|top_left|top_right

    // --- Home Assistant tra le foto ---
    /** Ogni quante foto mostrare la dashboard di Home Assistant (0 = mai). */
    val haEveryPhotos: Int get() = int("ha_every_photos", 0).coerceIn(0, 1000)
    /** Per quanti secondi resta visibile prima di tornare alle foto. */
    val haShowSeconds: Int get() = int("ha_show_seconds", 30).coerceIn(5, 3600)

    // --- Diagnostica ---
    /** Dettaglio del registro su file: none | errors | all. */
    val logLevel: String get() = str("log_level", "errors")
    /** Giorni di registro conservati sul tablet. */
    val logRetentionDays: Int get() = int("log_retention_days", 7).coerceIn(1, 90)
    /**
     * Server per caricare il log: quello ricevuto con latest.json (aggiornabile senza nuova versione
     * cambiando la variabile HAFRAME_LOG_UPLOAD_URL su GitHub) oppure quello compilato nell'app.
     */
    /** Carica da solo il log dopo un arresto anomalo (al riavvio). Disattivato di serie: lo sceglie l'utente. */
    val logCrashUpload: Boolean get() = sp.getBoolean("log_crash_upload", false)
    val logUploadUrl: String get() =
        str("log_upload_url_remote", BuildConfig.LOG_UPLOAD_URL).trim().trimEnd('/')

    // --- Novità ---
    /** Ultima versione di cui l'utente ha visto le novità. */
    var lastSeenChangelog: Int
        get() = sp.getInt("last_seen_changelog", 0)
        set(v) { sp.edit().putInt("last_seen_changelog", v).apply() }

    // --- Sicurezza ---
    val settingsPin: String get() = str("settings_pin", "")

    private fun str(key: String, def: String): String =
        sp.getString(key, def)?.trim()?.takeIf { it.isNotEmpty() } ?: def

    private fun int(key: String, def: Int): Int =
        sp.getString(key, null)?.trim()?.toIntOrNull() ?: def
}
