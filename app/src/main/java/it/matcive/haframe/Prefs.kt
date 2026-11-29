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
    val openMode: String get() = str("open_mode", "webview")          // webview | external
    val externalPackage: String get() = str("external_package", "")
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

    // --- Orari ---
    val slideshowScheduleEnabled: Boolean get() = sp.getBoolean("slideshow_schedule", false)
    val slideshowStart: String get() = str("slideshow_start", "07:00")
    val slideshowEnd: String get() = str("slideshow_end", "23:00")
    val screenScheduleEnabled: Boolean get() = sp.getBoolean("screen_schedule", false)
    val screenOn: String get() = str("screen_on", "07:00")
    val screenOff: String get() = str("screen_off", "23:30")

    // --- Batteria ---
    val chargeMode: String get() = str("charge_mode", "off")           // off | ha_switch | root
    val chargeMin: Int get() = int("charge_min", 40).coerceIn(5, 95)
    val chargeMax: Int get() = int("charge_max", 80).coerceIn(10, 100)
    val chargeSwitchEntity: String get() = str("charge_switch_entity", "")

    // --- Server web ---
    val webPort: Int get() = int("web_port", 8080).coerceIn(1024, 65535)
    val webPin: String get() = str("web_pin", "")

    // --- Sicurezza ---
    val settingsPin: String get() = str("settings_pin", "")

    private fun str(key: String, def: String): String =
        sp.getString(key, def)?.trim()?.takeIf { it.isNotEmpty() } ?: def

    private fun int(key: String, def: Int): Int =
        sp.getString(key, null)?.trim()?.toIntOrNull() ?: def
}
