package it.matcive.haframe

import android.annotation.SuppressLint
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.format.DateFormat
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.os.ConfigurationCompat
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Cornice digitale a schermo intero.
 *  - tocco singolo: apre Home Assistant
 *  - scorrimento orizzontale: foto successiva/precedente
 *  - pressione prolungata: impostazioni (protette da PIN opzionale)
 * Facoltativamente, ogni N foto mostra per qualche secondo la dashboard di Home Assistant.
 */
class MainActivity : AppCompatActivity(), FrameState.Listener {

    private lateinit var prefs: Prefs
    private lateinit var repo: PhotoRepository
    private lateinit var slideshow: SlideshowView
    private lateinit var clockSmall: TextView
    private lateinit var dateSmall: TextView
    private lateinit var clockOverlay: View
    private lateinit var clockBig: TextView
    private lateinit var dateBig: TextView
    private lateinit var clockPanel: View
    private lateinit var emptyView: TextView
    private lateinit var emptyPanel: View
    private var emptyQrUrl: String? = null
    private lateinit var sleepOverlay: View

    private val handler = Handler(Looper.getMainLooper())
    private val loader = Executors.newSingleThreadExecutor()

    private var playlist: MutableList<File> = mutableListOf()
    private var history: MutableList<File> = mutableListOf()
    private var index = -1
    private var mode: FrameState.Mode? = null
    private var resumed = false
    private var loading = false

    private var cornerQrUrl: String? = null

    /** Foto mostrate dall'ultima apparizione automatica di Home Assistant. */
    private var photosSinceHa = 0
    private val nextRunnable = Runnable { if (!maybeShowHomeAssistant()) showNext() }
    private val brightness by lazy { ScreenBrightness(window) }
    private val brightnessListener = BrightnessController.Listener { applyBrightness() }
    private val updateListener = Updater.Listener { updateUpdateChip() }
    private val preloadRunnable = Runnable { if (mode != FrameState.Mode.SLEEP) HaWebView.preload(this) }
    private val tickRunnable = object : Runnable {
        override fun run() {
            updateClock()
            evaluate()
            handler.postDelayed(this, 20_000)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        repo = PhotoRepository(this)
        setContentView(R.layout.activity_main)
        slideshow = findViewById(R.id.slideshow)
        clockSmall = findViewById(R.id.clock_small)
        dateSmall = findViewById(R.id.date_small)
        clockOverlay = findViewById(R.id.clock_overlay)
        clockBig = findViewById(R.id.clock_big)
        dateBig = findViewById(R.id.date_big)
        clockPanel = findViewById(R.id.clock_panel)
        emptyView = findViewById(R.id.empty)
        emptyPanel = findViewById(R.id.empty_panel)
        sleepOverlay = findViewById(R.id.sleep_overlay)

        @Suppress("DEPRECATION")
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or
                WindowManager.LayoutParams.FLAG_DISMISS_KEYGUARD or
                WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON
        )
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }

        setupGestures()
        findViewById<View>(R.id.update_chip).setOnClickListener { Updater.downloadAndInstall(this) }
        Updater.consumeJustUpdated(this)?.let {
            AppLog.i("Aggiornato alla versione $it")
            Toast.makeText(this, getString(R.string.update_done, it), Toast.LENGTH_LONG).show()
        }
        // Dopo un aggiornamento (o al primo avvio di una versione nuova) mostro le novità.
        if (savedInstanceState == null && prefs.setupDone) {
            handler.postDelayed({ if (!isFinishing) Changelog.showIfNew(this) }, 1500)
        }
        // Nessuna uscita accidentale con "indietro": la cornice è la schermata principale.
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {}
        })
        FrameService.start(this)
        // Avvio manuale dell'app fuori orario: resto acceso qualche minuto.
        if (savedInstanceState == null && FrameState.desiredMode(prefs) == FrameState.Mode.SLEEP) {
            FrameState.wakeByUser(prefs)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun setupGestures() {
        // Gesti tolleranti ai disturbi del touchscreen (es. con alimentatori/cavi di sola alimentazione).
        val touch = FrameTouchHandler(
            this,
            onTap = {
                Diagnostics.log("tap mode=$mode")
                if (mode == FrameState.Mode.SLEEP) FrameState.wakeByUser(prefs) else openHomeAssistant()
            },
            onLongPress = { openSettingsWithPin() },
            onSwipe = { toLeft ->
                if (mode == FrameState.Mode.SLIDESHOW) { if (toLeft) showNext() else showPrevious() }
            }
        )
        findViewById<View>(R.id.root).setOnTouchListener { _, ev -> touch.onTouchEvent(ev) }
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        // Configurazione guidata finché non è completata. Va controllato a ogni ritorno in primo piano:
        // la cornice è l'app Home (singleTask) e riportarla davanti (tasto Home, riavvio dopo un
        // aggiornamento) chiude le schermate sopra di lei, compresa la configurazione.
        if (!prefs.setupDone) {
            startActivity(Intent(this, SetupActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP))
        }
        hideSystemUi()
        FrameState.addListener(this)
        BrightnessController.start(this)
        BrightnessController.addListener(brightnessListener)
        Updater.addListener(updateListener)
        updateUpdateChip()
        mode = null           // forza il ricalcolo
        // Precarico Home Assistant in background, così il tocco lo apre all'istante.
        handler.removeCallbacks(preloadRunnable)
        handler.postDelayed(preloadRunnable, PRELOAD_DELAY_MS)
        handler.removeCallbacks(tickRunnable)
        handler.post(tickRunnable)
    }

    override fun onPause() {
        resumed = false
        FrameState.removeListener(this)
        BrightnessController.removeListener(brightnessListener)
        Updater.removeListener(updateListener)
        BrightnessController.stop()
        brightness.cancel()
        handler.removeCallbacks(tickRunnable)
        handler.removeCallbacks(nextRunnable)
        handler.removeCallbacks(preloadRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        loader.shutdownNow()
        super.onDestroy()
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemUi()
    }


    override fun onCommand(cmd: FrameState.Command) {
        when (cmd) {
            FrameState.Command.NEXT -> if (mode == FrameState.Mode.SLIDESHOW) showNext()
            FrameState.Command.PREV -> if (mode == FrameState.Mode.SLIDESHOW) showPrevious()
            FrameState.Command.PHOTOS_CHANGED -> {
                playlist.clear()
                if (mode == FrameState.Mode.SLIDESHOW && index < 0) showNext()
                updateEmptyView()
            }
            FrameState.Command.REEVALUATE -> evaluate()
        }
    }

    // ---------------------------------------------------------------- modalità

    private fun evaluate() {
        val desired = FrameState.desiredMode(prefs)
        if (desired == mode) return
        val previous = mode
        mode = desired
        FrameState.mode = desired
        applyMode(desired, previous)
    }

    @Suppress("DEPRECATION")
    private fun applyMode(m: FrameState.Mode, previous: FrameState.Mode?) {
        val lp = window.attributes
        when (m) {
            FrameState.Mode.SLIDESHOW -> {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                sleepOverlay.visibility = View.GONE
                clockPanel.visibility = View.GONE
                slideshow.visibility = View.VISIBLE
                updateClock()
                if (index < 0 || previous != FrameState.Mode.SLIDESHOW) showNext()
            }
            FrameState.Mode.CLOCK -> {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                handler.removeCallbacks(nextRunnable)
                slideshow.clear(); index = -1
                slideshow.visibility = View.GONE
                sleepOverlay.visibility = View.GONE
                clockPanel.visibility = View.VISIBLE
                clockOverlay.visibility = View.GONE
                emptyPanel.visibility = View.GONE
                updateClock()
            }
            FrameState.Mode.SLEEP -> {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                handler.removeCallbacks(nextRunnable)
                slideshow.clear(); index = -1
                clockPanel.visibility = View.GONE
                emptyPanel.visibility = View.GONE
                clockOverlay.visibility = View.GONE
                sleepOverlay.visibility = View.VISIBLE
                // Senza "amministratore dispositivo" lo schermo resta nero con luminosità minima.
                if (resumed && previous != null && !ScreenController.turnOff(this)) {
                    Toast.makeText(this, R.string.sleep_no_admin, Toast.LENGTH_LONG).show()
                }
            }
        }
        window.attributes = lp
        applyBrightness()
        updateUpdateChip()
        updateCornerQr()
    }

    /**
     * Foto: luminosità che segue l'ambiente (o di sistema se disattivata).
     * Orologio: metà della luminosità ambiente. Spento senza amministratore: minimo.
     */
    private fun applyBrightness() {
        val ambient = BrightnessController.target()
        brightness.set(when (mode) {
            FrameState.Mode.SLEEP -> 0.01f
            FrameState.Mode.CLOCK -> ambient?.let { (it * 0.5f).coerceAtLeast(0.02f) } ?: 0.15f
            else -> ambient
        })
    }

    // ---------------------------------------------------------------- slideshow

    private fun refillPlaylist() {
        val all = repo.list() + Immich.list(this)
        playlist = (if (prefs.shuffle) all.shuffled() else all.sortedBy { it.name }).toMutableList()
        // evita di ripetere subito l'ultima foto mostrata
        val last = history.lastOrNull()
        if (playlist.size > 1 && playlist.first() == last) playlist.add(playlist.removeAt(0))
    }

    private fun showNext() {
        handler.removeCallbacks(nextRunnable)
        if (mode != FrameState.Mode.SLIDESHOW) return
        if (playlist.isEmpty()) refillPlaylist()
        if (playlist.isEmpty()) {
            updateEmptyView(); index = -1
            handler.postDelayed(nextRunnable, 10_000)
            return
        }
        val f = playlist.removeAt(0)
        history.add(f)
        if (history.size > 50) history.removeAt(0)
        index = history.size - 1
        load(f, reverse = false)
    }

    private fun showPrevious() {
        handler.removeCallbacks(nextRunnable)
        if (index <= 0) { showNext(); return }
        val f = history[index - 1]
        // rimetto in coda la foto corrente
        playlist.add(0, history.removeAt(index))
        index -= 1
        load(f, reverse = true)
    }

    private fun load(f: File, reverse: Boolean) {
        if (loading) return
        loading = true
        val w = slideshow.width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels
        val h = slideshow.height.takeIf { it > 0 } ?: resources.displayMetrics.heightPixels
        loader.execute {
            val bmp: Bitmap? = if (f.exists()) PhotoRepository.decode(f, w, h) else null
            handler.post {
                loading = false
                if (isFinishing || mode != FrameState.Mode.SLIDESHOW) return@post
                if (bmp == null) { showNext(); return@post }
                if (emptyPanel.visibility != View.GONE) { emptyPanel.visibility = View.GONE; updateCornerQr() }
                FrameState.currentPhoto = f.name
                photosSinceHa++
                slideshow.show(
                    bmp,
                    pickTransition(),
                    prefs.transitionMs.toLong(),
                    prefs.slideIntervalSec * 1000L,
                    prefs.kenBurns,
                    prefs.fillScreen,
                    reverse
                )
                handler.postDelayed(nextRunnable, prefs.slideIntervalSec * 1000L)
            }
        }
    }

    /**
     * Ogni N foto (Impostazioni → Cornice digitale) apre Home Assistant per qualche secondo, poi torna alle foto.
     * Solo con il browser integrato: un'app esterna non si potrebbe richiudere da sola.
     */
    private fun maybeShowHomeAssistant(): Boolean {
        val every = prefs.haEveryPhotos
        if (every <= 0 || photosSinceHa < every || mode != FrameState.Mode.SLIDESHOW || !resumed) return false
        photosSinceHa = 0
        if (!prefs.usesWebView) {
            AppLog.w("Home Assistant tra le foto: disponibile solo con il browser integrato (attuale: ${prefs.openTarget})")
            return false
        }
        if (HaWebView.lastError != null) {
            // Non mostro una pagina d'errore: riprovo a caricarla in background per la prossima volta.
            AppLog.w("Home Assistant tra le foto saltato: pagina non disponibile (${HaWebView.lastError})")
            HaWebView.ensureLoaded(this)
            return false
        }
        AppLog.i("Home Assistant tra le foto: mostro la dashboard per ${prefs.haShowSeconds} s")
        startActivity(Intent(this, HomeAssistantActivity::class.java)
            .putExtra(HomeAssistantActivity.EXTRA_AUTO_SECONDS, prefs.haShowSeconds))
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
        return true
    }

    private fun pickTransition(): SlideshowView.Transition = when (prefs.transition) {
        "fade" -> SlideshowView.Transition.FADE
        "slide" -> SlideshowView.Transition.SLIDE
        "zoom" -> SlideshowView.Transition.ZOOM
        else -> SlideshowView.Transition.values().random()
    }

    private fun updateEmptyView() {
        updateEmptyViewInner()
        updateCornerQr()
    }

    private fun updateEmptyViewInner() {
        val empty = repo.count() == 0 && Immich.list(this).isEmpty() && mode == FrameState.Mode.SLIDESHOW
        emptyPanel.visibility = if (empty) View.VISIBLE else View.GONE
        if (empty) {
            val url = FrameService.uploadUrl(this)
            emptyView.text = getString(R.string.empty_photos, url ?: getString(R.string.no_network))
            val qr = findViewById<ImageView>(R.id.empty_qr)
            qr.visibility = if (url != null) View.VISIBLE else View.GONE
            if (url != null && url != emptyQrUrl) {
                qr.setImageBitmap(QrCode.bitmap(url, 440))
                emptyQrUrl = url
            }
        }
    }

    private fun updateClock() {
        val now = Date()
        // Formati nella lingua dell'app (es. "Sunday, November 29" / "domenica 29 novembre").
        val loc = ConfigurationCompat.getLocales(resources.configuration)[0] ?: Locale.getDefault()
        val timePattern = DateFormat.getBestDateTimePattern(loc, if (DateFormat.is24HourFormat(this)) "Hm" else "hm")
        val t = SimpleDateFormat(timePattern, loc).format(now)
        val d = SimpleDateFormat(DateFormat.getBestDateTimePattern(loc, "EEEEdMMMM"), loc).format(now)
            .replaceFirstChar { it.uppercase(loc) }
        clockSmall.text = t
        clockBig.text = t
        dateSmall.text = d
        dateBig.text = d
        val showTime = prefs.showClock
        val showDate = prefs.showDate
        clockSmall.visibility = if (showTime) View.VISIBLE else View.GONE
        dateSmall.visibility = if (showDate) View.VISIBLE else View.GONE
        // Data più grande se l'ora è nascosta.
        dateSmall.textSize = if (showTime) 22f else 34f
        dateBig.visibility = if (showDate) View.VISIBLE else View.GONE
        clockOverlay.visibility =
            if ((showTime || showDate) && mode == FrameState.Mode.SLIDESHOW) View.VISIBLE else View.GONE
        updateCornerQr()
    }

    /** Avviso sulla cornice quando c'è un aggiornamento da confermare o in corso. */
    private fun updateUpdateChip() {
        val chip = findViewById<TextView>(R.id.update_chip)
        val r = Updater.release
        val text = if (!Updater.enabled || r == null || prefs.updateMode == "off" || mode == FrameState.Mode.SLEEP) null
        else when (Updater.state) {
            Updater.State.AVAILABLE, Updater.State.READY, Updater.State.WAITING_CONFIRM ->
                getString(R.string.update_chip, r.versionName)
            Updater.State.DOWNLOADING -> getString(R.string.update_chip_downloading, Updater.progress)
            Updater.State.INSTALLING -> getString(R.string.update_chip_installing)
            else -> null
        }
        chip.visibility = if (text == null) View.GONE else View.VISIBLE
        if (text != null) chip.text = text
    }

    /** QR code fisso in un angolo (su sfondo bianco) per caricare foto senza entrare nelle impostazioni. */
    private fun updateCornerQr() {
        val card = findViewById<View>(R.id.qr_corner)
        val url = if (prefs.qrCorner) FrameService.uploadUrl(this) else null
        val visible = url != null && mode != FrameState.Mode.SLEEP && emptyPanel.visibility != View.VISIBLE
        card.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible) return
        if (url != cornerQrUrl) {
            findViewById<ImageView>(R.id.qr_corner_image).setImageBitmap(QrCode.bitmap(url!!, 300))
            cornerQrUrl = url
        }
        val lp = card.layoutParams as FrameLayout.LayoutParams
        val gravity = when (prefs.qrCornerPosition) {
            "top_left" -> Gravity.TOP or Gravity.START
            "top_right" -> Gravity.TOP or Gravity.END
            else -> Gravity.BOTTOM or Gravity.START
        }
        if (lp.gravity != gravity) { lp.gravity = gravity; card.layoutParams = lp }
    }

    // ---------------------------------------------------------------- navigazione

    private fun openHomeAssistant() {
        val target = prefs.openTarget
        // Se l'app scelta (es. Kiosk Browser) è stata disinstallata si usa il browser integrato.
        if (target != "webview" && BrowserApps.open(this, prefs.haUrl, target)) return
        if (target != "webview") {
            AppLog.w("App esterna $target non disponibile: uso il browser integrato")
            Toast.makeText(this, R.string.external_app_missing, Toast.LENGTH_LONG).show()
        }
        startActivity(Intent(this, HomeAssistantActivity::class.java))
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    private fun openSettingsWithPin() {
        val pin = prefs.settingsPin
        Diagnostics.log("open settings (settingsPin=${pin.isNotEmpty()})")
        if (pin.isEmpty()) { startActivity(Intent(this, SettingsActivity::class.java)); return }
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_VARIATION_PASSWORD
            hint = getString(R.string.pin_hint)
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.settings_title)
            .setView(input)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                if (input.text.toString() == pin) startActivity(Intent(this, SettingsActivity::class.java))
                else Toast.makeText(this, R.string.pin_wrong, Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    @Suppress("DEPRECATION")
    private fun hideSystemUi() {
        window.decorView.systemUiVisibility = (View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
            or View.SYSTEM_UI_FLAG_LAYOUT_STABLE
            or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
            or View.SYSTEM_UI_FLAG_FULLSCREEN)
    }

    companion object {
        private const val PRELOAD_DELAY_MS = 4000L
    }
}
