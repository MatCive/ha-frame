package it.matcive.haframe

import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity

/**
 * Dashboard di Home Assistant a schermo intero.
 * Usa la WebView persistente di [HaWebView]: se è già stata precaricata l'apertura è immediata.
 * Dopo N secondi senza tocchi torna automaticamente alla cornice.
 * Aperta in automatico dalla cornice ([EXTRA_AUTO_SECONDS]) si chiude dopo quei secondi, a meno che
 * qualcuno non la tocchi: da quel momento vale il normale tempo di inattività.
 */
class HomeAssistantActivity : AppCompatActivity(), FrameState.Listener, HaWebView.Listener {

    private lateinit var container: ViewGroup
    private lateinit var progress: ProgressBar
    private lateinit var errorPanel: View
    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private val idleRunnable = Runnable { finish() }
    /** Secondi di visualizzazione automatica (0 = aperta dall'utente). */
    private var autoSeconds = 0
    private val brightness by lazy { ScreenBrightness(window) }
    private val brightnessListener = BrightnessController.Listener { brightness.set(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        autoSeconds = intent.getIntExtra(EXTRA_AUTO_SECONDS, 0)
        setContentView(R.layout.activity_home_assistant)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        container = findViewById(R.id.web_container)
        progress = findViewById(R.id.progress)
        errorPanel = findViewById(R.id.error_panel)
        findViewById<Button>(R.id.retry).setOnClickListener { errorPanel.visibility = View.GONE; HaWebView.reload(this) }
        findViewById<Button>(R.id.back_to_frame).setOnClickListener { finish() }
        findViewById<View>(R.id.close_button).setOnClickListener { finish() }
        findViewById<View>(R.id.settings_button).setOnClickListener {
            autoSeconds = 0     // aperta in automatico tra le foto: non chiuderla mentre si inserisce il PIN
            SettingsAccess.open(this, "dashboard")
        }

        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (HaWebView.canGoBack()) HaWebView.goBack() else finish()
            }
        })

        HaWebView.listener = this
        HaWebView.attach(this, container)
        HaWebView.ensureLoaded(this)     // non fa nulla se la pagina è già pronta
        if (HaWebView.loading) progress.visibility = View.VISIBLE
    }

    override fun onPageStarted() {
        // Lo spinner solo se la pagina è davvero vuota: durante i ricaricamenti resta visibile il contenuto.
        if (errorPanel.visibility != View.VISIBLE) progress.visibility = View.VISIBLE
    }

    override fun onPageFinished() {
        progress.visibility = View.GONE
        if (HaWebView.lastError == null) {
            errorPanel.visibility = View.GONE
            container.visibility = View.VISIBLE
        }
    }

    override fun onError(message: String) {
        progress.visibility = View.GONE
        container.visibility = View.INVISIBLE
        errorPanel.visibility = View.VISIBLE
        findViewById<TextView>(R.id.error_text).text = getString(R.string.ha_error, prefs.haUrl, message)
    }

    override fun onResume() {
        super.onResume()
        visible = true
        FrameState.addListener(this)
        BrightnessController.start(this)
        BrightnessController.addListener(brightnessListener)
        hideSystemUi()
        resetIdle()
    }

    override fun onPause() {
        visible = false
        FrameState.removeListener(this)
        BrightnessController.removeListener(brightnessListener)
        BrightnessController.stop()
        brightness.cancel()
        handler.removeCallbacks(idleRunnable)
        super.onPause()
    }

    override fun onDestroy() {
        // La WebView resta in memoria (se abilitato) per la prossima apertura.
        HaWebView.detach(this, container, keep = prefs.keepHaLoaded || isChangingConfigurations)
        super.onDestroy()
    }

    override fun finish() {
        super.finish()
        @Suppress("DEPRECATION")
        overridePendingTransition(android.R.anim.fade_in, android.R.anim.fade_out)
    }

    override fun onCommand(cmd: FrameState.Command) {
        // Se è ora di spegnere lo schermo torno alla cornice, che gestisce lo spegnimento.
        if (cmd == FrameState.Command.REEVALUATE && FrameState.desiredMode(prefs) == FrameState.Mode.SLEEP) finish()
    }

    override fun dispatchTouchEvent(ev: MotionEvent?): Boolean {
        if (autoSeconds > 0 && ev?.actionMasked == MotionEvent.ACTION_DOWN) {
            autoSeconds = 0     // qualcuno la sta usando: non la chiudo più dopo pochi secondi
            AppLog.i("Home Assistant tra le foto: toccato, resta aperto")
        }
        resetIdle()
        return super.dispatchTouchEvent(ev)
    }

    private fun resetIdle() {
        handler.removeCallbacks(idleRunnable)
        val sec = if (autoSeconds > 0) autoSeconds else prefs.haIdleTimeoutSec
        if (sec > 0) handler.postDelayed(idleRunnable, sec * 1000L)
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
        /** Apertura automatica tra le foto: per quanti secondi mostrarla. */
        const val EXTRA_AUTO_SECONDS = "auto_seconds"

        /** La dashboard è aperta: gli aggiornamenti silenziosi aspettano. */
        @Volatile var visible = false
            private set
    }
}
