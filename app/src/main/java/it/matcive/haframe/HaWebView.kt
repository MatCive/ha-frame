package it.matcive.haframe

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.MutableContextWrapper
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient

/**
 * Un'unica WebView di Home Assistant che sopravvive alla chiusura della schermata:
 *  - viene creata e caricata in background poco dopo l'avvio della cornice (precaricamento);
 *  - quando si tocca la cornice viene solo "agganciata" alla schermata, senza ricaricare la pagina;
 *  - quando si torna alle foto viene staccata ma resta in memoria, con la sessione e la dashboard pronte.
 *
 * Mentre è nascosta, il frontend di Home Assistant si accorge che la pagina non è visibile
 * e dopo qualche minuto chiude la connessione; quando torna visibile si riconnette in un attimo,
 * senza ricaricare la pagina.
 *
 * Il riferimento statico è voluto: al distacco il contesto torna quello dell'applicazione,
 * quindi nessuna activity resta trattenuta in memoria.
 */
@SuppressLint("StaticFieldLeak")
object HaWebView {

    interface Listener {
        fun onPageStarted()
        fun onPageFinished()
        fun onError(message: String)
    }

    private var web: WebView? = null
    private var wrapper: MutableContextWrapper? = null
    private val main = Handler(Looper.getMainLooper())

    /** URL caricato (null = mai caricato), ed eventuale errore del caricamento principale. */
    private var loadedUrl: String? = null
    var lastError: String? = null
        private set
    var loading = false
        private set
    private var hiddenSince = 0L

    var listener: Listener? = null

    /** Crea (se serve) e restituisce la WebView. Va chiamato sul thread principale. */
    @SuppressLint("SetJavaScriptEnabled")
    fun get(ctx: Context): WebView {
        web?.let { return it }
        val w = MutableContextWrapper(ctx.applicationContext)
        wrapper = w
        val v = WebView(w)
        v.setBackgroundColor(Color.parseColor("#111111"))
        with(v.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            @Suppress("DEPRECATION")
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            // Usa la cache HTTP quando è valida: il frontend di HA ha file con hash, quindi è sicuro.
            cacheMode = WebSettings.LOAD_DEFAULT
        }
        v.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                loading = true
                listener?.onPageStarted()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                loading = false
                listener?.onPageFinished()
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame != true) return
                loading = false
                val msg = error?.description?.toString() ?: "errore"
                lastError = msg
                listener?.onError(msg)
            }
        }
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        web = v
        return v
    }

    /** Carica Home Assistant in background, se non è già caricato con l'URL attuale. */
    fun preload(ctx: Context) {
        val p = Prefs(ctx)
        if (!p.keepHaLoaded || p.openMode != "webview" || !p.setupDone) return
        // Nascosta da troppo tempo (es. tutta la notte): la aggiorno ora in background, non al tocco.
        val stale = web != null && hiddenSince > 0 && System.currentTimeMillis() - hiddenSince > MAX_HIDDEN_MS
        ensureLoaded(ctx, force = stale)
        if (stale) hiddenSince = System.currentTimeMillis()
    }

    /** Carica l'URL configurato se non è mai stato caricato, se è cambiato o se l'ultimo tentativo è fallito. */
    fun ensureLoaded(ctx: Context, force: Boolean = false) {
        val url = Prefs(ctx).haUrl
        val v = get(ctx)
        if (force || loadedUrl != url || lastError != null) {
            lastError = null
            loadedUrl = url
            v.loadUrl(url)
        }
    }

    fun reload(ctx: Context) = ensureLoaded(ctx, force = true)

    /** Mostra la WebView dentro [container] della schermata [activity]. */
    fun attach(activity: Activity, container: ViewGroup) {
        val v = get(activity)
        (v.parent as? ViewGroup)?.removeView(v)
        wrapper?.baseContext = activity      // necessario per finestre di dialogo, selettori, tastiera
        container.addView(v, 0, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        v.onResume()
        // Dopo molte ore nascosta la pagina viene ricaricata comunque, per non restare indietro con gli aggiornamenti.
        if (hiddenSince > 0 && System.currentTimeMillis() - hiddenSince > MAX_HIDDEN_MS) reload(activity)
        hiddenSince = 0
    }

    /** Stacca la WebView da [owner]. Se [keep] è false viene distrutta. */
    fun detach(ctx: Context, owner: ViewGroup, keep: Boolean) {
        val v = web ?: return
        // Se nel frattempo un'altra schermata l'ha già presa, non tocco nulla.
        if (v.parent != null && v.parent !== owner) return
        owner.removeView(v)
        wrapper?.baseContext = ctx.applicationContext
        listener = null
        if (keep) {
            v.onPause()
            hiddenSince = System.currentTimeMillis()
        } else {
            destroy()
        }
    }

    fun canGoBack() = web?.canGoBack() == true
    fun goBack() { web?.goBack() }

    fun destroy() {
        web?.let {
            (it.parent as? ViewGroup)?.removeView(it)
            it.stopLoading()
            it.destroy()
        }
        web = null
        wrapper = null
        loadedUrl = null
        lastError = null
        loading = false
        hiddenSince = 0
    }

    /** Usato dopo un cambio di URL o di modalità: la prossima apertura ricarica da capo. */
    fun reset() { main.post { destroy() } }

    private const val MAX_HIDDEN_MS = 12 * 60 * 60_000L
}
