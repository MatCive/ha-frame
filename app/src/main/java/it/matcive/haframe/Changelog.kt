package it.matcive.haframe

import android.app.Activity
import android.content.Context
import android.text.Html
import android.widget.ScrollView
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.text.HtmlCompat
import org.json.JSONArray
import java.util.Locale

/**
 * Novità di ogni versione, lette da assets/changelog.json (italiano e inglese).
 * Ad ogni nuovo rilascio si aggiunge in cima una voce con versione, versionCode, data e modifiche.
 */
object Changelog {

    data class Entry(val version: String, val code: Int, val date: String, val items: List<String>)

    /** Voci dalla più recente; [lang] "it" o "en" (con ripiego sull'altra lingua). */
    fun parse(json: String, lang: String): List<Entry> {
        val arr = JSONArray(json)
        return (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            val list = o.optJSONArray(lang) ?: o.optJSONArray("en") ?: o.optJSONArray("it") ?: JSONArray()
            Entry(
                version = o.getString("version"),
                code = o.getInt("code"),
                date = o.optString("date"),
                items = (0 until list.length()).map { list.getString(it) }
            )
        }.sortedByDescending { it.code }
    }

    fun load(ctx: Context): List<Entry> = try {
        val json = ctx.assets.open("changelog.json").bufferedReader().use { it.readText() }
        parse(json, language())
    } catch (e: Exception) {
        AppLog.e("Changelog: lettura non riuscita", e)
        emptyList()
    }

    /** Novità da mostrare a chi arriva da [lastSeen] (0 = mai viste: solo la versione installata). */
    fun newSince(all: List<Entry>, lastSeen: Int, current: Int): List<Entry> =
        all.filter { it.code <= current && (if (lastSeen <= 0) it.code == current else it.code > lastSeen) }

    /** Dopo un aggiornamento mostra una sola volta le novità delle versioni non ancora viste. */
    fun showIfNew(activity: Activity) {
        val p = Prefs(activity)
        val current = BuildConfig.VERSION_CODE
        val lastSeen = p.lastSeenChangelog
        if (lastSeen >= current) return
        p.lastSeenChangelog = current
        val entries = newSince(load(activity), lastSeen, current)
        if (entries.isNotEmpty()) {
            // Sulla cornice nessuno potrebbe chiuderla: sparisce da sola dopo qualche minuto.
            show(activity, entries, activity.getString(R.string.whats_new_title_update, BuildConfig.VERSION_NAME),
                autoDismissMs = 3 * 60_000L)
        }
    }

    /** Elenco completo (Impostazioni → Novità). */
    fun showAll(activity: Activity) =
        show(activity, load(activity), activity.getString(R.string.whats_new_title))

    private fun show(activity: Activity, entries: List<Entry>, title: String, autoDismissMs: Long = 0) {
        if (activity.isFinishing) return
        val html = buildString {
            entries.forEachIndexed { i, e ->
                if (i > 0) append("<br>")
                append("<b>").append(Html.escapeHtml(e.version)).append("</b>")
                if (e.date.isNotEmpty()) append(" <small>· ").append(Html.escapeHtml(e.date)).append("</small>")
                e.items.forEach { append("<br>• ").append(Html.escapeHtml(it)) }
                append("<br>")
            }
        }
        val pad = (20 * activity.resources.displayMetrics.density).toInt()
        val text = TextView(activity).apply {
            this.text = HtmlCompat.fromHtml(html, HtmlCompat.FROM_HTML_MODE_LEGACY)
            setPadding(pad, pad / 2, pad, 0)
            textSize = 15f
        }
        val dialog = AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(ScrollView(activity).apply { addView(text) })
            .setPositiveButton(android.R.string.ok, null)
            .show()
        if (autoDismissMs > 0) text.postDelayed({ if (dialog.isShowing && !activity.isFinishing) dialog.dismiss() }, autoDismissMs)
    }

    private fun language(): String =
        AppLanguage.current().ifEmpty { Locale.getDefault().language }.let { if (it == "it") "it" else "en" }
}
