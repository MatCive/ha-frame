package it.matcive.haframe

import android.content.Context
import android.content.res.Configuration
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.os.LocaleListCompat
import java.util.Locale

/**
 * Lingua dell'app, indipendente da quella del sistema (Android 6+ tramite AppCompat).
 * Per aggiungere una lingua: crea res/values-XX/strings.xml, aggiungi "XX" a [SUPPORTED]
 * e a res/xml/locales_config.xml.
 */
object AppLanguage {

    /** "" = lingua di sistema. */
    val SUPPORTED = listOf("", "en", "it")

    fun current(): String =
        AppCompatDelegate.getApplicationLocales().takeIf { !it.isEmpty }?.get(0)?.language ?: ""

    fun set(tag: String) {
        AppCompatDelegate.setApplicationLocales(
            if (tag.isEmpty()) LocaleListCompat.getEmptyLocaleList() else LocaleListCompat.forLanguageTags(tag)
        )
    }

    /** Nome della lingua scritto nella lingua stessa (es. "Italiano", "English"). */
    fun nativeName(tag: String): String =
        Locale.forLanguageTag(tag).let { it.getDisplayLanguage(it).replaceFirstChar { c -> c.uppercase(it) } }

    /**
     * Contesto nella lingua dell'app, per servizi e ricevitori: su Android < 13 AppCompat
     * applica la lingua scelta solo alle activity.
     */
    fun wrap(ctx: Context): Context {
        val locales = AppCompatDelegate.getApplicationLocales()
        if (locales.isEmpty) return ctx
        val conf = Configuration(ctx.resources.configuration)
        conf.setLocale(locales[0])
        return ctx.createConfigurationContext(conf)
    }
}

/** getString nella lingua scelta nell'app (anche fuori dalle activity). */
fun Context.localizedString(id: Int, vararg args: Any): String =
    AppLanguage.wrap(this).getString(id, *args)
