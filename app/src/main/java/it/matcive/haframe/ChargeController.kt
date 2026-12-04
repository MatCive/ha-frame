package it.matcive.haframe

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.Executors

/**
 * Mantiene la batteria tra [Prefs.chargeMin] e [Prefs.chargeMax] (isteresi, es. 40–80%).
 *
 * Android senza root NON permette a un'app di interrompere la ricarica, quindi le modalità sono:
 *  - "ha_switch": l'app accende/spegne una presa smart tramite l'API di Home Assistant (consigliata)
 *  - "root":      scrive nei file di sistema del caricatore (solo tablet con root, dipende dal modello)
 *  - "off":       nessun controllo (lo stato batteria è comunque esposto su /api/status)
 */
class ChargeController(private val ctx: Context) {

    data class Status(
        var level: Int = -1,
        var plugged: Boolean = false,
        var charging: Boolean = false,
        var temperatureC: Float = 0f,
        var desiredCharging: Boolean? = null,
        var lastAction: String = "",
        var lastActionAt: Long = 0,
        var lastError: String = ""
    )

    val status = Status()
    private val io = Executors.newSingleThreadExecutor()
    private var lastSentAt = 0L

    fun onBatteryChanged(level: Int, plugged: Boolean, charging: Boolean, temperatureC: Float) {
        status.level = level; status.plugged = plugged
        status.charging = charging; status.temperatureC = temperatureC

        val p = Prefs(ctx)
        if (p.chargeMode == "off" || level < 0) return

        val min = p.chargeMin
        val max = p.chargeMax.coerceAtLeast(min + 5)
        val previous = status.desiredCharging
        val desired = when {
            level <= SAFETY_LEVEL -> true
            level >= max -> false
            level <= min -> true
            else -> previous ?: return            // in mezzo: mantieni la decisione precedente
        }
        status.desiredCharging = desired

        // Stato reale: con presa smart guardo "collegato", con root guardo "in carica".
        val actual = if (p.chargeMode == "ha_switch") plugged else charging
        val now = System.currentTimeMillis()
        val changed = desired != previous
        val mismatch = desired != actual && now - lastSentAt > RETRY_MS
        if (changed || mismatch) {
            lastSentAt = now
            apply(p, desired)
        }
    }

    /** Forza un comando (usato anche dal pulsante di test nelle impostazioni). */
    fun apply(p: Prefs, enable: Boolean) {
        io.execute {
            val result = runCatching {
                when (p.chargeMode) {
                    "ha_switch" -> setHaSwitch(p, enable)
                    "root" -> setRootCharging(enable)
                    else -> error(ctx.localizedString(R.string.charge_err_disabled))
                }
            }
            status.lastAction = ctx.localizedString(if (enable) R.string.charge_on else R.string.charge_off)
            status.lastActionAt = System.currentTimeMillis()
            status.lastError = result.exceptionOrNull()?.message ?: ""
            val msg = "$TAG: ${status.lastAction} (batteria ${status.level}%) ${status.lastError}"
            if (status.lastError.isEmpty()) AppLog.i(msg) else AppLog.w(msg)
        }
    }

    private fun setHaSwitch(p: Prefs, enable: Boolean) {
        val entity = p.chargeSwitchEntity
        require(entity.contains('.')) { ctx.localizedString(R.string.charge_err_entity) }
        require(p.haToken.isNotEmpty()) { ctx.localizedString(R.string.charge_err_token) }
        HomeAssistantApi(ctx, p) { code -> ctx.localizedString(R.string.charge_err_http, code) }.callService(entity.substringBefore('.'), if (enable) "turn_on" else "turn_off", entity)
    }

    private fun setRootCharging(enable: Boolean) {
        val node = ROOT_NODES.firstOrNull { File(it.path).exists() }
            ?: error(ctx.localizedString(R.string.charge_err_no_node))
        val value = if (enable) node.enableValue else node.disableValue
        check(RootShell.suPath() != null) { ctx.localizedString(R.string.root_not_available) }
        val r = RootShell.run("echo $value > ${node.path}", timeoutSec = 30)
        check(r.code == 0) { ctx.localizedString(R.string.charge_err_su, r.code) }
    }

    private data class Node(val path: String, val enableValue: String, val disableValue: String)

    companion object {
        private const val TAG = "ChargeController"
        private const val SAFETY_LEVEL = 15
        private const val RETRY_MS = 10 * 60_000L

        /** Percorsi noti (variano per produttore/kernel). */
        private val ROOT_NODES = listOf(
            Node("/sys/class/power_supply/battery/charging_enabled", "1", "0"),
            Node("/sys/class/power_supply/battery/battery_charging_enabled", "1", "0"),
            Node("/sys/class/power_supply/battery/input_suspend", "0", "1"),
            Node("/sys/class/power_supply/battery/store_mode", "0", "1"),
            Node("/sys/class/power_supply/battery/batt_slate_mode", "0", "1"),
            Node("/sys/class/power_supply/ac/charging_enabled", "1", "0"),
            Node("/sys/devices/platform/battery/ChargerEnable", "1", "0"),
            Node("/sys/class/hw_power/charger/charge_data/enable_charger", "1", "0"),
        )
    }
}

/** Client minimale per l'API REST di Home Assistant. */
class HomeAssistantApi(
    private val ctx: Context,
    private val p: Prefs,
    private val httpError: (Int) -> String = { "HTTP $it" }
) {

    fun callService(domain: String, service: String, entityId: String) {
        val conn = Tls.open(ctx, p.haUrl.trimEnd('/') + "/api/services/$domain/$service", 10_000)
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            conn.doOutput = true
            conn.setRequestProperty("Authorization", "Bearer ${p.haToken}")
            conn.setRequestProperty("Content-Type", "application/json")
            conn.outputStream.use {
                it.write(JSONObject().put("entity_id", entityId).toString().toByteArray())
            }
            val code = conn.responseCode
            check(code in 200..299) { httpError(code) }
        } finally {
            conn.disconnect()
        }
    }
}
