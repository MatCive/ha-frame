package it.matcive.haframe

import android.content.Context
import android.content.res.Configuration
import android.content.res.XmlResourceParser
import android.os.Handler
import android.os.Looper
import org.json.JSONArray
import org.json.JSONObject
import org.xmlpull.v1.XmlPullParser
import java.util.Locale

/**
 * Impostazioni modificabili dalla pagina web del tablet (oltre che dal menu sulla cornice).
 * Disponibili solo se sul tablet è impostato il PIN di amministrazione (controllo in [WebServer]).
 *
 * L'elenco viene letto da res/xml/preferences.xml, così la pagina web mostra sempre le stesse sezioni,
 * voci, titoli e scelte del menu, nella lingua del browser. Le voci "action_*" (prove, finestre di
 * dialogo, permessi) restano solo sul tablet. I segreti (token, chiavi, PIN di accesso) non vengono mai
 * inviati alla pagina: si vede solo se sono impostati e si possono sostituire o cancellare.
 *
 * Ogni modifica passa dagli stessi controlli del menu e viene salvata nelle preferenze: il servizio della
 * cornice ([FrameService.onSharedPreferenceChanged]) la applica subito, come se fosse fatta sul tablet.
 */
object RemoteSettings {

    /** Valori mai restituiti alla pagina web. */
    val SECRETS = setOf("ha_token", "immich_key", "web_pin", "settings_pin")
    val PINS = setOf("web_pin", "settings_pin", "upload_pin")
    val NUMERIC = setOf("slide_interval", "transition_ms", "ha_idle_timeout", "charge_min", "charge_max",
        "web_port", "brightness_min", "brightness_max")
    private val ENTITIES = setOf("brightness_ha_entity", "charge_switch_entity")

    // ------------------------------------------------------------ controlli (senza Android, testabili)

    sealed class Check {
        data class Ok(val value: Any) : Check()
        data class Invalid(val code: String) : Check()
    }

    /**
     * Controlla e normalizza un valore inviato dalla pagina web.
     * [type] è il tipo della voce nello schema; [choices] le scelte ammesse per gli elenchi.
     */
    fun check(key: String, type: String, raw: String, choices: List<String> = emptyList()): Check {
        val v = raw.trim()
        return when {
            type == "switch" -> when (v.lowercase(Locale.ROOT)) {
                "true", "1", "on" -> Check.Ok(true)
                "false", "0", "off" -> Check.Ok(false)
                else -> Check.Invalid("invalid_value")
            }
            type == "list" -> if (v in choices) Check.Ok(v) else Check.Invalid("invalid_choice")
            key in PINS -> if (v.isEmpty() || (v.length in 4..8 && v.all { it.isDigit() })) Check.Ok(v)
                else Check.Invalid("invalid_pin")
            key in NUMERIC -> {
                val n = v.toIntOrNull()
                when {
                    n == null || n < 0 || v.length > 6 -> Check.Invalid("invalid_number")
                    key == "web_port" && n !in 1024..65535 -> Check.Invalid("invalid_port")
                    else -> Check.Ok(n.toString())
                }
            }
            key == "ha_url" -> SetupActivity.normalize(v)?.let { Check.Ok(it) } ?: Check.Invalid("invalid_url")
            key == "immich_url" -> if (v.isEmpty() || Immich.normalizeUrl(v) != null) Check.Ok(v) else Check.Invalid("invalid_url")
            key == "update_url" -> if (v.isEmpty() || Regex("^https?://[^\\s]+$").matches(v)) Check.Ok(v) else Check.Invalid("invalid_url")
            key in ENTITIES -> if (v.isEmpty() || Regex("^[a-z_]+\\.[a-z0-9_]+$").matches(v)) Check.Ok(v)
                else Check.Invalid("invalid_entity")
            v.length > 4000 || v.any { it == '\n' || it == '\r' } -> Check.Invalid("invalid_value")
            else -> Check.Ok(v)
        }
    }

    // ------------------------------------------------------------ schema

    private class Item(val key: String, val tag: String, val attrs: Map<String, String>)

    /** Contesto nella lingua richiesta dalla pagina web (en/it), altrimenti in quella dell'app. */
    private fun localized(ctx: Context, lang: String?): Context {
        if (lang == null || lang !in AppLanguage.SUPPORTED || lang.isEmpty()) return AppLanguage.wrap(ctx)
        val conf = Configuration(ctx.resources.configuration)
        conf.setLocale(Locale(lang))
        return ctx.createConfigurationContext(conf)
    }

    /** Valore di un attributo dell'XML: testo, oppure risorsa (stringa o array) già risolta. */
    private fun attrs(ctx: Context, p: XmlResourceParser): Map<String, String> {
        val out = HashMap<String, String>()
        for (i in 0 until p.attributeCount) {
            val name = p.getAttributeName(i)
            val res = p.getAttributeResourceValue(i, 0)
            out[name] = when {
                res == 0 -> p.getAttributeValue(i) ?: ""
                name == "entries" || name == "entryValues" ->
                    ctx.resources.getStringArray(res).joinToString("\u0000")
                else -> runCatching { ctx.getString(res) }.getOrDefault("")
            }
        }
        return out
    }

    /** Sezioni → voci, come nel menu. Può essere chiamata da qualsiasi thread. */
    fun schema(ctx: Context, lang: String? = null): JSONObject {
        val c = localized(ctx, lang)
        val p = Prefs(ctx)
        p.uploadPin   // genera il PIN foto se manca (come il menu)
        val sections = JSONArray()
        var section: JSONObject? = null
        var items = JSONArray()
        var depth = 0
        val parser = c.resources.getXml(R.xml.preferences)
        parser.use {
            while (true) {
                when (parser.next()) {
                    XmlPullParser.END_DOCUMENT -> break
                    XmlPullParser.START_TAG -> {
                        depth++
                        val a = attrs(c, parser)
                        val key = a["key"].orEmpty()
                        if (parser.name == "PreferenceScreen" && depth == 2) {
                            val visible = key != "screen_updates" || Updater.enabled
                            section = if (visible) JSONObject().put("key", key).put("title", a["title"].orEmpty())
                                .put("summary", a["summary"].orEmpty()) else null
                            items = JSONArray()
                        } else if (section != null && depth > 2) {
                            item(c, p, Item(key, parser.name, a))?.let { items.put(it) }
                        }
                    }
                    XmlPullParser.END_TAG -> {
                        if (parser.name == "PreferenceScreen" && depth == 2) {
                            section?.let { if (items.length() > 0) sections.put(it.put("items", items)) }
                            section = null
                        }
                        depth--
                    }
                }
            }
        }
        return JSONObject()
            .put("sections", sections)
            .put("setup_done", p.setupDone)
            .put("version", BuildConfig.VERSION_NAME)
    }

    private fun item(c: Context, p: Prefs, it: Item): JSONObject? {
        val a = it.attrs
        val onlyWithUpload = it.key == "log_crash_upload"
        if (a["isPreferenceVisible"] == "false" && !(onlyWithUpload && LogUpload.available(c))) return null
        val title = a["title"].orEmpty()
        if (it.tag == "PreferenceCategory") return JSONObject().put("type", "category").put("title", title)
        val key = it.key
        if (key.isEmpty()) return null
        if (key == "action_immich_albums") {
            // Gli album si scelgono sul tablet (serve l'elenco di Immich): qui solo quelli scelti.
            return JSONObject().put("type", "info").put("key", key).put("title", title)
                .put("value", p.immichAlbumNames.ifEmpty { c.getString(R.string.not_set) })
                .put("dependency", a["dependency"] ?: JSONObject.NULL)
        }
        if (key.startsWith("action_")) return null
        val o = JSONObject().put("key", key).put("title", title)
            .put("summary", a["summary"] ?: a["dialogMessage"] ?: "")
            .put("dependency", a["dependency"] ?: JSONObject.NULL)
        when (it.tag) {
            "SwitchPreferenceCompat", "SwitchPreference", "CheckBoxPreference" -> {
                o.put("type", "switch").put("value", p.sp.getBoolean(key, a["defaultValue"] == "true"))
                if (key == "log_crash_upload") p.sp.getString("crash_upload_last", null)?.let { last ->
                    o.put("summary", o.optString("summary") + " " + c.getString(R.string.pref_log_crash_upload_last, last))
                }
            }
            "ListPreference" -> {
                val (entries, values) = choices(c, key, a)
                o.put("type", "list").put("entries", JSONArray(entries)).put("values", JSONArray(values))
                    .put("value", currentValue(p, key, a["defaultValue"].orEmpty()))
            }
            "EditTextPreference" -> when {
                key in SECRETS -> o.put("type", "secret").put("set", p.sp.getString(key, "").orEmpty().isNotBlank())
                    .put("pin", key in PINS)
                else -> o.put("type", if (key in NUMERIC || key in PINS) "number" else "text")
                    .put("value", p.sp.getString(key, null) ?: a["defaultValue"].orEmpty())
            }
            else -> return null
        }
        return o
    }

    /** Scelte degli elenchi; alcune sono decise a runtime come nel menu. */
    fun choices(c: Context, key: String, a: Map<String, String> = emptyMap()): Pair<List<String>, List<String>> = when (key) {
        "open_mode" -> {
            val apps = BrowserApps.installed(c)
            (listOf(c.getString(R.string.open_webview), c.getString(R.string.open_default_browser)) + apps.map { it.label }) to
                (listOf("webview", "browser") + apps.map { it.target })
        }
        "brightness_mode" -> {
            val noSensor = if (BrightnessController.hasLightSensor(c)) "" else c.getString(R.string.bright_no_sensor_suffix)
            listOf(c.getString(R.string.bright_off), c.getString(R.string.bright_auto),
                c.getString(R.string.bright_sensor) + noSensor, c.getString(R.string.bright_camera),
                c.getString(R.string.bright_ha)) to listOf("off", "auto", "sensor", "camera", "ha")
        }
        "app_language" -> AppLanguage.SUPPORTED.map { if (it.isEmpty()) c.getString(R.string.lang_system) else AppLanguage.nativeName(it) } to
            AppLanguage.SUPPORTED
        else -> {
            val entries = a["entries"]?.split('\u0000').orEmpty()
            val values = a["entryValues"]?.split('\u0000').orEmpty()
            entries to values
        }
    }

    private fun currentValue(p: Prefs, key: String, def: String): String = when (key) {
        "app_language" -> AppLanguage.current().takeIf { it in AppLanguage.SUPPORTED } ?: ""
        "open_mode" -> p.openTarget
        else -> p.sp.getString(key, null) ?: def
    }

    // ------------------------------------------------------------ salvataggio

    /**
     * Salva i valori ricevuti (solo chiavi presenti nello schema). Restituisce le chiavi salvate e gli
     * errori per chiave; se c'è anche un solo errore non viene salvato nulla.
     */
    fun apply(ctx: Context, values: Map<String, String>): JSONObject {
        val schema = schema(ctx)
        val fields = HashMap<String, JSONObject>()
        val sections = schema.getJSONArray("sections")
        for (i in 0 until sections.length()) {
            val items = sections.getJSONObject(i).getJSONArray("items")
            for (j in 0 until items.length()) items.getJSONObject(j).optString("key").takeIf { it.isNotEmpty() }
                ?.let { fields[it] = items.getJSONObject(j) }
        }
        val errors = JSONObject()
        val ok = LinkedHashMap<String, Any>()
        for ((key, raw) in values) {
            val f = fields[key]
            val type = f?.optString("type")
            if (f == null || type == "info" || type == "category") { errors.put(key, "unknown_setting"); continue }
            val choices = f.optJSONArray("values")?.let { arr -> (0 until arr.length()).map { arr.getString(it) } }.orEmpty()
            when (val r = check(key, if (type == "secret") "text" else type!!, raw, choices)) {
                is Check.Ok -> ok[key] = r.value
                is Check.Invalid -> errors.put(key, r.code)
            }
        }
        if (errors.length() > 0) return JSONObject().put("ok", false).put("errors", errors)

        val language = ok.remove("app_language") as String?
        val edit = Prefs(ctx).sp.edit()
        for ((k, v) in ok) if (v is Boolean) edit.putBoolean(k, v) else edit.putString(k, v as String)
        edit.apply()
        // La lingua non è una preferenza: la gestisce AppCompat (solo dal thread principale).
        if (language != null) Handler(Looper.getMainLooper()).post { AppLanguage.set(language) }
        val saved = ok.keys.toMutableList().apply { if (language != null) add("app_language") }
        // Nel log solo i nomi delle impostazioni, mai i valori.
        if (saved.isNotEmpty()) AppLog.i("Impostazioni modificate dalla pagina web: ${saved.joinToString()}")
        return JSONObject().put("ok", true).put("saved", JSONArray(saved))
    }
}
