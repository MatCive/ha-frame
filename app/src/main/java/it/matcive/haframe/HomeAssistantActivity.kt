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
 */
class HomeAssistantActivity : AppCompatActivity(), FrameState.Listener, HaWebView.Listener {

    private lateinit var container: ViewGroup
    private lateinit var progress: ProgressBar
    private lateinit var errorPanel: View
    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private val idleRunnable = Runnable { finish() }
    private val brightness by lazy { ScreenBrightness(window) }
    private val brightnessListener = BrightnessController.Listener { brightness.set(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(R.layout.activity_home_assistant)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        container = findViewById(R.id.web_container)
        progress = findViewById(R.id.progress)
        errorPanel = findViewById(R.id.error_panel)
        findViewById<Button>(R.id.retry).setOnClickListener { errorPanel.visibility = View.GONE; HaWebView.reload(this) }
        findViewById<Button>(R.id.back_to_frame).setOnClickListener { finish() }
        findViewById<View>(R.id.close_button).setOnClickListener { finish() }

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
        resetIdle()
        return super.dispatchTouchEvent(ev)
    }

    private fun resetIdle() {
        handler.removeCallbacks(idleRunnable)
        val sec = prefs.haIdleTimeoutSec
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
        /** La dashboard è aperta: gli aggiornamenti silenziosi aspettano. */
        @Volatile var visible = false
            private set
    }
}
