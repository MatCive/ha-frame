package it.matcive.haframe

import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import androidx.core.content.edit
import java.net.HttpURLConnection
import java.net.URL
import java.util.ArrayDeque
import java.util.concurrent.Executors

/**
 * Configurazione guidata (al primo avvio o dalle impostazioni):
 *  1. indirizzo di Home Assistant, con ricerca automatica nella rete (mDNS) e prova di connessione
 *  2. QR code per aprire la pagina di caricamento foto dallo smartphone
 */
class SetupActivity : AppCompatActivity() {

    private lateinit var prefs: Prefs
    private lateinit var urlInput: EditText
    private lateinit var resultText: TextView
    private lateinit var progress: ProgressBar
    private lateinit var foundList: LinearLayout
    private lateinit var searchButton: Button
    private lateinit var step1: View
    private lateinit var step2: View

    private val io = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private val discovery = HaDiscovery()
    private var testRun = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        // Fisso lo stato "configurazione da completare" prima che vengano salvate altre impostazioni.
        if (!prefs.sp.contains("setup_done")) prefs.sp.edit { putBoolean("setup_done", prefs.setupDone) }
        prefs.sp.registerOnSharedPreferenceChangeListener(remoteListener)
        setContentView(R.layout.activity_setup)

        step1 = findViewById(R.id.step1)
        step2 = findViewById(R.id.step2)
        urlInput = findViewById(R.id.ha_url_input)
        resultText = findViewById(R.id.test_result)
        progress = findViewById(R.id.test_progress)
        foundList = findViewById(R.id.found_list)
        searchButton = findViewById(R.id.search_button)

        urlInput.setText(prefs.haUrl)
        urlInput.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_DONE) { testConnection(); true } else false
        }
        findViewById<Button>(R.id.test_button).setOnClickListener { testConnection() }
        searchButton.setOnClickListener { startDiscovery() }
        findViewById<Button>(R.id.next_button).setOnClickListener { saveAndContinue() }
        findViewById<Button>(R.id.finish_button).setOnClickListener { finishSetup() }
        findViewById<Button>(R.id.back_button).setOnClickListener { showStep(1) }
        bindSwitch(R.id.switch_time, "show_clock", prefs.showClock)
        bindSwitch(R.id.switch_date, "show_date", prefs.showDate)
        bindSwitch(R.id.switch_qr_corner, "qr_corner", prefs.qrCorner)
        findViewById<Button>(R.id.pin_change).setOnClickListener { changePin() }
        setupLanguageButton()
        Insets.applySystemBars(findViewById(R.id.setup_root), top = false)

        // Indietro: dal passo 2 torna al passo 1; dal passo 1 salta la configurazione
        // (si può ripetere da Impostazioni → Configurazione guidata).
        onBackPressedDispatcher.addCallback(this, object : androidx.activity.OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (step2.visibility == View.VISIBLE) showStep(1) else finishSetup()
            }
        })

        showStep(savedInstanceState?.getInt("step") ?: 1)
        if (savedInstanceState == null) startDiscovery()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt("step", if (step2.visibility == View.VISIBLE) 2 else 1)
    }

    /** Configurazione completata o indirizzo cambiato dalla pagina web del tablet. */
    private val remoteListener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        when (key) {
            "setup_done" -> if (prefs.setupDone && !isFinishing) {
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
                finish()
            }
            "ha_url" -> if (step1.visibility == View.VISIBLE && !urlInput.hasFocus()) urlInput.setText(prefs.haUrl)
        }
    }

    override fun onDestroy() {
        prefs.sp.unregisterOnSharedPreferenceChangeListener(remoteListener)
        discovery.stop()
        io.shutdownNow()
        super.onDestroy()
    }

    private fun showStep(n: Int) {
        step1.visibility = if (n == 1) View.VISIBLE else View.GONE
        step2.visibility = if (n == 2) View.VISIBLE else View.GONE
        if (n == 2) {
            renderQr()
            // Nasconde la tastiera rimasta aperta dal campo indirizzo.
            urlInput.clearFocus()
            (getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager)
                .hideSoftInputFromWindow(urlInput.windowToken, 0)
        }
    }

    private fun bindSwitch(id: Int, key: String, value: Boolean) {
        findViewById<SwitchCompat>(id).apply {
            isChecked = value
            setOnCheckedChangeListener { _, checked -> prefs.sp.edit { putBoolean(key, checked) } }
        }
    }

    // ------------------------------------------------------------ passo 1

    private fun saveAndContinue() {
        val url = normalize(urlInput.text.toString())
        if (url == null) { showResult(getString(R.string.setup_url_invalid), ok = false); return }
        urlInput.setText(url)
        prefs.sp.edit { putString("ha_url", url) }
        discovery.stop()
        showStep(2)
    }

    private fun testConnection() {
        val url = normalize(urlInput.text.toString())
        if (url == null) { showResult(getString(R.string.setup_url_invalid), ok = false); return }
        urlInput.setText(url)
        urlInput.setSelection(url.length)
        progress.visibility = View.VISIBLE
        resultText.visibility = View.GONE
        val run = ++testRun
        io.execute {
            val (ok, msg) = probe(url)
            main.post {
                if (run != testRun || isFinishing) return@post
                progress.visibility = View.GONE
                showResult(msg, ok)
            }
        }
    }

    /** Verifica che all'indirizzo risponda Home Assistant: /api/ restituisce 401 senza token. */
    private fun probe(url: String): Pair<Boolean, String> = try {
        val conn = Tls.open(this, url.trimEnd('/') + "/api/", 5000)
        conn.instanceFollowRedirects = true
        val code = try { conn.responseCode } finally { conn.disconnect() }
        when (code) {
            200, 401 -> true to getString(R.string.setup_test_ok)
            else -> false to getString(R.string.setup_test_not_ha, code)
        }
    } catch (e: Exception) {
        false to getString(R.string.setup_test_fail, e.message ?: e.javaClass.simpleName)
    }

    private fun showResult(msg: String, ok: Boolean) {
        resultText.visibility = View.VISIBLE
        resultText.text = msg
        resultText.setTextColor(if (ok) Color.parseColor("#2E7D32") else Color.parseColor("#C62828"))
    }

    private fun startDiscovery() {
        foundList.removeAllViews()
        searchButton.isEnabled = false
        searchButton.text = getString(R.string.setup_searching)
        discovery.start(
            this,
            onFound = { url -> addFound(url) },
            onDone = {
                searchButton.isEnabled = true
                searchButton.text = getString(R.string.setup_search)
                if (foundList.childCount == 0) {
                    foundList.addView(TextView(this).apply {
                        text = getString(R.string.setup_none_found)
                        setPadding(0, 8, 0, 8)
                    })
                }
            }
        )
    }

    private fun addFound(url: String) {
        for (i in 0 until foundList.childCount) {
            if ((foundList.getChildAt(i) as? Button)?.tag == url) return
        }
        foundList.addView(Button(this).apply {
            tag = url
            text = getString(R.string.setup_found_item, url)
            isAllCaps = false
            setOnClickListener {
                urlInput.setText(url)
                testConnection()
            }
        })
        // Se l'utente non ha ancora cambiato l'indirizzo predefinito, uso il primo trovato.
        if (!prefs.sp.contains("ha_url") && foundList.childCount == 1) {
            urlInput.setText(url)
            testConnection()
        }
    }

    // ------------------------------------------------------------ passo 2

    private fun setupLanguageButton() {
        val current = AppLanguage.current()
        val b = findViewById<Button>(R.id.language_button)
        b.text = getString(R.string.setup_language,
            if (current.isEmpty()) getString(R.string.lang_system) else AppLanguage.nativeName(current))
        b.setOnClickListener {
            val tags = AppLanguage.SUPPORTED
            val names = tags.map { if (it.isEmpty()) getString(R.string.lang_system) else AppLanguage.nativeName(it) }
            AlertDialog.Builder(this)
                .setTitle(R.string.pref_language)
                .setSingleChoiceItems(names.toTypedArray(), tags.indexOf(current).coerceAtLeast(0)) { d, which ->
                    d.dismiss()
                    // Salvo l'URL scritto finora: l'activity viene ricreata nella nuova lingua.
                    normalize(urlInput.text.toString())?.let { prefs.sp.edit { putString("ha_url", it) } }
                    AppLanguage.set(tags[which])
                }
                .show()
        }
    }

    private fun changePin() {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER
            setText(prefs.uploadPin)
            setSelection(text.length)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.setup_pin_title)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                val v = input.text.toString().trim()
                if (v.length in 4..8 && v.all { it.isDigit() }) {
                    prefs.sp.edit { putString("upload_pin", v) }
                    renderQr()
                } else {
                    Toast.makeText(this, R.string.invalid_pin, Toast.LENGTH_LONG).show()
                }
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun renderQr() {
        findViewById<TextView>(R.id.pin_value).text = prefs.uploadPin.ifEmpty { "—" }
        val url = FrameService.uploadUrl(this)
        val qr = findViewById<ImageView>(R.id.qr_image)
        val label = findViewById<TextView>(R.id.qr_url)
        if (url == null) {
            qr.visibility = View.GONE
            label.text = getString(R.string.no_network)
        } else {
            qr.visibility = View.VISIBLE
            qr.setImageBitmap(QrCode.bitmap(url, 600))
            label.text = url
        }
    }

    private fun finishSetup() {
        prefs.sp.edit {
            putBoolean("setup_done", true)
            // Nuova installazione: le novità di questa versione non servono.
            if (!prefs.sp.contains("last_seen_changelog")) putInt("last_seen_changelog", BuildConfig.VERSION_CODE)
        }
        startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP))
        finish()
    }

    companion object {
        /** Aggiunge http:// e la porta 8123 se l'utente scrive solo un indirizzo (es. "192.168.1.10"). */
        fun normalize(input: String): String? {
            var s = input.trim().trimEnd('/')
            if (s.isEmpty() || s.contains(' ')) return null
            if (Regex("^https?:(?!//)", RegexOption.IGNORE_CASE).containsMatchIn(s)) return null
            if (!s.startsWith("http://") && !s.startsWith("https://")) {
                val hostPart = s.substringBefore('/')
                if (hostPart.isEmpty()) return null
                if (!hostPart.contains(':')) s = "$hostPart:8123" + s.substring(hostPart.length)
                s = "http://$s"
            }
            return try {
                val u = URL(s)
                if (u.host.isNullOrEmpty()) null else s
            } catch (e: Exception) { null }
        }
    }
}

/**
 * Cerca Home Assistant nella rete locale tramite mDNS/zeroconf (_home-assistant._tcp).
 * Le risoluzioni sono fatte una alla volta perché le versioni vecchie di Android non ne gestiscono di più.
 */
class HaDiscovery {
    private var nsd: NsdManager? = null
    private var listener: NsdManager.DiscoveryListener? = null
    private val main = Handler(Looper.getMainLooper())
    private val queue = ArrayDeque<NsdServiceInfo>()
    private var resolving = false
    private var onFound: (String) -> Unit = {}
    private var onDone: () -> Unit = {}
    private val timeout = Runnable { stop(); onDone() }

    fun start(ctx: Context, onFound: (String) -> Unit, onDone: () -> Unit) {
        stop()
        this.onFound = onFound
        this.onDone = onDone
        val manager = ctx.getSystemService(Context.NSD_SERVICE) as NsdManager
        nsd = manager
        val l = object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                main.post { stop(); onDone() }
            }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onServiceFound(info: NsdServiceInfo) {
                main.post { queue.add(info); resolveNext() }
            }
            override fun onServiceLost(info: NsdServiceInfo) {}
        }
        listener = l
        try {
            manager.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, l)
            main.postDelayed(timeout, 8000)
        } catch (e: Exception) {
            listener = null
            main.post { onDone() }
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveNext() {
        val manager = nsd ?: return
        if (resolving) return
        val info = queue.pollFirst() ?: return
        resolving = true
        manager.resolveService(info, object : NsdManager.ResolveListener {
            override fun onResolveFailed(si: NsdServiceInfo, errorCode: Int) {
                main.post { resolving = false; resolveNext() }
            }

            override fun onServiceResolved(si: NsdServiceInfo) {
                val attrs = si.attributes
                fun attr(k: String) = attrs[k]?.let { String(it).trim() }?.takeIf { it.startsWith("http") }
                val ip = si.host?.hostAddress
                val url = attr("internal_url") ?: attr("base_url")
                    ?: ip?.let { "http://${if (it.contains(':')) "[$it]" else it}:${si.port}" }
                main.post {
                    resolving = false
                    if (url != null && nsd != null) onFound(url.trimEnd('/'))
                    resolveNext()
                }
            }
        })
    }

    fun stop() {
        main.removeCallbacks(timeout)
        val l = listener
        listener = null
        if (l != null) runCatching { nsd?.stopServiceDiscovery(l) }
        nsd = null
        queue.clear()
        resolving = false
    }

    companion object {
        private const val SERVICE_TYPE = "_home-assistant._tcp."
    }
}
