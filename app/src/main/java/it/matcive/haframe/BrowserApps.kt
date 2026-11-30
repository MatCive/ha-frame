package it.matcive.haframe

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri

/**
 * App con cui è possibile aprire Home Assistant al posto del browser integrato.
 * Vengono proposte solo quelle effettivamente installate sul dispositivo.
 */
object BrowserApps {

    data class App(val target: String, val label: String)

    /** App kiosk/dashboard note: aperte anche se non dichiarano di gestire i link http. */
    private val KNOWN = listOf(
        "com.procoit.kioskbrowser",          // Kiosk Browser
        "de.ozerov.fully",                   // Fully Kiosk Browser
        "io.homeassistant.companion.android" // app ufficiale Home Assistant
    )

    fun isInstalled(ctx: Context, pkg: String): Boolean = try {
        @Suppress("DEPRECATION")
        ctx.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** Elenco delle app installate utilizzabili (senza il browser integrato e quello predefinito). */
    fun installed(ctx: Context): List<App> {
        val pm = ctx.packageManager
        val pkgs = LinkedHashSet<String>()
        KNOWN.filterTo(pkgs) { isInstalled(ctx, it) }
        val view = Intent(Intent.ACTION_VIEW, Uri.parse("http://example.com"))
        @Suppress("DEPRECATION")
        pm.queryIntentActivities(view, PackageManager.MATCH_ALL).mapTo(pkgs) { it.activityInfo.packageName }
        pkgs.remove(ctx.packageName)
        return pkgs.mapNotNull { pkg ->
            try {
                @Suppress("DEPRECATION")
                val info = pm.getApplicationInfo(pkg, 0)
                App(pkg, pm.getApplicationLabel(info).toString())
            } catch (e: PackageManager.NameNotFoundException) { null }
        }.sortedBy { it.label.lowercase() }
    }

    /**
     * Apre [url] con [target] ("browser" o nome pacchetto).
     * @return false se l'app scelta non è più installata (il chiamante usa il browser integrato).
     */
    fun open(activity: Activity, url: String, target: String): Boolean {
        val view = Intent(Intent.ACTION_VIEW, Uri.parse(url))
        if (target == "browser") {
            return try { activity.startActivity(view); true } catch (e: Exception) { false }
        }
        if (!isInstalled(activity, target)) return false
        view.setPackage(target)
        if (view.resolveActivity(activity.packageManager) != null) {
            return try { activity.startActivity(view); true } catch (e: Exception) { false }
        }
        // Molte app kiosk non accettano link ma aprono da sole l'URL configurato al loro interno.
        val launch = activity.packageManager.getLaunchIntentForPackage(target) ?: return false
        return try { activity.startActivity(launch); true } catch (e: Exception) { false }
    }
}
