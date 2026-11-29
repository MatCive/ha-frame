package it.matcive.haframe

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Button
import android.widget.ProgressBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity

/**
 * Dashboard di Home Assistant a schermo intero in una WebView.
 * Dopo N secondi senza tocchi torna automaticamente alla cornice.
 */
class HomeAssistantActivity : AppCompatActivity(), FrameState.Listener {

    private lateinit var web: WebView
    private lateinit var progress: ProgressBar
    private lateinit var errorPanel: View
    private lateinit var prefs: Prefs
    private val handler = Handler(Looper.getMainLooper())
    private val idleRunnable = Runnable { finish() }

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = Prefs(this)
        setContentView(R.layout.activity_home_assistant)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)

        web = findViewById(R.id.web)
        progress = findViewById(R.id.progress)
        errorPanel = findViewById(R.id.error_panel)
        findViewById<Button>(R.id.retry).setOnClickListener { load() }
        findViewById<Button>(R.id.back_to_frame).setOnClickListener { finish() }
        findViewById<View>(R.id.close_button).setOnClickListener { finish() }

        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        with(web.settings) {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
        }
        web.webViewClient = object : WebViewClient() {
            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                progress.visibility = View.VISIBLE
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                progress.visibility = View.GONE
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (request?.isForMainFrame == true) showError(error?.description?.toString())
            }
        }

        if (savedInstanceState != null) web.restoreState(savedInstanceState) else load()
    }

    private fun load() {
        errorPanel.visibility = View.GONE
        web.visibility = View.VISIBLE
        web.loadUrl(prefs.haUrl)
    }

    private fun showError(msg: String?) {
        progress.visibility = View.GONE
        web.visibility = View.INVISIBLE
        errorPanel.visibility = View.VISIBLE
        findViewById<TextView>(R.id.error_text).text = getString(R.string.ha_error, prefs.haUrl, msg ?: "")
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        web.saveState(outState)
    }

    override fun onResume() {
        super.onResume()
        web.onResume()
        FrameState.addListener(this)
        hideSystemUi()
        resetIdle()
    }

    override fun onPause() {
        FrameState.removeListener(this)
        handler.removeCallbacks(idleRunnable)
        web.onPause()
        super.onPause()
    }

    override fun onDestroy() {
        web.destroy()
        super.onDestroy()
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
    override fun onBackPressed() {
        if (web.canGoBack()) web.goBack() else finish()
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
}
