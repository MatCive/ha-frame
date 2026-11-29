package it.matcive.haframe

import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.graphics.ImageFormat
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.media.ImageReader
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.util.Log
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CopyOnWriteArraySet
import java.util.concurrent.Executors
import kotlin.math.log10
import kotlin.math.log2
import kotlin.math.pow

/**
 * Luminosità dello schermo che segue la luce dell'ambiente.
 *
 * Sorgenti (Prefs.brightnessMode):
 *  - "off"      : luminosità di sistema, nessun intervento
 *  - "auto"     : sensore di luce se presente, altrimenti fotocamera (se il permesso è concesso)
 *  - "sensor"   : sensore di luce ambientale del tablet
 *  - "camera"   : fotocamera frontale, una misura al minuto (stima dai parametri di esposizione)
 *  - "ha"       : sensore di Home Assistant (lux) oppure sun.sun (altezza del sole)
 * In ogni modalità Home Assistant può imporre un valore con POST /api/brightness.
 *
 * Le misure sono attive solo mentre una schermata dell'app è visibile ([start]/[stop]).
 */
object BrightnessController {

    fun interface Listener { fun onBrightness(value: Float?) }

    /** Ultima luce misurata (lux, stimati per fotocamera e sole) e sorgente usata. */
    @Volatile var lastLux: Float? = null
        private set
    @Volatile var lastSource: String = ""
        private set
    @Volatile var lastError: String = ""
        private set

    /** Valore imposto da Home Assistant (0..1), ha la precedenza sulle misure. */
    @Volatile var override: Float? = null
        private set

    private val listeners = CopyOnWriteArraySet<Listener>()
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor()
    private var users = 0
    private var appCtx: Context? = null
    private var smoothedLux: Float? = null
    private var activeSource: String? = null

    fun addListener(l: Listener) { listeners.add(l); l.onBrightness(target()) }
    fun removeListener(l: Listener) { listeners.remove(l) }

    /** Una schermata dell'app è visibile: avvio le misure (con conteggio dei riferimenti). */
    fun start(ctx: Context) {
        appCtx = ctx.applicationContext
        users++
        if (users == 1) restart()
    }

    fun stop() {
        users = (users - 1).coerceAtLeast(0)
        if (users == 0) stopSources()
    }

    /** Da chiamare quando cambiano le impostazioni di luminosità. */
    fun restart() {
        stopSources()
        smoothedLux = null
        lastError = ""
        if (users > 0) startSources()
        notifyListeners()
    }

    fun setOverride(value: Float?) {
        override = value?.coerceIn(0.01f, 1f)
        notifyListeners()
    }

    /**
     * Luminosità desiderata (0..1) oppure null = lascia decidere al sistema.
     * Mappa logaritmica: l'occhio percepisce la luce in modo logaritmico.
     */
    fun target(): Float? {
        override?.let { return it }
        val ctx = appCtx ?: return null
        val p = Prefs(ctx)
        if (p.brightnessMode == "off") return null
        val lux = smoothedLux ?: return null
        val min = p.brightnessMin / 100f
        val max = (p.brightnessMax / 100f).coerceAtLeast(min)
        val f = (log10(1f + lux) / log10(1f + LUX_FULL)).coerceIn(0f, 1f)
        return (min + (max - min) * f).coerceIn(0.01f, 1f)
    }

    // ------------------------------------------------------------ sorgenti

    private fun startSources() {
        val ctx = appCtx ?: return
        val p = Prefs(ctx)
        val source = when (p.brightnessMode) {
            "off" -> null
            "auto" -> when {
                hasLightSensor(ctx) -> "sensor"
                hasCameraPermission(ctx) -> "camera"
                else -> null
            }
            else -> p.brightnessMode
        }
        activeSource = source
        when (source) {
            "sensor" -> startLightSensor(ctx)
            "camera" -> scheduleCamera(0)
            "ha" -> scheduleHa(0)
        }
        if (source == null && p.brightnessMode == "auto") lastError = "no_source"
    }

    private fun stopSources() {
        stopLightSensor()
        main.removeCallbacks(cameraRunnable)
        main.removeCallbacks(haRunnable)
        activeSource = null
    }

    private fun onLux(lux: Float, source: String) {
        lastLux = lux
        lastSource = source
        lastError = ""
        val prev = smoothedLux
        // Media mobile esponenziale: evita sbalzi per un'ombra o una luce accesa un istante.
        smoothedLux = if (prev == null || source != "sensor") lux else prev + (lux - prev) * 0.25f
        notifyListeners()
    }

    private fun notifyListeners() {
        main.post { val t = target(); listeners.forEach { it.onBrightness(t) } }
    }

    // ---- sensore di luce

    private var sensorListener: SensorEventListener? = null
    private var lastSensorNotify = 0L

    fun hasLightSensor(ctx: Context): Boolean =
        (ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager).getDefaultSensor(Sensor.TYPE_LIGHT) != null

    private fun startLightSensor(ctx: Context) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = sm.getDefaultSensor(Sensor.TYPE_LIGHT) ?: run { lastError = "no_sensor"; return }
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val now = System.currentTimeMillis()
                if (now - lastSensorNotify < 1500) return       // al massimo un aggiornamento ogni 1,5 s
                lastSensorNotify = now
                onLux(e.values[0], "sensor")
            }
            override fun onAccuracyChanged(s: Sensor?, accuracy: Int) {}
        }
        sensorListener = l
        sm.registerListener(l, sensor, SensorManager.SENSOR_DELAY_NORMAL)
    }

    private fun stopLightSensor() {
        val l = sensorListener ?: return
        val ctx = appCtx ?: return
        (ctx.getSystemService(Context.SENSOR_SERVICE) as SensorManager).unregisterListener(l)
        sensorListener = null
    }

    // ---- Home Assistant

    private val haRunnable = Runnable { pollHa() }

    private fun scheduleHa(delay: Long) {
        main.removeCallbacks(haRunnable)
        main.postDelayed(haRunnable, delay)
    }

    private fun pollHa() {
        val ctx = appCtx ?: return
        val p = Prefs(ctx)
        io.execute {
            try {
                val entity = p.brightnessHaEntity
                require(entity.contains('.')) { "entity" }
                require(p.haToken.isNotEmpty()) { "token" }
                val conn = URL(p.haUrl.trimEnd('/') + "/api/states/" + entity).openConnection() as HttpURLConnection
                conn.connectTimeout = 8000; conn.readTimeout = 8000
                conn.setRequestProperty("Authorization", "Bearer ${p.haToken}")
                val body = try {
                    check(conn.responseCode == 200) { "HTTP ${conn.responseCode}" }
                    conn.inputStream.bufferedReader().readText()
                } finally { conn.disconnect() }
                val json = JSONObject(body)
                val lux = if (entity.startsWith("sun.")) {
                    sunElevationToLux(json.getJSONObject("attributes").getDouble("elevation").toFloat())
                } else {
                    json.getString("state").toFloat()
                }
                main.post { onLux(lux.coerceAtLeast(0f), "ha") }
            } catch (e: Exception) {
                lastError = e.message ?: e.javaClass.simpleName
                Log.w(TAG, "Lettura luminosità da Home Assistant fallita: $lastError")
            }
        }
        if (activeSource == "ha") scheduleHa(HA_INTERVAL_MS)
    }

    /** Luce stimata dall'altezza del sole: notte ~1 lux, crepuscolo civile, giorno pieno in casa ~500. */
    fun sunElevationToLux(elevation: Float): Float = when {
        elevation <= -6f -> 1f
        elevation >= 30f -> 500f
        else -> 10f.pow((elevation + 6f) / 36f * log10(500f))
    }

    // ---- fotocamera

    private val cameraRunnable = Runnable { measureWithCamera() }
    private var camThread: HandlerThread? = null

    fun hasCameraPermission(ctx: Context) =
        ContextCompat.checkSelfPermission(ctx, android.Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

    private fun scheduleCamera(delay: Long) {
        main.removeCallbacks(cameraRunnable)
        main.postDelayed(cameraRunnable, delay)
    }

    /**
     * Apre la fotocamera frontale per circa 2 secondi a bassa risoluzione, lascia convergere
     * l'esposizione automatica e stima la luce da tempo di esposizione, ISO, diaframma e luminosità
     * media dell'immagine. Nessuna immagine viene salvata.
     */
    @SuppressLint("MissingPermission")
    private fun measureWithCamera() {
        val ctx = appCtx ?: return
        if (activeSource != "camera") return
        scheduleCamera(CAMERA_INTERVAL_MS)
        if (!hasCameraPermission(ctx)) { lastError = "camera_permission"; return }
        val cm = ctx.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = try {
            cm.cameraIdList.firstOrNull {
                cm.getCameraCharacteristics(it).get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_FRONT
            } ?: cm.cameraIdList.firstOrNull()
        } catch (e: Exception) { null } ?: run { lastError = "no_camera"; return }

        val chars = cm.getCameraCharacteristics(id)
        val aperture = chars.get(CameraCharacteristics.LENS_INFO_AVAILABLE_APERTURES)?.firstOrNull() ?: 2.0f
        val size = chars.get(CameraCharacteristics.SCALER_STREAM_CONFIGURATION_MAP)
            ?.getOutputSizes(ImageFormat.YUV_420_888)?.minByOrNull { it.width * it.height }
            ?: run { lastError = "no_camera"; return }

        val thread = HandlerThread("lux-camera").also { it.start() }
        camThread = thread
        val h = Handler(thread.looper)
        val reader = ImageReader.newInstance(size.width, size.height, ImageFormat.YUV_420_888, 2)
        var lastLuma = -1f
        var lastResult: TotalCaptureResult? = null
        var frames = 0
        var device: CameraDevice? = null
        var done = false

        fun finish() {
            if (done) return
            done = true
            try { device?.close() } catch (_: Exception) {}
            reader.close()
            thread.quitSafely()
        }

        reader.setOnImageAvailableListener({ r ->
            val img = r.acquireLatestImage() ?: return@setOnImageAvailableListener
            try {
                // Luminosità media del piano Y, campionando un pixel su 8.
                val plane = img.planes[0]
                val buf = plane.buffer
                var sum = 0L; var n = 0
                var y = 0
                while (y < img.height) {
                    var x = 0
                    while (x < img.width) {
                        sum += buf.get(y * plane.rowStride + x * plane.pixelStride).toInt() and 0xFF
                        n++; x += 8
                    }
                    y += 8
                }
                if (n > 0) lastLuma = sum.toFloat() / n
            } finally { img.close() }
        }, h)

        try {
            cm.openCamera(id, object : CameraDevice.StateCallback() {
                override fun onOpened(cam: CameraDevice) {
                    device = cam
                    @Suppress("DEPRECATION")
                    cam.createCaptureSession(listOf(reader.surface), object : CameraCaptureSession.StateCallback() {
                        override fun onConfigured(session: CameraCaptureSession) {
                            val req = cam.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
                                addTarget(reader.surface)
                                set(CaptureRequest.CONTROL_MODE, CaptureRequest.CONTROL_MODE_AUTO)
                                set(CaptureRequest.CONTROL_AE_MODE, CaptureRequest.CONTROL_AE_MODE_ON)
                            }.build()
                            session.setRepeatingRequest(req, object : CameraCaptureSession.CaptureCallback() {
                                override fun onCaptureCompleted(s: CameraCaptureSession, r: CaptureRequest, result: TotalCaptureResult) {
                                    lastResult = result
                                    frames++
                                    val ae = result.get(CaptureResult.CONTROL_AE_STATE)
                                    val converged = ae == null || ae == CaptureResult.CONTROL_AE_STATE_CONVERGED ||
                                        ae == CaptureResult.CONTROL_AE_STATE_FLASH_REQUIRED
                                    if (!done && ((converged && frames > 8) || frames > 45)) {
                                        try { s.stopRepeating() } catch (_: Exception) {}
                                        val lux = estimateLux(lastResult, lastLuma, aperture)
                                        finish()
                                        if (lux != null) main.post { onLux(lux, "camera") }
                                        else lastError = "camera_no_exposure"
                                    }
                                }
                            }, h)
                        }
                        override fun onConfigureFailed(session: CameraCaptureSession) { lastError = "camera_config"; finish() }
                    }, h)
                }
                override fun onDisconnected(cam: CameraDevice) { finish() }
                override fun onError(cam: CameraDevice, error: Int) { lastError = "camera_error_$error"; finish() }
            }, h)
        } catch (e: Exception) {
            lastError = e.message ?: "camera"
            finish()
        }
    }

    /**
     * EV100 = log2(N²/t) − log2(ISO/100), corretto per la luminosità media rispetto al grigio medio (18%).
     * Lux ≈ 2,5 · 2^EV100 (costante di calibrazione per luce riflessa). È una stima, sufficiente per la luminosità.
     * Se il dispositivo non riporta esposizione/ISO (alcune fotocamere "legacy") uso la sola luminosità media.
     */
    private fun estimateLux(result: TotalCaptureResult?, luma: Float, aperture: Float): Float? {
        val t = result?.get(CaptureResult.SENSOR_EXPOSURE_TIME)       // nanosecondi
        val iso = result?.get(CaptureResult.SENSOR_SENSITIVITY)
        if (t != null && t > 0 && iso != null && iso > 0) {
            val seconds = t / 1e9
            var ev = log2(aperture.toDouble() * aperture / seconds) - log2(iso / 100.0)
            if (luma > 0) ev += log2(luma / 118.0)
            return (2.5 * 2.0.pow(ev)).toFloat().coerceIn(0f, 100_000f)
        }
        if (luma < 0) return null
        // Ripiego grezzo: con esposizione automatica l'immagine si "normalizza", ma al buio resta scura.
        return (luma / 255f).let { it * it * 400f }
    }

    private const val TAG = "Brightness"
    /** Luce (lux) a cui si raggiunge la luminosità massima: stanza ben illuminata. */
    private const val LUX_FULL = 400f
    private const val CAMERA_INTERVAL_MS = 60_000L
    private const val HA_INTERVAL_MS = 60_000L
}
